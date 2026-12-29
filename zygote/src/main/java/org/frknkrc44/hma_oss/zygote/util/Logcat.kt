package org.frknkrc44.hma_oss.zygote.util

import android.util.Log
import org.frknkrc44.hma_oss.common.BuildConfig

@Suppress("SpellCheckingInspection", "unused")
object Logcat {
    inline fun logV(tag: String, cause: Throwable? = null, msg: () -> String) {}

    inline fun logD(tag: String, cause: Throwable? = null, msg: () -> String) {}

    inline fun logI(tag: String, cause: Throwable? = null, msg: () -> String) {}

    inline fun logW(tag: String, cause: Throwable? = null, msg: () -> String) {}

    inline fun logE(tag: String, cause: Throwable? = null, msg: () -> String) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, msg(), cause)
        }
    }

    @JvmStatic
    fun logELegacy(tag: String, msg: String, cause: Throwable?) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, msg, cause)
        }
    }

    inline fun logWithLevel(level: Int, tag: String, cause: Throwable? = null, msg: () -> String) {
        if (BuildConfig.DEBUG && level == Log.ERROR) {
            Log.e(tag, msg(), cause)
        }
    }
}
