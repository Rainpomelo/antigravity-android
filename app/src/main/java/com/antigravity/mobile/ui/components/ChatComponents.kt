package com.antigravity.mobile.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.antigravity.mobile.core.*
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import com.antigravity.mobile.ui.theme.agySwitchColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("antigravity", text))
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun GeminiSparkleIcon(
    size: Dp,
    modifier: Modifier = Modifier,
    isAnimating: Boolean = false
) {
    Canvas(modifier = modifier.size(size)) {
        val radius = minOf(this.size.width, this.size.height) * 0.46f
        drawIntoCanvas { canvas ->
            GeminiRainbowStarRenderer.drawStar(
                canvas = canvas.nativeCanvas,
                cx = this.size.width * 0.5f,
                cy = this.size.height * 0.5f,
                radius = radius
            )
        }
    }
}

@Composable
fun AnimatedEllipsisText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    animate: Boolean = true
) {
    val baseText = when {
        text.endsWith("...") -> text.removeSuffix("...")
        text.endsWith("…") -> text.removeSuffix("…")
        else -> null
    }
    if (!animate || baseText == null) {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            lineHeight = lineHeight,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "ellipsisDots")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dotProgress"
    )

    fun dotAlpha(start: Float, end: Float): Float {
        if (progress >= 0.88f) {
            return ((1f - progress) / 0.12f).coerceIn(0f, 1f)
        }
        return ((progress - start) / (end - start)).coerceIn(0f, 1f)
    }

    val a1 = dotAlpha(0.00f, 0.24f)
    val a2 = dotAlpha(0.24f, 0.48f)
    val a3 = dotAlpha(0.48f, 0.72f)

    val annotated = buildAnnotatedString {
        append(baseText)
        withStyle(SpanStyle(color = color.copy(alpha = color.alpha * a1))) { append(".") }
        withStyle(SpanStyle(color = color.copy(alpha = color.alpha * a2))) { append(".") }
        withStyle(SpanStyle(color = color.copy(alpha = color.alpha * a3))) { append(".") }
    }
    Text(
        text = annotated,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        lineHeight = lineHeight,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
    )
}

@Composable
private fun MessageMiniAction(
    icon: ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val c = agyColors()
    val effectiveTint = tint ?: c.textMuted
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = effectiveTint, modifier = Modifier.size(14.dp))
        Text(label, fontSize = 11.5.sp, color = effectiveTint)
    }
}

private fun decodeSampledThumbnail(bytes: ByteArray, maxDimPx: Int = 360) = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while ((bounds.outWidth / sample) > maxDimPx || (bounds.outHeight / sample) > maxDimPx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
}.getOrNull()

@Composable
fun UserMessageBubble(
    msg: ChatMessage.UserMessage
) {
    val c = agyColors()
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        if (msg.imagePreviews.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                msg.imagePreviews.forEach { bytes ->
                    val bmp = remember(bytes) { decodeSampledThumbnail(bytes) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(84.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                }
            }
        }
        if (msg.attachedFileNames.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                msg.attachedFileNames.forEach { fname ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.surfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(13.dp), tint = c.accent)
                        Text(fname, fontSize = 12.sp, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (msg.text.isNotBlank()) {
            Box(
                modifier = Modifier
                    .widthIn(max = 304.dp)
                    .clip(RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp))
                    .background(c.surfaceSubtle)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = msg.text,
                        fontSize = 15.5.sp,
                        lineHeight = 23.sp,
                        color = c.textPrimary
                    )
                }
            }
        }
        if (msg.text.isNotBlank()) {
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MessageMiniAction(
                    icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    label = if (copied) "已复制" else "复制",
                    tint = if (copied) c.green else c.textMuted,
                    onClick = {
                        copyTextToClipboard(context, msg.text)
                        copied = true
                    }
                )
            }
        }
    }
}

private sealed interface AssistantSegment {
    data class TextRun(val text: String) : AssistantSegment
    data class ActivityRun(val blocks: List<AssistantBlock>) : AssistantSegment
}

private fun buildAssistantSegments(blocks: List<AssistantBlock>): List<AssistantSegment> {
    val result = mutableListOf<AssistantSegment>()
    val pendingActivities = mutableListOf<AssistantBlock>()
    fun flushActivities() {
        if (pendingActivities.isNotEmpty()) {
            result.add(AssistantSegment.ActivityRun(pendingActivities.toList()))
            pendingActivities.clear()
        }
    }
    blocks.forEach { block ->
        if (block is AssistantBlock.TextBlock) {
            flushActivities()
            result.add(AssistantSegment.TextRun(block.text))
        } else {
            pendingActivities.add(block)
        }
    }
    flushActivities()
    return result
}

private fun formatActivityDuration(durationMs: Long): String {
    if (durationMs < 1000L) return ""
    val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
    if (totalSec < 60L) return "${totalSec}s"
    val mins = totalSec / 60L
    val remSec = totalSec % 60L
    return if (remSec == 0L) "${mins}m" else "${mins}m ${remSec}s"
}

@Composable
fun AssistantMessageCard(
    msg: ChatMessage.AssistantMessage,
    canRetry: Boolean,
    onRetry: () -> Unit,
    defaultExpandTimeline: Boolean = false,
    showActionRow: Boolean = true
) {
    val c = agyColors()
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val fullText = remember(msg.blocks) {
        msg.blocks.filterIsInstance<AssistantBlock.TextBlock>()
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }
    val segments = remember(msg.blocks) { buildAssistantSegments(msg.blocks) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GeminiSparkleIcon(size = 18.dp)
            val isThinkingTitle = msg.isStreaming && msg.blocks.isEmpty()
            AnimatedEllipsisText(
                text = if (isThinkingTitle) "正在思考..." else "Antigravity",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.textSecondary,
                animate = isThinkingTitle
            )
        }

        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                segments.forEachIndexed { segIdx, segment ->
                    val isLastSegment = segIdx == segments.lastIndex
                    when (segment) {
                        is AssistantSegment.TextRun -> MarkdownText(
                            text = segment.text,
                            modifier = Modifier.fillMaxWidth()
                        )
                        is AssistantSegment.ActivityRun -> {
                            val singleBlock = segment.blocks.singleOrNull()
                            if (singleBlock is AssistantBlock.ThoughtBlock) {
                                MinimalThoughtRow(
                                    block = singleBlock,
                                    isActivelyStreaming = msg.isStreaming && isLastSegment && singleBlock.durationMs == 0L
                                )
                            } else {
                                ActivityTimelineGroup(
                                    blocks = segment.blocks,
                                    isActivelyStreaming = msg.isStreaming && isLastSegment,
                                    startedAtMs = msg.startedAtMs,
                                    totalDurationMs = msg.durationMs,
                                    defaultExpanded = defaultExpandTimeline
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showActionRow && !msg.isStreaming && msg.blocks.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (fullText.isNotEmpty()) {
                    MessageMiniAction(
                        icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        label = if (copied) "已复制" else "复制",
                        tint = if (copied) c.green else c.textMuted,
                        onClick = {
                            copyTextToClipboard(context, fullText)
                            copied = true
                        }
                    )
                }
                MessageMiniAction(
                    icon = Icons.Rounded.Refresh,
                    label = "重试",
                    enabled = canRetry,
                    onClick = onRetry
                )
            }
        }
    }
}

@Composable
private fun MinimalThoughtRow(
    block: AssistantBlock.ThoughtBlock,
    isActivelyStreaming: Boolean
) {
    val c = agyColors()
    var expanded by remember { mutableStateOf(false) }
    var liveElapsedMs by remember(block.startedAtMs) {
        mutableLongStateOf(
            if (isActivelyStreaming && block.startedAtMs > 0L) {
                (System.currentTimeMillis() - block.startedAtMs).coerceAtLeast(0L)
            } else 0L
        )
    }

    LaunchedEffect(isActivelyStreaming, block.startedAtMs) {
        if (isActivelyStreaming && block.startedAtMs > 0L) {
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - block.startedAtMs).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    val label = when {
        isActivelyStreaming -> {
            val dur = formatActivityDuration(liveElapsedMs)
            if (dur.isNotEmpty()) "思考了 $dur…" else "正在思考…"
        }
        block.durationMs >= 1000L -> "已思考 ${formatActivityDuration(block.durationMs)}"
        else -> "思考过程"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 3.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnimatedEllipsisText(
                text = label,
                fontSize = 13.sp,
                color = c.textMuted,
                fontWeight = FontWeight.Normal,
                animate = isActivelyStreaming
            )
            val chevronRot by animateFloatAsState(
                targetValue = if (expanded) 90f else 0f,
                animationSpec = AgyMotion.AppleChevronSpring,
                label = "thoughtChevronRot"
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.textMuted,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer { rotationZ = chevronRot }
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                fadeIn(tween(150)),
            exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                fadeOut(tween(110))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 4.dp, bottom = 6.dp)
                    .height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                        .background(c.borderStrong.copy(alpha = 0.7f))
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = block.text.trim(),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = c.textSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ActivityTimelineGroup(
    blocks: List<AssistantBlock>,
    isActivelyStreaming: Boolean,
    startedAtMs: Long,
    totalDurationMs: Long,
    defaultExpanded: Boolean = false
) {
    val c = agyColors()
    var expanded by remember(isActivelyStreaming, defaultExpanded) {
        mutableStateOf(isActivelyStreaming || defaultExpanded)
    }
    var liveElapsedMs by remember(startedAtMs) {
        mutableLongStateOf(
            if (isActivelyStreaming && startedAtMs > 0L) {
                (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            } else 0L
        )
    }

    LaunchedEffect(isActivelyStreaming, startedAtMs) {
        if (isActivelyStreaming && startedAtMs > 0L) {
            while (true) {
                liveElapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    val toolCount = remember(blocks) { blocks.count { it is AssistantBlock.ToolCallBlock } }
    val durText = formatActivityDuration(if (isActivelyStreaming) liveElapsedMs else totalDurationMs)
    val summaryText = when {
        isActivelyStreaming && durText.isNotEmpty() -> "执行中 · $durText"
        isActivelyStreaming -> "正在执行…"
        durText.isNotEmpty() -> "已执行 $durText · ${toolCount.coerceAtLeast(1)} 项操作"
        toolCount > 0 -> "执行了 $toolCount 项操作"
        else -> "执行过程"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 3.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnimatedEllipsisText(
                text = summaryText,
                fontSize = 13.sp,
                color = c.textMuted,
                fontWeight = FontWeight.Medium,
                animate = isActivelyStreaming
            )
            val chevronRot by animateFloatAsState(
                targetValue = if (expanded) 90f else 0f,
                animationSpec = AgyMotion.AppleChevronSpring,
                label = "timelineChevronRot"
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.textMuted,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer { rotationZ = chevronRot }
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                fadeIn(tween(150)),
            exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                fadeOut(tween(110))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                    .height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                        .background(c.border.copy(alpha = 0.85f))
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    blocks.forEachIndexed { bIdx, block ->
                        val isLastInRun = isActivelyStreaming && bIdx == blocks.lastIndex
                        when (block) {
                            is AssistantBlock.ThoughtBlock -> MinimalThoughtRow(
                                block = block,
                                isActivelyStreaming = isLastInRun && block.durationMs == 0L
                            )
                            is AssistantBlock.ToolCallBlock -> MinimalToolCallRow(block)
                            is AssistantBlock.PlanBlock -> PlanCard(block.items)
                            is AssistantBlock.TextBlock -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalToolCallRow(tc: AssistantBlock.ToolCallBlock) {
    val c = agyColors()
    var expanded by remember { mutableStateOf(false) }
    val statusLower = tc.status.lowercase()
    val hasDetails = tc.input.isNotBlank() || tc.diffPath.isNotBlank() || tc.output.isNotBlank()
    val statusColor = when (statusLower) {
        "completed" -> c.green
        "failed", "error" -> c.red
        else -> c.accent
    }
    val statusIcon = when (statusLower) {
        "completed" -> Icons.Rounded.Check
        "failed", "error" -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.Sync
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = hasDetails) { expanded = !expanded }
                .padding(vertical = 3.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = tc.title.ifEmpty { tc.kind.ifEmpty { "执行工具" } },
                fontSize = 12.5.sp,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (hasDetails) {
                val chevronRot by animateFloatAsState(
                    targetValue = if (expanded) 90f else 0f,
                    animationSpec = AgyMotion.AppleChevronSpring,
                    label = "toolChevronRot"
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = c.textMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = chevronRot }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded && hasDetails,
            enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                fadeIn(tween(150)),
            exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) +
                fadeOut(tween(110))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, top = 4.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (tc.input.isNotBlank()) {
                    Text(
                        text = tc.input.take(600),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted
                    )
                }
                if (tc.diffPath.isNotBlank()) {
                    Text(
                        text = tc.diffPath,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.accent
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.codeBg)
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        tc.diffOld.lines().take(20).forEach { ln ->
                            if (ln.isNotEmpty()) {
                                Text("- $ln", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = c.red)
                            }
                        }
                        tc.diffNew.lines().take(25).forEach { ln ->
                            if (ln.isNotEmpty()) {
                                Text("+ $ln", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = c.green)
                            }
                        }
                    }
                }
                if (tc.output.isNotBlank()) {
                    Text(
                        text = tc.output.take(1500),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = c.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.codeBg)
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanCard(items: List<PlanItem>) {
    val c = agyColors()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "执行计划",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = c.accent
        )
        items.forEach { item ->
            val done = item.status == "completed"
            val active = item.status == "in_progress"
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = when {
                        done -> Icons.Rounded.CheckCircle
                        active -> Icons.Rounded.RadioButtonChecked
                        else -> Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = null,
                    tint = when {
                        done -> c.green
                        active -> c.accent
                        else -> c.textMuted
                    },
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = item.content,
                    fontSize = 13.5.sp,
                    color = if (done) c.textMuted else c.textPrimary
                )
            }
        }
    }
}

@Composable
fun PermissionApprovalDialog(
    req: PermissionRequest,
    onSelect: (String?) -> Unit
) {
    val c = agyColors()
    AlertDialog(
        onDismissRequest = { onSelect(null) },
        modifier = Modifier.appleDialogEntrance(),
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceElevated,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        title = { Text("需要确认操作", fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(req.title, fontSize = 14.sp, color = c.textPrimary)
                if (req.rawInput.isNotBlank()) {
                    Text(
                        text = req.rawInput.take(500),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.codeBg)
                            .padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                req.options.forEach { opt ->
                    val isReject = opt.kind.contains("reject", ignoreCase = true)
                    if (isReject) {
                        TextButton(onClick = { onSelect(opt.optionId) }) { Text(opt.name, color = c.red) }
                    } else {
                        Button(
                            onClick = { onSelect(opt.optionId) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                        ) { Text(opt.name) }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onSelect(null) }) { Text("取消", color = c.textSecondary) }
        }
    )
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun ModelDropdownPopup(
    expanded: Boolean = true,
    currentModelName: String,
    statusDotColor: Color,
    options: List<ConfigOption>,
    onSelectOption: (configId: String, value: String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    val menuWidth = minOf(284, (cfg.screenWidthDp - 48).coerceAtLeast(240)).dp
    val maxListHeight = (cfg.screenHeightDp * 0.48f).dp

    fun isThoughtOption(opt: ConfigOption): Boolean =
        opt.id.contains("thought", ignoreCase = true) ||
            opt.id.contains("thinking", ignoreCase = true) ||
            opt.id.contains("reasoning", ignoreCase = true) ||
            opt.id.contains("effort", ignoreCase = true) ||
            opt.category.contains("thought", ignoreCase = true) ||
            opt.category.contains("thinking", ignoreCase = true) ||
            opt.category.contains("reasoning", ignoreCase = true) ||
            opt.category.contains("effort", ignoreCase = true)

    fun isModelOption(opt: ConfigOption): Boolean =
        opt.category == "model" || opt.id.contains("model", ignoreCase = true)

    fun isModeOption(opt: ConfigOption): Boolean =
        opt.id == "mode" || opt.category == "mode"

    val modelOpt = remember(options) {
        options.firstOrNull { isModelOption(it) }
    }
    val thoughtOpt = remember(options) {
        options.firstOrNull { isThoughtOption(it) }
    }
    val extraShortControls = remember(options) {
        options.filter { opt ->
            opt.choices.size <= 5 &&
                !isModelOption(opt) &&
                !isThoughtOption(opt) &&
                !isModeOption(opt)
        }
    }

    val currentThoughtChoice = thoughtOpt?.choices?.firstOrNull {
        it.value == thoughtOpt.currentValue
    } ?: thoughtOpt?.choices?.firstOrNull()

    val padH = 26.dp
    val padTop = 18.dp
    val padBottom = 30.dp
    val padHPx = with(density) { padH.roundToPx() }
    val offsetYPx = with(density) { (40 + 6 - 18).dp.roundToPx() }

    AppleSpringPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
        alignment = Alignment.TopStart,
        offset = IntOffset(-padHPx, offsetYPx),
        transformOrigin = TransformOrigin(0.22f, 0f)
    ) {
        Box(
            modifier = Modifier.padding(
                start = padH,
                end = padH,
                top = padTop,
                bottom = padBottom
            )
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (c.isDark) c.surfaceElevated else c.bg,
                shadowElevation = 0.dp,
                border = BorderStroke(
                    0.6.dp,
                    c.border.copy(alpha = if (c.isDark) 0.70f else 0.85f)
                ),
                modifier = Modifier
                    .width(menuWidth)
                    .applePopoverShadow(cornerRadius = 22.dp, isDark = c.isDark)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxListHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (modelOpt == null || modelOpt.choices.isEmpty()) {
                            Text(
                                text = "引擎就绪后可切换模型与推理强度",
                                fontSize = 12.5.sp,
                                color = c.textMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                            )
                        } else {
                            modelOpt.choices.forEach { ch ->
                                val selected = ch.value == modelOpt.currentValue
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) {
                                                c.accentContainer.copy(alpha = if (c.isDark) 0.85f else 0.72f)
                                            } else {
                                                Color.Transparent
                                            }
                                        )
                                        .appleSpringPress(pressedScale = 0.96f) {
                                            if (!selected) {
                                                onSelectOption(modelOpt.id, ch.value)
                                            }
                                            onDismiss()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                    ) {
                                        Text(
                                            text = ch.name,
                                            fontSize = 13.5.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) c.onAccentContainer else c.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (ch.description.isNotBlank()) {
                                            Text(
                                                text = ch.description,
                                                fontSize = 11.sp,
                                                color = if (selected) {
                                                    c.onAccentContainer.copy(alpha = 0.78f)
                                                } else {
                                                    c.textMuted
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = c.onAccentContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (thoughtOpt != null && thoughtOpt.choices.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.6.dp, color = c.border)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = c.accent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "推理强度",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textSecondary
                                    )
                                }
                                if (currentThoughtChoice != null) {
                                    Text(
                                        text = currentThoughtChoice.name,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.accent
                                    )
                                }
                            }

                            if (thoughtOpt.choices.size in 2..5) {
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(c.surfaceSubtle)
                                        .padding(3.dp)
                                ) {
                                    val segWidth = maxWidth / thoughtOpt.choices.size
                                    val selectedIndex = thoughtOpt.choices
                                        .indexOfFirst { it.value == thoughtOpt.currentValue }
                                        .coerceAtLeast(0)
                                    val thumbOffsetX by animateDpAsState(
                                        targetValue = segWidth * selectedIndex,
                                        animationSpec = AgyMotion.AppleSegmentSpring,
                                        label = "effortSegmentOffset"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .offset(x = thumbOffsetX)
                                            .width(segWidth)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(if (c.isDark) c.accentContainer else c.bg)
                                            .border(
                                                0.5.dp,
                                                c.border.copy(alpha = if (c.isDark) 0.35f else 0.75f),
                                                RoundedCornerShape(11.dp)
                                            )
                                    )
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        thoughtOpt.choices.forEach { ef ->
                                            val efSelected = ef.value == thoughtOpt.currentValue
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(34.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .appleSpringPress(pressedScale = 0.94f) {
                                                        onSelectOption(thoughtOpt.id, ef.value)
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = ef.name,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (efSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = when {
                                                        efSelected && c.isDark -> c.onAccentContainer
                                                        efSelected -> c.textPrimary
                                                        else -> c.textSecondary
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(thoughtOpt.choices, key = { it.value }) { ef ->
                                        val efSelected = ef.value == thoughtOpt.currentValue
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (efSelected) c.accentContainer else c.surfaceSubtle)
                                                .appleSpringPress(pressedScale = 0.94f) {
                                                    onSelectOption(thoughtOpt.id, ef.value)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = ef.name,
                                                fontSize = 12.sp,
                                                fontWeight = if (efSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (efSelected) c.onAccentContainer else c.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (extraShortControls.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.6.dp, color = c.border)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            extraShortControls.forEach { opt ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = opt.name,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.accent
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(opt.choices, key = { "${opt.id}_${it.value}" }) { ch ->
                                            val sel = ch.value == opt.currentValue
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (sel) c.accentContainer else c.surfaceSubtle)
                                                    .appleSpringPress(pressedScale = 0.94f) {
                                                        onSelectOption(opt.id, ch.value)
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = ch.name,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (sel) c.onAccentContainer else c.textPrimary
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
    }
}

@Composable
fun ElicitationFormDialog(
    req: ElicitationRequest,
    onSubmit: (Map<String, Any>) -> Unit,
    onCancel: () -> Unit
) {
    val c = agyColors()
    val textValues = remember(req.rpcId) {
        mutableStateMapOf<String, String>().apply {
            req.fields.filter { it.type == ElicitationFieldType.TEXT || it.type == ElicitationFieldType.SINGLE_SELECT }
                .forEach { f ->
                    val init = f.defaultValue.ifEmpty {
                        if (f.type == ElicitationFieldType.SINGLE_SELECT) f.choices.firstOrNull()?.value.orEmpty() else ""
                    }
                    put(f.key, init)
                }
        }
    }
    val boolValues = remember(req.rpcId) {
        mutableStateMapOf<String, Boolean>().apply {
            req.fields.filter { it.type == ElicitationFieldType.BOOLEAN }.forEach { f ->
                put(f.key, f.defaultValue.equals("true", ignoreCase = true))
            }
        }
    }
    val multiValues = remember(req.rpcId) {
        mutableStateMapOf<String, Set<String>>().apply {
            req.fields.filter { it.type == ElicitationFieldType.MULTI_SELECT }.forEach { f ->
                put(f.key, emptySet())
            }
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.appleDialogEntrance(),
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceElevated,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        title = { Text("请补充信息", fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(req.message, fontSize = 14.sp, lineHeight = 20.sp, color = c.textPrimary)
                req.fields.forEach { field ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (field.required) "${field.title} *" else field.title,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.accent
                        )
                        if (field.description.isNotBlank()) {
                            Text(field.description, fontSize = 11.5.sp, color = c.textMuted)
                        }
                        when (field.type) {
                            ElicitationFieldType.SINGLE_SELECT -> {
                                val selectedVal = textValues[field.key].orEmpty()
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(c.surface)
                                ) {
                                    field.choices.forEachIndexed { idx, ch ->
                                        val active = ch.value == selectedVal
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(if (active) c.accentContainer else androidx.compose.ui.graphics.Color.Transparent)
                                                .clickable { textValues[field.key] = ch.value }
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = ch.label,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (active) c.onAccentContainer else c.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (active) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = c.onAccentContainer, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        if (idx < field.choices.lastIndex && !active) {
                                            HorizontalDivider(thickness = 0.6.dp, color = c.border)
                                        }
                                    }
                                }
                            }
                            ElicitationFieldType.MULTI_SELECT -> {
                                val currentSet = multiValues[field.key] ?: emptySet()
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(c.surface)
                                ) {
                                    field.choices.forEachIndexed { idx, ch ->
                                        val active = ch.value in currentSet
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    multiValues[field.key] = if (active) currentSet - ch.value else currentSet + ch.value
                                                }
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (active) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                                contentDescription = null,
                                                tint = if (active) c.accent else c.textMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(ch.label, fontSize = 13.5.sp, color = c.textPrimary)
                                        }
                                        if (idx < field.choices.lastIndex) {
                                            HorizontalDivider(thickness = 0.6.dp, color = c.border)
                                        }
                                    }
                                }
                            }
                            ElicitationFieldType.BOOLEAN -> {
                                val checked = boolValues[field.key] ?: false
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(c.surface)
                                        .clickable { boolValues[field.key] = !checked }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(if (checked) "是" else "否", fontSize = 13.5.sp, color = c.textPrimary)
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { boolValues[field.key] = it },
                                        colors = agySwitchColors()
                                    )
                                }
                            }
                            ElicitationFieldType.TEXT -> {
                                OutlinedTextField(
                                    value = textValues[field.key].orEmpty(),
                                    onValueChange = { textValues[field.key] = it },
                                    singleLine = false,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = mutableMapOf<String, Any>()
                    req.fields.forEach { f ->
                        when (f.type) {
                            ElicitationFieldType.BOOLEAN -> result[f.key] = boolValues[f.key] ?: false
                            ElicitationFieldType.MULTI_SELECT -> result[f.key] = (multiValues[f.key] ?: emptySet()).toList()
                            ElicitationFieldType.SINGLE_SELECT, ElicitationFieldType.TEXT -> result[f.key] = textValues[f.key].orEmpty()
                        }
                    }
                    onSubmit(result)
                },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) { Text("提交") }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("取消", color = c.textSecondary) }
        }
    )
}

internal fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(java.util.Locale.US, "%.1fk", tokens / 1_000.0)
    else -> tokens.toString()
}

internal fun formatExactTokens(tokens: Long): String =
    String.format(java.util.Locale.US, "%,d", tokens)

@Composable
fun ContextUsageSheet(
    usedTokens: Long,
    maxTokens: Long,
    usageStats: TurnUsageStats,
    canCompact: Boolean,
    onCompact: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val fraction = if (maxTokens > 0L) (usedTokens.toFloat() / maxTokens.toFloat()).coerceIn(0f, 1f) else 0f
    val pct = (fraction * 100f).toInt().coerceIn(0, 100)
    val remainingTokens = if (maxTokens > 0L) (maxTokens - usedTokens).coerceAtLeast(0L) else 0L
    val barColor = when {
        pct >= 90 -> c.red
        pct >= 75 -> c.amber
        else -> c.accent
    }

    AppleBottomSheet(
        onDismiss = onDismiss,
        containerColor = c.surface,
        handleColor = c.borderStrong
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("上下文与用量统计", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)

            // 1. Context window occupancy
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceElevated)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (maxTokens > 0L) {
                            "${formatCompactTokens(usedTokens)} / ${formatCompactTokens(maxTokens)} Tokens"
                        } else {
                            "等待首轮对话上报窗口容量"
                        },
                        fontSize = 13.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = c.textPrimary
                    )
                    Text(
                        text = "$pct%",
                        fontSize = 13.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = barColor
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = barColor,
                    trackColor = c.surfaceSubtle
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "已用 ${formatExactTokens(usedTokens)}",
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted
                    )
                    Text(
                        text = if (maxTokens > 0L) "剩余 ${formatExactTokens(remainingTokens)}" else "剩余 --",
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted
                    )
                }
            }

            // 2. Speed & latency
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val speedText = if (usageStats.lastTokensPerSec > 0.0) {
                    val prefix = if (usageStats.speedIsEstimated) "~" else ""
                    "$prefix${String.format(java.util.Locale.US, "%.1f", usageStats.lastTokensPerSec)} t/s"
                } else "--"
                val ttftText = if (usageStats.lastTtftMs > 0L) {
                    String.format(java.util.Locale.US, "%.2fs", usageStats.lastTtftMs / 1000.0)
                } else "--"
                val durText = if (usageStats.lastDurationMs > 0L) {
                    String.format(java.util.Locale.US, "%.1fs", usageStats.lastDurationMs / 1000.0)
                } else "--"

                listOf(
                    "生成速度" to speedText,
                    "首字延迟" to ttftText,
                    "本轮耗时" to durText
                ).forEach { (title, value) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surfaceElevated)
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(title, fontSize = 11.sp, color = c.textMuted)
                        Text(
                            text = value,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 3. Token breakdown
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceElevated)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Token 明细", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.accent)
                @Composable
                fun tokenRow(label: String, value: String) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, fontSize = 12.5.sp, color = c.textSecondary)
                        Text(
                            text = value,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary
                        )
                    }
                }

                tokenRow(
                    "本轮输入",
                    if (usageStats.lastInputTokens > 0L) formatExactTokens(usageStats.lastInputTokens) else "--"
                )
                tokenRow(
                    if (usageStats.speedIsEstimated) "本轮输出 (估算)" else "本轮输出",
                    if (usageStats.lastOutputTokens > 0L) formatExactTokens(usageStats.lastOutputTokens) else "--"
                )
                if (usageStats.lastThoughtTokens > 0L) {
                    tokenRow(
                        if (usageStats.speedIsEstimated) "思考推理 (估算)" else "思考推理",
                        formatExactTokens(usageStats.lastThoughtTokens)
                    )
                }
                if (usageStats.lastCachedReadTokens > 0L) {
                    tokenRow("缓存命中", formatExactTokens(usageStats.lastCachedReadTokens))
                }
                HorizontalDivider(thickness = 0.6.dp, color = c.border)
                val cumulative = if (usageStats.sessionTotalTokens > 0L) usageStats.sessionTotalTokens else usedTokens
                tokenRow(
                    "会话累计",
                    if (cumulative > 0L) "${formatCompactTokens(cumulative)} (${formatExactTokens(cumulative)})" else "--"
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (canCompact && maxTokens > 0L) 1f else 0.4f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.accent)
                    .appleSpringPress(
                        pressedScale = 0.96f,
                        enabled = canCompact && maxTokens > 0L
                    ) { dismiss { onCompact() } }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("压缩上下文 (/compact)", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.onAccent)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.surfaceElevated)
                    .appleSpringPress(pressedScale = 0.96f) { dismiss() }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("关闭", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
            }
        }
    }
}

@Composable
fun SessionActionSheet(
    session: SessionSummary,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    AppleBottomSheet(
        onDismiss = onDismiss,
        containerColor = c.surface,
        handleColor = c.borderStrong
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = session.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = session.cwd.ifBlank { "默认工作区" },
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(c.surfaceElevated)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { dismiss { onTogglePin() } }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = null, tint = c.accent, modifier = Modifier.size(19.dp))
                    Text(
                        text = if (session.isPinned) "取消置顶" else "置顶对话",
                        fontSize = 14.5.sp,
                        color = c.textPrimary
                    )
                }
                HorizontalDivider(thickness = 0.6.dp, color = c.border, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { dismiss { onRename() } }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(19.dp))
                    Text("重命名", fontSize = 14.5.sp, color = c.textPrimary)
                }
                HorizontalDivider(thickness = 0.6.dp, color = c.border, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { dismiss { onDelete() } }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = c.red, modifier = Modifier.size(19.dp))
                    Text("删除对话", fontSize = 14.5.sp, color = c.red)
                }
            }
        }
    }
}

@Composable
fun RenameSessionDialog(
    session: SessionSummary,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    var titleInput by remember(session.sessionId) { mutableStateOf(session.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.appleDialogEntrance(),
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceElevated,
        titleContentColor = c.textPrimary,
        title = { Text("重命名对话", fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                singleLine = true,
                label = { Text("对话标题") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(titleInput) },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = c.textSecondary) }
        }
    )
}

@Composable
fun DeleteSessionConfirmDialog(
    session: SessionSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.appleDialogEntrance(),
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceElevated,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        title = { Text("删除对话", fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            Text(
                text = "确定要删除「${session.title}」吗？该对话的本地记录也会一并清除。",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = c.textSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.redBg, contentColor = c.red)
            ) { Text("删除") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = c.textSecondary) }
        }
    )
}

@Composable
fun CliUpdateSheet(
    state: CliUpdateState,
    onCheckUpdate: () -> Unit,
    onStartUpdate: (forceReinstall: Boolean) -> Unit,
    onResetToBundled: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val maxHeightDp = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    AppleBottomSheet(
        onDismiss = onDismiss,
        containerColor = c.surface,
        handleColor = c.borderStrong
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeightDp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("CLI 内核更新", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceElevated)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("当前内核", fontSize = 13.5.sp, color = c.textSecondary)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "v${state.currentVersion}",
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (state.isHotUpdated) c.accentContainer else c.surfaceSubtle)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (state.isHotUpdated) "热更新版" else "内置版",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (state.isHotUpdated) c.onAccentContainer else c.textSecondary
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.6.dp, color = c.border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("官方最新", fontSize = 13.5.sp, color = c.textSecondary)
                    AnimatedEllipsisText(
                        text = state.latestVersion?.let { "v$it" } ?: if (state.isChecking) "检查中..." else "未检查",
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = if (state.hasUpdate) c.accent else c.textPrimary,
                        animate = state.latestVersion == null && state.isChecking
                    )
                }

                if (state.isUpdating) {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = c.accent,
                        trackColor = c.surfaceSubtle
                    )
                }

                if (state.statusMessage.isNotBlank()) {
                    AnimatedEllipsisText(
                        text = state.statusMessage,
                        fontSize = 12.5.sp,
                        color = if (state.hasUpdate) c.accent else c.textSecondary,
                        animate = state.isChecking || state.isUpdating
                    )
                }
                if (!state.errorMessage.isNullOrBlank()) {
                    Text(
                        text = state.errorMessage,
                        fontSize = 12.5.sp,
                        color = c.red
                    )
                }
            }

            Text(
                text = "直接从 Google 官方更新源拉取 Android ARM64 原生内核并校验 SHA-512，无需重新安装 APK 即可热切换。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = c.textMuted
            )

            // Built-in CLI Release Notes Section
            var showAllVersions by remember { mutableStateOf(false) }
            var showRawEnglish by remember { mutableStateOf(false) }
            var expandLatestItems by remember { mutableStateOf(false) }
            val hasAnyZh = remember(state.changelogSections) {
                state.changelogSections.any { it.zhItems.isNotEmpty() }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceElevated)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "更新内容",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary
                        )
                        if (state.isLoadingChangelog && state.changelogSections.isNotEmpty() && !hasAnyZh) {
                            AnimatedEllipsisText(
                                text = "生成中文摘要中…",
                                fontSize = 11.sp,
                                color = c.textMuted
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasAnyZh) {
                            Text(
                                text = if (showRawEnglish) "中文" else "原文",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(c.surfaceSubtle)
                                    .clickable { showRawEnglish = !showRawEnglish }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (state.changelogSections.size > 1) {
                            Text(
                                text = if (showAllVersions) "收起更早" else "更早版本",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showAllVersions = !showAllVersions }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                when {
                    state.isLoadingChangelog && state.changelogSections.isEmpty() -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.8.dp,
                                color = c.accent
                            )
                            AnimatedEllipsisText(
                                text = "正在读取内核更新日志…",
                                fontSize = 12.5.sp,
                                color = c.textMuted
                            )
                        }
                    }
                    !state.changelogError.isNullOrBlank() && state.changelogSections.isEmpty() -> {
                        Text(
                            text = state.changelogError,
                            fontSize = 12.sp,
                            color = c.textMuted
                        )
                    }
                    state.changelogSections.isNotEmpty() -> {
                        val topSec = state.changelogSections.first()
                        if (AgyBinaryResolver.compareSemVer(state.currentVersion, topSec.version) > 0) {
                            Text(
                                text = "v${state.currentVersion} 暂无单独条目，以下为最近记录的 v${topSec.version} 变更",
                                fontSize = 11.5.sp,
                                color = c.textMuted
                            )
                        }
                        val displayedSections = if (showAllVersions) {
                            state.changelogSections
                        } else {
                            state.changelogSections.take(1)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            displayedSections.forEachIndexed { secIdx, sec ->
                                val sourceItems = if (!showRawEnglish && sec.zhItems.isNotEmpty()) {
                                    sec.zhItems
                                } else {
                                    sec.items
                                }
                                val limitItems = !showAllVersions && secIdx == 0 && !expandLatestItems && sourceItems.size > 5
                                val visibleItems = if (limitItems) sourceItems.take(5) else sourceItems

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.accentContainer)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "v${sec.version}",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.onAccentContainer
                                        )
                                    }
                                    visibleItems.forEach { item ->
                                        var itemExpanded by remember(item) { mutableStateOf(false) }
                                        var itemHasOverflow by remember(item) { mutableStateOf(false) }
                                        val canToggle = itemHasOverflow || itemExpanded
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = canToggle) { itemExpanded = !itemExpanded }
                                                .padding(vertical = 1.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = "•",
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                color = c.accent
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item,
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 18.sp,
                                                    color = c.textSecondary,
                                                    maxLines = if (itemExpanded) Int.MAX_VALUE else 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    onTextLayout = { layout ->
                                                        if (!itemExpanded) {
                                                            itemHasOverflow = layout.hasVisualOverflow
                                                        }
                                                    }
                                                )
                                                if (canToggle) {
                                                    Text(
                                                        text = if (itemExpanded) "收起" else "展开",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = c.accent,
                                                        modifier = Modifier.padding(top = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (limitItems) {
                                        Text(
                                            text = "展开其余 ${sourceItems.size - 5} 条",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.accent,
                                            modifier = Modifier
                                                .clickable { expandLatestItems = true }
                                                .padding(start = 12.dp, top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = "暂无更新记录",
                            fontSize = 12.sp,
                            color = c.textMuted
                        )
                    }
                }
            }

            if (state.hasUpdate && state.latestVersion != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (state.isUpdating) 0.5f else 1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.accent)
                        .clickable(enabled = !state.isUpdating) { onStartUpdate(false) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedEllipsisText(
                        text = if (state.isUpdating) "正在更新..." else "一键更新至 v${state.latestVersion}",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.onAccent,
                        animate = state.isUpdating
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (!state.isChecking && !state.isUpdating) 1f else 0.5f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.accent)
                        .clickable(enabled = !state.isChecking && !state.isUpdating, onClick = onCheckUpdate)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedEllipsisText(
                        text = if (state.isChecking) "正在检查..." else "检查更新",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.onAccent,
                        animate = state.isChecking
                    )
                }
            }

            if (!state.isUpdating && state.latestVersion != null && !state.hasUpdate) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.surfaceElevated)
                        .clickable { onStartUpdate(true) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "重新下载并校验 v${state.latestVersion}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textPrimary
                    )
                }
            }

            if (state.isHotUpdated && !state.isUpdating) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.redBg)
                        .clickable(onClick = onResetToBundled)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "还原内置版本 v$BUNDLED_CLI_VERSION",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.red
                    )
                }
            }
        }
    }
}

@Composable
fun AccountAvatar(
    profile: AccountProfile,
    size: Dp = 36.dp
) {
    val c = agyColors()
    val bmp = remember(profile.avatarBytes) {
        profile.avatarBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = profile.displayName.ifBlank { profile.email },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(1.dp, c.borderStrong.copy(alpha = 0.6f), CircleShape)
        )
    } else {
        val initial = profile.displayName.trim().firstOrNull()?.uppercaseChar()?.toString()
            ?: profile.email.trim().firstOrNull()?.uppercaseChar()?.toString()
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(c.accentContainer),
            contentAlignment = Alignment.Center
        ) {
            if (initial != null) {
                Text(
                    text = initial,
                    fontSize = (size.value * 0.44f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.onAccentContainer
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = c.onAccentContainer,
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }
    }
}

internal fun shortTierBadge(tierName: String): String {
    val t = tierName.trim()
    return when {
        t.contains("Ultra", ignoreCase = true) -> "Ultra"
        t.contains("Pro", ignoreCase = true) -> "Pro"
        t.contains("Enterprise", ignoreCase = true) -> "Enterprise"
        else -> t
    }
}

internal fun formatQuotaResetTime(resetIso: String, remainingPercent: Int): String {
    val raw = resetIso.trim()
    if (raw.isEmpty() || raw.startsWith("1970-01-01")) {
        return if (remainingPercent >= 100) "满额" else "重置时间待定"
    }
    val epochMs = runCatching {
        val clean = raw.substringBefore('.').removeSuffix("Z")
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        sdf.parse(clean)?.time ?: 0L
    }.getOrDefault(0L)
    if (epochMs <= 86_400_000L) {
        return if (remainingPercent >= 100) "满额" else "重置时间待定"
    }
    val diffMs = epochMs - System.currentTimeMillis()
    if (diffMs <= 0L) return "即将重置"
    val totalMins = diffMs / 60_000L
    val days = totalMins / (24 * 60)
    val hours = (totalMins % (24 * 60)) / 60
    val mins = totalMins % 60
    val localClock = if (days > 0) {
        java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(epochMs))
    } else {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(epochMs))
    }
    val rel = when {
        days > 0 -> "${days}天${hours}小时后"
        hours > 0 -> "${hours}小时${mins}分后"
        else -> "${mins.coerceAtLeast(1)}分钟后"
    }
    return "$rel 重置 ($localClock)"
}

@Composable
fun QuotaBucketRow(bucket: QuotaBucket) {
    val c = agyColors()
    val pct = bucket.remainingPercent.coerceIn(0, 100)
    val barColor = when {
        pct <= 15 -> c.red
        pct <= 35 -> c.amber
        else -> c.accent
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = bucket.label,
                fontSize = 12.5.sp,
                color = c.textSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = formatQuotaResetTime(bucket.resetIso, pct),
                    fontSize = 11.sp,
                    color = c.textMuted
                )
                Text(
                    text = "$pct%",
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = barColor
                )
            }
        }
        LinearProgressIndicator(
            progress = { pct / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = barColor,
            trackColor = c.surfaceSubtle
        )
    }
}

@Composable
fun AccountQuotaSheet(
    profile: AccountProfile,
    quota: QuotaSummary,
    mode: ExecutionMode,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val maxHeightDp = (LocalConfiguration.current.screenHeightDp * 0.85f).dp

    AppleBottomSheet(
        onDismiss = onDismiss,
        containerColor = c.surface,
        handleColor = c.borderStrong
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeightDp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("账号与模型额度", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onRefresh, enabled = !quota.isLoading, modifier = Modifier.size(36.dp)) {
                        if (quota.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = c.textSecondary, modifier = Modifier.size(19.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.surfaceElevated)
                            .appleSpringPress(pressedScale = 0.94f) { dismiss() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("关闭", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Account profile card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(c.surfaceElevated)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AccountAvatar(profile = profile, size = 46.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = profile.displayName.ifBlank { profile.email.ifBlank { "尚未获取账号信息" } },
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (profile.tierName.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accentContainer)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = profile.tierName,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onAccentContainer
                                    )
                                }
                            }
                        }
                        if (profile.email.isNotBlank()) {
                            Text(
                                text = profile.email,
                                fontSize = 12.sp,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (mode == ExecutionMode.ROOT) c.accentContainer else c.surfaceSubtle)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (mode == ExecutionMode.ROOT) "ROOT" else "普通",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (mode == ExecutionMode.ROOT) c.onAccentContainer else c.textSecondary
                        )
                    }
                }

                if (!quota.error.isNullOrBlank()) {
                    Text(
                        text = "额度拉取提示：${quota.error}",
                        fontSize = 12.sp,
                        color = c.amber,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                if (quota.groups.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surfaceElevated)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedEllipsisText(
                            text = if (quota.isLoading) "正在拉取各模型实时额度..." else "暂无额度数据，请点击右上角刷新",
                            fontSize = 13.5.sp,
                            color = c.textMuted,
                            animate = quota.isLoading
                        )
                    }
                } else {
                    quota.groups.forEach { grp ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.surfaceElevated)
                                .padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Text(
                                text = grp.displayName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.accent
                            )
                            grp.fiveHour?.let { QuotaBucketRow(it) }
                            grp.weekly?.let { QuotaBucketRow(it) }
                            grp.extraBuckets.forEach { QuotaBucketRow(it) }
                        }
                    }
                }

                if (quota.remainingCredits != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surfaceElevated)
                            .padding(horizontal = 15.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("AI Credits 剩余额度", fontSize = 13.sp, color = c.textSecondary)
                        Text(
                            text = formatExactTokens(quota.remainingCredits),
                            fontSize = 13.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary
                        )
                    }
                }

                if (quota.updatedAtMs > 0L) {
                    val timeLabel = remember(quota.updatedAtMs) {
                        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                            .format(java.util.Date(quota.updatedAtMs))
                    }
                    Text(
                        text = "数据更新于 $timeLabel",
                        fontSize = 11.5.sp,
                        color = c.textMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}
