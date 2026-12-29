package org.frknkrc44.hma_oss.zygote.hook

import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import icu.nullptr.hidemyapplist.common.settings_presets.ReplacementItem
import org.frknkrc44.hma_oss.zygote.service.UserService
import org.frknkrc44.hma_oss.zygote.util.Logcat.logI
import org.frknkrc44.hma_oss.zygote.util.PackageSettingsUtils.getPackagesForUid
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils.binderLocalScope

interface IFrameworkHook {
    @Suppress("PropertyName")
    val TAG: String

    val service get() = UserService.service!!
    val hooker get() = service.hooker
    val dataHolder get() = service.dataHolder
    val pms get() = service.pms
    val pmn get() = service.pmn
    val config get() = service.getConfig()
    val systemApps get() = service.systemApps

    fun getEnabledSettingsPresets(caller: String) =
        config.scope[caller]?.applySettingsPresets.orEmpty()

    fun load()

    fun loadWithMessage() {
        logI(TAG) { "Load hook" }

        load()
    }

    fun getPackagesForUidLocal(callingUid: Int = Binder.getCallingUid()): Array<String> {
        if (callingUid == Constants.UID_SYSTEM) return arrayOf()

        return service.dataHolder.getOrPutUidPackageCache(callingUid) {
            binderLocalScope { getPackagesForUid(callingUid) }
        }
    }

    fun findHidingCaller(
        targetApp: String?,
        callingUid: Int = Binder.getCallingUid(),
    ): String? {
        if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid || targetApp.isNullOrEmpty()) {
            return null
        }

        if (dataHolder.shouldHideFromUid(callingUid, targetApp) == true) {
            return dataHolder.findCallerByUid(callingUid)
        }

        val callingApps = getPackagesForUidLocal(callingUid)
        val caller = callingApps.firstOrNull { service.shouldHide(it, targetApp) } ?: return null
        dataHolder.putShouldHideUidCache(callingUid, caller, targetApp)
        return caller
    }

    fun findHidingCallerForMultiple(
        targets: Array<out String?>,
        callingUid: Int = Binder.getCallingUid(),
    ): String? {
        if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid || targets.isEmpty()) {
            return null
        }

        for (target in targets) {
            val caller = findHidingCaller(target, callingUid)
            if (caller != null) return caller
        }
        return null
    }

    /**
     * Returns the hiding caller only when [targetUid] maps to at least one package
     * and every package sharing that UID should be hidden from that caller.
     */
    fun findHidingCallerForUid(
        targetUid: Int,
        callingUid: Int = Binder.getCallingUid(),
    ): String? {
        if (callingUid == Constants.UID_SYSTEM || callingUid == service.appUid || targetUid < 0 || targetUid == callingUid) {
            return null
        }

        val targets = getPackagesForUidLocal(targetUid)
        if (targets.isEmpty()) return null

        val callingApps = getPackagesForUidLocal(callingUid)
        if (callingApps.isEmpty()) return null

        val caller = callingApps.firstOrNull { c ->
            targets.all { pkg -> service.shouldHide(c, pkg) }
        } ?: return null

        targets.forEach { pkg -> dataHolder.putShouldHideUidCache(callingUid, caller, pkg) }
        return caller
    }

    fun handleSettings(caller: String, replacementItem: ReplacementItem): ReplacementItem? = null
}
