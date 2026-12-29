package org.frknkrc44.hma_oss.zygote.hook

import android.content.om.OverlayInfo
import android.os.ServiceManager
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.callMethod
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.OVERLAY_MANAGER_SERVICE_CLASS

class OverlayManagerHook : IFrameworkHook {
    override val TAG = "OverlayManagerHook"

    private fun extractOverlayPkg(info: Any?): String? {
        if (info == null) return null
        return runCatching { callMethod(info, "getPackageName") as? String }.getOrNull()
            ?: runCatching { getObjectField(info, "packageName") as? String }.getOrNull()
    }

    private fun extractTargetPkg(info: Any?): String? {
        if (info == null) return null
        return runCatching { callMethod(info, "getTargetPackageName") as? String }.getOrNull()
            ?: runCatching { getObjectField(info, "targetPackageName") as? String }.getOrNull()
    }

    override fun load() {
        val stubClass = runCatching { ServiceManager.getService("overlay")?.javaClass?.name }.getOrNull()
        val classes = listOfNotNull(stubClass, OVERLAY_MANAGER_SERVICE_CLASS, "${OVERLAY_MANAGER_SERVICE_CLASS}\$1")
            .distinct()
            .toTypedArray()

        hooker.apply {
            hookAllAfter(
                classes,
                arrayOf("getOverlayInfosForTarget"),
            ) { methodName, frame, hookData ->
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val hidingCaller = findHidingCaller(targetPkg)
                if (hidingCaller != null) {
                    logD(TAG) { "@$methodName: hiding overlays for target $targetPkg from $hidingCaller" }
                    service.increasePMFilterCount(hidingCaller)
                    hookData.result = emptyList<OverlayInfo>()
                    return@hookAllAfter
                }

                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, extractOverlayPkg(it)) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count overlay infos for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getOverlayInfo", "getOverlayInfoByIdentifier"),
            ) { methodName, _, hookData ->
                val info = hookData.result ?: return@hookAllAfter
                val overlayPkg = extractOverlayPkg(info)
                val targetPkg = extractTargetPkg(info)
                val caller = findHidingCallerForMultiple(
                    arrayOf(overlayPkg, targetPkg)
                ) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding overlay $overlayPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getAllOverlays"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val map = hookData.result as? Map<String, List<Any?>> ?: return@hookAllAfter
                val out = LinkedHashMap<String, List<Any?>>()
                var filteredCount = 0
                for ((targetPkg, list) in map) {
                    if (service.shouldHide(caller, targetPkg)) {
                        filteredCount += list.size.coerceAtLeast(1)
                        continue
                    }
                    val filteredList = list.filterNot { service.shouldHide(caller, extractOverlayPkg(it)) }
                    filteredCount += list.size - filteredList.size
                    if (filteredList.isNotEmpty()) {
                        out[targetPkg] = filteredList
                    }
                }
                if (filteredCount > 0) {
                    logD(TAG) { "@$methodName: filtered $filteredCount overlay entries for $caller" }
                    service.increasePMFilterCount(caller, filteredCount)
                    hookData.result = out
                }
            }
        }
    }
}
