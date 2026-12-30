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

            // startOperation(IBinder token, int code, int uid, String packageName, String attributionTag, ...)
            hookAllAfter(
                classes,
                arrayOf("startOperation"),
                handleAfterThrows = true,
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                val paramCount = frame.type().parameterCount()
                if (paramCount <= 4) return@hookAllAfter
                val opCode = (frame.getArgument(2) as? Int)?.takeIf { it >= 0 } ?: return@hookAllAfter
                val targetPkg = frame.getArgument(4) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllAfter
                val attributionTag = if (paramCount > 5) frame.getArgument(5) as? String else null
                val ctor = syncNotedAppOpCtor ?: return@hookAllAfter
                val denied = runCatching {
                    ctor.newInstance(AppOpsManager.MODE_ERRORED, opCode, attributionTag, targetPkg)
                }.getOrNull() ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding startOperation for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = null
                hookData.result = denied
            }

            // noteProxyOperation(int code, AttributionSource attributionSource, ...)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                hookAllAfter(
                    classes,
                    arrayOf("noteProxyOperation"),
                    handleAfterThrows = true,
                ) { methodName, frame, hookData ->
                    val callingUid = Binder.getCallingUid()
                    if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                    val paramCount = frame.type().parameterCount()
                    if (paramCount <= 2) return@hookAllAfter
                    val opCode = (frame.getArgument(1) as? Int)?.takeIf { it >= 0 } ?: return@hookAllAfter
                    var src = frame.getArgument(2) as? android.content.AttributionSource ?: return@hookAllAfter
                    var hiddenPkg: String? = null
                    var hiddenTag: String? = null
                    var caller: String? = null
                    var depth = 0
                    while (depth++ < 16) {
                        val pkg = src.packageName
                        val found = findHidingCaller(pkg, callingUid)
                        if (found != null) {
                            hiddenPkg = pkg
                            hiddenTag = src.attributionTag
                            caller = found
                            break
                        }
                        src = src.next ?: break
                    }
                    if (caller == null || hiddenPkg == null) return@hookAllAfter
                    val ctor = syncNotedAppOpCtor ?: return@hookAllAfter
                    val denied = runCatching {
                        ctor.newInstance(AppOpsManager.MODE_ERRORED, opCode, hiddenTag, hiddenPkg)
                    }.getOrNull() ?: return@hookAllAfter
                    logD(TAG) { "@$methodName: hiding noteProxyOperation for $hiddenPkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.throwable = null
                    hookData.result = denied
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getOpsForPackage"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg, callingUid) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding ops for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getUidOps"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetUid = frame.getArgument(1) as? Int ?: return@hookAllAfter
                val caller = findHidingCallerForUid(targetUid, callingUid) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding ops for uid $targetUid from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getPackagesForOps"),
            ) { methodName, _, hookData ->
                val callingUid = Binder.getCallingUid()
                if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid) return@hookAllAfter
                val caller = getPackagesForUidLocal(callingUid).firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { entry ->
                    if (entry == null) return@filterNot false
                    val pkg = runCatching {
                        org.frknkrc44.hma_oss.zygote.util.ZLUtils.callMethod(entry, "getPackageName") as? String
                    }.getOrNull()
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count package ops for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }
        }
    }
}
