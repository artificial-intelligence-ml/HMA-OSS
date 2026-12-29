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
        hooker.apply {
            hookAllBefore(
                arrayOf(DOMAIN_VERIFICATION_SERVICE_CLASS),
                arrayOf("getDomainVerificationUserState"),
            ) { methodName, frame, hookData ->
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllBefore
                val caller = findHidingCaller(targetPkg) ?: return@hookAllBefore
                logD(TAG) { "@$methodName: hiding domain verification state of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.throwable = ParcelableException(
                    PackageManager.NameNotFoundException("Package $targetPkg unavailable")
                )
            }
        }
    }
}
