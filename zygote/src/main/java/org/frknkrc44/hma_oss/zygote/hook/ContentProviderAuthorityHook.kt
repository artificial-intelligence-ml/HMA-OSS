package org.frknkrc44.hma_oss.zygote.hook

import android.app.ContentProviderHolder
import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import icu.nullptr.hidemyapplist.common.Utils.getUserFromCallingUid
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.PackageManagerUtils.resolveContentProviderCompat
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils.binderLocalScope
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.CONTENT_PROVIDER_HELPER_CLASS

class ContentProviderAuthorityHook : IFrameworkHook {
    override val TAG = "ContentProviderAuthHook"

    private companion object {
        const val SETTINGS_AUTHORITY = "settings"
        const val SHARED_CALLER = "caller"
        const val SHARED_UID = "callingUid"
        const val SHARED_AUTH = "auth"
        const val SHARED_USER_ID = "userId"
    }

    override fun load() {
        hooker.apply {
            hookBeforeNAfter(
                CONTENT_PROVIDER_HELPER_CLASS,
                "getContentProviderImpl",
                handleAfterThrows = true,
                hookBefore = hookBefore@{ methodName, frame, hookData ->
                    val paramCount = frame.type().parameterCount()
                    if (paramCount <= 2) return@hookBefore hookData.doSkipAfter()
                    val rawAuth = frame.getArgument(2) as? String ?: return@hookBefore hookData.doSkipAfter()
                    val cleanAuth = rawAuth.substringAfterLast('@')
                    if (cleanAuth == SETTINGS_AUTHORITY || cleanAuth == Constants.PROVIDER_AUTHORITY) {
                        return@hookBefore hookData.doSkipAfter()
                    }

                    val callingUid = (if (paramCount > 4) frame.getArgument(4) as? Int else null) ?: Binder.getCallingUid()
                    if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid || callingUid < 0) {
                        return@hookBefore hookData.doSkipAfter()
                    }

                    val caller = getPackagesForUidLocal(callingUid).firstOrNull {
                        service.isHookEnabled(it)
                    } ?: return@hookBefore hookData.doSkipAfter()

                    val authUserId = if ('@' in rawAuth) {
                        rawAuth.substringBefore('@').toIntOrNull()
                    } else if (paramCount > 8) {
                        (frame.getArgument(8) as? Int)?.takeIf { it >= 0 }
                    } else {
                        null
                    }
                    val userId = authUserId ?: getUserFromCallingUid(callingUid)

                    // Block before invoking original so hidden apps are not launched and no connection leaks.
                    val preResolvedPkg = binderLocalScope {
                        runCatching {
                            pms.resolveContentProviderCompat(cleanAuth, 0L, userId)?.packageName
                        }.getOrNull()
                    }
                    if (preResolvedPkg != null && service.shouldHide(caller, preResolvedPkg)) {
                        logD(TAG) { "@$methodName: pre-blocking authority $cleanAuth ($preResolvedPkg) from $caller" }
                        dataHolder.putShouldHideUidCache(callingUid, caller, preResolvedPkg)
                        service.increasePMFilterCount(caller)
                        hookData.result = null
                        return@hookBefore hookData.doSkipAfter()
                    }

                    hookData.sharedData[SHARED_CALLER] = caller
                    hookData.sharedData[SHARED_UID] = callingUid
                    hookData.sharedData[SHARED_AUTH] = cleanAuth
                    hookData.sharedData[SHARED_USER_ID] = userId
                },
                hookAfter = hookAfter@{ methodName, _, hookData ->
                    val caller = hookData.sharedData[SHARED_CALLER] as? String ?: return@hookAfter
                    val callingUid = hookData.sharedData[SHARED_UID] as? Int ?: return@hookAfter
                    val cleanAuth = hookData.sharedData[SHARED_AUTH] as? String ?: return@hookAfter
                    val userId = hookData.sharedData[SHARED_USER_ID] as? Int ?: return@hookAfter

                    val holder = hookData.result as? ContentProviderHolder
                    val targetPkg = holder?.info?.packageName ?: run {
                        if (hookData.throwable == null) return@hookAfter
                        binderLocalScope {
                            runCatching {
                                pms.resolveContentProviderCompat(cleanAuth, 0L, userId)?.packageName
                            }.getOrNull()
                        }
                    } ?: return@hookAfter

                    if (service.shouldHide(caller, targetPkg)) {
                        logD(TAG) { "@$methodName: hiding authority $cleanAuth ($targetPkg) from $caller" }
                        dataHolder.putShouldHideUidCache(callingUid, caller, targetPkg)
                        service.increasePMFilterCount(caller)
                        hookData.throwable = null
                        hookData.result = null
                    }
                },
            )
        }
    }
}
