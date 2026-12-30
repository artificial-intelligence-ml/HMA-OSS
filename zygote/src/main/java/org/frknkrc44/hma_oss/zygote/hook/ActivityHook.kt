package org.frknkrc44.hma_oss.zygote.hook

import android.content.Intent
import android.content.pm.ResolveInfo
import android.os.Build
import icu.nullptr.hidemyapplist.common.Constants
import icu.nullptr.hidemyapplist.common.Utils.getPackageName
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.firstOrNullWithType
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.firstWithType
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.Logcat.logV
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getStaticIntField
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.thisObject
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ACTIVITY_STARTER_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.COMPUTER_ENGINE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_MANAGER_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PMS_COMPUTER_ENGINE_CLASS

class ActivityHook : IFrameworkHook {
    override val TAG = "ActivityHook"

    companion object {
        private val fakeReturnCode by lazy {
            getStaticIntField(
                "android.app.ActivityManager",
                "START_CLASS_NOT_FOUND",
            )
        }
    }

    override fun load() {
        hooker.apply {
            val aPRFClazz = when(Build.VERSION.SDK_INT) {
                Build.VERSION_CODES.Q, Build.VERSION_CODES.R -> PACKAGE_MANAGER_SERVICE_CLASS
                Build.VERSION_CODES.S, Build.VERSION_CODES.S_V2 -> PMS_COMPUTER_ENGINE_CLASS
                else -> COMPUTER_ENGINE_CLASS
            }

            hookAfter(
                aPRFClazz,
                "applyPostResolutionFilter",
            ) { methodName, frame, hookData ->
                @Suppress("UNCHECKED_CAST") // I know what I do
                val list = hookData.result as? List<ResolveInfo>
                if (list.isNullOrEmpty()) return@hookAfter

                val callingUid = frame.dumpArgs().firstWithType<Int>()
                if (callingUid == Constants.UID_SYSTEM) return@hookAfter

                val callingApps = getPackagesForUidLocal(callingUid)
                val caller = callingApps.firstOrNull { service.isHookEnabled(it) }
                if (caller != null) {
                    logV(TAG) { "@$methodName: $caller requested a resolve info" }

                    val filteredList = list.filter { resolveInfo ->
                        val targetApp = resolveInfo.getPackageName()

                        logV(TAG) { "@$methodName: Checking $targetApp for $caller" }

                        (!service.shouldHideActivityLaunch(caller, targetApp)).apply {
                            if (!this) {
                                logD(TAG) { "@$methodName: insecure query from $caller, target: $targetApp" }
                            }
                        }
                    }

                    val removed = list.size - filteredList.size
                    if (removed > 0) {
                        hookData.result = filteredList

                        // one ui uses the list it passed in instead of the returned one,
                        // so drop the entries from that object too
                        try {
                            (list as? MutableList<ResolveInfo>)?.retainAll(filteredList.toSet())
                        } catch (_: UnsupportedOperationException) {}

                        service.increasePMFilterCount(caller, removed)
                    }
                }
            }

            // Always guard explicit component launches against non-exported SecurityException vs ActivityNotFoundException oracles.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                hookBefore(
                    ACTIVITY_STARTER_CLASS,
                    "executeRequest",
                ) { _, frame, hookData ->
                    val request = frame.getArgument(1) ?: return@hookBefore
                    val intent = getObjectField(request, "intent") as? Intent ?: return@hookBefore
                    val targetApp = intent.component?.packageName ?: intent.`package` ?: return@hookBefore
                    val directCaller = getObjectField(request, "callingPackage") as? String
                    val caller = directCaller?.takeIf { service.shouldHideActivityLaunch(it, targetApp) }
                        ?: runCatching {
                            val uid = org.frknkrc44.hma_oss.zygote.util.ZLUtils.getIntField(request, "callingUid")
                            getPackagesForUidLocal(uid).firstOrNull { service.shouldHideActivityLaunch(it, targetApp) }
                        }.getOrNull()
                        ?: return@hookBefore

                    logD(TAG) { "@executeRequest: insecure query from $caller, target: ${intent.component ?: targetApp}" }
                    hookData.result = fakeReturnCode
                    service.increaseALFilterCount(caller)
                }
            } else {
                hookBefore(
                    ACTIVITY_STARTER_CLASS,
                    "startActivity",
                ) { _, frame, hookData ->
                    val args = frame.dumpArgs()
                    val caller = args.firstOrNullWithType<String>() ?: return@hookBefore
                    val intent = args.firstOrNullWithType<Intent>() ?: return@hookBefore
                    val targetApp = intent.component?.packageName ?: return@hookBefore

                    if (service.shouldHideActivityLaunch(caller, targetApp)) {
                        logD(TAG) { "@startActivity: insecure query from $caller, target: ${intent.component}" }
                        hookData.result = fakeReturnCode
                        service.increaseALFilterCount(caller)
                    }
                }
            }

            if (!isHookAvailable(ACTIVITY_STARTER_CLASS, "executeRequest") &&
                !isHookAvailable(ACTIVITY_STARTER_CLASS, "startActivity")) {
                hookBefore(
                    ACTIVITY_STARTER_CLASS,
                    "execute",
                ) { _, frame, hookData ->
                    val request = getObjectField(frame.thisObject, "mRequest") ?: return@hookBefore
                    val caller = getObjectField(request, "callingPackage") as? String ?: return@hookBefore
                    val intent = getObjectField(request, "intent") as? Intent ?: return@hookBefore
                    val targetApp = intent.component?.packageName ?: return@hookBefore

                    if (service.shouldHideActivityLaunch(caller, targetApp)) {
                        logD(TAG) { "@execute: insecure query from $caller, target: ${intent.component}" }
                        hookData.result = fakeReturnCode
                        service.increaseALFilterCount(caller)
                    }
                }
            }
        }
    }
}
