package com.antigravity.mobile.ui.components

import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG_SOFT_GLASS = "HyperSoftGlass"

/**
 * Pure-Compose backdrop holder for HyperOS 4 Soft-Glow Glass.
 * Zero dependency on system miuix.jar or OEM private APIs; works across any Android device (API 29+).
 */
@Stable
class SoftGlassBackdropState(
    val layer: GraphicsLayer,
    val particleLayer: GraphicsLayer
) {
    var rootOffsetInWindow by mutableStateOf(Offset.Zero)
    var particleOffsetInWindow by mutableStateOf(Offset.Zero)
    var hasParticleLayer by mutableStateOf(false)
    var particleFrameTick by mutableLongStateOf(0L)
        private set

    fun notifyParticleFrame() {
        particleFrameTick++
    }
}

@Composable
fun rememberSoftGlassBackdropState(): SoftGlassBackdropState {
    val contentLayer = rememberGraphicsLayer()
    val particleLayer = rememberGraphicsLayer()
    return remember(contentLayer, particleLayer) {
        SoftGlassBackdropState(layer = contentLayer, particleLayer = particleLayer)
    }
}

/**
 * Captures the background surface + live OpenGL particle layer separately from heavy
 * scrollable chat content so 60fps particle frames never re-record the message list.
 */
fun Modifier.softGlassParticleSource(state: SoftGlassBackdropState): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.particleOffsetInWindow = coords.positionInWindow()
            state.hasParticleLayer = true
        }
        .drawWithContent {
            // Reading the tick inside draw phase re-records only this lightweight background layer.
            @Suppress("UNUSED_EXPRESSION")
            state.particleFrameTick
            state.particleLayer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(state.particleLayer)
        }

/**
 * Captures the underlying scrollable UI hierarchy so floating glass pills above it can
 * blur, vibrate, and refract real content in real time.
 */
fun Modifier.softGlassBackdropSource(state: SoftGlassBackdropState): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.rootOffsetInWindow = coords.positionInWindow()
        }
        .drawWithContent {
            state.layer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(state.layer)
        }

/**
 * Applies [maskDraw] (e.g. a DstIn edge fade) inside an offscreen layer recorded directly into
 * [state.layer] so floating glass pills below the fade line sample the exact same masked output
 * as the screen, without faded-out text ghosts reappearing inside the buttons.
 */
fun Modifier.softGlassBackdropSourceWithMask(
    state: SoftGlassBackdropState,
    maskDraw: DrawScope.() -> Unit
): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.rootOffsetInWindow = coords.positionInWindow()
        }
        .drawWithContent {
            // Snapshot plain Density before entering LayoutNodeDrawScope.record; Compose's
            // LayoutNodeDrawScope.record wires CanvasDrawScope <-> LayoutNodeDrawScope density
            // cyclically, which overflows the stack if maskDraw calls dp.toPx() inside record.
            val snapDensity = Density(density = this.density, fontScale = this.fontScale)
            if (state.layer.compositingStrategy != LayerCompositingStrategy.Offscreen) {
                state.layer.compositingStrategy = LayerCompositingStrategy.Offscreen
            }
            state.layer.record {
                this@drawWithContent.drawContent()
                val prevDensity = drawContext.density
                drawContext.density = snapDensity
                try {
                    maskDraw()
                } finally {
                    drawContext.density = prevDensity
                }
            }
            drawLayer(state.layer)
        }

/**
 * Standalone Liquid Glass AGSL Shader (API 33+):
 * 1. Compact C1 continuous volumetric refraction field (no wide sqrt(1 - d^2) pinch or chalky bevel).
 * 2. Subtle center convex lift + inward Snell rim bend + Cauchy RGB chromatic dispersion at the curved edge.
 * 3. Deep smoked crystal tint in Dark mode (low opacity, no milky white veil) & clear crystal in Light mode.
 * 4. Razor-tight outer-edge specular & Fresnel kiss (~1-2.5dp), leaving the interior clean and glassy.
 * 5. Zero sharp-text double-vision alpha curve (outAlpha = 1.0 over any blurred content halo).
 */
private const val HYPER_SOFT_GLASS_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float uRadius;
uniform float uDensity;
uniform float3 uBaseBg;
uniform float uIsDark;
uniform float uPressGlow;
uniform float uVeilBoost;
uniform float uTransparentBackdrop;
uniform float uRefraction;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 calcOutwardNormal(float2 p, float2 b, float r) {
    float eps = max(1.0, 0.7 * uDensity);
    float dx = sdRoundRect(p + float2(eps, 0.0), b, r) - sdRoundRect(p - float2(eps, 0.0), b, r);
    float dy = sdRoundRect(p + float2(0.0, eps), b, r) - sdRoundRect(p - float2(0.0, eps), b, r);
    float2 g = float2(dx, dy);
    float len = length(g);
    return len > 0.0001 ? g / len : float2(0.0, 0.0);
}

half4 main(float2 fragCoord) {
    float dScale = max(uDensity, 1.0);
    float2 halfSize = max(uSize * 0.5, float2(1.0, 1.0));
    float minHalf = min(halfSize.x, halfSize.y);
    float clampedR = min(uRadius, minHalf);
    float2 centered = fragCoord - halfSize;
    float sdf = sdRoundRect(centered, halfSize, clampedR);
    float dIn = max(-sdf, 0.0);

    // Volumetric continuous curvature + compact C1 sine bevel (5.5dp max, no flat-to-pinch discontinuity)
    float bevelWidth = min(minHalf * 0.44, 5.5 * dScale);
    float tBevel = clamp(dIn / max(bevelWidth, 1.0), 0.0, 1.0);
    float edgeSlope = sin(tBevel * 3.14159265);
    float innerDepth = clamp(dIn / max(minHalf, 1.0), 0.0, 1.0);

    float2 n2d = calcOutwardNormal(centered, halfSize, clampedR);

    // Subtle interior lens bulge + curved-rim inward Snell bend (IOR ≈ 1.45 -> delta 0.45)
    float refScale = clamp(uRefraction, 0.0, 1.5);
    float2 magOffset = -centered * (1.0 - innerDepth * innerDepth) * (0.042 * refScale);
    float2 refractPx = n2d * (edgeSlope * 6.2 * dScale * 0.45 * 2.1 * refScale);
    float2 maxCoord = max(uSize - float2(1.0, 1.0), float2(1.0, 1.0));
    float2 baseSample = clamp(fragCoord + magOffset - refractPx, float2(1.0, 1.0), maxCoord);

    // Delicate Cauchy RGB chromatic dispersion concentrated on the curved edge
    float dispScale = mix(0.35, 1.0, edgeSlope) * edgeSlope * 1.15 * dScale * refScale;
    float2 dispPx = n2d * dispScale;

    half4 cR = content.eval(clamp(baseSample - dispPx, float2(1.0, 1.0), maxCoord));
    half4 cG = content.eval(baseSample);
    half4 cB = content.eval(clamp(baseSample + dispPx, float2(1.0, 1.0), maxCoord));

    float3 chAlpha = clamp(float3(float(cR.a), float(cG.a), float(cB.a)), 0.0, 1.0);
    float sampledAlpha = max(chAlpha.r, max(chAlpha.g, chAlpha.b));
    float3 premulRgb = float3(float(cR.r), float(cG.g), float(cB.b));

    // Faint curved-rim optical absorption for real lens depth (never turns milky white)
    float rimShade = edgeSlope * mix(0.032, 0.028, uIsDark);

    // Razor-tight rim specular confined to outer ~2.6dp (prevents painted white halo)
    float rimMask = 1.0 - smoothstep(0.0, 2.6 * dScale, dIn);
    float rimSlope = (1.0 - tBevel) * (1.0 - tBevel);
    float3 normal3D = normalize(float3(n2d * (rimSlope * 1.25), 1.0));
    float fresnel = pow(max(1.0 - clamp(normal3D.z, 0.0, 1.0), 0.0001), 2.3) * rimMask;

    float3 lightTL = normalize(float3(-0.45, -0.78, 0.43));
    float specTL = pow(max(dot(normal3D, lightTL), 0.0001), 20.0) * rimMask;

    float3 lightBR = normalize(float3(0.42, 0.76, 0.49));
    float specBR = pow(max(dot(normal3D, lightBR), 0.0001), 18.0) * rimMask;

    float topSheen = smoothstep(0.28, 0.0, fragCoord.y / max(uSize.y, 1.0)) * (1.0 - uIsDark) * 0.025;

    float glowAdd = fresnel * mix(0.14, 0.12, uIsDark) +
        specTL * mix(0.28, 0.16, uIsDark) +
        specBR * mix(0.12, 0.07, uIsDark) +
        topSheen +
        uPressGlow * mix(0.08, 0.07, uIsDark);

    if (uTransparentBackdrop >= 0.5) {
        // Transparent-backdrop mode (e.g. frosted floating overlay): match home screen smoked neutral glass
        // so blurred bubbles stay calm without milky grey cast or magnified edge text.
        float3 crystalRgb = mix(float3(0.988, 0.990, 0.994), float3(0.065, 0.065, 0.065), uIsDark);
        float3 refractedRgb = clamp(
            crystalRgb * (1.0 - chAlpha * 0.58) + premulRgb * mix(0.84, 0.72, uIsDark),
            0.0,
            1.0
        );
        refractedRgb = clamp(refractedRgb - float3(rimShade * 0.85, rimShade * 0.85, rimShade * 0.85), 0.0, 1.0);
        float baseAlpha = clamp(mix(0.58, 0.46, uIsDark) + uVeilBoost * 0.45, 0.34, 0.84);
        float contentMask = smoothstep(0.0, 0.08, sampledAlpha);
        float outAlpha = clamp(mix(baseAlpha, mix(0.90, 0.88, uIsDark), contentMask) + uPressGlow * 0.06, 0.0, 0.95);
        float3 finalPremul = clamp(
            refractedRgb * outAlpha + float3(glowAdd * mix(0.85, 0.72, uIsDark)),
            0.0,
            1.0
        );
        float finalAlpha = clamp(outAlpha + glowAdd * 0.55, 0.0, 1.0);
        return half4(finalPremul, finalAlpha);
    }

    float3 backdropRgb = clamp(premulRgb + uBaseBg * (1.0 - chAlpha), 0.0, 1.0);

    // Vibrancy boost so refracted particles & colors stay crisp instead of turning grey
    float luma = dot(backdropRgb, float3(0.299, 0.587, 0.114));
    float3 vibrant = clamp(mix(float3(luma), backdropRgb, 1.26), 0.0, 1.0);

    // Smoked glass body (Dark, strictly neutral charcoal) / clear crystal body (Light) — no chalky haze or blue cast
    float3 veilColor = mix(float3(0.988, 0.990, 0.994), float3(0.065, 0.065, 0.065), uIsDark);
    float veilWeight = clamp(mix(0.18, 0.24, uIsDark) + uVeilBoost, 0.0, 0.72);
    float3 glassRgb = mix(vibrant, veilColor, veilWeight);

    glassRgb = clamp(glassRgb - float3(rimShade * 0.95, rimShade * 0.95, rimShade * 0.72), 0.0, 1.0);
    glassRgb = clamp(glassRgb + float3(glowAdd), 0.0, 1.0);

    // Fully opaque over blurred text halo (zero sharp-text ghosting), deeper smoked translucency over open space
    float contentMask = smoothstep(0.0, 0.06, sampledAlpha);
    float outAlpha = mix(mix(0.68, 0.56, uIsDark), 1.0, contentMask);
    outAlpha = clamp(outAlpha + uPressGlow * 0.04, 0.0, 1.0);

    return half4(glassRgb * outAlpha, outAlpha);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildApi33SoftGlassRenderEffect(
    shader: RuntimeShader,
    blurEffect: PlatformRenderEffect,
    sizePx: Size,
    cornerRadiusPx: Float,
    densityScale: Float,
    baseBg: Color,
    isDark: Boolean,
    pressGlow: Float,
    veilBoost: Float,
    transparentBackdrop: Boolean,
    lensRefraction: Float
): RenderEffect? = runCatching {
    shader.apply {
        setFloatUniform("uSize", sizePx.width.coerceAtLeast(1f), sizePx.height.coerceAtLeast(1f))
        setFloatUniform("uRadius", cornerRadiusPx.coerceAtLeast(1f))
        setFloatUniform("uDensity", densityScale.coerceAtLeast(0.75f))
        setFloatUniform("uBaseBg", baseBg.red, baseBg.green, baseBg.blue)
        setFloatUniform("uIsDark", if (isDark) 1f else 0f)
        setFloatUniform("uPressGlow", pressGlow)
        setFloatUniform("uVeilBoost", veilBoost)
        setFloatUniform("uTransparentBackdrop", if (transparentBackdrop) 1f else 0f)
        setFloatUniform("uRefraction", lensRefraction.coerceIn(0f, 1.5f))
    }
    val shaderEffect = PlatformRenderEffect.createRuntimeShaderEffect(shader, "content")
    PlatformRenderEffect.createChainEffect(shaderEffect, blurEffect).asComposeRenderEffect()
}.onFailure {
    Log.e(TAG_SOFT_GLASS, "AGSL render effect update failed", it)
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.S)
private fun buildApi31BlurRenderEffect(blurPx: Float): RenderEffect =
    PlatformRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()

/**
 * Standalone HyperOS 4 Soft-Glow Glass pill/circle surface.
 *
 * Layered optical architecture:
 * 1. Wide, feather-soft ambient floating shadow clipped outside the glass interior.
 * 2. Real-time cropped & blurred backdrop (7.5dp blur + API 33+ 3D dome-bevel refraction/dispersion/Fresnel,
 *    or blur + soft crystal veil on API 31-32, or pure multi-stop glass gradient on API 29-30).
 * 3. Sharp unblurred inner edge soft-glow + 135-degree directional specular rim (no muddy gray outline).
 * 4. Tactile spring scale + soft inner press bloom.
 */
@Composable
fun HyperSoftGlassSurface(
    backdrop: SoftGlassBackdropState?,
    isDark: Boolean,
    baseBg: Color,
    shape: Shape = RoundedCornerShape(999.dp),
    cornerRadiusDp: Dp = 20.dp,
    blurRadiusDp: Dp = 5.5.dp,
    highlightGlow: Float = 0f,
    bodyVeilBoost: Float = 0f,
    accentTint: Color? = null,
    accentStrength: Float = 0f,
    showAmbientShadow: Boolean = true,
    transparentBackdrop: Boolean = false,
    lensRefraction: Float = 1f,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (enabled && isPressed) 0.955f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
        label = "softGlassScale"
    )
    val pressGlow by animateFloatAsState(
        targetValue = if (enabled && isPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 90 else 220),
        label = "softGlassPressGlow"
    )
    val rimGlow = maxOf(pressGlow, highlightGlow.coerceIn(0f, 1f))
    val clampedVeilBoost = bodyVeilBoost.coerceIn(0f, 0.35f)

    var pillOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }

    val densityScale = density.density
    val blurPx = with(density) { blurRadiusDp.toPx() }
    val cornerRadiusPx = with(density) { cornerRadiusDp.toPx() }
    val ambientRadiusPx = with(density) { (if (isDark) 22.dp else 20.dp).toPx() }
    val ambientOffsetYPx = with(density) { (if (isDark) 6.dp else 5.dp).toPx() }
    val pressBucket = (pressGlow * 20f).roundToInt()

    val shadowClipPath = remember { AndroidPath() }
    val ambientShadowPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
        }
    }

    val cachedShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        remember {
            runCatching { RuntimeShader(HYPER_SOFT_GLASS_AGSL) }
                .onFailure { Log.e(TAG_SOFT_GLASS, "AGSL compile failed", it) }
                .getOrNull()
        }
    } else null

    val cachedPlatformBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(blurPx) {
            PlatformRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        }
    } else null

    val cachedComposeBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(cachedPlatformBlur) { cachedPlatformBlur?.asComposeRenderEffect() }
    } else null

    val backdropRenderEffect: RenderEffect? = when {
        backdrop == null -> null
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            cachedShader != null &&
            cachedPlatformBlur != null &&
            pillSize.width > 0 && pillSize.height > 0 -> {
            val sizeF = Size(pillSize.width.toFloat(), pillSize.height.toFloat())
            remember(
                pillSize,
                cornerRadiusPx,
                blurPx,
                densityScale,
                isDark,
                baseBg.toArgb(),
                pressBucket,
                clampedVeilBoost,
                transparentBackdrop,
                lensRefraction
            ) {
                buildApi33SoftGlassRenderEffect(
                    shader = cachedShader,
                    blurEffect = cachedPlatformBlur,
                    sizePx = sizeF,
                    cornerRadiusPx = cornerRadiusPx,
                    densityScale = densityScale,
                    baseBg = baseBg,
                    isDark = isDark,
                    pressGlow = pressBucket / 20f,
                    veilBoost = clampedVeilBoost,
                    transparentBackdrop = transparentBackdrop,
                    lensRefraction = lensRefraction
                ) ?: cachedComposeBlur ?: buildApi31BlurRenderEffect(blurPx)
            }
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> cachedComposeBlur ?: buildApi31BlurRenderEffect(blurPx)
        else -> null
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .onGloballyPositioned { coords ->
                pillOffsetInWindow = coords.positionInWindow()
                pillSize = coords.size
            }
            .drawBehind {
                // Step 1: Single wide feather-soft air-cushion shadow clipped outside the glass pill
                if (showAmbientShadow) {
                    val w = size.width
                    val h = size.height
                    if (w > 1f && h > 1f) {
                        val r = min(cornerRadiusPx, min(w, h) * 0.5f)
                        shadowClipPath.reset()
                        shadowClipPath.addRoundRect(0f, 0f, w, h, r, r, AndroidPath.Direction.CW)

                        drawIntoCanvas { canvas ->
                            val native = canvas.nativeCanvas
                            native.save()
                            native.clipOutPath(shadowClipPath)

                            val ambientColor = if (isDark) 0x5C000000 else 0x16122038
                            ambientShadowPaint.color = ambientColor
                            ambientShadowPaint.setShadowLayer(ambientRadiusPx, 0f, ambientOffsetYPx, ambientColor)
                            native.drawRoundRect(0f, 0f, w, h, r, r, ambientShadowPaint)
                            native.restore()
                        }
                    }
                }
            }
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(shape)
                        .clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier.clip(shape)
                }
            ),
        contentAlignment = contentAlignment
    ) {
        // Step 2: Real-time blurred & dome-refracted backdrop layer (or smoked crystal fill when backdrop is null)
        if (backdrop != null && backdropRenderEffect != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        renderEffect = backdropRenderEffect
                        clip = true
                        this.shape = shape
                    }
                    .drawBehind {
                        if (backdrop.hasParticleLayer) {
                            // Reading the tick in draw phase invalidates this pill's RenderEffect on live particle frames.
                            @Suppress("UNUSED_EXPRESSION")
                            backdrop.particleFrameTick
                            val pdx = backdrop.particleOffsetInWindow.x - pillOffsetInWindow.x
                            val pdy = backdrop.particleOffsetInWindow.y - pillOffsetInWindow.y
                            translate(left = pdx, top = pdy) {
                                drawLayer(backdrop.particleLayer)
                            }
                        }
                        val dx = backdrop.rootOffsetInWindow.x - pillOffsetInWindow.x
                        val dy = backdrop.rootOffsetInWindow.y - pillOffsetInWindow.y
                        translate(left = dx, top = dy) {
                            drawLayer(backdrop.layer)
                        }
                    }
            )
            // On API 31-32 (blur without AGSL shader), add subtle smoked/crystal glass veil
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            brush = Brush.verticalGradient(
                                if (isDark) {
                                    if (transparentBackdrop) {
                                        listOf(Color(0x4A262626), Color(0x3A1E1E1E))
                                    } else {
                                        listOf(Color(0x5A171A21), Color(0x4C111319))
                                    }
                                } else {
                                    listOf(Color(0x70FFFFFF), Color(0x56EEF3FA))
                                }
                            )
                        )
                )
            }
        } else if (backdrop == null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        brush = Brush.verticalGradient(
                            if (isDark) {
                                listOf(
                                    Color.White.copy(alpha = 0.09f + pressGlow * 0.06f),
                                    Color.White.copy(alpha = 0.02f + pressGlow * 0.03f)
                                )
                            } else {
                                listOf(
                                    Color.White.copy(alpha = 0.85f),
                                    Color(0xFFEBEBEB).copy(alpha = 0.65f)
                                )
                            }
                        )
                    )
            )
        } else {
            // API 29-30 pure Compose crystal glass fallback
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        brush = Brush.verticalGradient(
                            if (isDark) {
                                if (transparentBackdrop) {
                                    listOf(Color(0x4A262626), Color(0x3A1E1E1E))
                                } else {
                                    listOf(Color(0x9E191C24), Color(0x8812141A))
                                }
                            } else {
                                listOf(Color(0xCCFFFFFF), Color(0xB0EEF3FA))
                            }
                        )
                    )
            )
        }

        // Optional ultra-light tint only when explicitly requested with non-zero strength
        if (accentTint != null && accentStrength > 0.001f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(accentTint.copy(alpha = accentStrength.coerceIn(0f, 0.25f)))
            )
        }

        // Step 3: Single crisp 0.65dp hairline specular rim (no thick milky inner fog border)
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val r = min(cornerRadiusPx, min(w, h) * 0.5f)
            val rimWidth = 0.65.dp.toPx()
            val rimHalf = rimWidth * 0.5f
            val rimColors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.26f + rimGlow * 0.16f),
                    Color.White.copy(alpha = 0.04f + rimGlow * 0.05f),
                    Color.White.copy(alpha = 0.13f + rimGlow * 0.09f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = (0.80f + rimGlow * 0.16f).coerceAtMost(1f)),
                    Color(0x289EB0C8).copy(alpha = 0.16f + rimGlow * 0.14f),
                    Color.White.copy(alpha = (0.50f + rimGlow * 0.18f).coerceAtMost(1f))
                )
            }
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = rimColors,
                    start = Offset.Zero,
                    end = Offset(w, h)
                ),
                topLeft = Offset(rimHalf, rimHalf),
                size = Size((w - rimWidth).coerceAtLeast(1f), (h - rimWidth).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((r - rimHalf).coerceAtLeast(0f), (r - rimHalf).coerceAtLeast(0f)),
                style = Stroke(width = rimWidth)
            )
        }

        // Step 4: Foreground button icon / text
        content()
    }
}
