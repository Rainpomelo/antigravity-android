package com.antigravity.mobile.core

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, non-touchable, zero-latency animated mouse pointer overlay shown during
 * automated taps and swipes. Never blocks callers or touches, and hides automatically
 * during full-screen screenshot capture.
 */
object ControlPointerOverlay {

    private const val TAG = "ControlPointerOverlay"
    private const val IDLE_DISMISS_MS = 2_400L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val suppressedForCapture = AtomicBoolean(false)

    private var activeWm: WindowManager? = null
    private var activeView: PointerOverlayView? = null
    private var pendingDismissRunnable: Runnable? = null

    fun showTap(context: Context, x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        FloatingOverlayManager.markAutomatedTouch()
        val appCtx = context.applicationContext
        if (!AppPrefs(appCtx).showControlPointer) return
        mainHandler.post {
            val view = ensureAttachedLocked(appCtx) ?: return@post
            cancelPendingDismissLocked()
            if (!suppressedForCapture.get()) {
                view.visibility = View.VISIBLE
            }
            view.animateTap(x, y)
            scheduleAutoDismissLocked(IDLE_DISMISS_MS)
        }
    }

    fun showSwipe(
        context: Context,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long = 320L
    ) {
        if (!x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) return
        FloatingOverlayManager.markAutomatedTouch()
        val appCtx = context.applicationContext
        if (!AppPrefs(appCtx).showControlPointer) return
        mainHandler.post {
            val view = ensureAttachedLocked(appCtx) ?: return@post
            cancelPendingDismissLocked()
            if (!suppressedForCapture.get()) {
                view.visibility = View.VISIBLE
            }
            view.animateSwipe(x1, y1, x2, y2, durationMs.coerceIn(220L, 650L))
            scheduleAutoDismissLocked(IDLE_DISMISS_MS + durationMs.coerceIn(220L, 650L))
        }
    }

    fun dismissSoon(delayMs: Long = 550L) {
        mainHandler.post {
            if (activeView == null) return@post
            scheduleAutoDismissLocked(delayMs.coerceAtLeast(0L))
        }
    }

    fun hideImmediately() {
        mainHandler.post {
            cancelPendingDismissLocked()
            detachLocked()
        }
    }

    fun detach() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cancelPendingDismissLocked()
            detachLocked()
        } else {
            mainHandler.post {
                cancelPendingDismissLocked()
                detachLocked()
            }
        }
    }

    fun setSuppressedForCapture(suppressed: Boolean) {
        suppressedForCapture.set(suppressed)
        val apply = {
            activeView?.let { v ->
                v.alpha = if (suppressed) 0f else 1f
                v.visibility = if (suppressed) View.INVISIBLE else View.VISIBLE
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply()
            return
        }
        val view = activeView ?: return
        val latch = CountDownLatch(1)
        mainHandler.post {
            runCatching { apply() }
            if (suppressed && view.isAttachedToWindow) {
                view.invalidate()
                view.postOnAnimation {
                    view.postOnAnimation {
                        mainHandler.postDelayed({ latch.countDown() }, 32L)
                    }
                }
            } else {
                latch.countDown()
            }
        }
        runCatching { latch.await(160L, TimeUnit.MILLISECONDS) }
    }

    private fun cancelPendingDismissLocked() {
        pendingDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingDismissRunnable = null
    }

    private fun scheduleAutoDismissLocked(delayMs: Long) {
        cancelPendingDismissLocked()
        val r = Runnable {
            pendingDismissRunnable = null
            val view = activeView ?: return@Runnable
            view.animateFadeOut {
                if (activeView === view) {
                    detachLocked()
                }
            }
        }
        pendingDismissRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun ensureAttachedLocked(fallbackAppContext: Context): PointerOverlayView? {
        activeView?.let { existing ->
            if (existing.isAttachedToWindow) return existing
            detachLocked()
        }

        val acc = AgyAccessibilityService.instance
        val windowType: Int
        val hostCtx: Context
        when {
            acc != null -> {
                hostCtx = acc
                windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            }
            Settings.canDrawOverlays(fallbackAppContext) -> {
                hostCtx = fallbackAppContext
                windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
            }
            else -> return null
        }

        val wm = hostCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return null
        val view = PointerOverlayView(hostCtx)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "AgyControlPointer"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return runCatching {
            wm.addView(view, lp)
            activeWm = wm
            activeView = view
            view
        }.getOrElse { e ->
            Log.w(TAG, "Failed to attach pointer overlay: ${e.message}")
            null
        }
    }

    private fun detachLocked() {
        val view = activeView
        val wm = activeWm
        activeView = null
        activeWm = null
        if (view != null) {
            view.cancelAllAnimations()
            if (wm != null && view.isAttachedToWindow) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }

    private class PointerOverlayView(context: Context) : View(context) {

        private val density = context.resources.displayMetrics.density
        private val screenLoc = IntArray(2)

        private val easeOutCubic = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        private val easeOutBack = PathInterpolator(0.18f, 1.32f, 0.32f, 1f)
        private val easeOutFast = PathInterpolator(0.2f, 0f, 0.2f, 1f)
        private val easeInSmooth = PathInterpolator(0.4f, 0f, 1f, 1f)
        private val easeInOutSmooth = PathInterpolator(0.32f, 0f, 0.24f, 1f)
        private val rippleEase = DecelerateInterpolator(1.6f)

        // Smooth plump macOS/iPadOS-inspired rounded arrow with tip at (0, 0).
        private val arrowPath: Path = Path().apply {
            val s = density
            moveTo(0.8f * s, 1.0f * s)
            cubicTo(0.1f * s, 0.2f * s, 1.3f * s, -0.3f * s, 2.3f * s, 0.4f * s)
            lineTo(17.2f * s, 12.2f * s)
            cubicTo(18.9f * s, 13.5f * s, 18.2f * s, 16.0f * s, 16.0f * s, 16.1f * s)
            lineTo(11.3f * s, 16.3f * s)
            quadTo(10.0f * s, 16.35f * s, 10.55f * s, 17.55f * s)
            lineTo(12.55f * s, 22.0f * s)
            cubicTo(13.15f * s, 23.35f * s, 12.5f * s, 24.8f * s, 11.15f * s, 25.35f * s)
            cubicTo(9.8f * s, 25.9f * s, 8.35f * s, 25.25f * s, 7.8f * s, 23.9f * s)
            lineTo(5.85f * s, 19.35f * s)
            quadTo(5.3f * s, 18.15f * s, 4.35f * s, 19.05f * s)
            lineTo(2.45f * s, 20.9f * s)
            cubicTo(1.1f * s, 22.2f * s, -0.8f * s, 21.2f * s, -0.75f * s, 19.35f * s)
            lineTo(0.15f * s, 2.2f * s)
            quadTo(0.2f * s, 1.4f * s, 0.8f * s, 1.0f * s)
            close()
        }

        private val glintPath: Path = Path().apply {
            val s = density
            moveTo(2.2f * s, 2.6f * s)
            lineTo(1.6f * s, 16.5f * s)
            moveTo(2.9f * s, 2.6f * s)
            lineTo(14.5f * s, 12.2f * s)
        }

        private val shadowOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 5.2f * density
            color = 0x1A000000
        }
        private val shadowInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 3.2f * density
            color = 0x33000000
        }
        private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 2.6f * density
            color = Color.WHITE
        }
        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF16181D.toInt()
        }
        private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 1.0f * density
            color = 0x33FFFFFF
        }

        private val rippleOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }
        private val rippleInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Color.BLACK
        }
        private val rippleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        private val trailOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }
        private val trailInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.WHITE
        }

        private var pointerX = 0f
        private var pointerY = 0f
        private var pointerScale = 1f
        private var pointerAlpha = 0f
        private var pointerTiltDeg = 0f
        private var hasShown = false

        private data class Ripple(
            val x: Float,
            val y: Float,
            var progress: Float = 0f,
            val maxRadiusPx: Float
        )

        private val ripples = mutableListOf<Ripple>()
        private val trailPoints = ArrayDeque<Pair<Float, Float>>()
        private var trailAlpha = 0f

        private var moveAnim: ValueAnimator? = null
        private var squishAnim: ValueAnimator? = null
        private var fadeAnim: ValueAnimator? = null
        private var trailFadeAnim: ValueAnimator? = null
        private val rippleAnims = mutableListOf<ValueAnimator>()

        fun cancelAllAnimations() {
            moveAnim?.cancel()
            moveAnim = null
            squishAnim?.cancel()
            squishAnim = null
            fadeAnim?.cancel()
            fadeAnim = null
            trailFadeAnim?.cancel()
            trailFadeAnim = null
            rippleAnims.toList().forEach { it.cancel() }
            rippleAnims.clear()
            ripples.clear()
            trailPoints.clear()
        }

        fun animateTap(targetX: Float, targetY: Float) {
            fadeAnim?.cancel()
            fadeAnim = null
            moveAnim?.cancel()
            squishAnim?.cancel()
            squishAnim = null
            trailFadeAnim?.cancel()
            trailPoints.clear()
            trailAlpha = 0f

            if (!hasShown || pointerAlpha < 0.12f) {
                // Restrained in-place spring pop-in + press choreography right at the target.
                val startY = targetY + 10f * density
                pointerX = targetX
                pointerY = startY
                pointerAlpha = 0f
                pointerScale = 0.28f
                pointerTiltDeg = -10f
                hasShown = true

                moveAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 260L
                    interpolator = null
                    addUpdateListener { va ->
                        val t = va.animatedValue as Float
                        val posT = easeOutCubic.getInterpolation(min(1f, t / 0.55f))
                        val alphaT = easeOutFast.getInterpolation(min(1f, t / 0.40f))
                        pointerX = targetX
                        pointerY = startY + (targetY - startY) * posT
                        pointerAlpha = alphaT
                        pointerTiltDeg = -10f * (1f - posT)
                        pointerScale = when {
                            t < 0.44f -> {
                                val u = easeOutCubic.getInterpolation(t / 0.44f)
                                0.28f + (1.07f - 0.28f) * u
                            }
                            t < 0.70f -> {
                                val u = easeInOutSmooth.getInterpolation((t - 0.44f) / 0.26f)
                                1.07f + (0.85f - 1.07f) * u
                            }
                            else -> {
                                val u = easeOutBack.getInterpolation((t - 0.70f) / 0.30f)
                                0.85f + (1.0f - 0.85f) * u
                            }
                        }
                        invalidate()
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            pointerX = targetX
                            pointerY = targetY
                            pointerAlpha = 1f
                            pointerScale = 1f
                            pointerTiltDeg = 0f
                            invalidate()
                        }
                    })
                    start()
                }
                spawnRipple(targetX, targetY, maxRadiusPx = 26f * density, durationMs = 340L)
                return
            }

            val startX = pointerX
            val startY = pointerY
            val startAlpha = pointerAlpha
            val dist = hypot((targetX - startX).toDouble(), (targetY - startY).toDouble()).toFloat()
            val durationMs = (140f + (dist / density) * 0.14f).toLong().coerceIn(140L, 220L)

            // Gentle curved quadratic Bezier control point so motion feels fluid, not robotic.
            val dx = targetX - startX
            val dy = targetY - startY
            val safeDist = dist.coerceAtLeast(1f)
            val arcOffset = min(safeDist * 0.10f, 26f * density) * (if (dx >= 0f) -1f else 1f)
            val nx = -dy / safeDist
            val ny = dx / safeDist
            val ctrlX = (startX + targetX) * 0.5f + nx * arcOffset
            val ctrlY = (startY + targetY) * 0.5f + ny * arcOffset
            val maxTilt = (dx / (140f * density) * 6f).coerceIn(-6.5f, 6.5f)

            moveAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = easeOutCubic
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    val inv = 1f - t
                    pointerX = inv * inv * startX + 2f * inv * t * ctrlX + t * t * targetX
                    pointerY = inv * inv * startY + 2f * inv * t * ctrlY + t * t * targetY
                    pointerAlpha = startAlpha + (1f - startAlpha) * min(1f, t * 2.2f)
                    // Subtle dynamic tilt peaking mid-flight and easing smoothly to 0° on arrival.
                    val tiltEnvelope = 4f * t * (1f - t)
                    pointerTiltDeg = maxTilt * tiltEnvelope
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        pointerX = targetX
                        pointerY = targetY
                        pointerAlpha = 1f
                        pointerTiltDeg = 0f
                        invalidate()
                    }
                })
                start()
            }

            // Simultaneous press squish + spring rebound right at the click moment.
            startTapSquish()
            // Immediate expanding double ripple at exact target coordinate.
            spawnRipple(targetX, targetY, maxRadiusPx = 26f * density, durationMs = 340L)
        }

        fun animateSwipe(x1: Float, y1: Float, x2: Float, y2: Float, dragDurationMs: Long) {
            fadeAnim?.cancel()
            fadeAnim = null
            moveAnim?.cancel()
            squishAnim?.cancel()
            squishAnim = null
            trailFadeAnim?.cancel()
            trailPoints.clear()
            trailAlpha = 1f

            val isFreshEntrance = !hasShown || pointerAlpha < 0.12f
            val approachX = if (isFreshEntrance) x1 else pointerX
            val approachY = if (isFreshEntrance) y1 + 9f * density else pointerY
            val startAlpha = if (isFreshEntrance) 0f else pointerAlpha
            val startScale = if (isFreshEntrance) 0.28f else pointerScale
            hasShown = true

            val approachDur = if (isFreshEntrance) 150f else 90f
            val totalDur = approachDur + dragDurationMs.toFloat()
            val approachFrac = approachDur / totalDur

            moveAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = totalDur.toLong()
                interpolator = null
                addUpdateListener { va ->
                    val raw = va.animatedValue as Float
                    if (raw < approachFrac) {
                        val u = (raw / approachFrac).coerceIn(0f, 1f)
                        val t = easeOutCubic.getInterpolation(u)
                        pointerX = approachX + (x1 - approachX) * t
                        pointerY = approachY + (y1 - approachY) * t
                        if (isFreshEntrance) {
                            pointerAlpha = easeOutFast.getInterpolation(min(1f, u / 0.50f))
                            pointerTiltDeg = -9f * (1f - t)
                            pointerScale = if (u < 0.55f) {
                                val p = easeOutCubic.getInterpolation(u / 0.55f)
                                0.28f + (1.04f - 0.28f) * p
                            } else {
                                val p = easeInOutSmooth.getInterpolation((u - 0.55f) / 0.45f)
                                1.04f + (0.86f - 1.04f) * p
                            }
                        } else {
                            pointerAlpha = startAlpha + (1f - startAlpha) * t
                            pointerScale = startScale + (0.86f - startScale) * t
                            pointerTiltDeg = 0f
                        }
                    } else {
                        val t = easeInOutSmooth.getInterpolation(
                            ((raw - approachFrac) / (1f - approachFrac)).coerceIn(0f, 1f)
                        )
                        val prevX = pointerX
                        pointerX = x1 + (x2 - x1) * t
                        pointerY = y1 + (y2 - y1) * t
                        pointerAlpha = 1f
                        pointerScale = 0.86f
                        val vx = pointerX - prevX
                        pointerTiltDeg = (vx / (8f * density) * 4f).coerceIn(-5f, 5f)
                        if (trailPoints.isEmpty() ||
                            hypot((pointerX - trailPoints.last().first).toDouble(), (pointerY - trailPoints.last().second).toDouble()) >= 3f * density
                        ) {
                            trailPoints.addLast(pointerX to pointerY)
                            while (trailPoints.size > 22) trailPoints.removeFirst()
                        }
                    }
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        pointerX = x2
                        pointerY = y2
                        pointerTiltDeg = 0f
                        releaseSwipeScale()
                        spawnRipple(x2, y2, maxRadiusPx = 20f * density, durationMs = 280L)
                        fadeOutTrail()
                    }
                })
                start()
            }
        }

        private fun startTapSquish() {
            squishAnim?.cancel()
            val startScale = if (pointerScale < 0.82f) pointerScale else 1f
            squishAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 210L
                interpolator = null
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    pointerScale = when {
                        t < 0.30f -> {
                            val u = easeOutCubic.getInterpolation(t / 0.30f)
                            startScale + (0.84f - startScale) * u
                        }
                        t < 0.72f -> {
                            val u = easeInOutSmooth.getInterpolation((t - 0.30f) / 0.42f)
                            0.84f + (1.06f - 0.84f) * u
                        }
                        else -> {
                            val u = easeOutBack.getInterpolation((t - 0.72f) / 0.28f)
                            1.06f + (1.00f - 1.06f) * u
                        }
                    }
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        pointerScale = 1f
                        invalidate()
                    }
                })
                start()
            }
        }

        private fun releaseSwipeScale() {
            squishAnim?.cancel()
            squishAnim = ValueAnimator.ofFloat(pointerScale, 1f).apply {
                duration = 160L
                interpolator = easeOutCubic
                addUpdateListener { va ->
                    pointerScale = va.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        private fun fadeOutTrail() {
            trailFadeAnim?.cancel()
            trailFadeAnim = ValueAnimator.ofFloat(trailAlpha, 0f).apply {
                duration = 260L
                interpolator = easeOutCubic
                addUpdateListener { va ->
                    trailAlpha = va.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        trailPoints.clear()
                        invalidate()
                    }
                })
                start()
            }
        }

        private fun spawnRipple(x: Float, y: Float, maxRadiusPx: Float, durationMs: Long) {
            val ripple = Ripple(x = x, y = y, progress = 0f, maxRadiusPx = maxRadiusPx)
            ripples.add(ripple)
            if (ripples.size > 4) ripples.removeAt(0)
            val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = rippleEase
                addUpdateListener { va ->
                    ripple.progress = va.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        ripples.remove(ripple)
                        rippleAnims.remove(this@apply)
                        invalidate()
                    }
                })
            }
            rippleAnims.add(anim)
            anim.start()
        }

        fun animateFadeOut(onDone: () -> Unit) {
            fadeAnim?.cancel()
            moveAnim?.cancel()
            moveAnim = null
            squishAnim?.cancel()
            squishAnim = null
            val startAlpha = pointerAlpha
            val startScale = pointerScale
            val startY = pointerY
            val startTilt = pointerTiltDeg
            val startTrailAlpha = trailAlpha
            var cancelled = false
            fadeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 240L
                interpolator = null
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    if (t < 0.22f) {
                        val u = easeOutCubic.getInterpolation(t / 0.22f)
                        pointerScale = startScale * (1f + 0.06f * u)
                    } else {
                        val u = easeInSmooth.getInterpolation((t - 0.22f) / 0.78f)
                        pointerScale = startScale * 1.06f * (1f - 0.74f * u)
                        pointerAlpha = startAlpha * (1f - u)
                        pointerY = startY + 8f * density * u
                        pointerTiltDeg = startTilt + 8f * u
                        trailAlpha = startTrailAlpha * (1f - u)
                    }
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (cancelled) return
                        pointerAlpha = 0f
                        hasShown = false
                        trailPoints.clear()
                        ripples.clear()
                        onDone()
                    }
                })
                start()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (suppressedForCapture.get()) return
            getLocationOnScreen(screenLoc)
            canvas.save()
            canvas.translate(-screenLoc[0].toFloat(), -screenLoc[1].toFloat())

            // 1. Smooth fading comet trail for swipes.
            if (trailPoints.size >= 2 && trailAlpha > 0.01f) {
                val n = trailPoints.size
                for (i in 1 until n) {
                    val frac = i.toFloat() / (n - 1).toFloat()
                    val segAlpha = (frac * frac * trailAlpha).coerceIn(0f, 1f)
                    val width = (1.5f + 5.5f * frac) * density
                    val p0 = trailPoints[i - 1]
                    val p1 = trailPoints[i]
                    trailOuterPaint.strokeWidth = width + 2.0f * density
                    trailOuterPaint.alpha = (segAlpha * 64f).toInt()
                    canvas.drawLine(p0.first, p0.second, p1.first, p1.second, trailOuterPaint)
                    trailInnerPaint.strokeWidth = width
                    trailInnerPaint.alpha = (segAlpha * 205f).toInt()
                    canvas.drawLine(p0.first, p0.second, p1.first, p1.second, trailInnerPaint)
                }
            }

            // 2. Dual-contrast expanding tap ripples.
            for (r in ripples) {
                val p = r.progress.coerceIn(0f, 1f)
                val fade = (1f - p)
                val radius = 4f * density + (r.maxRadiusPx - 4f * density) * p
                if (p < 0.45f) {
                    val fillFade = 1f - (p / 0.45f)
                    rippleFillPaint.alpha = (fillFade * 70f).toInt()
                    canvas.drawCircle(r.x, r.y, radius * 0.65f, rippleFillPaint)
                }
                rippleInnerPaint.strokeWidth = (3.4f * density) * (0.55f + 0.45f * fade)
                rippleInnerPaint.alpha = (fade * 88f).toInt()
                canvas.drawCircle(r.x, r.y, radius, rippleInnerPaint)

                rippleOuterPaint.strokeWidth = (2.0f * density) * (0.55f + 0.45f * fade)
                rippleOuterPaint.alpha = (fade * 235f).toInt()
                canvas.drawCircle(r.x, r.y, radius, rippleOuterPaint)
            }

            // 3. Plump rounded arrow cursor with subtle shadow & tilt.
            if (pointerAlpha > 0.01f) {
                val a = (pointerAlpha.coerceIn(0f, 1f) * 255f).toInt()
                canvas.save()
                canvas.translate(pointerX, pointerY)
                canvas.rotate(pointerTiltDeg)
                canvas.scale(pointerScale, pointerScale)

                // Soft hardware-accelerated layered drop shadows.
                shadowOuterPaint.alpha = (0x1A * pointerAlpha).toInt()
                canvas.save()
                canvas.translate(2.0f * density, 3.6f * density)
                canvas.drawPath(arrowPath, shadowOuterPaint)
                canvas.restore()

                shadowInnerPaint.alpha = (0x33 * pointerAlpha).toInt()
                canvas.save()
                canvas.translate(1.2f * density, 2.2f * density)
                canvas.drawPath(arrowPath, shadowInnerPaint)
                canvas.restore()

                // Crisp white border + deep charcoal core + delicate glint.
                outlinePaint.alpha = a
                canvas.drawPath(arrowPath, outlinePaint)
                corePaint.alpha = a
                canvas.drawPath(arrowPath, corePaint)
                glintPaint.alpha = (0x33 * pointerAlpha).toInt()
                canvas.drawPath(glintPath, glintPaint)

                canvas.restore()
            }

            canvas.restore()
        }
    }
}
