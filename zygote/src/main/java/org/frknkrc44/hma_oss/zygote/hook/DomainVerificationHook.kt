package org.frknkrc44.hma_oss.zygote.hook

import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelableException
import androidx.annotation.RequiresApi
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.DOMAIN_VERIFICATION_SERVICE_CLASS

@RequiresApi(Build.VERSION_CODES.S)
class DomainVerificationHook : IFrameworkHook {
    override val TAG = "DomainVerificationHook"

    override fun load() {
        val classes = arrayOf(DOMAIN_VERIFICATION_SERVICE_CLASS)
        hooker.apply {
            hookAllBefore(
                classes,
                arrayOf("getDomainVerificationUserState", "getDomainVerificationInfo"),
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 1) return@hookAllBefore
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg) ?: return@hookAllBefore
                logD(TAG) { "@$methodName: hiding domain verification state of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = ParcelableException(
                    PackageManager.NameNotFoundException("Package $targetPkg unavailable")
                )
            }

            hookAllAfter(
                classes,
                arrayOf("queryValidVerificationPackageNames", "getOwnersForDomain"),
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
                    logD(TAG) { "@$methodName: filtered $count domain verification entries for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered
                }
            }
        }
    }
}
