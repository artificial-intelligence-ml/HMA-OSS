package org.frknkrc44.hma_oss.zygote.hook

import android.app.AppOpsManager
import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.APP_OPS_SERVICE_CLASS

class AppOpsHook : IFrameworkHook {
    override val TAG = "AppOpsHook"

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
                val targetUid = frame.getArgument(1) as? Int ?: return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllAfter

                if (targetUid != callingUid || caller != targetPkg) {
                    logD(TAG) { "@$methodName: hiding $targetPkg (uid=$targetUid) from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.result = AppOpsManager.MODE_ERRORED
                }
            }

            hookAllAfter(
                classes,
                arrayOf("checkOperation", "checkOperationRaw", "noteOperation"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                val args = frame.dumpArgs(skipFirst = true)
                val targetPkg = args.firstOrNull { it is String } as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllAfter

                logD(TAG) { "@$methodName: hiding op probe for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = null
                hookData.result = AppOpsManager.MODE_ERRORED
            }

            hookAllBefore(
                classes,
                arrayOf("startWatchingMode"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllBefore
                val targetPkg = frame.dumpArgs(skipFirst = true).firstOrNull { it is String } as? String
                    ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllBefore

                logD(TAG) { "@$methodName: blocking mode watch for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }
        }
    }
}
