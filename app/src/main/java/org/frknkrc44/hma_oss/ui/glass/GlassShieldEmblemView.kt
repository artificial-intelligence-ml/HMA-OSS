package org.frknkrc44.hma_oss.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils

/**
 * Static sculptural 3D translucent glass shield emblem with concentric refractive ring.
 * Matches the Sapphire Liquid Glass hero design using pure cached Canvas geometry (zero animations).
 */
class GlassShieldEmblemView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    @ColorInt
    private var accentColor: Int = 0xFF60A5FA.toInt()
    private var isNight: Boolean = true
    private var drawInnerRing: Boolean = true

    private val outerShieldPath = Path()
    private val innerShieldPath = Path()
    private val sheenPath = Path()

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val shieldFillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val shieldInnerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val shieldBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val shieldInnerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val ringGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val ringStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val ringSpecPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cx = 0f
    private var cy = 0f
    private var ringR = 0f
    private var w = 0f
    private var h = 0f

    fun configure(@ColorInt accent: Int, isNight: Boolean, showInnerRing: Boolean) {
        this.accentColor = accent
        this.isNight = isNight
        this.drawInnerRing = showInnerRing
        rebuildShaders()
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(width, height, oldw, oldh)
        w = width.toFloat()
        h = height.toFloat()
        cx = w * 0.5f
        cy = h * 0.50f
        buildShieldPath(outerShieldPath, scale = 0.76f)
        buildShieldPath(innerShieldPath, scale = 0.62f)
        ringR = minOf(w, h) * 0.16f

        // Upper-left glossy reflection slice inside shield
        sheenPath.reset()
        sheenPath.moveTo(cx - w * 0.36f, cy - h * 0.44f)
        sheenPath.lineTo(cx + w * 0.06f, cy - h * 0.44f)
        sheenPath.quadTo(cx - w * 0.08f, cy - h * 0.04f, cx - w * 0.30f, cy + h * 0.22f)
        sheenPath.lineTo(cx - w * 0.44f, cy + h * 0.10f)
        sheenPath.close()

        rebuildShaders()
    }

    private fun buildShieldPath(path: Path, scale: Float) {
        val s = minOf(w, h) * scale
        val halfW = s * 0.46f
        val topY = cy - s * 0.48f
        val shoulderY = cy - s * 0.30f
        val bottomY = cy + s * 0.52f

        path.reset()
        path.moveTo(cx, topY - s * 0.04f)
        path.cubicTo(
            cx + halfW * 0.38f, topY + s * 0.05f,
            cx + halfW * 0.74f, topY + s * 0.08f,
            cx + halfW, shoulderY,
        )
        path.cubicTo(
            cx + halfW * 1.02f, cy + s * 0.08f,
            cx + halfW * 0.64f, cy + s * 0.36f,
            cx, bottomY,
        )
        path.cubicTo(
            cx - halfW * 0.64f, cy + s * 0.36f,
            cx - halfW * 1.02f, cy + s * 0.08f,
            cx - halfW, shoulderY,
        )
        path.cubicTo(
            cx - halfW * 0.74f, topY + s * 0.08f,
            cx - halfW * 0.38f, topY + s * 0.05f,
            cx, topY - s * 0.04f,
        )
        path.close()
    }

    private fun rebuildShaders() {
        if (w <= 0f || h <= 0f) return
        val density = resources.displayMetrics.density
        val zeroAccent = ColorUtils.setAlphaComponent(accentColor, 0)

        haloPaint.shader = RadialGradient(
            cx, cy, minOf(w, h) * 0.50f,
            intArrayOf(
                ColorUtils.setAlphaComponent(accentColor, if (isNight) 0x5E else 0x34),
                ColorUtils.setAlphaComponent(accentColor, if (isNight) 0x1A else 0x10),
                zeroAccent,
            ),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP,
        )

        val shieldTop = ColorUtils.blendARGB(if (isNight) 0x7AFFFFFF else 0xF0FFFFFF.toInt(), accentColor, 0.34f)
        val shieldMid = ColorUtils.setAlphaComponent(accentColor, if (isNight) 0x38 else 0x24)
        val shieldBot = ColorUtils.blendARGB(if (isNight) 0x5A0F1D32 else 0x7AE4ECF8, accentColor, 0.44f)
        shieldFillPaint.shader = LinearGradient(
            cx - w * 0.30f, cy - h * 0.38f,
            cx + w * 0.30f, cy + h * 0.38f,
            intArrayOf(shieldTop, shieldMid, shieldBot),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )

        shieldInnerFillPaint.shader = LinearGradient(
            cx, cy - h * 0.30f,
            cx, cy + h * 0.34f,
            intArrayOf(
                ColorUtils.setAlphaComponent(accentColor, if (isNight) 0x34 else 0x1C),
                ColorUtils.setAlphaComponent(if (isNight) 0xFF0A1424.toInt() else 0xFFFFFFFF.toInt(), if (isNight) 0x5A else 0x5E),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        sheenPaint.shader = LinearGradient(
            cx - w * 0.30f, cy - h * 0.36f,
            cx + w * 0.04f, cy + h * 0.14f,
            intArrayOf(if (isNight) 0x4EFFFFFF else 0x99FFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        shieldBorderPaint.strokeWidth = 1.6f * density
        shieldBorderPaint.shader = LinearGradient(
            cx - w * 0.32f, cy - h * 0.36f,
            cx + w * 0.32f, cy + h * 0.38f,
            intArrayOf(
                if (isNight) 0xDCFFFFFF.toInt() else 0xFFFFFFFF.toInt(),
                ColorUtils.blendARGB(0x88FFFFFF.toInt(), accentColor, 0.55f),
                ColorUtils.setAlphaComponent(accentColor, 0xC4),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )

        shieldInnerRimPaint.strokeWidth = 1.0f * density
        shieldInnerRimPaint.color = if (isNight) 0x46FFFFFF else 0xAAFFFFFF.toInt()

        ringGlowPaint.shader = RadialGradient(
            cx, cy, ringR * 1.95f,
            intArrayOf(
                ColorUtils.setAlphaComponent(accentColor, if (isNight) 0x7A else 0x44),
                ColorUtils.setAlphaComponent(accentColor, if (isNight) 0x24 else 0x12),
                zeroAccent,
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )

        ringStrokePaint.strokeWidth = 4.6f * density
        ringStrokePaint.shader = LinearGradient(
            cx - ringR, cy - ringR, cx + ringR, cy + ringR,
            intArrayOf(
                ColorUtils.blendARGB(accentColor, 0xFFFFFFFF.toInt(), 0.45f),
                accentColor,
                ColorUtils.blendARGB(accentColor, 0xFFFFFFFF.toInt(), 0.18f),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )

        ringSpecPaint.strokeWidth = 1.25f * density
        ringSpecPaint.color = if (isNight) 0xCCFFFFFF.toInt() else 0xFFFFFFFF.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        if (w <= 0f || h <= 0f) return

        canvas.drawCircle(cx, cy, minOf(w, h) * 0.50f, haloPaint)
        canvas.drawPath(outerShieldPath, shieldFillPaint)
        canvas.drawPath(innerShieldPath, shieldInnerFillPaint)

        val save = canvas.save()
        canvas.clipPath(outerShieldPath)
        canvas.drawPath(sheenPath, sheenPaint)
        canvas.restoreToCount(save)

        canvas.drawPath(innerShieldPath, shieldInnerRimPaint)
        canvas.drawPath(outerShieldPath, shieldBorderPaint)

        if (drawInnerRing) {
            canvas.drawCircle(cx, cy, ringR * 1.95f, ringGlowPaint)
            canvas.drawCircle(cx, cy, ringR, ringStrokePaint)
            canvas.drawCircle(cx, cy, ringR * 0.72f, ringSpecPaint)
        }
    }
}
