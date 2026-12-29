package org.frknkrc44.hma_oss.zygote.hook

import android.content.SyncAdapterType
import android.content.SyncInfo
import icu.nullptr.hidemyapplist.common.Utils.getCallingUser
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.PackageManagerUtils.resolveContentProviderCompat
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils.binderLocalScope
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.callMethod
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.SYNC_MANAGER_CLASS

class SyncManagerHook : IFrameworkHook {
    override val TAG = "SyncManagerHook"

    override fun load() {
        hooker.apply {
            hookAfter(
                SYNC_MANAGER_CLASS,
                "getSyncAdapterTypes",
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAfter

                @Suppress("UNCHECKED_CAST")
                val result = hookData.result as? Array<SyncAdapterType> ?: return@hookAfter

                val filtered = result.filterNot {
                    val packageName = callMethod(it, "getPackageName") as? String
                    service.shouldHide(caller, packageName)
                }

                val filterCount = result.size - filtered.size
                if (filterCount > 0) {
                    hookData.result = filtered.toTypedArray()
                    logD(TAG) { "@$methodName: $filterCount entries hidden from $caller" }
                    service.increasePMFilterCount(caller, filterCount)
                }
            }

            // getCurrentSyncs / getCurrentSyncsAsUser live on ContentService, and SyncInfo.authority is a public field.
            hookAllAfter(
                arrayOf("com.android.server.content.ContentService"),
                arrayOf("getCurrentSyncs", "getCurrentSyncsAsUser"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter

                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val userId = getCallingUser()
                val filtered = list.filterNot { info ->
                    val authority = (info as? SyncInfo)?.authority ?: return@filterNot false
                    val pkg = binderLocalScope {
                        runCatching {
                            pms.resolveContentProviderCompat(authority, 0L, userId)?.packageName
                        }.getOrNull()
                    }
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    hookData.result = filtered
                    logD(TAG) { "@$methodName: $count current syncs hidden from $caller" }
                    service.increasePMFilterCount(caller, count)
                }
            }
        }
    }
}
