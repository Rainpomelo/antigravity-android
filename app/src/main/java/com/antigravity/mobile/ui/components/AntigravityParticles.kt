package com.antigravity.mobile.ui.components

import android.graphics.Color as AndroidColor
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.ParticleBackgroundConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class ParticleColorPreset(
    val id: String,
    val labelZh: String,
    val labelEn: String,
    val lightColors: Triple<Long, Long, Long>,
    val darkColors: Triple<Long, Long, Long>
) {
    val label: String
        get() = AppI18n.tr(labelZh, labelEn)
}

val ParticleColorPresets: List<ParticleColorPreset> = listOf(
    ParticleColorPreset(
        id = "official",
        labelZh = "官方原版",
        labelEn = "Official",
        lightColors = Triple(0xFF2C64EDL, 0xFFF84242L, 0xFFFFCF03L),
        darkColors = Triple(0xFF7189FFL, 0xFF3074F9L, 0xFF1A2548L)
    ),
    ParticleColorPreset(
        id = "gemini",
        labelZh = "Gemini 四色",
        labelEn = "Gemini",
        lightColors = Triple(0xFF4285F4L, 0xFFEA4335L, 0xFF34A853L),
        darkColors = Triple(0xFF669DF6L, 0xFFF28B82L, 0xFF81C995L)
    ),
    ParticleColorPreset(
        id = "aurora",
        labelZh = "极光青紫",
        labelEn = "Aurora",
        lightColors = Triple(0xFF0EA5E9L, 0xFF6366F1L, 0xFF10B981L),
        darkColors = Triple(0xFF38BDF8L, 0xFF818CF8L, 0xFF34D399L)
    ),
    ParticleColorPreset(
        id = "sunset",
        labelZh = "日落余晖",
        labelEn = "Sunset",
        lightColors = Triple(0xFFEF4444L, 0xFFF59E0BL, 0xFFEC4899L),
        darkColors = Triple(0xFFFF6B6BL, 0xFFFBBF24L, 0xFFF472B6L)
    ),
    ParticleColorPreset(
        id = "ocean",
        labelZh = "深海冰蓝",
        labelEn = "Ocean",
        lightColors = Triple(0xFF0284C7L, 0xFF2563EBL, 0xFF06B6D4L),
        darkColors = Triple(0xFF38BDF8L, 0xFF60A5FAL, 0xFF22D3EEL)
    ),
    ParticleColorPreset(
        id = "mono",
        labelZh = "极简纯色",
        labelEn = "Monochrome",
        lightColors = Triple(0xFF1F2937L, 0xFF6B7280L, 0xFF9CA3AFL),
        darkColors = Triple(0xFFE5E7EBL, 0xFF9CA3AFL, 0xFF4B5563L)
    )
)

fun resolveParticleColors(isDark: Boolean, config: ParticleBackgroundConfig): Triple<Int, Int, Int> {
    val base = ParticleColorPresets.firstOrNull { it.id == config.presetId } ?: ParticleColorPresets.first()
    val def = if (isDark) base.darkColors else base.lightColors
    if (config.presetId != "custom") {
        return Triple(def.first.toInt(), def.second.toInt(), def.third.toInt())
    }
    val c1 = (config.color1Argb.takeIf { it != 0L } ?: def.first).toInt()
    val c2 = (config.color2Argb.takeIf { it != 0L } ?: def.second).toInt()
    val c3 = (config.color3Argb.takeIf { it != 0L } ?: def.third).toInt()
    return Triple(c1, c2, c3)
}

fun resolveParticlePresetLabel(config: ParticleBackgroundConfig): String {
    if (config.presetId == "custom") return AppI18n.tr("自定义", "Custom")
    return ParticleColorPresets.firstOrNull { it.id == config.presetId }?.label ?: AppI18n.tr("官方原版", "Official")
}

class ParticleTouchController {
    @Volatile
    var normX: Float = 0.5f

    @Volatile
    var normY: Float = 0.5f

    @Volatile
    var active: Boolean = false

    @Volatile
    var lastTouchNs: Long = 0L

    fun update(nx: Float, ny: Float, isDown: Boolean) {
        normX = nx.coerceIn(0f, 1f)
        normY = ny.coerceIn(0f, 1f)
        active = isDown
        if (isDown) {
            lastTouchNs = System.nanoTime()
        }
    }
}

@Composable
fun AntigravityParticlesLayer(
    isDark: Boolean,
    config: ParticleBackgroundConfig,
    alpha: Float,
    touchController: ParticleTouchController,
    onFrameUpdated: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val renderer = remember { ParticleGlEngine() }
    val resolvedColors = resolveParticleColors(isDark, config)
    val currentOnFrameUpdated by rememberUpdatedState(onFrameUpdated)

    SideEffect {
        renderer.updateParams(
            isDark = isDark,
            c1 = resolvedColors.first,
            c2 = resolvedColors.second,
            c3 = resolvedColors.third,
            alpha = alpha,
            touchController = touchController
        )
    }

    DisposableEffect(lifecycleOwner, renderer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> renderer.setLifecyclePaused(false)
                Lifecycle.Event.ON_PAUSE -> renderer.setLifecyclePaused(true)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderer.stop()
            currentOnFrameUpdated?.invoke()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val density = ctx.resources.displayMetrics.density
            renderer.setDisplayDensity(density)
            TextureView(ctx).apply {
                isOpaque = false
                var lastNotifyUptimeMs = 0L
                var pendingPost = false
                val notifyRunnable = Runnable {
                    pendingPost = false
                    lastNotifyUptimeMs = SystemClock.uptimeMillis()
                    currentOnFrameUpdated?.invoke()
                }
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        renderer.start(surface, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                        renderer.resize(width, height)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        removeCallbacks(notifyRunnable)
                        pendingPost = false
                        renderer.stop()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                        if (currentOnFrameUpdated == null || pendingPost) return
                        val elapsed = SystemClock.uptimeMillis() - lastNotifyUptimeMs
                        pendingPost = true
                        if (elapsed >= 16L) {
                            postOnAnimation(notifyRunnable)
                        } else {
                            postDelayed(notifyRunnable, 16L - elapsed)
                        }
                    }
                }
            }
        }
    )
}

private class ParticleGlEngine {

    private companion object {
        const val TAG = "AntigravityParticles"
        const val SIM_SIZE = 128
        const val MAX_SLOTS = SIM_SIZE * SIM_SIZE
        const val RING_WIDTH = 0.006f
        const val RING_WIDTH2 = 0.107f
        const val RING_DISPLACEMENT = 0.62f
        const val PARTICLE_SCALE = 0.59f

        const val EGL_OPENGL_ES3_BIT_KHR = 0x0040

        const val SNOISE_GLSL = """
vec3 mod289(vec3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
vec4 mod289(vec4 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
vec4 permute(vec4 x) { return mod289(((x * 34.0) + 1.0) * x); }
vec4 taylorInvSqrt(vec4 r) { return 1.79284291400159 - 0.85373472095314 * r; }

float snoise(vec3 v) {
    const vec2 C = vec2(1.0 / 6.0, 1.0 / 3.0);
    const vec4 D = vec4(0.0, 0.5, 1.0, 2.0);
    vec3 i  = floor(v + dot(v, C.yyy));
    vec3 x0 = v - i + dot(i, C.xxx);
    vec3 g = step(x0.yzx, x0.xyz);
    vec3 l = 1.0 - g;
    vec3 i1 = min(g.xyz, l.zxy);
    vec3 i2 = max(g.xyz, l.zxy);
    vec3 x1 = x0 - i1 + C.xxx;
    vec3 x2 = x0 - i2 + C.yyy;
    vec3 x3 = x0 - D.yyy;
    i = mod289(i);
    vec4 p = permute(permute(permute(
        i.z + vec4(0.0, i1.z, i2.z, 1.0))
        + i.y + vec4(0.0, i1.y, i2.y, 1.0))
        + i.x + vec4(0.0, i1.x, i2.x, 1.0));
    float n_ = 0.142857142857;
    vec3 ns = n_ * D.wyz - D.xzx;
    vec4 j = p - 49.0 * floor(p * ns.z * ns.z);
    vec4 x_ = floor(j * ns.z);
    vec4 y_ = floor(j - 7.0 * x_);
    vec4 x = x_ * ns.x + ns.yyyy;
    vec4 y = y_ * ns.x + ns.yyyy;
    vec4 h = 1.0 - abs(x) - abs(y);
    vec4 b0 = vec4(x.xy, y.xy);
    vec4 b1 = vec4(x.zw, y.zw);
    vec4 s0 = floor(b0) * 2.0 + 1.0;
    vec4 s1 = floor(b1) * 2.0 + 1.0;
    vec4 sh = -step(h, vec4(0.0));
    vec4 a0 = b0.xzyw + s0.xzyw * sh.xxyy;
    vec4 a1 = b1.xzyw + s1.xzyw * sh.zzww;
    vec3 p0 = vec3(a0.xy, h.x);
    vec3 p1 = vec3(a0.zw, h.y);
    vec3 p2 = vec3(a1.xy, h.z);
    vec3 p3 = vec3(a1.zw, h.w);
    vec4 norm = taylorInvSqrt(vec4(dot(p0, p0), dot(p1, p1), dot(p2, p2), dot(p3, p3)));
    p0 *= norm.x; p1 *= norm.y; p2 *= norm.z; p3 *= norm.w;
    vec4 m = max(0.6 - vec4(dot(x0, x0), dot(x1, x1), dot(x2, x2), dot(x3, x3)), 0.0);
    m = m * m;
    return 42.0 * dot(m * m, vec4(dot(p0, x0), dot(p1, x1), dot(p2, x2), dot(p3, x3)));
}
"""

        const val SIM_VERT = """#version 300 es
layout(location = 0) in vec2 aPos;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

        const val SIM_FRAG = """#version 300 es
precision highp float;
uniform sampler2D uPosition;
uniform sampler2D uPosRefs;
uniform vec2 uRingPos;
uniform float uTime;
uniform float uRingRadius;
uniform float uRingWidth;
uniform float uRingWidth2;
uniform float uRingDisplacement;
uniform float uSimSize;
uniform float uDtScale;

out vec4 fragColor;

$SNOISE_GLSL

void main() {
    vec2 simTexCoords = gl_FragCoord.xy / vec2(uSimSize, uSimSize);
    vec4 pFrame = texture(uPosition, simTexCoords);
    float scale = pFrame.z;
    float velocity = pFrame.w;
    vec2 refPos = texture(uPosRefs, simTexCoords).xy;

    float time = uTime * 0.5;
    vec2 currentPos = refPos;
    vec2 pos = pFrame.xy * pow(0.84, uDtScale);

    float dist = distance(currentPos, uRingPos);
    float noise0 = snoise(vec3(currentPos * 0.2 + vec2(18.4924, 72.9744), time * 0.5));
    float dist1 = distance(currentPos + vec2(noise0 * 0.005), uRingPos);

    float t = smoothstep(uRingRadius - (uRingWidth * 2.0), uRingRadius, dist)
            - smoothstep(uRingRadius, uRingRadius + uRingWidth, dist1);
    float t2 = smoothstep(uRingRadius - (uRingWidth2 * 2.0), uRingRadius, dist)
             - smoothstep(uRingRadius, uRingRadius + uRingWidth2, dist1);
    float t3 = smoothstep(uRingRadius + uRingWidth2, uRingRadius, dist);

    t = pow(max(t, 0.0), 2.0);
    t2 = pow(max(t2, 0.0), 3.0);

    t += t2 * 3.0;
    t += t3 * 0.4;
    t += snoise(vec3(currentPos * 30.0 + vec2(11.4924, 12.9744), time * 0.5)) * t3 * 0.5;

    float nS = snoise(vec3(currentPos * 2.0 + vec2(18.4924, 72.9744), time * 0.5));
    t += pow(max((nS + 1.5) * 0.5, 0.0), 2.0) * 0.6;

    float noise1 = snoise(vec3(currentPos * 4.0 + vec2(88.494, 32.4397), time * 0.35));
    float noise2 = snoise(vec3(currentPos * 4.0 + vec2(50.904, 120.947), time * 0.35));
    float noise3 = snoise(vec3(currentPos * 20.0 + vec2(18.4924, 72.9744), time * 0.5));
    float noise4 = snoise(vec3(currentPos * 20.0 + vec2(50.904, 120.947), time * 0.5));

    vec2 disp = vec2(noise1, noise2) * 0.03 + vec2(noise3, noise4) * 0.005;
    disp.x += sin((refPos.x * 20.0) + (time * 4.0)) * 0.02 * clamp(dist, 0.0, 1.0);
    disp.y += cos((refPos.y * 20.0) + (time * 3.0)) * 0.02 * clamp(dist, 0.0, 1.0);

    pos -= (uRingPos - (currentPos + disp)) * pow(t2, 0.75) * uRingDisplacement;

    scale += (t - scale) * clamp(0.10 * uDtScale, 0.02, 0.35);
    vec2 finalPos = currentPos + disp + (pos * 0.25);

    velocity = velocity * pow(0.55, uDtScale) + scale * (0.22 * uDtScale);
    fragColor = vec4(finalPos, scale, velocity);
}
"""

        const val PARTICLE_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aSimUv;
layout(location = 1) in vec2 aRefPos;

uniform sampler2D uPosition;
uniform int uUseFbo;
uniform vec2 uProjScale;
uniform float uBasePointSize;
uniform float uTime;
uniform vec2 uRingPos;
uniform float uRingRadius;
uniform float uRingWidth;
uniform float uRingWidth2;
uniform float uRingDisplacement;

out vec2 vLocalPos;
out float vScale;
out float vVelocity;

$SNOISE_GLSL

void main() {
    vec2 simPos;
    float pScale;
    float pVelocity;

    if (uUseFbo == 1) {
        vec4 pos = texture(uPosition, aSimUv);
        simPos = pos.xy;
        pScale = pos.z;
        pVelocity = pos.w;
    } else {
        float time = uTime * 0.5;
        vec2 currentPos = aRefPos;
        float dist = distance(currentPos, uRingPos);
        float noise0 = snoise(vec3(currentPos * 0.2 + vec2(18.4924, 72.9744), time * 0.5));
        float dist1 = distance(currentPos + vec2(noise0 * 0.005), uRingPos);

        float t = smoothstep(uRingRadius - (uRingWidth * 2.0), uRingRadius, dist)
                - smoothstep(uRingRadius, uRingRadius + uRingWidth, dist1);
        float t2 = smoothstep(uRingRadius - (uRingWidth2 * 2.0), uRingRadius, dist)
                 - smoothstep(uRingRadius, uRingRadius + uRingWidth2, dist1);
        float t3 = smoothstep(uRingRadius + uRingWidth2, uRingRadius, dist);

        t = pow(max(t, 0.0), 2.0);
        t2 = pow(max(t2, 0.0), 3.0);
        t += t2 * 3.0 + t3 * 0.4;
        t += snoise(vec3(currentPos * 30.0 + vec2(11.4924, 12.9744), time * 0.5)) * t3 * 0.5;
        float nS = snoise(vec3(currentPos * 2.0 + vec2(18.4924, 72.9744), time * 0.5));
        t += pow(max((nS + 1.5) * 0.5, 0.0), 2.0) * 0.6;

        float noise1 = snoise(vec3(currentPos * 4.0 + vec2(88.494, 32.4397), time * 0.35));
        float noise2 = snoise(vec3(currentPos * 4.0 + vec2(50.904, 120.947), time * 0.35));
        vec2 disp = vec2(noise1, noise2) * 0.03;
        disp.x += sin((currentPos.x * 20.0) + (time * 4.0)) * 0.02 * clamp(dist, 0.0, 1.0);
        disp.y += cos((currentPos.y * 20.0) + (time * 3.0)) * 0.02 * clamp(dist, 0.0, 1.0);

        vec2 push = -(uRingPos - (currentPos + disp)) * pow(t2, 0.75) * uRingDisplacement;
        simPos = currentPos + disp + push * 0.25;
        pScale = t;
        pVelocity = t * 0.5;
    }

    vVelocity = pVelocity;
    vScale = pScale;
    vLocalPos = simPos;

    gl_Position = vec4(simPos * uProjScale, 0.0, 1.0);
    gl_PointSize = clamp(pScale * uBasePointSize, 0.0, 24.0);
}
"""

        const val PARTICLE_FRAG = """#version 300 es
precision highp float;

in vec2 vLocalPos;
in float vScale;
in float vVelocity;

uniform vec3 uColor1;
uniform vec3 uColor2;
uniform vec3 uColor3;
uniform vec2 uRingPos;
uniform float uAlpha;
uniform float uTime;
uniform int uColorScheme;

out vec4 fragColor;

$SNOISE_GLSL

float sdRoundBox(in vec2 p, in vec2 b, in vec4 r) {
    r.xy = (p.x > 0.0) ? r.xy : r.zw;
    r.x  = (p.y > 0.0) ? r.x  : r.y;
    vec2 q = abs(p) - b + r.x;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r.x;
}

vec2 rotate2d(vec2 v, float a) {
    float s = sin(a);
    float c = cos(a);
    return mat2(c, s, -s, c) * v;
}

void main() {
    float noiseAngle = snoise(vec3(vLocalPos * 10.0 + vec2(18.4924, 72.9744), uTime * 0.85));
    float noiseColor = (snoise(vec3(vLocalPos * 2.0 + vec2(74.664, 91.556), uTime * 0.5)) + 1.0) * 0.5;

    float angle = atan(vLocalPos.y - uRingPos.y, vLocalPos.x - uRingPos.x);

    vec2 uv = gl_PointCoord.xy - vec2(0.5);
    uv.y *= -1.0;
    uv = rotate2d(uv, -angle + (noiseAngle * 0.5));

    float h = 0.8;
    float progress = smoothstep(0.0, 0.75, pow(clamp(noiseColor, 0.0, 1.0), 2.0));
    vec3 col = mix(
        mix(uColor1, uColor2, clamp(progress / h, 0.0, 1.0)),
        mix(uColor2, uColor3, clamp((progress - h) / (1.0 - h), 0.0, 1.0)),
        step(h, progress)
    );

    float rounded = sdRoundBox(uv, vec2(0.5, 0.2), vec4(0.25));
    rounded = smoothstep(0.1, 0.0, rounded);

    float a = uAlpha * rounded * smoothstep(0.32, 0.54, vScale);
    if (a < 0.01) {
        discard;
    }

    vec3 color = clamp(col, 0.0, 1.0);
    color = mix(color, color * clamp(vVelocity * 0.9 + 0.55, 0.0, 1.0), float(uColorScheme));
    color = clamp(color, 0.0, 1.0);
    float finalAlpha = clamp(a, 0.0, 1.0);

    fragColor = vec4(color * finalAlpha, finalAlpha);
}
"""
    }

    private val lock = Object()
    private val running = AtomicBoolean(false)

    @Volatile
    private var surfaceTexture: SurfaceTexture? = null

    @Volatile
    private var surfaceWidth: Int = 0

    @Volatile
    private var surfaceHeight: Int = 0

    @Volatile
    private var sizeDirty: Boolean = false

    @Volatile
    private var lifecyclePaused: Boolean = false

    @Volatile
    private var displayDensity: Float = 3f

    @Volatile
    private var isDarkMode: Boolean = false

    @Volatile
    private var color1Int: Int = 0xFF2C64ED.toInt()

    @Volatile
    private var color2Int: Int = 0xFFF84242.toInt()

    @Volatile
    private var color3Int: Int = 0xFFFFCF03.toInt()

    @Volatile
    private var masterAlpha: Float = 1f

    @Volatile
    private var touchController: ParticleTouchController? = null

    private var workerThread: Thread? = null

    fun setDisplayDensity(density: Float) {
        displayDensity = density.coerceIn(1f, 5f)
    }

    fun updateParams(
        isDark: Boolean,
        c1: Int,
        c2: Int,
        c3: Int,
        alpha: Float,
        touchController: ParticleTouchController
    ) {
        isDarkMode = isDark
        color1Int = c1
        color2Int = c2
        color3Int = c3
        masterAlpha = alpha.coerceIn(0f, 1f)
        this.touchController = touchController
        synchronized(lock) {
            lock.notifyAll()
        }
    }

    fun setLifecyclePaused(paused: Boolean) {
        lifecyclePaused = paused
        synchronized(lock) {
            lock.notifyAll()
        }
    }

    fun start(surface: SurfaceTexture, width: Int, height: Int) {
        stop()
        surfaceTexture = surface
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        sizeDirty = true
        running.set(true)
        workerThread = Thread({ renderLoop() }, "AntigravityParticleGL").apply {
            isDaemon = true
            start()
        }
    }

    fun resize(width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        sizeDirty = true
    }

    fun stop() {
        running.set(false)
        synchronized(lock) {
            lock.notifyAll()
        }
        workerThread?.let { t ->
            runCatching { t.join(500) }
        }
        workerThread = null
        surfaceTexture = null
    }

    private fun renderLoop() {
        val surface = surfaceTexture ?: return
        var eglDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext = EGL14.EGL_NO_CONTEXT
        var eglSurface = EGL14.EGL_NO_SURFACE

        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfig, 0) || numConfig[0] == 0) {
                return
            }
            val config = configs[0] ?: return
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return

            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, surfAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return
            EGL14.eglSwapInterval(eglDisplay, 1)

            runGlFrames(eglDisplay, eglSurface)
        } catch (t: Throwable) {
            Log.e(TAG, "GL render error", t)
        } finally {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
        }
    }

    private fun runGlFrames(eglDisplay: EGLDisplay, eglSurface: EGLSurface) {
        val points = generatePoissonPoints()
        val particleCount = points.size / 2

        val simProgram = createProgram(SIM_VERT, SIM_FRAG)
        val particleProgram = createProgram(PARTICLE_VERT, PARTICLE_FRAG)
        if (simProgram == 0 || particleProgram == 0) return

        // Initial reference positions texture (128x128 RGBA16F)
        val texArray = FloatArray(MAX_SLOTS * 4)
        for (i in 0 until particleCount) {
            val base = i * 4
            texArray[base] = points[i * 2]
            texArray[base + 1] = points[i * 2 + 1]
            texArray[base + 2] = 0f
            texArray[base + 3] = 0f
        }
        val texBuf = ByteBuffer.allocateDirect(texArray.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(texArray)
            position(0)
        }

        val texIds = IntArray(3)
        GLES30.glGenTextures(3, texIds, 0)
        val posRefTex = texIds[0]
        val rtTex0 = texIds[1]
        val rtTex1 = texIds[2]
        configureFloatTexture(posRefTex, texBuf)
        configureFloatTexture(rtTex0, texBuf)
        configureFloatTexture(rtTex1, texBuf)

        val fboIds = IntArray(2)
        GLES30.glGenFramebuffers(2, fboIds, 0)
        val fbo0Complete = attachTextureFbo(fboIds[0], rtTex0)
        val fbo1Complete = attachTextureFbo(fboIds[1], rtTex1)
        val useFbo = fbo0Complete && fbo1Complete
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        // Fullscreen quad VAO for simulation pass
        val quadVerts = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val quadBuf = ByteBuffer.allocateDirect(quadVerts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quadVerts)
            position(0)
        }
        val vaos = IntArray(2)
        val vbos = IntArray(3)
        GLES30.glGenVertexArrays(2, vaos, 0)
        GLES30.glGenBuffers(3, vbos, 0)

        GLES30.glBindVertexArray(vaos[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVerts.size * 4, quadBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

        // Particle attribute buffers (simUv + refPos)
        val simUvs = FloatArray(particleCount * 2)
        for (i in 0 until particleCount) {
            val col = i % SIM_SIZE
            val row = i / SIM_SIZE
            simUvs[i * 2] = (col + 0.5f) / SIM_SIZE.toFloat()
            simUvs[i * 2 + 1] = (row + 0.5f) / SIM_SIZE.toFloat()
        }
        val uvBuf = ByteBuffer.allocateDirect(simUvs.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(simUvs)
            position(0)
        }
        val refPosBuf = ByteBuffer.allocateDirect(points.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(points)
            position(0)
        }

        GLES30.glBindVertexArray(vaos[1])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[1])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, simUvs.size * 4, uvBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[2])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, points.size * 4, refPosBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindVertexArray(0)

        // Uniform locations
        val sPosLoc = GLES30.glGetUniformLocation(simProgram, "uPosition")
        val sRefLoc = GLES30.glGetUniformLocation(simProgram, "uPosRefs")
        val sRingPosLoc = GLES30.glGetUniformLocation(simProgram, "uRingPos")
        val sTimeLoc = GLES30.glGetUniformLocation(simProgram, "uTime")
        val sRingRadiusLoc = GLES30.glGetUniformLocation(simProgram, "uRingRadius")
        val sRingWidthLoc = GLES30.glGetUniformLocation(simProgram, "uRingWidth")
        val sRingWidth2Loc = GLES30.glGetUniformLocation(simProgram, "uRingWidth2")
        val sRingDispLoc = GLES30.glGetUniformLocation(simProgram, "uRingDisplacement")
        val sSimSizeLoc = GLES30.glGetUniformLocation(simProgram, "uSimSize")
        val sDtScaleLoc = GLES30.glGetUniformLocation(simProgram, "uDtScale")

        val pPosLoc = GLES30.glGetUniformLocation(particleProgram, "uPosition")
        val pUseFboLoc = GLES30.glGetUniformLocation(particleProgram, "uUseFbo")
        val pProjScaleLoc = GLES30.glGetUniformLocation(particleProgram, "uProjScale")
        val pBaseSizeLoc = GLES30.glGetUniformLocation(particleProgram, "uBasePointSize")
        val pTimeLoc = GLES30.glGetUniformLocation(particleProgram, "uTime")
        val pRingPosLoc = GLES30.glGetUniformLocation(particleProgram, "uRingPos")
        val pRingRadiusLoc = GLES30.glGetUniformLocation(particleProgram, "uRingRadius")
        val pRingWidthLoc = GLES30.glGetUniformLocation(particleProgram, "uRingWidth")
        val pRingWidth2Loc = GLES30.glGetUniformLocation(particleProgram, "uRingWidth2")
        val pRingDispLoc = GLES30.glGetUniformLocation(particleProgram, "uRingDisplacement")
        val pColor1Loc = GLES30.glGetUniformLocation(particleProgram, "uColor1")
        val pColor2Loc = GLES30.glGetUniformLocation(particleProgram, "uColor2")
        val pColor3Loc = GLES30.glGetUniformLocation(particleProgram, "uColor3")
        val pAlphaLoc = GLES30.glGetUniformLocation(particleProgram, "uAlpha")
        val pColorSchemeLoc = GLES30.glGetUniformLocation(particleProgram, "uColorScheme")

        var readIdx = 0
        var everRendered = false
        var timeSec = 0f
        var ringX = 0f
        var ringY = 0.04f
        var ringVelX = 0f
        var ringVelY = 0f
        var lastNs = System.nanoTime()

        while (running.get()) {
            val alpha = masterAlpha
            if (lifecyclePaused || alpha <= 0.005f) {
                synchronized(lock) {
                    while (running.get() && (lifecyclePaused || masterAlpha <= 0.005f)) {
                        runCatching { lock.wait(100) }
                    }
                }
                lastNs = System.nanoTime()
                ringVelX = 0f
                ringVelY = 0f
                continue
            }

            val nowNs = System.nanoTime()
            val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            val dtScale = (dt * 60f).coerceIn(0.25f, 1.5f)
            lastNs = nowNs
            timeSec += dt * 0.45f

            val w = surfaceWidth.coerceAtLeast(1)
            val h = surfaceHeight.coerceAtLeast(1)
            val aspect = w.toFloat() / h.toFloat()
            val k = if (aspect < 1f) 3.8f else 4.4f / aspect
            val projScaleX = k
            val projScaleY = k * aspect

            // Smooth dual-octave wandering + critically-damped spring touch attraction
            val wanderX = (valueNoise1D(timeSec * 0.66f + 94.234f) - 0.5f) * 0.22f
            val wanderY = (valueNoise1D(timeSec * 0.75f + 21.028f) - 0.5f) * 0.14f + 0.04f
            val touch = touchController
            val targetX: Float
            val targetY: Float
            if (touch != null && (touch.active || (touch.lastTouchNs > 0L && (nowNs - touch.lastTouchNs) < 1_800_000_000L))) {
                val ndcX = touch.normX * 2f - 1f
                val ndcY = -(touch.normY * 2f - 1f)
                targetX = (ndcX / projScaleX) * 0.72f + wanderX * 0.25f
                targetY = (ndcY / projScaleY) * 0.72f + wanderY * 0.25f
            } else {
                targetX = wanderX
                targetY = wanderY
            }
            val omega = if (touch?.active == true) 2.6f else 1.7f
            val expFactor = exp(-omega * dt)
            val dx = ringX - targetX
            val dy = ringY - targetY
            val tvx = ringVelX + omega * dx
            val tvy = ringVelY + omega * dy
            ringX = targetX + (dx + tvx * dt) * expFactor
            ringY = targetY + (dy + tvy * dt) * expFactor
            ringVelX = (ringVelX - omega * tvx * dt) * expFactor
            ringVelY = (ringVelY - omega * tvy * dt) * expFactor

            val ringRadius = 0.175f + sin(timeSec * 0.85f) * 0.024f + cos(timeSec * 1.9f) * 0.012f

            if (useFbo) {
                val writeIdx = 1 - readIdx
                val readTex = if (!everRendered) posRefTex else if (readIdx == 0) rtTex0 else rtTex1

                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboIds[writeIdx])
                GLES30.glViewport(0, 0, SIM_SIZE, SIM_SIZE)
                GLES30.glDisable(GLES30.GL_BLEND)
                GLES30.glUseProgram(simProgram)

                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, readTex)
                GLES30.glUniform1i(sPosLoc, 0)

                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, posRefTex)
                GLES30.glUniform1i(sRefLoc, 1)

                GLES30.glUniform2f(sRingPosLoc, ringX, ringY)
                GLES30.glUniform1f(sTimeLoc, timeSec)
                GLES30.glUniform1f(sRingRadiusLoc, ringRadius)
                GLES30.glUniform1f(sRingWidthLoc, RING_WIDTH)
                GLES30.glUniform1f(sRingWidth2Loc, RING_WIDTH2)
                GLES30.glUniform1f(sRingDispLoc, RING_DISPLACEMENT)
                GLES30.glUniform1f(sSimSizeLoc, SIM_SIZE.toFloat())
                GLES30.glUniform1f(sDtScaleLoc, dtScale)

                GLES30.glBindVertexArray(vaos[0])
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }

            // Render pass onto transparent TextureView window surface
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, w, h)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

            GLES30.glUseProgram(particleProgram)
            val drawTex = if (useFbo) {
                if (1 - readIdx == 0) rtTex0 else rtTex1
            } else {
                posRefTex
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, drawTex)
            GLES30.glUniform1i(pPosLoc, 0)
            GLES30.glUniform1i(pUseFboLoc, if (useFbo) 1 else 0)
            GLES30.glUniform2f(pProjScaleLoc, projScaleX, projScaleY)

            val pointScale = displayDensity * 2.7f * PARTICLE_SCALE
            GLES30.glUniform1f(pBaseSizeLoc, pointScale)
            GLES30.glUniform1f(pTimeLoc, timeSec)
            GLES30.glUniform2f(pRingPosLoc, ringX, ringY)
            GLES30.glUniform1f(pRingRadiusLoc, ringRadius)
            GLES30.glUniform1f(pRingWidthLoc, RING_WIDTH)
            GLES30.glUniform1f(pRingWidth2Loc, RING_WIDTH2)
            GLES30.glUniform1f(pRingDispLoc, RING_DISPLACEMENT)

            val c1 = color1Int
            val c2 = color2Int
            val c3 = color3Int
            GLES30.glUniform3f(pColor1Loc, AndroidColor.red(c1) / 255f, AndroidColor.green(c1) / 255f, AndroidColor.blue(c1) / 255f)
            GLES30.glUniform3f(pColor2Loc, AndroidColor.red(c2) / 255f, AndroidColor.green(c2) / 255f, AndroidColor.blue(c2) / 255f)
            GLES30.glUniform3f(pColor3Loc, AndroidColor.red(c3) / 255f, AndroidColor.green(c3) / 255f, AndroidColor.blue(c3) / 255f)
            GLES30.glUniform1f(pAlphaLoc, alpha)
            GLES30.glUniform1i(pColorSchemeLoc, if (isDarkMode) 0 else 1)

            GLES30.glBindVertexArray(vaos[1])
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, particleCount)

            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            if (useFbo) {
                readIdx = 1 - readIdx
                everRendered = true
            }
        }

        GLES30.glDeleteVertexArrays(2, vaos, 0)
        GLES30.glDeleteBuffers(3, vbos, 0)
        GLES30.glDeleteFramebuffers(2, fboIds, 0)
        GLES30.glDeleteTextures(3, texIds, 0)
        GLES30.glDeleteProgram(simProgram)
        GLES30.glDeleteProgram(particleProgram)
    }

    private fun configureFloatTexture(texId: Int, initialData: FloatBuffer) {
        initialData.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA16F,
            SIM_SIZE,
            SIM_SIZE,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_FLOAT,
            initialData
        )
    }

    private fun attachTextureFbo(fboId: Int, texId: Int): Boolean {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            texId,
            0
        )
        return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(prog)}")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile error: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun valueNoise1D(x: Float): Float {
        val xi = floor(x)
        val xf = x - xi
        val u = xf * xf * (3f - 2f * xf)
        fun hash(n: Float): Float {
            val s = sin(n * 127.1f + 311.7f) * 43758.5453f
            return s - floor(s)
        }
        return hash(xi) * (1f - u) + hash(xi + 1f) * u
    }

    /**
     * Generates a rich Bridson Poisson-Disc distribution in [-1, 1] x [-1, 1]
     * matching antigravity.google's density=230 organic spacing.
     */
    private fun generatePoissonPoints(): FloatArray {
        val width = 500f
        val height = 500f
        val minDist = 5.8f
        val maxDist = 7.4f
        val cellSize = minDist / sqrt(2f)
        val cols = ceil(width / cellSize).toInt()
        val rows = ceil(height / cellSize).toInt()
        val grid = IntArray(cols * rows) { -1 }
        val rng = Random(42069L)

        val pts = ArrayList<Float>(10_000)
        val active = ArrayList<Int>(2048)

        fun addPoint(x: Float, y: Float) {
            val idx = pts.size / 2
            pts.add(x)
            pts.add(y)
            active.add(idx)
            val gx = (x / cellSize).toInt().coerceIn(0, cols - 1)
            val gy = (y / cellSize).toInt().coerceIn(0, rows - 1)
            grid[gy * cols + gx] = idx
        }

        addPoint(width * 0.5f, height * 0.5f)
        val tries = 18
        val minDistSq = minDist * minDist

        while (active.isNotEmpty() && pts.size / 2 < MAX_SLOTS) {
            val aPos = rng.nextInt(active.size)
            val pIdx = active[aPos]
            val px = pts[pIdx * 2]
            val py = pts[pIdx * 2 + 1]
            var found = false

            for (attempt in 0 until tries) {
                val angle = rng.nextFloat() * (2f * Math.PI.toFloat())
                val rad = minDist + rng.nextFloat() * (maxDist - minDist)
                val nx = px + cos(angle) * rad
                val ny = py + sin(angle) * rad
                if (nx < 0f || nx >= width || ny < 0f || ny >= height) continue

                val gx = (nx / cellSize).toInt().coerceIn(0, cols - 1)
                val gy = (ny / cellSize).toInt().coerceIn(0, rows - 1)
                var ok = true
                val yMin = (gy - 2).coerceAtLeast(0)
                val yMax = (gy + 2).coerceAtMost(rows - 1)
                val xMin = (gx - 2).coerceAtLeast(0)
                val xMax = (gx + 2).coerceAtMost(cols - 1)
                for (yy in yMin..yMax) {
                    for (xx in xMin..xMax) {
                        val nIdx = grid[yy * cols + xx]
                        if (nIdx >= 0) {
                            val dx = pts[nIdx * 2] - nx
                            val dy = pts[nIdx * 2 + 1] - ny
                            if (dx * dx + dy * dy < minDistSq) {
                                ok = false
                                break
                            }
                        }
                    }
                    if (!ok) break
                }
                if (ok) {
                    addPoint(nx, ny)
                    found = true
                    break
                }
            }
            if (!found) {
                active.removeAt(aPos)
            }
        }

        val count = min(pts.size / 2, MAX_SLOTS)
        val out = FloatArray(count * 2)
        for (i in 0 until count) {
            out[i * 2] = (pts[i * 2] - 250f) / 250f
            out[i * 2 + 1] = (pts[i * 2 + 1] - 250f) / 250f
        }
        return out
    }
}
