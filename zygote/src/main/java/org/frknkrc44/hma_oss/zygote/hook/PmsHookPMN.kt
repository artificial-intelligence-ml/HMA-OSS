package org.frknkrc44.hma_oss.zygote.hook

import android.os.Build
import android.os.RemoteException
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.PackageSettingsUtils.resolvePackageNames
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument

class PmsHookPMN : IFrameworkHook {
    override val TAG = "PmnHook"

    override fun load() {
        val pmnClassName = pmn?.javaClass?.name ?: return

        hooker.apply {
            hookAfter(
                pmnClassName,
                "getNamesForUids",
            ) { methodName, frame, hookData ->
                val callers = getPackagesForUidLocal()
                if (callers.isEmpty()) return@hookAfter

                val uids = frame.getArgument(1) as? IntArray ?: return@hookAfter

                @Suppress("UNCHECKED_CAST")
                val names = hookData.result as? Array<String?> ?: return@hookAfter

                logD(TAG) {
                    "@$methodName: ${callers.contentToString()} requested info, " +
                            "uids: ${uids.contentToString()}, " +
                            "names: ${names.contentToString()}"
                }

                val applyNull = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

                var filteredEntryCount = 0
                for (i in uids.indices) {
                    if (i >= names.size) break
                    val name = names[i]?.takeIf { it.isNotEmpty() } ?: continue
                    val queries = if (name.startsWith("shared:")) {
                        resolvePackageNames(name.removePrefix("shared:")).toTypedArray()
                    } else arrayOf(name)
                    if (callers.any { service.shouldHideMultiple(it, *queries) }) {
                        names[i] = if (applyNull) null else ""
                        filteredEntryCount++
                    }
                }

                if (filteredEntryCount > 0) {
                    logD(TAG) {
                        "@$methodName: $filteredEntryCount entries filtered " +
                            "from ${callers.contentToString()}"
                    }

                    service.increasePMFilterCount(callers.first(), filteredEntryCount)
                }
            }

            hookAfter(
                pmnClassName,
                "getVersionCodeForPackage",
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAfter
                val caller = findHidingCaller(pkg) ?: return@hookAfter
                logD(TAG) { "@$methodName: hiding $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = null
                hookData.result = 0L
            }

            hookAfter(
                pmnClassName,
                "getTargetSdkVersionForPackage",
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAfter
                val caller = findHidingCaller(pkg) ?: return@hookAfter
                logD(TAG) { "@$methodName: hiding $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = RemoteException("Couldn't get targetSdkVersion for package $pkg")
            }

            hookAfter(
                pmnClassName,
                "isPackageDebuggable",
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAfter
                val caller = findHidingCaller(pkg) ?: return@hookAfter
                logD(TAG) { "@$methodName: hiding $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = RemoteException("Couldn't get debug flag for package $pkg")
            }

            hookAfter(
                pmnClassName,
                "isAudioPlaybackCaptureAllowed",
            ) { methodName, frame, hookData ->
                @Suppress("UNCHECKED_CAST")
                val pkgs = frame.getArgument(1) as? Array<String?> ?: return@hookAfter
                val results = hookData.result as? BooleanArray ?: return@hookAfter
                var filtered = 0
                var lastCaller: String? = null
                for (i in pkgs.indices) {
                    if (i >= results.size || !results[i]) continue
                    val caller = findHidingCaller(pkgs[i]) ?: continue
                    results[i] = false
                    lastCaller = caller
                    filtered++
                }
                if (filtered > 0) {
                    logD(TAG) { "@$methodName: $filtered entries hidden from $lastCaller" }
                    service.increasePMFilterCount(lastCaller, filtered)
                }
            }

            hookAfter(
                pmnClassName,
                "getLocationFlags",
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAfter
                val caller = findHidingCaller(pkg) ?: return@hookAfter
                logD(TAG) { "@$methodName: hiding $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = RemoteException("Couldn't get ApplicationInfo for package $pkg")
            }

            hookAfter(
                pmnClassName,
                "hasSha256SigningCertificate",
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAfter
                val caller = findHidingCaller(pkg) ?: return@hookAfter
                logD(TAG) { "@$methodName: hiding $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAfter(
                pmnClassName,
                "getPackageUid",
            ) { methodName, frame, hookData ->
                val pkg = frame.getArgument(1) as? String ?: return@hookAfter
                val caller = findHidingCaller(pkg) ?: return@hookAfter
                logD(TAG) { "@$methodName: hiding $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = -1
            }
        }
    }
}
