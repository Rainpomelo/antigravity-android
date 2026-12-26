package com.antigravity.mobile.ui

import android.Manifest
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.AudioCaptureHelper
import com.antigravity.mobile.core.ChatMessage
import com.antigravity.mobile.core.ConnectionState
import com.antigravity.mobile.core.ExecutionMode
import com.antigravity.mobile.core.OrchestratorModelCatalog
import com.antigravity.mobile.core.ParticleScope
import com.antigravity.mobile.core.QuickPermissionPreset
import com.antigravity.mobile.core.SessionSummary
import com.antigravity.mobile.core.SubagentRef
import com.antigravity.mobile.core.ThemeMode
import com.antigravity.mobile.core.isAppEn
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.components.*
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.launch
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

@Composable
fun MainScreen(vm: MainViewModel) {
    val c = agyColors()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settingsState by vm.settingsState.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()

    val drawerState = rememberAppleDrawerState(initialOpen = false)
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
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showModelSheet by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    var showCwdDialog by remember { mutableStateOf(false) }
    var showPermissionMenu by remember { mutableStateOf(false) }
    var showComposerAddMenu by remember { mutableStateOf(false) }
    var showContextSheet by remember { mutableStateOf(false) }
    var actionSheetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var renameTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var deleteTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var showCliUpdateSheet by remember { mutableStateOf(false) }
    var showAccountQuotaSheet by remember { mutableStateOf(false) }
    var inspectedSubagent by remember { mutableStateOf<SubagentRef?>(null) }
    val expandedWorkspaces = remember { mutableStateMapOf<String, Boolean>() }

    var newChatNonce by remember { mutableIntStateOf(0) }
    var greetingIndex by remember { mutableIntStateOf(Random.nextInt(WELCOME_GREETINGS.size)) }
    var lastGreetingKey by remember { mutableStateOf<Triple<String?, Boolean, Int>?>(null) }
    val isEmptyChat = state.messages.isEmpty() && !state.isLoadingSession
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

    val filteredSlashCommands = remember(inputText, state.slashCommands) {
        if (!inputText.startsWith("/") || inputText.contains(" ") || inputText.contains("\n")) {
            emptyList()
        } else {
            val q = inputText.removePrefix("/")
            state.slashCommands.filter {
                q.isEmpty() ||
                    it.name.contains(q, ignoreCase = true) ||
                    it.description.contains(q, ignoreCase = true)
            }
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
        if (txt.isNotEmpty() || state.attachedImages.isNotEmpty() || state.attachedFiles.isNotEmpty()) {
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
    var mainComposerRecording by remember { mutableStateOf(false) }

    fun startMainComposerRecording() {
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
        if (granted) {
            startMainComposerRecording()
        } else {
            Toast.makeText(context, AppI18n.tr("需要麦克风权限才能语音输入", "Microphone permission is required for voice input"), Toast.LENGTH_SHORT).show()
        }
    }

    fun onMicButtonClick() {
        if (state.connectionState != ConnectionState.READY) return
        if (!AudioCaptureHelper.hasRecordPermission(context)) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startMainComposerRecording()
    }

    LaunchedEffect(isAudioRecording) {
        if (!isAudioRecording && mainComposerRecording) {
            mainComposerRecording = false
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.attachImageUri(uri)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.attachFileUri(uri)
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
            vm.attachImageUri(uri)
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

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollFwd) ->
                if (scrolling) {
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
            listState.scrollToItem(state.messages.size)
        } else {
            if (curLastUserMsgId != null && curLastUserMsgId != lastSeenUserMsgId) {
                lastSeenUserMsgId = curLastUserMsgId
                followBottom = true
            }
            if (followBottom && !listState.isScrollInProgress) {
                listState.scrollToItem(state.messages.size)
            }
        }
    }

    val isEn = isAppEn()
    val defaultModelLabel = trUi("默认模型", "Default model")
    val currentModelName = remember(state.configOptions, state.orchestratorPlanner, settingsState.availableModels, defaultModelLabel) {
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
        ConnectionState.CONNECTING -> c.amber
        ConnectionState.AUTH_REQUIRED, ConnectionState.ERROR -> c.red
        ConnectionState.DISCONNECTED -> c.textMuted
    }

    AppleSpringDrawer(
        drawerState = drawerState,
        drawerWidth = 280.dp,
        drawerContainerColor = c.surface,
        drawerCornerRadius = 24.dp,
        gesturesEnabled = !showSettingsScreen,
        drawerContent = {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GeminiSparkleIcon(size = 18.dp)
                            Text(
                                "Antigravity",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary
                            )
                        }
                        IconButton(onClick = { vm.refreshSessions() }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = trUi("刷新", "Refresh"), tint = c.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }

                    // Compact action row: New Chat + Workspace picker side by side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.secondaryContainer)
                                .clickable {
                                    newChatNonce++
                                    vm.newConversation()
                                    scope.launch { drawerState.close() }
                                }
                                .padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.onSecondaryContainer, modifier = Modifier.size(15.dp))
                            Text(
                                trUi("新对话", "New chat"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.onSecondaryContainer,
                                maxLines = 1
                            )
                        }

                        val cwdLabel = state.workspaceCwd.trimEnd('/').substringAfterLast('/').ifEmpty { state.workspaceCwd }
                        Row(
                            modifier = Modifier
                                .widthIn(max = 118.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceElevated.copy(alpha = 0.8f))
                                .clickable { showCwdDialog = true }
                                .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = trUi("工作区", "Workspace"), tint = c.textSecondary, modifier = Modifier.size(14.dp))
                            Text(
                                text = cwdLabel,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (state.additionalDirs.isNotEmpty()) {
                                Text(
                                    text = "+${state.additionalDirs.size}",
                                    fontSize = 10.5.sp,
                                    color = c.textMuted
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(13.dp))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 2.dp, top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            trUi("近期对话", "Recent chats"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textMuted
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .clickable { vm.toggleGroupSessionsByWorkspace() }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderCopy,
                                contentDescription = null,
                                tint = if (state.groupSessionsByWorkspace) c.accent else c.textMuted,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (state.groupSessionsByWorkspace) trUi("按工作区", "By folder") else trUi("全部列表", "All"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (state.groupSessionsByWorkspace) c.accent else c.textMuted
                            )
                        }
                    }

                    val defaultWsLabel = trUi("默认工作区", "Default workspace")
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        if (state.sessions.isEmpty()) {
                            item {
                                Text(
                                    text = trUi("暂无历史对话", "No conversations yet"),
                                    fontSize = 12.5.sp,
                                    color = c.textMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                                )
                            }
                        } else if (state.groupSessionsByWorkspace) {
                            val pinnedList = state.sessions.filter { it.isPinned }
                            if (pinnedList.isNotEmpty()) {
                                item(key = "hdr_pinned") {
                                    Text(
                                        text = trUi("已置顶", "Pinned"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.accent,
                                        modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 1.dp)
                                    )
                                }
                                items(pinnedList, key = { "pin_${it.sessionId}" }) { s ->
                                    DrawerSessionRow(
                                        session = s,
                                        selected = s.sessionId == state.currentSessionId,
                                        showCwdSubtitle = true,
                                        isRunning = s.sessionId in state.runningSessionIds,
                                        isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                        onClick = {
                                            vm.openSession(s)
                                            scope.launch { drawerState.close() }
                                        },
                                        onLongClick = { actionSheetSession = s },
                                        onMoreClick = { actionSheetSession = s }
                                    )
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

                            groups.forEach { (cwdPath, groupList) ->
                                val isExpanded = expandedWorkspaces[cwdPath] ?: (cwdPath == state.workspaceCwd || groups.size <= 3)
                                val isActiveWs = cwdPath == state.workspaceCwd
                                item(key = "wshdr_$cwdPath") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isExpanded || isActiveWs) c.surfaceElevated.copy(alpha = 0.6f) else Color.Transparent)
                                            .clickable { expandedWorkspaces[cwdPath] = !isExpanded }
                                            .padding(horizontal = 8.dp, vertical = 5.5.dp),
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
                                                tint = if (isActiveWs) c.accent else c.textMuted,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = cwdPath.substringAfterLast('/').ifEmpty { cwdPath },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isActiveWs) c.textPrimary else c.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val wsHasRunning = groupList.any { it.sessionId in state.runningSessionIds }
                                            val wsHasUnread = !wsHasRunning && groupList.any { it.sessionId in state.unreadCompletedSessionIds }
                                            if (wsHasRunning) {
                                                TriDotOrbitLoader(
                                                    modifier = Modifier.size(11.dp),
                                                    color = c.accent
                                                )
                                            } else if (wsHasUnread) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(c.green)
                                                )
                                            }
                                            Text(
                                                text = "${groupList.size}",
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = c.textMuted
                                            )
                                            val wsChevronRot by animateFloatAsState(
                                                targetValue = if (isExpanded) 180f else 0f,
                                                animationSpec = AgyMotion.AppleChevronSpring,
                                                label = "wsChevronRot"
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                tint = c.textMuted,
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .graphicsLayer { rotationZ = wsChevronRot }
                                            )
                                        }
                                    }
                                }
                                item(key = "ws_body_$cwdPath") {
                                    AnimatedVisibility(
                                        visible = isExpanded,
                                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(130)),
                                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(100))
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            groupList.forEach { s ->
                                                DrawerSessionRow(
                                                    session = s,
                                                    selected = s.sessionId == state.currentSessionId,
                                                    showCwdSubtitle = false,
                                                    isRunning = s.sessionId in state.runningSessionIds,
                                                    isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                                    onClick = {
                                                        vm.openSession(s)
                                                        scope.launch { drawerState.close() }
                                                    },
                                                    onLongClick = { actionSheetSession = s },
                                                    onMoreClick = { actionSheetSession = s }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(state.sessions, key = { "flat_${it.sessionId}" }) { s ->
                                DrawerSessionRow(
                                    session = s,
                                    selected = s.sessionId == state.currentSessionId,
                                    showCwdSubtitle = true,
                                    isRunning = s.sessionId in state.runningSessionIds,
                                    isUnreadCompleted = s.sessionId in state.unreadCompletedSessionIds,
                                    onClick = {
                                        vm.openSession(s)
                                        scope.launch { drawerState.close() }
                                    },
                                    onLongClick = { actionSheetSession = s },
                                    onMoreClick = { actionSheetSession = s }
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.55f))

                    // Compact Account Profile & Live Quota Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.surfaceElevated.copy(alpha = 0.72f))
                            .clickable {
                                scope.launch { drawerState.close() }
                                vm.refreshAccountAndQuota(force = false)
                                showAccountQuotaSheet = true
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AccountAvatar(profile = state.accountProfile, size = 28.dp)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val accountTitle = state.accountProfile.displayName.ifBlank {
                                        state.accountProfile.email.ifBlank {
                                            if (state.quotaSummary.isLoading || state.connectionState == ConnectionState.CONNECTING) {
                                                trUi("正在读取账号...", "Loading account...")
                                            } else {
                                                trUi("未登录账号", "Not signed in")
                                            }
                                        }
                                    }
                                    AnimatedEllipsisText(
                                        text = accountTitle,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                        animate = state.accountProfile.displayName.isBlank() &&
                                            state.accountProfile.email.isBlank() &&
                                            (state.quotaSummary.isLoading || state.connectionState == ConnectionState.CONNECTING)
                                    )
                                    if (state.accountProfile.tierName.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(c.accentContainer)
                                                .padding(horizontal = 5.dp, vertical = 0.5.dp)
                                        ) {
                                            Text(
                                                text = shortTierBadge(state.accountProfile.tierName),
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.onAccentContainer,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                if (state.accountProfile.email.isNotBlank()) {
                                    Text(
                                        text = state.accountProfile.email,
                                        fontSize = 10.sp,
                                        color = c.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = trUi("查看额度", "View quota"),
                                tint = c.textMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        if (state.quotaSummary.groups.isNotEmpty()) {
                            HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.5f))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                state.quotaSummary.groups.take(3).forEach { grp ->
                                    val shortGrp = when (grp.groupName.trim().lowercase()) {
                                        "gemini models" -> "Gemini"
                                        "claude and gpt models" -> "Claude·GPT"
                                        else -> grp.displayName
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = shortGrp,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            @Composable
                                            fun miniPct(prefix: String, pct: Int?) {
                                                if (pct == null) return
                                                val pColor = when {
                                                    pct <= 15 -> c.red
                                                    pct <= 35 -> c.amber
                                                    else -> c.textSecondary
                                                }
                                                Text(
                                                    text = "$prefix $pct%",
                                                    fontSize = 10.5.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = if (pct <= 15) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = pColor
                                                )
                                            }
                                            miniPct("5h", grp.fiveHour?.remainingPercent)
                                            if (grp.fiveHour != null && grp.weekly != null) {
                                                Text("·", fontSize = 9.5.sp, color = c.textMuted)
                                            }
                                            miniPct(trUi("周", "Wk"), grp.weekly?.remainingPercent)
                                        }
                                    }
                                }
                            }
                        } else if (state.quotaSummary.isLoading) {
                            HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.5f))
                            AnimatedEllipsisText(
                                text = trUi("正在读取实时额度...", "Loading live quota..."),
                                fontSize = 10.5.sp,
                                color = c.textMuted
                            )
                        }
                    }

                    val hasAnyUpdate = state.cliUpdate.hasUpdate || state.appUpdate.hasUpdate
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                scope.launch { drawerState.close() }
                                vm.loadSettingsCenter()
                                showSettingsScreen = true
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(17.dp))
                            Text(trUi("设置", "Settings"), fontSize = 13.sp, color = c.textPrimary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (hasAnyUpdate) c.accentContainer else c.surfaceElevated)
                                    .clickable { openCliUpdateSheet() }
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    trUi("版本", "Updates"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (hasAnyUpdate) c.onAccentContainer else c.textMuted
                                )
                                if (hasAnyUpdate) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(c.accent)
                                    )
                                }
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(15.dp))
                        }
                    }
                }
        }
    ) {
        val isDarkTheme = when (state.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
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
        val glassBackdrop = rememberSoftGlassBackdropState()
        var containerSize by remember { mutableStateOf(IntSize.Zero) }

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
            if (particleAlpha > 0.01f) {
                AntigravityParticlesLayer(
                    isDark = isDarkTheme,
                    config = state.particleConfig,
                    alpha = particleAlpha,
                    touchController = particleTouch,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val topBarClearanceDp = statusTopDp + 64.dp

                // Main content area + persistent Gemini-Web centered-to-docked composer (backdrop source)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .softGlassBackdropSource(glassBackdrop)
                ) {
                    val density = LocalDensity.current
                    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(this).toDp() }
                    val navBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
                    val emptyRestingSpace by animateDpAsState(
                        targetValue = if (isEmptyChat) (maxHeight * 0.34f).coerceAtLeast(0.dp) else 0.dp,
                        animationSpec = tween(durationMillis = 420, easing = AgyMotion.EmphasizedDecelerate),
                        label = "composerEmptyRestingSpace"
                    )
                    val imeLift = if (isEmptyChat && imeBottomDp > 0.dp) imeBottomDp + 8.dp else imeBottomDp
                    val bottomSpacerHeight = maxOf(emptyRestingSpace + navBottomDp, imeLift)

                    Column(modifier = Modifier.fillMaxSize()) {
                        val chatVisualMode = when {
                            state.isLoadingSession -> 0
                            isEmptyChat -> 1
                            else -> 2
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                        .padding(top = topBarClearanceDp),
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
                                1 -> Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = topBarClearanceDp)
                                ) {
                                    MinimalEmptyState(greetingIndex = greetingIndex)
                                }
                                else -> {
                                    val canRetryNow = state.connectionState == ConnectionState.READY && !state.isStreaming
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = topBarClearanceDp + 6.dp,
                                            bottom = 26.dp
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(18.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(state.messages, key = { it.id }) { msg ->
                                            when (msg) {
                                                is ChatMessage.UserMessage -> UserMessageBubble(msg = msg)
                                                is ChatMessage.AssistantMessage -> AssistantMessageCard(
                                                    msg = msg,
                                                    canRetry = canRetryNow,
                                                    onRetry = { vm.retryAssistantMessage(msg.id) },
                                                    autoExpandThinking = state.autoExpandThinking,
                                                    executionMode = state.mode,
                                                    sessionId = state.currentSessionId,
                                                    onInspectSubagent = { inspectedSubagent = it }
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
                        if (chatVisualMode == 2) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.Transparent,
                                                0.45f to c.bg.copy(alpha = 0.72f),
                                                1.0f to c.bg.copy(alpha = 0.96f)
                                            )
                                        )
                                    )
                            )
                        }
                        }

                    // Non-blocking elicitation card inline above composer so chat above remains scrollable
                    var cachedElicitation by remember { mutableStateOf<com.antigravity.mobile.core.ElicitationRequest?>(null) }
                    LaunchedEffect(state.pendingElicitation) {
                        if (state.pendingElicitation != null) cachedElicitation = state.pendingElicitation
                    }
                    AnimatedVisibility(
                        visible = state.pendingElicitation != null,
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(150)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(110))
                    ) {
                        val activeReq = state.pendingElicitation ?: cachedElicitation
                        activeReq?.let { req ->
                            ElicitationComposerCard(
                                req = req,
                                onSubmit = { content -> vm.respondElicitation("accept", content) },
                                onCancel = { vm.respondElicitation("cancel", null) }
                            )
                        }
                    }

                    // Slash commands auto-popup (only when typing /...)
                    AnimatedVisibility(
                        visible = filteredSlashCommands.isNotEmpty(),
                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(140)),
                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(110))
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .heightIn(max = 188.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(c.surfaceElevated)
                        ) {
                            items(filteredSlashCommands) { cmd ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val next = "/${cmd.name} "
                                            inputFieldValue = TextFieldValue(next, TextRange(next.length))
                                        }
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

                    // Google Gemini Floating Composer Pill (borderless tonal elevation)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(c.surfaceElevated)
                    ) {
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
                                                        mimeType = f.mimeType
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
                                                        mimeType = att.mimeType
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

                val isCompactComposer = !isEmptyChat
                val hasDraftInput = inputText.isNotBlank() ||
                    state.attachedImages.isNotEmpty() ||
                    state.attachedFiles.isNotEmpty()
                val canSend = state.connectionState == ConnectionState.READY && hasDraftInput
                val isEngineReady = state.connectionState == ConnectionState.READY
                val isMainRecording = mainComposerRecording && isAudioRecording
                val modeVal = state.configOptions.firstOrNull { it.id == "mode" || it.category == "mode" }
                    ?.currentValue.orEmpty().lowercase()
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
                            onClick = { showComposerAddMenu = !showComposerAddMenu },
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

                        val density = LocalDensity.current
                        AppleSpringPopup(
                            expanded = showComposerAddMenu,
                            onDismissRequest = { showComposerAddMenu = false },
                            alignment = Alignment.BottomStart,
                            offset = IntOffset(
                                -with(density) { 26.dp.roundToPx() },
                                -with(density) { 18.dp.roundToPx() }
                            ),
                            transformOrigin = TransformOrigin(0.08f, 1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(
                                    start = 26.dp,
                                    end = 26.dp,
                                    top = 20.dp,
                                    bottom = 28.dp
                                )
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (c.isDark) c.surfaceElevated else c.bg,
                                    shadowElevation = 0.dp,
                                    border = BorderStroke(
                                        0.6.dp,
                                        c.border.copy(alpha = if (c.isDark) 0.70f else 0.85f)
                                    ),
                                    modifier = Modifier
                                        .width(164.dp)
                                        .applePopoverShadow(cornerRadius = 18.dp, isDark = c.isDark)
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
                                                inputFieldValue = TextFieldValue("/", TextRange(1))
                                                runCatching { composerFocusRequester.requestFocus() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                @Composable
                fun ContextRingControl(compact: Boolean) {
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
                                .clip(RoundedCornerShape(12.dp))
                                .appleSpringPress(
                                    pressedScale = 0.90f,
                                    enabled = !state.isSwitchingMode
                                ) {
                                    showPermissionMenu = !showPermissionMenu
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

                        val density = LocalDensity.current
                        AppleSpringPopup(
                            expanded = showPermissionMenu,
                            onDismissRequest = { showPermissionMenu = false },
                            alignment = Alignment.BottomEnd,
                            offset = IntOffset(
                                with(density) { 26.dp.roundToPx() },
                                -with(density) { 14.dp.roundToPx() }
                            ),
                            transformOrigin = TransformOrigin(0.92f, 1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(
                                    start = 26.dp,
                                    end = 26.dp,
                                    top = 20.dp,
                                    bottom = 28.dp
                                )
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(15.dp),
                                    color = if (c.isDark) c.surfaceElevated else c.bg,
                                    shadowElevation = 0.dp,
                                    border = BorderStroke(
                                        0.6.dp,
                                        c.border.copy(alpha = if (c.isDark) 0.70f else 0.85f)
                                    ),
                                    modifier = Modifier
                                        .width(232.dp)
                                        .applePopoverShadow(cornerRadius = 15.dp, isDark = c.isDark)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        QuickPermissionPreset.entries.forEach { preset ->
                                            val isSel = preset == activePreset
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (isSel) c.accentContainer.copy(alpha = 0.78f) else Color.Transparent
                                                        )
                                                        .clickable {
                                                            showPermissionMenu = false
                                                            vm.setQuickPermissionPreset(preset)
                                                        }
                                                        .padding(horizontal = 9.dp, vertical = 6.5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = presetIcon(preset),
                                                        contentDescription = null,
                                                        tint = if (isSel) c.onAccentContainer else c.textSecondary,
                                                        modifier = Modifier.size(14.5.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = preset.label(isEn),
                                                            fontSize = 12.5.sp,
                                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                                            color = if (isSel) c.onAccentContainer else c.textPrimary
                                                        )
                                                        Text(
                                                            text = preset.subtitle(isEn),
                                                            fontSize = 10.5.sp,
                                                            lineHeight = 13.5.sp,
                                                            color = if (isSel) {
                                                                c.onAccentContainer.copy(alpha = 0.8f)
                                                            } else {
                                                                c.textMuted
                                                            },
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    if (isSel) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = c.onAccentContainer,
                                                            modifier = Modifier.size(14.dp)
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
                                (fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.78f)) togetherWith
                                    (fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.78f))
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
                                Box(
                                    modifier = Modifier
                                        .size(btnSize)
                                        .alpha(if (isEngineReady) 1f else 0.45f)
                                        .clip(CircleShape)
                                        .background(c.surfaceSubtle)
                                        .appleSpringPress(pressedScale = 0.88f, enabled = isEngineReady) { onMicButtonClick() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Mic,
                                        contentDescription = trUi("语音输入", "Voice input"),
                                        tint = if (isEngineReady) c.textPrimary else c.textMuted,
                                        modifier = Modifier.size(iconSize)
                                    )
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

                if (isMainRecording) {
                    RecordingComposerBar(
                        btnSize = if (isCompactComposer) 34.dp else 40.dp,
                        horizontalPad = if (isCompactComposer) 6.dp else 10.dp,
                        verticalPad = if (isCompactComposer) 5.dp else 10.dp
                    )
                } else if (isCompactComposer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ComposerAddMenuControl(btnSize = 34.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = if (state.isStreaming) trUi("引导或提问", "Steer or ask") else trUi("问问 Antigravity", "Ask Antigravity"),
                                    fontSize = 15.5.sp,
                                    color = c.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = inputFieldValue,
                                onValueChange = { inputFieldValue = it },
                                textStyle = TextStyle(
                                    fontSize = 15.5.sp,
                                    lineHeight = 22.sp,
                                    color = c.textPrimary
                                ),
                                cursorBrush = SolidColor(c.accent),
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(composerFocusRequester)
                            )
                        }
                        ContextRingControl(compact = true)
                        PermissionMenuControl(compact = true)
                        SendOrStopControl(btnSize = 34.dp)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (state.isStreaming) trUi("运行中，可输入插话引导...", "Running — type to steer...") else trUi("问问 Antigravity，或输入 / 命令", "Ask Antigravity, or type / commands"),
                                fontSize = 15.5.sp,
                                color = c.textMuted
                            )
                        }
                        BasicTextField(
                            value = inputFieldValue,
                            onValueChange = { inputFieldValue = it },
                            textStyle = TextStyle(
                                fontSize = 15.5.sp,
                                lineHeight = 23.sp,
                                color = c.textPrimary
                            ),
                            cursorBrush = SolidColor(c.accent),
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(composerFocusRequester)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            ComposerAddMenuControl(btnSize = 36.dp)
                            ContextRingControl(compact = false)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PermissionMenuControl(compact = false)
                            SendOrStopControl(btnSize = 40.dp)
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
                    .statusBarsPadding()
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
                            val hasBgRunning = state.runningSessionIds.isNotEmpty()
                            val hasBgUnread = state.unreadCompletedSessionIds.isNotEmpty()
                            when {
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
                                onClick = { showModelSheet = !showModelSheet },
                                modifier = Modifier.height(40.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(statusDotColor)
                                    )
                                    Text(
                                        text = currentModelName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 180.dp)
                                    )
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

                            ModelDropdownPopup(
                                expanded = showModelSheet,
                                currentModelName = currentModelName,
                                statusDotColor = statusDotColor,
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
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val isRoot = state.mode == ExecutionMode.ROOT
                        val isModeBusy = state.isSwitchingMode || state.connectionState == ConnectionState.CONNECTING
                        HyperSoftGlassSurface(
                            backdrop = glassBackdrop,
                            isDark = isDarkTheme,
                            baseBg = c.bg,
                            shape = RoundedCornerShape(999.dp),
                            cornerRadiusDp = 20.dp,
                            enabled = !isModeBusy,
                            onClick = {
                                vm.switchMode(if (isRoot) ExecutionMode.NORMAL else ExecutionMode.ROOT)
                            },
                            modifier = Modifier.height(40.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .alpha(if (isModeBusy) 0.55f else 1f)
                                    .padding(horizontal = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isModeBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.6.dp,
                                        color = c.textPrimary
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

                // Actionable status / auth banner directly below floating header
                AnimatedVisibility(
                    visible = state.connectionState != ConnectionState.READY || state.bannerMessage != null || state.authUrl != null,
                    enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(150)),
                    exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(110))
                ) {
                    val isAlert = state.connectionState == ConnectionState.ERROR || state.connectionState == ConnectionState.AUTH_REQUIRED
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isAlert) c.redBg else c.surfaceElevated)
                            .then(
                                if (canDismissBanner) Modifier.clickable { vm.dismissBanner() } else Modifier
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AnimatedEllipsisText(
                            text = state.bannerMessage ?: state.statusText,
                            fontSize = 13.sp,
                            color = if (isAlert) c.red else c.textSecondary,
                            animate = !isAlert
                        )
                        if (state.connectionState == ConnectionState.AUTH_REQUIRED ||
                            state.authUrl != null ||
                            state.connectionState == ConnectionState.ERROR ||
                            state.connectionState == ConnectionState.DISCONNECTED
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.connectionState == ConnectionState.AUTH_REQUIRED) {
                                    if (state.mode == ExecutionMode.NORMAL) {
                                        SmallActionPill(trUi("从 Root 同步账号", "Sync from Root"), primary = true) { vm.syncRootAuth() }
                                    }
                                    SmallActionPill(trUi("Google 登录", "Google Sign-In"), primary = state.mode == ExecutionMode.ROOT) { vm.startOAuthLogin() }
                                }
                                state.authUrl?.let { url ->
                                    SmallActionPill(trUi("打开浏览器授权", "Open Browser"), primary = true) { vm.openExternalUrl(url) }
                                }
                                if (state.connectionState == ConnectionState.ERROR || state.connectionState == ConnectionState.DISCONNECTED) {
                                    if (state.cliUpdate.isKernelMissing) {
                                        SmallActionPill(trUi("下载内核", "Download Kernel"), primary = true) {
                                            openCliUpdateSheet()
                                        }
                                    } else {
                                        SmallActionPill(trUi("重连", "Reconnect"), primary = true) { vm.connectAndReady() }
                                    }
                                    SmallActionPill(trUi("日志", "Logs"), primary = false) {
                                        vm.loadSettingsCenter()
                                        showSettingsScreen = true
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

    state.pendingPermission?.let { req ->
        PermissionApprovalDialog(req = req, onSelect = { vm.respondPermission(it) })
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
                actionSheetSession = null
                vm.togglePinSession(sess.sessionId)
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
                    onBack = { showSettingsScreen = false },
                    onRefreshAll = { vm.loadSettingsCenter() },
                    onSaveGeneralAndSecurity = { cli, auto, proxy, key, theme, agent ->
                        vm.saveAllCliSettings(cli, auto, proxy, key, theme, agent)
                    },
                    onThemeChangeImmediate = { vm.setThemeMode(it) },
                    onAppLanguageChange = { vm.setAppLanguage(it) },
                    onToggleDynamicColor = { vm.setUseDynamicColor(it) },
                    onToggleAlwaysShowSuperIsland = { vm.setAlwaysShowSuperIsland(it) },
                    onToggleShowContextIndicator = { vm.setShowContextIndicator(it) },
                    onToggleAutoExpandThinking = { vm.setAutoExpandThinking(it) },
                    onOverlayConflictModeChange = { vm.setOverlayConflictMode(it) },
                    onVoiceTriggerModeChange = { vm.setVoiceTriggerMode(it) },
                    onLightPaletteChange = { vm.setLightPalette(it) },
                    onDarkPaletteChange = { vm.setDarkPalette(it) },
                    onParticleConfigChange = { vm.setParticleConfig(it) },
                    onOpenCliUpdate = { openCliUpdateSheet() },
                    onFetchModels = { vm.fetchAvailableModels() },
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
                    onSyncRootToNormal = { vm.syncRootAuth() },
                    onSyncNormalToRoot = { vm.syncNormalAuthToRoot() },
                    onLoginOAuth = { methodId -> vm.startOAuthLogin(methodId) },
                    onLogout = { vm.logoutAccount() },
                    onSaveGcpConfig = { proj, loc -> vm.saveGcpConfig(proj, loc) },
                    onLoadChangelog = { cb -> vm.loadChangelog(cb) },
                    onRestartEngine = { vm.connectAndReady() },
                    onStopEngine = { vm.stopEngine() },
                    onLoadRawJson = { isCfg, cb -> vm.loadRawJson(isCfg, cb) },
                    onSaveRawJson = { isCfg, raw -> vm.saveRawJson(isCfg, raw) },
                    onRefreshAccountQuota = { vm.refreshAccountAndQuota(force = true) },
                    onClearToast = { vm.clearSettingsToast() }
                )
            }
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
            onDismiss = { showAccountQuotaSheet = false }
        )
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
    isRunning: Boolean = false,
    isUnreadCompleted: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val c = agyColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) c.accentContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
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
                    tint = if (selected) c.onAccentContainer else c.accent,
                    modifier = Modifier.size(12.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = session.title,
                    fontSize = 13.sp,
                    lineHeight = 16.5.sp,
                    color = if (selected) c.onAccentContainer else c.textPrimary,
                    fontWeight = if (selected || isUnreadCompleted || isRunning) FontWeight.Medium else FontWeight.Normal,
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
                        color = if (selected) c.onAccentContainer.copy(alpha = 0.72f) else c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        )
                    )
                }
            }
        }
        if (isRunning) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .padding(start = 4.dp, end = 2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.accentContainer.copy(alpha = 0.85f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                TriDotOrbitLoader(
                    modifier = Modifier.size(10.dp),
                    color = c.accent
                )
                Text(
                    text = trUi("运行中", "Running"),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.accent
                )
            }
        } else if (isUnreadCompleted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                modifier = Modifier
                    .padding(start = 4.dp, end = 2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.greenBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(c.green)
                )
                Text(
                    text = trUi("已回复", "Replied"),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.green
                )
            }
        }
        IconButton(
            onClick = onMoreClick,
            modifier = Modifier.size(24.dp)
        ) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = trUi("操作菜单", "More actions"),
                tint = if (selected) c.onAccentContainer else c.textMuted.copy(alpha = 0.72f),
                modifier = Modifier.size(14.5.dp)
            )
        }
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
private fun MinimalEmptyState(greetingIndex: Int) {
    val c = agyColors()
    val greetingPair = WELCOME_GREETINGS[greetingIndex.coerceIn(WELCOME_GREETINGS.indices)]
    val greeting = trUi(greetingPair.first, greetingPair.second)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GeminiSparkleIcon(size = 42.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = greeting,
            fontSize = 25.sp,
            lineHeight = 33.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = (-0.3).sp,
            color = c.textPrimary,
            textAlign = TextAlign.Center
        )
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
