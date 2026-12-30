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
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding notification state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                classes,
                arrayOf("getNotificationChannelsForPackage"),
            ) { methodName, frame, hookData ->
                if (hookData.result == null) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding channels of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = when (hookData.result) {
                    is android.content.pm.ParceledListSlice<*> ->
                        android.content.pm.ParceledListSlice(emptyList<Any>())
                    else -> emptyList<Any>()
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getEnabledNotificationListenerPackages"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<String> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, it) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count listener packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getActiveNotifications", "getActiveNotificationsWithAttribution"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                when (val res = hookData.result) {
                    is android.content.pm.ParceledListSlice<*> -> {
                        val list = res.list
                        if (list.isEmpty()) return@hookAllAfter
                        val filtered = list.filterNot { item ->
                            val sbn = item as? android.service.notification.StatusBarNotification
                                ?: return@filterNot false
                            service.shouldHideMultiple(caller, sbn.packageName, sbn.opPkg)
                        }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count active notifications for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = android.content.pm.ParceledListSlice(filtered)
                        }
                    }
                    is Array<*> -> {
                        val arr = res.filterIsInstance<android.service.notification.StatusBarNotification>()
                        if (arr.size != res.size || arr.isEmpty()) return@hookAllAfter
                        val filtered = arr.filterNot { sbn ->
                            service.shouldHideMultiple(caller, sbn.packageName, sbn.opPkg)
                        }
                        val count = arr.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count active notifications for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = filtered.toTypedArray()
                        }
                    }
                }
            }
        }
    }
}
