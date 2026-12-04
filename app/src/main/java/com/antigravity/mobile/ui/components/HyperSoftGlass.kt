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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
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
    val layer: GraphicsLayer
) {
    var rootOffsetInWindow by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberSoftGlassBackdropState(): SoftGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { SoftGlassBackdropState(layer) }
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
 * HyperOS 4 Soft-Glow Crystal Glass AGSL Shader (API 33+):
 * 1. Smooth 3D dome-bevel SDF cross-section + unit surface normal.
 * 2. Snell convex lens refraction + subtle center lift + Cauchy RGB chromatic dispersion.
 * 3. HyperOS 4 vibrancy (1.22x) + crystal-clear low veil (0.26 Light / 0.38 Dark) with pearl edge depth.
 * 4. Physical 3D Fresnel + dual-direction 135-deg top-left & bottom-right soft-glow bloom.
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

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 calcOutwardNormal(float2 p, float2 b, float r) {
    float eps = max(1.0, 0.75 * uDensity);
    float dx = sdRoundRect(p + float2(eps, 0.0), b, r) - sdRoundRect(p - float2(eps, 0.0), b, r);
    float dy = sdRoundRect(p + float2(0.0, eps), b, r) - sdRoundRect(p - float2(0.0, eps), b, r);
    float2 g = float2(dx, dy);
    float len = length(g);
    return len > 0.0001 ? g / len : float2(0.0, 0.0);
}

half4 main(float2 fragCoord) {
    float2 halfSize = max(uSize * 0.5, float2(1.0, 1.0));
    float clampedR = min(uRadius, min(halfSize.x, halfSize.y));
    float2 centered = fragCoord - halfSize;
    float sdf = sdRoundRect(centered, halfSize, clampedR);

    float bevelDepth = min(min(halfSize.x, halfSize.y) * 0.85, 13.0 * max(uDensity, 1.0));
    float t = clamp(max(-sdf, 0.0) / max(bevelDepth, 1.0), 0.0, 1.0);
    float invT = 1.0 - t;
    float slope = clamp(invT / sqrt(max(1.0 - invT * invT, 0.12)), 0.0, 2.2);

    float2 n2d = calcOutwardNormal(centered, halfSize, clampedR);

    // Subtle center lens lift + dome rim inward Snell refraction + Cauchy RGB chromatic dispersion
    float2 magOffset = -centered * 0.035;
    float2 refractPx = n2d * (slope * 4.8 * max(uDensity, 1.0));
    float2 maxCoord = max(uSize - float2(1.0, 1.0), float2(1.0, 1.0));
    float2 baseSample = clamp(fragCoord + magOffset - refractPx, float2(1.0, 1.0), maxCoord);
    float2 dispPx = n2d * (slope * 0.85 * max(uDensity, 1.0));

    half4 cR = content.eval(clamp(baseSample - dispPx, float2(1.0, 1.0), maxCoord));
    half4 cG = content.eval(baseSample);
    half4 cB = content.eval(clamp(baseSample + dispPx, float2(1.0, 1.0), maxCoord));

    float3 chAlpha = clamp(float3(float(cR.a), float(cG.a), float(cB.a)), 0.0, 1.0);
    float sampledAlpha = max(chAlpha.r, max(chAlpha.g, chAlpha.b));
    float3 premulRgb = float3(float(cR.r), float(cG.g), float(cB.b));
    float3 backdropRgb = clamp(premulRgb + uBaseBg * (1.0 - chAlpha), 0.0, 1.0);

    // HyperOS 4 vibrancy saturation lift (1.22x)
    float luma = dot(backdropRgb, float3(0.299, 0.587, 0.114));
    float3 vibrant = clamp(mix(float3(luma), backdropRgb, 1.22), 0.0, 1.0);

    // Physical 3D surface normal & dual-direction specular reflection
    float3 normal3D = normalize(float3(n2d * (slope * 0.95), 1.0));
    float fresnel = pow(1.0 - clamp(normal3D.z, 0.0, 1.0), 2.4);

    float3 lightTL = normalize(float3(-0.42, -0.80, 0.43));
    float specTL = pow(max(dot(normal3D, lightTL), 0.0), 8.0);

    float3 lightBR = normalize(float3(0.40, 0.76, 0.51));
    float specBR = pow(max(dot(normal3D, lightBR), 0.0), 6.0);

    float topCrescent = smoothstep(0.45, 0.0, fragCoord.y / max(uSize.y, 1.0)) * (0.14 - uIsDark * 0.06);

    // Crystal-clear low veil + sculpted cool pearl edge depth in Light mode
    float3 veilColor = mix(float3(0.975, 0.988, 1.0), float3(0.13, 0.145, 0.185), uIsDark);
    float veilWeight = mix(0.26, 0.38, uIsDark);
    float3 glassRgb = mix(vibrant, veilColor, veilWeight);

    float3 pearlDepth = float3(0.045, 0.032, 0.012) * pow(invT, 1.6) * (1.0 - clamp(specTL, 0.0, 1.0)) * (1.0 - uIsDark);
    glassRgb = clamp(glassRgb - pearlDepth, 0.0, 1.0);

    float glowAdd = fresnel * mix(0.22, 0.18, uIsDark) +
        specTL * mix(0.42, 0.34, uIsDark) +
        specBR * mix(0.24, 0.16, uIsDark) +
        topCrescent +
        uPressGlow * 0.12;
    glassRgb = clamp(glassRgb + float3(glowAdd), 0.0, 1.0);

    // Fully opaque over blurred text halo (zero sharp-text ghosting), translucent over empty canvas for particles
    float contentMask = smoothstep(0.0, 0.07, sampledAlpha);
    float outAlpha = mix(mix(0.74, 0.64, uIsDark), 1.0, contentMask);
    outAlpha = clamp(outAlpha + uPressGlow * 0.04, 0.0, 1.0);

    return half4(glassRgb * outAlpha, outAlpha);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildApi33SoftGlassRenderEffect(
    blurPx: Float,
    sizePx: Size,
    cornerRadiusPx: Float,
    densityScale: Float,
    baseBg: Color,
    isDark: Boolean,
    pressGlow: Float
): RenderEffect? = runCatching {
    val blurEffect = PlatformRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
    val shader = RuntimeShader(HYPER_SOFT_GLASS_AGSL).apply {
        setFloatUniform("uSize", sizePx.width.coerceAtLeast(1f), sizePx.height.coerceAtLeast(1f))
        setFloatUniform("uRadius", cornerRadiusPx.coerceAtLeast(1f))
        setFloatUniform("uDensity", densityScale.coerceAtLeast(0.75f))
        setFloatUniform("uBaseBg", baseBg.red, baseBg.green, baseBg.blue)
        setFloatUniform("uIsDark", if (isDark) 1f else 0f)
        setFloatUniform("uPressGlow", pressGlow)
    }
    val shaderEffect = PlatformRenderEffect.createRuntimeShaderEffect(shader, "content")
    PlatformRenderEffect.createChainEffect(shaderEffect, blurEffect).asComposeRenderEffect()
}.onFailure {
    Log.e(TAG_SOFT_GLASS, "AGSL compile failed", it)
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
    backdrop: SoftGlassBackdropState,
    isDark: Boolean,
    baseBg: Color,
    shape: Shape = RoundedCornerShape(999.dp),
    cornerRadiusDp: Dp = 20.dp,
    accentTint: Color? = null,
    accentStrength: Float = 0f,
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

    var pillOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }

    val densityScale = density.density
    val blurPx = with(density) { 7.5.dp.toPx() }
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

    val backdropRenderEffect: RenderEffect? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            pillSize.width > 0 && pillSize.height > 0 -> {
            val sizeF = Size(pillSize.width.toFloat(), pillSize.height.toFloat())
            remember(
                pillSize,
                cornerRadiusPx,
                densityScale,
                isDark,
                baseBg.toArgb(),
                pressBucket
            ) {
                buildApi33SoftGlassRenderEffect(
                    blurPx = blurPx,
                    sizePx = sizeF,
                    cornerRadiusPx = cornerRadiusPx,
                    densityScale = densityScale,
                    baseBg = baseBg,
                    isDark = isDark,
                    pressGlow = pressBucket / 20f
                ) ?: buildApi31BlurRenderEffect(blurPx)
            }
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            remember(blurPx) { buildApi31BlurRenderEffect(blurPx) }
        }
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
        // Step 2: Real-time blurred & dome-refracted backdrop layer
        if (backdropRenderEffect != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        renderEffect = backdropRenderEffect
                        clip = true
                        this.shape = shape
                    }
                    .drawBehind {
                        val dx = backdrop.rootOffsetInWindow.x - pillOffsetInWindow.x
                        val dy = backdrop.rootOffsetInWindow.y - pillOffsetInWindow.y
                        translate(left = dx, top = dy) {
                            drawLayer(backdrop.layer)
                        }
                    }
            )
            // On API 31-32 (blur without AGSL shader), add translucent crystal glass veil
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            brush = Brush.verticalGradient(
                                if (isDark) {
                                    listOf(Color(0x6E252A36), Color(0x5C191D26))
                                } else {
                                    listOf(Color(0x8FFFFFFF), Color(0x70F0F5FC))
                                }
                            )
                        )
                )
            }
        } else {
            // API 29-30 pure Compose crystal soft-glow glass fallback
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        brush = Brush.verticalGradient(
                            if (isDark) {
                                listOf(Color(0xAD252A36), Color(0x94191D26))
                            } else {
                                listOf(Color(0xD8FFFFFF), Color(0xB8F1F6FC))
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

        // Step 3: Sharp inner edge soft-glow & 135-degree directional crystal specular rim
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val r = min(cornerRadiusPx, min(w, h) * 0.5f)

            // Soft inner edge bloom (2.2dp inset)
            val innerGlowWidth = 2.2.dp.toPx()
            val innerInset = innerGlowWidth * 0.5f
            val innerR = (r - innerInset).coerceAtLeast(0f)
            val innerBloomColors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.24f + pressGlow * 0.08f),
                    Color.White.copy(alpha = 0.02f),
                    Color.White.copy(alpha = 0.12f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.85f + pressGlow * 0.10f),
                    Color.White.copy(alpha = 0.10f),
                    Color.White.copy(alpha = 0.45f)
                )
            }
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = innerBloomColors,
                    start = Offset.Zero,
                    end = Offset(w, h)
                ),
                topLeft = Offset(innerInset, innerInset),
                size = Size((w - innerInset * 2f).coerceAtLeast(1f), (h - innerInset * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(innerR, innerR),
                style = Stroke(width = innerGlowWidth)
            )

            // 1.0dp 135-deg directional luminous crystal rim (no flat gray outer hairline)
            val rimWidth = 1.0.dp.toPx()
            val rimHalf = rimWidth * 0.5f
            val rimColors = if (isDark) {
                listOf(
                    Color(0x80FFFFFF),
                    Color(0x18FFFFFF),
                    Color(0x4CFFFFFF)
                )
            } else {
                listOf(
                    Color(0xFFFFFFFF),
                    Color(0x45B4C2D8),
                    Color(0xE8FFFFFF)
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
