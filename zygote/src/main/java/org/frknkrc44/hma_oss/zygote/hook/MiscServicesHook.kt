package org.frknkrc44.hma_oss.zygote.hook

import android.app.AlarmManager
import android.app.WallpaperInfo
import android.content.ComponentName
import android.os.Build
import android.os.LocaleList
import android.os.Process
import android.os.ServiceManager
import android.view.textservice.SpellCheckerInfo
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.callMethod
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.APP_HIBERNATION_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.LOCALE_MANAGER_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PRINT_MANAGER_IMPL_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ROLE_MANAGER_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.TEXT_SERVICES_MANAGER_CLASS

class MiscServicesHook : IFrameworkHook {
    override val TAG = "MiscServicesHook"

    private fun serviceClasses(serviceName: String, vararg fallbackClasses: String): Array<String> {
        val stub = runCatching { ServiceManager.getService(serviceName)?.javaClass?.name }.getOrNull()
        return (listOfNotNull(stub) + fallbackClasses).distinct().toTypedArray()
    }

    override fun load() {
        hooker.apply {
            // RoleManager
            hookAllAfter(
                serviceClasses("role", ROLE_MANAGER_SERVICE_CLASS),
                arrayOf("getRoleHoldersAsUser"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<String> ?: return@hookAllAfter
                val filtered = list.filterNot { service.shouldHide(caller, it) }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count role holders for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            // TextServicesManager (Spell checkers)
            val tsClasses = serviceClasses("textservices", TEXT_SERVICES_MANAGER_CLASS)
            hookAllAfter(
                tsClasses,
                arrayOf("getEnabledSpellCheckers"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val arr = hookData.result as? Array<SpellCheckerInfo> ?: return@hookAllAfter
                val filtered = arr.filterNot { service.shouldHide(caller, it.packageName) }
                val count = arr.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count spell checkers for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }

            hookAllAfter(
                tsClasses,
                arrayOf("getCurrentSpellChecker"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? SpellCheckerInfo ?: return@hookAllAfter
                val caller = findHidingCaller(info.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding spell checker ${info.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // PrintManager
            hookAllAfter(
                serviceClasses("print", PRINT_MANAGER_IMPL_CLASS),
                arrayOf("getPrintServices"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                val filtered = list.filterNot { info ->
                    if (info == null) return@filterNot false
                    val pkg = runCatching {
                        (callMethod(info, "getComponentName") as? ComponentName)?.packageName
                    }.getOrNull() ?: runCatching {
                        (callMethod(info, "getResolveInfo") as? android.content.pm.ResolveInfo)?.serviceInfo?.packageName
                    }.getOrNull()
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count print services for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            // WallpaperManager
            hookAllAfter(
                serviceClasses("wallpaper"),
                arrayOf("getWallpaperInfo"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? WallpaperInfo ?: return@hookAllAfter
                val caller = findHidingCaller(info.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding wallpaper ${info.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // AutofillManager
            hookAllAfter(
                serviceClasses("autofill"),
                arrayOf("getAutofillServiceComponentName"),
            ) { methodName, _, hookData ->
                val cn = hookData.result as? ComponentName ?: return@hookAllAfter
                val caller = findHidingCaller(cn.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding autofill ${cn.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // AlarmManager (getNextAlarmClock leaks creatorPackage of showIntent)
            hookAllAfter(
                serviceClasses("alarm"),
                arrayOf("getNextAlarmClock"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? AlarmManager.AlarmClockInfo ?: return@hookAllAfter
                val creator = runCatching { info.showIntent?.creatorPackage }.getOrNull() ?: return@hookAllAfter
                val caller = findHidingCaller(creator) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding alarm clock from $creator for $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // ConnectivityManager (getConnectionOwnerUid leaks active socket owner UID)
            hookAllAfter(
                serviceClasses("connectivity"),
                arrayOf("getConnectionOwnerUid"),
            ) { methodName, _, hookData ->
                val uid = hookData.result as? Int ?: return@hookAllAfter
                if (uid == Process.INVALID_UID) return@hookAllAfter
                val caller = findHidingCallerForUid(uid) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding socket owner uid $uid from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = Process.INVALID_UID
            }

            // AppHibernationManager (Android 12+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                hookAllAfter(
                    serviceClasses("app_hibernation", APP_HIBERNATION_SERVICE_CLASS),
                    arrayOf("isHibernatingForUser", "isHibernatingGlobally"),
                ) { methodName, frame, hookData ->
                    if (hookData.result != true) return@hookAllAfter
                    val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                    val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                    logD(TAG) { "@$methodName: hiding hibernation state of $pkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.result = false
                }
            }

            // LocaleManager (Android 13+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                hookAllAfter(
                    serviceClasses("locale", LOCALE_MANAGER_SERVICE_CLASS),
                    arrayOf("getApplicationLocales"),
                ) { methodName, frame, hookData ->
                    val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                    val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                    logD(TAG) { "@$methodName: hiding locales of $pkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.result = LocaleList.getEmptyLocaleList()
                }
            }

            // RoleManager.isRoleHeld(String roleName, String packageName)
            hookAllAfter(
                serviceClasses("role", ROLE_MANAGER_SERVICE_CLASS),
                arrayOf("isRoleHeld"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val pkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val callingPkgs = getPackagesForUidLocal()
                val caller = callingPkgs.firstOrNull { service.isHookEnabled(it) } ?: return@hookAllAfter
                if (pkg != caller && service.shouldHide(caller, pkg)) {
                    logD(TAG) { "@$methodName: hiding role held by $pkg from $caller" }
                    service.increasePMFilterCount(caller)
                    hookData.result = false
                }
            }

            // DreamManager (screensaver components)
            hookAllAfter(
                serviceClasses("dreams", "com.android.server.dreams.DreamManagerService"),
                arrayOf("getDreamComponents", "getDreamComponentsForUser"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val arr = hookData.result as? Array<ComponentName> ?: return@hookAllAfter
                val filtered = arr.filterNot { service.shouldHide(caller, it.packageName) }
                val count = arr.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count dream components for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }

            // CompanionDeviceManager (associated packages)
            hookAllAfter(
                serviceClasses("companiondevice", "com.android.server.companion.CompanionDeviceManagerService"),
                arrayOf("getAssociations"),
            ) { methodName, frame, hookData ->
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding companion associations of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = emptyList<Any>()
            }

            // MediaSessionManager (active sessions)
            hookAllAfter(
                serviceClasses("media_session", "com.android.server.media.MediaSessionService"),
                arrayOf("getSessions"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { token ->
                    if (token == null) return@filterNot false
                    val pkg = runCatching {
                        val controller = callMethod(token, "getBinder") ?: return@runCatching null
                        callMethod(controller, "getPackageName") as? String
                    }.getOrNull()
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count media sessions for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            // CrossProfileApps
            hookAllAfter(
                serviceClasses("crossprofileapps", "com.android.server.pm.CrossProfileAppsServiceImpl"),
                arrayOf("getTargetUserProfiles"),
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding cross-profile targets for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = emptyList<Any>()
            }

            // MediaSession2 tokens (Android 10–17)
            hookAllAfter(
                serviceClasses("media_session", "com.android.server.media.MediaSessionService"),
                arrayOf("getSession2Tokens"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                when (val res = hookData.result) {
                    is android.content.pm.ParceledListSlice<*> -> {
                        val list = res.list
                        if (list.isEmpty()) return@hookAllAfter
                        val filtered = list.filterNot { token ->
                            if (token == null) return@filterNot false
                            val pkg = runCatching { callMethod(token, "getPackageName") as? String }.getOrNull()
                            service.shouldHide(caller, pkg)
                        }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count session2 tokens for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = android.content.pm.ParceledListSlice(filtered)
                        }
                    }
                    is List<*> -> {
                        if (res.isEmpty()) return@hookAllAfter
                        val filtered = res.filterNot { token ->
                            if (token == null) return@filterNot false
                            val pkg = runCatching { callMethod(token, "getPackageName") as? String }.getOrNull()
                            service.shouldHide(caller, pkg)
                        }
                        val count = res.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count session2 tokens for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = filtered
                        }
                    }
                }
            }

            // RoleManager.isApplicationVisibleForRole(String roleName, String packageName, int userId)
            hookAllAfter(
                serviceClasses("role", ROLE_MANAGER_SERVICE_CLASS),
                arrayOf("isApplicationVisibleForRole"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val pkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding role visibility of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            // AudioService active playback / recording client UIDs & packages
            val audioClasses = serviceClasses("audio", "com.android.server.audio.AudioService")
            hookAllAfter(
                audioClasses,
                arrayOf("getActivePlaybackConfigurations"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { cfg ->
                    if (cfg == null) return@filterNot false
                    val uid = runCatching { callMethod(cfg, "getClientUid") as? Int }.getOrNull()
                        ?: return@filterNot false
                    uid >= Process.FIRST_APPLICATION_UID && findHidingCallerForUid(uid) != null
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count playback configs for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                audioClasses,
                arrayOf("getActiveRecordingConfigurations"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { cfg ->
                    if (cfg == null) return@filterNot false
                    val pkg = runCatching { callMethod(cfg, "getClientPackageName") as? String }.getOrNull()
                    if (pkg != null && service.shouldHide(caller, pkg)) return@filterNot true
                    val uid = runCatching { callMethod(cfg, "getClientUid") as? Int }.getOrNull()
                        ?: return@filterNot false
                    uid >= Process.FIRST_APPLICATION_UID && findHidingCallerForUid(uid) != null
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count recording configs for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            // CredentialManagerService (Android 14–17)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                hookAllAfter(
                    serviceClasses("credential", "com.android.server.credentials.CredentialManagerService"),
                    arrayOf("getCredentialProviderServices", "getCredentialProviderServicesForUser"),
                ) { methodName, _, hookData ->
                    val caller = getPackagesForUidLocal().firstOrNull {
                        service.isHookEnabled(it)
                    } ?: return@hookAllAfter
                    @Suppress("UNCHECKED_CAST")
                    val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                    if (list.isEmpty()) return@hookAllAfter
                    val filtered = list.filterNot { info ->
                        if (info == null) return@filterNot false
                        val pkg = runCatching {
                            (callMethod(info, "getServiceInfo") as? android.content.pm.ServiceInfo)?.packageName
                        }.getOrNull()
                        service.shouldHide(caller, pkg)
                    }
                    val count = list.size - filtered.size
                    if (count > 0) {
                        logD(TAG) { "@$methodName: filtered $count credential providers for $caller" }
                        service.increasePMFilterCount(caller, count)
                        hookData.result = filtered
                    }
                }
            }

            // TelecomServiceImpl default dialer package
            hookAllAfter(
                serviceClasses("telecom", "com.android.server.telecom.TelecomServiceImpl"),
                arrayOf("getDefaultDialerPackage", "getDefaultDialerPackageForUser", "getSystemDialerPackage"),
            ) { methodName, _, hookData ->
                val pkg = hookData.result as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding dialer package $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // BackupManagerService transports
            val backupClasses = serviceClasses("backup", "com.android.server.backup.BackupManagerService")
            hookAllAfter(
                backupClasses,
                arrayOf("listAllTransportComponents"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val arr = hookData.result as? Array<ComponentName> ?: return@hookAllAfter
                val filtered = arr.filterNot { service.shouldHide(caller, it.packageName) }
                val count = arr.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count backup transport components for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }

            hookAllAfter(
                backupClasses,
                arrayOf("listAllTransports"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val arr = hookData.result as? Array<String> ?: return@hookAllAfter
                val filtered = arr.filterNot { entry ->
                    val pkg = entry.substringBefore('/')
                    pkg.isNotEmpty() && service.shouldHide(caller, pkg)
                }
                val count = arr.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count backup transports for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }

            // VpnManager / ConnectivityService always-on VPN & active VPN config
            val vpnClasses = (
                serviceClasses("vpn_management", "com.android.server.VpnManagerService").toList() +
                    serviceClasses("connectivity").toList()
                ).distinct().toTypedArray()
            hookAllAfter(
                vpnClasses,
                arrayOf("getAlwaysOnVpnPackage"),
            ) { methodName, _, hookData ->
                val pkg = hookData.result as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding always-on VPN $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                vpnClasses,
                arrayOf("getVpnConfig"),
            ) { methodName, _, hookData ->
                val cfg = hookData.result ?: return@hookAllAfter
                val pkg = runCatching {
                    org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField(cfg, "user") as? String
                }.getOrNull() ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding VPN config of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // VoiceInteractionManagerService active assistant component
            hookAllAfter(
                serviceClasses(
                    "voiceinteraction",
                    "com.android.server.voiceinteraction.VoiceInteractionManagerService\$VoiceInteractionManagerServiceStub",
                    "com.android.server.voiceinteraction.VoiceInteractionManagerService",
                ),
                arrayOf("getActiveServiceComponentName"),
            ) { methodName, _, hookData ->
                val cn = hookData.result as? ComponentName ?: return@hookAllAfter
                val caller = findHidingCaller(cn.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding voice interaction ${cn.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            // PeopleService (Android 11–17 conversations)
            val peopleClasses = serviceClasses("people", "com.android.server.people.PeopleService\$LocalService", "com.android.server.people.PeopleService")
            hookAllAfter(
                peopleClasses,
                arrayOf("isConversation"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val pkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding conversation state of $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                peopleClasses,
                arrayOf("getRecentConversations"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                val slice = hookData.result as? android.content.pm.ParceledListSlice<*> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { conv ->
                    if (conv == null) return@filterNot false
                    val pkg = runCatching {
                        callMethod(conv, "getPackageName") as? String
                    }.getOrNull() ?: runCatching {
                        val si = callMethod(conv, "getShortcutInfo") as? android.content.pm.ShortcutInfo
                        si?.`package`
                    }.getOrNull()
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count conversations for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = android.content.pm.ParceledListSlice(filtered)
                }
            }

            // SliceManagerService authority resolution hiding
            val sliceClasses = serviceClasses("slice", "com.android.server.slice.SliceManagerService")
            hookAllAfter(
                sliceClasses,
                arrayOf("getPinnedSpecs"),
            ) { methodName, frame, hookData ->
                val arr = hookData.result as? Array<*> ?: return@hookAllAfter
                if (arr.isEmpty()) return@hookAllAfter
                val uri = (1 ..< frame.type().parameterCount()).firstNotNullOfOrNull {
                    frame.getArgument(it) as? android.net.Uri
                } ?: return@hookAllAfter
                val authority = uri.authority?.substringAfterLast('@') ?: return@hookAllAfter
                val pkg = resolveAuthorityPkg(authority) ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding slice specs for $pkg from $caller" }
                service.increasePMFilterCount(caller)
                val componentType = arr.javaClass.componentType ?: return@hookAllAfter
                hookData.result = java.lang.reflect.Array.newInstance(componentType, 0)
            }

            hookAllAfter(
                sliceClasses,
                arrayOf("checkSlicePermission"),
            ) { methodName, frame, hookData ->
                if ((hookData.result as? Int) != android.content.pm.PackageManager.PERMISSION_GRANTED) return@hookAllAfter
                val uri = (1 ..< frame.type().parameterCount()).firstNotNullOfOrNull {
                    frame.getArgument(it) as? android.net.Uri
                } ?: return@hookAllAfter
                val authority = uri.authority?.substringAfterLast('@') ?: return@hookAllAfter
                val pkg = resolveAuthorityPkg(authority) ?: return@hookAllAfter
                val caller = findHidingCaller(pkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: denying slice permission for $pkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = android.content.pm.PackageManager.PERMISSION_DENIED
            }

            // SearchManagerService global searchables
            val searchClasses = serviceClasses("search", "com.android.server.search.SearchManagerService")
            hookAllAfter(
                searchClasses,
                arrayOf("getSearchablesInGlobalSearch"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<Any?> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { info ->
                    if (info == null) return@filterNot false
                    val pkg = runCatching {
                        (callMethod(info, "getSearchActivity") as? ComponentName)?.packageName
                    }.getOrNull()
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count searchables for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            hookAllAfter(
                searchClasses,
                arrayOf("getGlobalSearchActivities"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val list = hookData.result as? List<android.content.pm.ResolveInfo> ?: return@hookAllAfter
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { ri ->
                    val pkg = ri.activityInfo?.packageName ?: ri.serviceInfo?.packageName
                    service.shouldHide(caller, pkg)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count global search activities for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }

            // ShortcutService direct shortcut listing
            hookAllAfter(
                serviceClasses("shortcut", "com.android.server.pm.ShortcutService"),
                arrayOf("getShortcuts"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                val slice = hookData.result as? android.content.pm.ParceledListSlice<*> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { item ->
                    val si = item as? android.content.pm.ShortcutInfo ?: return@filterNot false
                    service.shouldHide(caller, si.`package`)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count direct shortcuts for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = android.content.pm.ParceledListSlice(filtered)
                }
            }
        }
    }

    private fun resolveAuthorityPkg(authority: String): String? =
        org.frknkrc44.hma_oss.zygote.util.ServiceUtils.binderLocalScope {
            runCatching {
                with(org.frknkrc44.hma_oss.zygote.util.PackageManagerUtils) {
                    pms.resolveContentProviderCompat(
                        authority,
                        0L,
                        icu.nullptr.hidemyapplist.common.Utils.getCallingUser(),
                    )?.packageName
                }
            }.getOrNull()
        }
}
