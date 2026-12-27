package com.antigravity.mobile.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

data class StarMotionSample(
    val rotationDeg: Float,
    val scaleX: Float,
    val scaleY: Float,
    val waistFactor: Float
)

/**
 * Evaluates a cubic-bezier Y(x) curve by Newton-Raphson inversion of X(t).
 * Used for smooth elastic gliding easing.
 */
private fun evalCubicBezierY(x1: Float, y1: Float, x2: Float, y2: Float, x: Float): Float {
    val cx = x.coerceIn(0f, 1f)
    if (cx <= 0f) return 0f
    if (cx >= 1f) return 1f
    var t = cx
    for (i in 0 until 8) {
        val inv = 1f - t
        val bx = 3f * inv * inv * t * x1 + 3f * inv * t * t * x2 + t * t * t
        val dbx = 3f * inv * inv * x1 + 6f * inv * t * (x2 - x1) + 3f * t * t * (1f - x2)
        val err = bx - cx
        if (abs(err) < 1e-4f || abs(dbx) < 1e-5f) break
        t = (t - err / dbx).coerceIn(0f, 1f)
    }
    val inv = 1f - t
    return 3f * inv * inv * t * y1 + 3f * inv * t * t * y2 + t * t * t
}

/**
 * Samples one smooth, graceful cycle at normalized [phase] in [0f, 1f).
 */
fun sampleQElasticMotion(phase: Float): StarMotionSample {
    val p = ((phase % 1f) + 1f) % 1f
    val glide = evalCubicBezierY(0.45f, 0f, 0.2f, 1f, p)
    val baseRot = glide * 90f
    val breath = 0.99f + 0.05f * sin(2.0 * PI * p).toFloat()

    return StarMotionSample(
        rotationDeg = baseRot,
        scaleX = breath,
        scaleY = breath,
        waistFactor = 0.46f
    )
}

/**
 * Crisp, sharp-tipped official Gemini 4-point star contour centered at (0, 0).
 */
private fun buildOfficialGeminiStarPath(radius: Float, waistFactor: Float = 0.46f): Path {
    val tw = radius * 0.008f
    val ty = radius * 0.994f
    val cp = radius * waistFactor
    return Path().apply {
        moveTo(tw, -ty)
        cubicTo(tw, -cp, cp, -tw, ty, -tw)
        quadTo(radius, 0f, ty, tw)
        cubicTo(cp, tw, tw, cp, tw, ty)
        quadTo(0f, radius, -tw, ty)
        cubicTo(-tw, cp, -cp, tw, -ty, tw)
        quadTo(-radius, 0f, -ty, -tw)
        cubicTo(-cp, -tw, -tw, -cp, -tw, -ty)
        quadTo(0f, -radius, tw, -ty)
        close()
    }
}

object GeminiRainbowStarRenderer {

    private val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val staticIcon: Bitmap by lazy {
        renderFrame(sizePx = 128, phase = 0f, isAnimating = false, monochrome = false)
    }

    fun drawStar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        rotationDeg: Float = 0f,
        scaleX: Float = 1f,
        scaleY: Float = 1f,
        waistFactor: Float = 0.46f,
        monochrome: Boolean = false
    ) {
        if (radius <= 0f || !radius.isFinite()) return
        val path = buildOfficialGeminiStarPath(radius, waistFactor)
        canvas.save()
        canvas.translate(cx, cy)
        if (rotationDeg != 0f) canvas.rotate(rotationDeg)
        if (scaleX != 1f || scaleY != 1f) canvas.scale(scaleX, scaleY)

        if (monochrome) {
            val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xFFFFFFFF.toInt()
            }
            canvas.drawPath(path, monoPaint)
        } else {
            canvas.clipPath(path)
            val b = radius * 1.2f

            // 1. Base Blue field sweeping left-to-right into deep Google Blue
            meshPaint.shader = LinearGradient(
                -radius * 0.7f, -radius * 0.2f,
                radius * 0.95f, radius * 0.15f,
                intArrayOf(0xFF4285F4.toInt(), 0xFF3186FF.toInt(), 0xFF1A73E8.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(-b, -b, b, b, meshPaint)

            // 2. Top Red glow (softly blending purple/violet into Blue)
            meshPaint.shader = RadialGradient(
                -radius * 0.08f, -radius * 0.95f,
                radius * 1.25f,
                intArrayOf(0xFFFA3E3E.toInt(), 0xF5EA4335.toInt(), 0x88BA4B9C.toInt(), 0x003186FF),
                floatArrayOf(0f, 0.32f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(-b, -b, b, b, meshPaint)

            // 3. Bottom Green glow (softly blending teal into Blue)
            meshPaint.shader = RadialGradient(
                -radius * 0.08f, radius * 0.95f,
                radius * 1.22f,
                intArrayOf(0xFF00B856.toInt(), 0xF522B159.toInt(), 0x8018A58E.toInt(), 0x003186FF),
                floatArrayOf(0f, 0.32f, 0.64f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(-b, -b, b, b, meshPaint)

            // 4. Left Yellow/Amber glow seamlessly bridges Red above and Green below
            meshPaint.shader = RadialGradient(
                -radius * 0.96f, 0f,
                radius * 1.10f,
                intArrayOf(0xFFFFBA00.toInt(), 0xFCFBBC04.toInt(), 0xA8F6A01A.toInt(), 0x33D8B838, 0x00FFBA00),
                floatArrayOf(0f, 0.28f, 0.56f, 0.80f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(-b, -b, b, b, meshPaint)

            // 5. Right-Center Blue anchor ensures clean transition with zero center singularity
            meshPaint.shader = RadialGradient(
                radius * 0.65f, 0f,
                radius * 0.95f,
                intArrayOf(0xF02B7FFF.toInt(), 0x7A3186FF, 0x003186FF),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(-b, -b, b, b, meshPaint)
            meshPaint.shader = null
        }

        canvas.restore()
    }

    fun renderFrame(
        sizePx: Int = 96,
        phase: Float = 0f,
        isAnimating: Boolean = false,
        monochrome: Boolean = false
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = sizePx * 0.5f
        val cy = sizePx * 0.5f
        val radius = sizePx * 0.45f

        val sample = if (isAnimating) {
            sampleQElasticMotion(phase)
        } else {
            StarMotionSample(
                rotationDeg = 0f,
                scaleX = 1f,
                scaleY = 1f,
                waistFactor = 0.46f
            )
        }

        drawStar(
            canvas = canvas,
            cx = cx,
            cy = cy,
            radius = radius,
            rotationDeg = sample.rotationDeg,
            scaleX = sample.scaleX,
            scaleY = sample.scaleY,
            waistFactor = sample.waistFactor,
            monochrome = monochrome
        )
        return bmp
    }
}
