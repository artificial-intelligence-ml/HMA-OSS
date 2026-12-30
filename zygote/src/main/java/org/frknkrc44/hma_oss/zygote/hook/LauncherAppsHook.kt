package org.frknkrc44.hma_oss.zygote.hook

import android.content.pm.ApplicationInfo
import android.content.pm.ParceledListSlice
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.os.ServiceManager
import icu.nullptr.hidemyapplist.common.Utils.getPackageName
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.callMethod
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.LAUNCHER_APPS_IMPL_CLASS

class LauncherAppsHook : IFrameworkHook {
    override val TAG = "LauncherAppsHook"

    override fun load() {
        val stubClass = runCatching { ServiceManager.getService("launcherapps")?.javaClass?.name }.getOrNull()
        val classes = listOfNotNull(stubClass, LAUNCHER_APPS_IMPL_CLASS).distinct().toTypedArray()

        hooker.apply {
            hookAllAfter(
                classes,
                arrayOf("getLauncherActivities", "getShortcutConfigActivities"),
            ) { methodName, frame, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String
                if (targetPkg != null && service.shouldHide(caller, targetPkg)) {
                    logD(TAG) { "@$methodName: hiding $targetPkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.result = ParceledListSlice(emptyList<Any>())
                    return@hookAllAfter
                }

                @Suppress("UNCHECKED_CAST")
                val slice = hookData.result as? ParceledListSlice<Any> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { item ->
                    val pkg = when (item) {
                        is ResolveInfo -> item.getPackageName()
                        else -> runCatching {
                            val actInfo = callMethod(item, "getActivityInfo")
                            actInfo?.javaClass?.getField("packageName")?.get(actInfo) as? String
                        }.getOrNull()
                    }
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count entries for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = ParceledListSlice(filtered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getApplicationInfo"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? ApplicationInfo ?: return@hookAllAfter
                val caller = findHidingCaller(info.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding ${info.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("isPackageEnabled"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding enabled state of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getShortcuts"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val slice = hookData.result as? ParceledListSlice<ShortcutInfo> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, it.`package`) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count shortcuts for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = ParceledListSlice(filtered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("isActivityEnabled"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val paramCount = frame.type().parameterCount()
                val cn = (1 ..< paramCount).firstNotNullOfOrNull {
                    frame.getArgument(it) as? android.content.ComponentName
                } ?: return@hookAllAfter
                val caller = findHidingCaller(cn.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding activity ${cn.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getSuspendedPackageLauncherExtras"),
            ) { methodName, frame, hookData ->
                if (hookData.result == null) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding suspended extras of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("shouldHideFromSuggestions"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding suggestion flag of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getAllPackageInstallerSessions"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val slice = hookData.result as? ParceledListSlice<android.content.pm.PackageInstaller.SessionInfo>
                    ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { info ->
                    service.shouldHideMultiple(caller, info.appPackageName, info.installerPackageName)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count installer sessions for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = ParceledListSlice(filtered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getPreInstalledSystemPackages"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<String> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, it) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count preinstalled packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }
        }
    }
}
