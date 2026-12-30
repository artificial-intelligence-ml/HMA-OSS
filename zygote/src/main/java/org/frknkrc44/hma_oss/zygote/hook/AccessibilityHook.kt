package org.frknkrc44.hma_oss.zygote.hook

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ParceledListSlice
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import icu.nullptr.hidemyapplist.common.Utils.getCallingUser
import icu.nullptr.hidemyapplist.common.Utils.getPackageName
import icu.nullptr.hidemyapplist.common.settings_presets.AccessibilityPreset
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.returnType
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ACCESSIBILITY_SERVICE_CLASS
import java.util.concurrent.ConcurrentHashMap

class AccessibilityHook : IFrameworkHook {
    override val TAG = "AccessibilityHook"

    private val globalUserIds = arrayOf(-2, -3)
    private val allowedUserIds get() = arrayOf(getCallingUser()) + globalUserIds

    private val userClients = ConcurrentHashMap<Int, MutableSet<IBinder>>()
    private val globalClients: MutableSet<IBinder> = ConcurrentHashMap.newKeySet()

    override fun load() {
        hooker.apply {
            hookAfter(
                ACCESSIBILITY_SERVICE_CLASS,
                "getInstalledAccessibilityServiceList",
            ) { methodName, _, hookData ->
                val callingApps = getPackagesForUidLocal()
                if (callingApps.isEmpty()) return@hookAfter

                @Suppress("UNCHECKED_CAST")
                val returnedList = hookData.result as? List<AccessibilityServiceInfo> ?: return@hookAfter

                val caller = callingApps.firstOrNull { callerIsSpoofed(it) }
                    ?: callingApps.firstOrNull { service.isHookEnabled(it) }
                    ?: return@hookAfter

                val newList = returnedList.filterNot { accInfo ->
                    service.shouldHide(caller, accInfo.resolveInfo.getPackageName())
                }

                val count = returnedList.size - newList.size
                if (count > 0) {
                    logD(TAG) { "@$methodName returning filtered list for ${callingApps.contentToString()}" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = newList
                }
            }

            hookAfter(
                ACCESSIBILITY_SERVICE_CLASS,
                "getEnabledAccessibilityServiceList",
            ) { methodName, frame, hookData ->
                val callingApps = getPackagesForUidLocal()
                if (callingApps.isEmpty()) return@hookAfter

                val spoofedCaller = callingApps.firstOrNull { callerIsSpoofed(it) }
                if (spoofedCaller != null) {
                    logD(TAG) { "@$methodName returning empty list for ${callingApps.contentToString()}" }

                    val returnedList = java.util.ArrayList<AccessibilityServiceInfo>()
                    hookData.result = if ("Parcel" in frame.returnType.simpleName) {
                        ParceledListSlice(returnedList)
                    } else {
                        returnedList
                    }
                    return@hookAfter
                }

                val caller = callingApps.firstOrNull { service.isHookEnabled(it) } ?: return@hookAfter
                @Suppress("UNCHECKED_CAST")
                val origList = when (val res = hookData.result) {
                    is ParceledListSlice<*> -> res.list as? List<AccessibilityServiceInfo>
                    is List<*> -> res as? List<AccessibilityServiceInfo>
                    else -> null
                } ?: return@hookAfter
                val filtered = origList.filterNot { accInfo ->
                    service.shouldHide(caller, accInfo.resolveInfo.getPackageName())
                }
                val count = origList.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName filtered $count enabled services for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = if ("Parcel" in frame.returnType.simpleName) {
                        ParceledListSlice(filtered)
                    } else {
                        filtered
                    }
                }
            }

            @Suppress("FoldInitializerAndIfToElvis")
            hookBefore(
                ACCESSIBILITY_SERVICE_CLASS,
                "addClient",
            ) { _, frame, hookData ->
                val args = frame.dumpArgs()
                val callback = args[1]
                if (callback == null) return@hookBefore

                val userId = args[2] as Int
                if (userId !in allowedUserIds) return@hookBefore

                val caller = getPackagesForUidLocal().firstOrNull { callerIsSpoofed(it) }
                if (caller != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        (callback as? IInterface)?.asBinder()?.let {
                            try {
                                it.linkToDeath({ getClients(userId).remove(it) }, 0)
                                getClients(userId).add(it)
                            } catch (_: Throwable) {}
                        }
                    }

                    hookData.result = 0L
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("FoldInitializerAndIfToElvis")
                hookAfter(
                    ACCESSIBILITY_SERVICE_CLASS,
                    "removeClient",
                    handleAfterThrows = true,
                ) { _, frame, hookData ->
                    val args = frame.dumpArgs()
                    val callback = args[1]
                    if (callback == null) return@hookAfter

                    val userId = args[2] as Int
                    if (userId !in allowedUserIds) return@hookAfter

                    val caller = getPackagesForUidLocal().firstOrNull { caller ->
                        callerIsSpoofed(caller) && (callback as? IInterface)?.asBinder()?.let {
                            getClients(userId).remove(it)
                        } ?: false
                    }
                    if (caller != null) {
                        hookData.throwable = null
                        hookData.result = true
                    }
                }
            }
        }
    }

    private fun getClients(userId: Int): MutableSet<IBinder> {
        return if (userId in globalUserIds) {
            globalClients
        } else {
            userClients.computeIfAbsent(userId) { ConcurrentHashMap.newKeySet() }
        }
    }

    private fun callerIsSpoofed(caller: String) =
        getEnabledSettingsPresets(caller).contains(AccessibilityPreset.NAME)
}
