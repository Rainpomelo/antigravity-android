package com.antigravity.mobile.ui

import android.Manifest
import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Message
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.AppSelfBridge
import com.antigravity.mobile.core.AudioCaptureHelper
import com.antigravity.mobile.core.ChatMessage
import com.antigravity.mobile.core.ConnectionState
import com.antigravity.mobile.core.ExecutionMode
import com.antigravity.mobile.core.LiveVoicePhase
import com.antigravity.mobile.core.LiveVoiceState
import com.antigravity.mobile.core.OrchestratorModelCatalog
import com.antigravity.mobile.core.ParticleScope
import com.antigravity.mobile.core.PlanApprovalState
import com.antigravity.mobile.core.QuickPermissionPreset
import com.antigravity.mobile.core.SessionSummary
import com.antigravity.mobile.core.SlashCommand
import com.antigravity.mobile.core.SshConfirmBridge
import com.antigravity.mobile.core.SubagentRef
import com.antigravity.mobile.core.ThemeMode
import com.antigravity.mobile.core.isAppEn
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.components.*
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private val WELCOME_GREETINGS = listOf(
    "需要我为你做些什么？" to "What can I do for you?",
    "你好，今天想做些什么？" to "Hi, what would you like to work on?",
    "有什么我可以帮你的？" to "How can I help you today?",
    "今天想聊点什么？" to "What's on your mind today?",
    "今天想从哪里开始？" to "Where should we start today?",
    "准备好开始了吗？" to "Ready to get started?",
    "有什么新的想法？" to "Got any new ideas?",
    "今天有什么计划？" to "What's the plan for today?"
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MainScreen(vm: MainViewModel) {
    val c = agyColors()
    val haptic = LocalHapticFeedback.current
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settingsState by vm.settingsState.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()

    val drawerState = rememberAppleDrawerState(initialOpen = false)
    val drawerListState = rememberLazyListState()
    var recentlyPinnedSessionId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(recentlyPinnedSessionId) {
        if (recentlyPinnedSessionId != null) {
            kotlinx.coroutines.delay(900L)
            recentlyPinnedSessionId = null
        }
    }
    val scope = rememberCoroutineScope()
    val listState = key(state.currentSessionId, state.sessionLoadedVersion) {
        rememberLazyListState(initialFirstVisibleItemIndex = state.messages.size)
    }

    var inputFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val inputText = inputFieldValue.text
    val composerFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isMainResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isMainResumed = true
                    UiForegroundGuard.isMainScreenForeground.value = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isMainResumed = false
                    UiForegroundGuard.isMainScreenForeground.value = false
                }
                Lifecycle.Event.ON_STOP -> {
                    isMainResumed = false
                    UiForegroundGuard.isMainScreenForeground.value = false
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
                else -> Unit
            }
        }
        val initialResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        isMainResumed = initialResumed
        UiForegroundGuard.isMainScreenForeground.value = initialResumed
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            UiForegroundGuard.isMainScreenForeground.value = false
        }
    }
    val pendingSshConfirm by SshConfirmBridge.pendingRequest.collectAsStateWithLifecycle()
    var showModelSheet by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    var showCapsuleCalibrator by remember { mutableStateOf(false) }
    var settingsInitialTab by remember { mutableIntStateOf(0) }
    var settingsAutoOpenAction by remember { mutableStateOf<String?>(null) }
    val pendingOpenTab by AppSelfBridge.pendingOpenSettingsTab.collectAsState()
    LaunchedEffect(pendingOpenTab) {
        val tab = pendingOpenTab ?: return@LaunchedEffect
        vm.loadSettingsCenter()
        settingsInitialTab = tab.coerceIn(0, 7)
        showSettingsScreen = true
        AppSelfBridge.consumePendingOpenSettingsTab()
    }
    var showCwdDialog by remember { mutableStateOf(false) }
    var showPermissionMenu by remember { mutableStateOf(false) }
    var showComposerAddMenu by remember { mutableStateOf(false) }
    var showContextSheet by remember { mutableStateOf(false) }
    var actionSheetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var renameTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var deleteTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var showCliUpdateSheet by remember { mutableStateOf(false) }
    LaunchedEffect(state.showSignInPrompt) {
        if (state.showSignInPrompt) {
            showCliUpdateSheet = false
        }
    }
    var showAccountQuotaSheet by remember { mutableStateOf(false) }
    var inspectedSubagent by remember { mutableStateOf<SubagentRef?>(null) }
    var inspectedSlashCommand by remember { mutableStateOf<SlashCommand?>(null) }
    val expandedWorkspaces = remember { mutableStateMapOf<String, Boolean>() }

    var newChatNonce by remember { mutableIntStateOf(0) }
    var greetingIndex by remember { mutableIntStateOf(Random.nextInt(WELCOME_GREETINGS.size)) }
    var lastGreetingKey by remember { mutableStateOf<Triple<String?, Boolean, Int>?>(null) }
    val isEmptyChat = state.messages.isEmpty() && !state.isLoadingSession
    val isConversationActive = state.messages.isNotEmpty() || state.isStreaming || state.isLoadingSession
    LaunchedEffect(state.currentSessionId, isEmptyChat, newChatNonce) {
        val key = Triple(state.currentSessionId, isEmptyChat, newChatNonce)
        if (lastGreetingKey != null && isEmptyChat && key != lastGreetingKey) {
            var next = Random.nextInt(WELCOME_GREETINGS.size)
            if (WELCOME_GREETINGS.size > 1 && next == greetingIndex) {
                next = (next + 1) % WELCOME_GREETINGS.size
            }
            greetingIndex = next
        }
        lastGreetingKey = key
    }

    val activeSlashToken = remember(inputFieldValue) { extractActiveSlashToken(inputFieldValue) }
    val filteredSlashCommands = remember(activeSlashToken, state.slashCommands) {
        val token = activeSlashToken ?: return@remember emptyList()
        val q = token.query
        state.slashCommands.filter {
            q.isEmpty() ||
                it.name.contains(q, ignoreCase = true) ||
                it.description.contains(q, ignoreCase = true)
        }
    }

    fun openCliUpdateSheet() {
        showCliUpdateSheet = true
        if (state.appUpdate.latestVersion == null && !state.appUpdate.isChecking) {
            vm.checkAppUpdate()
        }
        if (state.cliUpdate.latestVersion == null && !state.cliUpdate.isChecking) {
            vm.checkCliUpdate()
        }
        vm.loadCliUpdateChangelog()
    }

    fun submitCurrentInput() {
        val txt = inputText.trim()
        when (txt) {
            "/clear" -> {
                inputFieldValue = TextFieldValue("")
                vm.newConversation()
                return
            }
        }
        if (txt.isNotEmpty() || state.attachedImages.isNotEmpty() || state.attachedFiles.isNotEmpty() || state.quotedSnippets.isNotEmpty()) {
            inputFieldValue = TextFieldValue("")
            if (state.isStreaming) {
                vm.sendSteeringMessage(txt)
            } else {
                vm.sendMessage(txt)
            }
        }
    }

    val context = LocalContext.current
    val isAudioRecording by AudioCaptureHelper.isRecording.collectAsStateWithLifecycle()
    val audioElapsedMs by AudioCaptureHelper.elapsedMs.collectAsStateWithLifecycle()
    val audioAmplitude by AudioCaptureHelper.amplitude.collectAsStateWithLifecycle()
    val liveVoice by vm.liveVoiceState.collectAsStateWithLifecycle()
    var mainComposerRecording by remember { mutableStateOf(false) }
    var pendingStartLiveVoiceAfterPerm by remember { mutableStateOf(false) }

    fun startMainComposerRecording() {
        if (liveVoice.isActive) {
            Toast.makeText(context, AppI18n.tr("请先挂断实时语音", "Hang up live voice first"), Toast.LENGTH_SHORT).show()
            return
        }
        if (state.connectionState != ConnectionState.READY) {
            Toast.makeText(context, AppI18n.tr("引擎尚未就绪，请稍候", "Engine is not ready yet"), Toast.LENGTH_SHORT).show()
            return
        }
        val res = AudioCaptureHelper.startRecording(context) { autoAudio ->
            mainComposerRecording = false
            vm.sendAudioPrompt(autoAudio)
        }
        res.onSuccess {
            mainComposerRecording = true
        }.onFailure { e ->
            mainComposerRecording = false
            Toast.makeText(context, e.message ?: AppI18n.tr("录音启动失败", "Failed to start recording"), Toast.LENGTH_SHORT).show()
        }
    }

    fun finishMainComposerRecording() {
        val res = AudioCaptureHelper.stopAndBuildWav(context)
        mainComposerRecording = false
        res.onSuccess { audio ->
            vm.sendAudioPrompt(audio)
        }.onFailure { e ->
            Toast.makeText(context, e.message ?: AppI18n.tr("说话时间太短，已取消", "Recording too short, canceled"), Toast.LENGTH_SHORT).show()
        }
    }

    fun cancelMainComposerRecording() {
        AudioCaptureHelper.cancelRecording()
        mainComposerRecording = false
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val startLive = pendingStartLiveVoiceAfterPerm
        pendingStartLiveVoiceAfterPerm = false
        if (granted) {
            if (startLive) vm.startLiveVoice() else startMainComposerRecording()
        } else {
            Toast.makeText(context, AppI18n.tr("需要麦克风权限才能语音输入", "Microphone permission is required for voice input"), Toast.LENGTH_SHORT).show()
        }
    }

    fun onMicButtonClick() {
        if (state.connectionState != ConnectionState.READY) return
        if (!AudioCaptureHelper.hasRecordPermission(context)) {
            pendingStartLiveVoiceAfterPerm = false
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startMainComposerRecording()
    }

    fun onLiveVoiceButtonClick() {
        if (liveVoice.isActive) {
            vm.stopLiveVoice()
            return
        }
        if (!AudioCaptureHelper.hasRecordPermission(context)) {
            pendingStartLiveVoiceAfterPerm = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        vm.startLiveVoice()
    }

    LaunchedEffect(isAudioRecording) {
        if (!isAudioRecording && mainComposerRecording) {
            mainComposerRecording = false
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.attachImageUri(uri, fromGallery = true)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.attachFileUri(uri, fromGallery = true)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.attachFileUri(uri)
    }

    var pendingCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (ok && uri != null) {
            vm.attachImageUri(uri, fromGallery = false)
        }
    }

    val settingsProgress by animateFloatAsState(
        targetValue = if (showSettingsScreen) 1f else 0f,
        animationSpec = AgyMotion.ApplePageSpringFloat,
        label = "settingsPushPop"
    )

    var previewRequest by remember { mutableStateOf<Pair<List<MediaPreviewItem>, Int>?>(null) }
    val mediaPreviewController = remember(vm) {
        MediaPreviewController(
            open = { items, idx ->
                if (items.isNotEmpty()) previewRequest = items to idx.coerceIn(0, items.lastIndex)
            },
            resolveFile = { path, isVideo -> vm.resolvePreviewFile(path, isVideo) }
        )
    }

    CompositionLocalProvider(LocalMediaPreviewState provides mediaPreviewController) {
    val curBanner = state.bannerMessage
    val canDismissBanner = state.connectionState == ConnectionState.READY && state.authUrl == null && curBanner != null
    val isProgressBanner = curBanner != null && (
        curBanner.contains("正在") ||
            curBanner.startsWith("Starting ") ||
            curBanner.startsWith("Syncing ") ||
            curBanner.startsWith("Signing in") ||
            curBanner.startsWith("Switching ") ||
            curBanner.startsWith("Loading ") ||
            curBanner.startsWith("Creating ") ||
            curBanner.startsWith("Checking ") ||
            curBanner.startsWith("Fetching ") ||
            curBanner.startsWith("Preparing ") ||
            curBanner.startsWith("Downloading ") ||
            curBanner.startsWith("Installing ")
        )
    LaunchedEffect(curBanner, state.connectionState, state.authUrl) {
        if (canDismissBanner && !isProgressBanner) {
            kotlinx.coroutines.delay(6_000L)
            vm.dismissBanner()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(canDismissBanner, isProgressBanner) {
                if (canDismissBanner && !isProgressBanner) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        vm.dismissBanner()
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (settingsProgress > 0.001f) {
                        translationX = -size.width * 0.22f * settingsProgress
                        val s = 1f - 0.045f * settingsProgress
                        scaleX = s
                        scaleY = s
                    }
                }
        ) {
    val lastMsgKey = state.messages.lastOrNull()?.let {
        when (it) {
            is ChatMessage.UserMessage -> it.id + it.text.length
            is ChatMessage.AssistantMessage -> it.id + it.blocks.sumOf { b -> b.toString().length }
        }
    }
    val curLastUserMsgId = state.messages.lastOrNull { it is ChatMessage.UserMessage }?.id
    var followBottom by remember(state.currentSessionId, state.sessionLoadedVersion) { mutableStateOf(true) }
    var lastSeenUserMsgId by remember(state.currentSessionId, state.sessionLoadedVersion) { mutableStateOf(curLastUserMsgId) }
    var settledLoadedKey by remember { mutableStateOf<Pair<String?, Int>?>(null) }

    val isUserDraggingList by listState.interactionSource.collectIsDraggedAsState()
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollFwd) ->
                if (scrolling && !isProgrammaticScroll) {
                    followBottom = !canScrollFwd
                }
            }
    }

    LaunchedEffect(state.currentSessionId, state.sessionLoadedVersion, state.messages.size, lastMsgKey, curLastUserMsgId) {
        if (state.isLoadingSession || state.messages.isEmpty()) return@LaunchedEffect
        val loadedKey = state.currentSessionId to state.sessionLoadedVersion
        if (settledLoadedKey != loadedKey) {
            settledLoadedKey = loadedKey
            lastSeenUserMsgId = curLastUserMsgId
            followBottom = true
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(state.messages.size)
            } finally {
                isProgrammaticScroll = false
            }
        } else if (curLastUserMsgId != null && curLastUserMsgId != lastSeenUserMsgId) {
            lastSeenUserMsgId = curLastUserMsgId
            followBottom = true
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(state.messages.size)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    val isSmoothScrollActive = state.isStreaming || liveVoice.isActive
    var smoothScrollTail by remember { mutableStateOf(false) }
    LaunchedEffect(isSmoothScrollActive) {
        if (isSmoothScrollActive) {
            smoothScrollTail = true
        } else {
            kotlinx.coroutines.delay(550L)
            smoothScrollTail = false
        }
    }
    LaunchedEffect(followBottom, isSmoothScrollActive, smoothScrollTail, state.isLoadingSession, listState) {
        if (!followBottom || state.isLoadingSession || (!isSmoothScrollActive && !smoothScrollTail)) return@LaunchedEffect
        var lastFrameNs = 0L
        while (true) {
            var dtSec = 0.016f
            withFrameNanos { ns ->
                if (lastFrameNs != 0L) {
                    dtSec = ((ns - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastFrameNs = ns
            }
            if (isUserDraggingList || !followBottom) continue
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total <= 0) continue
            val lastVis = info.visibleItemsInfo.lastOrNull() ?: continue
            if (lastVis.index >= total - 1) {
                val overflowPx = (lastVis.offset + lastVis.size - info.viewportEndOffset).toFloat()
                if (overflowPx > 0.75f) {
                    val factor = 1f - kotlin.math.exp(-14f * dtSec)
                    val step = maxOf(1.5f, overflowPx * factor).coerceAtMost(overflowPx)
                    isProgrammaticScroll = true
                    try {
                        listState.scrollBy(step)
                    } finally {
                        isProgrammaticScroll = false
                    }
                }
            } else {
                val step = maxOf(24f, info.viewportSize.height * 0.28f * (dtSec / 0.016f))
                isProgrammaticScroll = true
                try {
                    listState.scrollBy(step)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    val isEn = isAppEn()
    val defaultModelLabel = trUi("默认模型", "Default model")
    val notSignedInLabel = trUi("未登录", "Not signed in")
    val currentModelName = remember(
        state.connectionState,
        state.suppressBootCapsule,
        state.configOptions,
        state.orchestratorPlanner,
        settingsState.availableModels,
        defaultModelLabel,
        notSignedInLabel
    ) {
        if (state.connectionState == ConnectionState.AUTH_REQUIRED ||
            (state.connectionState == ConnectionState.CONNECTING && state.suppressBootCapsule)
        ) {
            return@remember notSignedInLabel
        }
        val modelOpt = state.configOptions.firstOrNull {
            it.category == "model" || it.id.contains("model", ignoreCase = true)
        }
        when {
            modelOpt != null && OrchestratorModelCatalog.isOrchestratorModel(modelOpt.currentValue) -> {
                val base = OrchestratorModelCatalog.resolvePlannerBase(modelOpt.currentValue, state.orchestratorPlanner)
                val eff = OrchestratorModelCatalog.resolvePlannerEffort(state.orchestratorPlanner, base, settingsState.availableModels)
                "Orchestrator · ${OrchestratorModelCatalog.formatModelWithEffort("$base-$eff", "", compact = true, availableModels = settingsState.availableModels)}"
            }
            else -> modelOpt?.choices?.firstOrNull { it.value == modelOpt.currentValue }?.name
                ?: modelOpt?.currentValue?.takeIf { it.isNotBlank() }
                ?: defaultModelLabel
        }
    }

    val statusDotColor = when (state.connectionState) {
        ConnectionState.READY -> c.green
        ConnectionState.CONNECTING -> if (state.suppressBootCapsule) c.red else c.amber
        ConnectionState.AUTH_REQUIRED, ConnectionState.ERROR -> c.red
        ConnectionState.DISCONNECTED -> c.textMuted
    }

    val isDarkTheme = when (state.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val glassBackdrop = rememberSoftGlassBackdropState()
    val mainSelectionToolbarHost = remember { SelectionToolbarOverlayState() }

    AppleSpringDrawer(
        drawerState = drawerState,
        drawerWidth = 292.dp,
        drawerContainerColor = c.surface,
        drawerCornerRadius = 24.dp,
        gesturesEnabled = !showSettingsScreen && !state.sideQuestion.isOpen,
        floating = false,
        enableGlassBlur = true,
        backdropTickProvider = { glassBackdrop.particleFrameTick },
        drawerContent = {
                val drawerRefreshSpin = remember { Animatable(0f) }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    // Header: brand + bare borderless refresh icon
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GeminiSparkleIcon(size = 18.dp)
                            Text(
                                "Antigravity",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.3).sp,
                                color = c.textPrimary
                            )
                        }
                        val refreshInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .applePressScale(refreshInteraction, pressedScale = 0.86f)
                                .clickable(
                                    interactionSource = refreshInteraction,
                                    indication = null
                                ) {
                                    vm.refreshSessions()
                                    scope.launch {
                                        drawerRefreshSpin.snapTo(0f)
                                        drawerRefreshSpin.animateTo(
                                            targetValue = 360f,
                                            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = trUi("刷新", "Refresh"),
                                tint = c.textMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = drawerRefreshSpin.value }
                            )
                        }
                    }

                    // Two bare borderless navigation rows
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .appleSpringPress(pressedScale = 0.97f) {
                                    newChatNonce++
                                    vm.newConversation()
                                    scope.launch { drawerState.close() }
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(17.dp))
                            Text(
                                trUi("新对话", "New chat"),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                                maxLines = 1
                            )
                        }

                        val cwdLabel = state.workspaceCwd.trimEnd('/').substringAfterLast('/').ifEmpty { state.workspaceCwd }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .appleSpringPress(pressedScale = 0.97f) { showCwdDialog = true }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(17.dp))
                                Text(
                                    trUi("工作区", "Workspace"),
                                    fontSize = 14.5.sp,
                                    color = c.textPrimary.copy(alpha = 0.9f),
                                    maxLines = 1
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.widthIn(max = 140.dp)
                            ) {
                                Text(
                                    text = cwdLabel,
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = c.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (state.additionalDirs.isNotEmpty()) {
                                    Text(
                                        text = "+${state.additionalDirs.size}",
                                        fontSize = 11.sp,
                                        color = c.textMuted.copy(alpha = 0.72f)
                                    )
                                }
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = c.textMuted.copy(alpha = 0.6f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Quiet list heading
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            trUi("近期对话", "Recent"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textMuted.copy(alpha = 0.78f)
                        )
                        Text(
                            text = if (state.groupSessionsByWorkspace) trUi("按目录", "Grouped") else trUi("全部", "All"),
                            fontSize = 12.sp,
                            color = c.textMuted.copy(alpha = 0.72f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { vm.toggleGroupSessionsByWorkspace() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    val defaultWsLabel = trUi("默认工作区", "Default workspace")
                    val drawerTopFade by animateFloatAsState(
                        targetValue = if (drawerListState.canScrollBackward) 1f else 0f,
                        animationSpec = tween(140),
                        label = "drawerTopFade"
                    )
                    val drawerBotFade by animateFloatAsState(
                        targetValue = if (drawerListState.canScrollForward) 1f else 0f,
                        animationSpec = tween(140),
                        label = "drawerBotFade"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                val fadePx = 18.dp.toPx()
                                if (size.height > fadePx) {
                                    if (drawerTopFade > 0.01f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Black.copy(alpha = 1f - drawerTopFade), Color.Black),
                                                startY = 0f,
                                                endY = fadePx
                                            ),
                                            topLeft = Offset.Zero,
                                            size = Size(size.width, fadePx),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                    if (drawerBotFade > 0.01f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - drawerBotFade)),
                                                startY = size.height - fadePx,
                                                endY = size.height
                                            ),
                                            topLeft = Offset(0f, size.height - fadePx),
                                            size = Size(size.width, fadePx),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                }
                            }
                    ) {
                        LazyColumn(
                            state = drawerListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            if (state.sessions.isEmpty()) {
                                item {
                                    Text(
                                        text = trUi("暂无历史对话", "No conversations yet"),
                                        fontSize = 13.sp,
                                        color = c.textMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp)
                                    )
                                }
                            } else if (state.groupSessionsByWorkspace) {
                                val pinnedList = state.sessions.filter { it.isPinned }
                                if (pinnedList.isNotEmpty()) {
                                    item(key = "hdr_pinned") {
                                        Text(
                                            text = trUi("已置顶", "Pinned"),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textMuted.copy(alpha = 0.72f),
                                            modifier = Modifier
                                                .animateItem(
                                                    fadeInSpec = tween(220),
                                                    fadeOutSpec = tween(160),
                                                    placementSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                                                )
                                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp)
                                        )
                                    }
                                    items(pinnedList, key = { "pin_${it.sessionId}" }) { s ->
                                        val highlightBg by animateColorAsState(
                                            targetValue = if (s.sessionId == recentlyPinnedSessionId) c.accent.copy(alpha = 0.14f) else Color.Transparent,
                                            animationSpec = tween(durationMillis = if (s.sessionId == recentlyPinnedSessionId) 180 else 520),
                                            label = "pinRowHighlight"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateItem(
                                                    fadeInSpec = tween(220),
                                                    fadeOutSpec = tween(160),
                                                    placementSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                                                )
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(highlightBg)
                                        ) {
                                            DrawerSessionRow(
                                                session = s,
                                                selected = s.sessionId == state.currentSessionId,
                                                showCwdSubtitle = true,
                                                isLiveVoice = s.sessionId in state.liveVoiceSessionIds,
                                                isRunning = s.sessionId in state.runningSessionIds,
                                                isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                                onClick = {
                                                    vm.openSession(s)
                                                    scope.launch { drawerState.close() }
                                                },
                                                onLongClick = { actionSheetSession = s }
                                            )
                                        }
                                    }
                                }

                                val unpinnedList = state.sessions.filterNot { it.isPinned }
                                val groups = unpinnedList
                                    .groupBy { it.cwd.ifBlank { defaultWsLabel } }
                                    .entries
                                    .sortedWith(
                                        compareByDescending<Map.Entry<String, List<SessionSummary>>> { it.key == state.workspaceCwd }
                                            .thenByDescending { it.value.size }
                                    )

                                if (groups.size == 1) {
                                    items(groups.first().value, key = { "single_${it.sessionId}" }) { s ->
                                        DrawerSessionRow(
                                            session = s,
                                            selected = s.sessionId == state.currentSessionId,
                                            showCwdSubtitle = false,
                                            isLiveVoice = s.sessionId in state.liveVoiceSessionIds,
                                            isRunning = s.sessionId in state.runningSessionIds,
                                            isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                            onClick = {
                                                vm.openSession(s)
                                                scope.launch { drawerState.close() }
                                            },
                                            onLongClick = { actionSheetSession = s }
                                        )
                                    }
                                } else {
                                    groups.forEach { (cwdPath, groupList) ->
                                        val isExpanded = expandedWorkspaces[cwdPath] ?: (cwdPath == state.workspaceCwd || groups.size <= 3)
                                        item(key = "wshdr_$cwdPath") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { expandedWorkspaces[cwdPath] = !isExpanded }
                                                    .padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.FolderOpen,
                                                        contentDescription = null,
                                                        tint = c.textMuted.copy(alpha = 0.72f),
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = cwdPath.substringAfterLast('/').ifEmpty { cwdPath },
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = c.textMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    val wsHasLiveVoice = groupList.any { it.sessionId in state.liveVoiceSessionIds }
                                                    val wsHasRunning = !wsHasLiveVoice && groupList.any { it.sessionId in state.runningSessionIds }
                                                    val wsHasUnread = !wsHasLiveVoice && !wsHasRunning && groupList.any { it.sessionId in state.unreadCompletedSessionIds }
                                                    SessionStatusIndicator(
                                                        isLiveVoice = wsHasLiveVoice,
                                                        isRunning = wsHasRunning,
                                                        isUnreadCompleted = wsHasUnread,
                                                        compact = true
                                                    )
                                                    Text(
                                                        text = "${groupList.size}",
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = c.textMuted.copy(alpha = 0.62f)
                                                    )
                                                    val wsChevronRot by animateFloatAsState(
                                                        targetValue = if (isExpanded) 180f else 0f,
                                                        animationSpec = AgyMotion.AppleChevronSpring,
                                                        label = "wsChevronRot"
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Rounded.ExpandMore,
                                                        contentDescription = null,
                                                        tint = c.textMuted.copy(alpha = 0.62f),
                                                        modifier = Modifier
                                                            .size(14.dp)
                                                            .graphicsLayer { rotationZ = wsChevronRot }
                                                    )
                                                }
                                            }
                                        }
                                        item(key = "ws_body_$cwdPath") {
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = isExpanded,
                                                enter = expandVertically(
                                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                                    expandFrom = Alignment.Top,
                                                    clip = true
                                                ) + fadeIn(tween(130)),
                                                exit = shrinkVertically(
                                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                                    shrinkTowards = Alignment.Top,
                                                    clip = true
                                                ) + fadeOut(tween(100))
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 1.dp, bottom = 2.dp),
                                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                                ) {
                                                    groupList.forEach { s ->
                                                        DrawerSessionRow(
                                                            session = s,
                                                            selected = s.sessionId == state.currentSessionId,
                                                            showCwdSubtitle = false,
                                                            isLiveVoice = s.sessionId in state.liveVoiceSessionIds,
                                                            isRunning = s.sessionId in state.runningSessionIds,
                                                            isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                                            onClick = {
                                                                vm.openSession(s)
                                                                scope.launch { drawerState.close() }
                                                            },
                                                            onLongClick = { actionSheetSession = s }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(state.sessions, key = { "flat_${it.sessionId}" }) { s ->
                                    val highlightBg by animateColorAsState(
                                        targetValue = if (s.sessionId == recentlyPinnedSessionId) c.accent.copy(alpha = 0.14f) else Color.Transparent,
                                        animationSpec = tween(durationMillis = if (s.sessionId == recentlyPinnedSessionId) 180 else 520),
                                        label = "flatPinRowHighlight"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                fadeInSpec = tween(220),
                                                fadeOutSpec = tween(160),
                                                placementSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                                            )
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(highlightBg)
                                    ) {
                                        DrawerSessionRow(
                                            session = s,
                                            selected = s.sessionId == state.currentSessionId,
                                            showCwdSubtitle = true,
                                            isLiveVoice = s.sessionId in state.liveVoiceSessionIds,
                                            isRunning = s.sessionId in state.runningSessionIds,
                                            isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                            onClick = {
                                                vm.openSession(s)
                                                scope.launch { drawerState.close() }
                                            },
                                            onLongClick = { actionSheetSession = s }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Minimal single-row bottom footer (account + bare Updates & Settings icons)
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (isDarkTheme) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                    )
                    val isSignedInDrawer = state.accountProfile.email.isNotBlank() || state.accountProfile.displayName.isNotBlank()
                    val isAccountLoadingDrawer = !isSignedInDrawer &&
                        (state.quotaSummary.isLoading || state.connectionState == ConnectionState.CONNECTING)
                    val hasAnyUpdate = state.cliUpdate.hasUpdate || state.appUpdate.hasUpdate

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp, start = 4.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .appleSpringPress(pressedScale = 0.97f) {
                                    scope.launch { drawerState.close() }
                                    if (isSignedInDrawer || isAccountLoadingDrawer) {
                                        vm.refreshAccountAndQuota(force = false)
                                        showAccountQuotaSheet = true
                                    } else {
                                        vm.requestOpenSignInPrompt()
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AccountAvatar(profile = state.accountProfile, size = 34.dp)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                val accountTitle = state.accountProfile.displayName.ifBlank {
                                    state.accountProfile.email.ifBlank {
                                        if (state.quotaSummary.isLoading || state.connectionState == ConnectionState.CONNECTING) {
                                            trUi("读取账号中...", "Loading account...")
                                        } else {
                                            trUi("未登录", "Not signed in")
                                        }
                                    }
                                }
                                val tierSuffix = state.accountProfile.tierName
                                    .takeIf { it.isNotBlank() }
                                    ?.let { " · ${shortTierBadge(it)}" }
                                    .orEmpty()
                                Text(
                                    text = buildAnnotatedString {
                                        append(accountTitle)
                                        if (tierSuffix.isNotEmpty()) {
                                            withStyle(
                                                SpanStyle(
                                                    color = c.textMuted,
                                                    fontWeight = FontWeight.Normal,
                                                    fontSize = 11.5.sp
                                                )
                                            ) {
                                                append(tierSuffix)
                                            }
                                        }
                                    },
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (state.quotaSummary.groups.isNotEmpty()) {
                                    val compactQuotas = state.quotaSummary.groups.take(2).mapNotNull { grp ->
                                        val pct = listOfNotNull(
                                            grp.fiveHour?.remainingPercent,
                                            grp.weekly?.remainingPercent
                                        ).minOrNull() ?: return@mapNotNull null
                                        val shortName = when (grp.groupName.trim().lowercase()) {
                                            "gemini models" -> "Gemini"
                                            "claude and gpt models" -> "Claude"
                                            else -> grp.displayName
                                        }
                                        shortName to pct
                                    }
                                    if (compactQuotas.isNotEmpty()) {
                                        val minPct = compactQuotas.minOf { it.second }
                                        val qColor = when {
                                            minPct <= 15 -> c.red
                                            minPct <= 25 -> c.amber
                                            else -> c.textMuted
                                        }
                                        Text(
                                            text = compactQuotas.joinToString(" · ") { "${it.first} ${it.second}%" },
                                            fontSize = 11.sp,
                                            color = qColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else if (state.quotaSummary.isLoading) {
                                    AnimatedEllipsisText(
                                        text = trUi("读取额度中...", "Loading quota..."),
                                        fontSize = 11.sp,
                                        color = c.textMuted
                                    )
                                } else if (state.accountProfile.email.isNotBlank()) {
                                    Text(
                                        text = state.accountProfile.email,
                                        fontSize = 11.sp,
                                        color = c.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .appleSpringPress(pressedScale = 0.88f) { openCliUpdateSheet() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Update,
                                contentDescription = trUi("版本更新", "Updates"),
                                tint = if (hasAnyUpdate) c.textPrimary else c.textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                            if (hasAnyUpdate) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 7.dp, end = 7.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(c.accent)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .appleSpringPress(pressedScale = 0.88f) {
                                    scope.launch { drawerState.close() }
                                    vm.loadSettingsCenter()
                                    settingsInitialTab = 0
                                    showSettingsScreen = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = trUi("设置", "Settings"),
                                tint = c.textSecondary,
                                modifier = Modifier.size(19.5.dp)
                            )
                        }
                    }
                }
        }
    ) {
        val showParticles = !showSettingsScreen && settingsProgress < 0.95f && when (state.particleConfig.scope) {
            ParticleScope.OFF -> false
            ParticleScope.WELCOME_ONLY -> isEmptyChat
            ParticleScope.ALL_CHAT -> true
        }
        val particleAlpha by animateFloatAsState(
            targetValue = if (!showParticles) 0f else if (isEmptyChat) 1f else state.particleConfig.chatAlpha,
            animationSpec = tween(durationMillis = 320),
            label = "particleBgAlpha"
        )
        val particleTouch = remember { ParticleTouchController() }
        var containerSize by remember { mutableStateOf(IntSize.Zero) }

        LaunchedEffect(c.bg, isDarkTheme, particleAlpha > 0.01f) {
            glassBackdrop.notifyParticleFrame()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.bg)
                .onSizeChanged { containerSize = it }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val first = ev.changes.firstOrNull()
                            if (first != null && containerSize.width > 0 && containerSize.height > 0) {
                                val isDown = ev.changes.any { it.pressed }
                                particleTouch.update(
                                    nx = first.position.x / containerSize.width.toFloat(),
                                    ny = first.position.y / containerSize.height.toFloat(),
                                    isDown = isDown
                                )
                            }
                        }
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .softGlassParticleSource(glassBackdrop)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(c.bg)
                )
                if (particleAlpha > 0.01f) {
                    AntigravityParticlesLayer(
                        isDark = isDarkTheme,
                        config = state.particleConfig,
                        alpha = particleAlpha,
                        touchController = particleTouch,
                        onFrameUpdated = { glassBackdrop.notifyParticleFrame() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            var mainOverlayBoundsInWindow by remember { mutableStateOf(Rect.Zero) }
            var modelPillBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
            var composerCardBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
            var permBtnBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
            val modeVal = state.currentModeId.ifBlank {
                state.configOptions.firstOrNull { it.id == "mode" || it.category == "mode" }?.currentValue.orEmpty()
            }.lowercase()
            val activePreset = when {
                modeVal.contains("plan") -> QuickPermissionPreset.PLAN
                !state.autoApprove && modeVal.contains("accept") -> QuickPermissionPreset.ACCEPT_EDITS
                !state.autoApprove -> QuickPermissionPreset.DEFAULT
                else -> QuickPermissionPreset.TURBO
            }
            fun presetIcon(p: QuickPermissionPreset) = when (p) {
                QuickPermissionPreset.TURBO -> Icons.Rounded.Bolt
                QuickPermissionPreset.DEFAULT -> Icons.Rounded.Lock
                QuickPermissionPreset.ACCEPT_EDITS -> Icons.Rounded.EditNote
                QuickPermissionPreset.PLAN -> Icons.Rounded.Visibility
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { mainOverlayBoundsInWindow = it.boundsInWindow() }
            ) {
                val orientation = LocalConfiguration.current.orientation
                val rawStatusTopDp = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
                var stableStatusTopDp by remember(orientation) { mutableStateOf(rawStatusTopDp) }
                if (rawStatusTopDp > 0.dp) {
                    stableStatusTopDp = rawStatusTopDp
                }
                val statusTopDp = if (rawStatusTopDp > 0.dp) rawStatusTopDp else stableStatusTopDp
                val topBarClearanceDp = statusTopDp + 64.dp

                // Main content area (backdrop source) + floating Liquid Glass composer overlay
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(this).toDp() }
                    val rawNavBottomDp = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp() }
                    var stableNavBottomDp by remember(orientation) { mutableStateOf(rawNavBottomDp) }
                    if (rawNavBottomDp > 0.dp) {
                        stableNavBottomDp = rawNavBottomDp
                    }
                    val navBottomDp = if (rawNavBottomDp > 0.dp) rawNavBottomDp else stableNavBottomDp
                    val emptyRestingSpace by animateDpAsState(
                        targetValue = if (isEmptyChat) (maxHeight * 0.34f).coerceAtLeast(0.dp) else 0.dp,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 290f),
                        label = "composerEmptyRestingSpace"
                    )
                    val imeLift = if (isEmptyChat && imeBottomDp > 0.dp) imeBottomDp + 8.dp else imeBottomDp
                    val bottomSpacerHeight = maxOf(emptyRestingSpace + navBottomDp, imeLift)

                    var composerCardHeightPx by remember { mutableIntStateOf(0) }
                    var bottomOverlayTotalHeightPx by remember { mutableIntStateOf(0) }
                    val composerCardHeightDp = if (composerCardHeightPx > 0) {
                        with(density) { composerCardHeightPx.toDp() }
                    } else if (!isEmptyChat) {
                        62.dp
                    } else {
                        124.dp
                    }
                    val bottomOverlayTotalHeightDp = if (bottomOverlayTotalHeightPx > 0) {
                        with(density) { bottomOverlayTotalHeightPx.toDp() }
                    } else {
                        composerCardHeightDp + bottomSpacerHeight
                    }

                    LaunchedEffect(bottomOverlayTotalHeightPx, imeBottomDp) {
                        if (followBottom && !listState.isScrollInProgress && state.messages.isNotEmpty() && !state.isLoadingSession) {
                            listState.scrollToItem(state.messages.size)
                        }
                    }

                    val chatVisualMode = when {
                        state.isLoadingSession -> 0
                        isEmptyChat -> 1
                        else -> 2
                    }

                    // Layer 2: Backdrop source — strictly messages/empty state (composer floats above outside this layer)
                    CompositionLocalProvider(LocalSelectionToolbarHost provides mainSelectionToolbarHost) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .softGlassBackdropSource(glassBackdrop)
                    ) {
                        AnimatedContent(
                            targetState = chatVisualMode,
                            transitionSpec = {
                                (fadeIn(tween(180)) + scaleIn(
                                    initialScale = 0.96f,
                                    animationSpec = AgyMotion.AppleTabScaleSpring
                                )) togetherWith (fadeOut(tween(130)) + scaleOut(
                                    targetScale = 0.97f,
                                    animationSpec = tween(140)
                                ))
                            },
                            label = "chatModeTransition",
                            modifier = Modifier.fillMaxSize()
                        ) { mode ->
                            when (mode) {
                                0 -> Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = topBarClearanceDp, bottom = composerCardHeightDp + bottomSpacerHeight),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.dp,
                                        color = c.accent
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = trUi("正在加载历史消息...", "Loading history..."),
                                        fontSize = 13.sp,
                                        color = c.textMuted
                                    )
                                }
                                1 -> {
                                    val emptyBottomPad by animateDpAsState(
                                        targetValue = maxOf(
                                            composerCardHeightDp + bottomSpacerHeight,
                                            bottomOverlayTotalHeightDp
                                        ) + if (liveVoice.phase != LiveVoicePhase.IDLE) 12.dp else 0.dp,
                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 400f),
                                        label = "emptyStateBottomPad"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(top = topBarClearanceDp, bottom = emptyBottomPad)
                                    ) {
                                        MinimalEmptyState(
                                            greetingIndex = greetingIndex,
                                            isReady = state.connectionState == ConnectionState.READY ||
                                                state.connectionState == ConnectionState.AUTH_REQUIRED ||
                                                (state.connectionState == ConnectionState.CONNECTING && state.suppressBootCapsule),
                                            replayNonce = newChatNonce
                                        )
                                    }
                                }
                                else -> {
                                    val canRetryNow = state.connectionState == ConnectionState.READY && !state.isStreaming
                                    val lastAssistantId = state.messages.lastOrNull { it is ChatMessage.AssistantMessage }?.id
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = topBarClearanceDp + 6.dp,
                                            bottom = bottomOverlayTotalHeightDp + 12.dp
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(18.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(state.messages, key = { it.id }) { msg ->
                                            when (msg) {
                                                is ChatMessage.UserMessage -> UserMessageBubble(
                                                    msg = msg,
                                                    onQuote = { text ->
                                                        vm.addQuotedSnippet(text, "user")
                                                        runCatching { composerFocusRequester.requestFocus() }
                                                        keyboardController?.show()
                                                    },
                                                    onSideAsk = { sel, ctx ->
                                                        vm.openSideQuestion(sel, ctx)
                                                    }
                                                )
                                                is ChatMessage.AssistantMessage -> AssistantMessageCard(
                                                    msg = msg,
                                                    canRetry = canRetryNow,
                                                    onRetry = { vm.retryAssistantMessage(msg.id) },
                                                    autoExpandThinking = state.autoExpandThinking,
                                                    executionMode = state.mode,
                                                    sessionId = state.currentSessionId,
                                                    isLiveStreamingVoice = liveVoice.isActive && msg.id == lastAssistantId,
                                                    liveFocusText = if (msg.id == lastAssistantId && msg.isStreaming) state.focusText else "",
                                                    onInspectSubagent = { inspectedSubagent = it },
                                                    onQuote = { text ->
                                                        vm.addQuotedSnippet(text, "assistant")
                                                        runCatching { composerFocusRequester.requestFocus() }
                                                        keyboardController?.show()
                                                    },
                                                    onSideAsk = { sel, ctx ->
                                                        vm.openSideQuestion(sel, ctx)
                                                    }
                                                )
                                            }
                                        }
                                        item(key = "__chat_bottom_anchor__") {
                                            Spacer(Modifier.height(1.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }

                    // Layer 3: Floating bottom overlay (elicitation, slash menu, Liquid Glass composer)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .onSizeChanged { bottomOverlayTotalHeightPx = it.height }
                    ) {

                    // Non-blocking elicitation card inline above composer so chat above remains scrollable
                    var cachedElicitation by remember { mutableStateOf<com.antigravity.mobile.core.ElicitationRequest?>(null) }
                    LaunchedEffect(state.pendingElicitation) {
                        if (state.pendingElicitation != null) cachedElicitation = state.pendingElicitation
                    }
                    AnimatedVisibility(
                        visible = state.pendingElicitation != null,
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, expandFrom = Alignment.Top, clip = true) + fadeIn(tween(150)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, shrinkTowards = Alignment.Top, clip = true) + fadeOut(tween(110))
                    ) {
                        val activeReq = state.pendingElicitation ?: cachedElicitation
                        activeReq?.let { req ->
                            ElicitationComposerCard(
                                req = req,
                                onSubmit = { content -> vm.respondElicitation("accept", content) },
                                onCancel = { vm.respondElicitation("cancel", null) },
                                backdrop = glassBackdrop,
                                isDark = isDarkTheme,
                                baseBg = c.bg
                            )
                        }
                    }

                    // Plan approval card (Approve & Run / Revise) when /plan completes or requests approval
                    var cachedPlanApproval by remember { mutableStateOf<PlanApprovalState?>(null) }
                    LaunchedEffect(state.pendingPlanApproval) {
                        if (state.pendingPlanApproval != null) cachedPlanApproval = state.pendingPlanApproval
                    }
                    AnimatedVisibility(
                        visible = state.pendingPlanApproval != null,
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, expandFrom = Alignment.Top, clip = true) + fadeIn(tween(150)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, shrinkTowards = Alignment.Top, clip = true) + fadeOut(tween(110))
                    ) {
                        val activeApproval = state.pendingPlanApproval ?: cachedPlanApproval
                        activeApproval?.let { approval ->
                            PlanApprovalCard(
                                summary = approval.summary,
                                onApprove = { vm.approvePlanAndExecute() },
                                onRevise = { vm.dismissPlanApproval() }
                            )
                        }
                    }

                    // Slash commands auto-popup (only when typing /...)
                    AnimatedVisibility(
                        visible = filteredSlashCommands.isNotEmpty(),
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, expandFrom = Alignment.Top, clip = true) + fadeIn(tween(140)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, shrinkTowards = Alignment.Top, clip = true) + fadeOut(tween(110))
                    ) {
                        val slashListState = rememberLazyListState()
                        val sTopFade by animateFloatAsState(
                            targetValue = if (slashListState.canScrollBackward) 1f else 0f,
                            animationSpec = tween(140),
                            label = "slashPopupTopFade"
                        )
                        val sBotFade by animateFloatAsState(
                            targetValue = if (slashListState.canScrollForward) 1f else 0f,
                            animationSpec = tween(140),
                            label = "slashPopupBotFade"
                        )
                        HyperSoftGlassSurface(
                            backdrop = glassBackdrop,
                            isDark = isDarkTheme,
                            baseBg = c.bg,
                            shape = RoundedCornerShape(20.dp),
                            cornerRadiusDp = 20.dp,
                            blurRadiusDp = 8.5.dp,
                            bodyVeilBoost = if (isDarkTheme) 0.16f else 0.18f,
                            lensRefraction = 0.55f,
                            contentAlignment = Alignment.TopStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            LazyColumn(
                                state = slashListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 188.dp)
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        val h = size.height
                                        if (h > 4f) {
                                            val fadePx = 16.dp.toPx().coerceAtMost(h * 0.28f)
                                            if (sTopFade > 0.01f) {
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        listOf(Color.Black.copy(alpha = 1f - sTopFade), Color.Black),
                                                        startY = 0f,
                                                        endY = fadePx
                                                    ),
                                                    topLeft = Offset.Zero,
                                                    size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                                                    blendMode = BlendMode.DstIn
                                                )
                                            }
                                            if (sBotFade > 0.01f) {
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        listOf(Color.Black, Color.Black.copy(alpha = 1f - sBotFade)),
                                                        startY = h - fadePx,
                                                        endY = h
                                                    ),
                                                    topLeft = Offset(0f, h - fadePx),
                                                    size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                                                    blendMode = BlendMode.DstIn
                                                )
                                            }
                                        }
                                    }
                            ) {
                                items(filteredSlashCommands) { cmd ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    val token = activeSlashToken
                                                    if (token != null) {
                                                        val cur = inputFieldValue.text
                                                        val safeStart = token.startIndex.coerceIn(0, cur.length)
                                                        val safeEnd = token.endIndex.coerceIn(safeStart, cur.length)
                                                        val prefix = cur.substring(0, safeStart)
                                                        val suffix = cur.substring(safeEnd)
                                                        val insertion = if (suffix.isNotEmpty() && suffix[0].isWhitespace()) {
                                                            "/${cmd.name}"
                                                        } else {
                                                            "/${cmd.name} "
                                                        }
                                                        val next = prefix + insertion + suffix
                                                        val nextCursor = prefix.length + insertion.length
                                                        inputFieldValue = TextFieldValue(next, TextRange(nextCursor))
                                                    } else {
                                                        val next = "/${cmd.name} "
                                                        inputFieldValue = TextFieldValue(next, TextRange(next.length))
                                                    }
                                                },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    inspectedSlashCommand = cmd
                                                }
                                            )
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("/${cmd.name}", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.accent, fontFamily = FontFamily.Monospace)
                                        Text(cmd.description, fontSize = 12.5.sp, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    val isCompactComposer = !isEmptyChat
                    val isMainRecording = mainComposerRecording && isAudioRecording
                    var isComposerFocused by remember { mutableStateOf(false) }
                    LaunchedEffect(isMainRecording) {
                        if (isMainRecording) isComposerFocused = false
                    }
                    val focusGlow by animateFloatAsState(
                        targetValue = if (isComposerFocused) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f),
                        label = "composerFocusGlow"
                    )
                    val composerCornerDp by animateDpAsState(
                        targetValue = if (isCompactComposer) 24.dp else 26.dp,
                        animationSpec = spring(dampingRatio = 0.74f, stiffness = 360f),
                        label = "composerCornerRadius"
                    )

                    // Compact Live Voice call bar above composer
                    AnimatedVisibility(
                        visible = liveVoice.phase != LiveVoicePhase.IDLE,
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                            slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)) { it / 3 } +
                            fadeIn(tween(180)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                            fadeOut(tween(140))
                    ) {
                        var voiceElapsedSec by remember(liveVoice.startedAtMs) { mutableIntStateOf(0) }
                        LaunchedEffect(liveVoice.isActive, liveVoice.startedAtMs) {
                            while (liveVoice.isActive && liveVoice.startedAtMs > 0L) {
                                voiceElapsedSec = ((System.currentTimeMillis() - liveVoice.startedAtMs) / 1000L).toInt().coerceAtLeast(0)
                                kotlinx.coroutines.delay(1000L)
                            }
                        }
                        val isError = liveVoice.phase == LiveVoicePhase.ERROR
                        val dotColor by animateColorAsState(
                            targetValue = when (liveVoice.phase) {
                                LiveVoicePhase.CONNECTING -> c.amber
                                LiveVoicePhase.LISTENING -> c.accent
                                LiveVoicePhase.USER_SPEAKING -> c.accent
                                LiveVoicePhase.THINKING -> c.amber
                                LiveVoicePhase.SPEAKING -> c.green
                                LiveVoicePhase.ERROR -> c.red
                                LiveVoicePhase.IDLE -> c.textMuted
                            },
                            animationSpec = tween(220),
                            label = "liveVoiceDotColor"
                        )
                        val waveAmp = if (liveVoice.phase == LiveVoicePhase.SPEAKING) liveVoice.aiAmplitude else liveVoice.userAmplitude
                        HyperSoftGlassSurface(
                            backdrop = glassBackdrop,
                            isDark = isDarkTheme,
                            baseBg = c.bg,
                            shape = RoundedCornerShape(22.dp),
                            cornerRadiusDp = 22.dp,
                            blurRadiusDp = 7.5.dp,
                            accentTint = if (isError) Color(0xFFEA4335) else null,
                            accentStrength = if (isError) 0.14f else 0f,
                            bodyVeilBoost = if (isDarkTheme) 0.14f else 0.16f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                if (isError) {
                                    Text(
                                        text = liveVoice.errorMessage ?: trUi("实时语音已断开", "Live voice disconnected"),
                                        fontSize = 12.5.sp,
                                        color = c.red,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.surfaceSubtle)
                                            .appleSpringPress(pressedScale = 0.92f) { onLiveVoiceButtonClick() }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(trUi("重试", "Retry"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(c.surfaceSubtle)
                                            .appleSpringPress(pressedScale = 0.88f) { vm.dismissLiveVoiceError() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = trUi("关闭", "Dismiss"), tint = c.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { vm.focusActiveLiveVoiceSession() }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Text(
                                                text = liveVoice.phaseLabel(isEn),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = c.textPrimary,
                                                maxLines = 1
                                            )
                                            val mm = voiceElapsedSec / 60
                                            val ss = voiceElapsedSec % 60
                                            Text(
                                                text = "%02d:%02d".format(mm, ss),
                                                fontSize = 11.5.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = c.textMuted,
                                                maxLines = 1
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                                modifier = Modifier.height(14.dp)
                                            ) {
                                                listOf(0.45f, 0.85f, 1.0f, 0.72f, 0.4f).forEach { w ->
                                                    val targetH = (3.5f + 10.5f * (waveAmp * w).coerceIn(0f, 1f)).dp
                                                    val animH by animateDpAsState(
                                                        targetValue = targetH,
                                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                                                        label = "liveVoiceWaveBar"
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .width(2.5.dp)
                                                            .height(animH)
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(dotColor.copy(alpha = 0.88f))
                                                    )
                                                }
                                            }
                                        }
                                        val voiceSub = if (liveVoice.isMuted) {
                                            trUi("已静音", "Muted")
                                        } else {
                                            liveVoice.voiceName.ifBlank { state.liveVoiceSpeaker.ifBlank { "Fola" } }
                                        }
                                        Text(
                                            text = voiceSub,
                                            fontSize = 10.5.sp,
                                            color = if (liveVoice.isMuted) c.red else c.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    HyperSoftGlassSurface(
                                        backdrop = glassBackdrop,
                                        isDark = isDarkTheme,
                                        baseBg = c.bg,
                                        shape = CircleShape,
                                        cornerRadiusDp = 17.dp,
                                        blurRadiusDp = 7.5.dp,
                                        showAmbientShadow = false,
                                        bodyVeilBoost = if (isDarkTheme) 0.14f else 0.16f,
                                        accentTint = if (liveVoice.isMuted) Color(0xFFEA4335) else null,
                                        accentStrength = if (liveVoice.isMuted) 0.22f else 0f,
                                        onClick = { vm.toggleLiveVoiceMute() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (liveVoice.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                            contentDescription = if (liveVoice.isMuted) trUi("取消静音", "Unmute") else trUi("静音", "Mute"),
                                            tint = if (liveVoice.isMuted) Color(0xFFEA4335) else c.textPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    HyperSoftGlassSurface(
                                        backdrop = glassBackdrop,
                                        isDark = isDarkTheme,
                                        baseBg = c.bg,
                                        shape = CircleShape,
                                        cornerRadiusDp = 17.dp,
                                        blurRadiusDp = 7.5.dp,
                                        showAmbientShadow = false,
                                        bodyVeilBoost = if (isDarkTheme) 0.14f else 0.16f,
                                        onClick = { vm.toggleLiveVoiceSpeaker() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (liveVoice.isSpeakerOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.PhoneInTalk,
                                            contentDescription = if (liveVoice.isSpeakerOn) trUi("扬声器", "Speaker") else trUi("听筒", "Earpiece"),
                                            tint = c.textPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFEA4335))
                                            .appleSpringPress(pressedScale = 0.88f) { vm.stopLiveVoice() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CallEnd,
                                            contentDescription = trUi("挂断", "Hang up"),
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Minimal /plan mode indicator bar right above the composer
                    AnimatedVisibility(
                        visible = state.currentModeId.contains("plan", ignoreCase = true),
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, expandFrom = Alignment.Top, clip = true) + fadeIn(tween(150)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring, shrinkTowards = Alignment.Top, clip = true) + fadeOut(tween(110))
                    ) {
                        PlanModeBanner(onExit = { vm.exitPlanMode() })
                    }

                    // Floating Liquid Glass Composer unified with top bar pills
                    HyperSoftGlassSurface(
                        backdrop = glassBackdrop,
                        isDark = isDarkTheme,
                        baseBg = c.bg,
                        shape = RoundedCornerShape(composerCornerDp),
                        cornerRadiusDp = composerCornerDp,
                        blurRadiusDp = 7.5.dp,
                        highlightGlow = focusGlow * 0.78f,
                        bodyVeilBoost = if (isDarkTheme) 0.14f else 0.16f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .onSizeChanged { composerCardHeightPx = it.height }
                            .onGloballyPositioned { composerCardBoundsInWindow = it.boundsInWindow() }
                    ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = AgyMotion.AppleExpandSizeSpring)
                    ) {
                ComposerQuoteStrip(
                    quotes = state.quotedSnippets,
                    onRemove = vm::removeQuotedSnippet,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp)
                )
                if (state.attachedFiles.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(state.attachedFiles) { idx, f ->
                            val sizeSuffix = if (f.sizeBytes >= 1024L * 1024L) {
                                String.format(java.util.Locale.US, " · %.1fMB", f.sizeBytes / (1024.0 * 1024.0))
                            } else if (f.sizeBytes >= 1024L) {
                                String.format(java.util.Locale.US, " · %.0fKB", f.sizeBytes / 1024.0)
                            } else ""
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.surfaceSubtle)
                                    .clickable {
                                        if (f.isVideo && f.localPath.isNotBlank()) {
                                            mediaPreviewController.open(
                                                listOf(
                                                    MediaPreviewItem.VideoSource(
                                                        pathOrUri = f.localPath,
                                                        title = f.name,
                                                        mimeType = f.mimeType,
                                                        alreadyInGallery = f.fromGallery
                                                    )
                                                ),
                                                0
                                            )
                                        } else {
                                            vm.removeAttachedFile(idx)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (f.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = c.accent,
                                    modifier = Modifier.size(13.5.dp)
                                )
                                Text(
                                    text = "${f.name}$sizeSuffix",
                                    fontSize = 12.sp,
                                    color = c.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = trUi("移除", "Remove"),
                                    tint = c.textMuted,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { vm.removeAttachedFile(idx) }
                                )
                            }
                        }
                    }
                }

                if (state.attachedImages.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(state.attachedImages) { idx, img ->
                            Box(modifier = Modifier.size(58.dp)) {
                                val bmp = remember(img.previewBytes) {
                                    BitmapFactory.decodeByteArray(img.previewBytes, 0, img.previewBytes.size)?.asImageBitmap()
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = trUi("点击预览图片", "Preview image"),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(14.dp))
                                            .appleSpringPress(pressedScale = 0.92f) {
                                                val items = state.attachedImages.mapIndexed { i, att ->
                                                    MediaPreviewItem.ImageBytes(
                                                        bytes = att.previewBytes,
                                                        title = AppI18n.tr("待发送图片 ${i + 1}", "Image ${i + 1}"),
                                                        mimeType = att.mimeType,
                                                        alreadyInGallery = att.fromGallery
                                                    )
                                                }
                                                mediaPreviewController.open(items, idx)
                                            }
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .clickable { vm.removeAttachedImage(idx) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                                }
                            }
                        }
                    }
                }

                val hasDraftInput = inputText.isNotBlank() ||
                    state.attachedImages.isNotEmpty() ||
                    state.attachedFiles.isNotEmpty() ||
                    state.quotedSnippets.isNotEmpty()
                val canSend = state.connectionState == ConnectionState.READY && hasDraftInput
                val isEngineReady = state.connectionState == ConnectionState.READY

                @Composable
                fun ComposerAddMenuControl(btnSize: androidx.compose.ui.unit.Dp) {
                    Box(contentAlignment = Alignment.BottomStart) {
                        val addBtnRotation by animateFloatAsState(
                            targetValue = if (showComposerAddMenu) 45f else 0f,
                            animationSpec = AgyMotion.AppleChevronSpring,
                            label = "composerAddPlusRot"
                        )
                        val addBtnInteraction = remember { MutableInteractionSource() }
                        IconButton(
                            onClick = {
                                val next = !showComposerAddMenu
                                showComposerAddMenu = next
                                if (next) {
                                    showModelSheet = false
                                    showPermissionMenu = false
                                }
                            },
                            interactionSource = addBtnInteraction,
                            modifier = Modifier
                                .size(btnSize)
                                .applePressScale(addBtnInteraction, pressedScale = 0.86f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = trUi("添加或操作", "Add or commands"),
                                tint = if (showComposerAddMenu) c.textPrimary else c.textSecondary,
                                modifier = Modifier
                                    .size(21.dp)
                                    .graphicsLayer { rotationZ = addBtnRotation }
                            )
                        }
                    }
                }

                @Composable
                fun ContextRingControl(compact: Boolean) {
                    if (isEmptyChat && state.contextUsedTokens == 0L) return
                    if (state.showContextIndicator && (state.connectionState == ConnectionState.READY || state.contextMaxTokens > 0L)) {
                        val fraction = if (state.contextMaxTokens > 0L) {
                            (state.contextUsedTokens.toFloat() / state.contextMaxTokens.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val pct = (fraction * 100f).toInt().coerceIn(0, 100)
                        val ringColor = when {
                            pct >= 90 -> c.red
                            pct >= 75 -> c.amber
                            else -> c.accent
                        }
                        val pctTextColor = when {
                            pct >= 90 -> c.red
                            pct >= 75 -> c.amber
                            else -> c.textSecondary
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .appleSpringPress(pressedScale = 0.90f) { showContextSheet = true }
                                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
                        ) {
                            val trackColor = c.borderStrong.copy(alpha = 0.55f)
                            Canvas(modifier = Modifier.size(if (compact) 13.dp else 15.dp)) {
                                val strokeWidth = (if (compact) 1.8.dp else 2.dp).toPx()
                                drawArc(
                                    color = trackColor,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = strokeWidth)
                                )
                                if (fraction > 0f) {
                                    drawArc(
                                        color = ringColor,
                                        startAngle = -90f,
                                        sweepAngle = 360f * fraction,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Text(
                                text = "$pct%",
                                fontSize = if (compact) 11.sp else 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                                color = pctTextColor
                            )
                        }
                    }
                }

                @Composable
                fun PermissionMenuControl(compact: Boolean) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        val permChevronRot by animateFloatAsState(
                            targetValue = if (showPermissionMenu) 180f else 0f,
                            animationSpec = AgyMotion.AppleChevronSpring,
                            label = "permChevronRot"
                        )
                        Row(
                            modifier = Modifier
                                .onGloballyPositioned { permBtnBoundsInWindow = it.boundsInWindow() }
                                .clip(RoundedCornerShape(12.dp))
                                .appleSpringPress(
                                    pressedScale = 0.90f,
                                    enabled = !state.isSwitchingMode
                                ) {
                                    val next = !showPermissionMenu
                                    showPermissionMenu = next
                                    if (next) {
                                        showModelSheet = false
                                        showComposerAddMenu = false
                                    }
                                }
                                .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 4.dp)
                        ) {
                            Icon(
                                imageVector = presetIcon(activePreset),
                                contentDescription = activePreset.label(isEn),
                                tint = if (activePreset == QuickPermissionPreset.TURBO) c.accent else c.textSecondary,
                                modifier = Modifier.size(if (compact) 16.dp else 14.dp)
                            )
                            if (!compact) {
                                Text(
                                    text = activePreset.label(isEn),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textSecondary,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = c.textMuted,
                                modifier = Modifier
                                    .size(if (compact) 13.dp else 15.dp)
                                    .graphicsLayer { rotationZ = permChevronRot }
                            )
                        }
                    }
                }

                @Composable
                fun SendOrStopControl(btnSize: androidx.compose.ui.unit.Dp) {
                    val iconSize = if (btnSize < 38.dp) 18.dp else 20.dp
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AnimatedContent(
                            targetState = hasDraftInput,
                            transitionSpec = {
                                (scaleIn(AgyMotion.SpringSnappy, initialScale = 0.76f) + fadeIn(tween(150))) togetherWith
                                    (scaleOut(tween(110), targetScale = 0.76f) + fadeOut(tween(100)))
                            },
                            label = "composerMicSendSwitch"
                        ) { showSend ->
                            if (showSend) {
                                Box(
                                    modifier = Modifier
                                        .size(btnSize)
                                        .alpha(if (canSend) 1f else 0.45f)
                                        .clip(CircleShape)
                                        .background(if (canSend) c.accent else c.surfaceSubtle)
                                        .appleSpringPress(pressedScale = 0.88f, enabled = canSend) { submitCurrentInput() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowUpward,
                                        contentDescription = if (state.isStreaming) trUi("插话引导", "Steer") else trUi("发送", "Send"),
                                        tint = if (canSend) c.onAccent else c.textMuted,
                                        modifier = Modifier.size(iconSize)
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    HyperSoftGlassSurface(
                                        backdrop = glassBackdrop,
                                        isDark = isDarkTheme,
                                        baseBg = c.bg,
                                        shape = CircleShape,
                                        cornerRadiusDp = btnSize / 2,
                                        blurRadiusDp = 7.5.dp,
                                        showAmbientShadow = false,
                                        bodyVeilBoost = if (isDarkTheme) 0.14f else 0.16f,
                                        enabled = isEngineReady,
                                        onClick = { onMicButtonClick() },
                                        modifier = Modifier
                                            .size(btnSize)
                                            .alpha(if (isEngineReady || liveVoice.isActive) 1f else 0.45f)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Mic,
                                            contentDescription = trUi("语音输入", "Voice input"),
                                            tint = if (isEngineReady) c.textPrimary else c.textMuted,
                                            modifier = Modifier.size(iconSize)
                                        )
                                    }
                                    HyperSoftGlassSurface(
                                        backdrop = glassBackdrop,
                                        isDark = isDarkTheme,
                                        baseBg = c.bg,
                                        shape = CircleShape,
                                        cornerRadiusDp = btnSize / 2,
                                        blurRadiusDp = 7.5.dp,
                                        showAmbientShadow = false,
                                        bodyVeilBoost = if (isDarkTheme) 0.14f else 0.16f,
                                        accentTint = if (liveVoice.isActive) c.accent else null,
                                        accentStrength = if (liveVoice.isActive) 0.22f else 0f,
                                        onClick = { onLiveVoiceButtonClick() },
                                        modifier = Modifier
                                            .size(btnSize)
                                            .alpha(if (isEngineReady || liveVoice.isActive) 1f else 0.6f)
                                    ) {
                                        Icon(
                                            Icons.Rounded.GraphicEq,
                                            contentDescription = if (liveVoice.isActive) trUi("挂断实时语音", "Hang up live voice") else trUi("实时语音", "Live voice"),
                                            tint = if (liveVoice.isActive) c.accent else c.textPrimary,
                                            modifier = Modifier.size(iconSize)
                                        )
                                    }
                                }
                            }
                        }
                        if (state.isStreaming) {
                            Box(
                                modifier = Modifier
                                    .size(btnSize)
                                    .clip(CircleShape)
                                    .background(c.redBg)
                                    .appleSpringPress(pressedScale = 0.88f) { vm.cancelGeneration() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = trUi("停止", "Stop"), tint = c.red, modifier = Modifier.size(iconSize))
                            }
                        }
                    }
                }

                @Composable
                fun RecordingComposerBar(btnSize: androidx.compose.ui.unit.Dp, horizontalPad: androidx.compose.ui.unit.Dp, verticalPad: androidx.compose.ui.unit.Dp) {
                    val iconSize = if (btnSize < 38.dp) 18.dp else 20.dp
                    val amp = audioAmplitude.coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPad, vertical = verticalPad),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(btnSize)
                                .clip(CircleShape)
                                .background(c.surfaceSubtle)
                                .appleSpringPress(pressedScale = 0.88f) { cancelMainComposerRecording() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = trUi("取消录音", "Cancel recording"),
                                tint = c.textSecondary,
                                modifier = Modifier.size(iconSize)
                            )
                        }
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(c.red)
                            )
                            Text(
                                text = trUi("正在录音", "Recording") + " ${AudioCaptureHelper.formatDuration(audioElapsedMs)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                                color = c.textPrimary,
                                maxLines = 1
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.height(18.dp)
                            ) {
                                listOf(0.45f, 0.85f, 1.0f, 0.72f, 0.4f).forEach { weight ->
                                    val barH = (4f + 13f * (amp * weight).coerceIn(0f, 1f)).dp
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(barH)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.accent.copy(alpha = 0.75f))
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(btnSize)
                                .clip(CircleShape)
                                .background(c.accent)
                                .appleSpringPress(pressedScale = 0.88f) { finishMainComposerRecording() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = trUi("发送语音", "Send voice"),
                                tint = c.onAccent,
                                modifier = Modifier.size(iconSize)
                            )
                        }
                    }
                }

                val composerBodyMode = when {
                    isMainRecording -> 0
                    isCompactComposer -> 1
                    else -> 2
                }
                AnimatedContent(
                    targetState = composerBodyMode,
                    transitionSpec = {
                        ((fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.985f)) togetherWith
                            fadeOut(tween(110))) using SizeTransform(clip = false)
                    },
                    label = "composerBodyMode"
                ) { bodyMode ->
                    when (bodyMode) {
                        0 -> RecordingComposerBar(
                            btnSize = if (isCompactComposer) 36.dp else 38.dp,
                            horizontalPad = if (isCompactComposer) 7.dp else 8.dp,
                            verticalPad = if (isCompactComposer) 6.dp else 8.dp
                        )
                        1 -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ComposerAddMenuControl(btnSize = 36.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                AnimatedCaretTextField(
                                    value = inputFieldValue,
                                    onValueChange = { inputFieldValue = it },
                                    textStyle = TextStyle(
                                        fontSize = 15.5.sp,
                                        lineHeight = 22.sp,
                                        color = c.textPrimary
                                    ),
                                    cursorColor = c.accent,
                                    maxLines = 4,
                                    enableSlashPills = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(composerFocusRequester)
                                        .onFocusChanged { isComposerFocused = it.isFocused },
                                    placeholder = {
                                        Text(
                                            text = if (state.isStreaming) trUi("引导或提问", "Steer or ask") else trUi("问问 Antigravity", "Ask Antigravity"),
                                            fontSize = 15.5.sp,
                                            color = c.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                            AnimatedVisibility(
                                visible = !isConversationActive,
                                enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.85f),
                                exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.85f)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ContextRingControl(compact = true)
                                    PermissionMenuControl(compact = true)
                                }
                            }
                            SendOrStopControl(btnSize = 36.dp)
                        }
                        else -> Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp)
                            ) {
                                AnimatedCaretTextField(
                                    value = inputFieldValue,
                                    onValueChange = { inputFieldValue = it },
                                    textStyle = TextStyle(
                                        fontSize = 15.5.sp,
                                        lineHeight = 23.sp,
                                        color = c.textPrimary
                                    ),
                                    cursorColor = c.accent,
                                    maxLines = 5,
                                    enableSlashPills = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(composerFocusRequester)
                                        .onFocusChanged { isComposerFocused = it.isFocused },
                                    placeholder = {
                                        Text(
                                            text = if (state.isStreaming) trUi("运行中，可输入插话引导...", "Running — type to steer...") else trUi("问问 Antigravity，或输入 / 命令", "Ask Antigravity, or type / commands"),
                                            fontSize = 15.5.sp,
                                            color = c.textMuted
                                        )
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    ComposerAddMenuControl(btnSize = 38.dp)
                                    AnimatedVisibility(
                                        visible = !isConversationActive,
                                        enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.85f),
                                        exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.85f)
                                    ) {
                                        ContextRingControl(compact = false)
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AnimatedVisibility(
                                        visible = !isConversationActive,
                                        enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.85f),
                                        exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.85f)
                                    ) {
                                        PermissionMenuControl(compact = false)
                                    }
                                    SendOrStopControl(btnSize = 38.dp)
                                }
                            }
                        }
                    }
                }
                    }
                    }

                    Spacer(modifier = Modifier.height(bottomSpacerHeight))
                }
            }

            // Subtle top status-bar mist so scrolled messages stay clear of clock/battery icons
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusTopDp + 16.dp)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to c.bg.copy(alpha = 0.94f),
                                0.62f to c.bg.copy(alpha = 0.72f),
                                1.0f to Color.Transparent
                            )
                        )
                    )
            )

            // Floating Header Overlay: 3 HyperOS 4 Soft-Glow Glass buttons + status banner
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = statusTopDp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box {
                            HyperSoftGlassSurface(
                                backdrop = glassBackdrop,
                                isDark = isDarkTheme,
                                baseBg = c.bg,
                                shape = CircleShape,
                                cornerRadiusDp = 20.dp,
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Menu,
                                    contentDescription = trUi("菜单", "Menu"),
                                    tint = c.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            val hasBgLiveVoice = state.liveVoiceSessionIds.isNotEmpty()
                            val hasBgRunning = state.runningSessionIds.isNotEmpty()
                            val hasBgUnread = state.unreadCompletedSessionIds.isNotEmpty()
                            when {
                                hasBgLiveVoice -> Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(c.surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LiveVoiceMiniBars(
                                        modifier = Modifier.size(width = 8.5.dp, height = 7.dp),
                                        color = c.accent,
                                        barCount = 3
                                    )
                                }
                                hasBgRunning -> Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(c.surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TriDotOrbitLoader(
                                        modifier = Modifier.size(9.dp),
                                        color = c.accent
                                    )
                                }
                                hasBgUnread -> Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(7.5.dp)
                                        .clip(CircleShape)
                                        .background(c.green)
                                        .border(1.dp, c.bg, CircleShape)
                                )
                                state.cliUpdate.hasUpdate || state.appUpdate.hasUpdate -> Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(c.accent)
                                )
                            }
                        }

                        Box(contentAlignment = Alignment.TopStart) {
                            HyperSoftGlassSurface(
                                backdrop = glassBackdrop,
                                isDark = isDarkTheme,
                                baseBg = c.bg,
                                shape = RoundedCornerShape(999.dp),
                                cornerRadiusDp = 20.dp,
                                onClick = {
                                    if (state.connectionState == ConnectionState.AUTH_REQUIRED || state.suppressBootCapsule) {
                                        showModelSheet = false
                                        vm.requestOpenSignInPrompt()
                                    } else {
                                        val next = !showModelSheet
                                        showModelSheet = next
                                        if (next) {
                                            showPermissionMenu = false
                                            showComposerAddMenu = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .height(40.dp)
                                    .onGloballyPositioned { modelPillBoundsInWindow = it.boundsInWindow() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    val animatedDotColor by animateColorAsState(
                                        targetValue = statusDotColor,
                                        animationSpec = tween(220),
                                        label = "statusDotColor"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(animatedDotColor)
                                    )
                                    AnimatedContent(
                                        targetState = currentModelName,
                                        transitionSpec = {
                                            (slideInVertically(
                                                animationSpec = spring(dampingRatio = 0.74f, stiffness = 460f)
                                            ) { it / 2 } + fadeIn(tween(150))) togetherWith
                                                (slideOutVertically(
                                                    animationSpec = tween(110)
                                                ) { -it / 2 } + fadeOut(tween(100))) using
                                                SizeTransform(
                                                    clip = false,
                                                    sizeAnimationSpec = { _, _ ->
                                                        spring(dampingRatio = 0.74f, stiffness = 420f)
                                                    }
                                                )
                                        },
                                        label = "topModelLabelSwap"
                                    ) { label ->
                                        Text(
                                            text = label,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 180.dp)
                                        )
                                    }
                                    val modelChevronRot by animateFloatAsState(
                                        targetValue = if (showModelSheet) 180f else 0f,
                                        animationSpec = AgyMotion.AppleChevronSpring,
                                        label = "modelChevronRot"
                                    )
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = c.textMuted,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .graphicsLayer { rotationZ = modelChevronRot }
                                    )
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val isRoot = state.mode == ExecutionMode.ROOT
                        val isModeBusy = state.isSwitchingMode || state.connectionState == ConnectionState.CONNECTING
                        val ctxFractionRaw = if (state.contextMaxTokens > 0L) {
                            (state.contextUsedTokens.toFloat() / state.contextMaxTokens.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val ctxPct = (ctxFractionRaw * 100f).toInt().coerceIn(0, 100)
                        val animCtxFraction by animateFloatAsState(
                            targetValue = if (isConversationActive && state.showContextIndicator) ctxFractionRaw else 0f,
                            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                            label = "topBarCtxFraction"
                        )
                        val ctxRingColor by animateColorAsState(
                            targetValue = when {
                                ctxPct >= 90 -> c.red
                                ctxPct >= 75 -> c.amber
                                else -> c.accent
                            },
                            animationSpec = tween(220),
                            label = "topBarCtxColor"
                        )
                        val ctxTrackAlpha by animateFloatAsState(
                            targetValue = if (isConversationActive && state.showContextIndicator) 1f else 0f,
                            animationSpec = tween(220),
                            label = "topBarCtxTrackAlpha"
                        )
                        val pillPath = remember { androidx.compose.ui.graphics.Path() }
                        val pillSegmentPath = remember { androidx.compose.ui.graphics.Path() }
                        val pillMeasure = remember { androidx.compose.ui.graphics.PathMeasure() }

                        Box(
                            modifier = Modifier.drawWithContent {
                                drawContent()
                                if (ctxTrackAlpha > 0.01f && animCtxFraction > 0.001f) {
                                    val strokePx = 2.dp.toPx()
                                    val inset = strokePx * 0.5f
                                    val w = size.width
                                    val h = size.height
                                    val rad = ((h - strokePx) * 0.5f).coerceAtLeast(0f)
                                    val left = inset
                                    val top = inset
                                    val right = w - inset
                                    val bottom = h - inset
                                    if (right - left > rad * 1.5f && bottom - top > 2f) {
                                        // Trace capsule clockwise starting from exact 12 o'clock top-center
                                        pillPath.reset()
                                        pillPath.moveTo(w * 0.5f, top)
                                        pillPath.lineTo(right - rad, top)
                                        pillPath.arcTo(
                                            rect = androidx.compose.ui.geometry.Rect(right - 2f * rad, top, right, bottom),
                                            startAngleDegrees = -90f,
                                            sweepAngleDegrees = 180f,
                                            forceMoveTo = false
                                        )
                                        pillPath.lineTo(left + rad, bottom)
                                        pillPath.arcTo(
                                            rect = androidx.compose.ui.geometry.Rect(left, top, left + 2f * rad, bottom),
                                            startAngleDegrees = 90f,
                                            sweepAngleDegrees = 180f,
                                            forceMoveTo = false
                                        )
                                        pillPath.close()

                                        pillMeasure.setPath(pillPath, forceClosed = true)
                                        val totalLen = pillMeasure.length
                                        pillSegmentPath.reset()
                                        pillMeasure.getSegment(
                                            startDistance = 0f,
                                            stopDistance = (totalLen * animCtxFraction.coerceIn(0f, 1f)).coerceAtLeast(1f),
                                            destination = pillSegmentPath,
                                            startWithMoveTo = true
                                        )
                                        drawPath(
                                            path = pillSegmentPath,
                                            color = ctxRingColor.copy(alpha = ctxTrackAlpha),
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                        )
                                    }
                                }
                            }
                        ) {
                            HyperSoftGlassSurface(
                                backdrop = glassBackdrop,
                                isDark = isDarkTheme,
                                baseBg = c.bg,
                                shape = RoundedCornerShape(999.dp),
                                cornerRadiusDp = 20.dp,
                                enabled = if (isConversationActive) !state.isSwitchingMode else !isModeBusy,
                                onClick = {
                                    if (isConversationActive) {
                                        showContextSheet = true
                                    } else {
                                        vm.switchMode(if (isRoot) ExecutionMode.NORMAL else ExecutionMode.ROOT)
                                    }
                                },
                                modifier = Modifier.height(40.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .alpha(if (!isConversationActive && isModeBusy) 0.82f else 1f)
                                        .padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isModeBusy && state.isSwitchingMode) {
                                        TriDotOrbitLoader(
                                            modifier = Modifier.size(12.dp),
                                            color = c.accent
                                        )
                                    } else if (isRoot) {
                                        Icon(
                                            Icons.Rounded.Shield,
                                            contentDescription = null,
                                            tint = c.accent,
                                            modifier = Modifier.size(13.5.dp)
                                        )
                                    }
                                    Text(
                                        text = state.mode.label(isEn),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Sleek floating boot capsule while connecting (+ crisp Ready flash) vs full alert card for errors/auth
                val isConnectingOnly = state.connectionState == ConnectionState.CONNECTING &&
                    !state.suppressBootCapsule &&
                    state.bannerMessage == null &&
                    state.authUrl == null
                var wasConnectingForCapsule by remember { mutableStateOf(isConnectingOnly) }
                var showReadyFlash by remember { mutableStateOf(false) }
                LaunchedEffect(state.connectionState, state.bannerMessage, state.authUrl) {
                    when {
                        isConnectingOnly -> {
                            wasConnectingForCapsule = true
                            showReadyFlash = false
                        }
                        wasConnectingForCapsule && state.connectionState == ConnectionState.READY &&
                            state.bannerMessage == null && state.authUrl == null -> {
                            wasConnectingForCapsule = false
                            showReadyFlash = true
                            kotlinx.coroutines.delay(420L)
                            showReadyFlash = false
                        }
                        else -> {
                            wasConnectingForCapsule = false
                            showReadyFlash = false
                        }
                    }
                }
                val showBootCapsule = isConnectingOnly || showReadyFlash
                AnimatedVisibility(
                    visible = showBootCapsule,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                        fadeIn(tween(160)) +
                        scaleIn(initialScale = 0.92f, animationSpec = tween(180)),
                    exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                        fadeOut(tween(150)) +
                        scaleOut(targetScale = 0.94f, animationSpec = tween(150))
                ) {
                    EngineBootCapsule(
                        phaseLabel = if (showReadyFlash) trUi("已就绪", "Ready") else state.statusText,
                        isDone = showReadyFlash,
                        isSyncing = !showReadyFlash && (
                            state.statusText.contains("同步") ||
                                state.statusText.contains("Sync", ignoreCase = true)
                            ),
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                    )
                }

                // Actionable status / auth banner directly below floating header (compact, calm, always dismissible)
                val isUnexpectedDisconnected = state.connectionState == ConnectionState.DISCONNECTED && state.manuallyStopped
                val isAuthFailure = state.lastErrorCode != null && state.lastErrorCode != "E_AUTH_REQUIRED"
                val alertKey = "${state.connectionState}|${state.lastErrorCode}|${state.bannerMessage}|${state.authUrl}"
                var dismissedAlertKey by remember { mutableStateOf<String?>(null) }
                val rawShowAlertBanner = !showBootCapsule &&
                    (state.connectionState == ConnectionState.ERROR ||
                        isUnexpectedDisconnected ||
                        state.bannerMessage != null ||
                        state.authUrl != null ||
                        isAuthFailure)
                val showAlertBanner = rawShowAlertBanner && dismissedAlertKey != alertKey
                val showCrashCard = !showBootCapsule &&
                    !showAlertBanner &&
                    state.hasPendingCrash &&
                    state.connectionState == ConnectionState.READY
                AnimatedVisibility(
                    visible = showAlertBanner,
                    enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(150)),
                    exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(110))
                ) {
                    val isAlert = state.connectionState == ConnectionState.ERROR || isAuthFailure
                    val errCode = state.lastErrorCode
                    val bannerDensity = LocalDensity.current
                    val bannerShape = RoundedCornerShape(18.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .graphicsLayer {
                                shadowElevation = with(bannerDensity) { (if (c.isDark) 8.dp else 6.dp).toPx() }
                                shape = bannerShape
                                clip = true
                                ambientShadowColor = Color.Black.copy(alpha = if (c.isDark) 0.35f else 0.10f)
                                spotShadowColor = Color.Black.copy(alpha = if (c.isDark) 0.35f else 0.10f)
                            }
                            .background(c.surfaceElevated)
                            .border(
                                width = 0.6.dp,
                                color = if (isAlert) c.red.copy(alpha = if (c.isDark) 0.38f else 0.25f) else c.border.copy(alpha = 0.7f),
                                shape = bannerShape
                            )
                            .padding(start = 13.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = if (isAlert) Icons.Rounded.ErrorOutline else Icons.Rounded.Info,
                                contentDescription = null,
                                tint = if (isAlert) c.red else c.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isAlert) trUi("操作未完成", "Action incomplete") else trUi("提示", "Notice"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary
                            )
                            if (isAlert && !errCode.isNullOrBlank()) {
                                Text(
                                    text = errCode,
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = c.red.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(c.red.copy(alpha = 0.10f))
                                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                                    .appleSpringPress(pressedScale = 0.88f) {
                                        dismissedAlertKey = alertKey
                                        vm.dismissBanner()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = trUi("关闭", "Dismiss"),
                                    tint = c.textMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        AnimatedEllipsisText(
                            text = state.bannerMessage ?: state.statusText,
                            fontSize = 12.sp,
                            color = c.textSecondary,
                            animate = !isAlert,
                            modifier = Modifier.padding(end = 6.dp)
                        )

                        if (state.connectionState == ConnectionState.AUTH_REQUIRED ||
                            state.authUrl != null ||
                            state.connectionState == ConnectionState.ERROR ||
                            state.connectionState == ConnectionState.DISCONNECTED ||
                            state.lastErrorCode != null
                        ) {
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (state.connectionState == ConnectionState.AUTH_REQUIRED) {
                                    SmallActionPill(trUi("Google 登录", "Google Sign-In"), primary = true) { vm.startOAuthLogin() }
                                }
                                state.authUrl?.let { url ->
                                    SmallActionPill(trUi("打开浏览器", "Open Browser"), primary = true) { vm.openExternalUrl(url) }
                                }
                                if (state.connectionState == ConnectionState.ERROR || state.connectionState == ConnectionState.DISCONNECTED) {
                                    if (state.cliUpdate.isKernelMissing) {
                                        SmallActionPill(trUi("下载内核", "Download Kernel"), primary = true) {
                                            openCliUpdateSheet()
                                        }
                                    } else {
                                        SmallActionPill(trUi("重连", "Reconnect"), primary = true) { vm.connectAndReady() }
                                    }
                                }
                                SmallActionPill(trUi("复制诊断", "Copy Diagnostics"), primary = false) {
                                    vm.copyDiagnostics()
                                }
                                SmallActionPill(trUi("日志", "Logs"), primary = false) {
                                    vm.loadSettingsCenter()
                                    settingsInitialTab = 6
                                    showSettingsScreen = true
                                }
                            }
                        }
                    }
                }

                // One-time calm crash recovery banner shown after an unexpected exit
                AnimatedVisibility(
                    visible = showCrashCard,
                    enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(150)),
                    exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(110))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(c.surfaceElevated)
                            .border(0.6.dp, c.border.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = trUi(
                                "上次应用意外退出，可复制脱敏崩溃日志反馈",
                                "App exited unexpectedly last time. Copy the redacted crash log to report it."
                            ),
                            fontSize = 13.sp,
                            color = c.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallActionPill(trUi("复制诊断", "Copy Diagnostics"), primary = true) {
                                vm.copyDiagnostics(clearCrashAfter = true)
                            }
                            SmallActionPill(trUi("忽略", "Dismiss"), primary = false) {
                                vm.dismissPendingCrash()
                            }
                        }
                    }
                }
            }
            val anyGlassPopoverOpen = showModelSheet || showPermissionMenu || showComposerAddMenu
            BackHandler(enabled = anyGlassPopoverOpen) {
                showModelSheet = false
                showPermissionMenu = false
                showComposerAddMenu = false
            }
            if (anyGlassPopoverOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(32f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            showModelSheet = false
                            showPermissionMenu = false
                            showComposerAddMenu = false
                        }
                )
            }
            run {
                val popDensity = LocalDensity.current
                val containerW = mainOverlayBoundsInWindow.width.toInt().coerceAtLeast(1)
                val containerH = mainOverlayBoundsInWindow.height.toInt().coerceAtLeast(1)
                val edgePadPx = with(popDensity) { 12.dp.roundToPx() }
                val gapPx = with(popDensity) { 10.dp.roundToPx() }

                // 1) Top Model Selector true-glass popover
                val modelMenuWidthDp = minOf(244, (LocalConfiguration.current.screenWidthDp - 64).coerceAtLeast(220)).dp
                val modelMenuWidthPx = with(popDensity) { modelMenuWidthDp.roundToPx() }
                val modelAnchorX = modelPillBoundsInWindow?.let {
                    (it.left - mainOverlayBoundsInWindow.left).toInt()
                }?.coerceIn(edgePadPx, (containerW - modelMenuWidthPx - edgePadPx).coerceAtLeast(edgePadPx))
                    ?: with(popDensity) { 58.dp.roundToPx() }
                val modelAnchorY = modelPillBoundsInWindow?.let {
                    (it.bottom - mainOverlayBoundsInWindow.top).toInt() + with(popDensity) { 8.dp.roundToPx() }
                } ?: with(popDensity) { (statusTopDp + 54.dp).roundToPx() }

                AnimatedVisibility(
                    visible = showModelSheet && state.connectionState != ConnectionState.AUTH_REQUIRED,
                    enter = scaleIn(
                        initialScale = 0.94f,
                        transformOrigin = TransformOrigin(0.22f, 0f),
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                    ) + fadeIn(tween(150)),
                    exit = scaleOut(
                        targetScale = 0.95f,
                        transformOrigin = TransformOrigin(0.22f, 0f),
                        animationSpec = tween(110)
                    ) + fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(modelAnchorX, modelAnchorY) }
                        .zIndex(35f)
                ) {
                    ModelDropdownPopup(
                        backdrop = glassBackdrop,
                        isDark = isDarkTheme,
                        baseBg = c.bg,
                        options = state.configOptions,
                        orchestratorPlanner = state.orchestratorPlanner,
                        availableModels = settingsState.availableModels,
                        onSelectOption = { cid, valId ->
                            vm.setConfigOption(cid, valId)
                        },
                        onSelectOrchestratorEffort = { eff ->
                            vm.setOrchestratorPlannerEffort(eff)
                        },
                        onDismiss = { showModelSheet = false }
                    )
                }

                // Shared bottom anchor directly above composer card
                val composerTopLocal = composerCardBoundsInWindow?.let {
                    (it.top - mainOverlayBoundsInWindow.top).toInt()
                } ?: (containerH - with(popDensity) { 96.dp.roundToPx() })
                val bottomPopoverOffsetY = -((containerH - composerTopLocal) + gapPx)
                    .coerceAtLeast(with(popDensity) { 16.dp.roundToPx() })

                // 2) Permission Mode (Turbo) true-glass popover
                val permMenuWidthDp = 236.dp
                val permMenuWidthPx = with(popDensity) { permMenuWidthDp.roundToPx() }
                val permRightRef = permBtnBoundsInWindow?.let { it.right - mainOverlayBoundsInWindow.left }
                    ?: composerCardBoundsInWindow?.let { (it.right - mainOverlayBoundsInWindow.left) - with(popDensity) { 8.dp.toPx() } }
                    ?: (containerW - edgePadPx).toFloat()
                val permAnchorX = (permRightRef.toInt() - permMenuWidthPx)
                    .coerceIn(edgePadPx, (containerW - permMenuWidthPx - edgePadPx).coerceAtLeast(edgePadPx))

                AnimatedVisibility(
                    visible = showPermissionMenu,
                    enter = scaleIn(
                        initialScale = 0.94f,
                        transformOrigin = TransformOrigin(0.88f, 1f),
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                    ) + fadeIn(tween(150)),
                    exit = scaleOut(
                        targetScale = 0.95f,
                        transformOrigin = TransformOrigin(0.88f, 1f),
                        animationSpec = tween(110)
                    ) + fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset { IntOffset(permAnchorX, bottomPopoverOffsetY) }
                        .zIndex(35f)
                ) {
                    HyperSoftGlassSurface(
                        backdrop = glassBackdrop,
                        isDark = isDarkTheme,
                        baseBg = c.bg,
                        shape = RoundedCornerShape(18.dp),
                        cornerRadiusDp = 18.dp,
                        blurRadiusDp = 12.dp,
                        bodyVeilBoost = if (isDarkTheme) 0.16f else 0.14f,
                        transparentBackdrop = false,
                        lensRefraction = 0.25f,
                        showAmbientShadow = true,
                        contentAlignment = Alignment.TopStart,
                        modifier = Modifier.width(permMenuWidthDp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            QuickPermissionPreset.entries.forEach { preset ->
                                val isSel = preset == activePreset
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (isSel) {
                                                if (isDarkTheme) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.075f)
                                            } else Color.Transparent
                                        )
                                        .appleSpringPress(pressedScale = 0.98f) {
                                            showPermissionMenu = false
                                            vm.setQuickPermissionPreset(preset)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Icon(
                                        imageVector = presetIcon(preset),
                                        contentDescription = null,
                                        tint = if (isSel) c.accent else c.textSecondary,
                                        modifier = Modifier.size(15.5.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.label(isEn),
                                            fontSize = 13.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isSel) c.textPrimary else c.textSecondary
                                        )
                                        Text(
                                            text = preset.subtitle(isEn),
                                            fontSize = 10.5.sp,
                                            lineHeight = 13.5.sp,
                                            color = if (isSel) c.textSecondary else c.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.size(18.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AgyAnimatedCheck(visible = isSel, size = 16.dp)
                                    }
                                }
                            }
                        }
                    }
                }

                // 3) Composer '+' attachment true-glass popover
                val addMenuWidthDp = 168.dp
                val addMenuWidthPx = with(popDensity) { addMenuWidthDp.roundToPx() }
                val addAnchorX = composerCardBoundsInWindow?.let {
                    (it.left - mainOverlayBoundsInWindow.left).toInt()
                }?.coerceIn(edgePadPx, (containerW - addMenuWidthPx - edgePadPx).coerceAtLeast(edgePadPx))
                    ?: edgePadPx

                AnimatedVisibility(
                    visible = showComposerAddMenu,
                    enter = scaleIn(
                        initialScale = 0.94f,
                        transformOrigin = TransformOrigin(0.12f, 1f),
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                    ) + fadeIn(tween(150)),
                    exit = scaleOut(
                        targetScale = 0.95f,
                        transformOrigin = TransformOrigin(0.12f, 1f),
                        animationSpec = tween(110)
                    ) + fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset { IntOffset(addAnchorX, bottomPopoverOffsetY) }
                        .zIndex(35f)
                ) {
                    HyperSoftGlassSurface(
                        backdrop = glassBackdrop,
                        isDark = isDarkTheme,
                        baseBg = c.bg,
                        shape = RoundedCornerShape(18.dp),
                        cornerRadiusDp = 18.dp,
                        blurRadiusDp = 12.dp,
                        bodyVeilBoost = if (isDarkTheme) 0.16f else 0.14f,
                        transparentBackdrop = false,
                        lensRefraction = 0.25f,
                        showAmbientShadow = true,
                        contentAlignment = Alignment.TopStart,
                        modifier = Modifier.width(addMenuWidthDp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            ComposerAddMenuItem(
                                icon = Icons.Rounded.Image,
                                label = trUi("照片", "Photos")
                            ) {
                                showComposerAddMenu = false
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            ComposerAddMenuItem(
                                icon = Icons.Rounded.PhotoCamera,
                                label = trUi("相机", "Camera")
                            ) {
                                showComposerAddMenu = false
                                runCatching {
                                    val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
                                    val photoFile = java.io.File(dir, "cap_${System.currentTimeMillis()}.jpg")
                                    val uri = androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        photoFile
                                    )
                                    pendingCameraUri = uri
                                    cameraLauncher.launch(uri)
                                }
                            }
                            ComposerAddMenuItem(
                                icon = Icons.Rounded.Videocam,
                                label = trUi("视频", "Video")
                            ) {
                                showComposerAddMenu = false
                                videoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            }
                            ComposerAddMenuItem(
                                icon = Icons.Rounded.AttachFile,
                                label = trUi("文件", "Files")
                            ) {
                                showComposerAddMenu = false
                                filePicker.launch(arrayOf("*/*"))
                            }
                            ComposerAddMenuItem(
                                icon = Icons.Rounded.Terminal,
                                label = trUi("/ 指令", "/ Commands")
                            ) {
                                showComposerAddMenu = false
                                if (state.slashCommands.isEmpty()) {
                                    Toast.makeText(context, AppI18n.tr("引擎就绪后可用 / 指令", "/ commands available when engine is ready"), Toast.LENGTH_SHORT).show()
                                } else {
                                    val cur = inputFieldValue.text
                                    val selStart = inputFieldValue.selection.min.coerceIn(0, cur.length)
                                    val selEnd = inputFieldValue.selection.max.coerceIn(selStart, cur.length)
                                    val next = cur.substring(0, selStart) + "/" + cur.substring(selEnd)
                                    inputFieldValue = TextFieldValue(next, TextRange(selStart + 1))
                                    runCatching { composerFocusRequester.requestFocus() }
                                }
                            }
                        }
                    }
                }
            }
            SelectionToolbarOverlayLayer(
                host = mainSelectionToolbarHost,
                backdrop = glassBackdrop,
                isDark = isDarkTheme,
                baseBg = c.bg,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(45f)
            )
            if (state.sideQuestion.isOpen) {
                SideQuestionSheet(
                    state = state.sideQuestion,
                    availableModels = settingsState.availableModels,
                    executionMode = state.mode,
                    autoExpandThinking = state.autoExpandThinking,
                    onSelectModelEffort = { baseId, effort -> vm.setSideQuestionModelAndEffort(baseId, effort) },
                    onSend = { q -> vm.sendSideQuestionMessage(q) },
                    onCancel = { vm.cancelSideQuestion() },
                    onQuoteToMain = {
                        vm.quoteSideQuestionToMain()
                        runCatching { composerFocusRequester.requestFocus() }
                        keyboardController?.show()
                    },
                    onPromoteToSession = { vm.promoteSideQuestionToSession() },
                    onDismiss = { vm.closeSideQuestion() },
                    mainGlassBackdrop = glassBackdrop,
                    isDark = isDarkTheme,
                    baseBg = c.bg
                )
            }
        }
        }
    }

    state.pendingPermission?.let { req ->
        PermissionApprovalDialog(req = req, onSelect = { vm.respondPermission(it) })
    }

    if (isMainResumed) {
        pendingSshConfirm?.let { req ->
            SshConfirmDialog(
                req = req,
                onDecision = { approved -> SshConfirmBridge.resolve(req.id, approved) }
            )
        }
    }

    if (showCwdDialog) {
        WorkspaceDialog(
            current = state.workspaceCwd,
            additionalDirs = state.additionalDirs,
            onConfirm = { cwd, extra ->
                showCwdDialog = false
                vm.updateWorkspaceAndDirs(cwd, extra)
            },
            onDismiss = { showCwdDialog = false }
        )
    }

    if (showContextSheet) {
        ContextUsageSheet(
            usedTokens = state.contextUsedTokens,
            maxTokens = state.contextMaxTokens,
            usageStats = state.usageStats,
            canCompact = state.connectionState == ConnectionState.READY && !state.isStreaming,
            onCompact = {
                showContextSheet = false
                vm.sendMessage("/compact")
            },
            onDismiss = { showContextSheet = false }
        )
    }

    actionSheetSession?.let { sess ->
        SessionActionSheet(
            session = sess,
            onTogglePin = {
                val pinning = !sess.isPinned
                actionSheetSession = null
                vm.togglePinSession(sess.sessionId)
                if (pinning) {
                    recentlyPinnedSessionId = sess.sessionId
                    scope.launch {
                        kotlinx.coroutines.delay(90L)
                        var guard = 0
                        while (drawerListState.canScrollBackward && guard < 4) {
                            guard++
                            val approxPx = drawerListState.firstVisibleItemScrollOffset.toFloat() +
                                (drawerListState.firstVisibleItemIndex.coerceAtLeast(0) * 180f).coerceAtLeast(240f)
                            val durationMs = (360 + (approxPx / 12f).toInt()).coerceIn(360, 560)
                            drawerListState.animateScrollBy(
                                value = -approxPx,
                                animationSpec = tween(
                                    durationMillis = durationMs,
                                    easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                                )
                            )
                        }
                    }
                }
            },
            onRename = {
                actionSheetSession = null
                renameTargetSession = sess
            },
            onDelete = {
                actionSheetSession = null
                deleteTargetSession = sess
            },
            onDismiss = { actionSheetSession = null }
        )
    }

    renameTargetSession?.let { sess ->
        RenameSessionDialog(
            session = sess,
            onConfirm = { newTitle ->
                renameTargetSession = null
                vm.renameSession(sess.sessionId, newTitle)
            },
            onDismiss = { renameTargetSession = null }
        )
    }

    deleteTargetSession?.let { sess ->
        DeleteSessionConfirmDialog(
            session = sess,
            onConfirm = {
                deleteTargetSession = null
                vm.deleteSession(sess.sessionId)
            },
            onDismiss = { deleteTargetSession = null }
        )
    }
        }

        if (settingsProgress > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.20f * settingsProgress))
            )
        }

        if (showSettingsScreen || settingsProgress > 0.005f) {
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = size.width * (1f - settingsProgress)
                        shadowElevation = with(density) { 18.dp.toPx() } * (1f - settingsProgress).coerceIn(0f, 1f)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                SettingsScreen(
                    uiState = state,
                    settingsState = settingsState,
                    logs = logs,
                    initialTab = settingsInitialTab,
                    autoOpenAction = settingsAutoOpenAction,
                    onConsumeAutoOpen = { settingsAutoOpenAction = null },
                    onBack = { showSettingsScreen = false },
                    onRefreshAll = { vm.loadSettingsCenter() },
                    onSaveGeneralAndSecurity = { cli, auto, proxy, key, theme, agent ->
                        vm.saveAllCliSettings(cli, auto, proxy, key, theme, agent)
                    },
                    onThemeChangeImmediate = { vm.setThemeMode(it) },
                    onAppLanguageChange = { vm.setAppLanguage(it) },
                    onToggleDynamicColor = { vm.setUseDynamicColor(it) },
                    onToggleAlwaysShowSuperIsland = { vm.setAlwaysShowSuperIsland(it) },
                    onToggleAlwaysShowFloatingCapsule = { vm.setAlwaysShowFloatingCapsule(it) },
                    onToggleFastControlUseDirectApi = { vm.setFastControlUseDirectApi(it) },
                    onToggleShowControlPointer = { vm.setShowControlPointer(it) },
                    onTogglePreferBackgroundVd = { vm.setPreferBackgroundVd(it) },
                    onFastControlModelChange = { vm.setFastControlModel(it) },
                    onFastControlDirectApiModelChange = { vm.setFastControlDirectApiModel(it) },
                    onToggleLiveVoiceFullDuplex = { vm.setLiveVoiceFullDuplex(it) },
                    onLiveVoiceSpeakerChange = { vm.setLiveVoiceSpeaker(it) },
                    onToggleLiveVoicePrewarm = { vm.setLiveVoicePrewarm(it) },
                    onTestFastControlLatency = { m, direct, dm, cb -> vm.testFastControlLatency(m, direct, dm, cb) },
                    onOpenCapsulePositionCalibrator = { showCapsuleCalibrator = true },
                    onToggleShowContextIndicator = { vm.setShowContextIndicator(it) },
                    onToggleAutoExpandThinking = { vm.setAutoExpandThinking(it) },
                    onOverlayConflictModeChange = { vm.setOverlayConflictMode(it) },
                    onVoiceTriggerModeChange = { vm.setVoiceTriggerMode(it) },
                    onLightPaletteChange = { vm.setLightPalette(it) },
                    onDarkPaletteChange = { vm.setDarkPalette(it) },
                    onParticleConfigChange = { vm.setParticleConfig(it) },
                    onOpenCliUpdate = { openCliUpdateSheet() },
                    onFetchModels = { vm.fetchAvailableModels() },
                    onScanGeminiModels = { key, base, proxy, cb -> vm.scanGeminiModels(key, base, proxy, cb) },
                    onFetchAgents = { vm.fetchAvailableAgents() },
                    onRefreshPlugins = { vm.refreshPlugins() },
                    onTogglePlugin = { n, en -> vm.togglePlugin(n, en) },
                    onInstallPlugin = { t -> vm.installPlugin(t) },
                    onUninstallPlugin = { n -> vm.uninstallPlugin(n) },
                    onImportPlugins = { s -> vm.importPlugins(s) },
                    onRefreshMcp = { vm.refreshMcpServers() },
                    onAddMcp = { n, ty, tg, args, env, hdr -> vm.addMcpServer(n, ty, tg, args, env, hdr) },
                    onToggleMcp = { n, en -> vm.toggleMcpServer(n, en) },
                    onRemoveMcp = { n -> vm.removeMcpServer(n) },
                    onSaveGlobalRules = { vm.saveGlobalRules(it) },
                    onSaveHooksJson = { vm.saveHooksJson(it) },
                    onRefreshSkills = { vm.refreshSkills() },
                    onToggleSkill = { n, en -> vm.toggleSkill(n, en) },
                    onSaveSkill = { n, content, en -> vm.saveSkill(n, content, en) },
                    onDeleteSkill = { n, en -> vm.deleteSkill(n, en) },
                    onValidatePlugin = { target, cb -> vm.validatePlugin(target, cb) },
                    onLoginOAuth = { methodId -> vm.startOAuthLogin(methodId) },
                    onLogout = { vm.logoutAccount() },
                    onAddApiKey = { name, key -> vm.addSavedApiKey(name, key) },
                    onDeleteApiKey = { id -> vm.deleteSavedApiKey(id) },
                    onAddGoogleAccount = { vm.addGoogleAccount() },
                    onCancelAddAccount = { vm.cancelAddGoogleAccount() },
                    onSwitchAccount = { id -> vm.switchToSavedAccount(id) },
                    onDeleteAccount = { id -> vm.deleteSavedAccount(id) },
                    onSaveGcpConfig = { proj, loc -> vm.saveGcpConfig(proj, loc) },
                    onLoadChangelog = { cb -> vm.loadChangelog(cb) },
                    onRestartEngine = { vm.connectAndReady() },
                    onStopEngine = { vm.stopEngine() },
                    onLoadRawJson = { isCfg, cb -> vm.loadRawJson(isCfg, cb) },
                    onSaveRawJson = { isCfg, raw -> vm.saveRawJson(isCfg, raw) },
                    onRefreshAccountQuota = { vm.refreshAccountAndQuota(force = true) },
                    onCopyDiagnostics = { vm.copyDiagnostics() },
                    onOpenIssues = { vm.openGitHubIssues() },
                    onMeasureStorage = { vm.measureStorageBreakdown() },
                    onClearStorage = { selected, onDone ->
                        vm.clearSelectedStorage(
                            selected = selected,
                            onRestartApp = {
                                val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                }
                                if (launch != null) {
                                    context.startActivity(launch)
                                }
                                kotlin.system.exitProcess(0)
                            },
                            onComplete = onDone
                        )
                    },
                    onClearToast = { vm.clearSettingsToast() }
                )
            }
        }

        AnimatedVisibility(
            visible = showCapsuleCalibrator,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            val calibratorPrefs = remember(context) { com.antigravity.mobile.core.AppPrefs(context) }
            com.antigravity.mobile.ui.components.CapsuleAnchorCalibratorOverlay(
                prefs = calibratorPrefs,
                onSaved = {
                    vm.notifyCapsuleAnchorChanged()
                    showCapsuleCalibrator = false
                },
                onDismiss = { showCapsuleCalibrator = false }
            )
        }
    }

    if (showCliUpdateSheet) {
        CliUpdateSheet(
            appUpdate = state.appUpdate,
            state = state.cliUpdate,
            onCheckAppUpdate = { vm.checkAppUpdate() },
            onDownloadAppUpdate = { vm.downloadAndInstallAppUpdate() },
            onInstallAppUpdate = { vm.installDownloadedAppUpdate() },
            onCheckUpdate = { vm.checkCliUpdate() },
            onStartUpdate = { force -> vm.performCliUpdate(forceReinstall = force) },
            onApplyPendingCliUpdate = { vm.applyPendingCliUpdate(forceNow = true) },
            onResetToBundled = { vm.resetCliToBundled() },
            onDismiss = { showCliUpdateSheet = false }
        )
    }

    inspectedSubagent?.let { ref ->
        SubagentConversationSheet(
            ref = ref,
            executionMode = state.mode,
            onDismiss = { inspectedSubagent = null }
        )
    }

    if (showAccountQuotaSheet) {
        AccountQuotaSheet(
            profile = state.accountProfile,
            quota = state.quotaSummary,
            mode = state.mode,
            onRefresh = { vm.refreshAccountAndQuota(force = true) },
            onOpenSignIn = {
                showAccountQuotaSheet = false
                vm.requestOpenSignInPrompt()
            },
            onDismiss = { showAccountQuotaSheet = false }
        )
    }

    if (state.showSignInPrompt && !showCliUpdateSheet) {
        AgyCompactDialog(
            onDismissRequest = { vm.dismissSignInPrompt() },
            maxWidth = 282.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .padding(top = 14.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GeminiSparkleIcon(size = 38.dp)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = trUi("欢迎使用 Antigravity", "Welcome to Antigravity"),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = trUi("登录账号即可开始对话 · 普通与 Root 共用", "Sign in to chat · Shared across modes"),
                            fontSize = 11.5.sp,
                            color = c.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }

                    val googleBtnShape = remember { RoundedCornerShape(999.dp) }
                    val googleBtnBg = if (c.isDark) Color.White else Color.White
                    val googleBtnShadow = remember { Color.Black.copy(alpha = 0.12f) }
                    val signInDensity = LocalDensity.current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .graphicsLayer {
                                shadowElevation = with(signInDensity) { (if (c.isDark) 6.dp else 3.dp).toPx() }
                                shape = googleBtnShape
                                clip = true
                                ambientShadowColor = googleBtnShadow
                                spotShadowColor = googleBtnShadow
                            }
                            .background(googleBtnBg)
                            .border(
                                width = if (c.isDark) 0.dp else 0.6.dp,
                                color = if (c.isDark) Color.Transparent else Color.Black.copy(alpha = 0.06f),
                                shape = googleBtnShape
                            )
                            .appleSpringPress(pressedScale = 0.96f) { vm.startOAuthLogin("oauth-personal") },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Canvas(modifier = Modifier.size(16.dp)) {
                            val strokeW = size.minDimension * 0.21f
                            val inset = strokeW / 2f
                            val arcSize = androidx.compose.ui.geometry.Size(size.width - strokeW, size.height - strokeW)
                            val tl = Offset(inset, inset)
                            // Red top arc
                            drawArc(color = Color(0xFFEA4335), startAngle = -150f, sweepAngle = 105f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeW, cap = StrokeCap.Butt))
                            // Yellow left arc
                            drawArc(color = Color(0xFFFBBC05), startAngle = 150f, sweepAngle = 60f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeW, cap = StrokeCap.Butt))
                            // Green bottom arc
                            drawArc(color = Color(0xFF34A853), startAngle = 45f, sweepAngle = 105f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeW, cap = StrokeCap.Butt))
                            // Blue right arc + crossbar
                            drawArc(color = Color(0xFF4285F4), startAngle = -10f, sweepAngle = 55f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeW, cap = StrokeCap.Butt))
                            drawLine(
                                color = Color(0xFF4285F4),
                                start = Offset(size.width * 0.50f, size.height * 0.50f),
                                end = Offset(size.width - inset * 0.2f, size.height * 0.50f),
                                strokeWidth = strokeW,
                                cap = StrokeCap.Butt
                            )
                        }
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = trUi("使用 Google 登录", "Continue with Google"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1F1F1F)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val subPillBg = if (c.isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.045f)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(subPillBg)
                                .appleSpringPress(pressedScale = 0.95f) {
                                    vm.dismissSignInPrompt()
                                    vm.loadSettingsCenter()
                                    settingsInitialTab = 6
                                    settingsAutoOpenAction = "gcp"
                                    showSettingsScreen = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = trUi("Vertex AI", "Vertex AI"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(subPillBg)
                                .appleSpringPress(pressedScale = 0.95f) {
                                    vm.dismissSignInPrompt()
                                    vm.loadSettingsCenter()
                                    settingsInitialTab = 0
                                    settingsAutoOpenAction = "apiKey"
                                    showSettingsScreen = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "API Key",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textSecondary
                            )
                        }
                    }
                }
            }
        }

    state.inAppOnboardingUrl?.let { onboardingUrl ->
        OnboardingWebViewDialog(
            url = onboardingUrl,
            onOpenInBrowser = {
                vm.dismissInAppOnboarding()
                vm.openExternalUrl(onboardingUrl)
            },
            onExternalUrl = { extUrl ->
                vm.openExternalUrl(extUrl)
            },
            onDismiss = { vm.dismissInAppOnboarding() }
        )
    }

    inspectedSlashCommand?.let { cmd ->
        AgyCompactDialog(
            onDismissRequest = { inspectedSlashCommand = null },
            maxWidth = 320.dp
        ) {
            Text(
                text = "/${cmd.name}",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = c.accent
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = cmd.description.ifBlank { trUi("暂无说明", "No description") },
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = c.textPrimary
                )
            }
        }
    }

    previewRequest?.let { (items, idx) ->
        MediaPreviewDialog(
            items = items,
            initialIndex = idx,
            resolveFile = { path, isVideo -> vm.resolvePreviewFile(path, isVideo) },
            onDismiss = { previewRequest = null }
        )
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerSessionRow(
    session: SessionSummary,
    selected: Boolean,
    showCwdSubtitle: Boolean,
    isLiveVoice: Boolean = false,
    isRunning: Boolean = false,
    isUnreadCompleted: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit = {}
) {
    val c = agyColors()
    val selBg = if (c.isDark) Color.White.copy(alpha = 0.085f) else Color.Black.copy(alpha = 0.055f)
    val rowBg by animateColorAsState(
        targetValue = if (selected) selBg else Color.Transparent,
        animationSpec = tween(180),
        label = "drawerRowBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(rowBg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 9.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (session.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = trUi("已置顶", "Pinned"),
                    tint = c.textMuted,
                    modifier = Modifier.size(12.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                Text(
                    text = session.title,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = if (selected) c.textPrimary else c.textPrimary.copy(alpha = 0.84f),
                    fontWeight = if (selected || isLiveVoice || isUnreadCompleted || isRunning) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    )
                )
                if (showCwdSubtitle && session.cwd.isNotBlank()) {
                    Text(
                        text = session.cwd.substringAfterLast('/').ifEmpty { session.cwd },
                        fontSize = 10.5.sp,
                        lineHeight = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        )
                    )
                }
            }
        }
        SessionStatusIndicator(
            isLiveVoice = isLiveVoice,
            isRunning = isRunning,
            isUnreadCompleted = isUnreadCompleted
        )
    }
}

@Composable
private fun ComposerAddMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val c = agyColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = c.textPrimary,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.textPrimary
        )
    }
}

@Composable
private fun EngineBootCapsule(
    phaseLabel: String,
    isDone: Boolean,
    isSyncing: Boolean,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val progress = remember { Animatable(0.08f) }
    LaunchedEffect(isSyncing, isDone) {
        when {
            isDone -> progress.animateTo(1f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
            isSyncing -> progress.animateTo(
                targetValue = 0.90f,
                animationSpec = tween(durationMillis = 2400, easing = CubicBezierEasing(0.18f, 0.86f, 0.28f, 1f))
            )
            else -> {
                if (progress.value > 0.42f) progress.snapTo(0.08f)
                progress.animateTo(0.38f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
            }
        }
    }

    val shimmer = rememberInfiniteTransition(label = "bootCapsuleShimmer")
    val shimmerPhase by shimmer.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bootShimmerPhase"
    )
    val pillBg = if (c.isDark) c.surfaceElevated.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.96f)
    val railBlue = Color(0xFF4F86F7)
    val railViolet = Color(0xFF8C6FF0)
    val railCoral = Color(0xFFE06C75)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = pillBg,
        shadowElevation = if (c.isDark) 2.dp else 4.dp,
        border = BorderStroke(
            width = 0.65.dp,
            color = if (isDone) c.green.copy(alpha = 0.40f) else c.border.copy(alpha = if (c.isDark) 0.72f else 0.55f)
        )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 14.dp, top = 7.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                AnimatedContent(
                    targetState = isDone,
                    transitionSpec = {
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.65f, animationSpec = tween(170))) togetherWith
                            (fadeOut(tween(110)) + scaleOut(targetScale = 0.7f, animationSpec = tween(110)))
                    },
                    label = "bootIcon"
                ) { done ->
                    if (done) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = c.green,
                            modifier = Modifier.size(13.5.dp)
                        )
                    } else {
                        TriDotOrbitLoader(
                            modifier = Modifier.size(13.5.dp),
                            color = railBlue
                        )
                    }
                }
                AnimatedContent(
                    targetState = phaseLabel,
                    transitionSpec = {
                        (fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 2 }) togetherWith
                            (fadeOut(tween(110)) + slideOutVertically(tween(140)) { -it / 2 })
                    },
                    label = "bootPhaseText"
                ) { label ->
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDone) c.green else c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Crisp inset Gemini-spectrum shimmer rail (GPU-drawn, zero layout thrash)
            Canvas(
                modifier = Modifier
                    .padding(start = 14.dp, end = 14.dp, bottom = 5.dp)
                    .width(76.dp)
                    .height(2.5.dp)
            ) {
                val r = size.height / 2f
                val corner = androidx.compose.ui.geometry.CornerRadius(r, r)
                drawRoundRect(
                    color = c.border.copy(alpha = if (c.isDark) 0.40f else 0.48f),
                    cornerRadius = corner,
                    size = size
                )
                val fillW = (size.width * progress.value.coerceIn(0f, 1f))
                if (fillW > 0f) {
                    val clampedW = fillW.coerceAtLeast(size.height)
                    if (isDone) {
                        drawRoundRect(
                            color = c.green,
                            cornerRadius = corner,
                            size = androidx.compose.ui.geometry.Size(clampedW, size.height)
                        )
                    } else {
                        val bandCenter = clampedW * shimmerPhase
                        val bandHalf = (size.width * 0.28f).coerceAtLeast(18f)
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(railBlue, railViolet, railCoral, railViolet, railBlue),
                                startX = bandCenter - bandHalf,
                                endX = bandCenter + bandHalf
                            ),
                            cornerRadius = corner,
                            size = androidx.compose.ui.geometry.Size(clampedW, size.height)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallActionPill(
    label: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    val c = agyColors()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (primary) c.accent else c.surfaceSubtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (primary) c.onAccent else c.textPrimary
        )
    }
}

@Composable
private fun MinimalEmptyState(
    greetingIndex: Int,
    isReady: Boolean = true,
    replayNonce: Int = 0
) {
    val c = agyColors()
    val density = LocalDensity.current
    val greetingPair = WELCOME_GREETINGS[greetingIndex.coerceIn(WELCOME_GREETINGS.indices)]
    val greeting = trUi(greetingPair.first, greetingPair.second)
    val textMeasurer = rememberTextMeasurer()

    // Frame-locked render channels (read strictly in graphicsLayer / drawWithContent -> zero recomposition, zero frame lag)
    var starAlpha by remember { mutableFloatStateOf(0f) }
    var starX by remember { mutableFloatStateOf(0f) }
    var starY by remember { mutableFloatStateOf(0f) }
    var starScaleX by remember { mutableFloatStateOf(0.18f) }
    var starScaleY by remember { mutableFloatStateOf(0.18f) }
    var starRot by remember { mutableFloatStateOf(-110f) }
    var revealEndFrac by remember { mutableFloatStateOf(0f) }
    var haloProgress by remember { mutableFloatStateOf(0f) }
    var animFullySettled by remember { mutableStateOf(false) }

    val starRestDp = 42.dp
    val starRollDp = 24.dp
    val starGapDp = 14.dp
    val rollScale = starRollDp.value / starRestDp.value
    // Material 3 emphasized curves + true physics constants
    val emphasizedDecel = remember { CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f) }
    val rollEase = remember { CubicBezierEasing(0.32f, 0f, 0.22f, 1f) }
    val softEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, bottom = 22.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        val maxTextWidthPx = with(density) { constraints.maxWidth.toFloat().coerceAtLeast(120f) }
        val baseStyle = remember(c.textPrimary) {
            TextStyle(
                fontSize = 25.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.3).sp,
                color = c.textPrimary,
                textAlign = TextAlign.Center
            )
        }
        val measuredBase = remember(greeting, baseStyle, textMeasurer) {
            textMeasurer.measure(greeting, style = baseStyle, maxLines = 1, softWrap = false)
        }
        val fittedFontSizeSp = remember(measuredBase.size.width, maxTextWidthPx) {
            if (measuredBase.size.width > maxTextWidthPx && measuredBase.size.width > 0) {
                (25f * maxTextWidthPx / measuredBase.size.width).coerceIn(16f, 25f)
            } else 25f
        }
        val fittedStyle = remember(fittedFontSizeSp, baseStyle) {
            baseStyle.copy(
                fontSize = fittedFontSizeSp.sp,
                lineHeight = (fittedFontSizeSp * 1.32f).sp
            )
        }
        val measuredText = remember(greeting, fittedStyle, textMeasurer) {
            textMeasurer.measure(greeting, style = fittedStyle, maxLines = 1, softWrap = false)
        }

        val textW = measuredText.size.width.toFloat().coerceAtLeast(1f)
        val textH = measuredText.size.height.toFloat().coerceAtLeast(1f)
        val starRestPx = with(density) { starRestDp.toPx() }
        val starRollPx = with(density) { starRollDp.toPx() }
        val gapPx = with(density) { starGapDp.toPx() }
        val dropOffsetPx = with(density) { 74.dp.toPx() }
        val hopAmpPx = with(density) { 4.dp.toPx() }
        val leapPeakAboveRestPx = with(density) { 38.dp.toPx() }
        // Wide photographic smoothstep fade trail (~48% of line width, clamped 84–136 dp) for silky light-to-deep reveal
        val trailW = (textW * 0.48f).coerceIn(
            with(density) { 84.dp.toPx() },
            with(density) { 136.dp.toPx() }
        )

        // Coordinate origin = center of resting star slot (x=0 center, y=0 resting star center)
        val textCenterY = starRestPx / 2f + gapPx + textH / 2f
        val startRollX = -textW / 2f + starRollPx * 0.10f
        val endRollX = textW / 2f + starRollPx * 0.45f
        // Physical no-slip rolling angle (circumference = PI * diameter)
        val rollDistPx = (endRollX - startRollX).coerceAtLeast(1f)
        val naturalRollDeg = (rollDistPx / (PI.toFloat() * starRollPx)) * 360f

        LaunchedEffect(isReady, greeting, replayNonce) {
            animFullySettled = false
            haloProgress = 0f
            revealEndFrac = 0f
            starAlpha = 0f
            starScaleX = 0.24f
            starScaleY = 0.24f
            starRot = -120f
            starX = startRollX
            starY = textCenterY - dropOffsetPx

            // Keep center completely blank until engine is READY
            if (!isReady) return@LaunchedEffect

            // Unhurried pause so the green ✓ capsule settles cleanly first
            kotlinx.coroutines.delay(180L)

            val clock = Animatable(0f)

            // 1. True gravity free-fall (y = u^2) with slow smoothstep fade-in (light -> deep) & downward stretch (520ms)
            clock.snapTo(0f)
            clock.animateTo(1f, tween(520, easing = LinearEasing)) {
                val u = value
                val grav = u * u
                // Gentle cubic smoothstep fade: stays translucent near top, deepens gradually into impact (~0.88)
                val fade = u * u * (3f - 2f * u) * 0.88f
                val grow = softEase.transform(u)
                val stretch = sin(u * PI).toFloat() * 0.14f
                starAlpha = fade
                starX = startRollX
                starY = (textCenterY - dropOffsetPx) + dropOffsetPx * grav
                val baseSc = 0.24f + (rollScale - 0.24f) * grow
                // Volume-preserving stretch (sx * sy ≈ 1)
                starScaleX = baseSc / (1f + stretch)
                starScaleY = baseSc * (1f + stretch)
                starRot = -120f * (1f - grow)
            }

            // 1b. Volume-preserving impact squash & organic rebound (190ms) — star finishes deepening to 1.0
            val squashSink = starRollPx * 0.13f
            clock.snapTo(0f)
            clock.animateTo(1f, tween(80, easing = emphasizedDecel)) {
                val u = value
                val sy = 1f - 0.22f * u
                starScaleY = rollScale * sy
                starScaleX = rollScale / sy
                starY = textCenterY + squashSink * u
                starAlpha = 0.88f + 0.06f * u
            }
            clock.snapTo(0f)
            clock.animateTo(1f, tween(110, easing = softEase)) {
                val u = value
                val sy = 0.78f + 0.22f * u
                starScaleY = rollScale * sy
                starScaleX = rollScale / sy
                starY = textCenterY + squashSink * (1f - u)
                starAlpha = 0.94f + 0.06f * u
            }
            starAlpha = 1f

            // 2 + 3. Single unified clock from roll -> quarter-pipe bank turn -> parabolic arc home -> halo settle
            // (Zero parallel Animatables, zero dead stop, C0+tangent continuous trajectory at 120 Hz)
            val rollMs = ((textW / with(density) { 1.dp.toPx() }) * 4.2f).coerceIn(1150f, 1480f)
            val leapMs = 860f
            val haloStartOffsetMs = rollMs + leapMs * 0.74f
            val haloDurMs = 660f
            val totalFlightMs = maxOf(rollMs + leapMs, haloStartOffsetMs + haloDurMs)

            val maxRevealPx = textW + trailW
            val rollEndRevealFrac = ((endRollX + textW / 2f + trailW * 0.22f) / maxRevealPx).coerceIn(0f, 1f)
            val bankOutX = endRollX + with(density) { 26.dp.toPx() }
            val bankOutY = textCenterY - with(density) { 2.dp.toPx() }
            val apexX = endRollX * 0.22f
            val apexY = -leapPeakAboveRestPx
            // Roll right = clockwise (+); leap back left = counter-clockwise (-), landing upright at 0° mod 360°
            val leapAlignedDeg = (kotlin.math.floor((naturalRollDeg - 80f) / 360f) * 360f)
            val leapEase = CubicBezierEasing(0.36f, 0f, 0.22f, 1f)
            val rotSettleEase = CubicBezierEasing(0.28f, 0f, 0.24f, 1f)
            val inkTailEase = CubicBezierEasing(0.25f, 0f, 0.20f, 1f)

            val flightClock = Animatable(0f)
            flightClock.animateTo(
                targetValue = totalFlightMs,
                animationSpec = tween(durationMillis = totalFlightMs.toInt(), easing = LinearEasing)
            ) {
                val ms = value
                if (ms <= rollMs) {
                    val s = (ms / rollMs).coerceIn(0f, 1f)
                    val t = rollEase.transform(s)
                    val curX = startRollX + rollDistPx * t
                    // Exact integer bounce count (2.0) guarantees star lands flush on textCenterY at s=0 and s=1
                    val hopPhase = (t * 2f) % 1f
                    val env = sin(t * PI).toFloat()
                    val hop = 4f * hopPhase * (1f - hopPhase) * hopAmpPx * env
                    starX = curX
                    starY = textCenterY - hop
                    starScaleX = rollScale
                    starScaleY = rollScale
                    starRot = naturalRollDeg * t
                    val maskHeadPx = (curX + textW / 2f + trailW * 0.22f).coerceIn(0f, maxRevealPx)
                    revealEndFrac = maskHeadPx / maxRevealPx
                } else {
                    val rawU = ((ms - rollMs) / leapMs).coerceIn(0f, 1f)
                    val u = leapEase.transform(rawU)
                    val inv = 1f - u
                    // Single cubic Bezier carving rightward out of the roll, curving up and gliding home to (0, 0)
                    val b0 = inv * inv * inv
                    val b1 = 3f * inv * inv * u
                    val b2 = 3f * inv * u * u
                    starX = b0 * endRollX + b1 * bankOutX + b2 * apexX
                    starY = b0 * textCenterY + b1 * bankOutY + b2 * apexY

                    // Reverse momentum into counter-clockwise glide back to upright 0° mod 360°
                    val rT = rotSettleEase.transform(rawU)
                    starRot = naturalRollDeg + (leapAlignedDeg - naturalRollDeg) * rT

                    // Smooth growth rollScale -> 1.0 with subtle elastic cushion on arrival (no competing spring coroutine)
                    val gT = softEase.transform(rawU)
                    val baseSc = rollScale + (1f - rollScale) * gT
                    val turnSquash = if (rawU < 0.28f) {
                        sin((rawU / 0.28f) * PI).toFloat() * 0.08f
                    } else 0f
                    val landBounce = if (rawU > 0.72f) {
                        val lv = (rawU - 0.72f) / 0.28f
                        sin(lv * PI).toFloat() * 0.055f * (1f - lv * 0.4f)
                    } else 0f
                    val syMod = 1f - turnSquash + landBounce
                    starScaleY = baseSc * syMod
                    starScaleX = baseSc / syMod

                    // Final characters softly deepen to 100% ink over the first 580ms of the leap
                    val inkU = ((ms - rollMs) / 580f).coerceIn(0f, 1f)
                    revealEndFrac = rollEndRevealFrac + (1f - rollEndRevealFrac) * inkTailEase.transform(inkU)
                }

                haloProgress = if (ms >= haloStartOffsetMs) {
                    emphasizedDecel.transform(((ms - haloStartOffsetMs) / haloDurMs).coerceIn(0f, 1f))
                } else 0f
            }
            starRot = 0f
            starX = 0f
            starY = 0f
            starScaleX = 1f
            starScaleY = 1f
            revealEndFrac = 1f
            haloProgress = 1f
            animFullySettled = true
        }

        // Fixed stage holding resting icon slot + gap + single-line greeting (zero jump or re-measure)
        Box(contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.size(starRestDp))
                Spacer(Modifier.height(starGapDp))

                Text(
                    text = greeting,
                    style = fittedStyle,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .graphicsLayer {
                            compositingStrategy = if (animFullySettled) {
                                CompositingStrategy.Auto
                            } else {
                                CompositingStrategy.Offscreen
                            }
                            alpha = if (isReady) 1f else 0f
                        }
                        .drawWithContent {
                            if (animFullySettled) {
                                drawContent()
                            } else {
                                val maskHeadPx = revealEndFrac * (size.width + trailW)
                                if (maskHeadPx > 0f) {
                                    drawContent()
                                    val fadeStart = maskHeadPx - trailW
                                    if (fadeStart < size.width) {
                                        val drawL = fadeStart.coerceIn(0f, size.width)
                                        val drawR = maskHeadPx.coerceIn(0f, size.width)
                                        if (drawR > drawL) {
                                            // True cubic smoothstep alpha stops (1 -> 0.84 -> 0.50 -> 0.16 -> 0)
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    colorStops = arrayOf(
                                                        0.00f to Color.Black,
                                                        0.25f to Color.Black.copy(alpha = 0.84f),
                                                        0.50f to Color.Black.copy(alpha = 0.50f),
                                                        0.75f to Color.Black.copy(alpha = 0.16f),
                                                        1.00f to Color.Transparent
                                                    ),
                                                    startX = fadeStart,
                                                    endX = maskHeadPx.coerceAtLeast(fadeStart + 1f)
                                                ),
                                                topLeft = Offset(drawL, 0f),
                                                size = androidx.compose.ui.geometry.Size(drawR - drawL, size.height),
                                                blendMode = BlendMode.DstIn
                                            )
                                        }
                                        if (maskHeadPx < size.width) {
                                            drawRect(
                                                color = Color.Transparent,
                                                topLeft = Offset(maskHeadPx.coerceAtLeast(0f), 0f),
                                                size = androidx.compose.ui.geometry.Size(
                                                    (size.width - maskHeadPx.coerceAtLeast(0f)).coerceAtLeast(0f),
                                                    size.height
                                                ),
                                                blendMode = BlendMode.Clear
                                            )
                                        }
                                    }
                                }
                            }
                        }
                )
            }

            // Soft Gemini-spectrum halo bloom centered on resting star slot
            Canvas(
                modifier = Modifier
                    .size(starRestDp)
                    .graphicsLayer { clip = false }
            ) {
                val p = haloProgress
                if (p > 0f && p < 1f) {
                    val alpha = (1f - p) * (if (c.isDark) 0.42f else 0.30f)
                    val radius = size.minDimension * (0.62f + 0.90f * p)
                    if (radius > 0f && radius.isFinite()) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF4F86F7).copy(alpha = alpha),
                                    Color(0xFF8C6FF0).copy(alpha = alpha * 0.65f),
                                    Color(0xFFE06C75).copy(alpha = alpha * 0.30f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = radius
                            ),
                            center = center,
                            radius = radius
                        )
                    }
                }
            }

            // Rolling & leaping Gemini star drawn directly in graphicsLayer
            GeminiSparkleIcon(
                size = starRestDp,
                modifier = Modifier.graphicsLayer {
                    translationX = starX
                    translationY = starY
                    scaleX = starScaleX
                    scaleY = starScaleY
                    rotationZ = starRot
                    alpha = starAlpha
                }
            )
        }
    }
}

@Composable
private fun WorkspaceDialog(
    current: String,
    additionalDirs: List<String>,
    onConfirm: (String, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    var path by remember(current) { mutableStateOf(current) }
    var extraList by remember(additionalDirs) { mutableStateOf(additionalDirs) }
    var extraInput by remember { mutableStateOf("") }
    val presets = listOf("/sdcard", "/sdcard/Download", "/data/adb/agy-root")
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.appleDialogEntrance(),
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceElevated,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        title = { Text(trUi("工作区与附加目录", "Workspace & Extra Dirs"), fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text(trUi("主工作区", "Primary workspace")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        val active = path == p
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) c.accentContainer else c.surfaceSubtle)
                                .clickable { path = p }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                p.substringAfterLast('/').ifEmpty { p },
                                fontSize = 11.5.sp,
                                color = if (active) c.onAccentContainer else c.textSecondary
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.6.dp, color = c.border)
                Text(trUi("附加目录 (--add-dir)", "Additional dirs (--add-dir)"), fontSize = 12.sp, color = c.accent, fontWeight = FontWeight.Medium)
                extraList.forEachIndexed { idx, dir ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(dir, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = c.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { extraList = extraList.filterIndexed { i, _ -> i != idx } }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = trUi("移除", "Remove"), tint = c.textMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = extraInput,
                        onValueChange = { extraInput = it },
                        placeholder = { Text("/data/adb") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = extraInput.isNotBlank(),
                        onClick = {
                            extraList = (extraList + extraInput.trim()).distinct()
                            extraInput = ""
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accentContainer, contentColor = c.onAccentContainer)
                    ) { Text(trUi("添加", "Add")) }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(path, extraList) },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) { Text(trUi("应用", "Apply")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(trUi("取消", "Cancel"), color = c.textSecondary) }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OnboardingWebViewDialog(
    url: String,
    onOpenInBrowser: () -> Unit,
    onExternalUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val context = LocalContext.current
    val surfaceArgb = c.surface.toArgb()
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }

    DisposableEffect(Unit) {
        onDispose {
            webViewHolder[0]?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.destroy()
                }
            }
            webViewHolder[0] = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(min = 380.dp, max = 560.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(c.surface)
                .border(0.8.dp, c.border.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = trUi("Google 登录", "Google Sign-In"),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = onOpenInBrowser,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = trUi("浏览器打开", "Open in Browser"),
                            fontSize = 12.sp,
                            color = c.accent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = trUi("关闭", "Close"),
                            tint = c.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = c.border.copy(alpha = 0.35f), thickness = 0.6.dp)
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = {
                    WebView(context).apply {
                        webViewHolder[0] = this
                        setBackgroundColor(surfaceArgb)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        @Suppress("DEPRECATION")
                        settings.databaseEnabled = true
                        settings.setSupportMultipleWindows(true)
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url ?: return false
                                val targetStr = target.toString()
                                val host = target.host?.lowercase().orEmpty()
                                val scheme = target.scheme?.lowercase().orEmpty()
                                if (host == "127.0.0.1" || host == "localhost") {
                                    return false
                                }
                                if (scheme == "http" || scheme == "https") {
                                    onExternalUrl(targetStr)
                                    return true
                                }
                                return false
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?
                            ): Boolean {
                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                val tempWv = WebView(context).apply {
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            v: WebView?,
                                            req: WebResourceRequest?
                                        ): Boolean {
                                            val target = req?.url ?: return false
                                            val scheme = target.scheme?.lowercase().orEmpty()
                                            if (scheme == "http" || scheme == "https") {
                                                onExternalUrl(target.toString())
                                            }
                                            runCatching { v?.destroy() }
                                            return true
                                        }
                                    }
                                }
                                transport.webView = tempWv
                                resultMsg.sendToTarget()
                                return true
                            }
                        }
                        loadUrl(url)
                    }
                },
                update = { wv ->
                    if (wv.url != url) {
                        wv.loadUrl(url)
                    }
                }
            )
        }
    }
}
