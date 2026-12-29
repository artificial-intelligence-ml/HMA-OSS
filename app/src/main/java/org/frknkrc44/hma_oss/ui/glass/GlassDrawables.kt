package org.frknkrc44.hma_oss.ui.glass

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.themeColor
import org.frknkrc44.hma_oss.R

/**
 * Dynamically derived True Liquid Glass palette resolved from the active Material/Settings theme.
 * Zero hardcoded accent colors: changing Theme Color, Follow System Accent, Light/Dark,
 * Pure Black, or System Wallpaper updates every surface automatically on Activity recreate.
 */
data class GlassPalette(
    val isNight: Boolean,
    val isBlack: Boolean,
    val isWallpaper: Boolean,
    @ColorInt val primary: Int,
    @ColorInt val secondary: Int,
    @ColorInt val accent: Int,
    @ColorInt val accentSecondary: Int,
    @ColorInt val onAccent: Int,
    @ColorInt val bgTop: Int,
    @ColorInt val bgMid: Int,
    @ColorInt val bgBottom: Int,
    @ColorInt val orbPrimary: Int,
    @ColorInt val orbSecondary: Int,
    @ColorInt val orbTertiary: Int,
    @ColorInt val textPrimary: Int,
    @ColorInt val textSecondary: Int,
    @ColorInt val divider: Int,
    @ColorInt val ripple: Int,
    @ColorInt val statusActive: Int,
    @ColorInt val statusLoading: Int,
    @ColorInt val statusWarning: Int,
    @ColorInt val statusError: Int,
    @ColorInt val statusOffline: Int,
) {
    companion object {
        fun from(context: Context): GlassPalette {
            val isNight = ThemeUtils.isNightMode(context)
            val isBlack = ThemeUtils.isUsingBlackTheme(context)
            val isWallpaper = PrefManager.systemWallpaper

            val rawPrimary = context.themeColor(androidx.appcompat.R.attr.colorPrimary)
            val rawTertiary = context.themeColor(com.google.android.material.R.attr.colorTertiary)
            val rawSecondary = context.themeColor(com.google.android.material.R.attr.colorSecondary)
            val onPrimary = if (ColorUtils.calculateLuminance(rawPrimary) > 0.45) 0xFF06101E.toInt() else 0xFFF8FAFC.toInt()

            // Keep luminous optical glass hues on dark mode while honoring the user's chosen color.
            val accent = if (isNight) liftForDarkGlass(rawPrimary) else deepenForLightGlass(rawPrimary)
            val shiftedSecondary = hueShift(accent, 34f)
            val accentSecondary = ColorUtils.blendARGB(
                if (isNight) liftForDarkGlass(rawTertiary) else deepenForLightGlass(rawTertiary),
                shiftedSecondary,
                0.55f,
            )

            val bgTop: Int
            val bgMid: Int
            val bgBottom: Int
            val orbPrimary: Int
            val orbSecondary: Int
            val orbTertiary: Int
            val textPrimary: Int
            val textSecondary: Int
            val divider: Int
            val ripple: Int

            if (isNight || isWallpaper) {
                if (isBlack && !isWallpaper) {
                    bgTop = 0xFF000000.toInt()
                    bgMid = 0xFF020408.toInt()
                    bgBottom = 0xFF000000.toInt()
                    orbPrimary = ColorUtils.setAlphaComponent(accent, 0x3E)
                    orbSecondary = ColorUtils.setAlphaComponent(accentSecondary, 0x30)
                    orbTertiary = ColorUtils.setAlphaComponent(accent, 0x24)
                } else {
                    bgTop = ColorUtils.blendARGB(0xFF040710.toInt(), rawPrimary, 0.14f)
                    bgMid = ColorUtils.blendARGB(0xFF03060D.toInt(), rawSecondary, 0.07f)
                    bgBottom = ColorUtils.blendARGB(0xFF03050C.toInt(), rawTertiary, 0.12f)
                    orbPrimary = ColorUtils.setAlphaComponent(accent, 0x62)
                    orbSecondary = ColorUtils.setAlphaComponent(accentSecondary, 0x48)
                    orbTertiary = ColorUtils.setAlphaComponent(accent, 0x3C)
                }
                textPrimary = 0xFFF8FAFC.toInt()
                textSecondary = ColorUtils.blendARGB(0xFFA6B4C8.toInt(), accent, 0.10f)
                divider = 0x2AFFFFFF
                ripple = ColorUtils.setAlphaComponent(accent, 0x33)
            } else {
                bgTop = ColorUtils.blendARGB(0xFFE7EEFA.toInt(), rawPrimary, 0.12f)
                bgMid = ColorUtils.blendARGB(0xFFF3F6FD.toInt(), rawSecondary, 0.06f)
                bgBottom = ColorUtils.blendARGB(0xFFE5ECF9.toInt(), rawTertiary, 0.10f)
                orbPrimary = ColorUtils.setAlphaComponent(accent, 0x3A)
                orbSecondary = ColorUtils.setAlphaComponent(accentSecondary, 0x2E)
                orbTertiary = ColorUtils.setAlphaComponent(rawPrimary, 0x22)
                textPrimary = 0xFF0D1526.toInt()
                textSecondary = ColorUtils.blendARGB(0xFF475569.toInt(), deepenForLightGlass(rawPrimary), 0.12f)
                divider = 0x220F172A
                ripple = ColorUtils.setAlphaComponent(rawPrimary, 0x24)
            }

            return GlassPalette(
                isNight = isNight,
                isBlack = isBlack,
                isWallpaper = isWallpaper,
                primary = rawPrimary,
                secondary = rawSecondary,
                accent = accent,
                accentSecondary = accentSecondary,
                onAccent = onPrimary,
                bgTop = bgTop,
                bgMid = bgMid,
                bgBottom = bgBottom,
                orbPrimary = orbPrimary,
                orbSecondary = orbSecondary,
                orbTertiary = orbTertiary,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                divider = divider,
                ripple = ripple,
                statusActive = accent,
                statusLoading = context.getColor(R.color.glass_status_loading),
                statusWarning = context.getColor(R.color.glass_status_sick),
                statusError = context.getColor(R.color.glass_status_mismatch),
                statusOffline = context.getColor(R.color.glass_status_offline),
            )
        }

        private fun liftForDarkGlass(@ColorInt color: Int): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color, hsl)
            hsl[1] = hsl[1].coerceIn(0.48f, 0.92f)
            hsl[2] = hsl[2].coerceIn(0.64f, 0.78f)
            return ColorUtils.HSLToColor(hsl)
        }

        private fun deepenForLightGlass(@ColorInt color: Int): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color, hsl)
            hsl[1] = hsl[1].coerceIn(0.50f, 0.92f)
            hsl[2] = hsl[2].coerceIn(0.36f, 0.50f)
            return ColorUtils.HSLToColor(hsl)
        }

        private fun hueShift(@ColorInt color: Int, degrees: Float): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color, hsl)
            hsl[0] = (hsl[0] + degrees + 360f) % 360f
            return ColorUtils.HSLToColor(hsl)
        }
    }
}

enum class GlassStyle {
    HERO,
    CARD,
    ROW,
    INSET_WELL,
    PILL,
    CIRCLE_BADGE,
    ICON_BUTTON,
    TOOLBAR,
    DIALOG,
}

/**
 * Static layered ambient backdrop with theme-colored luminous orbs so translucent glass panels
 * visually refract color and depth with zero runtime blur or animation overhead.
 * All gradients fade toward alpha-zero of their own RGB to avoid muddy grey banding.
 */
class GlassCanvasDrawable(private val palette: GlassPalette) : Drawable() {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val orb1Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val orb2Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val orb3Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        basePaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(palette.bgTop, palette.bgMid, palette.bgBottom),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        orb1Paint.shader = RadialGradient(
            w * 0.78f, h * 0.16f, maxOf(w, h * 0.5f) * 0.74f,
            intArrayOf(
                palette.orbPrimary,
                ColorUtils.setAlphaComponent(palette.orbPrimary, 0x1A),
                ColorUtils.setAlphaComponent(palette.orbPrimary, 0),
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        orb2Paint.shader = RadialGradient(
            w * 0.16f, h * 0.56f, w * 0.88f,
            intArrayOf(
                palette.orbSecondary,
                ColorUtils.setAlphaComponent(palette.orbSecondary, 0x14),
                ColorUtils.setAlphaComponent(palette.orbSecondary, 0),
            ),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP,
        )
        orb3Paint.shader = RadialGradient(
            w * 0.84f, h * 0.86f, w * 0.80f,
            intArrayOf(
                palette.orbTertiary,
                ColorUtils.setAlphaComponent(palette.orbTertiary, 0),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        canvas.drawRect(bounds, basePaint)
        canvas.drawRect(bounds, orb1Paint)
        canvas.drawRect(bounds, orb2Paint)
        canvas.drawRect(bounds, orb3Paint)
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
        orb1Paint.alpha = alpha
        orb2Paint.alpha = alpha
        orb3Paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
        orb1Paint.colorFilter = colorFilter
        orb2Paint.colorFilter = colorFilter
        orb3Paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/**
 * True optical Liquid Glass panel drawable (pure static Canvas shaders, cached on resize):
 * 1. Smoked translucent frosted fill letting ambient orbs shine through
 * 2. Internal radial refraction glow tinted by accent (fading to zero-alpha accent)
 * 3. Curved diagonal glossy reflection sweep across upper-left (fading to 0x00FFFFFF)
 * 4. Crisp horizontal optical top-edge specular glint line (zero circular blotch)
 * 5. Fresnel angled specular rim stroke + subtle inner bevel line on HERO
 */
class GlassPanelDrawable(
    private val palette: GlassPalette,
    private val style: GlassStyle,
    private val cornerRadiusPx: Float,
    private val density: Float,
    @ColorInt accentOverride: Int? = null,
) : Drawable() {

    private var tintAccent: Int = accentOverride ?: palette.accent
    private val rect = RectF()
    private val innerRect = RectF()
    private val clipPath = Path()
    private val sheenPath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val topGlintPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        this.style = Paint.Style.STROKE
    }
    private val innerBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        this.style = Paint.Style.STROKE
    }
    private val bottomDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val strokePx = when (style) {
        GlassStyle.HERO -> 1.25f * density
        GlassStyle.CIRCLE_BADGE, GlassStyle.ICON_BUTTON, GlassStyle.PILL -> 1.1f * density
        GlassStyle.DIALOG -> 1.2f * density
        GlassStyle.TOOLBAR -> 0f
        else -> 1.0f * density
    }.coerceAtLeast(if (style == GlassStyle.TOOLBAR) 0f else 1f)

    fun setAccent(@ColorInt color: Int) {
        if (tintAccent == color) return
        tintAccent = color
        rebuildShaders()
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val half = strokePx * 0.5f
        rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half)
        val bevelInset = strokePx + 0.85f * density
        innerRect.set(
            bounds.left + bevelInset,
            bounds.top + bevelInset,
            bounds.right - bevelInset,
            bounds.bottom - bevelInset,
        )
        rebuildPaths()
        rebuildShaders()
    }

    private fun radius(): Float {
        val maxR = minOf(rect.width(), rect.height()) * 0.5f
        return when (style) {
            GlassStyle.CIRCLE_BADGE, GlassStyle.ICON_BUTTON -> maxR
            GlassStyle.TOOLBAR -> 0f
            else -> cornerRadiusPx.coerceAtMost(maxR)
        }
    }

    private fun rebuildPaths() {
        val r = radius()
        clipPath.reset()
        if (style == GlassStyle.TOOLBAR) {
            clipPath.addRect(rect, Path.Direction.CW)
        } else {
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
        }

        // Smooth curved diagonal glass reflection plane across upper-left
        sheenPath.reset()
        val w = rect.width()
        val h = rect.height()
        if (w > 0f && h > 0f) {
            sheenPath.moveTo(rect.left, rect.top)
            sheenPath.lineTo(rect.left + w * 0.44f, rect.top)
            sheenPath.quadTo(
                rect.left + w * 0.22f, rect.top + h * 0.24f,
                rect.left, rect.top + h * 0.58f,
            )
            sheenPath.close()
        }
    }

    private fun rebuildShaders() {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return

        val darkGlass = palette.isNight || palette.isWallpaper
        val fillTop: Int
        val fillMid: Int
        val fillBottom: Int
        val borderTop: Int
        val borderMid: Int
        val borderBottom: Int

        if (darkGlass) {
            // Smoked translucent crystal letting midnight orbs refract through with crisp contrast
            when (style) {
                GlassStyle.HERO -> {
                    fillTop = ColorUtils.blendARGB(0x2BFFFFFF, tintAccent, 0.20f)
                    fillMid = ColorUtils.blendARGB(0x160C1628, tintAccent, 0.14f)
                    fillBottom = ColorUtils.blendARGB(0x1A060C18, tintAccent, 0.10f)
                    borderTop = ColorUtils.blendARGB(0xCCFFFFFF.toInt(), tintAccent, 0.12f)
                    borderMid = 0x30FFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x72)
                }
                GlassStyle.CARD -> {
                    fillTop = ColorUtils.blendARGB(0x22FFFFFF, tintAccent, 0.14f)
                    fillMid = ColorUtils.blendARGB(0x140A1322, tintAccent, 0.08f)
                    fillBottom = ColorUtils.blendARGB(0x18060B16, tintAccent, 0.08f)
                    borderTop = 0xA8FFFFFF.toInt()
                    borderMid = 0x26FFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x58)
                }
                GlassStyle.ROW -> {
                    fillTop = ColorUtils.blendARGB(0x1CFFFFFF, tintAccent, 0.08f)
                    fillMid = 0x160B1220
                    fillBottom = ColorUtils.blendARGB(0x18060B15, tintAccent, 0.06f)
                    borderTop = 0x72FFFFFF
                    borderMid = 0x20FFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x42)
                }
                GlassStyle.INSET_WELL -> {
                    fillTop = 0x3A03060E
                    fillMid = 0x2A050914
                    fillBottom = 0x34060B16
                    borderTop = 0x2CFFFFFF
                    borderMid = 0x1EFFFFFF
                    borderBottom = 0x3AFFFFFF
                }
                GlassStyle.PILL -> {
                    fillTop = ColorUtils.blendARGB(0x24FFFFFF, tintAccent, 0.22f)
                    fillMid = ColorUtils.blendARGB(0x160B1424, tintAccent, 0.18f)
                    fillBottom = ColorUtils.blendARGB(0x1C080F1D, tintAccent, 0.16f)
                    borderTop = ColorUtils.blendARGB(0xB8FFFFFF.toInt(), tintAccent, 0.22f)
                    borderMid = ColorUtils.setAlphaComponent(tintAccent, 0x40)
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x6E)
                }
                GlassStyle.CIRCLE_BADGE -> {
                    fillTop = ColorUtils.blendARGB(0x4CFFFFFF, tintAccent, 0.44f)
                    fillMid = ColorUtils.blendARGB(0x2EFFFFFF, tintAccent, 0.40f)
                    fillBottom = ColorUtils.blendARGB(0x28081224, tintAccent, 0.50f)
                    borderTop = ColorUtils.blendARGB(0xE2FFFFFF.toInt(), tintAccent, 0.18f)
                    borderMid = ColorUtils.setAlphaComponent(tintAccent, 0x6E)
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0xA8)
                }
                GlassStyle.ICON_BUTTON -> {
                    fillTop = ColorUtils.blendARGB(0x2CFFFFFF, tintAccent, 0.14f)
                    fillMid = 0x1AFFFFFF
                    fillBottom = 0x18070E1A
                    borderTop = 0xC4FFFFFF.toInt()
                    borderMid = 0x2EFFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x60)
                }
                GlassStyle.TOOLBAR -> {
                    fillTop = ColorUtils.blendARGB(0xA6060C18.toInt(), palette.primary, 0.10f)
                    fillMid = fillTop
                    fillBottom = 0x8A050912.toInt()
                    borderTop = 0x00FFFFFF
                    borderMid = 0x00FFFFFF
                    borderBottom = 0x00FFFFFF
                }
                GlassStyle.DIALOG -> {
                    fillTop = ColorUtils.blendARGB(0xEC11192A.toInt(), palette.primary, 0.14f)
                    fillMid = 0xF00B1220.toInt()
                    fillBottom = ColorUtils.blendARGB(0xF4080D18.toInt(), palette.accentSecondary, 0.08f)
                    borderTop = 0xB0FFFFFF.toInt()
                    borderMid = 0x2EFFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x62)
                }
            }
        } else {
            // Crystal frosted pearl glass for Light Mode (fade always to 0x00FFFFFF)
            when (style) {
                GlassStyle.HERO -> {
                    fillTop = ColorUtils.blendARGB(0xD8FFFFFF.toInt(), tintAccent, 0.07f)
                    fillMid = ColorUtils.blendARGB(0xA6FFFFFF.toInt(), tintAccent, 0.04f)
                    fillBottom = ColorUtils.blendARGB(0xBAF2F6FE.toInt(), tintAccent, 0.08f)
                    borderTop = 0xFFFFFFFF.toInt()
                    borderMid = 0x90FFFFFF.toInt()
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x4E)
                }
                GlassStyle.CARD, GlassStyle.ROW, GlassStyle.PILL -> {
                    fillTop = ColorUtils.blendARGB(0xD0FFFFFF.toInt(), tintAccent, 0.05f)
                    fillMid = 0x9EFFFFFF.toInt()
                    fillBottom = ColorUtils.blendARGB(0xB4F1F5FD.toInt(), tintAccent, 0.07f)
                    borderTop = 0xFFFFFFFF.toInt()
                    borderMid = 0x84FFFFFF.toInt()
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x40)
                }
                GlassStyle.INSET_WELL -> {
                    fillTop = 0x140F172A
                    fillMid = 0x0B0F172A
                    fillBottom = 0x120F172A
                    borderTop = 0x72FFFFFF
                    borderMid = 0x180F172A
                    borderBottom = 0xAAFFFFFF.toInt()
                }
                GlassStyle.CIRCLE_BADGE -> {
                    fillTop = ColorUtils.blendARGB(0xF2FFFFFF.toInt(), tintAccent, 0.14f)
                    fillMid = ColorUtils.blendARGB(0xCCFFFFFF.toInt(), tintAccent, 0.16f)
                    fillBottom = ColorUtils.blendARGB(0xACFFFFFF.toInt(), tintAccent, 0.24f)
                    borderTop = 0xFFFFFFFF.toInt()
                    borderMid = ColorUtils.setAlphaComponent(tintAccent, 0x36)
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x62)
                }
                GlassStyle.ICON_BUTTON -> {
                    fillTop = 0xE6FFFFFF.toInt()
                    fillMid = 0xBAFFFFFF.toInt()
                    fillBottom = ColorUtils.blendARGB(0xCCF2F6FD.toInt(), tintAccent, 0.08f)
                    borderTop = 0xFFFFFFFF.toInt()
                    borderMid = 0x72FFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x44)
                }
                GlassStyle.TOOLBAR -> {
                    fillTop = ColorUtils.blendARGB(0xDCF5F8FE.toInt(), palette.primary, 0.05f)
                    fillMid = fillTop
                    fillBottom = 0xCCF0F5FC.toInt()
                    borderTop = 0x00FFFFFF
                    borderMid = 0x00FFFFFF
                    borderBottom = 0x00FFFFFF
                }
                GlassStyle.DIALOG -> {
                    fillTop = 0xF6FFFFFF.toInt()
                    fillMid = 0xF2F7F9FE.toInt()
                    fillBottom = ColorUtils.blendARGB(0xF6F0F4FC.toInt(), tintAccent, 0.06f)
                    borderTop = 0xFFFFFFFF.toInt()
                    borderMid = 0x72FFFFFF
                    borderBottom = ColorUtils.setAlphaComponent(tintAccent, 0x44)
                }
            }
        }

        fillPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(fillTop, fillMid, fillBottom),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )

        val glowAlpha = when (style) {
            GlassStyle.HERO -> if (darkGlass) 0x54 else 0x24
            GlassStyle.CARD -> if (darkGlass) 0x30 else 0x16
            GlassStyle.CIRCLE_BADGE -> if (darkGlass) 0x5A else 0x2A
            else -> 0
        }
        glowPaint.shader = if (glowAlpha > 0) {
            val gx = if (style == GlassStyle.HERO) rect.centerX() else rect.left + w * 0.24f
            val gy = if (style == GlassStyle.HERO) rect.top + h * 0.24f else rect.top + h * 0.28f
            val gr = if (style == GlassStyle.HERO) w * 0.72f else maxOf(w, h) * 0.85f
            RadialGradient(
                gx, gy, gr,
                intArrayOf(
                    ColorUtils.setAlphaComponent(tintAccent, glowAlpha),
                    ColorUtils.setAlphaComponent(tintAccent, 0),
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            null
        }

        // Fade strictly toward 0x00FFFFFF to prevent grey mid-tone banding
        sheenPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left + w * 0.40f, rect.top + h * 0.52f,
            intArrayOf(
                if (darkGlass) 0x28FFFFFF else 0x62FFFFFF,
                if (darkGlass) 0x0DFFFFFF else 0x20FFFFFF,
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )

        // Crisp thin horizontal specular glint along the top edge (replaces circular spotlight blob)
        val glintPeak = if (darkGlass) 0x9CFFFFFF.toInt() else 0xFFFFFFFF.toInt()
        topGlintPaint.strokeWidth = 1.6f * density
        topGlintPaint.shader = LinearGradient(
            rect.left + w * 0.08f, rect.top, rect.right - w * 0.14f, rect.top,
            intArrayOf(0x00FFFFFF, glintPeak, 0x00FFFFFF),
            floatArrayOf(0f, 0.28f, 1f),
            Shader.TileMode.CLAMP,
        )

        borderPaint.strokeWidth = strokePx
        borderPaint.shader = if (strokePx > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(borderTop, borderMid, borderBottom),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            null
        }

        innerBevelPaint.strokeWidth = (0.75f * density).coerceAtLeast(1f)
        innerBevelPaint.color = if (darkGlass) 0x1EFFFFFF else 0x7AFFFFFF

        bottomDividerPaint.color = palette.divider
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val r = radius()

        if (style == GlassStyle.TOOLBAR) {
            canvas.drawRect(rect, fillPaint)
            val divH = (1f * density).coerceAtLeast(1f)
            canvas.drawRect(
                bounds.left.toFloat(),
                bounds.bottom - divH,
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
                bottomDividerPaint,
            )
            return
        }

        // 1. Smoked translucent glass body
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // 2. Internal accent glow + curved diagonal gloss sheen
        val save = canvas.save()
        canvas.clipPath(clipPath)
        if (glowPaint.shader != null) {
            canvas.drawRect(rect, glowPaint)
        }
        if (style == GlassStyle.HERO || style == GlassStyle.CARD || style == GlassStyle.CIRCLE_BADGE || style == GlassStyle.ICON_BUTTON) {
            canvas.drawPath(sheenPath, sheenPaint)
        }
        canvas.restoreToCount(save)

        // 3. Subtle inner bevel line on Hero panel
        if (style == GlassStyle.HERO) {
            val ir = (r - 1.5f * density).coerceAtLeast(0f)
            canvas.drawRoundRect(innerRect, ir, ir, innerBevelPaint)
        }

        // 4. Fresnel angled specular rim stroke
        if (strokePx > 0f) {
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }

        // 5. Crisp optical top-edge horizontal glint highlight
        if (style == GlassStyle.HERO || style == GlassStyle.CARD || style == GlassStyle.PILL) {
            val inset = maxOf(r * 0.65f, 8f * density)
            if (rect.right - inset > rect.left + inset) {
                val y = rect.top + strokePx * 0.45f
                canvas.drawLine(rect.left + inset, y, rect.right - inset * 1.1f, y, topGlintPaint)
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        glowPaint.alpha = alpha
        sheenPaint.alpha = alpha
        topGlintPaint.alpha = alpha
        borderPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        glowPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object GlassDrawables {
    fun panel(
        context: Context,
        palette: GlassPalette,
        style: GlassStyle,
        cornerRadiusDp: Float,
        @ColorInt accentOverride: Int? = null,
        ripple: Boolean = false,
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val rPx = cornerRadiusDp * density
        val content = GlassPanelDrawable(palette, style, rPx, density, accentOverride)
        if (!ripple) return content

        val radii = FloatArray(8) { rPx }
        val mask = ShapeDrawable(RoundRectShape(radii, null, null))
        return RippleDrawable(ColorStateList.valueOf(palette.ripple), content, mask)
    }

    fun miniBar(
        @ColorInt startColor: Int,
        @ColorInt endColor: Int,
        cornerRadiusPx: Float,
    ): Drawable {
        return android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(startColor, endColor),
        ).apply {
            cornerRadius = cornerRadiusPx
        }
    }
}
