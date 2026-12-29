package org.frknkrc44.hma_oss.zygote.hook

import android.app.AppOpsManager
import android.app.SyncNotedAppOp
import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.returnType
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.APP_OPS_SERVICE_CLASS

class AppOpsHook : IFrameworkHook {
    override val TAG = "AppOpsHook"

    // Hidden AOSP constructor: SyncNotedAppOp(int opMode, int opCode, @Nullable String attributionTag, @NonNull String packageName)
    private val syncNotedAppOpCtor by lazy {
        runCatching {
            SyncNotedAppOp::class.java.getDeclaredConstructor(
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
                String::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    override fun load() {
        val classes = arrayOf(APP_OPS_SERVICE_CLASS)

        hooker.apply {
            // IAppOpsService.checkPackage(int uid, String packageName) returns MODE_ALLOWED or MODE_ERRORED
            hookAllAfter(
                classes,
                arrayOf("checkPackage"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val targetUid = frame.getArgument(1) as? Int ?: return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllAfter

                if (targetUid != callingUid || caller != targetPkg) {
                    logD(TAG) { "@$methodName: hiding $targetPkg (uid=$targetUid) from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.result = AppOpsManager.MODE_ERRORED
                }
            }

            // checkOperation / checkOperationRaw return int; noteOperation returns SyncNotedAppOp (API 30+).
            hookAllAfter(
                classes,
                arrayOf("checkOperation", "checkOperationRaw", "noteOperation"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                val paramCount = frame.type().parameterCount()
                if (paramCount <= 3) return@hookAllAfter
                val targetPkg = frame.getArgument(3) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllAfter

                if (frame.returnType == Int::class.javaPrimitiveType) {
                    logD(TAG) { "@$methodName: hiding op probe for $targetPkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.throwable = null
                    hookData.result = AppOpsManager.MODE_ERRORED
                } else {
                    val opCode = (frame.getArgument(1) as? Int)?.takeIf { it >= 0 } ?: return@hookAllAfter
                    val attributionTag = if (paramCount > 4) frame.getArgument(4) as? String else null
                    val ctor = syncNotedAppOpCtor ?: return@hookAllAfter
                    val denied = runCatching {
                        ctor.newInstance(AppOpsManager.MODE_ERRORED, opCode, attributionTag, targetPkg)
                    }.getOrNull() ?: return@hookAllAfter
                    logD(TAG) { "@$methodName: hiding op probe for $targetPkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.throwable = null
                    hookData.result = denied
                }
            }

            hookAllBefore(
                classes,
                arrayOf("startWatchingMode"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllBefore
                if (frame.type().parameterCount() <= 2) return@hookAllBefore
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllBefore

                logD(TAG) { "@$methodName: blocking mode watch for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }
        }
    }
}
