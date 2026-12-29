package org.frknkrc44.hma_oss.zygote.hook

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Intent
import android.content.pm.ParceledListSlice
import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ACTIVITY_MANAGER_SERVICE_CLASS

class ActivityManagerHook : IFrameworkHook {
    override val TAG = "ActivityManagerHook"

    override fun load() {
        val classes = arrayOf(ACTIVITY_MANAGER_SERVICE_CLASS)

        hooker.apply {
            // Non-exported service probes: prevent SecurityException vs absent-service differential
            hookAllBefore(
                classes,
                arrayOf("startService"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllBefore
                val intent = frame.dumpArgs(skipFirst = true).firstOrNull { it is Intent } as? Intent ?: return@hookAllBefore
                val targetPkg = intent.component?.packageName ?: intent.`package` ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllBefore
                if (service.shouldHideActivityLaunch(caller, targetPkg)) {
                    logD(TAG) { "@$methodName: hiding service start for $targetPkg from $caller" }
                    service.increaseALFilterCount(caller)
                    hookData.result = null
                }
            }

            hookAllBefore(
                classes,
                arrayOf("bindService", "bindServiceInstance", "bindIsolatedService"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllBefore
                val intent = frame.dumpArgs(skipFirst = true).firstOrNull { it is Intent } as? Intent ?: return@hookAllBefore
                val targetPkg = intent.component?.packageName ?: intent.`package` ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllBefore
                if (service.shouldHideActivityLaunch(caller, targetPkg)) {
                    logD(TAG) { "@$methodName: hiding service bind for $targetPkg from $caller" }
                    service.increaseALFilterCount(caller)
                    hookData.result = 0
                }
            }

            hookAllBefore(
                classes,
                arrayOf("peekService"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllBefore
                val intent = frame.dumpArgs(skipFirst = true).firstOrNull { it is Intent } as? Intent ?: return@hookAllBefore
                val targetPkg = intent.component?.packageName ?: intent.`package` ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllBefore
                if (service.shouldHideActivityLaunch(caller, targetPkg)) {
                    logD(TAG) { "@$methodName: hiding peekService for $targetPkg from $caller" }
                    service.increaseALFilterCount(caller)
                    hookData.result = null
                }
            }

            // Running state and exit history filtering
            hookAllAfter(
                classes,
                arrayOf("getRunningAppProcesses"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<ActivityManager.RunningAppProcessInfo> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = mutableListOf<ActivityManager.RunningAppProcessInfo>()
                var removed = 0
                for (info in list) {
                    val pkgList = info.pkgList
                    if (pkgList.isNullOrEmpty()) {
                        val procPkg = info.processName?.substringBefore(':')
                        if (service.shouldHide(caller, procPkg)) {
                            removed++
                            continue
                        }
                        filtered.add(info)
                    } else {
                        val visiblePkgs = pkgList.filterNot { service.shouldHide(caller, it) }
                        if (visiblePkgs.isEmpty()) {
                            removed++
                        } else {
                            if (visiblePkgs.size != pkgList.size) {
                                info.pkgList = visiblePkgs.toTypedArray()
                                removed += pkgList.size - visiblePkgs.size
                            }
                            filtered.add(info)
                        }
                    }
                }
                if (removed > 0) {
                    logD(TAG) { "@$methodName: filtered $removed process entries for $caller" }
                    service.increasePMFilterCount(caller, removed)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getServices"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<ActivityManager.RunningServiceInfo> ?: return@hookAllAfter
                val filtered = list.filterNot { info ->
                    service.shouldHide(caller, info.service?.packageName)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count running services for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getProcessesInErrorState"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<ActivityManager.ProcessErrorStateInfo> ?: return@hookAllAfter
                val filtered = list.filterNot { info ->
                    service.shouldHide(caller, info.processName?.substringBefore(':'))
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count error state entries for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                hookAllAfter(
                    classes,
                    arrayOf("getHistoricalProcessExitReasons"),
                ) { methodName, frame, hookData ->
                    val targetPkg = frame.getArgument(1) as? String
                    if (targetPkg != null) {
                        val hidingCaller = findHidingCaller(targetPkg)
                        if (hidingCaller != null) {
                            logD(TAG) { "@$methodName: hiding exit reasons of $targetPkg from $hidingCaller" }
                            service.increasePMFilterCount(hidingCaller)
                            hookData.result = ParceledListSlice(emptyList<ApplicationExitInfo>())
                            return@hookAllAfter
                        }
                    }

                    val caller = getPackagesForUidLocal().firstOrNull {
                        service.isHookEnabled(it)
                    } ?: return@hookAllAfter
                    @Suppress("UNCHECKED_CAST")
                    val slice = hookData.result as? ParceledListSlice<ApplicationExitInfo> ?: return@hookAllAfter
                    val list = slice.list
                    if (list.isEmpty()) return@hookAllAfter
                    val filtered = list.filterNot { info ->
                        val pkg = runCatching {
                            org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField(info, "mPackageName") as? String
                        }.getOrNull() ?: info.processName?.substringBefore(':')
                        service.shouldHide(caller, pkg)
                    }
                    val count = list.size - filtered.size
                    if (count > 0) {
                        logD(TAG) { "@$methodName: filtered $count exit reasons for $caller" }
                        service.increasePMFilterCount(caller, count)
                        hookData.result = ParceledListSlice(filtered)
                    }
                }
            }
        }
    }
}
