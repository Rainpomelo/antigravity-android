package com.antigravity.mobile.ui

import android.Manifest
import android.app.Activity
import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.Shader
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.antigravity.mobile.core.*
import com.antigravity.mobile.ui.components.AgyAnimatedCheck
import com.antigravity.mobile.ui.components.AgyAnimatedExpand
import com.antigravity.mobile.ui.components.AgyCompactButton
import com.antigravity.mobile.ui.components.AgyCompactButtonStyle
import com.antigravity.mobile.ui.components.AgyCompactDialog
import com.antigravity.mobile.ui.components.AgyCompactMultilineField
import com.antigravity.mobile.ui.components.AgyCompactTextField
import com.antigravity.mobile.ui.components.AgyPickerOptionRow
import com.antigravity.mobile.ui.components.AgyPickerWell
import com.antigravity.mobile.ui.components.AgySegmentedPill
import com.antigravity.mobile.ui.components.AnimatedEllipsisText
import com.antigravity.mobile.ui.components.verticalScrollEdgeFade
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.antigravity.mobile.ui.components.ParticleColorPresets
import com.antigravity.mobile.ui.components.appleDialogEntrance
import com.antigravity.mobile.ui.components.applePressScale
import com.antigravity.mobile.ui.components.appleSpringPress
import com.antigravity.mobile.ui.components.copyTextToClipboard
import com.antigravity.mobile.ui.components.resolveParticleColors
import com.antigravity.mobile.ui.components.resolveParticlePresetLabel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.DarkThemePresets
import com.antigravity.mobile.ui.theme.LightThemePresets
import com.antigravity.mobile.ui.theme.ThemeColorPreset
import com.antigravity.mobile.ui.theme.agyColors
import com.antigravity.mobile.ui.theme.agySwitchColors
import com.antigravity.mobile.ui.theme.resolveCustomAgyColors
import com.antigravity.mobile.ui.theme.resolvePresetLabel

private val LocalSettingsTopPadding = compositionLocalOf { 0.dp }
private val LocalSettingsBottomPadding = compositionLocalOf { 0.dp }

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    settingsState: SettingsUiState,
    logs: List<String>,
    initialTab: Int = 0,
    autoOpenAction: String? = null,
    onConsumeAutoOpen: () -> Unit = {},
    onBack: () -> Unit,
    onRefreshAll: () -> Unit,
    onSaveGeneralAndSecurity: (
        cliSettings: CliSettingsModel,
        autoApprove: Boolean,
        proxyUrl: String,
        apiKey: String,
        themeMode: ThemeMode,
        defaultAgent: String
    ) -> Unit,
    onThemeChangeImmediate: (ThemeMode) -> Unit,
    onAppLanguageChange: (AppLanguage) -> Unit = { AppI18n.apply(it) },
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleAlwaysShowSuperIsland: (Boolean) -> Unit,
    onToggleAlwaysShowFloatingCapsule: (Boolean) -> Unit = {},
    onToggleFastControlUseDirectApi: (Boolean) -> Unit = {},
    onToggleShowControlPointer: (Boolean) -> Unit = {},
    onTogglePreferBackgroundVd: (Boolean) -> Unit = {},
    onFastControlModelChange: (String) -> Unit = {},
    onFastControlDirectApiModelChange: (String) -> Unit = {},
    onToggleLiveVoiceFullDuplex: (Boolean) -> Unit = {},
    onLiveVoiceSpeakerChange: (String) -> Unit = {},
    onToggleLiveVoicePrewarm: (Boolean) -> Unit = {},
    onTestFastControlLatency: (String, Boolean, String, (FastPhoneExecutor.LatencyTestResult) -> Unit) -> Unit = { _, _, _, _ -> },
    onOpenCapsulePositionCalibrator: () -> Unit = {},
    onToggleShowContextIndicator: (Boolean) -> Unit,
    onToggleAutoExpandThinking: (Boolean) -> Unit = {},
    onOverlayConflictModeChange: (OverlayConflictMode) -> Unit,
    onVoiceTriggerModeChange: (VoiceTriggerMode) -> Unit,
    onLightPaletteChange: (ModeColorPalette) -> Unit,
    onDarkPaletteChange: (ModeColorPalette) -> Unit,
    onParticleConfigChange: (ParticleBackgroundConfig) -> Unit,
    onOpenCliUpdate: () -> Unit,
    onFetchModels: () -> Unit,
    onScanGeminiModels: (apiKey: String, baseUrl: String, proxyUrl: String, onResult: (Result<List<ScannedGeminiModel>>) -> Unit) -> Unit = { _, _, _, cb -> cb(Result.success(emptyList())) },
    onFetchAgents: () -> Unit,
    onRefreshPlugins: () -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onInstallPlugin: (String) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onImportPlugins: (String) -> Unit,
    onRefreshMcp: () -> Unit,
    onAddMcp: (name: String, type: String, target: String, args: String, envs: String, headers: String) -> Unit,
    onToggleMcp: (String, Boolean) -> Unit,
    onRemoveMcp: (String) -> Unit,
    onSaveGlobalRules: (String) -> Unit,
    onSaveHooksJson: (String) -> Unit,
    onRefreshSkills: () -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onSaveSkill: (String, String, Boolean) -> Unit,
    onDeleteSkill: (String, Boolean) -> Unit,
    onValidatePlugin: (String, (String) -> Unit) -> Unit,
    onLoginOAuth: (String) -> Unit,
    onLogout: () -> Unit,
    onAddApiKey: (name: String, key: String) -> Unit = { _, _ -> },
    onDeleteApiKey: (id: String) -> Unit = {},
    onAddGoogleAccount: () -> Unit = {},
    onCancelAddAccount: () -> Unit = {},
    onSwitchAccount: (id: String) -> Unit = {},
    onDeleteAccount: (id: String) -> Unit = {},
    onSaveGcpConfig: (String, String) -> Unit,
    onLoadChangelog: ((String) -> Unit) -> Unit,
    onRestartEngine: () -> Unit,
    onStopEngine: () -> Unit,
    onLoadRawJson: (isConfig: Boolean, onLoaded: (String) -> Unit) -> Unit,
    onSaveRawJson: (isConfig: Boolean, raw: String) -> Unit,
    onRefreshAccountQuota: () -> Unit,
    onCopyDiagnostics: () -> Unit = {},
    onOpenIssues: () -> Unit = {},
    onMeasureStorage: suspend () -> StorageBreakdown = { StorageBreakdown() },
    onClearStorage: (Set<CleanupCategory>, (CleanupResult) -> Unit) -> Unit = { _, _ -> },
    onClearToast: () -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    val appLanguage = LocalAppLanguage.current
    val tabs = listOf(
        trUi("常规", "General"),
        trUi("权限", "Permissions"),
        trUi("插件", "Plugins"),
        "MCP",
        "SSH",
        trUi("技能与规则", "Skills & Rules"),
        trUi("账号与日志", "Account & Logs"),
        trUi("使用教程", "Guide")
    )
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, tabs.lastIndex)) }
    var pendingOpenApiKey by remember { mutableStateOf(false) }
    var pendingOpenGcp by remember { mutableStateOf(false) }
    LaunchedEffect(autoOpenAction) {
        when (autoOpenAction) {
            "apiKey" -> {
                selectedTab = 0
                pendingOpenApiKey = true
                onConsumeAutoOpen()
            }
            "gcp" -> {
                selectedTab = 6
                pendingOpenGcp = true
                onConsumeAutoOpen()
            }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(settingsState.feedbackMessage) {
        val msg = settingsState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onClearToast()
        }
    }

    var draft by remember(settingsState.cliSettings) { mutableStateOf(settingsState.cliSettings) }
    var draftAutoApprove by remember(uiState.autoApprove) { mutableStateOf(uiState.autoApprove) }
    var draftProxy by remember(uiState.proxyUrl) { mutableStateOf(uiState.proxyUrl) }
    var draftApiKey by remember(uiState.apiKey) { mutableStateOf(uiState.apiKey) }
    var draftTheme by remember(uiState.themeMode) { mutableStateOf(uiState.themeMode) }
    var draftAgent by remember(settingsState.defaultAgent) { mutableStateOf(settingsState.defaultAgent) }

    val hasUnsavedEngineChanges = remember(
        draft,
        settingsState.cliSettings,
        draftAutoApprove,
        uiState.autoApprove,
        draftProxy,
        uiState.proxyUrl,
        draftApiKey,
        uiState.apiKey
    ) {
        draft != settingsState.cliSettings ||
            draftAutoApprove != uiState.autoApprove ||
            draftProxy.trim() != uiState.proxyUrl.trim() ||
            draftApiKey.trim() != uiState.apiKey.trim()
    }
    val isSaveBusy = settingsState.isSavingAndRestarting ||
        uiState.connectionState == ConnectionState.CONNECTING
    var showUnsavedDialog by remember { mutableStateOf(false) }
    val requestBack = {
        if (hasUnsavedEngineChanges && !settingsState.isSavingAndRestarting) {
            showUnsavedDialog = true
        } else {
            onBack()
        }
    }

    BackHandler { requestBack() }

    var showRawJsonDialog by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var devicePermRefreshTick by remember { mutableIntStateOf(0) }

    val density = LocalDensity.current
    val settingsBackdropLayer = rememberGraphicsLayer()
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val headerHeightDp = if (headerHeightPx > 0) with(density) { headerHeightPx.toDp() } else (statusTopDp + 96.dp)
    val headerBlurPx = with(density) { 18.dp.toPx() }
    val headerBlurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(headerBlurPx) {
            PlatformRenderEffect.createBlurEffect(headerBlurPx, headerBlurPx, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        }
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        val sessionModelChoices = remember(uiState.configOptions) {
            uiState.configOptions.firstOrNull {
                it.category == "model" || it.id.contains("model", ignoreCase = true)
            }?.choices.orEmpty()
        }
        CompositionLocalProvider(
            LocalSettingsTopPadding provides (headerHeightDp + 10.dp),
            LocalSettingsBottomPadding provides (navBottomDp + 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        settingsBackdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(settingsBackdropLayer)
                    }
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(AgyMotion.AppleTabOffsetSpring) { it * dir / 3 } +
                            scaleIn(initialScale = 0.97f, animationSpec = AgyMotion.AppleTabScaleSpring) +
                            fadeIn(tween(160))) togetherWith
                            (slideOutHorizontally(AgyMotion.AppleTabOffsetSpring) { -it * dir / 5 } +
                                fadeOut(tween(120))) using SizeTransform(clip = false)
                    },
                    label = "settingsTabTransition"
                ) { tab ->
                    when (tab) {
                        0 -> GeneralTab(
                            draft = draft,
                            onDraftChange = { draft = it },
                            proxyUrl = draftProxy,
                            onProxyChange = { draftProxy = it },
                            apiKey = draftApiKey,
                            onApiKeyChange = { draftApiKey = it },
                            savedApiKeys = uiState.savedApiKeys,
                            onAddApiKey = onAddApiKey,
                            onDeleteApiKey = onDeleteApiKey,
                            openApiKeyTrigger = pendingOpenApiKey,
                            onConsumeOpenApiKey = { pendingOpenApiKey = false },
                            themeMode = draftTheme,
                            onThemeChange = {
                                draftTheme = it
                                onThemeChangeImmediate(it)
                        },
                        currentLanguage = appLanguage,
                        onAppLanguageChange = onAppLanguageChange,
                        useDynamicColor = uiState.useDynamicColor,
                        onToggleDynamicColor = onToggleDynamicColor,
                        alwaysShowSuperIsland = uiState.alwaysShowSuperIsland,
                        onToggleAlwaysShowSuperIsland = onToggleAlwaysShowSuperIsland,
                        alwaysShowFloatingCapsule = uiState.alwaysShowFloatingCapsule,
                        onToggleAlwaysShowFloatingCapsule = onToggleAlwaysShowFloatingCapsule,
                        fastControlUseDirectApi = uiState.fastControlUseDirectApi,
                        onToggleFastControlUseDirectApi = onToggleFastControlUseDirectApi,
                        showControlPointer = uiState.showControlPointer,
                        onToggleShowControlPointer = onToggleShowControlPointer,
                        preferBackgroundVd = uiState.preferBackgroundVd,
                        onTogglePreferBackgroundVd = onTogglePreferBackgroundVd,
                        fastControlModel = uiState.fastControlModel,
                        onFastControlModelChange = onFastControlModelChange,
                        fastControlDirectApiModel = uiState.fastControlDirectApiModel,
                        onFastControlDirectApiModelChange = onFastControlDirectApiModelChange,
                        liveVoiceFullDuplex = uiState.liveVoiceFullDuplex,
                        onToggleLiveVoiceFullDuplex = onToggleLiveVoiceFullDuplex,
                        liveVoiceSpeaker = uiState.liveVoiceSpeaker,
                        onLiveVoiceSpeakerChange = onLiveVoiceSpeakerChange,
                        liveVoicePrewarm = uiState.liveVoicePrewarm,
                        onToggleLiveVoicePrewarm = onToggleLiveVoicePrewarm,
                        onTestFastControlLatency = onTestFastControlLatency,
                        capsuleAnchorVersion = uiState.capsuleAnchorVersion,
                        onOpenCapsulePositionCalibrator = onOpenCapsulePositionCalibrator,
                        showContextIndicator = uiState.showContextIndicator,
                        onToggleShowContextIndicator = onToggleShowContextIndicator,
                        autoExpandThinking = uiState.autoExpandThinking,
                        onToggleAutoExpandThinking = onToggleAutoExpandThinking,
                        isRootMode = uiState.mode == ExecutionMode.ROOT,
                        overlayConflictMode = uiState.overlayConflictMode,
                        onOverlayConflictModeChange = onOverlayConflictModeChange,
                        voiceTriggerMode = uiState.voiceTriggerMode,
                        onVoiceTriggerModeChange = onVoiceTriggerModeChange,
                        lightPalette = uiState.lightPalette,
                        darkPalette = uiState.darkPalette,
                        onLightPaletteChange = onLightPaletteChange,
                        onDarkPaletteChange = onDarkPaletteChange,
                        particleConfig = uiState.particleConfig,
                        onParticleConfigChange = onParticleConfigChange,
                        models = settingsState.availableModels,
                        sessionModelChoices = sessionModelChoices,
                        onFetchModels = onFetchModels,
                        onScanGeminiModels = { key, base, proxy, cb -> onScanGeminiModels(key, base, proxy, cb) }
                    )
                    1 -> PermissionsTab(
                        draft = draft,
                        onDraftChange = { draft = it },
                        autoApprove = draftAutoApprove,
                        onAutoApproveChange = { draftAutoApprove = it },
                        refreshTick = devicePermRefreshTick
                    )
                    2 -> PluginsTab(
                        plugins = settingsState.plugins,
                        installingPluginId = settingsState.installingPluginId,
                        onRefresh = onRefreshPlugins,
                        onToggle = onTogglePlugin,
                        onInstall = onInstallPlugin,
                        onUninstall = onUninstallPlugin,
                        onImport = onImportPlugins,
                        onValidate = onValidatePlugin
                    )
                    3 -> McpTab(
                        servers = settingsState.mcpServers,
                        onRefresh = onRefreshMcp,
                        onAdd = onAddMcp,
                        onToggle = onToggleMcp,
                        onRemove = onRemoveMcp
                    )
                    4 -> SshSettingsTab()
                    5 -> SkillsAndRulesTab(
                        globalRules = settingsState.globalRules,
                        hooksJson = settingsState.hooksJson,
                        skills = settingsState.skills,
                        agents = settingsState.availableAgents,
                        defaultAgent = draftAgent,
                        onSelectDefaultAgent = {
                            draftAgent = it
                            onSaveGeneralAndSecurity(draft, draftAutoApprove, draftProxy, draftApiKey, draftTheme, it)
                        },
                        onFetchAgents = onFetchAgents,
                        onSaveGlobalRules = onSaveGlobalRules,
                        onSaveHooksJson = onSaveHooksJson,
                        onRefreshSkills = onRefreshSkills,
                        onToggleSkill = onToggleSkill,
                        onSaveSkill = onSaveSkill,
                        onDeleteSkill = onDeleteSkill
                    )
                    6 -> AccountAndLogsTab(
                        mode = uiState.mode,
                        appUpdate = uiState.appUpdate,
                        cliUpdate = uiState.cliUpdate,
                        accountProfile = uiState.accountProfile,
                        quotaSummary = uiState.quotaSummary,
                        savedAccounts = uiState.savedAccounts,
                        activeAccountId = uiState.activeAccountId,
                        isAddingAccount = uiState.isAddingAccount,
                        openGcpTrigger = pendingOpenGcp,
                        onConsumeOpenGcp = { pendingOpenGcp = false },
                        gcpProject = uiState.gcpProject,
                        gcpLocation = uiState.gcpLocation,
                        logs = logs,
                        onRefreshAccountQuota = onRefreshAccountQuota,
                        onCopyDiagnostics = onCopyDiagnostics,
                        onOpenIssues = onOpenIssues,
                        onMeasureStorage = onMeasureStorage,
                        onClearStorage = onClearStorage,
                        onOpenCliUpdate = onOpenCliUpdate,
                        onLoginOAuth = onLoginOAuth,
                        onAddGoogleAccount = onAddGoogleAccount,
                        onCancelAddAccount = onCancelAddAccount,
                        onSwitchAccount = onSwitchAccount,
                        onDeleteAccount = onDeleteAccount,
                        onLogout = onLogout,
                        onSaveGcpConfig = onSaveGcpConfig,
                        onLoadChangelog = onLoadChangelog,
                        onRestartEngine = onRestartEngine,
                        onStopEngine = onStopEngine,
                        onEditRawJson = { isConfig ->
                            onLoadRawJson(isConfig) { raw -> showRawJsonDialog = isConfig to raw }
                        }
                    )
                    7 -> TutorialTab()
                }
            }
        }
        }

        // Floating frosted-glass top header with minimal typography tabs + spring sliding bar
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { headerHeightPx = it.height }
        ) {
            if (headerBlurEffect != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            renderEffect = headerBlurEffect
                            clip = true
                        }
                        .drawBehind {
                            drawLayer(settingsBackdropLayer)
                        }
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        c.bg.copy(
                            alpha = if (headerBlurEffect != null) {
                                if (c.isDark) 0.78f else 0.84f
                            } else {
                                0.96f
                            }
                        )
                    )
            )
            Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val backInteraction = remember { MutableInteractionSource() }
                        val iconPillBg = if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
                        val iconPillBorder = if (c.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(iconPillBg)
                                .border(0.5.dp, iconPillBorder, CircleShape)
                                .applePressScale(backInteraction, pressedScale = 0.88f)
                                .clickable(
                                    interactionSource = backInteraction,
                                    indication = null,
                                    onClick = requestBack
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = trUi("返回", "Back"), tint = c.textPrimary, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            trUi("设置", "Settings"),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = c.textPrimary
                        )
                        val isRoot = uiState.mode == ExecutionMode.ROOT
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(c.accent.copy(alpha = 0.14f))
                                .border(0.5.dp, c.accent.copy(alpha = 0.26f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isRoot) "ROOT" else trUi("普通", "Standard"),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.accent
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val refreshInteraction = remember { MutableInteractionSource() }
                        var refreshSpinTrigger by remember { mutableIntStateOf(0) }
                        val refreshAngle = remember { Animatable(0f) }
                        LaunchedEffect(settingsState.isLoading, refreshSpinTrigger) {
                            if (settingsState.isLoading || refreshSpinTrigger > 0) {
                                do {
                                    refreshAngle.snapTo(refreshAngle.value % 360f)
                                    val target = 360f
                                    val remainingFraction = ((target - refreshAngle.value) / 360f).coerceIn(0.15f, 1f)
                                    val easing = if (settingsState.isLoading) LinearEasing else FastOutSlowInEasing
                                    val dur = ((if (settingsState.isLoading) 650 else 560) * remainingFraction).toInt().coerceAtLeast(180)
                                    refreshAngle.animateTo(
                                        targetValue = target,
                                        animationSpec = tween(durationMillis = dur, easing = easing)
                                    )
                                    refreshAngle.snapTo(0f)
                                } while (settingsState.isLoading)
                                refreshSpinTrigger = 0
                            }
                        }
                        val iconPillBg = if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
                        val iconPillBorder = if (c.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(iconPillBg)
                                .border(0.5.dp, iconPillBorder, CircleShape)
                                .applePressScale(refreshInteraction, pressedScale = 0.88f)
                                .clickable(
                                    interactionSource = refreshInteraction,
                                    indication = null
                                ) {
                                    refreshSpinTrigger++
                                    devicePermRefreshTick++
                                    onRefreshAll()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = trUi("刷新", "Refresh"),
                                tint = c.textSecondary,
                                modifier = Modifier
                                    .size(17.dp)
                                    .graphicsLayer { rotationZ = refreshAngle.value }
                            )
                        }
                        AnimatedVisibility(
                            visible = hasUnsavedEngineChanges || isSaveBusy,
                            enter = fadeIn(tween(160)) + scaleIn(AgyMotion.SpringSnappy, initialScale = 0.82f) + expandHorizontally(AgyMotion.AppleExpandSizeSpring),
                            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.86f) + shrinkHorizontally(AgyMotion.AppleExpandSizeSpring)
                        ) {
                            val saveEnabled = hasUnsavedEngineChanges && !isSaveBusy
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isSaveBusy) c.accent.copy(alpha = 0.72f) else c.accent)
                                    .appleSpringPress(pressedScale = 0.92f, enabled = saveEnabled) {
                                        onSaveGeneralAndSecurity(draft, draftAutoApprove, draftProxy, draftApiKey, draftTheme, draftAgent)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isSaveBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(11.dp),
                                        strokeWidth = 1.6.dp,
                                        color = c.onAccent
                                    )
                                    Text(trUi("重启中", "Restarting"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.onAccent, maxLines = 1)
                                } else {
                                    Text(trUi("保存并重启", "Save & Restart"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.onAccent, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Minimal typography tab strip with spring sliding indicator + horizontal edge fade
                val tabScrollState = rememberScrollState()
                val tabBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
                var stripViewportWidthPx by remember { mutableIntStateOf(0) }
                val activeBounds = tabBounds[selectedTab]
                LaunchedEffect(selectedTab, activeBounds, stripViewportWidthPx) {
                    val b = activeBounds ?: return@LaunchedEffect
                    if (stripViewportWidthPx <= 0) return@LaunchedEffect
                    val target = (b.first + b.second * 0.5f - stripViewportWidthPx * 0.5f).roundToInt()
                        .coerceIn(0, tabScrollState.maxValue)
                    tabScrollState.animateScrollTo(target, tween(280, easing = FastOutSlowInEasing))
                }
                val barInsetPx = with(density) { 10.dp.toPx() }
                val targetIndX = activeBounds?.let { it.first + barInsetPx } ?: 0f
                val targetIndW = activeBounds?.let { (it.second - barInsetPx * 2f).coerceAtLeast(with(density) { 14.dp.toPx() }) } ?: 0f
                val indX by animateFloatAsState(
                    targetValue = targetIndX,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 380f),
                    label = "settingsTabIndX"
                )
                val indW by animateFloatAsState(
                    targetValue = targetIndW,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 380f),
                    label = "settingsTabIndW"
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { stripViewportWidthPx = it.width }
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val fadePx = 22.dp.toPx()
                            val showLeft = tabScrollState.value > 2
                            val showRight = tabScrollState.value < tabScrollState.maxValue - 2
                            if (showLeft && size.width > fadePx) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Transparent, Color.Black),
                                        startX = 0f,
                                        endX = fadePx
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                            if (showRight && size.width > fadePx) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black, Color.Transparent),
                                        startX = size.width - fadePx,
                                        endX = size.width
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(tabScrollState)
                            .padding(horizontal = 12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEachIndexed { idx, title ->
                                val active = selectedTab == idx
                                val textColor by animateColorAsState(
                                    targetValue = if (active) c.textPrimary else c.textMuted,
                                    animationSpec = tween(180),
                                    label = "settingsTabTextColor"
                                )
                                Box(
                                    modifier = Modifier
                                        .onGloballyPositioned { coords ->
                                            tabBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                                        }
                                        .clip(RoundedCornerShape(10.dp))
                                        .appleSpringPress(pressedScale = 0.94f) { selectedTab = idx }
                                        .padding(horizontal = 11.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = textColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        if (indW > 1f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .offset { IntOffset(indX.roundToInt(), 0) }
                                    .width(with(density) { indW.toDp() })
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.textPrimary)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = hasUnsavedEngineChanges && !isSaveBusy,
                    enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(140)),
                    exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(100))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.accent.copy(alpha = 0.12f))
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = c.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = trUi("有待生效的引擎配置，点右上角「保存并重启」后生效", "Pending engine changes — tap Save & Restart to apply"),
                            fontSize = 11.5.sp,
                            color = c.textPrimary
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = if (c.isDark) Color.White.copy(alpha = 0.08f) else c.border.copy(alpha = 0.65f)
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }

    showRawJsonDialog?.let { (isConfig, initialText) ->
        var text by remember(initialText) { mutableStateOf(initialText) }
        AgyCompactDialog(
            onDismissRequest = { showRawJsonDialog = null },
            title = if (isConfig) "config.json" else "settings.json",
            maxWidth = 360.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { showRawJsonDialog = null },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("保存", "Save"),
                    onClick = {
                        onSaveRawJson(isConfig, text)
                        showRawJsonDialog = null
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyCompactMultilineField(
                value = text,
                onValueChange = { text = it },
                monospace = true,
                minHeight = 200.dp,
                maxHeight = 320.dp
            )
        }
    }

    if (showUnsavedDialog) {
        AgyCompactDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = trUi("有未生效的配置", "Unsaved Changes"),
            maxWidth = 304.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("放弃", "Discard"),
                    onClick = {
                        showUnsavedDialog = false
                        onBack()
                    },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("保存并重启", "Save & Restart"),
                    onClick = {
                        showUnsavedDialog = false
                        onSaveGeneralAndSecurity(draft, draftAutoApprove, draftProxy, draftApiKey, draftTheme, draftAgent)
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            Text(
                trUi("模型、编排器、权限或代理改动需重启引擎才能生效。", "Engine changes require a restart to take effect."),
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.textSecondary
            )
        }
    }
}

// --- Google Pixel Settings Material 3 Grouped Primitives ---

@Composable
private fun GroupHeader(title: String) {
    val c = agyColors()
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        color = c.textMuted,
        modifier = Modifier.padding(start = 12.dp, bottom = 7.dp)
    )
}

@Composable
private fun GroupedCard(content: @Composable ColumnScope.() -> Unit) {
    val c = agyColors()
    val cardShape = RoundedCornerShape(20.dp)
    val cardBg = if (c.isDark) c.surfaceElevated.copy(alpha = 0.84f) else c.surface
    val cardBorder = if (c.isDark) Color.White.copy(alpha = 0.08f) else c.border.copy(alpha = 0.72f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(0.6.dp, cardBorder, cardShape),
        content = content
    )
}

@Composable
private fun SettingValueRow(
    title: String,
    subtitle: String? = null,
    valueText: String = "",
    danger: Boolean = false,
    chevronRotationDeg: Float = 0f,
    onClick: () -> Unit
) {
    val c = agyColors()
    val rot by animateFloatAsState(
        targetValue = chevronRotationDeg,
        animationSpec = AgyMotion.AppleChevronSpring,
        label = "settingRowChevron"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                color = if (danger) c.red else c.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = c.textMuted,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (valueText.isNotBlank()) {
                AnimatedContent(
                    targetState = valueText,
                    transitionSpec = {
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = AgyMotion.SpringSnappy)) togetherWith
                            fadeOut(tween(100))
                    },
                    label = "settingValueText"
                ) { txt ->
                    Text(
                        text = txt,
                        fontSize = 13.sp,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 172.dp)
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.textMuted.copy(alpha = 0.65f),
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = rot }
            )
        }
    }
}

@Composable
private fun CompactSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = agyColors()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val trackW = 44.dp
    val trackH = 25.dp
    val thumbH = 19.dp
    val pad = 3.dp
    val thumbW by animateDpAsState(
        targetValue = if (isPressed) 23.dp else thumbH,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 520f),
        label = "compactSwitchThumbW"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.accent else if (c.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.14f),
        animationSpec = tween(180),
        label = "compactSwitchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) (trackW - pad - thumbW) else pad,
        animationSpec = AgyMotion.AppleSegmentSpring,
        label = "compactSwitchThumbOffset"
    )
    Box(
        modifier = Modifier
            .width(trackW)
            .height(trackH)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(thumbW)
                .height(thumbH)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White)
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = agyColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 11.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.5.sp, color = c.textPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = c.textMuted,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        CompactSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun Hairline() {
    val c = agyColors()
    HorizontalDivider(
        thickness = 0.5.dp,
        color = if (c.isDark) Color.White.copy(alpha = 0.065f) else c.border.copy(alpha = 0.55f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun OverlayFocusNoteRow() {
    val c = agyColors()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 9.5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(trUi("浮窗焦点说明", "Overlay Focus Notes"), fontSize = 13.5.sp, color = c.textPrimary)
        Text(
            text = trUi(
                "不会丢：开关、拖动、折叠浮窗，展开 +，语音直发，只切到输入栏，停止任务，Root 穿透操作。",
                "Keeps focus: toggling, dragging, collapsing overlay, opening +, direct voice send, switching to input bar, stopping tasks, Root pass-through."
            ),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = c.textMuted
        )
        Text(
            text = trUi(
                "会丢：点进输入框打字（发送、点外侧、返回或切回语音后恢复）；从 + 选图片、视频或文件；首次申请录音权限；双击顶部回主界面。",
                "Takes focus: typing in the input box (restores after send, outside tap, back, or returning to voice); picking media/files via +; first mic permission prompt; returning to the main app."
            ),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = c.textMuted
        )
    }
}

@Composable
private fun OptionPickerDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var pendingSelected by remember(selected) { mutableStateOf(selected) }
    AgyCompactDialog(
        onDismissRequest = onDismiss,
        title = title,
        maxWidth = 312.dp,
        footer = {
            AgyCompactButton(
                text = trUi("关闭", "Close"),
                onClick = onDismiss,
                style = AgyCompactButtonStyle.Text
            )
        }
    ) {
        AgyPickerWell {
            options.forEach { (valId, label) ->
                val isSel = valId == pendingSelected
                AgyPickerOptionRow(
                    selected = isSel,
                    title = label,
                    onClick = {
                        if (pendingSelected != valId) {
                            pendingSelected = valId
                            onSelect(valId)
                            scope.launch {
                                delay(160L)
                                onDismiss()
                            }
                        } else {
                            onDismiss()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    initial: String,
    label: String,
    placeholder: String = "",
    isPassword: Boolean = false,
    isNumber: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AgyCompactDialog(
        onDismissRequest = onDismiss,
        title = title,
        maxWidth = 320.dp,
        footer = {
            AgyCompactButton(
                text = trUi("取消", "Cancel"),
                onClick = onDismiss,
                style = AgyCompactButtonStyle.Text
            )
            Spacer(Modifier.width(4.dp))
            AgyCompactButton(
                text = trUi("确定", "OK"),
                onClick = {
                    onConfirm(text)
                    onDismiss()
                },
                style = AgyCompactButtonStyle.Primary
            )
        }
    ) {
        AgyCompactTextField(
            value = text,
            onValueChange = { text = it },
            label = label,
            placeholder = placeholder,
            isPassword = isPassword,
            isNumber = isNumber
        )
    }
}

@Composable
private fun GhostActionPill(text: String, onClick: () -> Unit) {
    val c = agyColors()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(c.accent.copy(alpha = 0.14f))
            .border(0.5.dp, c.accent.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
            .appleSpringPress(pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        AnimatedEllipsisText(text = text, fontSize = 12.sp, color = c.accent, fontWeight = FontWeight.Medium)
    }
}

// --- Tab 0: 常规 ---

@Composable
private fun GeneralTab(
    draft: CliSettingsModel,
    onDraftChange: (CliSettingsModel) -> Unit,
    proxyUrl: String,
    onProxyChange: (String) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    savedApiKeys: List<SavedApiKeyEntry>,
    onAddApiKey: (name: String, key: String) -> Unit,
    onDeleteApiKey: (id: String) -> Unit,
    openApiKeyTrigger: Boolean,
    onConsumeOpenApiKey: () -> Unit,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    currentLanguage: AppLanguage,
    onAppLanguageChange: (AppLanguage) -> Unit,
    useDynamicColor: Boolean,
    onToggleDynamicColor: (Boolean) -> Unit,
    alwaysShowSuperIsland: Boolean,
    onToggleAlwaysShowSuperIsland: (Boolean) -> Unit,
    alwaysShowFloatingCapsule: Boolean,
    onToggleAlwaysShowFloatingCapsule: (Boolean) -> Unit,
    fastControlUseDirectApi: Boolean,
    onToggleFastControlUseDirectApi: (Boolean) -> Unit,
    showControlPointer: Boolean,
    onToggleShowControlPointer: (Boolean) -> Unit,
    preferBackgroundVd: Boolean,
    onTogglePreferBackgroundVd: (Boolean) -> Unit,
    fastControlModel: String,
    onFastControlModelChange: (String) -> Unit,
    fastControlDirectApiModel: String,
    onFastControlDirectApiModelChange: (String) -> Unit,
    liveVoiceFullDuplex: Boolean,
    onToggleLiveVoiceFullDuplex: (Boolean) -> Unit,
    liveVoiceSpeaker: String,
    onLiveVoiceSpeakerChange: (String) -> Unit,
    liveVoicePrewarm: Boolean,
    onToggleLiveVoicePrewarm: (Boolean) -> Unit,
    onTestFastControlLatency: (String, Boolean, String, (FastPhoneExecutor.LatencyTestResult) -> Unit) -> Unit,
    capsuleAnchorVersion: Int,
    onOpenCapsulePositionCalibrator: () -> Unit,
    showContextIndicator: Boolean,
    onToggleShowContextIndicator: (Boolean) -> Unit,
    autoExpandThinking: Boolean,
    onToggleAutoExpandThinking: (Boolean) -> Unit,
    isRootMode: Boolean,
    overlayConflictMode: OverlayConflictMode,
    onOverlayConflictModeChange: (OverlayConflictMode) -> Unit,
    voiceTriggerMode: VoiceTriggerMode,
    onVoiceTriggerModeChange: (VoiceTriggerMode) -> Unit,
    lightPalette: ModeColorPalette,
    darkPalette: ModeColorPalette,
    onLightPaletteChange: (ModeColorPalette) -> Unit,
    onDarkPaletteChange: (ModeColorPalette) -> Unit,
    particleConfig: ParticleBackgroundConfig,
    onParticleConfigChange: (ParticleBackgroundConfig) -> Unit,
    models: List<ModelOption>,
    sessionModelChoices: List<ConfigChoice>,
    onFetchModels: () -> Unit,
    onScanGeminiModels: (apiKey: String, baseUrl: String, proxyUrl: String, onResult: (Result<List<ScannedGeminiModel>>) -> Unit) -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    val isDarkEffective = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    var activePicker by remember { mutableStateOf<String?>(null) }
    var editingPaletteDark by remember { mutableStateOf<Boolean?>(null) }
    var showParticleEditor by remember { mutableStateOf(false) }
    var showModelModal by remember { mutableStateOf(false) }
    var editingOrchRole by remember { mutableStateOf<String?>(null) }
    var showFastControlModelModal by remember { mutableStateOf(false) }
    var showLiveVoiceSpeakerModal by remember { mutableStateOf(false) }
    var showCustomModelsModal by remember { mutableStateOf(false) }
    var showAddCustomModel by remember { mutableStateOf(false) }

    LaunchedEffect(openApiKeyTrigger) {
        if (openApiKeyTrigger) {
            activePicker = "apiKey"
            onConsumeOpenApiKey()
        }
    }

    val activeApiKeyLabel = remember(apiKey, savedApiKeys, isEn) {
        val clean = apiKey.trim()
        when {
            clean.isEmpty() -> if (isEn) "Not Set" else "未设置"
            else -> savedApiKeys.firstOrNull { it.key == clean }?.name
                ?: if (isEn) "Configured" else "已配置"
        }
    }

    val modeLabels = mapOf(
        "auto" to trUi("默认询问", "Ask by Default"),
        "accept-edits" to trUi("自动改文件", "Auto-Edit Files"),
        "" to trUi("默认询问", "Ask by Default"),
        "default" to trUi("默认询问", "Ask by Default"),
        "plan" to trUi("仅规划", "Plan Only")
    )
    val reviewLabels = mapOf(
        "asks-for-review" to trUi("总是确认", "Always Ask"),
        "agent-decides" to trUi("智能判断", "Agent Decides"),
        "always-proceed" to trUi("自动放行", "Always Proceed")
    )
    val modelDisplayText = remember(draft.model, models, sessionModelChoices, isEn) {
        val raw = draft.model.trim()
        if (raw.isEmpty()) {
            AppI18n.tr("账号默认", "Account Default")
        } else {
            val fams = OrchestratorModelCatalog.familiesForDefaultModel(models, sessionModelChoices)
            val (base, eff) = OrchestratorModelCatalog.resolveModelSelection(raw, fams)
            val fam = fams.firstOrNull { it.baseId.equals(base, ignoreCase = true) }
            val resolvedId = if (fam != null && eff.isNotEmpty()) "${fam.baseId}-$eff" else (fam?.baseId ?: raw)
            OrchestratorModelCatalog.formatModelWithEffort(
                resolvedId,
                AppI18n.tr("账号默认", "Account Default"),
                availableModels = models
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = LocalSettingsTopPadding.current,
                bottom = LocalSettingsBottomPadding.current
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column {
            GroupHeader(trUi("模型与接口", "Models & API"))
            GroupedCard {
                SettingValueRow(
                    title = trUi("默认模型", "Default Model"),
                    valueText = modelDisplayText,
                    onClick = { showModelModal = true }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("模型提供方", "Model Provider"),
                    valueText = if (draft.modelProvider == "gemini") trUi("直连 Gemini API", "Direct Gemini API") else trUi("Google 账号", "Google Account"),
                    onClick = { activePicker = "provider" }
                )
                Hairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activePicker = "apiKey" }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Gemini API Key",
                        fontSize = 14.5.sp,
                        color = c.textPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val isConfigured = apiKey.trim().isNotEmpty()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isConfigured) c.accent.copy(alpha = 0.14f) else c.surfaceSubtle)
                                .border(
                                    0.6.dp,
                                    if (isConfigured) c.accent.copy(alpha = 0.28f) else c.border,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { activePicker = "apiKey" }
                                .padding(horizontal = 10.dp, vertical = 3.5.dp)
                        ) {
                            Text(
                                text = activeApiKeyLabel,
                                fontSize = 11.5.sp,
                                fontWeight = if (isConfigured) FontWeight.Medium else FontWeight.Normal,
                                color = if (isConfigured) c.accent else c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = c.textMuted.copy(alpha = 0.65f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Hairline()
                SettingToggleRow(
                    title = trUi("控机 API", "Control API"),
                    subtitle = trUi("使用 Gemini API Key 直连；关闭时复用当前账号", "Use Gemini API Key directly; reuses current account when off"),
                    checked = fastControlUseDirectApi,
                    onCheckedChange = onToggleFastControlUseDirectApi
                )
                Hairline()
                SettingValueRow(
                    title = trUi("控机模型", "Control Model"),
                    subtitle = trUi("留空自动选择轻量模型", "Auto-selects a lightweight model when blank"),
                    valueText = OrchestratorModelCatalog.formatModelWithEffort(fastControlModel, trUi("自动", "Auto"), availableModels = models),
                    onClick = { showFastControlModelModal = true }
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("全双工打断", "Full-Duplex Interrupt"),
                    subtitle = trUi("开启后可在回复中途直接开口打断", "Interrupt AI mid-reply by speaking"),
                    checked = liveVoiceFullDuplex,
                    onCheckedChange = onToggleLiveVoiceFullDuplex
                )
                Hairline()
                SettingValueRow(
                    title = trUi("实时语音音色", "Live Voice Speaker"),
                    subtitle = trUi("切换内置语音音色，下次通话生效", "Select built-in voice; applies on next call"),
                    valueText = liveVoiceSpeaker.ifBlank { "Fola" },
                    onClick = { showLiveVoiceSpeakerModal = true }
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("实时语音预热", "Prewarm Live Voice"),
                    subtitle = trUi("常驻空闲语音进程，点开约 1~2 秒直连（约占 200MB 内存）", "Keep an idle voice process ready for ~1-2s connect"),
                    checked = liveVoicePrewarm,
                    onCheckedChange = onToggleLiveVoicePrewarm
                )
                if (fastControlUseDirectApi) {
                    Hairline()
                    var directModelInput by remember(fastControlDirectApiModel) { mutableStateOf(fastControlDirectApiModel) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = trUi("API 模型", "API Model"),
                                fontSize = 12.5.sp,
                                color = c.textPrimary
                            )
                            Text(
                                text = trUi("留空默认 gemini-2.5-flash", "Blank defaults to gemini-2.5-flash"),
                                fontSize = 11.sp,
                                color = c.textMuted
                            )
                        }
                        OutlinedTextField(
                            value = directModelInput,
                            onValueChange = {
                                directModelInput = it
                                onFastControlDirectApiModelChange(it)
                            },
                            placeholder = { Text("gemini-2.5-flash", fontSize = 12.sp, color = c.textMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, color = c.textPrimary),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = c.surfaceSubtle,
                                unfocusedContainerColor = c.surfaceSubtle,
                                focusedBorderColor = c.accent.copy(alpha = 0.6f),
                                unfocusedBorderColor = c.border,
                                focusedTextColor = c.textPrimary,
                                unfocusedTextColor = c.textPrimary
                            ),
                            modifier = Modifier.width(168.dp)
                        )
                    }
                }
                Hairline()
                SettingValueRow(
                    title = trUi("自定义模型", "Custom Models"),
                    valueText = trUi("${draft.customModels.size} 个", "${draft.customModels.size}"),
                    onClick = { showCustomModelsModal = true }
                )
            }
        }

        Column {
            GroupHeader(trUi("编排器设置", "Orchestrator"))
            Text(
                text = trUi("搭配更强的编排模型与更快的执行模型；留空则使用官方默认", "Pair a stronger planner model with a faster executor; leave blank for defaults"),
                fontSize = 11.5.sp,
                color = c.textMuted,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
            )
            GroupedCard {
                SettingValueRow(
                    title = trUi("编排模型", "Planner Model"),
                    subtitle = trUi("负责规划工作、作出设计决策并审查结果", "Plans work, makes design decisions, and reviews results"),
                    valueText = OrchestratorModelCatalog.formatModelWithEffort(draft.orchestratorPlanner, trUi("默认 · Neon High", "Default · Neon High"), availableModels = models),
                    onClick = { editingOrchRole = "planner" }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("执行模型", "Executor Model"),
                    subtitle = trUi("按计划执行搜索、编辑、构建和测试", "Executes search, edits, builds, and tests per plan"),
                    valueText = OrchestratorModelCatalog.formatModelWithEffort(draft.orchestratorExecutor, trUi("默认 · Helium Medium", "Default · Helium Medium"), availableModels = models),
                    onClick = { editingOrchRole = "executor" }
                )
            }
        }

        Column {
            GroupHeader(trUi("交互与执行策略", "Interaction & Execution"))
            GroupedCard {
                SettingValueRow(
                    title = trUi("默认执行模式", "Default Mode"),
                    valueText = modeLabels[draft.agentMode] ?: trUi("默认询问", "Ask by Default"),
                    onClick = { activePicker = "agentMode" }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("产物审查策略", "Artifact Review"),
                    valueText = reviewLabels[draft.artifactReviewPolicy] ?: draft.artifactReviewPolicy,
                    onClick = { activePicker = "review" }
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("配额耗尽后使用 AI Credits", "Use AI Credits After Quota"),
                    checked = draft.useG1Credits,
                    onCheckedChange = { onDraftChange(draft.copy(useG1Credits = it)) }
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("常驻超级岛", "Always Show Super Island"),
                    subtitle = trUi("切出本应用后始终显示超级岛，方便随时点击呼出浮窗", "Keep Super Island visible outside the app to reopen the overlay anytime"),
                    checked = alwaysShowSuperIsland,
                    onCheckedChange = onToggleAlwaysShowSuperIsland
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("常驻悬浮小胶囊", "Always-On Floating Capsule"),
                    subtitle = trUi("切出应用时自动以小胶囊常驻屏幕，适合无超级岛或非小米设备（需开启无障碍）", "Auto-show compact capsule outside the app; great for non-Super-Island devices (requires Accessibility)"),
                    checked = alwaysShowFloatingCapsule,
                    onCheckedChange = onToggleAlwaysShowFloatingCapsule
                )
                Hairline()
                val anchorCtx = LocalContext.current
                val anchorCfg = androidx.compose.ui.platform.LocalConfiguration.current
                val anchorIsLand = anchorCfg.screenWidthDp > anchorCfg.screenHeightDp
                val anchorDensity = anchorCtx.resources.displayMetrics.density
                val anchorSummary = remember(capsuleAnchorVersion, anchorIsLand, isEn) {
                    val anchor = AppPrefs(anchorCtx).getCapsuleAnchor(anchorIsLand)
                    if (!anchor.isCustom) {
                        if (isEn) "Default Centered" else "默认居中"
                    } else {
                        val topDp = (anchor.yPx / anchorDensity).roundToInt().coerceAtLeast(0)
                        if (anchor.centerAligned) {
                            if (isEn) "Centered · ${topDp}dp" else "居中 · 距顶 ${topDp}dp"
                        } else {
                            val pct = (anchor.xFraction * 100f).roundToInt().coerceIn(0, 100)
                            if (isEn) "$pct% · ${topDp}dp" else "$pct% · 距顶 ${topDp}dp"
                        }
                    }
                }
                SettingValueRow(
                    title = trUi("自定义小胶囊位置", "Capsule Start Position"),
                    subtitle = trUi("在真实屏幕上拖动校准，横竖屏独立保存并支持中轴磁吸", "Calibrate on the live screen with center-axis snap; saved per orientation"),
                    valueText = anchorSummary,
                    onClick = onOpenCapsulePositionCalibrator
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("控机指针", "Control Pointer"),
                    subtitle = trUi("控机点击和滑动时显示鼠标指针动画，不增加操作耗时", "Show animated cursor feedback during taps and swipes"),
                    checked = showControlPointer,
                    onCheckedChange = onToggleShowControlPointer
                )
                if (isRootMode) {
                    Hairline()
                    SettingToggleRow(
                        title = trUi("优先后台虚拟屏", "Prefer Background Virtual Display"),
                        subtitle = trUi("ROOT 模式下默认在静音虚拟屏控机，不打断主屏；关闭时仅在明确要求后台时启用", "Default to a muted virtual display in ROOT mode; when off, only used when requested"),
                        checked = preferBackgroundVd,
                        onCheckedChange = onTogglePreferBackgroundVd
                    )
                }
                Hairline()
                SettingToggleRow(
                    title = trUi("显示上下文占用", "Show Context Meter"),
                    subtitle = trUi("在输入栏显示上下文百分比圆环，关闭后仍可用 /context 查看", "Show context usage ring in the input bar (/context still works when off)"),
                    checked = showContextIndicator,
                    onCheckedChange = onToggleShowContextIndicator
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("运行时自动展开思考链", "Auto-expand Thinking While Running"),
                    subtitle = trUi("开启后运行中自动展开思考链与步骤，关闭后保持折叠", "Expand thoughts and steps while running; keep collapsed when off"),
                    checked = autoExpandThinking,
                    onCheckedChange = onToggleAutoExpandThinking
                )
                Hairline()
                SettingValueRow(
                    title = trUi("浮窗语音触发方式", "Overlay Voice Trigger"),
                    subtitle = voiceTriggerMode.shortHint(isEn),
                    valueText = voiceTriggerMode.label(isEn),
                    onClick = { activePicker = "voiceTrigger" }
                )
                Hairline()
                OverlayFocusNoteRow()
            }
        }

        Column {
            GroupHeader(trUi("外观与网络", "Appearance & Network"))
            GroupedCard {
                SettingValueRow(
                    title = trUi("界面主题", "Theme"),
                    valueText = themeMode.label(isEn),
                    onClick = { activePicker = "theme" }
                )
                Hairline()
                SettingValueRow(
                    title = "语言 / Language",
                    valueText = currentLanguage.label(isEn),
                    onClick = { activePicker = "language" }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Hairline()
                    SettingToggleRow(
                        title = trUi("壁纸动态取色 (Material You)", "Dynamic Color (Material You)"),
                        subtitle = trUi("开启后跟随系统壁纸配色，关闭则使用自定义或默认配色", "Follow wallpaper colors; turn off to use custom or default palettes"),
                        checked = useDynamicColor,
                        onCheckedChange = onToggleDynamicColor
                    )
                }
                Hairline()
                ThemePaletteRow(
                    title = trUi("浅色模式配色", "Light Palette"),
                    label = themePaletteSummaryLabel(false, lightPalette, isEn),
                    paletteColors = resolveCustomAgyColors(false, lightPalette),
                    onClick = { editingPaletteDark = false }
                )
                Hairline()
                ThemePaletteRow(
                    title = trUi("深色模式配色", "Dark Palette"),
                    label = themePaletteSummaryLabel(true, darkPalette, isEn),
                    paletteColors = resolveCustomAgyColors(true, darkPalette),
                    onClick = { editingPaletteDark = true }
                )
                Hairline()
                ParticleConfigRow(
                    isDark = isDarkEffective,
                    config = particleConfig,
                    onClick = { showParticleEditor = true }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("固定设备名称", "Remote Hostname"),
                    valueText = draft.remoteHostname,
                    onClick = { activePicker = "hostname" }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("HTTP / HTTPS 代理", "HTTP / HTTPS Proxy"),
                    valueText = proxyUrl.ifBlank { trUi("未设置", "Not Set") },
                    onClick = { activePicker = "proxy" }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    when (activePicker) {
        "provider" -> OptionPickerDialog(
            title = trUi("模型提供方", "Model Provider"),
            options = listOf(
                "" to trUi("Google 账号（默认）", "Google Account (Default)"),
                "gemini" to trUi("直连 Gemini API", "Direct Gemini API")
            ),
            selected = draft.modelProvider,
            onSelect = { onDraftChange(draft.copy(modelProvider = it)) },
            onDismiss = { activePicker = null }
        )
        "agentMode" -> OptionPickerDialog(
            title = trUi("默认执行模式", "Default Mode"),
            options = listOf(
                "" to trUi("默认询问", "Ask by Default"),
                "accept-edits" to trUi("自动改文件", "Auto-Edit Files"),
                "plan" to trUi("仅规划", "Plan Only")
            ),
            selected = if (draft.agentMode == "auto") "" else draft.agentMode,
            onSelect = { onDraftChange(draft.copy(agentMode = it)) },
            onDismiss = { activePicker = null }
        )
        "review" -> OptionPickerDialog(
            title = trUi("产物审查策略", "Artifact Review"),
            options = listOf(
                "asks-for-review" to trUi("总是确认", "Always Ask"),
                "agent-decides" to trUi("智能判断", "Agent Decides"),
                "always-proceed" to trUi("自动放行", "Always Proceed")
            ),
            selected = draft.artifactReviewPolicy,
            onSelect = { onDraftChange(draft.copy(artifactReviewPolicy = it)) },
            onDismiss = { activePicker = null }
        )
        "theme" -> OptionPickerDialog(
            title = trUi("界面主题", "Theme"),
            options = ThemeMode.entries.map { it.name to it.label(isEn) },
            selected = themeMode.name,
            onSelect = { onThemeChange(ThemeMode.valueOf(it)) },
            onDismiss = { activePicker = null }
        )
        "language" -> OptionPickerDialog(
            title = "语言 / Language",
            options = AppLanguage.entries.map { it.name to it.label(isEn) },
            selected = currentLanguage.name,
            onSelect = { onAppLanguageChange(AppLanguage.valueOf(it)) },
            onDismiss = { activePicker = null }
        )
        "voiceTrigger" -> OptionPickerDialog(
            title = trUi("浮窗语音触发方式", "Overlay Voice Trigger"),
            options = listOf(
                VoiceTriggerMode.HOLD_TO_TALK.name to trUi(
                    "按住说话 · 松开发送，上滑取消",
                    "Hold to Talk · Release to send, slide up to cancel"
                ),
                VoiceTriggerMode.TAP_TO_TOGGLE.name to trUi(
                    "点击开始/发送 · 再点即发",
                    "Tap to Record · Tap again to send"
                )
            ),
            selected = voiceTriggerMode.name,
            onSelect = { onVoiceTriggerModeChange(VoiceTriggerMode.valueOf(it)) },
            onDismiss = { activePicker = null }
        )
        "apiKey" -> ApiKeyManagerDialog(
            activeKey = apiKey,
            entries = savedApiKeys,
            onSelectKey = { onApiKeyChange(it) },
            onAddKey = { name, key ->
                val clean = key.trim()
                if (clean.isNotEmpty()) {
                    onAddApiKey(name, clean)
                    onApiKeyChange(clean)
                }
            },
            onDeleteKey = { entry ->
                if (apiKey.trim() == entry.key) {
                    onApiKeyChange("")
                }
                onDeleteApiKey(entry.id)
            },
            onDismiss = { activePicker = null }
        )
        "hostname" -> TextInputDialog(
            title = trUi("固定设备名称", "Remote Hostname"),
            initial = draft.remoteHostname,
            label = "cliRemoteControlHostname",
            onConfirm = { v -> if (v.isNotBlank()) onDraftChange(draft.copy(remoteHostname = v.trim())) },
            onDismiss = { activePicker = null }
        )
        "proxy" -> TextInputDialog(
            title = trUi("HTTP / HTTPS 代理", "HTTP / HTTPS Proxy"),
            initial = proxyUrl,
            label = trUi("代理地址", "Proxy URL"),
            placeholder = "http://127.0.0.1:7890",
            onConfirm = onProxyChange,
            onDismiss = { activePicker = null }
        )
    }

    if (showModelModal) {
        val baseFamilies = remember(models, sessionModelChoices) {
            OrchestratorModelCatalog.familiesForDefaultModel(models, sessionModelChoices)
        }
        val (initBase, initEffort) = remember(draft.model, baseFamilies) {
            OrchestratorModelCatalog.resolveModelSelection(draft.model, baseFamilies)
        }
        val effectiveFamilies = remember(baseFamilies, initBase) {
            if (initBase.isNotBlank() && baseFamilies.none { it.baseId.equals(initBase, ignoreCase = true) }) {
                baseFamilies + OrchestratorFamily(
                    baseId = initBase,
                    displayName = initBase,
                    shortName = initBase,
                    efforts = emptyList(),
                    defaultEffort = ""
                )
            } else {
                baseFamilies
            }
        }
        var selectedBase by remember(draft.model) { mutableStateOf(initBase) }
        var selectedEffort by remember(draft.model, effectiveFamilies) {
            val fam = effectiveFamilies.firstOrNull { it.baseId.equals(initBase, ignoreCase = true) }
            val fallback = fam?.defaultEffort ?: "high"
            val eff = if (initEffort.isNotEmpty() && (fam == null || fam.efforts.isEmpty() || initEffort in fam.efforts)) {
                initEffort
            } else {
                fallback
            }
            mutableStateOf(eff)
        }
        val selectedFamily = effectiveFamilies.firstOrNull { it.baseId.equals(selectedBase, ignoreCase = true) }

        AgyCompactDialog(
            onDismissRequest = { showModelModal = false },
            title = trUi("默认模型", "Default Model"),
            headerTrailing = {
                GhostActionPill(trUi("拉取模型", "Fetch")) { onFetchModels() }
            },
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { showModelModal = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("确定", "OK"),
                    onClick = {
                        val finalVal = if (selectedBase.isBlank()) {
                            ""
                        } else {
                            val fam = effectiveFamilies.firstOrNull { it.baseId.equals(selectedBase, ignoreCase = true) }
                            if (fam != null && fam.efforts.isNotEmpty()) {
                                val eff = if (selectedEffort in fam.efforts) selectedEffort else fam.defaultEffort
                                if (eff.isNotBlank()) "$selectedBase-$eff" else selectedBase
                            } else {
                                selectedBase
                            }
                        }
                        onDraftChange(draft.copy(model = finalVal))
                        showModelModal = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyPickerWell(
                maxScrollHeight = 248.dp
            ) {
                AgyPickerOptionRow(
                    selected = selectedBase.isBlank(),
                    title = trUi("账号默认", "Account Default"),
                    subtitle = trUi("使用账号默认模型", "Use account default model"),
                    onClick = { selectedBase = "" }
                )
                effectiveFamilies.forEach { fam ->
                    AgyPickerOptionRow(
                        selected = selectedBase.equals(fam.baseId, ignoreCase = true),
                        title = fam.displayName,
                        subtitle = fam.baseId,
                        subtitleMonospace = true,
                        onClick = {
                            selectedBase = fam.baseId
                            if (fam.efforts.isNotEmpty() && selectedEffort !in fam.efforts) {
                                selectedEffort = fam.defaultEffort
                            }
                        }
                    )
                }
            }

            AgyAnimatedExpand(visible = selectedFamily != null && selectedFamily.efforts.isNotEmpty()) {
                val efforts = selectedFamily?.efforts.orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        trUi("推理强度", "Reasoning Effort"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textMuted,
                        modifier = Modifier.padding(start = 3.dp)
                    )
                    AgySegmentedPill(
                        options = efforts.map { it to OrchestratorModelCatalog.effortDisplayName(it) },
                        selected = selectedEffort,
                        onSelect = { selectedEffort = it }
                    )
                }
            }
        }
    }

    editingOrchRole?.let { role ->
        val isPlanner = role == "planner"
        val currentRaw = if (isPlanner) draft.orchestratorPlanner else draft.orchestratorExecutor
        val families = remember(isPlanner, models) {
            OrchestratorModelCatalog.familiesForRole(isPlanner = isPlanner, availableModels = models)
        }
        val (initBase, initEffort) = remember(currentRaw) {
            OrchestratorModelCatalog.splitModelEffort(currentRaw)
        }
        var selectedBase by remember(role, currentRaw) { mutableStateOf(initBase) }
        var selectedEffort by remember(role, currentRaw) {
            val fam = families.firstOrNull { it.baseId.equals(initBase, ignoreCase = true) }
            val fallback = fam?.defaultEffort ?: if (isPlanner) "high" else "medium"
            val eff = if (initEffort.isNotEmpty() && (fam == null || initEffort in fam.efforts)) initEffort else fallback
            mutableStateOf(eff)
        }
        val selectedFamily = families.firstOrNull { it.baseId.equals(selectedBase, ignoreCase = true) }

        AgyCompactDialog(
            onDismissRequest = { editingOrchRole = null },
            title = if (isPlanner) trUi("编排模型 (Planner)", "Planner Model") else trUi("执行模型 (Executor)", "Executor Model"),
            headerTrailing = {
                GhostActionPill(trUi("拉取模型", "Fetch")) { onFetchModels() }
            },
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { editingOrchRole = null },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("确定", "OK"),
                    onClick = {
                        val finalVal = if (selectedBase.isBlank()) {
                            ""
                        } else {
                            val fam = families.firstOrNull { it.baseId.equals(selectedBase, ignoreCase = true) }
                            val eff = if (fam != null && selectedEffort in fam.efforts) selectedEffort else (fam?.defaultEffort ?: selectedEffort)
                            if (eff.isNotBlank()) "$selectedBase-$eff" else selectedBase
                        }
                        val nextDraft = if (isPlanner) {
                            draft.copy(orchestratorPlanner = finalVal)
                        } else {
                            draft.copy(orchestratorExecutor = finalVal)
                        }
                        onDraftChange(nextDraft)
                        editingOrchRole = null
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyPickerWell(
                maxScrollHeight = 228.dp
            ) {
                AgyPickerOptionRow(
                    selected = selectedBase.isBlank(),
                    title = trUi("使用默认（留空）", "Use Default (blank)"),
                    subtitle = if (isPlanner) trUi("默认 · Gemini Neon High", "Default · Gemini Neon High") else trUi("默认 · Gemini Helium Medium", "Default · Gemini Helium Medium"),
                    onClick = { selectedBase = "" }
                )
                families.forEach { fam ->
                    AgyPickerOptionRow(
                        selected = selectedBase.equals(fam.baseId, ignoreCase = true),
                        title = fam.displayName,
                        subtitle = fam.baseId,
                        subtitleMonospace = true,
                        onClick = {
                            selectedBase = fam.baseId
                            if (selectedEffort !in fam.efforts) {
                                selectedEffort = fam.defaultEffort
                            }
                        }
                    )
                }
            }

            AgyAnimatedExpand(visible = selectedFamily != null && selectedFamily.efforts.isNotEmpty()) {
                val efforts = selectedFamily?.efforts.orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        trUi("推理强度", "Reasoning Effort"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textMuted,
                        modifier = Modifier.padding(start = 3.dp)
                    )
                    AgySegmentedPill(
                        options = efforts.map { it to OrchestratorModelCatalog.effortDisplayName(it) },
                        selected = selectedEffort,
                        onSelect = { selectedEffort = it }
                    )
                }
            }
        }
    }

    if (showFastControlModelModal) {
        val families = remember(models) {
            OrchestratorModelCatalog.familiesForRole(isPlanner = false, availableModels = models)
        }
        val (initBase, initEffort) = remember(fastControlModel) {
            OrchestratorModelCatalog.splitModelEffort(fastControlModel)
        }
        var selectedBase by remember(fastControlModel) { mutableStateOf(initBase) }
        var selectedEffort by remember(fastControlModel) {
            val fam = families.firstOrNull { it.baseId.equals(initBase, ignoreCase = true) }
            val fallback = when {
                fam != null && "low" in fam.efforts -> "low"
                fam != null -> fam.defaultEffort
                else -> "low"
            }
            val eff = if (initEffort.isNotEmpty() && (fam == null || initEffort in fam.efforts)) initEffort else fallback
            mutableStateOf(eff)
        }
        var isTestingLatency by remember { mutableStateOf(false) }
        var latencyResult by remember { mutableStateOf<FastPhoneExecutor.LatencyTestResult?>(null) }
        val selectedFamily = families.firstOrNull { it.baseId.equals(selectedBase, ignoreCase = true) }
        val resolveCandidateModel = {
            if (selectedBase.isBlank()) {
                ""
            } else {
                val fam = families.firstOrNull { it.baseId.equals(selectedBase, ignoreCase = true) }
                val eff = if (fam != null && selectedEffort in fam.efforts) {
                    selectedEffort
                } else if (fam != null && "low" in fam.efforts) {
                    "low"
                } else {
                    fam?.defaultEffort ?: selectedEffort
                }
                if (eff.isNotBlank()) "$selectedBase-$eff" else selectedBase
            }
        }

        AgyCompactDialog(
            onDismissRequest = { showFastControlModelModal = false },
            title = trUi("控机模型", "Control Model"),
            headerTrailing = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GhostActionPill(
                        if (isTestingLatency) trUi("测速中...", "Testing...") else trUi("测速", "Test")
                    ) {
                        if (!isTestingLatency) {
                            isTestingLatency = true
                            latencyResult = null
                            onTestFastControlLatency(
                                resolveCandidateModel(),
                                fastControlUseDirectApi,
                                fastControlDirectApiModel
                            ) { res ->
                                isTestingLatency = false
                                latencyResult = res
                            }
                        }
                    }
                    GhostActionPill(trUi("拉取模型", "Fetch")) { onFetchModels() }
                }
            },
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { showFastControlModelModal = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("确定", "OK"),
                    onClick = {
                        onFastControlModelChange(resolveCandidateModel())
                        showFastControlModelModal = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyPickerWell(
                maxScrollHeight = 228.dp
            ) {
                AgyPickerOptionRow(
                    selected = selectedBase.isBlank(),
                    title = trUi("自动", "Auto"),
                    subtitle = trUi("自动选择轻量模型", "Automatically pick a lightweight model"),
                    onClick = {
                        selectedBase = ""
                        latencyResult = null
                    }
                )
                families.forEach { fam ->
                    AgyPickerOptionRow(
                        selected = selectedBase.equals(fam.baseId, ignoreCase = true),
                        title = fam.displayName,
                        subtitle = fam.baseId,
                        subtitleMonospace = true,
                        onClick = {
                            selectedBase = fam.baseId
                            selectedEffort = if ("low" in fam.efforts) "low" else fam.defaultEffort
                            latencyResult = null
                        }
                    )
                }
            }

            AgyAnimatedExpand(visible = selectedFamily != null && selectedFamily.efforts.isNotEmpty()) {
                val efforts = selectedFamily?.efforts.orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        trUi("推理强度", "Reasoning Effort"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textMuted,
                        modifier = Modifier.padding(start = 3.dp)
                    )
                    AgySegmentedPill(
                        options = efforts.map { it to OrchestratorModelCatalog.effortDisplayName(it) },
                        selected = selectedEffort,
                        onSelect = {
                            selectedEffort = it
                            latencyResult = null
                        }
                    )
                }
            }

            AgyAnimatedExpand(visible = isTestingLatency || latencyResult != null) {
                val res = latencyResult
                val statusText = when {
                    isTestingLatency -> trUi("正在测试响应延迟...", "Measuring response latency...")
                    res != null && res.ok -> "${res.channelLabel} · ${"%.2f".format(res.latencyMs / 1000.0)}s (${res.latencyMs}ms)"
                    res != null -> res.detail.ifBlank { trUi("测速失败", "Test failed") }
                    else -> ""
                }
                Text(
                    text = statusText,
                    fontSize = 11.5.sp,
                    color = when {
                        isTestingLatency -> c.textMuted
                        res?.ok == true -> c.accent
                        else -> MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }

    if (showLiveVoiceSpeakerModal) {
        val currentSpeaker = liveVoiceSpeaker.ifBlank { "Fola" }
        val previewCtx = LocalContext.current
        DisposableEffect(Unit) {
            onDispose { LiveVoicePreviewPlayer.stop() }
        }
        AgyCompactDialog(
            onDismissRequest = {
                LiveVoicePreviewPlayer.stop()
                showLiveVoiceSpeakerModal = false
            },
            title = trUi("实时语音音色", "Live Voice Speaker"),
            footer = {
                AgyCompactButton(
                    text = trUi("完成", "Done"),
                    onClick = {
                        LiveVoicePreviewPlayer.stop()
                        showLiveVoiceSpeakerModal = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyPickerWell(
                maxScrollHeight = 300.dp
            ) {
                LiveVoiceSessionManager.AVAILABLE_VOICES.forEach { (id, label) ->
                    val isSelected = currentSpeaker.equals(id, ignoreCase = true)
                    AgyPickerOptionRow(
                        selected = isSelected,
                        title = if (isEn) id else label,
                        onClick = {
                            onLiveVoiceSpeakerChange(id)
                            LiveVoicePreviewPlayer.togglePlay(previewCtx, id)
                        }
                    )
                }
            }
        }
    }

    if (showCustomModelsModal) {
        AgyCompactDialog(
            onDismissRequest = { showCustomModelsModal = false },
            title = trUi("自定义模型", "Custom Models"),
            headerTrailing = {
                GhostActionPill(trUi("+ 添加", "+ Add")) { showAddCustomModel = true }
            },
            footer = {
                AgyCompactButton(
                    text = trUi("完成", "Done"),
                    onClick = { showCustomModelsModal = false },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyAnimatedExpand(visible = draft.customModels.isNotEmpty()) {
                AgyPickerWell {
                    draft.customModels.forEachIndexed { idx, cm ->
                        AgyPickerOptionRow(
                            selected = false,
                            title = "${cm.label} (${cm.key})",
                            subtitle = cm.modelName,
                            subtitleMonospace = true,
                            onClick = {},
                            trailing = {
                                IconButton(
                                    onClick = {
                                        onDraftChange(draft.copy(customModels = draft.customModels.filterIndexed { i, _ -> i != idx }))
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = trUi("移除", "Remove"), tint = c.textMuted, modifier = Modifier.size(15.dp))
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddCustomModel) {
        var key by remember { mutableStateOf("") }
        var label by remember { mutableStateOf("") }
        var modelName by remember { mutableStateOf("gemini-api://generativelanguage.googleapis.com/models/") }
        var maxTok by remember { mutableStateOf("128000") }
        var isScanning by remember { mutableStateOf(false) }
        var scanError by remember { mutableStateOf<String?>(null) }
        var scannedModels by remember { mutableStateOf<List<ScannedGeminiModel>>(emptyList()) }
        var showScannedList by remember { mutableStateOf(false) }

        AgyCompactDialog(
            onDismissRequest = { showAddCustomModel = false },
            title = trUi("添加自定义模型", "Add Custom Model"),
            headerTrailing = {
                GhostActionPill(
                    if (isScanning) trUi("扫描中...", "Scanning...") else trUi("扫描", "Scan")
                ) {
                    if (isScanning) return@GhostActionPill
                    isScanning = true
                    scanError = null
                    onScanGeminiModels(apiKey, modelName, proxyUrl) { res ->
                        isScanning = false
                        res.onSuccess { list ->
                            scannedModels = list
                            showScannedList = list.isNotEmpty()
                            if (list.isEmpty()) {
                                scanError = AppI18n.tr("未扫到支持对话的模型", "No chat models returned")
                            }
                        }.onFailure { err ->
                            scanError = err.message ?: AppI18n.tr("扫描失败", "Scan failed")
                        }
                    }
                }
            },
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { showAddCustomModel = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("添加", "Add"),
                    enabled = key.isNotBlank() && modelName.isNotBlank(),
                    onClick = {
                        val entry = CustomModelEntry(key.trim(), label.trim().ifEmpty { key.trim() }, modelName.trim(), maxTok.toIntOrNull() ?: 128000)
                        onDraftChange(draft.copy(customModels = draft.customModels.filterNot { it.key == entry.key } + entry))
                        showAddCustomModel = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyAnimatedExpand(visible = !scanError.isNullOrBlank()) {
                Text(
                    text = scanError.orEmpty(),
                    fontSize = 11.5.sp,
                    color = c.red,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            AgyAnimatedExpand(visible = showScannedList && scannedModels.isNotEmpty()) {
                AgyPickerWell(
                    maxScrollHeight = 176.dp
                ) {
                    scannedModels.forEach { sm ->
                        val tokTag = when {
                            sm.inputTokenLimit >= 1_000_000 -> "${sm.inputTokenLimit / 1_000_000}M"
                            sm.inputTokenLimit >= 1_000 -> "${sm.inputTokenLimit / 1_000}K"
                            else -> "${sm.inputTokenLimit}"
                        }
                        AgyPickerOptionRow(
                            selected = key.trim() == sm.id,
                            title = sm.displayName,
                            subtitle = "${sm.id} · $tokTag",
                            subtitleMonospace = true,
                            onClick = {
                                key = sm.id
                                label = sm.displayName
                                modelName = sm.endpointUrl
                                maxTok = sm.inputTokenLimit.toString()
                                showScannedList = false
                            }
                        )
                    }
                }
            }
            AgyCompactTextField(value = key, onValueChange = { key = it }, label = trUi("唯一键名", "Key"), placeholder = "my-gemini", monospace = true)
            AgyCompactTextField(value = label, onValueChange = { label = it }, label = trUi("显示名称", "Display Name"), placeholder = "My Gemini")
            AgyCompactTextField(value = modelName, onValueChange = { modelName = it }, label = trUi("模型地址", "Endpoint"), monospace = true)
            AgyCompactTextField(value = maxTok, onValueChange = { maxTok = it }, label = trUi("Token 上限", "Max Tokens"), isNumber = true, monospace = true)
        }
    }

    editingPaletteDark?.let { isDarkMode ->
        val currentPalette = if (isDarkMode) darkPalette else lightPalette
        ThemePaletteEditorDialog(
            isDark = isDarkMode,
            palette = currentPalette,
            onChange = { next ->
                if (isDarkMode) onDarkPaletteChange(next) else onLightPaletteChange(next)
            },
            onDismiss = { editingPaletteDark = null }
        )
    }

    if (showParticleEditor) {
        ParticleConfigEditorDialog(
            isDark = isDarkEffective,
            config = particleConfig,
            onChange = onParticleConfigChange,
            onDismiss = { showParticleEditor = false }
        )
    }
}

@Composable
private fun ParticleConfigRow(
    isDark: Boolean,
    config: ParticleBackgroundConfig,
    onClick: () -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    val (col1, col2, col3) = remember(isDark, config) { resolveParticleColors(isDark, config) }
    val presetText = particlePresetLabel(config.presetId, resolveParticlePresetLabel(config), isEn)
    val scopeSummary = when {
        config.scope == ParticleScope.OFF && !config.showInOverlay -> trUi("已关闭", "Off")
        config.scope == ParticleScope.OFF && config.showInOverlay -> trUi("仅快捷浮窗", "Overlay Only")
        config.showInOverlay -> trUi("${config.scope.label(isEn)} + 浮窗", "${config.scope.label(isEn)} + Overlay")
        else -> config.scope.label(isEn)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(trUi("动态粒子背景", "Particle Background"), fontSize = 14.5.sp, color = c.textPrimary)
            Text(
                text = if (config.scope == ParticleScope.OFF && !config.showInOverlay) trUi("已关闭", "Off") else "$scopeSummary · $presetText",
                fontSize = 12.sp,
                color = c.textMuted
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(col1, col2, col3).forEach { colInt ->
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(colInt))
                            .border(0.6.dp, c.borderStrong, CircleShape)
                    )
                }
            }
            Text(
                text = scopeSummary,
                fontSize = 13.sp,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParticleConfigEditorDialog(
    isDark: Boolean,
    config: ParticleBackgroundConfig,
    onChange: (ParticleBackgroundConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    val (c1Int, c2Int, c3Int) = remember(isDark, config) { resolveParticleColors(isDark, config) }
    var selectedChannel by remember { mutableIntStateOf(0) } // 0=c1, 1=c2, 2=c3
    val activeColorInt = when (selectedChannel) {
        0 -> c1Int
        1 -> c2Int
        else -> c3Int
    }
    var localHsv by remember(selectedChannel, isDark) {
        mutableStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(activeColorInt, it) })
    }
    var hexInput by remember(selectedChannel, isDark) {
        mutableStateOf(String.format("%06X", activeColorInt and 0xFFFFFF))
    }

    LaunchedEffect(config, selectedChannel, isDark) {
        val fresh = FloatArray(3).also { android.graphics.Color.colorToHSV(activeColorInt, it) }
        if (config.presetId != "custom") {
            localHsv = fresh
        }
        val expectedHex = String.format("%06X", activeColorInt and 0xFFFFFF)
        if (!hexInput.equals(expectedHex, ignoreCase = true)) {
            hexInput = expectedHex
        }
    }

    fun applyChannelColor(argbLong: Long) {
        val nextC1 = if (selectedChannel == 0) argbLong else (config.color1Argb.takeIf { it != 0L } ?: (c1Int.toLong() and 0xFFFFFFFFL))
        val nextC2 = if (selectedChannel == 1) argbLong else (config.color2Argb.takeIf { it != 0L } ?: (c2Int.toLong() and 0xFFFFFFFFL))
        val nextC3 = if (selectedChannel == 2) argbLong else (config.color3Argb.takeIf { it != 0L } ?: (c3Int.toLong() and 0xFFFFFFFFL))
        onChange(
            config.copy(
                presetId = "custom",
                color1Argb = nextC1,
                color2Argb = nextC2,
                color3Argb = nextC3
            )
        )
    }

    val quickSwatches = remember(isDark) {
        if (isDark) {
            listOf(0xFF7189FFL, 0xFF3074F9L, 0xFF38BDF8L, 0xFFF84242L, 0xFFFFCF03L, 0xFF34D399L, 0xFFF472B6L, 0xFFE5E7EBL)
        } else {
            listOf(0xFF2C64EDL, 0xFFF84242L, 0xFFFFCF03L, 0xFF34A853L, 0xFF6366F1L, 0xFFEC4899L, 0xFF0284C7L, 0xFF1F2937L)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = c.surfaceElevated,
            border = androidx.compose.foundation.BorderStroke(0.8.dp, c.borderStrong),
            modifier = Modifier
                .fillMaxWidth()
                .appleDialogEntrance()
        ) {
            val particleDialogScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScrollEdgeFade(particleDialogScroll)
                    .verticalScroll(particleDialogScroll)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = trUi("动态粒子背景", "Particle Background"),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary
                )

                Text(trUi("显示范围", "Display Scope"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ParticleScope.entries.forEach { scopeOption ->
                        val active = config.scope == scopeOption
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) c.accentContainer else c.surface)
                                .border(
                                    width = if (active) 1.2.dp else 0.7.dp,
                                    color = if (active) c.accent else c.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onChange(config.copy(scope = scopeOption)) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = scopeOption.label(isEn),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) c.onAccentContainer else c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(trUi("快捷浮窗同时生效", "Apply to Quick Overlay"), fontSize = 13.sp, color = c.textPrimary)
                        Text(trUi("超级岛快捷浮窗卡片背景", "Super Island overlay card background"), fontSize = 11.5.sp, color = c.textMuted)
                    }
                    CompactSwitch(
                        checked = config.showInOverlay,
                        onCheckedChange = { onChange(config.copy(showInOverlay = it)) }
                    )
                }

                if (config.scope == ParticleScope.ALL_CHAT || config.showInOverlay) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = trUi("背景亮度 ${(config.chatAlpha * 100f).roundToInt()}%", "Brightness ${(config.chatAlpha * 100f).roundToInt()}%"),
                            fontSize = 12.sp,
                            color = c.textSecondary,
                            modifier = Modifier.width(96.dp)
                        )
                        Slider(
                            value = config.chatAlpha,
                            onValueChange = { onChange(config.copy(chatAlpha = it.coerceIn(0.15f, 1.0f))) },
                            valueRange = 0.15f..1.0f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(trUi("预设配色", "Presets"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ParticleColorPresets.forEach { preset ->
                        val selected = config.presetId == preset.id
                        val trio = if (isDark) preset.darkColors else preset.lightColors
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) c.accentContainer else c.surface)
                                .border(
                                    width = if (selected) 1.2.dp else 0.7.dp,
                                    color = if (selected) c.accent else c.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onChange(
                                        config.copy(
                                            presetId = preset.id,
                                            color1Argb = trio.first,
                                            color2Argb = trio.second,
                                            color3Argb = trio.third
                                        )
                                    )
                                    val picked = when (selectedChannel) {
                                        0 -> trio.first.toInt()
                                        1 -> trio.second.toInt()
                                        else -> trio.third.toInt()
                                    }
                                    localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(picked, it) }
                                    hexInput = String.format("%06X", picked and 0xFFFFFF)
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                listOf(trio.first, trio.second, trio.third).forEach { colLong ->
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(colLong))
                                    )
                                }
                            }
                            Text(
                                text = particlePresetLabel(preset.id, preset.label, isEn),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) c.onAccentContainer else c.textPrimary
                            )
                        }
                    }
                }

                Text(trUi("自定义三通道渐变色", "Custom 3-Channel Gradient"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        trUi("主色 1", "Primary 1") to c1Int,
                        trUi("过渡色 2", "Mid 2") to c2Int,
                        trUi("尾色 3", "Tail 3") to c3Int
                    ).forEachIndexed { idx, (label, colInt) ->
                        val active = selectedChannel == idx
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) c.accent else c.surface)
                                .border(0.7.dp, if (active) c.accent else c.border, RoundedCornerShape(10.dp))
                                .clickable { selectedChannel = idx }
                                .padding(vertical = 7.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(colInt))
                                    .border(0.5.dp, c.borderStrong, CircleShape)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) c.onAccent else c.textSecondary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    quickSwatches.forEach { argb ->
                        val isMatch = (activeColorInt.toLong() and 0xFFFFFFL) == (argb and 0xFFFFFFL)
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isMatch) 2.dp else 0.8.dp,
                                    color = if (isMatch) c.accent else c.borderStrong,
                                    shape = CircleShape
                                )
                                .clickable {
                                    localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(argb.toInt(), it) }
                                    hexInput = String.format("%06X", argb.toInt() and 0xFFFFFF)
                                    applyChannelColor(argb)
                                }
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(trUi("色相", "Hue"), fontSize = 11.5.sp, color = c.textMuted, modifier = Modifier.width(34.dp))
                        Slider(
                            value = localHsv[0],
                            onValueChange = { h ->
                                val nextHsv = floatArrayOf(h, if (localHsv[1] < 0.05f) 0.7f else localHsv[1], if (localHsv[2] < 0.2f) 0.85f else localHsv[2])
                                localHsv = nextHsv
                                val intCol = android.graphics.Color.HSVToColor(nextHsv)
                                hexInput = String.format("%06X", intCol and 0xFFFFFF)
                                applyChannelColor(intCol.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                            },
                            valueRange = 0f..360f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(trUi("饱和", "Sat"), fontSize = 11.5.sp, color = c.textMuted, modifier = Modifier.width(34.dp))
                        Slider(
                            value = localHsv[1],
                            onValueChange = { s ->
                                val nextHsv = floatArrayOf(localHsv[0], s, localHsv[2])
                                localHsv = nextHsv
                                val intCol = android.graphics.Color.HSVToColor(nextHsv)
                                hexInput = String.format("%06X", intCol and 0xFFFFFF)
                                applyChannelColor(intCol.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                            },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(trUi("明度", "Val"), fontSize = 11.5.sp, color = c.textMuted, modifier = Modifier.width(34.dp))
                        Slider(
                            value = localHsv[2],
                            onValueChange = { v ->
                                val nextHsv = floatArrayOf(localHsv[0], localHsv[1], v)
                                localHsv = nextHsv
                                val intCol = android.graphics.Color.HSVToColor(nextHsv)
                                hexInput = String.format("%06X", intCol and 0xFFFFFF)
                                applyChannelColor(intCol.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                            },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                        hexInput = cleaned
                        if (cleaned.length == 6) {
                            runCatching {
                                val parsed = android.graphics.Color.parseColor("#$cleaned")
                                localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(parsed, it) }
                                applyChannelColor(parsed.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                            }
                        }
                    },
                    prefix = { Text("#", fontFamily = FontFamily.Monospace) },
                    label = { Text(trUi("十六进制颜色 (Hex)", "Hex Color")) },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        val reset = ParticleBackgroundConfig(
                            scope = config.scope,
                            chatAlpha = config.chatAlpha,
                            showInOverlay = config.showInOverlay
                        )
                        onChange(reset)
                        val defTrio = if (isDark) ParticleColorPresets.first().darkColors else ParticleColorPresets.first().lightColors
                        val target = when (selectedChannel) {
                            0 -> defTrio.first.toInt()
                            1 -> defTrio.second.toInt()
                            else -> defTrio.third.toInt()
                        }
                        localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(target, it) }
                        hexInput = String.format("%06X", target and 0xFFFFFF)
                    }) {
                        Text(trUi("恢复官方原版", "Reset Default"), color = c.textSecondary)
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                    ) {
                        Text(trUi("完成", "Done"))
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePaletteRow(
    title: String,
    label: String,
    paletteColors: com.antigravity.mobile.ui.theme.AgyColors,
    onClick: () -> Unit
) {
    val c = agyColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            color = c.textPrimary,
            modifier = Modifier.weight(1f).padding(end = 10.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(paletteColors.accent)
                        .border(0.6.dp, c.borderStrong, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(paletteColors.bg)
                        .border(0.6.dp, c.borderStrong, CircleShape)
                )
            }
            Text(
                text = label,
                fontSize = 13.sp,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ThemePaletteEditorDialog(
    isDark: Boolean,
    palette: ModeColorPalette,
    onChange: (ModeColorPalette) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    val presets: List<ThemeColorPreset> = if (isDark) DarkThemePresets else LightThemePresets
    val previewColors = remember(isDark, palette) { resolveCustomAgyColors(isDark, palette) }

    var selectedRole by remember { mutableIntStateOf(0) } // 0=accent, 1=bg (card/surface derives neutrally from bg)
    val roleColor = if (selectedRole == 0) previewColors.accent else previewColors.bg
    var localHsv by remember(selectedRole, isDark) {
        mutableStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(roleColor.toArgb(), it) })
    }
    var hexInput by remember(selectedRole, isDark) {
        mutableStateOf(String.format("%06X", roleColor.toArgb() and 0xFFFFFF))
    }

    LaunchedEffect(palette, selectedRole) {
        val fresh = FloatArray(3).also { android.graphics.Color.colorToHSV(roleColor.toArgb(), it) }
        if (palette.presetId != "custom") {
            localHsv = fresh
        }
        val expectedHex = String.format("%06X", roleColor.toArgb() and 0xFFFFFF)
        if (!hexInput.equals(expectedHex, ignoreCase = true)) {
            hexInput = expectedHex
        }
    }

    fun applyRoleColor(argbLong: Long) {
        val base = previewColors
        val nextAccent = if (selectedRole == 0) argbLong else (palette.accentArgb.takeIf { it != 0L } ?: base.accent.toArgb().toLong() and 0xFFFFFFFFL)
        val nextBg = if (selectedRole == 1) argbLong else (palette.bgArgb.takeIf { it != 0L } ?: base.bg.toArgb().toLong() and 0xFFFFFFFFL)
        onChange(
            ModeColorPalette(
                presetId = "custom",
                accentArgb = nextAccent,
                bgArgb = nextBg,
                surfaceArgb = 0L
            )
        )
    }

    val quickSwatches = remember(selectedRole, isDark) {
        if (selectedRole == 0) {
            if (isDark) {
                listOf(0xFFA8C7FAL, 0xFF64B5F6L, 0xFFC4B5FDL, 0xFF6EE7B7L, 0xFFF5B971L, 0xFFF9A8D4L, 0xFF80CBC4L, 0xFFE5E7EBL)
            } else {
                listOf(0xFF0B57D0L, 0xFF006B54L, 0xFF6750A4L, 0xFFC2185BL, 0xFF8C5319L, 0xFF0284C7L, 0xFFD97706L, 0xFF202124L)
            }
        } else {
            if (isDark) {
                listOf(0xFF000000L, 0xFF0D0D0DL, 0xFF121212L, 0xFF181818L, 0xFF1F1F1FL, 0xFF0F111AL, 0xFF101512L, 0xFF181310L)
            } else {
                listOf(0xFFFFFFFFL, 0xFFF8F8F8L, 0xFFF2F2F2L, 0xFFFAF7F2L, 0xFFF6FBF9L, 0xFFFDFBFFL, 0xFFFFF9FBL, 0xFFFEFCE8L)
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = c.surfaceElevated,
            border = androidx.compose.foundation.BorderStroke(0.7.dp, c.borderStrong),
            modifier = Modifier
                .fillMaxWidth()
                .appleDialogEntrance()
        ) {
            val paletteDialogScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScrollEdgeFade(paletteDialogScroll)
                    .verticalScroll(paletteDialogScroll)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Text(
                    text = if (isDark) trUi("深色模式配色", "Dark Palette") else trUi("浅色模式配色", "Light Palette"),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary
                )

                // Compact 3-column presets grid — uniform dialog neutral surface, own accent ring + soft tint when selected
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.chunked(3).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val selected = if (palette.isDefault) {
                                    preset.id == "default"
                                } else {
                                    palette.presetId == preset.id
                                }
                                val pAccent = Color(preset.accent)
                                val pBg = Color(preset.bg)
                                val pRing = when {
                                    c.isDark && pAccent.luminance() < 0.06f -> Color.White.copy(alpha = 0.72f)
                                    !c.isDark && pAccent.luminance() > 0.85f -> Color.Black.copy(alpha = 0.55f)
                                    else -> pAccent
                                }
                                val pChipBg = if (selected) {
                                    if (c.isDark && pAccent.luminance() < 0.06f) Color.White.copy(alpha = 0.10f)
                                    else pAccent.copy(alpha = if (c.isDark) 0.14f else 0.10f)
                                } else {
                                    c.surface
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(pChipBg)
                                        .border(
                                            width = if (selected) 1.25.dp else 0.65.dp,
                                            color = if (selected) pRing else c.border,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            val next = if (preset.id == "default") {
                                                ModeColorPalette()
                                            } else {
                                                ModeColorPalette(
                                                    presetId = preset.id,
                                                    accentArgb = preset.accent,
                                                    bgArgb = preset.bg,
                                                    surfaceArgb = 0L
                                                )
                                            }
                                            onChange(next)
                                            val targetColor = if (selectedRole == 0) pAccent else pBg
                                            localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(targetColor.toArgb(), it) }
                                            hexInput = String.format("%06X", targetColor.toArgb() and 0xFFFFFF)
                                        }
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(pAccent)
                                            .border(
                                                0.7.dp,
                                                if (c.isDark) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.18f),
                                                CircleShape
                                            )
                                    )
                                    Text(
                                        text = themePresetLabel(preset.id, isDark, preset.name, isEn),
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(3 - rowPresets.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.6f))

                // 2-role segmented pill (Accent / Background) + inline compact Hex editor
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AgySegmentedPill(
                        options = listOf(
                            "0" to trUi("强调色", "Accent"),
                            "1" to trUi("背景色", "Background")
                        ),
                        selected = selectedRole.toString(),
                        onSelect = { selectedRole = it.toIntOrNull() ?: 0 },
                        modifier = Modifier.weight(1f)
                    )
                    // Inline compact Hex input pill
                    Row(
                        modifier = Modifier
                            .width(98.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surface)
                            .border(0.7.dp, c.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(roleColor)
                                .border(0.6.dp, c.borderStrong, CircleShape)
                        )
                        Text("#", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.textMuted)
                        BasicTextField(
                            value = hexInput,
                            onValueChange = { raw ->
                                val cleaned = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                                hexInput = cleaned
                                if (cleaned.length == 6) {
                                    runCatching {
                                        val parsed = android.graphics.Color.parseColor("#$cleaned")
                                        localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(parsed, it) }
                                        applyRoleColor(parsed.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                                    }
                                }
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary
                            ),
                            cursorBrush = SolidColor(c.accent),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Quick swatches
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    quickSwatches.forEach { argb ->
                        val isMatch = (roleColor.toArgb().toLong() and 0xFFFFFFL) == (argb and 0xFFFFFFL)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isMatch) 2.dp else 0.7.dp,
                                    color = if (isMatch) c.textPrimary else c.borderStrong,
                                    shape = CircleShape
                                )
                                .clickable {
                                    localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(argb.toInt(), it) }
                                    hexInput = String.format("%06X", argb.toInt() and 0xFFFFFF)
                                    applyRoleColor(argb)
                                }
                        )
                    }
                }

                // Sleek custom gradient HSV sliders
                val hueBrush = remember {
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF0000),
                            Color(0xFFFFFF00),
                            Color(0xFF00FF00),
                            Color(0xFF00FFFF),
                            Color(0xFF0000FF),
                            Color(0xFFFF00FF),
                            Color(0xFFFF0000)
                        )
                    )
                }
                val pureHueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(localHsv[0], 1f, localHsv[2].coerceAtLeast(0.2f))))
                val satStartColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(localHsv[0], 0f, localHsv[2].coerceAtLeast(0.2f))))
                val valEndColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(localHsv[0], localHsv[1], 1f)))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactColorGradientSlider(
                        label = trUi("色相", "Hue"),
                        fraction = (localHsv[0] / 360f).coerceIn(0f, 1f),
                        trackBrush = hueBrush,
                        thumbColor = roleColor,
                        onFractionChange = { frac ->
                            val h = frac * 360f
                            val s = if (selectedRole == 0 && localHsv[1] < 0.05f) 0.55f else localHsv[1]
                            val v = if (selectedRole == 0 && localHsv[2] < 0.15f) 0.75f else localHsv[2]
                            val nextHsv = floatArrayOf(h, s, v)
                            localHsv = nextHsv
                            val intCol = android.graphics.Color.HSVToColor(nextHsv)
                            hexInput = String.format("%06X", intCol and 0xFFFFFF)
                            applyRoleColor(intCol.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                        }
                    )
                    CompactColorGradientSlider(
                        label = trUi("饱和", "Sat"),
                        fraction = localHsv[1].coerceIn(0f, 1f),
                        trackBrush = Brush.horizontalGradient(listOf(satStartColor, pureHueColor)),
                        thumbColor = roleColor,
                        onFractionChange = { s ->
                            val nextHsv = floatArrayOf(localHsv[0], s, localHsv[2])
                            localHsv = nextHsv
                            val intCol = android.graphics.Color.HSVToColor(nextHsv)
                            hexInput = String.format("%06X", intCol and 0xFFFFFF)
                            applyRoleColor(intCol.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                        }
                    )
                    CompactColorGradientSlider(
                        label = trUi("明度", "Val"),
                        fraction = localHsv[2].coerceIn(0f, 1f),
                        trackBrush = Brush.horizontalGradient(listOf(Color.Black, valEndColor)),
                        thumbColor = roleColor,
                        onFractionChange = { v ->
                            val nextHsv = floatArrayOf(localHsv[0], localHsv[1], v)
                            localHsv = nextHsv
                            val intCol = android.graphics.Color.HSVToColor(nextHsv)
                            hexInput = String.format("%06X", intCol and 0xFFFFFF)
                            applyRoleColor(intCol.toLong() and 0xFFFFFFFFL or 0xFF000000L)
                        }
                    )
                }

                // Compact footer buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AgyCompactButton(
                        text = trUi("恢复默认", "Reset"),
                        style = AgyCompactButtonStyle.Text,
                        onClick = {
                            onChange(ModeColorPalette())
                            val def = if (isDark) DarkThemePresets.first() else LightThemePresets.first()
                            val target = if (selectedRole == 0) def.accent else def.bg
                            localHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(target.toInt(), it) }
                            hexInput = String.format("%06X", target.toInt() and 0xFFFFFF)
                        }
                    )
                    AgyCompactButton(
                        text = trUi("完成", "Done"),
                        style = AgyCompactButtonStyle.Primary,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactColorGradientSlider(
    label: String,
    fraction: Float,
    trackBrush: Brush,
    thumbColor: Color,
    onFractionChange: (Float) -> Unit
) {
    val c = agyColors()
    val safeFrac = fraction.coerceIn(0f, 1f)
    val latestCallback by rememberUpdatedState(onFractionChange)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, fontSize = 11.5.sp, color = c.textMuted, modifier = Modifier.width(30.dp))
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        latestCallback((pos.x / w).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        latestCallback((change.position.x / w).coerceIn(0f, 1f))
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val thumbSize = 16.dp
            val maxTravel = (maxWidth - thumbSize).coerceAtLeast(0.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(trackBrush)
                    .border(
                        0.6.dp,
                        if (c.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f),
                        CircleShape
                    )
            )
            Box(
                modifier = Modifier
                    .offset(x = maxTravel * safeFrac)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
                    .border(2.dp, Color.White, CircleShape)
                    .border(0.6.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
            )
        }
    }
}

// --- Tab 1: 权限 ---

@Composable
private fun PermissionsTab(
    draft: CliSettingsModel,
    onDraftChange: (CliSettingsModel) -> Unit,
    autoApprove: Boolean,
    onAutoApproveChange: (Boolean) -> Unit,
    refreshTick: Int = 0
) {
    val c = agyColors()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { AppPrefs(context) }
    var autoKeepAcc by remember { mutableStateOf(prefs.autoKeepAccessibility) }
    val accConnected by AgyAccessibilityService.connectedFlow.collectAsState()
    var localRefreshTick by remember { mutableIntStateOf(0) }
    var micReqStartMs by remember { mutableLongStateOf(0L) }
    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        localRefreshTick++
        if (!granted) {
            val act = context as? Activity
            val skippedDialog = (System.currentTimeMillis() - micReqStartMs) < 350L
            val rationale = act?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
            } ?: true
            if (skippedDialog && !rationale) {
                DevicePermissionHelper.openPermissionSettings(
                    context = context,
                    id = DevicePermissionHelper.ID_MICROPHONE,
                    currentlyGranted = false
                )
            }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                localRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var rootGranted by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(localRefreshTick, refreshTick) {
        rootGranted = DevicePermissionHelper.checkRootGranted()
    }
    val normalItems = remember(localRefreshTick, refreshTick, accConnected, rootGranted, autoKeepAcc) {
        DevicePermissionHelper.inspectSyncPermissions(
            context = context,
            rootGranted = rootGranted,
            autoKeepEnabled = autoKeepAcc
        )
    }
    val rootItem = remember(rootGranted) {
        DevicePermissionHelper.buildRootItem(rootGranted)
    }
    val writeSecureGranted = remember(localRefreshTick, refreshTick, accConnected) {
        DevicePermissionHelper.hasWriteSecureSettings(context)
    }
    val accEnabledNow = remember(localRefreshTick, refreshTick, accConnected) {
        accConnected || DevicePermissionHelper.isAccessibilityEnabled(context)
    }

    val normalGranted = normalItems.count { it.granted == true }
    val normalTotal = normalItems.count { it.granted != null }
    val rootGrantedCount = if (rootItem.granted == true) 1 else 0
    val rootKnownTotal = if (rootItem.granted != null) 1 else 0
    val grantedCount = normalGranted + rootGrantedCount
    val knownTotal = normalTotal + rootKnownTotal

    var expandNormalPerms by remember { mutableStateOf(false) }
    var expandRootPerms by remember { mutableStateOf(false) }
    var showAccControlDialog by remember { mutableStateOf(false) }
    var showPermPicker by remember { mutableStateOf(false) }
    var ruleBucket by remember { mutableStateOf("allow") } // "allow" | "ask" | "deny"
    var showAddRule by remember { mutableStateOf(false) }
    var showAddWorkspace by remember { mutableStateOf(false) }

    val permLabels = mapOf(
        "always-proceed" to trUi("总是自动放行", "Always Proceed"),
        "request-review" to trUi("写/命令需确认", "Ask for Writes/Commands"),
        "proceed-in-sandbox" to trUi("仅沙箱内放行", "Sandbox Only"),
        "strict" to trUi("严格（读写全问）", "Strict (Ask Everything)")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = LocalSettingsTopPadding.current,
                bottom = LocalSettingsBottomPadding.current
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GroupHeader(trUi("设备权限", "Device Permissions"))
                Text(
                    text = trUi("已授权 $grantedCount/$knownTotal", "Granted $grantedCount/$knownTotal"),
                    fontSize = 12.sp,
                    color = c.textMuted,
                    modifier = Modifier.padding(end = 6.dp, bottom = 8.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GroupedCard {
                    CollapsiblePermissionCardHeader(
                        icon = Icons.Rounded.VerifiedUser,
                        title = trUi("普通授权", "Standard Permissions"),
                        subtitle = trUi("通知、麦克风、文件访问、应用安装、无障碍与保活权限", "Notifications, mic, storage, app install, accessibility & keep-alive"),
                        grantedCount = normalGranted,
                        totalCount = normalTotal,
                        isChecking = false,
                        expanded = expandNormalPerms,
                        onToggle = { expandNormalPerms = !expandNormalPerms }
                    )
                    AnimatedVisibility(
                        visible = expandNormalPerms,
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(140)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(100))
                    ) {
                        Column {
                            normalItems.forEach { item ->
                                Hairline()
                                DevicePermissionRow(
                                    item = item,
                                    onClick = {
                                        when {
                                            item.id == DevicePermissionHelper.ID_ACCESSIBILITY -> {
                                                showAccControlDialog = true
                                            }
                                            item.id == DevicePermissionHelper.ID_MICROPHONE && item.granted != true -> {
                                                micReqStartMs = System.currentTimeMillis()
                                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                            else -> {
                                                DevicePermissionHelper.openPermissionSettings(
                                                    context = context,
                                                    id = item.id,
                                                    currentlyGranted = item.granted
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                GroupedCard {
                    CollapsiblePermissionCardHeader(
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = trUi("ROOT 权限授权", "ROOT Permissions"),
                        subtitle = trUi("后台虚拟屏、单图层透视截图与系统级终端控制", "Virtual display, layer screenshot & system shell control"),
                        grantedCount = rootGrantedCount,
                        totalCount = 1,
                        isChecking = rootItem.granted == null,
                        expanded = expandRootPerms,
                        onToggle = { expandRootPerms = !expandRootPerms }
                    )
                    AnimatedVisibility(
                        visible = expandRootPerms,
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(140)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(100))
                    ) {
                        Column {
                            Hairline()
                            DevicePermissionRow(
                                item = rootItem,
                                onClick = {
                                    DevicePermissionHelper.openPermissionSettings(
                                        context = context,
                                        id = rootItem.id,
                                        currentlyGranted = rootItem.granted
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        Column {
            GroupHeader(trUi("核心控制", "Core Controls"))
            GroupedCard {
                SettingToggleRow(
                    title = trUi("本地对话免审批直通", "Auto-Approve Local Actions"),
                    subtitle = trUi("开启 --dangerously-skip-permissions", "Pass --dangerously-skip-permissions"),
                    checked = autoApprove,
                    onCheckedChange = onAutoApproveChange
                )
                Hairline()
                SettingValueRow(
                    title = trUi("工具权限预设", "Tool Permission Preset"),
                    valueText = permLabels[draft.toolPermission] ?: draft.toolPermission,
                    onClick = { showPermPicker = true }
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("允许访问工作区外文件", "Allow Outside Workspace"),
                    checked = draft.allowNonWorkspaceAccess,
                    onCheckedChange = { onDraftChange(draft.copy(allowNonWorkspaceAccess = it)) }
                )
                Hairline()
                SettingToggleRow(
                    title = trUi("启用终端沙箱", "Enable Terminal Sandbox"),
                    subtitle = trUi("安卓端建议保持关闭", "Recommended off on Android"),
                    checked = draft.enableTerminalSandbox,
                    onCheckedChange = { onDraftChange(draft.copy(enableTerminalSandbox = it)) }
                )
            }
        }

        Column {
            GroupHeader(trUi("细粒度权限规则", "Fine-Grained Rules"))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                listOf(
                    Triple("allow", trUi("允许 (${draft.allowRules.size})", "Allow (${draft.allowRules.size})"), c.green),
                    Triple("ask", trUi("询问 (${draft.askRules.size})", "Ask (${draft.askRules.size})"), c.amber),
                    Triple("deny", trUi("禁止 (${draft.denyRules.size})", "Deny (${draft.denyRules.size})"), c.red)
                ).forEach { (id, label, dot) ->
                    val active = ruleBucket == id
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) c.surfaceElevated else c.surface)
                            .border(0.8.dp, if (active) c.borderStrong else c.border, RoundedCornerShape(999.dp))
                            .clickable { ruleBucket = id }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(99.dp)).background(dot))
                        Text(label, fontSize = 12.sp, color = if (active) c.textPrimary else c.textSecondary)
                    }
                }
            }

            val currentRules = when (ruleBucket) {
                "ask" -> draft.askRules
                "deny" -> draft.denyRules
                else -> draft.allowRules
            }
            GroupedCard {
                if (currentRules.isEmpty()) {
                    Text(trUi("暂无规则", "No rules yet"), fontSize = 13.sp, color = c.textMuted, modifier = Modifier.padding(14.dp))
                } else {
                    currentRules.forEachIndexed { idx, r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(r, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = c.textPrimary, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    when (ruleBucket) {
                                        "ask" -> onDraftChange(draft.copy(askRules = draft.askRules.filterIndexed { i, _ -> i != idx }))
                                        "deny" -> onDraftChange(draft.copy(denyRules = draft.denyRules.filterIndexed { i, _ -> i != idx }))
                                        else -> onDraftChange(draft.copy(allowRules = draft.allowRules.filterIndexed { i, _ -> i != idx }))
                                    }
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = trUi("移除", "Remove"), tint = c.textMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                        Hairline()
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAddRule = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(16.dp))
                    Text(trUi("添加规则", "Add Rule"), fontSize = 13.5.sp, color = c.textPrimary, fontWeight = FontWeight.Medium)
                }
            }
        }

        Column {
            GroupHeader(trUi("受信任工作区", "Trusted Workspaces"))
            GroupedCard {
                draft.trustedWorkspaces.forEachIndexed { idx, p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(p, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.textPrimary, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            onDraftChange(draft.copy(trustedWorkspaces = draft.trustedWorkspaces.filterIndexed { i, _ -> i != idx }))
                        }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = trUi("移除", "Remove"), tint = c.textMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                    Hairline()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAddWorkspace = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(16.dp))
                    Text(trUi("添加信任目录", "Add Trusted Folder"), fontSize = 13.5.sp, color = c.textPrimary, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showPermPicker) {
        OptionPickerDialog(
            title = trUi("工具权限预设", "Tool Permission Preset"),
            options = listOf(
                "always-proceed" to trUi("总是自动放行", "Always Proceed"),
                "request-review" to trUi("写/命令需确认", "Ask for Writes/Commands"),
                "proceed-in-sandbox" to trUi("仅沙箱内放行", "Sandbox Only"),
                "strict" to trUi("严格（读写全问）", "Strict (Ask Everything)")
            ),
            selected = draft.toolPermission,
            onSelect = { onDraftChange(draft.copy(toolPermission = it)) },
            onDismiss = { showPermPicker = false }
        )
    }

    if (showAddRule) {
        val actions = listOf(
            "command" to trUi("执行命令", "Command"),
            "read_file" to trUi("读取文件", "Read File"),
            "write_file" to trUi("写入文件", "Write File"),
            "read_url" to trUi("读取网页", "Read URL"),
            "execute_url" to trUi("浏览器访问", "Browser URL"),
            "mcp" to trUi("MCP 工具", "MCP Tool")
        )
        var action by remember { mutableStateOf("command") }
        var target by remember { mutableStateOf("") }
        AgyCompactDialog(
            onDismissRequest = { showAddRule = false },
            title = trUi("添加权限规则", "Add Permission Rule"),
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { showAddRule = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("添加", "Add"),
                    enabled = target.isNotBlank(),
                    onClick = {
                        val rule = "$action(${target.trim()})"
                        when (ruleBucket) {
                            "ask" -> onDraftChange(draft.copy(askRules = draft.askRules + rule))
                            "deny" -> onDraftChange(draft.copy(denyRules = draft.denyRules + rule))
                            else -> onDraftChange(draft.copy(allowRules = draft.allowRules + rule))
                        }
                        showAddRule = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                actions.forEach { (id, label) ->
                    val sel = action == id
                    val chipBg by animateColorAsState(
                        targetValue = if (sel) c.accent else if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
                        animationSpec = tween(140),
                        label = "permRuleChipBg"
                    )
                    val chipTxt by animateColorAsState(
                        targetValue = if (sel) c.onAccent else c.textSecondary,
                        animationSpec = tween(140),
                        label = "permRuleChipTxt"
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(chipBg)
                            .appleSpringPress(pressedScale = 0.92f) { action = id }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(label, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, color = chipTxt)
                    }
                }
            }
            AgyCompactTextField(
                value = target,
                onValueChange = { target = it },
                label = trUi("匹配目标（支持 *）", "Target pattern (*)"),
                placeholder = "git status / /sdcard/*",
                monospace = true
            )
        }
    }

    if (showAddWorkspace) {
        TextInputDialog(
            title = trUi("添加受信任工作区", "Add Trusted Workspace"),
            initial = "/sdcard",
            label = trUi("目录绝对路径", "Absolute directory path"),
            onConfirm = { p ->
                if (p.isNotBlank()) onDraftChange(draft.copy(trustedWorkspaces = (draft.trustedWorkspaces + p.trim()).distinct()))
            },
            onDismiss = { showAddWorkspace = false }
        )
    }

    if (showAccControlDialog) {
        val guardText = when {
            !autoKeepAcc -> trUi("已关闭自动守护（手动）", "Auto-restore off (Manual)")
            rootGranted == true -> trUi("ROOT 无障碍", "ROOT Accessibility")
            writeSecureGranted -> trUi("ADB 无线调试无障碍", "ADB Wireless Accessibility")
            else -> trUi("普通手动（未配置防掉线）", "Manual (no keep-alive)")
        }
        val guardColor = when {
            !autoKeepAcc -> c.textSecondary
            rootGranted == true || writeSecureGranted -> c.green
            else -> c.amber
        }
        AgyCompactDialog(
            onDismissRequest = { showAccControlDialog = false },
            title = trUi("无障碍权限检测", "Accessibility Service"),
            maxWidth = 344.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("关闭", "Close"),
                    onClick = { showAccControlDialog = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(6.dp))
                if (accEnabledNow) {
                    AgyCompactButton(
                        text = trUi("关闭无障碍", "Disable"),
                        style = AgyCompactButtonStyle.DangerTonal,
                        onClick = {
                            autoKeepAcc = false
                            prefs.autoKeepAccessibility = false
                            scope.launch {
                                val ok = DevicePermissionHelper.disableAccessibility(context)
                                localRefreshTick++
                                if (ok) {
                                    Toast.makeText(context, AppI18n.tr("已关闭无障碍服务与自动恢复", "Accessibility and auto-restore disabled"), Toast.LENGTH_SHORT).show()
                                } else {
                                    DevicePermissionHelper.openPermissionSettings(
                                        context = context,
                                        id = DevicePermissionHelper.ID_ACCESSIBILITY,
                                        currentlyGranted = true
                                    )
                                    Toast.makeText(context, AppI18n.tr("请在系统无障碍页手动关闭", "Please disable it in System Accessibility Settings"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                } else {
                    AgyCompactButton(
                        text = trUi("开启无障碍", "Enable"),
                        style = AgyCompactButtonStyle.Primary,
                        onClick = {
                            autoKeepAcc = true
                            prefs.autoKeepAccessibility = true
                            scope.launch {
                                val allowRootGrant = prefs.executionMode == ExecutionMode.ROOT || prefs.hasUsedRootMode || rootGranted == true
                                val ok = DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(context, allowRootGrant = allowRootGrant)
                                localRefreshTick++
                                if (ok) {
                                    Toast.makeText(context, AppI18n.tr("已开启无障碍服务", "Accessibility service enabled"), Toast.LENGTH_SHORT).show()
                                } else {
                                    DevicePermissionHelper.openPermissionSettings(
                                        context = context,
                                        id = DevicePermissionHelper.ID_ACCESSIBILITY,
                                        currentlyGranted = false
                                    )
                                }
                            }
                        }
                    )
                }
            }
        ) {
            val accDialogScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScrollEdgeFade(accDialogScroll)
                    .verticalScroll(accDialogScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AgyPickerWell {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(trUi("服务状态", "Service Status"), fontSize = 12.5.sp, color = c.textMuted)
                            Text(if (accEnabledNow) trUi("已开启", "On") else trUi("未开启", "Off"), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (accEnabledNow) c.green else c.amber)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(trUi("当前守护方式", "Guard Mode"), fontSize = 12.5.sp, color = c.textMuted)
                            Text(guardText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = guardColor)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(trUi("安全设置权限", "Secure Settings"), fontSize = 12.5.sp, color = c.textMuted)
                            Text(if (writeSecureGranted) trUi("已授权", "Granted") else trUi("未授权", "Not Granted"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (writeSecureGranted) c.green else c.amber)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (c.isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.042f))
                        .appleSpringPress(pressedScale = 0.98f) {
                            val next = !autoKeepAcc
                            autoKeepAcc = next
                            prefs.autoKeepAccessibility = next
                            if (next) {
                                scope.launch {
                                    val allowRootGrant = prefs.executionMode == ExecutionMode.ROOT || prefs.hasUsedRootMode || rootGranted == true
                                    DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(context, allowRootGrant = allowRootGrant)
                                    localRefreshTick++
                                }
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(trUi("掉线自动恢复", "Auto-Restore"), fontSize = 13.sp, color = c.textPrimary)
                        Text(trUi("重启后自动拉起无障碍", "Re-enable after restart"), fontSize = 11.sp, color = c.textMuted)
                    }
                    CompactSwitch(
                        checked = autoKeepAcc,
                        onCheckedChange = { enabled ->
                            autoKeepAcc = enabled
                            prefs.autoKeepAccessibility = enabled
                            if (enabled) {
                                scope.launch {
                                    val allowRootGrant = prefs.executionMode == ExecutionMode.ROOT || prefs.hasUsedRootMode || rootGranted == true
                                    DevicePermissionHelper.ensureAccessibilityEnabledViaRoot(context, allowRootGrant = allowRootGrant)
                                    localRefreshTick++
                                }
                            }
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.codeBg)
                        .padding(9.dp)
                ) {
                    Text(
                        text = DevicePermissionHelper.ADB_GRANT_SECURE_SETTINGS_CMD,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 14.5.sp,
                        color = c.textPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostActionPill(trUi("复制命令", "Copy")) {
                        copyTextToClipboard(context, DevicePermissionHelper.ADB_GRANT_SECURE_SETTINGS_CMD)
                        Toast.makeText(context, AppI18n.tr("已复制 ADB 授权命令", "Copied ADB grant command"), Toast.LENGTH_SHORT).show()
                    }
                    GhostActionPill(trUi("无线调试", "Wireless Debug")) {
                        DevicePermissionHelper.openDeveloperOptions(context)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (c.isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.042f))
                        .appleSpringPress(pressedScale = 0.98f) {
                            DevicePermissionHelper.openPermissionSettings(
                                context = context,
                                id = DevicePermissionHelper.ID_ACCESSIBILITY,
                                currentlyGranted = accEnabledNow
                            )
                        }
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(trUi("打开系统无障碍设置页", "Open System Accessibility Settings"), fontSize = 13.sp, color = c.textPrimary)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun CollapsiblePermissionCardHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    grantedCount: Int,
    totalCount: Int,
    isChecking: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val c = agyColors()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgyMotion.AppleChevronSpring,
        label = "permCardChevronRotation"
    )
    val allGranted = !isChecking && totalCount > 0 && grantedCount == totalCount
    val badgeBg = when {
        isChecking -> c.surface
        allGranted -> c.green.copy(alpha = 0.14f)
        else -> c.amber.copy(alpha = 0.14f)
    }
    val dotColor = when {
        isChecking -> Color.Transparent
        allGranted -> c.green
        else -> c.amber
    }
    val badgeTextColor = when {
        isChecking -> c.textSecondary
        allGranted -> c.green
        else -> c.amber
    }
    val badgeLabel = when {
        isChecking -> trUi("检测中", "Checking...")
        else -> trUi("已授权 $grantedCount/$totalCount", "Granted $grantedCount/$totalCount")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = c.textMuted,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (!isChecking) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Text(
                    text = badgeLabel,
                    fontSize = 11.5.sp,
                    fontWeight = if (!isChecking) FontWeight.Medium else FontWeight.Normal,
                    color = badgeTextColor,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) trUi("收起", "Collapse") else trUi("展开", "Expand"),
                tint = c.textMuted,
                modifier = Modifier.size(20.dp).rotate(chevronRotation)
            )
        }
    }
}

@Composable
private fun DevicePermissionRow(
    item: DevicePermissionItem,
    onClick: () -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = localizedPermissionTitle(item, isEn),
                fontSize = 14.5.sp,
                color = c.textPrimary
            )
            Text(
                text = localizedPermissionPurpose(item, isEn),
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = c.textMuted,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val badgeBg = when (item.granted) {
                true -> c.green.copy(alpha = 0.14f)
                false -> c.amber.copy(alpha = 0.14f)
                null -> c.surface
            }
            val dotColor = when (item.granted) {
                true -> c.green
                false -> c.amber
                null -> Color.Transparent
            }
            val badgeTextColor = when (item.granted) {
                true -> c.green
                false -> c.amber
                null -> c.textSecondary
            }
            val statusLabel = localizedPermissionStatus(item, isEn)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (item.granted != null) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Text(
                    text = statusLabel,
                    fontSize = 11.5.sp,
                    fontWeight = if (item.granted != null) FontWeight.Medium else FontWeight.Normal,
                    color = badgeTextColor,
                    maxLines = 1
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// --- Tab 2: 插件 ---

@Composable
private fun PluginsTab(
    plugins: List<PluginItem>,
    installingPluginId: String?,
    onRefresh: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onInstall: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onImport: (String) -> Unit,
    onValidate: (String, (String) -> Unit) -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    var subTab by remember { mutableIntStateOf(0) } // 0 = 插件市场, 1 = 已安装
    var searchQuery by remember { mutableStateOf("") }
    var showInstall by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showValidate by remember { mutableStateOf(false) }
    var validateResult by remember { mutableStateOf<String?>(null) }
    var confirmCompatPlugin by remember { mutableStateOf<OfficialPluginEntry?>(null) }

    val installedNames = remember(plugins) { plugins.map { it.name.lowercase() }.toSet() }
    val filteredCatalog = remember(searchQuery, isEn) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            OfficialPluginCatalog.entries
        } else {
            OfficialPluginCatalog.entries.filter { e ->
                e.displayName.contains(q, ignoreCase = true) ||
                    e.id.contains(q, ignoreCase = true) ||
                    e.category.contains(q, ignoreCase = true) ||
                    e.categoryLabel(isEn).contains(q, ignoreCase = true) ||
                    e.description.contains(q, ignoreCase = true) ||
                    e.descriptionLabel(isEn).contains(q, ignoreCase = true)
            }
        }
    }
    val groupedCatalog = remember(filteredCatalog, isEn) {
        filteredCatalog.groupBy { it.categoryLabel(isEn) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = LocalSettingsTopPadding.current,
            bottom = LocalSettingsBottomPadding.current
        )
    ) {
        // Segmented switch matching official plugin marketplace layout
        item(key = "plugins_seg") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surfaceElevated)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(
                        trUi("插件市场", "Marketplace"),
                        trUi("已安装 (${plugins.size})", "Installed (${plugins.size})")
                    ).forEachIndexed { idx, label ->
                        val sel = subTab == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) c.surface else Color.Transparent)
                                .clickable { subTab = idx }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (sel) c.textPrimary else c.textSecondary
                            )
                        }
                    }
                }
                GhostActionPill(trUi("刷新", "Refresh")) { onRefresh() }
            }
        }

        item(key = "plugins_actions") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                GhostActionPill(trUi("手动安装", "Manual")) { showInstall = true }
                GhostActionPill(trUi("导入", "Import")) { showImport = true }
                GhostActionPill(trUi("校验", "Validate")) { showValidate = true }
            }
        }

        if (subTab == 0) {
            item(key = "plugins_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(trUi("搜索官方插件...", "Search official plugins..."), fontSize = 13.sp, color = c.textMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = if (c.isDark) c.surfaceElevated.copy(alpha = 0.84f) else c.surface,
                        unfocusedContainerColor = if (c.isDark) c.surfaceElevated.copy(alpha = 0.84f) else c.surface,
                        focusedBorderColor = c.accent.copy(alpha = 0.55f),
                        unfocusedBorderColor = if (c.isDark) Color.White.copy(alpha = 0.08f) else c.border.copy(alpha = 0.72f),
                        focusedTextColor = c.textPrimary,
                        unfocusedTextColor = c.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item(key = "plugins_hint") {
                Text(
                    text = trUi(
                        "直接通过手机端 agy-bin 从官方目录 antigravity-plugins-official 拉取安装。带桌面二进制/OAuth 的插件已单独标注。",
                        "Installs from antigravity-plugins-official via on-device agy-bin. Plugins requiring desktop binaries or OAuth are labeled."
                    ),
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            if (groupedCatalog.isEmpty()) {
                item(key = "plugins_empty") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Text(trUi("没有匹配的插件", "No matching plugins"), fontSize = 13.sp, color = c.textMuted)
                    }
                }
            } else {
                groupedCatalog.forEach { (category, list) ->
                    item(key = "cat_$category") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            GroupHeader(category)
                            GroupedCard {
                                list.forEachIndexed { idx, entry ->
                                    val isInstalled = entry.id.lowercase() in installedNames
                                    val isInstalling = installingPluginId.equals(entry.id, ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = entry.displayName,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.textPrimary
                                                )
                                                if (entry.compat == PluginCompat.NEEDS_DESKTOP_OR_OAUTH) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(c.amber.copy(alpha = 0.14f))
                                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = trUi("需桌面/OAuth", "Desktop/OAuth"),
                                                            fontSize = 9.5.sp,
                                                            color = c.amber
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = entry.descriptionLabel(isEn),
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp,
                                                color = c.textMuted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        when {
                                            isInstalling -> {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(c.surfaceSubtle)
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(12.dp),
                                                        strokeWidth = 1.6.dp,
                                                        color = c.accent
                                                    )
                                                    Text(trUi("安装中", "Installing"), fontSize = 11.5.sp, color = c.textSecondary)
                                                }
                                            }
                                            isInstalled -> {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(c.green.copy(alpha = 0.14f))
                                                        .clickable { subTab = 1 }
                                                        .padding(horizontal = 10.dp, vertical = 5.5.dp)
                                                ) {
                                                    Text(trUi("已安装", "Installed"), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.green)
                                                }
                                            }
                                            else -> {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(c.accent.copy(alpha = 0.14f))
                                                        .border(0.5.dp, c.accent.copy(alpha = 0.26f), RoundedCornerShape(999.dp))
                                                        .clickable(enabled = installingPluginId == null) {
                                                            if (entry.compat == PluginCompat.NEEDS_DESKTOP_OR_OAUTH) {
                                                                confirmCompatPlugin = entry
                                                            } else {
                                                                onInstall(entry.installTarget)
                                                            }
                                                        }
                                                        .padding(horizontal = 11.dp, vertical = 5.5.dp)
                                                ) {
                                                    Text(trUi("+ 添加", "+ Add"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
                                                }
                                            }
                                        }
                                    }
                                    if (idx < list.lastIndex) Hairline()
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (plugins.isEmpty()) {
                item(key = "installed_empty") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Text(
                            trUi("当前未安装任何插件，切到「插件市场」即可一键添加", "No plugins installed yet. Switch to Marketplace to add one."),
                            fontSize = 13.sp,
                            color = c.textMuted
                        )
                    }
                }
            } else {
                item(key = "installed_card") {
                    GroupedCard {
                        plugins.forEachIndexed { idx, p ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(p.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                                        if (p.version.isNotBlank()) {
                                            Text("v${p.version}", fontSize = 11.sp, color = c.textMuted, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                    if (p.description.isNotBlank()) {
                                        Text(p.description, fontSize = 12.sp, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                CompactSwitch(checked = p.enabled, onCheckedChange = { onToggle(p.name, it) })
                                IconButton(onClick = { onUninstall(p.name) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = trUi("卸载", "Uninstall"), tint = c.red, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (idx < plugins.lastIndex) Hairline()
                        }
                    }
                }
            }
        }
    }

    confirmCompatPlugin?.let { entry ->
        AgyCompactDialog(
            onDismissRequest = { confirmCompatPlugin = null },
            title = trUi("安装「${entry.displayName}」？", "Install \"${entry.displayName}\"?"),
            maxWidth = 312.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { confirmCompatPlugin = null },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("仍要安装", "Install"),
                    onClick = {
                        val target = entry.installTarget
                        confirmCompatPlugin = null
                        onInstall(target)
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            Text(
                text = entry.noteLabel(isEn).ifBlank {
                    trUi(
                        "依赖桌面端或独立 OAuth，手机端可能不完整。",
                        "Depends on desktop binaries or standalone OAuth."
                    )
                },
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.textSecondary
            )
        }
    }

    if (showInstall) {
        TextInputDialog(
            title = trUi("安装插件", "Install Plugin"),
            initial = "",
            label = trUi("插件目录或 plugin@marketplace", "Plugin dir or plugin@marketplace"),
            placeholder = "gemini-api@antigravity-plugins-official",
            onConfirm = { if (it.isNotBlank()) onInstall(it) },
            onDismiss = { showInstall = false }
        )
    }

    if (showImport) {
        OptionPickerDialog(
            title = trUi("从其他工具导入插件", "Import Plugins"),
            options = listOf("" to trUi("自动检测", "Auto-detect"), "gemini" to "Gemini CLI", "claude" to "Claude Code"),
            selected = "",
            onSelect = { onImport(it) },
            onDismiss = { showImport = false }
        )
    }

    if (showValidate) {
        TextInputDialog(
            title = trUi("校验插件包", "Validate Plugin"),
            initial = "",
            label = trUi("插件目录、zip 路径或 URL", "Plugin dir, zip path, or URL"),
            onConfirm = { if (it.isNotBlank()) onValidate(it) { res -> validateResult = res } },
            onDismiss = { showValidate = false }
        )
    }

    validateResult?.let { res ->
        AgyCompactDialog(
            onDismissRequest = { validateResult = null },
            title = trUi("校验结果", "Validation Result"),
            footer = {
                AgyCompactButton(
                    text = trUi("关闭", "Close"),
                    onClick = { validateResult = null },
                    style = AgyCompactButtonStyle.Tonal
                )
            }
        ) {
            val pluginVerifyScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .heightIn(max = 260.dp)
                    .verticalScrollEdgeFade(pluginVerifyScroll)
                    .verticalScroll(pluginVerifyScroll)
            ) {
                Text(res, fontSize = 11.5.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace, color = c.textSecondary)
            }
        }
    }
}

// --- Tab 3: MCP ---

@Composable
private fun McpTab(
    servers: List<McpServerItem>,
    onRefresh: () -> Unit,
    onAdd: (name: String, type: String, target: String, args: String, envs: String, headers: String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit
) {
    val c = agyColors()
    var showAdd by remember { mutableStateOf(false) }

    val topPad = LocalSettingsTopPadding.current
    val bottomPad = LocalSettingsBottomPadding.current
    if (servers.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostActionPill(trUi("+ 添加 MCP 服务", "+ Add MCP Server")) { showAdd = true }
                GhostActionPill(trUi("刷新", "Refresh")) { onRefresh() }
            }
            Text(
                trUi("尚未配置任何 MCP 服务器", "No MCP servers configured"),
                fontSize = 13.5.sp,
                color = c.textMuted,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostActionPill(trUi("+ 添加 MCP 服务", "+ Add MCP Server")) { showAdd = true }
                GhostActionPill(trUi("刷新", "Refresh")) { onRefresh() }
            }
            GroupedCard {
                servers.forEachIndexed { idx, s ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(s.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(c.surfaceSubtle)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(s.type, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = c.textSecondary)
                                }
                            }
                            Text(s.target, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        CompactSwitch(checked = s.enabled, onCheckedChange = { onToggle(s.name, it) })
                        IconButton(onClick = { onRemove(s.name) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = trUi("删除", "Delete"), tint = c.red, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (idx < servers.lastIndex) Hairline()
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("http") }
        var target by remember { mutableStateOf("") }
        var args by remember { mutableStateOf("") }
        var envs by remember { mutableStateOf("") }
        var headers by remember { mutableStateOf("") }

        AgyCompactDialog(
            onDismissRequest = { showAdd = false },
            title = trUi("添加 MCP 服务器", "Add MCP Server"),
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { showAdd = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("添加", "Add"),
                    enabled = name.isNotBlank() && target.isNotBlank(),
                    onClick = {
                        onAdd(name, type, target, args, envs, headers)
                        showAdd = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgySegmentedPill(
                options = listOf("http" to trUi("HTTP 远程", "HTTP Remote"), "stdio" to trUi("Stdio 本地", "Stdio Local")),
                selected = type,
                onSelect = { type = it }
            )
            AgyCompactTextField(value = name, onValueChange = { name = it }, label = trUi("服务名称", "Server Name"))
            AgyCompactTextField(
                value = target,
                onValueChange = { target = it },
                label = if (type == "http") trUi("服务 URL", "Server URL") else trUi("可执行命令", "Command"),
                placeholder = if (type == "http") "https://example.com/mcp" else "python3",
                monospace = true
            )
            AgyAnimatedExpand(visible = type == "stdio") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgyCompactTextField(value = args, onValueChange = { args = it }, label = trUi("参数（空格分隔）", "Args"), monospace = true)
                    AgyCompactMultilineField(value = envs, onValueChange = { envs = it }, label = trUi("环境变量（KEY=VALUE）", "Env Vars"), monospace = true, minHeight = 64.dp, maxHeight = 120.dp)
                }
            }
            AgyAnimatedExpand(visible = type == "http") {
                AgyCompactMultilineField(value = headers, onValueChange = { headers = it }, label = trUi("请求头（Key: Value）", "Headers"), monospace = true, minHeight = 64.dp, maxHeight = 120.dp)
            }
        }
    }
}

// --- Tab 4: SSH ---

@Composable
private fun SshSettingsTab() {
    val c = agyColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val serversFlow = remember(context) { SshServerStore.observe(context) }
    val servers by serversFlow.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        SshClientEngine.init(context)
        SshServerStore.refresh(context)
    }

    val testingIds = remember { mutableStateMapOf<String, Boolean>() }
    val testResults = remember { mutableStateMapOf<String, SshTestResult>() }
    var showEditor by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<SshServerConfig?>(null) }
    var deletingServer by remember { mutableStateOf<SshServerConfig?>(null) }

    val topPad = LocalSettingsTopPadding.current
    val bottomPad = LocalSettingsBottomPadding.current

    if (servers.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = trUi(
                        "配置后本地 AI 可直接运维服务器，密码与私钥仅加密保存在本机",
                        "Local AI can manage configured servers. Passwords and keys are encrypted on-device."
                    ),
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    color = c.textMuted,
                    modifier = Modifier.weight(1f)
                )
                GhostActionPill(trUi("+ 添加", "+ Add")) {
                    editingServer = null
                    showEditor = true
                }
            }

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = c.textMuted.copy(alpha = 0.65f),
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = trUi("尚未添加 SSH 服务器", "No SSH servers configured"),
                    fontSize = 13.5.sp,
                    color = c.textMuted
                )
                GhostActionPill(trUi("添加 SSH 服务器", "Add SSH Server")) {
                    editingServer = null
                    showEditor = true
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = trUi(
                        "配置后本地 AI 可直接运维服务器，密码与私钥仅加密保存在本机",
                        "Local AI can manage configured servers. Passwords and keys are encrypted on-device."
                    ),
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    color = c.textMuted,
                    modifier = Modifier.weight(1f)
                )
                GhostActionPill(trUi("+ 添加", "+ Add")) {
                    editingServer = null
                    showEditor = true
                }
            }

            servers.forEach { server ->
                val isTesting = testingIds[server.id] == true
                val testRes = testResults[server.id]
                val cardBorder = if (c.isDark) Color.White.copy(alpha = 0.08f) else c.border.copy(alpha = 0.72f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.surfaceElevated)
                        .border(0.6.dp, cardBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Row 1: server name + auth type muted tag + enabled switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = server.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(c.surfaceSubtle)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (server.authType == SshAuthType.PRIVATE_KEY) {
                                    trUi("私钥", "Key")
                                } else {
                                    trUi("密码", "Password")
                                },
                                fontSize = 10.5.sp,
                                color = c.textSecondary
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        CompactSwitch(
                            checked = server.enabled,
                            onCheckedChange = { enabled ->
                                SshServerStore.setEnabled(context, server.id, enabled)
                            }
                        )
                    }

                    // Row 2: username@host:port + optional note
                    Text(
                        text = "${server.username}@${server.host}:${server.port}",
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (server.note.isNotBlank()) {
                        Text(
                            text = server.note,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            color = c.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Inline connection test feedback
                    AnimatedVisibility(
                        visible = isTesting || testRes != null,
                        enter = expandVertically(
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            expandFrom = Alignment.Top,
                            clip = true
                        ) + fadeIn(tween(150)),
                        exit = shrinkVertically(
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            shrinkTowards = Alignment.Top,
                            clip = true
                        ) + fadeOut(tween(110))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when {
                                isTesting -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.6.dp,
                                        color = c.accent
                                    )
                                    Text(
                                        text = trUi("正在测试连接…", "Testing connection…"),
                                        fontSize = 11.5.sp,
                                        color = c.textMuted
                                    )
                                }
                                testRes != null && testRes.success -> {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircleOutline,
                                        contentDescription = null,
                                        tint = c.green,
                                        modifier = Modifier.size(13.5.dp)
                                    )
                                    val infoSuffix = testRes.serverInfo.trim().takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                                    Text(
                                        text = trUi(
                                            "已连通 · ${testRes.latencyMs}ms$infoSuffix",
                                            "Connected · ${testRes.latencyMs}ms$infoSuffix"
                                        ),
                                        fontSize = 11.5.sp,
                                        color = c.green,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                testRes != null -> {
                                    val isHostKeyMismatch = testRes.error.contains("主机密钥已变更") ||
                                        testRes.error.contains("host key changed", ignoreCase = true)
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ErrorOutline,
                                                contentDescription = null,
                                                tint = c.red,
                                                modifier = Modifier.padding(top = 1.dp).size(13.5.dp)
                                            )
                                            Text(
                                                text = testRes.error.ifBlank { trUi("连接失败", "Connection failed") },
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp,
                                                color = c.red,
                                                maxLines = if (isHostKeyMismatch) 4 else 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (isHostKeyMismatch) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(c.red.copy(alpha = 0.14f))
                                                    .border(0.6.dp, c.red.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                                                    .clickable(enabled = !isTesting) {
                                                        SshServerStore.clearKnownHostFingerprint(context, server.host, server.port)
                                                        testingIds[server.id] = true
                                                        testResults.remove(server.id)
                                                        scope.launch {
                                                            val res = withContext(Dispatchers.IO) {
                                                                SshClientEngine.testConnection(server)
                                                            }
                                                            testingIds[server.id] = false
                                                            testResults[server.id] = res
                                                        }
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = trUi("重新信任主机密钥", "Re-trust host key"),
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.red
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Row 3: compact text actions
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (c.isDark) Color.White.copy(alpha = 0.065f) else c.border.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = trUi("测试连接", "Test"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isTesting) c.textMuted else c.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !isTesting) {
                                    testingIds[server.id] = true
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            SshClientEngine.testConnection(server)
                                        }
                                        testingIds[server.id] = false
                                        testResults[server.id] = res
                                    }
                                }
                                .padding(vertical = 2.dp)
                        )
                        Text(
                            text = trUi("编辑", "Edit"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    editingServer = server
                                    showEditor = true
                                }
                                .padding(vertical = 2.dp)
                        )
                        Text(
                            text = trUi("删除", "Delete"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.red,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { deletingServer = server }
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        SshServerEditorDialog(
            existing = editingServer,
            onDismiss = {
                showEditor = false
                editingServer = null
            },
            onSaved = { saved ->
                val prev = editingServer
                if (prev != null && (prev.host != saved.host || prev.port != saved.port)) {
                    val stillReferenced = servers.any {
                        it.id != prev.id &&
                            it.host.equals(prev.host, ignoreCase = true) &&
                            it.port == prev.port
                    }
                    if (!stillReferenced) {
                        SshServerStore.clearKnownHostFingerprint(context, prev.host, prev.port)
                    }
                }
                SshServerStore.upsert(context, saved)
                testResults.remove(saved.id)
                showEditor = false
                editingServer = null
            }
        )
    }

    deletingServer?.let { target ->
        AgyCompactDialog(
            onDismissRequest = { deletingServer = null },
            title = trUi("删除 SSH 服务器", "Delete SSH Server"),
            maxWidth = 312.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { deletingServer = null },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("删除", "Delete"),
                    onClick = {
                        SshServerStore.delete(context, target.id)
                        testResults.remove(target.id)
                        deletingServer = null
                    },
                    style = AgyCompactButtonStyle.DangerTonal
                )
            }
        ) {
            Text(
                text = trUi(
                    "确定要删除「${target.name}」吗？该服务器已保存的凭据会一并移除。",
                    "Delete \"${target.name}\"? Saved credentials for this server will be removed."
                ),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = c.textSecondary
            )
        }
    }
}

@Composable
private fun SshMaskedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    var revealed by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val fillBg = if (c.isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f)
    val ringColor by animateColorAsState(
        targetValue = if (focused) c.accent else Color.Transparent,
        animationSpec = tween(130),
        label = "sshMaskedRing"
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = c.textMuted,
            modifier = Modifier.padding(start = 3.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(fillBg)
                .border(1.1.dp, ringColor, RoundedCornerShape(11.dp))
                .padding(start = 11.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 12.5.sp,
                        color = c.textMuted.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textPrimary
                    ),
                    cursorBrush = SolidColor(c.accent),
                    visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable { revealed = !revealed },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (revealed) trUi("隐藏", "Hide") else trUi("显示", "Show"),
                    tint = c.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SshServerEditorDialog(
    existing: SshServerConfig?,
    onDismiss: () -> Unit,
    onSaved: (SshServerConfig) -> Unit
) {
    val c = agyColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEditing = existing != null

    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var host by remember(existing?.id) { mutableStateOf(existing?.host.orEmpty()) }
    var portText by remember(existing?.id) { mutableStateOf((existing?.port ?: 22).toString()) }
    var username by remember(existing?.id) { mutableStateOf(existing?.username.orEmpty()) }
    var authTypeName by remember(existing?.id) {
        mutableStateOf((existing?.authType ?: SshAuthType.PASSWORD).name)
    }
    var password by remember(existing?.id) { mutableStateOf("") }
    var privateKey by remember(existing?.id) { mutableStateOf("") }
    var passphrase by remember(existing?.id) { mutableStateOf("") }
    var note by remember(existing?.id) { mutableStateOf(existing?.note.orEmpty()) }
    var isTestingDraft by remember(existing?.id) { mutableStateOf(false) }
    var draftTestResult by remember(existing?.id) { mutableStateOf<SshTestResult?>(null) }

    val authType = if (authTypeName == SshAuthType.PRIVATE_KEY.name) {
        SshAuthType.PRIVATE_KEY
    } else {
        SshAuthType.PASSWORD
    }

    val keyFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > 64 * 1024) {
                            throw IllegalArgumentException(
                                AppI18n.tr("密钥文件过大（超过 64KB）", "Key file too large (>64KB)")
                            )
                        }
                        String(bytes, Charsets.UTF_8).trim()
                    } ?: ""
                }
            }
            loaded.onSuccess { text ->
                if (text.isBlank()) {
                    Toast.makeText(
                        context,
                        AppI18n.tr("所选文件为空", "Selected file is empty"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    privateKey = text
                    draftTestResult = null
                }
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.message ?: AppI18n.tr("读取密钥文件失败", "Failed to read key file"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val parsedPort = portText.trim().toIntOrNull()
    val effectivePassword = if (password.isNotEmpty()) password else existing?.password.orEmpty()
    val effectivePrivateKey = if (privateKey.isNotEmpty()) privateKey else existing?.privateKey.orEmpty()
    val effectivePassphrase = when {
        privateKey.isNotEmpty() -> passphrase
        passphrase.isNotEmpty() -> passphrase
        else -> existing?.passphrase.orEmpty()
    }
    val hasValidAuth = when (authType) {
        SshAuthType.PASSWORD -> effectivePassword.isNotEmpty()
        SshAuthType.PRIVATE_KEY -> effectivePrivateKey.isNotBlank()
    }
    val canSubmit = name.isNotBlank() &&
        host.isNotBlank() &&
        username.isNotBlank() &&
        parsedPort != null &&
        parsedPort in 1..65535 &&
        hasValidAuth

    fun buildDraftConfig(): SshServerConfig = SshServerConfig(
        id = existing?.id ?: SshServerStore.newServerId(),
        name = name.trim(),
        host = host.trim(),
        port = parsedPort ?: 22,
        username = username.trim(),
        authType = authType,
        password = if (authType == SshAuthType.PASSWORD) effectivePassword else "",
        privateKey = if (authType == SshAuthType.PRIVATE_KEY) effectivePrivateKey.trim() else "",
        passphrase = if (authType == SshAuthType.PRIVATE_KEY) effectivePassphrase else "",
        note = note.trim(),
        enabled = existing?.enabled ?: true
    )

    AgyCompactDialog(
        onDismissRequest = onDismiss,
        title = if (isEditing) trUi("编辑 SSH 服务器", "Edit SSH Server") else trUi("添加 SSH 服务器", "Add SSH Server"),
        maxWidth = 344.dp,
        footer = {
            AgyCompactButton(
                text = if (isTestingDraft) trUi("测试中…", "Testing…") else trUi("测试连接", "Test"),
                enabled = canSubmit && !isTestingDraft,
                onClick = {
                    val draftCfg = buildDraftConfig()
                    isTestingDraft = true
                    draftTestResult = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            SshClientEngine.init(context)
                            SshClientEngine.testConnection(draftCfg)
                        }
                        isTestingDraft = false
                        draftTestResult = res
                    }
                },
                style = AgyCompactButtonStyle.Tonal
            )
            Spacer(Modifier.weight(1f))
            AgyCompactButton(
                text = trUi("取消", "Cancel"),
                onClick = onDismiss,
                style = AgyCompactButtonStyle.Text
            )
            Spacer(Modifier.width(4.dp))
            AgyCompactButton(
                text = trUi("保存", "Save"),
                enabled = canSubmit && !isTestingDraft,
                onClick = { onSaved(buildDraftConfig()) },
                style = AgyCompactButtonStyle.Primary
            )
        }
    ) {
        val sshDialogScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 440.dp)
                .verticalScrollEdgeFade(sshDialogScroll)
                .verticalScroll(sshDialogScroll),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            AgyCompactTextField(
                value = name,
                onValueChange = { name = it },
                label = trUi("名称", "Name"),
                placeholder = trUi("如：生产服务器", "e.g. Prod Server")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AgyCompactTextField(
                    value = host,
                    onValueChange = {
                        host = it
                        draftTestResult = null
                    },
                    label = trUi("主机地址", "Host"),
                    placeholder = "192.168.1.10",
                    monospace = true,
                    modifier = Modifier.weight(1f)
                )
                AgyCompactTextField(
                    value = portText,
                    onValueChange = {
                        portText = it.filter(Char::isDigit).take(5)
                        draftTestResult = null
                    },
                    label = trUi("端口", "Port"),
                    placeholder = "22",
                    isNumber = true,
                    monospace = true,
                    modifier = Modifier.width(76.dp)
                )
            }
            AgyCompactTextField(
                value = username,
                onValueChange = {
                    username = it
                    draftTestResult = null
                },
                label = trUi("用户名", "Username"),
                placeholder = "root",
                monospace = true
            )
            AgySegmentedPill(
                options = listOf(
                    SshAuthType.PASSWORD.name to trUi("密码", "Password"),
                    SshAuthType.PRIVATE_KEY.name to trUi("私钥", "Private Key")
                ),
                selected = authTypeName,
                onSelect = {
                    authTypeName = it
                    draftTestResult = null
                }
            )
            AnimatedVisibility(
                visible = authType == SshAuthType.PASSWORD,
                enter = expandVertically(
                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                    expandFrom = Alignment.Top,
                    clip = true
                ) + fadeIn(tween(150)),
                exit = shrinkVertically(
                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                    shrinkTowards = Alignment.Top,
                    clip = true
                ) + fadeOut(tween(110))
            ) {
                SshMaskedField(
                    value = password,
                    onValueChange = {
                        password = it
                        draftTestResult = null
                    },
                    label = trUi("密码", "Password"),
                    placeholder = if (isEditing && !existing?.password.isNullOrEmpty()) {
                        trUi("留空保持原密码", "Leave blank to keep current password")
                    } else {
                        trUi("输入登录密码", "Enter password")
                    }
                )
            }
            AnimatedVisibility(
                visible = authType == SshAuthType.PRIVATE_KEY,
                enter = expandVertically(
                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                    expandFrom = Alignment.Top,
                    clip = true
                ) + fadeIn(tween(150)),
                exit = shrinkVertically(
                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                    shrinkTowards = Alignment.Top,
                    clip = true
                ) + fadeOut(tween(110))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = trUi("私钥内容", "Private Key"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textMuted,
                            modifier = Modifier.padding(start = 3.dp)
                        )
                        Text(
                            text = trUi("从文件导入", "Import file"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { keyFilePicker.launch(arrayOf("*/*")) }
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    AgyCompactMultilineField(
                        value = privateKey,
                        onValueChange = {
                            privateKey = it
                            draftTestResult = null
                        },
                        placeholder = if (isEditing && !existing?.privateKey.isNullOrBlank()) {
                            trUi("留空保持原私钥", "Leave blank to keep current key")
                        } else {
                            "-----BEGIN OPENSSH PRIVATE KEY-----"
                        },
                        monospace = true,
                        minHeight = 84.dp,
                        maxHeight = 140.dp
                    )
                    SshMaskedField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            draftTestResult = null
                        },
                        label = trUi("密钥口令（可选）", "Passphrase (optional)"),
                        placeholder = if (isEditing && !existing?.passphrase.isNullOrEmpty()) {
                            trUi("留空保持原口令", "Leave blank to keep current")
                        } else {
                            trUi("无口令可留空", "Optional")
                        }
                    )
                }
            }
            AgyCompactTextField(
                value = note,
                onValueChange = { note = it },
                label = trUi("备注（可选）", "Note (optional)"),
                placeholder = trUi("生产环境 / 仅查日志", "Production / logs only")
            )
            AnimatedVisibility(
                visible = isTestingDraft || draftTestResult != null,
                enter = expandVertically(
                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                    expandFrom = Alignment.Top,
                    clip = true
                ) + fadeIn(tween(150)),
                exit = shrinkVertically(
                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                    shrinkTowards = Alignment.Top,
                    clip = true
                ) + fadeOut(tween(110))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surface)
                        .border(0.6.dp, c.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    val res = draftTestResult
                    when {
                        isTestingDraft -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.6.dp,
                                color = c.accent
                            )
                            Text(
                                text = trUi("正在测试连接…", "Testing connection…"),
                                fontSize = 11.5.sp,
                                color = c.textMuted
                            )
                        }
                        res != null && res.success -> {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircleOutline,
                                contentDescription = null,
                                tint = c.green,
                                modifier = Modifier.size(14.dp)
                            )
                            val infoSuffix = res.serverInfo.trim().takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                            Text(
                                text = trUi(
                                    "已连通 · ${res.latencyMs}ms$infoSuffix",
                                    "Connected · ${res.latencyMs}ms$infoSuffix"
                                ),
                                fontSize = 11.5.sp,
                                color = c.green
                            )
                        }
                        res != null -> {
                            val isHostKeyMismatch = res.error.contains("主机密钥已变更") ||
                                res.error.contains("host key changed", ignoreCase = true)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = c.red,
                                        modifier = Modifier.padding(top = 1.dp).size(14.dp)
                                    )
                                    Text(
                                        text = res.error.ifBlank { trUi("连接失败", "Connection failed") },
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = c.red,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (isHostKeyMismatch) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.red.copy(alpha = 0.14f))
                                            .border(0.6.dp, c.red.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                                            .clickable(enabled = canSubmit && !isTestingDraft) {
                                                val draftCfg = buildDraftConfig()
                                                SshServerStore.clearKnownHostFingerprint(context, draftCfg.host, draftCfg.port)
                                                isTestingDraft = true
                                                draftTestResult = null
                                                scope.launch {
                                                    val retryRes = withContext(Dispatchers.IO) {
                                                        SshClientEngine.init(context)
                                                        SshClientEngine.testConnection(draftCfg)
                                                    }
                                                    isTestingDraft = false
                                                    draftTestResult = retryRes
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = trUi("重新信任主机密钥", "Re-trust host key"),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.red
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- Tab 5: 技能与规则 ---

@Composable
private fun SkillsAndRulesTab(
    globalRules: String,
    hooksJson: String,
    skills: List<SkillItem>,
    agents: List<AgentOption>,
    defaultAgent: String,
    onSelectDefaultAgent: (String) -> Unit,
    onFetchAgents: () -> Unit,
    onSaveGlobalRules: (String) -> Unit,
    onSaveHooksJson: (String) -> Unit,
    onRefreshSkills: () -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onSaveSkill: (String, String, Boolean) -> Unit,
    onDeleteSkill: (String, Boolean) -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    var showRulesEditor by remember { mutableStateOf(false) }
    var showHooksEditor by remember { mutableStateOf(false) }
    var showAgentPicker by remember { mutableStateOf(false) }
    var editingSkill by remember { mutableStateOf<SkillItem?>(null) }
    var creatingSkill by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = LocalSettingsTopPadding.current,
                bottom = LocalSettingsBottomPadding.current
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column {
            GroupHeader(trUi("指令、钩子与角色", "Instructions, Hooks & Agent"))
            GroupedCard {
                SettingValueRow(
                    title = trUi("全局规则 (AGENTS.md)", "Global Rules (AGENTS.md)"),
                    subtitle = if (globalRules.isBlank()) trUi("未配置", "Not Set") else trUi("${globalRules.length} 字", "${globalRules.length} chars"),
                    onClick = { showRulesEditor = true }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("生命周期钩子 (hooks.json)", "Lifecycle Hooks (hooks.json)"),
                    subtitle = if (hooksJson.trim() == "{}" || hooksJson.isBlank()) trUi("未配置", "Not Set") else trUi("已配置", "Configured"),
                    onClick = { showHooksEditor = true }
                )
                Hairline()
                SettingValueRow(
                    title = trUi("默认 Agent 角色", "Default Agent"),
                    valueText = defaultAgent.ifBlank { trUi("系统默认", "System Default") },
                    onClick = {
                        onFetchAgents()
                        showAgentPicker = true
                    }
                )
            }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GroupHeader(trUi("自定义技能 (${skills.size})", "Custom Skills (${skills.size})"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostActionPill(trUi("+ 新建", "+ New")) { creatingSkill = true }
                    GhostActionPill(trUi("刷新", "Refresh")) { onRefreshSkills() }
                }
            }
            GroupedCard {
                if (skills.isEmpty()) {
                    Text(trUi("暂无自定义技能", "No custom skills yet"), fontSize = 13.sp, color = c.textMuted, modifier = Modifier.padding(14.dp))
                } else {
                    skills.forEachIndexed { idx, sk ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingSkill = sk }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sk.name, fontSize = 14.5.sp, color = c.textPrimary)
                                if (sk.description.isNotBlank()) {
                                    Text(sk.description, fontSize = 12.sp, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            CompactSwitch(checked = sk.enabled, onCheckedChange = { onToggleSkill(sk.name, it) })
                            IconButton(onClick = { onDeleteSkill(sk.name, sk.enabled) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = trUi("删除", "Delete"), tint = c.red, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (idx < skills.lastIndex) Hairline()
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showAgentPicker) {
        OptionPickerDialog(
            title = trUi("选择默认 Agent", "Select Default Agent"),
            options = listOf("" to trUi("系统默认", "System Default")) + agents.map { it.name to it.name },
            selected = defaultAgent,
            onSelect = onSelectDefaultAgent,
            onDismiss = { showAgentPicker = false }
        )
    }

    if (showRulesEditor) {
        var text by remember(globalRules) { mutableStateOf(globalRules) }
        AgyCompactDialog(
            onDismissRequest = { showRulesEditor = false },
            title = "AGENTS.md",
            maxWidth = 360.dp,
            footer = {
                AgyCompactButton(text = trUi("取消", "Cancel"), onClick = { showRulesEditor = false }, style = AgyCompactButtonStyle.Text)
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("保存", "Save"),
                    onClick = {
                        onSaveGlobalRules(text)
                        showRulesEditor = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyCompactMultilineField(
                value = text,
                onValueChange = { text = it },
                placeholder = trUi("Markdown 全局指令", "Markdown global instructions"),
                minHeight = 200.dp,
                maxHeight = 320.dp
            )
        }
    }

    if (showHooksEditor) {
        var text by remember(hooksJson) { mutableStateOf(hooksJson) }
        AgyCompactDialog(
            onDismissRequest = { showHooksEditor = false },
            title = "hooks.json",
            maxWidth = 360.dp,
            headerTrailing = {
                GhostActionPill(trUi("空白模板", "Template")) {
                    text = "{\n  \"PreToolUse\": [],\n  \"PostToolUse\": [],\n  \"Stop\": []\n}"
                }
            },
            footer = {
                AgyCompactButton(text = trUi("取消", "Cancel"), onClick = { showHooksEditor = false }, style = AgyCompactButtonStyle.Text)
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("保存", "Save"),
                    onClick = {
                        onSaveHooksJson(text)
                        showHooksEditor = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyCompactMultilineField(
                value = text,
                onValueChange = { text = it },
                monospace = true,
                minHeight = 180.dp,
                maxHeight = 300.dp
            )
        }
    }

    editingSkill?.let { sk ->
        var content by remember(sk) { mutableStateOf(sk.content) }
        AgyCompactDialog(
            onDismissRequest = { editingSkill = null },
            title = sk.name,
            maxWidth = 360.dp,
            footer = {
                AgyCompactButton(text = trUi("取消", "Cancel"), onClick = { editingSkill = null }, style = AgyCompactButtonStyle.Text)
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("保存", "Save"),
                    onClick = {
                        onSaveSkill(sk.name, content, sk.enabled)
                        editingSkill = null
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyCompactMultilineField(
                value = content,
                onValueChange = { content = it },
                minHeight = 200.dp,
                maxHeight = 320.dp
            )
        }
    }

    if (creatingSkill) {
        var name by remember { mutableStateOf("") }
        var content by remember(isEn) {
            mutableStateOf(
                if (isEn) {
                    "---\nname: my-skill\ndescription: Describe what this skill does\n---\n\nWrite skill instructions here...\n"
                } else {
                    "---\nname: my-skill\ndescription: 简要描述技能用途\n---\n\n在这里编写技能指令...\n"
                }
            )
        }
        AgyCompactDialog(
            onDismissRequest = { creatingSkill = false },
            title = trUi("新建技能", "New Skill"),
            maxWidth = 360.dp,
            footer = {
                AgyCompactButton(text = trUi("取消", "Cancel"), onClick = { creatingSkill = false }, style = AgyCompactButtonStyle.Text)
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = trUi("创建", "Create"),
                    enabled = name.isNotBlank(),
                    onClick = {
                        onSaveSkill(name, content, true)
                        creatingSkill = false
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyCompactTextField(value = name, onValueChange = { name = it }, label = trUi("目录名", "Folder name"), placeholder = "my-skill", monospace = true)
            AgyCompactMultilineField(value = content, onValueChange = { content = it }, label = "SKILL.md", minHeight = 160.dp, maxHeight = 260.dp)
        }
    }
}

private fun maskApiKeyPreview(raw: String): String {
    val clean = raw.trim()
    return when {
        clean.length <= 8 -> "••••••••"
        else -> "${clean.take(4)}…${clean.takeLast(4)}"
    }
}

@Composable
private fun ApiKeyManagerDialog(
    activeKey: String,
    entries: List<SavedApiKeyEntry>,
    onSelectKey: (String) -> Unit,
    onAddKey: (name: String, key: String) -> Unit,
    onDeleteKey: (SavedApiKeyEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    var showAddForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newKey by remember { mutableStateOf("") }
    val addIconRot by animateFloatAsState(
        targetValue = if (showAddForm) 45f else 0f,
        animationSpec = AgyMotion.AppleChevronSpring,
        label = "apiKeyAddIconRot"
    )

    AgyCompactDialog(
        onDismissRequest = onDismiss,
        title = "Gemini API Key",
        headerTrailing = {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                    .appleSpringPress(pressedScale = 0.92f) { showAddForm = !showAddForm }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer { rotationZ = addIconRot }
                )
                Text(
                    text = if (showAddForm) trUi("收起", "Hide") else trUi("添加", "Add"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary
                )
            }
        },
        footer = {
            AnimatedVisibility(
                visible = activeKey.trim().isNotEmpty(),
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(90))
            ) {
                AgyCompactButton(
                    text = trUi("停用", "Clear"),
                    onClick = { onSelectKey("") },
                    style = AgyCompactButtonStyle.Text
                )
            }
            Spacer(Modifier.weight(1f))
            AgyCompactButton(
                text = trUi("完成", "Done"),
                onClick = onDismiss,
                style = AgyCompactButtonStyle.Primary
            )
        }
    ) {
        AgyAnimatedExpand(visible = entries.isNotEmpty()) {
            AgyPickerWell(
                maxScrollHeight = 200.dp
            ) {
                entries.forEach { entry ->
                    val isSelected = activeKey.trim() == entry.key
                    AgyPickerOptionRow(
                        selected = isSelected,
                        title = entry.name,
                        subtitle = maskApiKeyPreview(entry.key),
                        subtitleMonospace = true,
                        onClick = { onSelectKey(entry.key) },
                        trailing = {
                            IconButton(
                                onClick = { onDeleteKey(entry) },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = trUi("删除", "Delete"),
                                    tint = c.textMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    )
                }
            }
        }

        AgyAnimatedExpand(visible = showAddForm) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (c.isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.042f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AgyCompactTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = trUi("名称（可选）", "Label (optional)")
                )
                AgyCompactTextField(
                    value = newKey,
                    onValueChange = { newKey = it },
                    placeholder = "AIza...",
                    isPassword = true,
                    monospace = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    AgyCompactButton(
                        text = trUi("取消", "Cancel"),
                        onClick = {
                            newName = ""
                            newKey = ""
                            showAddForm = false
                        },
                        style = AgyCompactButtonStyle.Text
                    )
                    Spacer(Modifier.width(4.dp))
                    AgyCompactButton(
                        text = trUi("保存 Key", "Save"),
                        enabled = newKey.trim().isNotEmpty(),
                        onClick = {
                            onAddKey(newName, newKey)
                            newName = ""
                            newKey = ""
                            showAddForm = false
                        },
                        style = AgyCompactButtonStyle.Primary
                    )
                }
            }
        }
    }
}

// --- Tab 5: 账号与日志 ---

@Composable
private fun AccountAndLogsTab(
    mode: ExecutionMode,
    appUpdate: AppUpdateState,
    cliUpdate: CliUpdateState,
    accountProfile: AccountProfile,
    quotaSummary: QuotaSummary,
    savedAccounts: List<SavedGoogleAccount>,
    activeAccountId: String,
    isAddingAccount: Boolean,
    openGcpTrigger: Boolean,
    onConsumeOpenGcp: () -> Unit,
    gcpProject: String,
    gcpLocation: String,
    logs: List<String>,
    onRefreshAccountQuota: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onOpenIssues: () -> Unit,
    onMeasureStorage: suspend () -> StorageBreakdown,
    onClearStorage: (Set<CleanupCategory>, (CleanupResult) -> Unit) -> Unit,
    onOpenCliUpdate: () -> Unit,
    onLoginOAuth: (String) -> Unit,
    onAddGoogleAccount: () -> Unit,
    onCancelAddAccount: () -> Unit,
    onSwitchAccount: (id: String) -> Unit,
    onDeleteAccount: (id: String) -> Unit,
    onLogout: () -> Unit,
    onSaveGcpConfig: (String, String) -> Unit,
    onLoadChangelog: ((String) -> Unit) -> Unit,
    onRestartEngine: () -> Unit,
    onStopEngine: () -> Unit,
    onEditRawJson: (isConfig: Boolean) -> Unit
) {
    val c = agyColors()
    val isEn = isAppEn()
    val context = LocalContext.current
    var showGcpDialog by remember { mutableStateOf(false) }
    var showMoreAuth by remember { mutableStateOf(false) }
    var changelogText by remember { mutableStateOf<String?>(null) }
    var pendingDeleteAccount by remember { mutableStateOf<SavedGoogleAccount?>(null) }
    var showStorageDialog by remember { mutableStateOf(false) }
    var storageSummary by remember { mutableStateOf<StorageBreakdown?>(null) }
    val isSignedIn = accountProfile.email.isNotBlank() || accountProfile.displayName.isNotBlank()

    LaunchedEffect(mode) {
        storageSummary = onMeasureStorage()
    }

    LaunchedEffect(openGcpTrigger) {
        if (openGcpTrigger) {
            showMoreAuth = true
            showGcpDialog = true
            onConsumeOpenGcp()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = LocalSettingsTopPadding.current,
                bottom = LocalSettingsBottomPadding.current
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GroupHeader(trUi("当前账号与额度", "Account & Quota"))
                GhostActionPill(if (quotaSummary.isLoading) trUi("刷新中...", "Refreshing...") else trUi("刷新", "Refresh")) {
                    if (!quotaSummary.isLoading) onRefreshAccountQuota()
                }
            }
            GroupedCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (!isSignedIn) Modifier.clickable { onLoginOAuth("oauth-personal") } else Modifier)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    com.antigravity.mobile.ui.components.AccountAvatar(profile = accountProfile, size = 44.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = accountProfile.displayName.ifBlank {
                                    accountProfile.email.ifBlank {
                                        if (isAddingAccount) {
                                            trUi("等待新账号授权...", "Waiting for new account sign-in...")
                                        } else {
                                            trUi("未检测到已登录账号", "No signed-in account detected")
                                        }
                                    }
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (accountProfile.tierName.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accentContainer)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = accountProfile.tierName,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onAccentContainer
                                    )
                                }
                            }
                        }
                        if (accountProfile.email.isNotBlank()) {
                            Text(
                                text = accountProfile.email,
                                fontSize = 12.sp,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (isSignedIn && quotaSummary.groups.isNotEmpty()) {
                    Hairline()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        quotaSummary.groups.forEach { grp ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = grp.displayName,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.accent
                                )
                                grp.fiveHour?.let { com.antigravity.mobile.ui.components.QuotaBucketRow(it) }
                                grp.weekly?.let { com.antigravity.mobile.ui.components.QuotaBucketRow(it) }
                                grp.extraBuckets.forEach { com.antigravity.mobile.ui.components.QuotaBucketRow(it) }
                            }
                        }
                        quotaSummary.remainingCredits?.let { credits ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("AI Credits", fontSize = 12.sp, color = c.textMuted)
                                Text(
                                    text = "$credits",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = c.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        Column {
            GroupHeader(trUi("账号与认证", "Account & Auth"))
            GroupedCard {
                savedAccounts.forEach { acc ->
                    val isActive = (activeAccountId.isNotBlank() && acc.id == activeAccountId) ||
                        (isSignedIn && accountProfile.email.equals(acc.email, ignoreCase = true))
                    val displayProfile = if (isActive && isSignedIn) {
                        accountProfile
                    } else {
                        AccountProfile(
                            displayName = acc.displayName,
                            email = acc.email,
                            tierName = acc.tierName,
                            avatarUrl = acc.avatarUrl
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isActive) { onSwitchAccount(acc.id) }
                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        com.antigravity.mobile.ui.components.AccountAvatar(profile = displayProfile, size = 32.dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = acc.displayName.ifBlank { acc.email },
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (acc.tierName.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.accentContainer)
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = acc.tierName,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.onAccentContainer
                                        )
                                    }
                                }
                            }
                            Text(
                                text = acc.email,
                                fontSize = 11.5.sp,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isActive) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { pendingDeleteAccount = acc },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = trUi("删除账号", "Delete account"),
                                tint = c.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Hairline()
                }
                AgyAnimatedExpand(visible = isAddingAccount) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AnimatedEllipsisText(
                            text = trUi("等待浏览器完成授权", "Waiting for browser auth"),
                            fontSize = 12.5.sp,
                            color = c.textSecondary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        AgyCompactButton(
                            text = if (savedAccounts.isNotEmpty()) trUi("取消并切回", "Cancel & Restore") else trUi("取消", "Cancel"),
                            style = AgyCompactButtonStyle.Tonal,
                            onClick = onCancelAddAccount
                        )
                    }
                }
                AgyAnimatedExpand(visible = !isAddingAccount) {
                    SettingValueRow(
                        title = if (!isSignedIn && savedAccounts.isEmpty()) {
                            trUi("Google 账号登录", "Sign in with Google")
                        } else {
                            trUi("添加 Google 账号", "Add Google Account")
                        },
                        onClick = {
                            if (!isSignedIn && savedAccounts.isEmpty()) {
                                onLoginOAuth("oauth-personal")
                            } else {
                                onAddGoogleAccount()
                            }
                        }
                    )
                }
                if (!isSignedIn) {
                    Hairline()
                    SettingValueRow(
                        title = trUi("其他登录方式", "Other sign-in options"),
                        valueText = if (showMoreAuth) trUi("收起", "Hide") else trUi("Vertex AI / 企业版", "Vertex AI / Enterprise"),
                        chevronRotationDeg = if (showMoreAuth) 90f else 0f,
                        onClick = { showMoreAuth = !showMoreAuth }
                    )
                    AgyAnimatedExpand(visible = showMoreAuth) {
                        Column {
                            Hairline()
                            SettingValueRow(
                                title = trUi("Vertex AI / 企业版 (GCP) 配置与登录", "Vertex AI / Enterprise (GCP)"),
                                valueText = gcpProject.ifBlank { trUi("未配置", "Not Set") },
                                onClick = { showGcpDialog = true }
                            )
                        }
                    }
                } else {
                    Hairline()
                    SettingValueRow(
                        title = trUi("退出登录", "Sign Out"),
                        danger = true,
                        onClick = onLogout
                    )
                }
            }
        }

        Column {
            GroupHeader(trUi("引擎与底层文件", "Engine & Config Files"))
            GroupedCard {
                SettingValueRow(
                    title = trUi("版本与更新", "Versions & Updates"),
                    subtitle = if (cliUpdate.currentVersion.isBlank()) {
                        trUi("应用 v${appUpdate.currentVersion} · 内核未安装", "App v${appUpdate.currentVersion} · Kernel not installed")
                    } else {
                        trUi("应用 v${appUpdate.currentVersion} · 内核 v${cliUpdate.currentVersion}", "App v${appUpdate.currentVersion} · Kernel v${cliUpdate.currentVersion}")
                    },
                    valueText = when {
                        appUpdate.hasUpdate || cliUpdate.hasUpdate -> trUi("有新版本", "Update Available")
                        else -> trUi("已最新", "Up to Date")
                    },
                    onClick = onOpenCliUpdate
                )
                Hairline()
                SettingValueRow(
                    title = trUi("存储与重置", "Storage & Reset"),
                    valueText = storageSummary?.let { StorageCleanupHelper.formatBytes(it.totalBytes) } ?: "",
                    onClick = { showStorageDialog = true }
                )
                Hairline()
                SettingValueRow(title = trUi("重启 ACP 引擎", "Restart ACP Engine"), onClick = onRestartEngine)
                Hairline()
                SettingValueRow(title = trUi("停止后台引擎", "Stop Background Engine"), danger = true, onClick = onStopEngine)
                Hairline()
                SettingValueRow(title = trUi("编辑 settings.json", "Edit settings.json"), onClick = { onEditRawJson(false) })
                Hairline()
                SettingValueRow(title = trUi("编辑 config.json", "Edit config.json"), onClick = { onEditRawJson(true) })
                Hairline()
                SettingValueRow(title = trUi("查看内置 CLI 更新日志", "View Bundled CLI Changelog"), onClick = { onLoadChangelog { changelogText = it } })
            }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GroupHeader(trUi("运行日志 (${logs.size})", "Runtime Logs (${logs.size})"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GhostActionPill(trUi("复制诊断", "Copy Diagnostics")) { onCopyDiagnostics() }
                    GhostActionPill(trUi("反馈 Issue", "Report Issue")) { onOpenIssues() }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.codeBg)
                    .padding(12.dp)
            ) {
                LazyColumn(reverseLayout = true) {
                    items(logs.reversed()) { line ->
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = c.textSecondary
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    pendingDeleteAccount?.let { acc ->
        AgyCompactDialog(
            onDismissRequest = { pendingDeleteAccount = null },
            title = trUi("移除账号", "Remove Account"),
            maxWidth = 300.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    onClick = { pendingDeleteAccount = null },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(6.dp))
                AgyCompactButton(
                    text = trUi("移除", "Remove"),
                    onClick = {
                        pendingDeleteAccount = null
                        onDeleteAccount(acc.id)
                    },
                    style = AgyCompactButtonStyle.Danger
                )
            }
        ) {
            Text(
                text = trUi("移除 ${acc.email} 的本地凭据？", "Remove saved credentials for ${acc.email}?"),
                fontSize = 12.5.sp,
                color = c.textSecondary
            )
        }
    }

    if (showGcpDialog) {
        var editProject by remember(gcpProject) { mutableStateOf(gcpProject) }
        var editLocation by remember(gcpLocation) { mutableStateOf(gcpLocation) }
        AgyCompactDialog(
            onDismissRequest = { showGcpDialog = false },
            title = "Vertex AI (GCP)",
            footer = {
                AgyCompactButton(
                    text = trUi("仅保存", "Save Only"),
                    onClick = {
                        onSaveGcpConfig(editProject, editLocation)
                        showGcpDialog = false
                    },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(6.dp))
                AgyCompactButton(
                    text = trUi("保存并认证", "Save & Auth"),
                    onClick = {
                        onSaveGcpConfig(editProject, editLocation)
                        showGcpDialog = false
                        onLoginOAuth("agent-platform")
                    },
                    style = AgyCompactButtonStyle.Primary
                )
            }
        ) {
            AgyCompactTextField(
                value = editProject,
                onValueChange = { editProject = it },
                label = "GOOGLE_CLOUD_PROJECT",
                placeholder = "my-project-id"
            )
            AgyCompactTextField(
                value = editLocation,
                onValueChange = { editLocation = it },
                label = "GOOGLE_CLOUD_LOCATION",
                placeholder = "global"
            )
        }
    }

    if (showStorageDialog) {
        var breakdown by remember { mutableStateOf(storageSummary) }
        var isMeasuring by remember { mutableStateOf(breakdown == null) }
        var isClearing by remember { mutableStateOf(false) }
        val selectedCats = remember { mutableStateMapOf(CleanupCategory.CACHE to true) }

        LaunchedEffect(Unit) {
            isMeasuring = true
            val fresh = onMeasureStorage()
            breakdown = fresh
            storageSummary = fresh
            isMeasuring = false
        }

        val availCategories = remember(breakdown) {
            buildList {
                add(CleanupCategory.CACHE)
                add(CleanupCategory.SESSIONS_AND_LOGS)
                add(CleanupCategory.ACCOUNTS_AND_PREFS)
                if (breakdown?.hasRootEnv == true) add(CleanupCategory.ROOT_ENV)
                if (breakdown?.hasHotKernel == true) add(CleanupCategory.CLI_KERNEL)
            }
        }
        val activeSelected = availCategories.filter { selectedCats[it] == true }.toSet()
        val allChecked = availCategories.isNotEmpty() && activeSelected.size == availCategories.size
        val hasHeavySelection = activeSelected.any { it != CleanupCategory.CACHE }

        AgyCompactDialog(
            onDismissRequest = { if (!isClearing) showStorageDialog = false },
            title = trUi("存储与重置", "Storage & Reset"),
            maxWidth = 340.dp,
            headerTrailing = {
                GhostActionPill(
                    if (allChecked) trUi("全不选", "None") else trUi("全选", "All")
                ) {
                    val target = !allChecked
                    availCategories.forEach { selectedCats[it] = target }
                }
            },
            footer = {
                AgyCompactButton(
                    text = trUi("取消", "Cancel"),
                    enabled = !isClearing,
                    onClick = { showStorageDialog = false },
                    style = AgyCompactButtonStyle.Text
                )
                Spacer(Modifier.width(4.dp))
                AgyCompactButton(
                    text = if (isClearing) trUi("清理中...", "Clearing...") else trUi("确认清理", "Clear"),
                    enabled = activeSelected.isNotEmpty() && !isClearing && !isMeasuring,
                    style = if (hasHeavySelection) AgyCompactButtonStyle.Danger else AgyCompactButtonStyle.Primary,
                    onClick = {
                        isClearing = true
                        onClearStorage(activeSelected) { res ->
                            isClearing = false
                            if (!res.requiresRestart) {
                                showStorageDialog = false
                                storageSummary = null
                            }
                        }
                    }
                )
            }
        ) {
            AgyPickerWell {
                availCategories.forEach { cat ->
                    val checked = selectedCats[cat] == true
                    val sz = breakdown?.bytes?.get(cat)?.let { StorageCleanupHelper.formatBytes(it) }
                        ?: if (isMeasuring) "..." else "0 B"
                    val (title, sub) = when (cat) {
                        CleanupCategory.CACHE -> trUi("缓存与临时文件", "Cache & temp") to trUi("预览与运行时缓存", "Preview & tmp files")
                        CleanupCategory.SESSIONS_AND_LOGS -> trUi("历史会话与日志", "Chats & logs") to trUi("仅清理应用内部记录", "Conversations & logs")
                        CleanupCategory.ACCOUNTS_AND_PREFS -> trUi("账号、Key 与设置", "Accounts & prefs") to trUi("清理后自动重启", "Restarts after clear")
                        CleanupCategory.ROOT_ENV -> trUi("Root 环境", "Root env") to "/data/adb/agy-root"
                        CleanupCategory.CLI_KERNEL -> trUi("已下载 CLI 内核", "CLI kernel") to trUi("精简版需重新下载", "Re-download on lite")
                    }
                    AgyPickerOptionRow(
                        selected = checked,
                        title = title,
                        subtitle = "$sub · $sz",
                        subtitleMonospace = (cat == CleanupCategory.ROOT_ENV),
                        onClick = { selectedCats[cat] = !checked }
                    )
                }
            }
        }
    }

    changelogText?.let { txt ->
        AgyCompactDialog(
            onDismissRequest = { changelogText = null },
            title = trUi("CLI 更新日志", "CLI Changelog"),
            maxWidth = 360.dp,
            footer = {
                AgyCompactButton(
                    text = trUi("关闭", "Close"),
                    onClick = { changelogText = null },
                    style = AgyCompactButtonStyle.Tonal
                )
            }
        ) {
            val cliLogScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .heightIn(max = 340.dp)
                    .verticalScrollEdgeFade(cliLogScroll)
                    .verticalScroll(cliLogScroll)
            ) {
                Text(txt, fontSize = 12.sp, lineHeight = 18.sp, color = c.textSecondary)
            }
        }
    }
}

private fun particlePresetLabel(presetId: String, fallback: String, isEn: Boolean): String {
    if (!isEn) return fallback
    return when (presetId) {
        "official" -> "Official Default"
        "gemini" -> "Gemini Quad"
        "aurora" -> "Aurora Cyan"
        "sunset" -> "Sunset Glow"
        "ocean" -> "Deep Ocean"
        "mono" -> "Minimal Mono"
        "custom" -> "Custom"
        else -> fallback
    }
}

private fun themePresetLabel(id: String, dark: Boolean, fallback: String, isEn: Boolean): String {
    if (!isEn) return fallback
    return if (dark) {
        when (id) {
            "default" -> "Soft Blue"
            "oled_black" -> "Sky Blue"
            "midnight_indigo" -> "Lavender"
            "forest_night" -> "Mint Green"
            "warm_espresso" -> "Amber"
            "crimson_rose" -> "Pink"
            else -> fallback
        }
    } else {
        when (id) {
            "default" -> "Blue"
            "warm_paper" -> "Brown"
            "sakura_rose" -> "Rose"
            "mint_sage" -> "Teal Green"
            "lavender" -> "Purple"
            "mono_ink" -> "Charcoal"
            else -> fallback
        }
    }
}

private fun themePaletteSummaryLabel(dark: Boolean, palette: ModeColorPalette, isEn: Boolean): String {
    if (!isEn) return resolvePresetLabel(dark, palette)
    if (palette.isDefault) return "Default"
    val presets = if (dark) DarkThemePresets else LightThemePresets
    val preset = presets.firstOrNull { it.id == palette.presetId } ?: return "Custom"
    return themePresetLabel(preset.id, dark, preset.name, true)
}

private fun localizedPermissionTitle(item: DevicePermissionItem, isEn: Boolean): String {
    if (!isEn) return item.title
    return when (item.id) {
        "notifications" -> "Notifications"
        "promoted_notifications" -> "Super Island / Live Notifications"
        DevicePermissionHelper.ID_MICROPHONE -> "Microphone"
        DevicePermissionHelper.ID_ACCESSIBILITY -> "Accessibility Service"
        DevicePermissionHelper.ID_WRITE_SETTINGS -> "Modify System Settings"
        DevicePermissionHelper.ID_DND_POLICY -> "Do Not Disturb Access"
        "battery" -> "Unrestricted Battery (Keep-Alive)"
        "storage" -> "All Files Access"
        DevicePermissionHelper.ID_INSTALL_PACKAGES -> "Install Unknown Apps"
        "miui_autostart" -> "Autostart (HyperOS / MIUI)"
        "miui_bg_popup" -> "Background Pop-ups (HyperOS / MIUI)"
        "root" -> "ROOT Superuser"
        else -> item.title
    }
}

private fun localizedPermissionPurpose(item: DevicePermissionItem, isEn: Boolean): String {
    if (!isEn) return item.purpose
    return when (item.id) {
        "notifications" -> "Task alerts, foreground engine status, and Super Island notifications"
        "promoted_notifications" -> "Live Super Island capsule progress on status bar and lock screen"
        DevicePermissionHelper.ID_MICROPHONE -> "Overlay direct voice input (16 kHz raw audio) without stealing focus"
        DevicePermissionHelper.ID_ACCESSIBILITY -> "Standard-mode screenshots, taps, swipes, text input, and overlay pass-through"
        DevicePermissionHelper.ID_WRITE_SETTINGS -> "Adjust brightness, auto-rotate, and screen timeout directly in standard mode"
        DevicePermissionHelper.ID_DND_POLICY -> "Toggle Do Not Disturb and silent ringer mode directly in standard mode"
        "battery" -> "Prevents the system from killing the local engine during long background tasks"
        "storage" -> "Read and write workspace projects and files under /sdcard in standard mode"
        DevicePermissionHelper.ID_INSTALL_PACKAGES -> "Launch the system installer after downloading APK updates in-app"
        "miui_autostart" -> "Allows autostarting the engine and accessibility service in background"
        "miui_bg_popup" -> "Allows opening target apps, links, or the quick overlay from background tasks"
        "root" -> "System shell, virtual displays (--vd), layer screenshots (shot --app), and toggles"
        else -> item.purpose
    }
}

private fun localizedPermissionStatus(item: DevicePermissionItem, isEn: Boolean): String {
    if (!isEn) {
        return when (item.granted) {
            true -> item.grantedLabel
            false -> item.deniedLabel
            null -> item.unknownLabel
        }
    }
    return when (item.granted) {
        true -> if (item.id == DevicePermissionHelper.ID_ACCESSIBILITY) {
            when {
                item.grantedLabel.contains("ROOT") -> "On · ROOT"
                item.grantedLabel.contains("ADB") -> "On · ADB"
                else -> "On · Manual"
            }
        } else {
            "Granted"
        }
        false -> if (item.id == DevicePermissionHelper.ID_ACCESSIBILITY) "Off" else "Not Granted"
        null -> if (item.id == "root") "Checking..." else "Settings"
    }
}

@Composable
private fun TutorialTab() {
    val c = agyColors()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = LocalSettingsTopPadding.current,
                bottom = LocalSettingsBottomPadding.current
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column {
            GroupHeader(trUi("浮窗与手势", "Floating Overlay & Gestures"))
            GroupedCard {
                TutorialItemRow(
                    icon = Icons.Rounded.TouchApp,
                    title = trUi("单击顶部收放", "Single-tap Header"),
                    badge = trUi("收起 / 展开", "Toggle"),
                    desc = trUi(
                        "在展开浮窗或小胶囊状态下，单击顶部栏空白处立即零延迟切换形态。收起后小胶囊右侧会实时同步执行状态（思考中 / 执行中 / 回复中 / 回答完毕 / 就绪）。",
                        "Tap the header bar in either expanded or capsule mode to toggle immediately with zero delay. The collapsed capsule displays live task status on the right."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.OpenInFull,
                    title = trUi("双击顶部打开应用", "Double-tap Header"),
                    badge = trUi("打开主界面", "Full App"),
                    desc = trUi(
                        "已取消右上角展开图标。无论浮窗处于展开态还是小胶囊态，双击顶部栏任意空白位置即可回到完整主界面，动画会从双击点圆点展开。",
                        "The old expand button is gone. Double-tap the header bar in either expanded or capsule mode to jump into the full app with a dot reveal from your tap."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.OpenWith,
                    title = trUi("拖动、缩放与关闭", "Move, Resize & Close"),
                    desc = trUi(
                        "按住顶部栏拖动可自由挪动位置，靠近屏幕中轴会自动轻微磁吸。展开态拖动左/右/下边缘或左下/右下角可调大小。已去掉关闭图标 ×，无论小胶囊还是展开浮窗，长按顶部栏 0.75 秒（外圈出现进度环）即可关闭。",
                        "Drag the header to reposition (snaps gently near center). In expanded mode, drag edges or bottom corners to resize. The × button is removed; long-press the top header for 0.75s (perimeter progress ring) to close in either mode."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    title = trUi("常驻悬浮小胶囊与位置校准", "Always-On Capsule & Calibration"),
                    badge = trUi("无岛可用", "Universal"),
                    desc = trUi(
                        "在「常规」里开启「常驻悬浮小胶囊」后，切出应用会自动以小胶囊停留在屏幕（适合无超级岛或非小米设备，需开启无障碍）。点「自定义小胶囊位置」可在真实屏幕上拖动预设起点，横竖屏分开保存且带中轴磁吸。",
                        "Enable Always-On Floating Capsule in General to keep the compact pill visible outside the app. Use Capsule Start Position to calibrate per orientation with center-axis snapping."
                    )
                )
            }
        }

        Column {
            GroupHeader(trUi("超级岛与后台保活", "Super Island & Background"))
            GroupedCard {
                TutorialItemRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = trUi("实时超级岛状态", "Live Super Island"),
                    desc = trUi(
                        "任务运行中切回桌面会立即在超级岛显示进度与状态；开启「常驻超级岛」后待命也会保留入口，点击即可呼出浮窗。",
                        "Leaving the app during a task immediately surfaces progress on Super Island. Enable Always Show Super Island to keep a standby entry ready."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.PowerSettingsNew,
                    title = trUi("后台退出方式", "Exiting Cleanly"),
                    desc = trUi(
                        "正常切桌面会保留引擎连接继续跑任务；在最近任务列表划掉 Antigravity 卡片，会自动停止引擎、清理通知并收起浮窗。",
                        "Switching to Home keeps your task running. Swiping Antigravity away from Recents stops the engine, clears notifications, and hides the overlay."
                    )
                )
            }
        }

        Column {
            GroupHeader(trUi("语音与快捷输入", "Voice & Quick Input"))
            GroupedCard {
                TutorialItemRow(
                    icon = Icons.Rounded.Mic,
                    title = trUi("语音输入", "Voice Prompt"),
                    desc = trUi(
                        "支持在「常规」里切换「按住说话」（上滑取消）或「点击开始 / 结束录音」。浮窗和主界面均可直接发语音，不抢当前前台应用焦点。",
                        "Switch between Hold-to-Talk (slide up to cancel) and Tap-to-Toggle in General. Works inside both the main app and floating overlay."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.AttachFile,
                    title = trUi("附件与 / 斜杠指令", "Attachments & / Commands"),
                    desc = trUi(
                        "点击输入栏左侧 + 可添加图片、视频或文件；输入 / 可唤出快捷指令菜单（如 /context 查看上下文明细等）。",
                        "Tap + in the composer to attach images, videos, or files. Type / to open slash commands such as /context."
                    )
                )
            }
        }

        Column {
            GroupHeader(trUi("ROOT 与普通模式", "ROOT vs Standard Mode"))
            GroupedCard {
                TutorialItemRow(
                    icon = Icons.Rounded.Shield,
                    title = trUi("开聊前切换，开聊后锁定", "Switch Before Chatting"),
                    desc = trUi(
                        "在空白新对话页面点击右上角胶囊可切换 ROOT / 普通模式；正式开始对话后权限自动锁定，该按钮转为查看上下文详情。",
                        "Tap the top-right capsule on an empty chat to switch between ROOT and Standard. Once a chat starts, mode locks and tapping opens context details."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.VerifiedUser,
                    title = trUi("能力边界隔离", "Isolated Toolsets"),
                    desc = trUi(
                        "两种模式各自暴露权限范围内能用的工具：普通模式基于无障碍操作设备；ROOT 模式额外支持无闪烁图层截图（TaskLayerCapture）与 --vd 虚拟屏后台操作。",
                        "Each mode only exposes tools allowed by its privileges. Standard uses Accessibility; ROOT adds flicker-free layer capture and virtual display (--vd) control."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.Tune,
                    title = trUi("系统开关与设备状态", "System Control & Status"),
                    badge = trUi("全机型通用", "Cross-OEM"),
                    desc = trUi(
                        "直接喊它开手电筒、调亮度/四通道音量、开关勿扰、查电量温度、设闹钟倒计时或读写剪贴板。ROOT 模式还能直控 Wi-Fi/蓝牙/数据/飞行/NFC/定位/省电/深色；普通模式会自动打开对应系统设置面板。断网与锁屏类操作自带二次确认保护。",
                        "Ask it to toggle flashlight, brightness, 4-stream volume, DND, check battery/temps, set alarms/timers, or read/write clipboard. ROOT directly toggles Wi-Fi/BT/data/airplane/NFC/location/saver/dark mode; Standard opens the exact Settings panel. Disruptive/lock actions always require confirmation."
                    )
                )
            }
        }

        Column {
            GroupHeader(trUi("上下文与会话管理", "Context & Sessions"))
            GroupedCard {
                TutorialItemRow(
                    icon = Icons.Rounded.DonutLarge,
                    title = trUi("上下文进度外圈", "Context Progress Arc"),
                    desc = trUi(
                        "对话进行中，右上角胶囊边缘会沿 12 点钟顺时针画出已用上下文弧线（超过 75% 变琥珀色，超过 90% 变红色），未用部分不再画白底轨；点击胶囊查看详细占用。",
                        "During a chat, only the used context arc traces clockwise from 12 o'clock around the top-right capsule (amber >=75%, red >=90%). Tap for breakdown."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.PushPin,
                    title = trUi("会话置顶与工作区", "Pinning & Workspaces"),
                    desc = trUi(
                        "左侧抽屉支持按工作区分组和会话置顶；置顶后列表会平滑自动滚到最上方并短暂高亮，方便一眼找到。长按或点右侧菜单可重命名/删除。",
                        "Group chats by workspace and pin important sessions in the drawer. Pinning smoothly scrolls to the top with a brief highlight."
                    )
                )
            }
        }

        Column {
            GroupHeader(trUi("模型、扩展与存储", "Models, Extensions & Storage"))
            GroupedCard {
                TutorialItemRow(
                    icon = Icons.Rounded.Tune,
                    title = trUi("模型扫描与双模型编排", "Model Scan & Orchestrator"),
                    desc = trUi(
                        "添加自定义模型时支持一键扫描可用模型列表与 Token 上限；「常规」中也可搭配强编排模型 + 快执行模型进行双模型协同。",
                        "Scan available models and token limits when adding custom models. You can also pair a planner and executor model in General."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.Extension,
                    title = trUi("插件、MCP 与技能", "Plugins, MCP & Skills"),
                    desc = trUi(
                        "顶部标签页可管理插件、MCP 服务、全局规则、Hooks 与自定义技能；涉及引擎参数的改动点击右上角「保存并重启」生效。",
                        "Manage plugins, MCP servers, rules, hooks, and skills from the top tabs. Engine-level edits apply after tapping Save & Restart."
                    )
                )
                Hairline()
                TutorialItemRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = trUi("多账号与存储重置", "Accounts & Storage Reset"),
                    desc = trUi(
                        "在「账号与日志」中可管理多 Google 账号切换，并按类别清理缓存、会话日志、账号设置、Root 环境或已下载 CLI 内核。",
                        "Switch between multiple Google accounts and clear cache, chats, prefs, Root env, or downloaded CLI kernel by category under Account & Logs."
                    )
                )
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun TutorialItemRow(
    icon: ImageVector,
    title: String,
    desc: String,
    badge: String? = null
) {
    val c = agyColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.accentContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = c.onAccentContainer,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary
                )
                if (!badge.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(c.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                    ) {
                        Text(
                            text = badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.accent
                        )
                    }
                }
            }
            Text(
                text = desc,
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp,
                color = c.textSecondary
            )
        }
    }
}
