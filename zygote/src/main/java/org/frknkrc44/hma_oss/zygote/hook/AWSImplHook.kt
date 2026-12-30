package org.frknkrc44.hma_oss.zygote.hook

import android.appwidget.AppWidgetProviderInfo
import android.content.pm.ParceledListSlice
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.APP_WIDGET_SERVICE_IMPL_CLASS

class AWSImplHook : IFrameworkHook {
    override val TAG = "AWSImplHook"

    override fun load() {
        val classes = arrayOf(APP_WIDGET_SERVICE_IMPL_CLASS)
        hooker.apply {
            hookAllAfter(
                classes,
                arrayOf("getInstalledProvidersForProfile", "getInstalledProvidersForPackage"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter

                when (val result = hookData.result) {
                    is ParceledListSlice<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        val out = result.list as? List<AppWidgetProviderInfo> ?: return@hookAllAfter
                        if (out.isEmpty()) return@hookAllAfter
                        val filtered = out.filterNot { info ->
                            service.shouldHide(caller, info.provider.packageName)
                        }
                        val filteredEntryCount = out.size - filtered.size
                        if (filteredEntryCount > 0) {
                            logD(TAG) {
                                "@$methodName: $filteredEntryCount entries filtered from $caller"
                            }
                            hookData.result = ParceledListSlice(filtered)
                            service.increasePMFilterCount(caller, filteredEntryCount)
                        }
                    }
                    is List<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        val out = result as? List<AppWidgetProviderInfo> ?: return@hookAllAfter
                        if (out.isEmpty()) return@hookAllAfter
                        val filtered = out.filterNot { info ->
                            service.shouldHide(caller, info.provider.packageName)
                        }
                        val filteredEntryCount = out.size - filtered.size
                        if (filteredEntryCount > 0) {
                            logD(TAG) {
                                "@$methodName: $filteredEntryCount entries filtered from $caller"
                            }
                            hookData.result = filtered
                            service.increasePMFilterCount(caller, filteredEntryCount)
                        }
                    }
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getAppWidgetInfo"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? AppWidgetProviderInfo ?: return@hookAllAfter
                val caller = findHidingCaller(info.provider.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding widget info of ${info.provider.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                classes,
                arrayOf("getAppWidgetIds"),
            ) { methodName, frame, hookData ->
                val ids = hookData.result as? IntArray ?: return@hookAllAfter
                if (ids.isEmpty()) return@hookAllAfter
                val cn = (1 ..< frame.type().parameterCount()).firstNotNullOfOrNull {
                    with(org.frknkrc44.hma_oss.zygote.util.ZLUtils) {
                        frame.getArgument(it) as? android.content.ComponentName
                    }
                } ?: return@hookAllAfter
                val caller = findHidingCaller(cn.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding widget ids of ${cn.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = IntArray(0)
            }

            hookAllAfter(
                classes,
                arrayOf("isBoundWidgetPackage"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val paramCount = frame.type().parameterCount()
                if (paramCount <= 1) return@hookAllAfter
                val pkg = with(org.frknkrc44.hma_oss.zygote.util.ZLUtils) {
                    frame.getArgument(1) as? String
                } ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding bound widget package $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }
        }
    }
}
