package com.antigravity.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.antigravity.mobile.core.AgyAccessibilityService
import com.antigravity.mobile.core.AppPrefs
import com.antigravity.mobile.core.DevicePermissionHelper
import com.antigravity.mobile.core.ThemeMode
import com.antigravity.mobile.ui.MainScreen
import com.antigravity.mobile.ui.MainViewModel
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.AntigravityTheme
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var overlayRevealTick by mutableIntStateOf(0)

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOverlayHandoffTransitionIfNeeded(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (AppPrefs(this).autoKeepAccessibility && AgyAccessibilityService.instance == null) {
            lifecycleScope.launch {
                DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(applicationContext)
            }
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val dark = when (state.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            SideEffect {
                val barStyle = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            AntigravityTheme(
                themeMode = state.themeMode,
                useDynamicColor = state.useDynamicColor,
                lightPalette = state.lightPalette,
                darkPalette = state.darkPalette
            ) {
                val revealAlpha = remember { Animatable(1f) }
                LaunchedEffect(overlayRevealTick) {
                    if (overlayRevealTick > 0) {
                        revealAlpha.snapTo(0f)
                        revealAlpha.animateTo(1f, tween(140, easing = AgyMotion.StrongEaseOut))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(agyColors().bg)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = revealAlpha.value }
                    ) {
                        MainScreen(vm = viewModel)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyOverlayHandoffTransitionIfNeeded(intent)
    }

    override fun onResume() {
        super.onResume()
        com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, true)
        if (AppPrefs(this).autoKeepAccessibility && AgyAccessibilityService.instance == null) {
            lifecycleScope.launch {
                DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(applicationContext)
            }
        }
    }

    override fun onPause() {
        com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            clearOverrideActivityTransition(OVERRIDE_TRANSITION_OPEN)
        }
        super.onPause()
    }

    private fun applyOverlayHandoffTransitionIfNeeded(targetIntent: Intent?) {
        val fromOverlay = targetIntent?.getBooleanExtra(EXTRA_FROM_OVERLAY_EXPAND, false) == true
        if (!fromOverlay) return
        targetIntent?.removeExtra(EXTRA_FROM_OVERLAY_EXPAND)
        overlayRevealTick++
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_FROM_OVERLAY_EXPAND = "extra_from_overlay_expand"
    }
}
