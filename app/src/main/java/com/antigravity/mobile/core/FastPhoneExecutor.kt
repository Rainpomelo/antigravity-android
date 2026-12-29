package com.antigravity.mobile.core

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Stage 2 Fast Device-Control Sub-Executor (`phone_auto`).
 *
 * Runs a tight, isolated, adaptive-hybrid UI control loop:
 * - Default channel (zero extra cost): reuses the user's already-authenticated Antigravity ACP engine
 *   via a tool-free ephemeral session set to the fastest low-effort model (`gemini-4-hydrogen-low` /
 *   `gemini-helium-low`). Screenshots are attached inline in `session/prompt` to completely bypass
 *   `agy-bin`'s MCP image offloading (`media_0.jpg` double round-trip tax!).
 * - Opt-in direct channel: only when the user enables `fastControlUseDirectApi` AND configures a
 *   Gemini API Key, calls `gemini-2.5-flash` with `thinkingBudget = 0` over REST (auto-falls back to
 *   ACP fast channel on any error).
 */
object FastPhoneExecutor {

    private const val TAG = "FastPhoneExecutor"
    private const val HARD_DEADLINE_MS = 48_000L
    private const val MAX_HISTORY_LINES = 5
    private const val DEFAULT_VISION_MAX_W = 480

    private val HIGH_RISK_PATTERNS = listOf(
        "确认支付", "立即支付", "确认付款", "立即付款", "去付款", "立即购买",
        "提交订单", "确认下单", "确认转账", "立即转账", "确认提现",
        "确认卸载", "彻底删除", "清空所有", "恢复出厂", "格式化"
    )

    @Volatile
    var activeAcpClient: AcpClient? = null

    private val cancelRequested = AtomicBoolean(false)

    fun cancelActiveRun() {
        cancelRequested.set(true)
    }

    private data class ParsedDecision(
        val status: String, // continue | done | need_confirm | blocked
        val needVision: Boolean,
        val steps: List<String>,
        val summary: String,
        val reason: String
    )

    data class LatencyTestResult(
        val ok: Boolean,
        val latencyMs: Long,
        val channelLabel: String,
        val detail: String = ""
    )

    private data class AcpFastSession(
        val client: AcpClient,
        val sessionId: String,
        val modelLabel: String,
        val mode: ExecutionMode
    )

    /**
     * Measure real end-to-end single-step latency for the selected control model
     * (or direct Gemini API when enabled). Cleans up any ephemeral ACP session immediately.
     */
    fun testLatency(
        context: Context,
        modelOverride: String? = null,
        useDirectApiOverride: Boolean? = null,
        directApiModelOverride: String? = null
    ): LatencyTestResult {
        val prefs = AppPrefs(context)
        val pingPrompt = """You are an Android GUI executor. Do NOT call any tools. Output ONLY strict JSON: {"status":"done","summary":"ok"}"""
        val useDirect = useDirectApiOverride ?: prefs.fastControlUseDirectApi
        if (useDirect) {
            val apiKey = resolveActiveApiKey(prefs)
            if (apiKey.isBlank()) {
                return LatencyTestResult(
                    ok = false,
                    latencyMs = 0L,
                    channelLabel = "API",
                    detail = AppI18n.tr("未配置 Gemini API Key", "Gemini API Key not configured")
                )
            }
            val modelId = (directApiModelOverride ?: prefs.fastControlDirectApiModel)
                .trim()
                .ifEmpty { "gemini-2.5-flash" }
            val t0 = System.currentTimeMillis()
            val res = callGeminiDirect(
                apiKey = apiKey,
                modelId = modelId,
                proxyUrl = prefs.proxyUrl,
                prompt = pingPrompt,
                jpegBytes = null
            )
            val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(0L)
            return res.fold(
                onSuccess = {
                    LatencyTestResult(ok = true, latencyMs = elapsed, channelLabel = modelId)
                },
                onFailure = { e ->
                    LatencyTestResult(
                        ok = false,
                        latencyMs = elapsed,
                        channelLabel = modelId,
                        detail = (e.message ?: "API error").take(100)
                    )
                }
            )
        }

        val session = openAcpFastSession(context, prefs, preferredModelOverride = modelOverride)
            ?: return LatencyTestResult(
                ok = false,
                latencyMs = 0L,
                channelLabel = "",
                detail = AppI18n.tr("引擎未连接", "Engine not connected")
            )
        return try {
            val t0 = System.currentTimeMillis()
            val resp = callAcpFastStep(session, pingPrompt, null)
            val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(0L)
            if (resp.isBlank()) {
                LatencyTestResult(
                    ok = false,
                    latencyMs = elapsed,
                    channelLabel = session.modelLabel,
                    detail = AppI18n.tr("返回为空", "Empty response")
                )
            } else {
                LatencyTestResult(ok = true, latencyMs = elapsed, channelLabel = session.modelLabel)
            }
        } catch (e: Exception) {
            LatencyTestResult(
                ok = false,
                latencyMs = 0L,
                channelLabel = session.modelLabel,
                detail = (e.message ?: "request failed").take(100)
            )
        } finally {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    session.client.closeSession(session.sessionId)
                    session.client.deleteSessionFiles(session.mode, session.sessionId)
                }
            }
        }
    }

    fun run(
        context: Context,
        server: PhoneControlServer,
        mcpHandler: PhoneMcpHandler,
        goal: String,
        maxSteps: Int = 8,
        mode: String = "auto",
        background: Boolean = false,
        muteVd: Boolean = true,
        keepVdOnDone: Boolean = false
    ): String {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) {
            return "STATUS: BLOCKED\nSUMMARY: 缺少执行目标 goal"
        }
        val stepLimit = maxSteps.coerceIn(1, 12)
        val normMode = when (mode.trim().lowercase()) {
            "tree" -> "tree"
            "vision" -> "vision"
            else -> "auto"
        }
        val prefs = AppPrefs(context)
        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + HARD_DEADLINE_MS
        cancelRequested.set(false)

        var activeDisplayId = 0
        var vdJustStarted = false
        var vdSessionAcquired = false
        var vdStateNote = ""
        if (background && prefs.executionMode == ExecutionMode.ROOT) {
            val hadExisting = server.hasActiveVirtualDisplay()
            val (okVd, did, vdErr) = server.startOrReuseVirtualDisplay(muteAudio = muteVd)
            if (!okVd || did <= 0) {
                return buildString {
                    appendLine("STATUS: BLOCKED")
                    appendLine("CHANNEL: vd_unavailable")
                    appendLine("SUMMARY: 无法启动后台虚拟屏: ${vdErr ?: "unknown"}")
                }
            }
            activeDisplayId = did
            vdJustStarted = !hadExisting
            server.beginVdAiSession()
            vdSessionAcquired = true
        }

        val useDirectApiPref = prefs.fastControlUseDirectApi && resolveActiveApiKey(prefs).isNotBlank()
        val directApiModelId = prefs.fastControlDirectApiModel.trim().ifEmpty { "gemini-2.5-flash" }
        var activeChannel = if (useDirectApiPref) "gemini_direct ($directApiModelId)" else "acp_fast"
        var usingDirect = useDirectApiPref
        var acpFast: AcpFastSession? = null

        val traceLines = mutableListOf<String>()
        val recentHistory = ArrayDeque<String>()
        var forceVisionNext = (normMode == "vision")
        var lastTreeHash = 0
        var sameTreeCount = 0
        var finalStatus = "PARTIAL"
        var finalSummary = "已达到最大步数，未完全确认目标完成"
        var finalReason = ""
        var finalTree = ""
        var executedSteps = 0

        try {
            if (!usingDirect) {
                acpFast = openAcpFastSession(context, prefs)
                    ?: return buildString {
                        appendLine("STATUS: BLOCKED")
                        appendLine("CHANNEL: unavailable")
                        appendLine("SUMMARY: 当前引擎未连接，无法启动控机模型；请先确保会话已就绪，或直接使用 phone_tree / phone_act。")
                    }
                activeChannel = "acp_fast (${acpFast.modelLabel})"
            }

            server.updateIslandForMcp(
                if (activeDisplayId > 0) AppI18n.tr("后台执行中", "Running (BG)") else AppI18n.tr("执行中", "Running"),
                cleanGoal.take(18),
                10
            )

            for (stepIdx in 1..stepLimit) {
                if (cancelRequested.get()) {
                    finalStatus = "CANCELLED"
                    finalSummary = "任务已手动取消"
                    break
                }
                if (System.currentTimeMillis() >= deadlineMs) {
                    finalStatus = "PARTIAL"
                    finalSummary = "达到单次执行时限（${HARD_DEADLINE_MS / 1000}s）"
                    break
                }

                // 1. Read UI tree (~38ms)
                val tree = runCatching { server.dumpTreeForMcp(false, displayId = activeDisplayId) }.getOrElse { e ->
                    if (normMode == "tree") {
                        finalStatus = "BLOCKED"
                        finalSummary = e.message ?: "无法读取控件树"
                        break
                    }
                    "(tree unavailable: ${e.message})"
                }
                finalTree = tree

                val treeHash = tree.hashCode()
                if (treeHash == lastTreeHash && stepIdx > 1) {
                    sameTreeCount++
                } else {
                    sameTreeCount = 0
                }
                lastTreeHash = treeHash

                val nonEmptyTreeLines = tree.lineSequence().count { it.trim().startsWith("[") }
                val blankInitialVd = activeDisplayId > 0 && vdJustStarted && stepIdx == 1 && nonEmptyTreeLines == 0
                val attachVision = when {
                    blankInitialVd -> false
                    normMode == "vision" -> true
                    normMode == "tree" -> false
                    else -> {
                        val trigger = forceVisionNext || nonEmptyTreeLines < 4 || sameTreeCount >= 2
                        if (sameTreeCount >= 2) sameTreeCount = 0
                        trigger
                    }
                }
                forceVisionNext = false

                // 2. Optionally capture compressed inline JPEG (warm daemon ~50-70ms in ROOT mode)
                var shotBytes: ByteArray? = null
                if (attachVision) {
                    shotBytes = server.captureMainJpegBytesForMcp(
                        maxW = DEFAULT_VISION_MAX_W,
                        appOnly = false,
                        forceFullScreen = false,
                        displayId = activeDisplayId
                    ).getOrNull()?.first
                }
                val perceptionTag = if (shotBytes != null) "vision" else "tree"

                val stepPrompt = buildStepPrompt(
                    goal = cleanGoal,
                    stepIdx = stepIdx,
                    stepLimit = stepLimit,
                    recentHistory = recentHistory.toList(),
                    tree = tree.take(4200),
                    hasVision = shotBytes != null,
                    isFirstStep = (stepIdx == 1),
                    statefulAcp = !usingDirect,
                    vdDisplayId = activeDisplayId,
                    vdMuted = muteVd,
                    blankInitialVd = blankInitialVd,
                    recentMainAppHint = if (blankInitialVd) server.describeRecentMainAppForVdHint() else null
                )

                // 3. Call fast model
                val llmStart = System.currentTimeMillis()
                val rawResp: String
                if (usingDirect) {
                    val restRes = callGeminiDirect(
                        apiKey = resolveActiveApiKey(prefs),
                        modelId = directApiModelId,
                        proxyUrl = prefs.proxyUrl,
                        prompt = stepPrompt,
                        jpegBytes = shotBytes
                    )
                    if (restRes.isSuccess) {
                        rawResp = restRes.getOrThrow()
                    } else {
                        Log.w(TAG, "Direct Gemini REST failed, falling back to ACP fast: ${restRes.exceptionOrNull()?.message}")
                        usingDirect = false
                        acpFast = openAcpFastSession(context, prefs)
                            ?: run {
                                finalStatus = "BLOCKED"
                                finalSummary = "API 直连失败且本地引擎不可用: ${restRes.exceptionOrNull()?.message}"
                                break
                            }
                        activeChannel = "acp_fast (${acpFast.modelLabel}, fallback)"
                        rawResp = callAcpFastStep(acpFast, stepPrompt, shotBytes)
                    }
                } else {
                    rawResp = callAcpFastStep(acpFast!!, stepPrompt, shotBytes)
                }
                val llmMs = (System.currentTimeMillis() - llmStart).coerceAtLeast(0L)

                if (cancelRequested.get()) {
                    finalStatus = "CANCELLED"
                    finalSummary = "任务已手动取消"
                    break
                }

                val decision = parseDecision(rawResp)
                if (decision == null) {
                    Log.w(TAG, "Unparseable fast executor output: ${rawResp.take(300)}")
                    traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): 无法解析动作输出"
                    if (sameTreeCount == 0 && normMode == "auto") {
                        forceVisionNext = true
                        continue
                    }
                    finalStatus = "BLOCKED"
                    finalSummary = "快模型返回格式异常"
                    finalReason = rawResp.take(180)
                    break
                }

                executedSteps = stepIdx
                val progressPct = ((stepIdx * 85) / stepLimit).coerceIn(10, 92)
                if (decision.summary.isNotBlank()) {
                    server.updateIslandForMcp(
                        if (activeDisplayId > 0) AppI18n.tr("后台执行中", "Running (BG)") else AppI18n.tr("执行中", "Running"),
                        decision.summary.take(18),
                        progressPct
                    )
                }

                when (decision.status) {
                    "done" -> {
                        finalStatus = "DONE"
                        finalSummary = decision.summary.ifBlank { "已完成目标操作" }
                        finalReason = decision.reason
                        traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): DONE — $finalSummary"
                        break
                    }
                    "need_confirm" -> {
                        finalStatus = "NEED_CONFIRM"
                        finalSummary = decision.summary.ifBlank { "即将执行高危操作，需要用户确认" }
                        finalReason = decision.reason
                        traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): NEED_CONFIRM — $finalSummary"
                        break
                    }
                    "blocked" -> {
                        finalStatus = "BLOCKED"
                        finalSummary = decision.summary.ifBlank { "遇到阻碍无法继续" }
                        finalReason = decision.reason
                        traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): BLOCKED — $finalSummary"
                        break
                    }
                    "done_after", "confirm_after" -> {
                        val targetStatus = if (decision.status == "done_after") "DONE" else "NEED_CONFIRM"
                        if (decision.steps.isEmpty()) {
                            finalStatus = targetStatus
                            finalSummary = decision.summary.ifBlank {
                                if (targetStatus == "DONE") "已完成目标操作" else "即将执行高危操作，需要用户确认"
                            }
                            finalReason = decision.reason
                            traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): $targetStatus — $finalSummary"
                            break
                        }
                        val riskyFinalStep = decision.steps.firstOrNull { isHighRiskStep(it) }
                        if (riskyFinalStep != null) {
                            finalStatus = "NEED_CONFIRM"
                            finalSummary = "已拦截高危动作「$riskyFinalStep」，请向用户确认后再执行"
                            finalReason = "safety_guardrail"
                            traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): SAFETY_STOP ($riskyFinalStep)"
                            break
                        }
                        val actStart = System.currentTimeMillis()
                        val actOutcome = runCatching {
                            mcpHandler.executeStepsForExecutor(
                                stepList = decision.steps,
                                waitForSettle = true,
                                maxSettleMs = 650L,
                                displayId = activeDisplayId,
                                muteVd = muteVd
                            )
                        }
                        val actMs = (System.currentTimeMillis() - actStart).coerceAtLeast(0L)
                        if (actOutcome.isFailure) {
                            val errText = actOutcome.exceptionOrNull()?.message ?: "step execution failed"
                            traceLines += "- #$stepIdx (${llmMs}ms llm + ${actMs}ms act, $perceptionTag): ERR $errText"
                            recentHistory.addLast("Step $stepIdx FAILED (${decision.steps.joinToString("; ")}): $errText")
                            while (recentHistory.size > MAX_HISTORY_LINES) recentHistory.removeFirst()
                            if (normMode == "auto") forceVisionNext = true
                            continue
                        }
                        val logs = actOutcome.getOrThrow().logLines
                        val joined = logs.joinToString(" -> ")
                        finalTree = runCatching { server.dumpTreeForMcp(false, displayId = activeDisplayId) }.getOrDefault(finalTree)
                        finalStatus = targetStatus
                        finalSummary = decision.summary.ifBlank {
                            if (targetStatus == "DONE") "已完成目标操作" else "已到达待确认界面，请确认后再继续"
                        }
                        finalReason = decision.reason
                        traceLines += "- #$stepIdx (${llmMs}ms llm + ${actMs}ms act, $perceptionTag): $joined -> $targetStatus — $finalSummary"
                        break
                    }
                }

                if (decision.needVision && normMode == "auto" && shotBytes == null) {
                    forceVisionNext = true
                    traceLines += "- #$stepIdx (${llmMs}ms llm, tree): 请求截图重看"
                    recentHistory.addLast("Step $stepIdx: requested screenshot for clearer visual check.")
                    while (recentHistory.size > MAX_HISTORY_LINES) recentHistory.removeFirst()
                    continue
                }

                if (decision.steps.isEmpty()) {
                    if (decision.needVision && normMode == "auto") {
                        forceVisionNext = true
                        continue
                    }
                    finalStatus = "BLOCKED"
                    finalSummary = decision.summary.ifBlank { "快模型未返回可执行动作" }
                    break
                }

                // Client-side hard safety guardrail on high-risk actions
                val riskyStep = decision.steps.firstOrNull { isHighRiskStep(it) }
                if (riskyStep != null) {
                    finalStatus = "NEED_CONFIRM"
                    finalSummary = "已拦截高危动作「$riskyStep」，请向用户确认后再执行"
                    finalReason = "safety_guardrail"
                    traceLines += "- #$stepIdx (${llmMs}ms llm, $perceptionTag): SAFETY_STOP ($riskyStep)"
                    break
                }

                // 4. Execute steps using shared PhoneMcpHandler helper
                val actStart = System.currentTimeMillis()
                val actOutcome = runCatching {
                    mcpHandler.executeStepsForExecutor(
                        stepList = decision.steps,
                        waitForSettle = true,
                        maxSettleMs = 650L,
                        displayId = activeDisplayId,
                        muteVd = muteVd
                    )
                }
                val actMs = (System.currentTimeMillis() - actStart).coerceAtLeast(0L)

                if (actOutcome.isFailure) {
                    val errText = actOutcome.exceptionOrNull()?.message ?: "step execution failed"
                    traceLines += "- #$stepIdx (${llmMs}ms llm + ${actMs}ms act, $perceptionTag): ERR $errText"
                    recentHistory.addLast("Step $stepIdx FAILED (${decision.steps.joinToString("; ")}): $errText")
                    while (recentHistory.size > MAX_HISTORY_LINES) recentHistory.removeFirst()
                    if (normMode == "auto") forceVisionNext = true
                } else {
                    val logs = actOutcome.getOrThrow().logLines
                    val joined = logs.joinToString(" -> ")
                    traceLines += "- #$stepIdx (${llmMs}ms llm + ${actMs}ms act, $perceptionTag): $joined"
                    recentHistory.addLast("Step $stepIdx OK: $joined (${decision.summary})")
                    while (recentHistory.size > MAX_HISTORY_LINES) recentHistory.removeFirst()
                    if (decision.needVision && normMode == "auto" && shotBytes == null) forceVisionNext = true
                }
            }

            if (finalStatus == "PARTIAL") {
                finalTree = runCatching { server.dumpTreeForMcp(false, displayId = activeDisplayId) }.getOrDefault(finalTree)
            }
        } catch (e: Exception) {
            Log.w(TAG, "FastPhoneExecutor error: ${e.message}", e)
            finalStatus = "BLOCKED"
            finalSummary = e.message ?: "执行异常"
        } finally {
            cancelRequested.set(false)
            if (vdSessionAcquired) {
                server.endVdAiSession(settleMs = 350L)
            }
            if (activeDisplayId == 0) {
                ControlPointerOverlay.dismissSoon(550L)
            } else {
                val keepAlive = finalStatus == "NEED_CONFIRM" || (finalStatus == "DONE" && keepVdOnDone)
                if (keepAlive) {
                    vdStateNote = "kept_alive (displayId=$activeDisplayId, muted=$muteVd; call phone_vd action=to_front to hand over to main screen or action=stop to close)"
                } else {
                    runCatching { server.stopVirtualDisplay() }
                    vdStateNote = "stopped_and_unmuted"
                }
            }
            acpFast?.let { session ->
                runCatching {
                    runBlocking(Dispatchers.IO) {
                        session.client.closeSession(session.sessionId)
                        session.client.deleteSessionFiles(session.mode, session.sessionId)
                    }
                }
            }
        }

        val totalMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        return buildString {
            appendLine("STATUS: $finalStatus")
            appendLine("CHANNEL: $activeChannel")
            if (vdStateNote.isNotBlank()) {
                appendLine("VD_STATE: $vdStateNote")
            }
            appendLine("STEPS: $executedSteps (${totalMs}ms)")
            appendLine("SUMMARY: $finalSummary")
            if (finalReason.isNotBlank()) {
                appendLine("REASON: $finalReason")
            }
            if (traceLines.isNotEmpty()) {
                appendLine("TRACE:")
                traceLines.forEach { appendLine(it) }
            }
            if (finalTree.isNotBlank()) {
                val treeLines = finalTree.lineSequence().toList()
                val shown = treeLines.take(65)
                appendLine("=== FINAL TREE ===")
                shown.forEach { appendLine(it) }
                if (treeLines.size > shown.size) {
                    appendLine("... (${treeLines.size - shown.size} more lines)")
                }
            }
        }.trimEnd()
    }

    private fun resolveActiveApiKey(prefs: AppPrefs): String {
        val direct = prefs.apiKey.trim()
        if (direct.isNotEmpty()) return direct
        return prefs.savedApiKeys.firstOrNull()?.key?.trim().orEmpty()
    }

    private fun isHighRiskStep(rawStep: String): Boolean {
        val s = rawStep.trim().lowercase()
        if (!s.startsWith("click-text") && !s.startsWith("type ")) return false
        return HIGH_RISK_PATTERNS.any { s.contains(it.lowercase()) }
    }

    private fun openAcpFastSession(
        context: Context,
        prefs: AppPrefs,
        preferredModelOverride: String? = null
    ): AcpFastSession? {
        val client = activeAcpClient ?: return null
        if (!client.isProcessAlive) return null
        val mode = prefs.executionMode
        val cwd = if (mode == ExecutionMode.ROOT) "/data/adb/agy-root" else context.filesDir.absolutePath
        val effectivePreferred = preferredModelOverride ?: prefs.fastControlModel

        return runCatching {
            runBlocking(Dispatchers.IO) {
                val (sid, opts) = client.newSession(cwd = cwd, additionalDirs = emptyList(), includePhoneMcp = false)
                    .getOrThrow()
                val chosenLabel = selectFastModel(client, sid, opts, effectivePreferred)
                AcpFastSession(client = client, sessionId = sid, modelLabel = chosenLabel, mode = mode)
            }
        }.getOrElse { e ->
            Log.w(TAG, "Failed to open ephemeral ACP fast session: ${e.message}")
            null
        }
    }

    private suspend fun selectFastModel(
        client: AcpClient,
        sid: String,
        initialOpts: List<ConfigOption>,
        preferredModel: String = ""
    ): String {
        val modelOpt = initialOpts.firstOrNull {
            it.category.equals("model", true) || it.id.contains("model", true)
        }
        val choices = modelOpt?.choices.orEmpty()
        val pref = preferredModel.trim()
        val (prefBase, prefEff) = OrchestratorModelCatalog.splitModelEffort(pref)
        val userPickedModel = if (pref.isNotEmpty() && choices.isNotEmpty()) {
            choices.firstOrNull { it.value.equals(pref, true) }
                ?: choices.firstOrNull { it.value.equals(prefBase, true) }
                ?: if (prefBase.isNotEmpty() && prefEff.isNotEmpty()) {
                    choices.firstOrNull { it.value.equals("$prefBase-$prefEff", true) }
                        ?: choices.firstOrNull { it.value.startsWith(prefBase, true) && it.value.contains(prefEff, true) }
                } else null
                ?: choices.firstOrNull { it.value.startsWith(prefBase, true) }
        } else null

        if (pref.isNotEmpty() && userPickedModel == null) {
            Log.w(TAG, "Preferred fast control model '$pref' not found in live choices; falling back to auto-fastest")
        }

        val pickedModel = userPickedModel ?: listOf(
            choices.firstOrNull { it.value.equals("gemini-4-hydrogen-low", true) },
            choices.firstOrNull { it.value.equals("gemini-helium-low", true) },
            choices.firstOrNull { it.value.contains("hydrogen", true) && it.value.contains("low", true) },
            choices.firstOrNull { it.value.contains("helium", true) && it.value.contains("low", true) },
            choices.firstOrNull { it.value.contains("flash", true) && it.value.contains("low", true) },
            choices.firstOrNull { it.value.contains("hydrogen", true) },
            choices.firstOrNull { it.value.contains("helium", true) }
        ).firstOrNull { it != null }

        var activeOpts = initialOpts
        var label = modelOpt?.currentValue.orEmpty().ifBlank { "default" }
        if (modelOpt != null && pickedModel != null) {
            label = pickedModel.value
            if (pickedModel.value != modelOpt.currentValue) {
                val updated = client.setConfigOption(sid, modelOpt.id, pickedModel.value).getOrNull()
                if (!updated.isNullOrEmpty()) activeOpts = updated
            }
        }

        val thoughtOpt = activeOpts.firstOrNull {
            it.category.contains("thought", true) ||
                it.id.contains("thought", true) ||
                it.id.contains("effort", true) ||
                it.id.contains("reasoning", true)
        }
        if (thoughtOpt != null) {
            val targetEffort = if (userPickedModel != null && prefEff.isNotEmpty()) {
                thoughtOpt.choices.firstOrNull { it.value.equals(prefEff, true) }
                    ?: thoughtOpt.choices.firstOrNull { it.value.contains(prefEff, true) }
                    ?: thoughtOpt.choices.firstOrNull { it.value.equals("low", true) }
            } else {
                thoughtOpt.choices.firstOrNull { it.value.equals("none", true) }
                    ?: thoughtOpt.choices.firstOrNull { it.value.equals("low", true) }
                    ?: thoughtOpt.choices.firstOrNull { it.value.contains("low", true) }
            }
            if (targetEffort != null) {
                if (targetEffort.value != thoughtOpt.currentValue) {
                    client.setConfigOption(sid, thoughtOpt.id, targetEffort.value)
                }
                if (!label.contains(targetEffort.value, true)) {
                    label = "$label/${targetEffort.value}"
                }
            }
        }
        return label
    }

    private fun callAcpFastStep(
        session: AcpFastSession,
        prompt: String,
        jpegBytes: ByteArray?
    ): String = runBlocking(Dispatchers.IO) {
        val sb = StringBuilder()
        val collector = GlobalScope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            session.client.events.collect { ev ->
                if (ev is AcpEvent.AgentTextChunk && ev.sessionId == session.sessionId) {
                    sb.append(ev.text)
                }
            }
        }
        try {
            val images = if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                listOf(
                    AttachedImage(
                        base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
                        mimeType = "image/jpeg",
                        previewBytes = ByteArray(0)
                    )
                )
            } else {
                emptyList()
            }
            session.client.sendPrompt(
                sessionId = session.sessionId,
                text = prompt,
                images = images
            ).getOrThrow()
            session.client.awaitEventsDrained()
        } finally {
            collector.cancel()
        }
        sb.toString().trim()
    }

    private fun callGeminiDirect(
        apiKey: String,
        modelId: String,
        proxyUrl: String,
        prompt: String,
        jpegBytes: ByteArray?
    ): Result<String> = runCatching {
        val safeModel = modelId.trim().ifEmpty { "gemini-2.5-flash" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=$apiKey"
        val url = URL(endpoint)
        val proxy = parseHttpProxy(proxyUrl)
        val conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 8_000
        conn.readTimeout = 20_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")

        val parts = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", "image/jpeg")
                        put("data", Base64.encodeToString(jpegBytes, Base64.NO_WRAP))
                    })
                })
            }
        }
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", parts)
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                put("maxOutputTokens", 320)
                put("responseMimeType", "application/json")
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            })
        }

        try {
            conn.outputStream.use { os ->
                os.write(body.toString().toByteArray(StandardCharsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respStr = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            require(code in 200..299) { "HTTP $code: ${respStr.take(180)}" }
            val json = JSONObject(respStr)
            val text = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
            require(text.isNotBlank()) { "empty Gemini response" }
            text.trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun parseHttpProxy(raw: String): Proxy? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            val uri = URI(if (clean.contains("://")) clean else "http://$clean")
            val host = uri.host ?: return null
            val port = if (uri.port > 0) uri.port else 7890
            val type = if (uri.scheme.equals("socks5", true) || uri.scheme.equals("socks", true)) {
                Proxy.Type.SOCKS
            } else {
                Proxy.Type.HTTP
            }
            Proxy(type, InetSocketAddress(host, port))
        }.getOrNull()
    }

    private fun buildStepPrompt(
        goal: String,
        stepIdx: Int,
        stepLimit: Int,
        recentHistory: List<String>,
        tree: String,
        hasVision: Boolean,
        isFirstStep: Boolean,
        statefulAcp: Boolean,
        vdDisplayId: Int = 0,
        vdMuted: Boolean = true,
        blankInitialVd: Boolean = false,
        recentMainAppHint: String? = null
    ): String = buildString {
        if (statefulAcp && !isFirstStep) {
            appendLine("STEP: $stepIdx/$stepLimit | PERCEPTION: ${if (hasVision) "tree+image" else "tree"} | Use done_after/confirm_after on final action step. Output ONLY strict JSON:")
            recentHistory.lastOrNull()?.let { appendLine("LAST_STEP: $it") }
            appendLine("UI_TREE:")
            append(tree.ifBlank { "(empty)" })
            return@buildString
        }
        appendLine("You are a fast Android GUI action executor. Do NOT call any tools.")
        appendLine("Output ONLY ONE strict JSON object, no markdown fences, no prose:")
        appendLine("""{"status":"continue|done|done_after|need_confirm|confirm_after|blocked","need_vision":false,"steps":["..."],"summary":"<=20字中文进展或结果","reason":""}""")
        appendLine("Allowed steps: open <app>, shortcut <name> [arg], url <uri>, click <id>, click-text <q>, click-text-exact <q>, tap <x> <y>, tap-norm <0..1000> <0..1000>, type <text>, key <back|home|enter|recents|del>, scroll <up|down|left|right>, scroll-node <up|down> [id], wait-text <q> [ms], wait-idle [ms], wait <ms>.")
        if (isFirstStep) {
            appendLine("Shortcuts: dial, sms, web, map_search, map_nav, alipay_scan, alipay_pay, alipay_transit, wechat_scan, taobao_search, jd_search, pdd_search, meituan_search, bilibili_search, douyin_search, xhs_search, zhihu_search. Use shortcuts or open <app> in step 1 whenever faster.")
        }
        if (vdDisplayId > 0) {
            val extra = if (blankInitialVd) ", blank initial screen — start by calling open/shortcut/url" else ""
            appendLine("DISPLAY: background_virtual_display (id=$vdDisplayId, muted=$vdMuted$extra)")
            if (blankInitialVd) {
                appendLine("Note: open <app> on background VD automatically moves any existing live task of that app (from main screen foreground or background) into VD preserving its exact page and scroll position.")
                if (!recentMainAppHint.isNullOrBlank()) {
                    appendLine("RECENT_USER_APP: $recentMainAppHint (if GOAL continues work on that app without naming a different app, start with open <package>).")
                }
            }
        }
        appendLine("Rules: Chain consecutive deterministic steps in one turn (e.g. if both `删除` and `自定义表情` are visible, chain them). Do NOT re-click an already-selected [sel] tab (e.g. \"作品\" [sel]) — click the target item/video directly. In video/feed comment sections, if an \"emoji\"/\"表情\" icon is already visible on the bottom comment bar, click it directly (opens comment box + emoji panel in one step). For Taobao/JD/PDD/Meituan/Bilibili/Douyin/XHS/Zhihu searches, ALWAYS use `shortcut <app>_search <query>` + `wait-idle` in Step 1 instead of opening the home screen. NEVER return steps containing ONLY wait/wait-idle/wait-text without an action; chain click-text or the next action right after wait-text. NEVER use `wait 2000` or `wait 2500`; use `wait-idle` or `wait-text <label>`. SINGLE-TURN FINISH: whenever your `steps` array completes the goal, set status=\"done_after\"; whenever your `steps` array navigates right onto the pre-confirm screen (before send/pay/delete), set status=\"confirm_after\" — do NOT waste an extra turn just to return done/need_confirm! If the current screen already satisfies the goal, return status=\"done\" immediately. STICKERS/表情包: when goal asks for 表情包/贴纸/sticker/meme, do NOT pick classic text emojis ([赞]/[微笑]); switch to `自定义表情`/`图片表情`/sticker pack and stop there with `confirm_after` or `need_confirm`. NEVER tap payment/submit order/transfer/send message/post comment/delete/uninstall — stop right before it with `confirm_after` or `need_confirm`. Only set need_vision=true when the target element is genuinely missing or unlabeled in UI_TREE; if the target text or button already appears in UI_TREE, act directly without requesting a screenshot.")
        appendLine("GOAL: $goal")
        appendLine("STEP: $stepIdx/$stepLimit | PERCEPTION: ${if (hasVision) "tree+image" else "tree"}")
        if (recentHistory.isNotEmpty()) {
            appendLine("RECENT_HISTORY:")
            recentHistory.forEach { appendLine("- $it") }
        }
        appendLine("UI_TREE:")
        append(tree.ifBlank { "(empty)" })
    }

    private fun parseDecision(raw: String): ParsedDecision? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val jsonText = extractBalancedJson(cleaned) ?: return null
        return runCatching {
            val obj = JSONObject(jsonText)
            val status = obj.optString("status", "continue").trim().lowercase()
            val needVision = obj.optBoolean("need_vision", false)
            val stepsArr = obj.optJSONArray("steps")
            val steps = buildList {
                if (stepsArr != null) {
                    for (i in 0 until stepsArr.length()) {
                        val s = stepsArr.optString(i).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            val summary = obj.optString("summary", "").trim()
            val reason = obj.optString("reason", "").trim()
            ParsedDecision(status, needVision, steps, summary, reason)
        }.getOrNull()
    }

    private fun extractBalancedJson(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inStr = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inStr) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inStr = !inStr
                continue
            }
            if (!inStr) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }
}
