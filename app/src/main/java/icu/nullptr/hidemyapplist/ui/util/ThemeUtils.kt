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

    /**
     * Calmed primary accent derived from the active wallpaper Dynamic Color (or Mint fallback),
     * preventing overly bright/neon OEM Monet seeds from hurting icon/text legibility.
     */
    @ColorInt
    fun Context.calmAccentColor(): Int {
        val raw = themeColor(androidx.appcompat.R.attr.colorPrimary)
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(raw, hsl)
        if (isNightMode(this)) {
            hsl[1] = hsl[1].coerceAtMost(0.65f)
            hsl[2] = hsl[2].coerceIn(0.66f, 0.78f)
        } else {
            hsl[1] = hsl[1].coerceAtMost(0.75f)
            hsl[2] = hsl[2].coerceIn(0.24f, 0.36f)
        }
        return ColorUtils.HSLToColor(hsl)
    }

    @ColorInt
    fun Context.calmCanvasColor(): Int {
        val accent = calmAccentColor()
        return when {
            isUsingBlackTheme(this) -> Color.BLACK
            isNightMode(this) -> ColorUtils.blendARGB(0xFF0E1213.toInt(), accent, 0.03f)
            else -> ColorUtils.blendARGB(0xFFF5F7F9.toInt(), accent, 0.025f)
        }
    }

    @ColorInt
    fun Context.calmCardColor(): Int {
        val accent = calmAccentColor()
        return when {
            isUsingBlackTheme(this) -> 0xFF131817.toInt()
            isNightMode(this) -> ColorUtils.blendARGB(0xFF161B1D.toInt(), accent, 0.035f)
            else -> Color.WHITE
        }
    }

    @ColorInt
    fun Context.calmStrokeColor(): Int {
        return when {
            isUsingBlackTheme(this) -> 0xFF222A28.toInt()
            isNightMode(this) -> 0xFF262F2D.toInt()
            else -> 0xFFE6EAEF.toInt()
        }
    }

    @ColorInt
    fun Context.calmBadgeBgColor(): Int {
        val accent = calmAccentColor()
        return if (isNightMode(this)) {
            ColorUtils.blendARGB(calmCardColor(), accent, 0.18f)
        } else {
            ColorUtils.blendARGB(Color.WHITE, accent, 0.12f)
        }
    }

    @ColorInt
    fun Context.calmTextPrimaryColor(): Int {
        return if (isNightMode(this)) 0xFFE9EFEC.toInt() else 0xFF141B22.toInt()
    }

    @ColorInt
    fun Context.calmTextSecondaryColor(): Int {
        return if (isNightMode(this)) 0xFF9AA8A2.toInt() else 0xFF616E7C.toInt()
    }

    fun Context.homeItemBackgroundColor(forceNoTrans: Boolean = false) = calmCardColor().let {
        if (!forceNoTrans && PrefManager.systemWallpaper) ColorUtils.setAlphaComponent(it, 0xCC) else it
    }

    fun Fragment.homeItemBackgroundColor(forceNoTrans: Boolean = false) = requireContext().homeItemBackgroundColor(forceNoTrans)

    fun Int.asDrawable(context: Context = hmaApp) = ResourcesCompat.getDrawable(context.resources, this, context.theme)!!

    fun Int.asDrawableFixed(context: Context = hmaApp, sizeDp: Int) =
        FixedSizeDrawable(asDrawable(context), sizeDp.dpToPx.toInt())
}
