package org.frknkrc44.hma_oss.zygote.hook

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Binder
import icu.nullptr.hidemyapplist.common.Constants
import icu.nullptr.hidemyapplist.common.Constants.VENDING_PACKAGE_NAME
import icu.nullptr.hidemyapplist.common.Utils.getAppIdFromCallingUid
import icu.nullptr.hidemyapplist.common.Utils.getPackageInfoCompat
import icu.nullptr.hidemyapplist.common.Utils.getUserFromCallingUid
import org.frknkrc44.hma_oss.zygote.service.SystemServerHook
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.PackageManagerUtils.callerHasPermission
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getIntField
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getObjectField
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.thisObject
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.INSTALL_FAILED_INVALID_APK
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.MISSING_EXISTING_BASE_PACKAGE
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_INSTALLER_SESSION_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_MANAGER_EXCEPTION_CLASS
import java.lang.reflect.Constructor

@SuppressLint("PrivateApi")
abstract class InstallerHookTargetBase : IFrameworkHook {
    override val TAG = "InstallerHookCommon"

    abstract val packageInstallSourceInfoConstructor: Constructor<*>?
    abstract val fakeSystemPackageInstallSourceInfo: Any?
    abstract fun fakeUserPackageInstallSourceInfo(caller: String, callingUserId: Int): Any?

    private val pmExceptionConstructor by lazy {
        val clazz = SystemServerHook.classLoader.loadClass(PACKAGE_MANAGER_EXCEPTION_CLASS)

        clazz.getDeclaredConstructor(
            Int::class.javaPrimitiveType,
            String::class.java,
        )
    }

    protected val psPackageInfo by lazy {
        org.frknkrc44.hma_oss.zygote.util.ServiceUtils.binderLocalScope {
            try {
                pms.getPackageInfoCompat(
                    VENDING_PACKAGE_NAME,
                    PackageManager.GET_SIGNING_CERTIFICATES.toLong(),
                    0
                )
            } catch (_: Throwable) {
                null
            }
        }
    }

    override fun load() {
        hooker.apply {
            if (pmn != null) {
                hookBefore(
                    pmn!!.javaClass.name,
                    "getInstallerForPackage",
                ) { methodName, frame, hookData ->
                    applyInstallerHiding(
                        methodName,
                        Binder.getCallingUid(),
                        { frame.getArgument(1) as? String },
                    ) { _, _, ret ->
                        when (ret) {
                            Constants.FAKE_INSTALLATION_SOURCE_USER -> hookData.result = VENDING_PACKAGE_NAME
                            Constants.FAKE_INSTALLATION_SOURCE_SYSTEM -> hookData.result = "preload"
                        }
                    }
                }
            }

            hookBefore(
                arrayOf(PACKAGE_INSTALLER_SESSION_CLASS),
                arrayOf("validateApkInstallLocked", "validateInstallLocked"),
            ) { methodName, frame, hookData ->
                val session = frame.thisObject

                // this is a SessionParams object
                val params = runCatching {
                    getObjectField(session, "params")
                }.getOrNull() ?: return@hookBefore

                // we need reflection because no public get methods available
                val mode = runCatching {
                    getIntField(params, "mode")
                }.getOrNull() ?: return@hookBefore

                if (mode != PackageInstaller.SessionParams.MODE_INHERIT_EXISTING) {
                    return@hookBefore
                }

                val callingUid = runCatching {
                    getIntField(session, "mInstallerUid")
                }.getOrNull() ?: return@hookBefore

                // we only need appId part
                val appId = getAppIdFromCallingUid(callingUid)
                if (appId == Constants.UID_SYSTEM) return@hookBefore

                val target = runCatching {
                    getObjectField(params, "appPackageName") as? String
                }.getOrNull()
                if (target.isNullOrEmpty()) return@hookBefore

                val shouldHide = if (dataHolder.shouldHideFromUid(callingUid, target) == true) {
                    true
                } else {
                    val callingApps = getPackagesForUidLocal(callingUid)
                    val caller = callingApps.firstOrNull { service.shouldHide(it, target) }
                    if (caller != null) {
                        logD(TAG) { "@$methodName: caller: $caller target: $target" }
                        dataHolder.putShouldHideUidCache(callingUid, caller, target)
                        true
                    } else {
                        false
                    }
                }

                if (shouldHide) {
                    service.increasePMFilterCount(callingUid)
                    hookData.throwable = createMissingBasePackageException()
                }
            }

            hookAllBefore(
                arrayOf(org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_INSTALLER_SERVICE_CLASS),
                arrayOf("createSessionInternal"),
            ) { methodName, frame, _ ->
                val callingUid = Binder.getCallingUid()
                if (getAppIdFromCallingUid(callingUid) == Constants.UID_SYSTEM) return@hookAllBefore

                val params = frame.getArgument(1) ?: return@hookAllBefore
                val target = runCatching {
                    getObjectField(params, "appPackageName") as? String
                }.getOrNull()
                if (target.isNullOrEmpty()) return@hookAllBefore

                val caller = findHidingCaller(target, callingUid) ?: return@hookAllBefore
                val mode = runCatching {
                    getIntField(params, "mode")
                }.getOrDefault(PackageInstaller.SessionParams.MODE_FULL_INSTALL)

                // For MODE_INHERIT_EXISTING, let validateApkInstallLocked throw the exact AOSP exception.
                if (mode != PackageInstaller.SessionParams.MODE_INHERIT_EXISTING) {
                    logD(TAG) { "@$methodName: clearing appPackageName for $target (mode=$mode) from $caller" }
                    service.increasePMFilterCount(caller)
                    try {
                        org.frknkrc44.hma_oss.zygote.util.ZLUtils.setObjectField(params, "appPackageName", null)
                    } catch (_: Throwable) {}
                }
            }

            hookAllAfter(
                arrayOf(org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_INSTALLER_SERVICE_CLASS),
                arrayOf("getSessionInfo", "getActiveStagedSession"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? PackageInstaller.SessionInfo ?: return@hookAllAfter
                val caller = findHidingCallerForMultiple(
                    arrayOf(info.appPackageName, info.installerPackageName)
                ) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding session ${info.sessionId} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllBefore(
                arrayOf(org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_INSTALLER_SERVICE_CLASS),
                arrayOf("openSession"),
            ) { methodName, frame, hookData ->
                val callingUid = Binder.getCallingUid()
                if (getAppIdFromCallingUid(callingUid) == Constants.UID_SYSTEM) return@hookAllBefore
                val sessionId = frame.getArgument(1) as? Int ?: return@hookAllBefore

                val session = runCatching {
                    val mSessions = getObjectField(frame.thisObject, "mSessions") as? android.util.SparseArray<*>
                        ?: return@runCatching null
                    synchronized(mSessions) { mSessions.get(sessionId) }
                }.getOrNull() ?: return@hookAllBefore

                val params = runCatching { getObjectField(session, "params") }.getOrNull()
                val appPkg = runCatching { params?.let { getObjectField(it, "appPackageName") as? String } }.getOrNull()
                val installerPkg = runCatching { getObjectField(session, "mInstallerPackageName") as? String }.getOrNull()

                val caller = findHidingCallerForMultiple(arrayOf(appPkg, installerPkg), callingUid) ?: return@hookAllBefore
                logD(TAG) { "@$methodName: denying access to session $sessionId from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = SecurityException("Caller has no access to session $sessionId")
            }

            hookAllAfter(
                arrayOf(org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_INSTALLER_SERVICE_CLASS),
                arrayOf("getAllSessions", "getStagedSessions", "getMySessions"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val slice = hookData.result as? android.content.pm.ParceledListSlice<PackageInstaller.SessionInfo> ?: return@hookAllAfter
                val list = slice.list
                if (list.isEmpty()) return@hookAllAfter
                val filtered = list.filterNot { info ->
                    service.shouldHideMultiple(caller, info.appPackageName, info.installerPackageName)
                }
                val count = list.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count sessions for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = android.content.pm.ParceledListSlice(filtered)
                }
            }

            hookAllBefore(
                arrayOf(org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_INSTALLER_SERVICE_CLASS),
                arrayOf("checkInstallConstraints", "waitForInstallConstraints"),
            ) { methodName, frame, _ ->
                val callingUid = Binder.getCallingUid()
                if (getAppIdFromCallingUid(callingUid) == Constants.UID_SYSTEM) return@hookAllBefore
                val paramCount = frame.type().parameterCount()
                val listIdx = (1 ..< paramCount).firstOrNull { frame.getArgument(it) is List<*> } ?: return@hookAllBefore
                val rawList = frame.getArgument(listIdx) as? List<*> ?: return@hookAllBefore
                val caller = getPackagesForUidLocal(callingUid).firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllBefore
                val filtered = rawList.filterNot { it is String && service.shouldHide(caller, it) }
                val count = rawList.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: stripped $count hidden packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    with(org.frknkrc44.hma_oss.zygote.util.ZLUtils) {
                        frame.setArgument(listIdx, ArrayList(filtered))
                    }
                }
            }
        }
    }

    inline fun applyInstallerHiding(
        methodName: String,
        callingUid: Int,
        findTargetApp: () -> String?,
        applyReturnValue: (caller: String, callingUser: Int, ret: Int) -> Unit,
    ) {
        if (callingUid == Constants.UID_SYSTEM) return

        val callingApps = getPackagesForUidLocal(callingUid)
        val callingUser = getUserFromCallingUid(callingUid)

        val query = findTargetApp() ?: return

        for (caller in callingApps) {
            val isHide = service.shouldHideInstallationSource(caller, query, callingUser)
            if (isHide == Constants.FAKE_INSTALLATION_SOURCE_DISABLED) continue

            logD(TAG) { "@$methodName: Applied installer hiding for $caller - $callingUid => $isHide" }

            applyReturnValue(caller, callingUser, isHide)

            service.increaseInstallerFilterCount(caller)
            break
        }
    }

    fun getOriginatingPackageName(caller: String, callingUserId: Int): String? {
        val hasPerm = callerHasInstallPermission(caller, callingUserId)
        return if (hasPerm) VENDING_PACKAGE_NAME else null
    }

    private fun callerHasInstallPermission(caller: String, callingUserId: Int) =
        pms.callerHasPermission(
            Manifest.permission.INSTALL_PACKAGES, caller, callingUserId)

    private fun createMissingBasePackageException() = pmExceptionConstructor.newInstance(
        INSTALL_FAILED_INVALID_APK,
        MISSING_EXISTING_BASE_PACKAGE
    ) as Throwable
}
