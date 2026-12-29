package org.frknkrc44.hma_oss.zygote.hook

import android.content.ComponentName
import android.os.ServiceManager
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument

class NotificationManagerHook : IFrameworkHook {
    override val TAG = "NotificationManagerHook"

    override fun load() {
        val stubClass = runCatching { ServiceManager.getService("notification")?.javaClass?.name }.getOrNull()
            ?: return
        val classes = arrayOf(stubClass)

        hooker.apply {
            hookAllAfter(
                classes,
                arrayOf("getEnabledNotificationListeners"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<ComponentName> ?: return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count notification listeners for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                classes,
                arrayOf("isNotificationListenerAccessGranted", "isNotificationListenerAccessGrantedForUser"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val cn = frame.getArgument(1) as? ComponentName ?: return@hookAllAfter
                val caller = findHidingCaller(cn.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding listener ${cn.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("areNotificationsEnabledForPackage", "isNotificationPolicyAccessGrantedForPackage"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding notification state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }
        }
    }
}
