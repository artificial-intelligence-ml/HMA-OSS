package org.frknkrc44.hma_oss.zygote.hook

import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ParceledListSlice
import android.content.pm.PermissionGroupInfo
import android.content.pm.PermissionInfo
import android.os.Binder
import android.os.Build
import android.util.ArrayMap
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.firstOrNullWithType
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.firstWithType
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ManifestHidden
import org.frknkrc44.hma_oss.zygote.util.SystemConfigUtils.systemPermissions
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ACTIVITY_MANAGER_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_MANAGER_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PERMISSION_MANAGER_SERVICE_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PMS_IPACKAGE_MANAGER_IMPL_CLASS

/**
 * History of the `checkUidPermission` hook, and why not required after Android 17 QPR2
 *
 * We checked the Android source code and found two different scenarios:
 * - Android 10?-14: `sharedUid != null` packages got detected, such as Termux
 * - Android 15-17 QPR1: all packages got detected
 *
 * ? this module's responsibility area, maybe valid for more but not checked
 *
 * Google implemented `withFilteredSnapshot` for `checkUidPermission` in Android 17 QPR2 Beta6
 * to fix this issue, but 17 QPR1- is still affected, and this module will keep the hook for them.
 */
class PermissionManagerHook : PmsHookTargetBase() {
    override val TAG = "PermissionManagerHook"

    @Suppress("PrivatePropertyName")
    private val FULLER_PERMISSIONS =
        ArrayMap<String, String>().apply {
            this[Manifest.permission.ACCESS_COARSE_LOCATION] =
                Manifest.permission.ACCESS_FINE_LOCATION
            this[ManifestHidden.permission.INTERACT_ACROSS_USERS] =
                ManifestHidden.permission.INTERACT_ACROSS_USERS_FULL
        }

    override fun load() {
        val permMgrStub = runCatching {
            android.os.ServiceManager.getService("permissionmgr")?.javaClass?.name
        }.getOrNull()
        val permClasses = listOfNotNull(
            permMgrStub,
            PERMISSION_MANAGER_SERVICE_CLASS,
            PMS_IPACKAGE_MANAGER_IMPL_CLASS,
            PACKAGE_MANAGER_SERVICE_CLASS,
        ).distinct().toTypedArray()

        val needUidPermHook = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
                Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.CINNAMON_BUN_2

        hooker.apply {
            if (needUidPermHook) {
                hookAfter(
                    arrayOf(ACTIVITY_MANAGER_SERVICE_CLASS),
                    arrayOf("checkPermissionForDevice", "checkPermission")
                ) { methodName, frame, hookData ->
                    if ((hookData.result as? Int) != PackageManager.PERMISSION_GRANTED) return@hookAfter
                    val permissionName = frame.getArgument(1) as? String ?: return@hookAfter
                    val targetUid = frame.getArgument(3) as? Int ?: return@hookAfter

                    val callingUid = Binder.getCallingUid()
                    val callingApps = getPackagesForUidLocal(callingUid)

                    applyPackageHidingLambda(
                        methodName,
                        hookData,
                        { callingUid },
                        { takeTargetApp(targetUid, callingApps) },
                        { callingApps },
                        {
                            returnSystemUidGrantedPermission(targetUid, permissionName)
                        },
                    )
                }

                hookAfter(
                    PERMISSION_MANAGER_SERVICE_CLASS,
                    "checkUidPermission",
                ) { methodName, frame, hookData ->
                    if (hookData.result == PackageManager.PERMISSION_DENIED) return@hookAfter

                    val args = frame.dumpArgs()
                    val callingUid = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                        args[4] as? Int
                    } else {
                        Binder.getCallingUid()
                    } ?: return@hookAfter

                    val callingApps = getPackagesForUidLocal(callingUid)

                    val permissionName = args.firstOrNullWithType<String>() ?: return@hookAfter
                    val targetUid = args.firstWithType<Int>()

                    applyPackageHidingLambda(
                        methodName,
                        hookData,
                        { callingUid },
                        { takeTargetApp(targetUid, callingApps) },
                        { callingApps },
                        {
                            returnSystemUidGrantedPermission(targetUid, permissionName)
                        },
                    )
                }
            }

            // Custom permission definition oracle: getPermissionInfo / queryPermissionsByGroup / getAllPermissionGroups
            hookAllAfter(
                permClasses,
                arrayOf("getPermissionInfo"),
            ) { methodName, _, hookData ->
                val info = hookData.result as? PermissionInfo ?: return@hookAllAfter
                val caller = findHidingCaller(info.packageName) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding permission ${info.name} owned by ${info.packageName} from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = null
            }

            hookAllAfter(
                permClasses,
                arrayOf("queryPermissionsByGroup"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                when (val res = hookData.result) {
                    is ParceledListSlice<*> -> {
                        val list = res.list as? List<PermissionInfo> ?: return@hookAllAfter
                        val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count permissions for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = ParceledListSlice(filtered)
                        }
                    }
                    is List<*> -> {
                        val list = res as? List<PermissionInfo> ?: return@hookAllAfter
                        val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count permissions for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = filtered
                        }
                    }
                }
            }

            hookAllAfter(
                permClasses,
                arrayOf("getAllPermissionGroups"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                when (val res = hookData.result) {
                    is ParceledListSlice<*> -> {
                        val list = res.list as? List<PermissionGroupInfo> ?: return@hookAllAfter
                        val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count permission groups for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = ParceledListSlice(filtered)
                        }
                    }
                    is List<*> -> {
                        val list = res as? List<PermissionGroupInfo> ?: return@hookAllAfter
                        val filtered = list.filterNot { service.shouldHide(caller, it.packageName) }
                        val count = list.size - filtered.size
                        if (count > 0) {
                            logD(TAG) { "@$methodName: filtered $count permission groups for $caller" }
                            service.increasePMFilterCount(caller, count)
                            hookData.result = filtered
                        }
                    }
                }
            }

            hookAllAfter(
                permClasses,
                arrayOf("getAppOpPermissionPackages"),
            ) { methodName, _, hookData ->
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                @Suppress("UNCHECKED_CAST")
                val arr = hookData.result as? Array<String> ?: return@hookAllAfter
                if (arr.isEmpty()) return@hookAllAfter
                val filtered = arr.filterNot { service.shouldHide(caller, it) }
                val count = arr.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count app-op permission packages for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }

            // PermissionManagerService takes (packageName, permissionName, ...), whereas
            // IPackageManagerImpl / PackageManagerService take (permName, pkgName, ...).
            val pmsOnlyClasses = arrayOf(
                org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PMS_IPACKAGE_MANAGER_IMPL_CLASS,
                org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_MANAGER_SERVICE_CLASS,
            )
            val permServiceClasses = listOfNotNull(
                permMgrStub,
                PERMISSION_MANAGER_SERVICE_CLASS,
            ).distinct().toTypedArray()

            hookAllAfter(
                permServiceClasses,
                arrayOf("checkPermission"),
            ) { methodName, frame, hookData ->
                if ((hookData.result as? Int) != PackageManager.PERMISSION_GRANTED) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: denying permission query for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = PackageManager.PERMISSION_DENIED
            }

            hookAllAfter(
                pmsOnlyClasses,
                arrayOf("checkPermission"),
            ) { methodName, frame, hookData ->
                if ((hookData.result as? Int) != PackageManager.PERMISSION_GRANTED) return@hookAllAfter
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: denying permission query for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = PackageManager.PERMISSION_DENIED
            }

            hookAllAfter(
                permServiceClasses,
                arrayOf("isPermissionRevokedByPolicy"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding policy revocation for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }

            hookAllAfter(
                pmsOnlyClasses,
                arrayOf("isPermissionRevokedByPolicy"),
            ) { methodName, frame, hookData ->
                if (hookData.result != true) return@hookAllAfter
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding policy revocation for $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = false
            }
        }
    }

    private fun takeTargetApp(
        targetUid: Int,
        callingApps: Array<String>,
    ) = getPackagesForUidLocal(targetUid).takeIf { list ->
        list.all { pkg ->
            callingApps.any { caller ->
                service.shouldHide(caller, pkg)
            }
        }
    }?.firstOrNull()

    /**
     * This is a replica of https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/services/permission/java/com/android/server/permission/access/permission/PermissionService.kt#627
     */
    private fun returnSystemUidGrantedPermission(uid: Int, permissionName: String): Int {
        val uidPermissions = systemPermissions[uid] ?: return PackageManager.PERMISSION_DENIED
        if (permissionName in uidPermissions) {
            return PackageManager.PERMISSION_GRANTED
        }

        val fullerPermissionName = FULLER_PERMISSIONS[permissionName]
        if (fullerPermissionName != null && fullerPermissionName in uidPermissions) {
            return PackageManager.PERMISSION_GRANTED
        }

        return PackageManager.PERMISSION_DENIED
    }
}
