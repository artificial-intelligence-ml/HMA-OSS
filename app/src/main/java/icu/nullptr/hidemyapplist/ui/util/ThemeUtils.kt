package icu.nullptr.hidemyapplist.ui.util

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.StyleRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import com.google.android.material.color.DynamicColors
import icu.nullptr.hidemyapplist.MyApp.Companion.hmaApp
import icu.nullptr.hidemyapplist.service.PrefManager
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.ui.util.FixedSizeDrawable

object ThemeUtils {
    val isSystemAccent get() = DynamicColors.isDynamicColorAvailable() && PrefManager.followSystemAccent

    fun isNightMode(context: Context) = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun isUsingBlackTheme(context: Context) = PrefManager.blackDarkTheme && isNightMode(context)

    @StyleRes
    fun getOverlayThemeStyleRes(context: Context): Int {
        if (isUsingBlackTheme(context)) return R.style.ThemeOverlay_Black
        if (PrefManager.systemWallpaper) return R.style.ThemeOverlay_Wallpaper

        return R.style.ThemeOverlay
    }

    /**
     * Retrieve a color from the current [android.content.res.Resources.Theme].
     */
    @ColorInt
    fun Context.themeColor(
        @AttrRes themeAttrId: Int
    ): Int {
        val style = obtainStyledAttributes(intArrayOf(themeAttrId))
        val color = style.getColor(0, Color.MAGENTA)
        style.recycle()
        return color
    }

    @ColorInt
    fun Fragment.themeColor(
        @AttrRes themeAttrId: Int
    ) = requireContext().themeColor(themeAttrId)

    fun Context.attrDrawable(
        @AttrRes themeAttrId: Int
    ): Drawable? {
        val style = obtainStyledAttributes(intArrayOf(themeAttrId))
        val drawable = style.getDrawable(0)
        style.recycle()
        return drawable
    }

    fun Fragment.attrDrawable(
        @AttrRes themeAttrId: Int
    ) = requireContext().attrDrawable(themeAttrId)

    @ColorInt
    fun Fragment.getColor(
        @ColorRes colorId: Int
    ) = requireContext().getColor(colorId)

    fun Context.homeItemBackgroundColor(forceNoTrans: Boolean = false) = (if (isNightMode(this)) {
        themeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh)
    } else {
        themeColor(com.google.android.material.R.attr.colorSurfaceContainerLowest)
    }).let {
        if (!forceNoTrans && PrefManager.systemWallpaper) ColorUtils.setAlphaComponent(it, 0xAA) else it
    }

    fun Fragment.homeItemBackgroundColor(forceNoTrans: Boolean = false) = requireContext().homeItemBackgroundColor(forceNoTrans)

    fun Int.asDrawable(context: Context = hmaApp) = ResourcesCompat.getDrawable(context.resources, this, context.theme)!!

    fun Int.asDrawableFixed(context: Context = hmaApp, sizeDp: Int) =
        FixedSizeDrawable(asDrawable(context), sizeDp.dpToPx.toInt())
}
