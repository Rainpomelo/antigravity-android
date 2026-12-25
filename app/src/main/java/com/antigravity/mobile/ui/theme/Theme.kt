package com.antigravity.mobile.ui.theme

import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.ModeColorPalette
import com.antigravity.mobile.core.ThemeMode

object AgyMotion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val StrongEaseOut = CubicBezierEasing(0.23f, 1.0f, 0.32f, 1.0f)
    val OvershootQ = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1.0f)
    val EaseOutExpo = EmphasizedDecelerate
    val EaseOutExit = EmphasizedAccelerate
    val SpringSnappy = spring<Float>(dampingRatio = 0.58f, stiffness = 420f)
    val SpringBouncy = spring<Float>(dampingRatio = 0.45f, stiffness = 260f)

    // Apple iOS Spring Physics Tokens (SwiftUI response + dampingFraction feel)
    val ApplePageSpringFloat = spring<Float>(dampingRatio = 0.76f, stiffness = 310f)
    val AppleTabOffsetSpring = spring<IntOffset>(dampingRatio = 0.70f, stiffness = 350f)
    val AppleTabScaleSpring = spring<Float>(dampingRatio = 0.66f, stiffness = 380f)
    val ApplePopupScaleSpring = spring<Float>(dampingRatio = 0.60f, stiffness = 390f)
    val ApplePopupExitSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 540f)
    val AppleExpandSizeSpring = spring<IntSize>(dampingRatio = 0.65f, stiffness = 380f)
    val AppleDialogScaleSpring = spring<Float>(dampingRatio = 0.58f, stiffness = 420f)
    val AppleSheetSpring = spring<Float>(dampingRatio = 0.64f, stiffness = 360f)
    val ApplePressScaleSpring = spring<Float>(dampingRatio = 0.48f, stiffness = 500f)
    val AppleChevronSpring = spring<Float>(dampingRatio = 0.56f, stiffness = 440f)
    val AppleDrawerOpenSpring = spring<Float>(dampingRatio = 0.62f, stiffness = 280f)
    val AppleDrawerCloseSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 340f)
    val AppleSheetOpenSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 330f)
    val AppleSheetCloseSpring = spring<Float>(dampingRatio = 0.90f, stiffness = 450f, visibilityThreshold = 10f)
    val AppleSegmentSpring = spring<Dp>(dampingRatio = 0.62f, stiffness = 400f)

    const val EnterMs = 300
    const val ExitMs = 200
}

@Immutable
data class AgyColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val green: Color,
    val greenBg: Color,
    val amber: Color,
    val amberBg: Color,
    val red: Color,
    val redBg: Color,
    val codeBg: Color,
    val sparkleStart: Color,
    val sparkleMid: Color,
    val sparkleEnd: Color
)

val DarkAgyColors = AgyColors(
    isDark = true,
    bg = Color(0xFF131314),
    surface = Color(0xFF1B1C1E),
    surfaceElevated = Color(0xFF1E1F20),
    surfaceSubtle = Color(0xFF282A2C),
    border = Color(0xFF333537),
    borderStrong = Color(0xFF444746),
    textPrimary = Color(0xFFE3E3E3),
    textSecondary = Color(0xFFC4C7C5),
    textMuted = Color(0xFF8E918F),
    accent = Color(0xFFA8C7FA),
    onAccent = Color(0xFF062E6F),
    accentContainer = Color(0xFF0842A0),
    onAccentContainer = Color(0xFFD3E3FD),
    secondaryContainer = Color(0xFF004A77),
    onSecondaryContainer = Color(0xFFC2E7FF),
    green = Color(0xFF6DD58C),
    greenBg = Color(0xFF0F5223),
    amber = Color(0xFFFDD663),
    amberBg = Color(0xFF4D3800),
    red = Color(0xFFF2B8B5),
    redBg = Color(0xFF601410),
    codeBg = Color(0xFF181A1C),
    sparkleStart = Color(0xFF4285F4),
    sparkleMid = Color(0xFF9B72CB),
    sparkleEnd = Color(0xFFD96570)
)

val LightAgyColors = AgyColors(
    isDark = false,
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFF8FAFD),
    surfaceElevated = Color(0xFFF0F4F9),
    surfaceSubtle = Color(0xFFE9EEF6),
    border = Color(0xFFDDE3EA),
    borderStrong = Color(0xFFC4C7C5),
    textPrimary = Color(0xFF1F1F1F),
    textSecondary = Color(0xFF444746),
    textMuted = Color(0xFF747775),
    accent = Color(0xFF0B57D0),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0xFFD3E3FD),
    onAccentContainer = Color(0xFF041E49),
    secondaryContainer = Color(0xFFC2E7FF),
    onSecondaryContainer = Color(0xFF001D35),
    green = Color(0xFF146C2E),
    greenBg = Color(0xFFC4EED0),
    amber = Color(0xFFB06000),
    amberBg = Color(0xFFFEEFC3),
    red = Color(0xFFB3261E),
    redBg = Color(0xFFF9DEDC),
    codeBg = Color(0xFFF3F6FC),
    sparkleStart = Color(0xFF4285F4),
    sparkleMid = Color(0xFF9B72CB),
    sparkleEnd = Color(0xFFD96570)
)

val LocalAgyColors = staticCompositionLocalOf { DarkAgyColors }

@Composable
fun agyColors(): AgyColors = LocalAgyColors.current

@Composable
fun agySwitchColors(): SwitchColors {
    val c = agyColors()
    return SwitchDefaults.colors(
        checkedThumbColor = c.onAccent,
        checkedTrackColor = c.accent,
        checkedBorderColor = c.accent,
        uncheckedThumbColor = c.textMuted,
        uncheckedTrackColor = c.surfaceSubtle,
        uncheckedBorderColor = c.borderStrong
    )
}

private fun agyColorsFromDynamicScheme(dark: Boolean, scheme: ColorScheme): AgyColors {
    val base = if (dark) DarkAgyColors else LightAgyColors
    return base.copy(
        isDark = dark,
        bg = scheme.surface,
        surface = scheme.surfaceContainerLow,
        surfaceElevated = scheme.surfaceContainer,
        surfaceSubtle = scheme.surfaceContainerHigh,
        border = scheme.outlineVariant,
        borderStrong = scheme.outline,
        textPrimary = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        textMuted = scheme.outline,
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
        accentContainer = scheme.primaryContainer,
        onAccentContainer = scheme.onPrimaryContainer,
        secondaryContainer = scheme.secondaryContainer,
        onSecondaryContainer = scheme.onSecondaryContainer,
        red = scheme.error,
        redBg = scheme.errorContainer,
        codeBg = if (dark) scheme.surfaceContainerLowest else scheme.surfaceContainerLow
    )
}

@Immutable
data class ThemeColorPreset(
    val id: String,
    val nameZh: String,
    val nameEn: String,
    val accent: Long,
    val bg: Long,
    val surface: Long
) {
    val name: String
        get() = AppI18n.tr(nameZh, nameEn)
}

val LightThemePresets = listOf(
    ThemeColorPreset("default", "Google 蓝", "Google Blue", 0xFF0B57D0L, 0xFFFFFFFFL, 0xFFF8FAFDL),
    ThemeColorPreset("warm_paper", "暖纸米白", "Warm Paper", 0xFF8C5319L, 0xFFFAF7F2L, 0xFFF2ECE1L),
    ThemeColorPreset("sakura_rose", "樱花粉", "Sakura Rose", 0xFFC2185BL, 0xFFFFF9FBL, 0xFFFCEEF4L),
    ThemeColorPreset("mint_sage", "青柠薄荷", "Mint Sage", 0xFF006B54L, 0xFFF6FBF9L, 0xFFEAF4F0L),
    ThemeColorPreset("lavender", "鸢尾紫", "Lavender", 0xFF6750A4L, 0xFFFDFBFFL, 0xFFF3EEFAL),
    ThemeColorPreset("mono_ink", "极简水墨", "Mono Ink", 0xFF202124L, 0xFFFFFFFFL, 0xFFF4F5F7L)
)

val DarkThemePresets = listOf(
    ThemeColorPreset("default", "深空蓝", "Deep Space Blue", 0xFFA8C7FAL, 0xFF131314L, 0xFF1B1C1EL),
    ThemeColorPreset("oled_black", "纯黑 OLED", "OLED Black", 0xFF90CAF9L, 0xFF000000L, 0xFF121316L),
    ThemeColorPreset("midnight_indigo", "午夜靛紫", "Midnight Indigo", 0xFFC4B5FDL, 0xFF0F111AL, 0xFF181B28L),
    ThemeColorPreset("forest_night", "森林夜绿", "Forest Night", 0xFF6EE7B7L, 0xFF0E1512L, 0xFF16201CL),
    ThemeColorPreset("warm_espresso", "暖棕咖啡", "Warm Espresso", 0xFFF5B971L, 0xFF171310L, 0xFF221C18L),
    ThemeColorPreset("crimson_rose", "暗夜玫红", "Crimson Rose", 0xFFF9A8D4L, 0xFF161014L, 0xFF21171EL)
)

fun resolvePresetLabel(dark: Boolean, palette: ModeColorPalette): String {
    if (palette.isDefault) return AppI18n.tr("默认", "Default")
    val presets = if (dark) DarkThemePresets else LightThemePresets
    return presets.firstOrNull { it.id == palette.presetId }?.name ?: AppI18n.tr("自定义", "Custom")
}

fun resolveCustomAgyColors(dark: Boolean, palette: ModeColorPalette): AgyColors {
    val base = if (dark) DarkAgyColors else LightAgyColors
    if (palette.isDefault) return base

    val accent = if (palette.accentArgb != 0L) Color(palette.accentArgb) else base.accent
    val bg = if (palette.bgArgb != 0L) Color(palette.bgArgb) else base.bg
    val surface = if (palette.surfaceArgb != 0L) Color(palette.surfaceArgb) else base.surface

    val darkText = bg.luminance() < 0.45f
    val onAccent = if (accent.luminance() > 0.50f) Color(0xFF111318) else Color(0xFFFFFFFF)
    val accentContainer = if (dark) lerp(bg, accent, 0.28f) else lerp(bg, accent, 0.16f)
    val onAccentContainer = if (dark) lerp(accent, Color.White, 0.55f) else lerp(accent, Color.Black, 0.45f)
    val secondaryContainer = if (dark) lerp(surface, accent, 0.22f) else lerp(surface, accent, 0.12f)

    return base.copy(
        isDark = dark,
        bg = bg,
        surface = surface,
        surfaceElevated = if (dark) lerp(surface, Color.White, 0.04f) else lerp(surface, Color.Black, 0.03f),
        surfaceSubtle = if (dark) lerp(surface, Color.White, 0.09f) else lerp(surface, Color.Black, 0.06f),
        border = if (dark) lerp(surface, Color.White, 0.14f) else lerp(surface, Color.Black, 0.10f),
        borderStrong = if (dark) lerp(surface, Color.White, 0.22f) else lerp(surface, Color.Black, 0.18f),
        textPrimary = if (darkText) DarkAgyColors.textPrimary else LightAgyColors.textPrimary,
        textSecondary = if (darkText) DarkAgyColors.textSecondary else LightAgyColors.textSecondary,
        textMuted = if (darkText) DarkAgyColors.textMuted else LightAgyColors.textMuted,
        accent = accent,
        onAccent = onAccent,
        accentContainer = accentContainer,
        onAccentContainer = onAccentContainer,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onAccentContainer,
        codeBg = if (dark) lerp(bg, surface, 0.55f) else lerp(bg, surface, 0.85f)
    )
}

@Composable
fun AntigravityTheme(
    themeMode: ThemeMode,
    useDynamicColor: Boolean = false,
    lightPalette: ModeColorPalette = ModeColorPalette(),
    darkPalette: ModeColorPalette = ModeColorPalette(),
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val dynamicActive = useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val customTokens = remember(dark, lightPalette, darkPalette) {
        resolveCustomAgyColors(dark, if (dark) darkPalette else lightPalette)
    }

    val m3Scheme = if (dynamicActive) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) {
        darkColorScheme(
            primary = customTokens.accent,
            onPrimary = customTokens.onAccent,
            primaryContainer = customTokens.accentContainer,
            onPrimaryContainer = customTokens.onAccentContainer,
            secondary = customTokens.accent,
            onSecondary = customTokens.onAccent,
            secondaryContainer = customTokens.secondaryContainer,
            onSecondaryContainer = customTokens.onSecondaryContainer,
            tertiary = customTokens.amber,
            background = customTokens.bg,
            onBackground = customTokens.textPrimary,
            surface = customTokens.bg,
            onSurface = customTokens.textPrimary,
            surfaceVariant = customTokens.surfaceSubtle,
            onSurfaceVariant = customTokens.textSecondary,
            surfaceContainerLowest = customTokens.codeBg,
            surfaceContainerLow = customTokens.surface,
            surfaceContainer = customTokens.surfaceElevated,
            surfaceContainerHigh = customTokens.surfaceSubtle,
            surfaceContainerHighest = customTokens.surfaceSubtle,
            outline = customTokens.borderStrong,
            outlineVariant = customTokens.border,
            error = customTokens.red,
            onError = Color(0xFF601410),
            errorContainer = customTokens.redBg,
            onErrorContainer = customTokens.red
        )
    } else {
        lightColorScheme(
            primary = customTokens.accent,
            onPrimary = customTokens.onAccent,
            primaryContainer = customTokens.accentContainer,
            onPrimaryContainer = customTokens.onAccentContainer,
            secondary = customTokens.accent,
            onSecondary = customTokens.onAccent,
            secondaryContainer = customTokens.secondaryContainer,
            onSecondaryContainer = customTokens.onSecondaryContainer,
            tertiary = customTokens.amber,
            background = customTokens.bg,
            onBackground = customTokens.textPrimary,
            surface = customTokens.bg,
            onSurface = customTokens.textPrimary,
            surfaceVariant = customTokens.surfaceSubtle,
            onSurfaceVariant = customTokens.textSecondary,
            surfaceContainerLowest = customTokens.bg,
            surfaceContainerLow = customTokens.surface,
            surfaceContainer = customTokens.surfaceElevated,
            surfaceContainerHigh = customTokens.surfaceSubtle,
            surfaceContainerHighest = customTokens.surfaceSubtle,
            outline = customTokens.borderStrong,
            outlineVariant = customTokens.border,
            error = customTokens.red,
            onError = Color.White,
            errorContainer = customTokens.redBg,
            onErrorContainer = customTokens.red
        )
    }

    val tokens = if (dynamicActive) {
        agyColorsFromDynamicScheme(dark, m3Scheme)
    } else {
        customTokens
    }

    CompositionLocalProvider(LocalAgyColors provides tokens) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = Typography(),
            content = content
        )
    }
}
