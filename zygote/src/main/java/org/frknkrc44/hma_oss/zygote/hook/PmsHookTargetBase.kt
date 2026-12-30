package org.frknkrc44.hma_oss.zygote.hook

import android.content.pm.ChangedPackages
import android.content.pm.InstrumentationInfo
import android.content.pm.ModuleInfo
import android.content.pm.PackageManager
import android.content.pm.ParceledListSlice
import android.content.pm.SharedLibraryInfo
import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import org.frknkrc44.hma_oss.zygote.service.HookData
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.Logcat.logI
import org.frknkrc44.hma_oss.zygote.util.Logcat.logV
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import java.util.concurrent.atomic.AtomicReference

abstract class PmsHookTargetBase : IFrameworkHook {

    @PublishedApi
    internal val lastFilteredApp: AtomicReference<String?> = AtomicReference(null)

    protected fun hookCommonPackageQueries(
        vararg targetClasses: String,
    ) {
        val classes = targetClasses.distinct().toTypedArray()

        hooker.apply {
            hookAllAfter(
                classes,
                arrayOf("checkSignatures", "checkUidSignatures"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM) return@hookAllAfter
                val args = frame.dumpArgs(skipFirst = true)
                val caller = when {
                    args.size >= 2 && args[0] is String && args[1] is String ->
                        findHidingCallerForMultiple(arrayOf(args[0] as String, args[1] as String), callingUid)
                    args.size >= 2 && args[0] is Int && args[1] is Int ->
                        findHidingCallerForUid(args[0] as Int, callingUid)
                            ?: findHidingCallerForUid(args[1] as Int, callingUid)
                    else -> null
                } ?: return@hookAllAfter

                logD(TAG) { "@$methodName: returning SIGNATURE_UNKNOWN_PACKAGE for $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = PackageManager.SIGNATURE_UNKNOWN_PACKAGE
            }

            hookAllAfter(
                classes,
                arrayOf("hasSigningCertificate", "hasUidSigningCertificate"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM) return@hookAllAfter
                val firstArg = frame.getArgument(1)
                val caller = when (firstArg) {
                    is String -> findHidingCaller(firstArg, callingUid)
                    is Int -> findHidingCallerForUid(firstArg, callingUid)
                    else -> null
                } ?: return@hookAllAfter

                logD(TAG) { "@$methodName: hiding cert match from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getPackageGids"),
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding gids of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getPackageUid", "getPackageUidInternal"),
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding uid of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = -1
            }

            hookAllAfter(
                classes,
                arrayOf("getApplicationEnabledSetting"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding enabled state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = IllegalArgumentException("Unknown package: $pkg")
            }

            hookAllAfter(
                classes,
                arrayOf("isPackageSuspendedForUser"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                if (hookData.throwable != null) return@hookAllAfter
                logD(TAG) { "@$methodName: hiding suspended state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = IllegalArgumentException("Unknown package: $pkg")
            }

            hookAllAfter(
                classes,
                arrayOf("getProperty", "getPropertyAsUser"),
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding property of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("isInstantApp"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding instant state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getInstalledModules"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                when (val res = hookData.result) {
                    is ParceledListSlice<*> -> {
                        val list = res.list as? List<ModuleInfo> ?: return@hookAllAfter
                        val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count modules for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = ParceledListSlice(filtered)
                        }
                    }
                    is List<*> -> {
                        val list = res as? List<ModuleInfo> ?: return@hookAllAfter
                        val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count modules for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = filtered
                        }
                    }
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getComponentEnabledSetting"),
            ) { methodName, frame, hookData ->
                val cn = frame.getArgument(1) as? android.content.ComponentName ?: return@hookAllAfter
                val caller = findHidingCaller(cn.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding component state of ${cn.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }

            hookAllAfter(
                classes,
                arrayOf("getChangedPackages"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                val changed = hookData.result as? ChangedPackages ?: return@hookAllAfter
                val orig = changed.packageNames
                val filtered = orig.filterNot { service.shouldHide(caller, it) }
                val count = orig.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count changed packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = if (filtered.isEmpty()) null else ChangedPackages(changed.sequenceNumber, filtered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getSharedLibraries", "getDeclaredSharedLibraries"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val slice = hookData.result as? ParceledListSlice<SharedLibraryInfo> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { info ->
                    val declaringPkg = runCatching { info.declaringPackage.packageName }.getOrNull()
                    service.shouldHide(caller, declaringPkg)
                }
                var depRemoved = 0
                val safeFiltered = ArrayList<SharedLibraryInfo>(filtered.size)
                for (info in filtered) {
                    val deps = runCatching { info.dependentPackages }.getOrNull()
                    if (deps.isNullOrEmpty() || deps.none { service.shouldHide(caller, it.packageName) }) {
                        safeFiltered.add(info)
                        continue
                    }
                    val visibleDeps = deps.filterNot { service.shouldHide(caller, it.packageName) }
                    val cloned = runCatching {
                        val parcel = android.os.Parcel.obtain()
                        try {
                            info.writeToParcel(parcel, 0)
                            parcel.setDataPosition(0)
                            SharedLibraryInfo.CREATOR.createFromParcel(parcel)
                        } finally {
                            parcel.recycle()
                        }
                    }.getOrNull()
                    val mutated = cloned != null && runCatching {
                        val field = cloned.javaClass.getDeclaredField("mDependentPackages").apply {
                            isAccessible = true
                        }
                        field.set(cloned, ArrayList(visibleDeps))
                        true
                    }.getOrDefault(false)
                    if (mutated && cloned != null) {
                        depRemoved += deps.size - visibleDeps.size
                        safeFiltered.add(cloned)
                    } else {
                        safeFiltered.add(info)
                    }
                }
                val count = (list.size - filtered.size) + depRemoved
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count shared lib entries for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = ParceledListSlice(safeFiltered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("queryInstrumentation"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val slice = hookData.result as? ParceledListSlice<InstrumentationInfo> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { info ->
                    service.shouldHideMultiple(caller, info.packageName, info.targetPackage)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count instrumentation entries for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = ParceledListSlice(filtered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getMimeGroup"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding mime group of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = IllegalArgumentException("Unknown package: $pkg")
            }

            hookAllAfter(
                classes,
                arrayOf("getAppMetadataFd", "getAppMetadataSource"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding app metadata of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = android.os.ParcelableException(
                    PackageManager.NameNotFoundException("Package $pkg unavailable")
                )
            }

            hookAllAfter(
                classes,
                arrayOf("isPackageStateProtected"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding protected state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getDistractingPackageRestrictions"),
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val pkgs = frame.getArgument(1) as? Array<String?> ?: return@hookAllAfter
                val res = hookData.result as? IntArray ?: return@hookAllAfter
                var filtered = 0
                var lastCaller: String? = null
                for (i in pkgs.indices) {
                    if (i >= res.size || res[i] == 0) continue
                    val caller = findHidingCaller(pkgs[i]) ?: continue
                    res[i] = 0
                    lastCaller = caller
                    filtered++
                }
                if (filtered > 0) {
                    logD(TAG) { "@$methodName: cleared $filtered distracting restrictions for $lastCaller" }
                    service.increasePMFilterCount(lastCaller, filtered)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getSigningKeySet"),
            ) { methodName, frame, hookData ->
                if (hookData.result == null) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding signing keyset of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getUidForSharedUser"),
            ) { methodName, frame, hookData ->
                val uid = hookData.result as? Int ?: return@hookAllAfter
                if (uid < 0) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val sharedUser = frame.getArgument(1) as? String ?: return@hookAllAfter
                val pkgs = org.frknkrc44.hma_oss.zygote.util.PackageSettingsUtils.resolvePackageNames(sharedUser)
                if (pkgs.isEmpty()) return@hookAllAfter
                val caller = getPackagesForUidLocal().firstOrNull { c ->
                    pkgs.all { service.shouldHide(c, it) }
                } ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding shared user $sharedUser from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = -1
            }

            hookAllAfter(
                classes,
                arrayOf("getAppOpPermissionPackages", "getUnsuspendablePackagesForUser"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val arr = hookData.result as? Array<String> ?: return@hookAllAfter
                if (arr.isEmpty()) return@hookAllAfter
                val filtered = arr.filterNot { service.shouldHide(caller, it) }
                val count = arr.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getInstallReason"),
            ) { methodName, frame, hookData ->
                val reason = hookData.result as? Int ?: return@hookAllAfter
                if (reason == PackageManager.INSTALL_REASON_UNKNOWN) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding install reason of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = PackageManager.INSTALL_REASON_UNKNOWN
            }

            hookAllAfter(
                classes,
                arrayOf(
                    "getApplicationHiddenSettingAsUser",
                    "getBlockUninstallForUser",
                    "isPackageAvailable",
                    "canRequestPackageInstalls",
                ),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding boolean state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getNameForUid"),
            ) { methodName, frame, hookData ->
                val name = hookData.result as? String ?: return@hookAllAfter
                if (name.isEmpty()) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetUid = frame.getArgument(1) as? Int ?: return@hookAllAfter
                val caller = findHidingCallerForUid(targetUid) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding name for uid $targetUid from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getNamesForUids"),
            ) { methodName, frame, hookData ->
                val callers = getPackagesForUidLocal()
                if (callers.isEmpty()) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val uids = frame.getArgument(1) as? IntArray ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val names = hookData.result as? Array<String?> ?: return@hookAllAfter
                var filteredCount = 0
                for (i in uids.indices) {
                    if (i >= names.size) break
                    val name = names[i]?.takeIf { it.isNotEmpty() } ?: continue
                    val queries = if (name.startsWith("shared:")) {
                        org.frknkrc44.hma_oss.zygote.util.PackageSettingsUtils.resolvePackageNames(
                            name.removePrefix("shared:")
                        ).toTypedArray()
                    } else {
                        arrayOf(name)
                    }
                    if (callers.any { service.shouldHideMultiple(it, *queries) }) {
                        names[i] = null
                        filteredCount++
                    }
                }
                if (filteredCount > 0) {
                    logD(TAG) { "@$methodName: filtered $filteredCount uid names for ${callers.contentToString()}" }
                    service.increasePMFilterCount(callers.first(), filteredCount)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getPreferredPackages"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? MutableList<android.content.pm.PackageInfo> ?: return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count preferred packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getPreferredActivities"),
            ) { methodName, frame, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                val targetPkg = frame.getArgument(3) as? String
                if (targetPkg != null) {
                    if (service.shouldHide(caller, targetPkg)) {
                        @Suppress("UNCHECKED_CAST")
                        (frame.getArgument(1) as? MutableList<*>)?.clear()
                        @Suppress("UNCHECKED_CAST")
                        (frame.getArgument(2) as? MutableList<*>)?.clear()
                        service.increasePMFilterCount(caller)
                        hookData.result = 0
                    }
                    return@hookAllAfter
                }
                @Suppress("UNCHECKED_CAST")
                val outFilters = frame.getArgument(1) as? MutableList<android.content.IntentFilter> ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val outActivities = frame.getArgument(2) as? MutableList<android.content.ComponentName> ?: return@hookAllAfter
                val limit = minOf(outFilters.size, outActivities.size)
                var removed = 0
                for (i in limit - 1 downTo 0) {
                    if (service.shouldHide(caller, outActivities[i].packageName)) {
                        outFilters.removeAt(i)
                        outActivities.removeAt(i)
                        removed++
                    }
                }
                if (removed > 0) {
                    logD(TAG) { "@$methodName: filtered $removed preferred activities for $caller" }
                    service.increasePMFilterCount(caller, removed)
                    hookData.result = outActivities.size
                }
            }
        }
    }

    inline fun applyPackageHiding(
        methodName: String,
        hookData: HookData,
        crossinline findCallingUid: () -> Int?,
        crossinline findTargetApp: () -> String?,
        crossinline findCallingApps: (Int) -> Array<String>?,
        valueForHiding: Any?,
    ) = applyPackageHidingLambda(
        methodName,
        hookData,
        findCallingUid,
        findTargetApp,
        findCallingApps,
    ) { valueForHiding }

    inline fun applyPackageHidingLambda(
        methodName: String,
        hookData: HookData,
        findCallingUid: () -> Int?,
        findTargetApp: () -> String?,
        findCallingApps: (Int) -> Array<String>?,
        generateValueForHiding: () -> Any?,
    ) {
        val callingUid = findCallingUid()
        if (callingUid == null || callingUid == Constants.UID_SYSTEM) return

        val targetApp = findTargetApp() ?: return
        logV(TAG) { "@$methodName incoming query: $callingUid => $targetApp" }
        if (dataHolder.shouldHideFromUid(callingUid, targetApp) == true) {
            hookData.result = generateValueForHiding()
            service.increasePMFilterCount(callingUid)
            logD(TAG) { "@$methodName caller cache: $callingUid, target: $targetApp" }
            return
        }
        val callingApps = findCallingApps(callingUid)
        val caller = callingApps?.firstOrNull { service.shouldHide(it, targetApp) }
        if (caller != null) {
            logD(TAG) { "@$methodName caller: $callingUid $caller, target: $targetApp" }
            hookData.result = generateValueForHiding()
            val last = lastFilteredApp.getAndSet(caller)
            if (last != caller) logI(TAG) { "@$methodName: query from $caller" }
            dataHolder.putShouldHideUidCache(callingUid, caller, targetApp)
            service.increasePMFilterCount(caller)
        }
    }
}
