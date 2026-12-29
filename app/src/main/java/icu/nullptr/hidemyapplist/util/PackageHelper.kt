package icu.nullptr.hidemyapplist.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.Log
import androidx.core.content.res.ResourcesCompat
import icu.nullptr.hidemyapplist.MyApp.Companion.hmaApp
import icu.nullptr.hidemyapplist.common.Constants
import icu.nullptr.hidemyapplist.common.Utils.getCallingUser
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.service.ServiceClient
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.asDrawable
import icu.nullptr.hidemyapplist.ui.util.asComponentName
import icu.nullptr.hidemyapplist.ui.util.get
import icu.nullptr.hidemyapplist.util.ConfigUtils.getLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.frknkrc44.hma_oss.BuildConfig
import org.frknkrc44.hma_oss.R
import java.text.Collator

object PackageHelper {
    const val TAG = "PackageHelper"

    class PackageCache(
        val info: PackageInfo,
        val label: String,
        val icon: Drawable,
        val userIds: HashSet<Int>,
    )

    object Comparators {
        val byLabel = Comparator<String> { o1, o2 ->
            try {
                val locale = getLocale()
                val n1 = loadAppLabel(o1).lowercase(locale)
                val n2 = loadAppLabel(o2).lowercase(locale)
                Collator.getInstance(locale).compare(n1, n2)
            } catch (_: Throwable) {
                byPackageName.compare(o1, o2)
            }
        }
        val byPackageName = Comparator<String> { o1, o2 ->
            val locale = getLocale()
            val n1 = o1.lowercase(locale)
            val n2 = o2.lowercase(locale)
            Collator.getInstance(locale).compare(n1, n2)
        }
        val byInstallTime = Comparator<String> { o1, o2 ->
            try {
                val n1 = loadPackageInfo(o1).firstInstallTime
                val n2 = loadPackageInfo(o2).firstInstallTime
                n2.compareTo(n1)
            } catch (_: Throwable) {
                byPackageName.compare(o1, o2)
            }
        }
        val byUpdateTime = Comparator<String> { o1, o2 ->
            try {
                val n1 = loadPackageInfo(o1).lastUpdateTime
                val n2 = loadPackageInfo(o2).lastUpdateTime
                n2.compareTo(n1)
            } catch (_: Throwable) {
                byPackageName.compare(o1, o2)
            }
        }
    }

    private val packageCache = MutableSharedFlow<Map<String, PackageCache>>(replay = 1)
    val appList = MutableSharedFlow<List<String>>(replay = 1)

    val isRefreshing = MutableSharedFlow<Boolean>(replay = 1)

    val refreshing get() = isRefreshing.get() != false

    init {
        invalidateCache()
    }

    @Volatile
    private var refreshJob: kotlinx.coroutines.Job? = null

    fun invalidateCache(
        onFinished: ((Throwable?) -> Unit)? = null
    ) {
        refreshJob?.cancel()
        refreshJob = hmaApp.globalScope.launch {
            var error: Throwable? = null
            isRefreshing.emit(true)
            try {
                val cache = withContext(Dispatchers.IO) {
                    if (ServiceClient.serviceVersion <= 0) {
                        throw IllegalStateException("Service not connected")
                    }
                    val pm = hmaApp.packageManager
                    val profiles = ServiceClient.userProfiles
                        ?: intArrayOf(getCallingUser())

                    mutableMapOf<String, PackageCache>().also { cacheMap ->
                        for (userProfile: Int in profiles) {
                            val packages = ServiceClient.getPackageNames(userProfile)
                                ?: throw IllegalStateException("Failed to fetch package list for user $userProfile")
                            for (packageName in packages) {
                                if (packageName in Constants.packagesShouldNotHide) continue
                                val packageInfo = try {
                                    ServiceClient.getPackageInfo(packageName, userProfile)
                                } catch (_: Throwable) {
                                    null
                                } ?: continue
                                packageInfo.applicationInfo?.let { appInfo ->
                                    val label = pm.getApplicationLabel(appInfo).toString()
                                    val icon = loadAppIconFromAppInfo(appInfo)
                                    if (cacheMap.containsKey(packageName)) {
                                        cacheMap[packageName]?.userIds?.add(userProfile)
                                    } else {
                                        cacheMap[packageName] = PackageCache(
                                            packageInfo,
                                            label,
                                            icon,
                                            HashSet<Int>().apply { add(userProfile) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                packageCache.emit(cache)
                appList.emit(cache.keys.toList())
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                error = cancelled
                throw cancelled
            } catch (t: Throwable) {
                error = t
                Log.w(TAG, "Failed to refresh package cache", t)
                if (packageCache.replayCache.isEmpty()) {
                    packageCache.emit(emptyMap())
                    appList.emit(emptyList())
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) {
                    isRefreshing.emit(false)
                    if (onFinished != null) {
                        withContext(Dispatchers.Main) {
                            onFinished(error)
                        }
                    }
                }
            }
        }
    }

    suspend fun sortList(firstComparator: Comparator<String>) {
        val snapshot = getCacheNoThrow()
        val currentList = appList.first()
        val sortMethod = PrefManager.appFilter_sortMethod
        val reverseOrder = PrefManager.appFilter_reverseOrder
        val sorted = withContext(Dispatchers.Default) {
            val locale = getLocale()
            val collator = Collator.getInstance(locale)
            val byPkg = Comparator<String> { o1, o2 ->
                collator.compare(o1.lowercase(locale), o2.lowercase(locale))
            }
            var comparator = when (sortMethod) {
                PrefManager.SortMethod.BY_LABEL -> Comparator<String> { o1, o2 ->
                    val n1 = (snapshot[o1]?.label ?: o1).lowercase(locale)
                    val n2 = (snapshot[o2]?.label ?: o2).lowercase(locale)
                    collator.compare(n1, n2).takeIf { it != 0 } ?: byPkg.compare(o1, o2)
                }
                PrefManager.SortMethod.BY_PACKAGE_NAME -> byPkg
                PrefManager.SortMethod.BY_INSTALL_TIME -> Comparator<String> { o1, o2 ->
                    val t1 = snapshot[o1]?.info?.firstInstallTime ?: Long.MIN_VALUE
                    val t2 = snapshot[o2]?.info?.firstInstallTime ?: Long.MIN_VALUE
                    t2.compareTo(t1).takeIf { it != 0 } ?: byPkg.compare(o1, o2)
                }
                PrefManager.SortMethod.BY_UPDATE_TIME -> Comparator<String> { o1, o2 ->
                    val t1 = snapshot[o1]?.info?.lastUpdateTime ?: Long.MIN_VALUE
                    val t2 = snapshot[o2]?.info?.lastUpdateTime ?: Long.MIN_VALUE
                    t2.compareTo(t1).takeIf { it != 0 } ?: byPkg.compare(o1, o2)
                }
            }
            if (reverseOrder) comparator = comparator.reversed()
            currentList.sortedWith(firstComparator.then(comparator))
        }
        appList.emit(sorted)
    }

    private suspend fun getCacheNoThrow() = try {
        packageCache.first()
    } catch (_: Throwable) {
        mapOf()
    }

    fun hasNonEmptyCache() = packageCache.replayCache.firstOrNull()?.isNotEmpty() == true

    fun exists(packageName: String) = runBlocking {
        getCacheNoThrow().contains(packageName)
    }

    fun loadPackageInfo(packageName: String): PackageInfo = runBlocking {
        getCacheNoThrow()[packageName]!!.info
    }

    fun loadAppLabel(packageName: String): String = runBlocking {
        getCacheNoThrow()[packageName]?.label ?: packageName
    }

    fun loadAppIcon(packageName: String): Drawable = runBlocking {
        getCacheNoThrow()[packageName]?.icon ?:
            android.R.drawable.sym_def_app_icon.asDrawable()
    }

    fun loadUserIds(packageName: String): Set<Int> = runBlocking {
        getCacheNoThrow()[packageName]?.userIds ?: setOf()
    }

    fun isSystem(packageName: String): Boolean = runBlocking {
        getCacheNoThrow()[packageName]?.info?.applicationInfo?.flags?.and(ApplicationInfo.FLAG_SYSTEM) != 0
    }

    fun loadAppIconFromAppInfo(appInfo: ApplicationInfo): Drawable {
        return if (appInfo.packageName == BuildConfig.APPLICATION_ID) {
            val activityName = findEnabledAppComponent(hmaApp)
            if (activityName == null) {
                R.mipmap.ic_launcher.asDrawable()
            } else {
                hmaApp.packageManager.getActivityIcon(activityName)
            }
        } else {
            try {
                appInfo.loadIcon(hmaApp.packageManager)
            } catch (_: Throwable) {
                return ResourcesCompat.getDrawable(
                    hmaApp.resources,
                    android.R.drawable.sym_def_app_icon,
                    hmaApp.theme,
                )!!
            }
        }
    }

    fun findEnabledAppComponent(context: Context): ComponentName? {
        with (context.packageManager) {
            val activities = getPackageInfo(BuildConfig.APPLICATION_ID, PackageManager.GET_ACTIVITIES)
                ?.activities
                ?.filter { it.targetActivity != null }
                ?.associate { it.asComponentName() to it.enabled }
                .orEmpty()

            return activities.firstNotNullOfOrNull { entry ->
                when(getComponentEnabledSetting(entry.key)) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> entry.key
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> if (entry.value) entry.key else null
                    else -> null
                }
            }
        }
    }
}
