package org.frknkrc44.hma_oss.zygote.service

import android.annotation.SuppressLint
import android.content.pm.IPackageManager
import android.os.Build
import android.os.Looper
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.Logcat.logE
import org.frknkrc44.hma_oss.zygote.util.Logcat.logI
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils.waitForService
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.callStaticMethod
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_MANAGER_NATIVE_SERVICE
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PACKAGE_MANAGER_SERVICE
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.SYSTEM_SERVER_CLASS
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ZYGOTE_INIT_CLASS
import kotlin.concurrent.thread

@SuppressLint("PrivateApi")
object SystemServerHook {
    private const val TAG = "SystemServerHook"

    @Volatile
    lateinit var classLoader: ClassLoader

    private fun onSystemServer() {
        logI(TAG) { "Eureka!" }

        val pms = waitForService(PACKAGE_MANAGER_SERVICE) as IPackageManager
        val pmn = waitForService(PACKAGE_MANAGER_NATIVE_SERVICE)
        logD(TAG) { "Got pms: $pms, $pmn" }

        try {
            UserService.register(pms, pmn)
            logI(TAG) { "User service started" }
        } catch (cause: Throwable) {
            logE(TAG, cause) { "System service crashed" }
        }
    }

    @JvmStatic
    fun init() {
        thread(isDaemon = true, name = "hma-init") {
            try {
                val loader = callStaticMethod(
                    Class.forName(ZYGOTE_INIT_CLASS),
                    "getOrCreateSystemServerClassLoader"
                )
                classLoader = loader as ClassLoader
            } catch (cause: Throwable) {
                logE(TAG, cause) { "An exception occurred while getting system_server class loader" }
            }

            if (this::classLoader.isInitialized) {
                onSystemServer()
            } else {
                logE(TAG) { "Class loader finder failed!!!" }
            }
        }
    }
}
