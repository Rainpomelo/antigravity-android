package com.antigravity.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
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
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.AppPrefs
import com.antigravity.mobile.core.DevicePermissionHelper
import com.antigravity.mobile.core.ExecutionMode
import com.antigravity.mobile.core.LocalAppLanguage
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
    private var liquidRevealTick by mutableIntStateOf(0)

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val overlayMediaPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachMediaUri(uri, fromGallery = true)
        }
    }

    private val overlayFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachFileUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppI18n.apply(AppPrefs(this).appLanguage)
        com.antigravity.mobile.core.AgyEngineService.clearTaskDismissed()
        applyOverlayHandoffTransitionIfNeeded(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val appPrefs = AppPrefs(this)
        if (DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = appPrefs.autoKeepAccessibility,
                mode = appPrefs.executionMode,
                hasWriteSecureSettings = DevicePermissionHelper.hasWriteSecureSettings(applicationContext),
                isServiceRunning = AgyAccessibilityService.instance != null
            )
        ) {
            val allowRoot = appPrefs.executionMode == ExecutionMode.ROOT
            lifecycleScope.launch {
                DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(applicationContext, allowRootGrant = allowRoot)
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
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides state.appLanguage) {
                val revealAlpha = remember { Animatable(1f) }
                LaunchedEffect(overlayRevealTick) {
                    if (overlayRevealTick > 0) {
                        revealAlpha.snapTo(0f)
                        revealAlpha.animateTo(1f, tween(140, easing = AgyMotion.StrongEaseOut))
                    }
                }
                LaunchedEffect(liquidRevealTick) {
                    if (liquidRevealTick > 0) {
                        revealAlpha.snapTo(0f)
                        kotlinx.coroutines.delay(80L)
                        revealAlpha.animateTo(
                            1f,
                            tween(
                                durationMillis = 320,
                                easing = androidx.compose.animation.core.CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
                            )
                        )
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyOverlayHandoffTransitionIfNeeded(intent)
    }

    override fun onResume() {
        super.onResume()
        com.antigravity.mobile.core.AgyEngineService.clearTaskDismissed()
        com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, true)
        viewModel.onAppForegrounded()
        val appPrefs = AppPrefs(this)
        if (DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = appPrefs.autoKeepAccessibility,
                mode = appPrefs.executionMode,
                hasWriteSecureSettings = DevicePermissionHelper.hasWriteSecureSettings(applicationContext),
                isServiceRunning = AgyAccessibilityService.instance != null
            )
        ) {
            val allowRoot = appPrefs.executionMode == ExecutionMode.ROOT
            lifecycleScope.launch {
                DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(applicationContext, allowRootGrant = allowRoot)
            }
        }
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) {
            com.antigravity.mobile.core.AgyEngineService.clearTaskDismissed()
            com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, true)
        } else {
            com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, false)
        }
    }

    override fun onPause() {
        com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            clearOverrideActivityTransition(OVERRIDE_TRANSITION_OPEN)
        }
        super.onPause()
    }

    override fun onStop() {
        val focused = currentFocus ?: window?.decorView?.findFocus()
        if (focused != null) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(focused.windowToken, 0)
            focused.clearFocus()
        }
        com.antigravity.mobile.core.AgyEngineService.setMainForeground(this, false)
        super.onStop()
    }

    private fun applyOverlayHandoffTransitionIfNeeded(targetIntent: Intent?) {
        if (targetIntent?.getBooleanExtra(EXTRA_REQUEST_AUDIO_PERMISSION, false) == true) {
            targetIntent.removeExtra(EXTRA_REQUEST_AUDIO_PERMISSION)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        val pickKind = targetIntent?.getStringExtra(EXTRA_PICK_MEDIA)
        if (!pickKind.isNullOrBlank()) {
            targetIntent.removeExtra(EXTRA_PICK_MEDIA)
            if (pickKind == "file") {
                overlayFilePickerLauncher.launch(arrayOf("*/*"))
            } else {
                val mediaType = when (pickKind) {
                    "video" -> ActivityResultContracts.PickVisualMedia.VideoOnly
                    "image" -> ActivityResultContracts.PickVisualMedia.ImageOnly
                    else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
                }
                overlayMediaPickerLauncher.launch(PickVisualMediaRequest(mediaType))
            }
        }
        val fromOverlay = targetIntent?.getBooleanExtra(EXTRA_FROM_OVERLAY_EXPAND, false) == true
        val isLiquid = targetIntent?.getBooleanExtra(EXTRA_LIQUID_EXPAND, false) == true
        if (isLiquid) {
            targetIntent?.removeExtra(EXTRA_LIQUID_EXPAND)
        }
        if (!fromOverlay) return
        targetIntent?.removeExtra(EXTRA_FROM_OVERLAY_EXPAND)
        if (isLiquid) {
            liquidRevealTick++
        } else {
            overlayRevealTick++
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_FROM_OVERLAY_EXPAND = "extra_from_overlay_expand"
        const val EXTRA_LIQUID_EXPAND = "extra_liquid_expand"
        const val EXTRA_REQUEST_AUDIO_PERMISSION = "extra_request_audio_permission"
        const val EXTRA_PICK_MEDIA = "extra_pick_media"
    }
}
