package icu.nullptr.hidemyapplist.service

import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import icu.nullptr.hidemyapplist.common.Constants
import icu.nullptr.hidemyapplist.common.IHMAService
import icu.nullptr.hidemyapplist.util.FDUtils.readFromPipe
import icu.nullptr.hidemyapplist.util.FDUtils.writeIntoPipe
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

object ServiceClient : IHMAService, IBinder.DeathRecipient {

    private const val TAG = "ServiceClient"

    private class ServiceProxy(private val obj: IHMAService) : InvocationHandler {
        override fun invoke(proxy: Any?, method: Method, args: Array<out Any?>?): Any? {
            return runCatching { method.invoke(obj, *args.orEmpty()) }.getOrElse {
                when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    java.lang.Double.TYPE -> 0.0
                    java.lang.Short.TYPE -> 0.toShort()
                    java.lang.Byte.TYPE -> 0.toByte()
                    java.lang.Character.TYPE -> '\u0000'
                    else -> null
                }
            }
        }
    }

    @Volatile
    private var service: IHMAService? = null
    @Volatile
    private var serviceBinder: IBinder? = null
    @Volatile
    private var provider: ServiceProvider? = null

    fun linkService(provider: ServiceProvider, binder: IBinder) {
        val oldBinder = serviceBinder
        if (oldBinder != null && oldBinder !== binder) {
            runCatching { oldBinder.unlinkToDeath(this, 0) }
        }
        this.provider = provider
        this.serviceBinder = binder
        service = Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(IHMAService::class.java),
            ServiceProxy(IHMAService.Stub.asInterface(binder))
        ) as IHMAService
        runCatching { binder.linkToDeath(this, 0) }
            .onFailure { Log.w(TAG, "Failed to link death recipient", it) }
    }

    override fun binderDied() {
        service = null
        serviceBinder = null
        provider = null
        Log.e(TAG, "Binder died")
    }

    override fun asBinder() = service?.asBinder()

    override fun getServiceVersion() = service?.serviceVersion ?: 0

    override fun getFilterCount() = service?.filterCount ?: 0

    override fun handlePackageEvent(eventType: String?, packageName: String?, extras: Bundle?) {
        service?.handlePackageEvent(eventType, packageName, extras)
    }

    override fun getPackagesForPreset(presetName: String) =
        service?.getPackagesForPreset(presetName)

    var config: String
        get() {
            val descriptor = service?.readFD(Constants.PARCEL_TYPE_CONFIG) ?: return "{}"
            return readFromPipe(descriptor)
        }
        set(text) {
            val currentService = service ?: return
            val currentProvider = provider ?: return
            val fd = writeIntoPipe(currentProvider, text)
            try {
                currentService.writeFD(Constants.PARCEL_TYPE_CONFIG, fd)
            } catch (t: Throwable) {
                runCatching { fd.close() }
                throw t
            }
        }

    fun forceStop(packageName: String) {
        forceStop(packageName, 0)
    }

    override fun forceStop(packageName: String, userId: Int) {
        service?.forceStop(packageName, userId)
    }

    override fun getPackageNames(userId: Int) = service?.getPackageNames(userId)

    override fun getPackageInfo(
        packageName: String?,
        userId: Int
    ) = service?.getPackageInfo(packageName, userId)

    override fun listAllSettings(databaseName: String) = service?.listAllSettings(databaseName) ?: arrayOf()

    override fun reloadPresetsFromScratch() {
        service?.reloadPresetsFromScratch()
    }

    override fun getDetailedFilterStats() = service?.detailedFilterStats

    override fun clearFilterStats() {
        service?.clearFilterStats()
    }

    /**
     * Get the current service `BuildConfig.APP_VERSION_NAME`.
     * Returns `null` if there is no service connection or an old version is installed.
     */
    override fun getServiceVersionName() = try {
        service?.serviceVersionName
    } catch (_: Throwable) { null }

    override fun getLoadedHooks() = service?.loadedHooks

    override fun readFD(type: Int) = service?.readFD(type)

    override fun writeFD(type: Int, fd: ParcelFileDescriptor) {
        service?.writeFD(type, fd)
    }

    override fun getManagerWorkMode() = service?.managerWorkMode ?: Constants.MANAGER_WORK_MODE_UNKNOWN

    override fun startMainActivityAsUser(packageName: String, userId: Int) {
        service?.startMainActivityAsUser(packageName, userId)
    }

    override fun migrateData(packageName: String) = service?.migrateData(packageName) ?: false

    override fun reloadConfigFromFile() {
        service?.reloadConfigFromFile()
        ConfigManager.init()
    }

    override fun getUserProfiles() = service?.userProfiles
}
