package com.antigravity.mobile.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.mobile.core.*
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import com.antigravity.mobile.ui.theme.agySwitchColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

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
    msg: ChatMessage.UserMessage,
    onQuote: ((String) -> Unit)? = null,
    onSideAsk: ((selectedText: String, surroundingContext: String) -> Unit)? = null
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

    val previewController = LocalMediaPreviewState.current
    val isEn = isAppEn()
    var localPreviewIndex by remember { mutableIntStateOf(-1) }
    val allMediaItems = remember(msg.imagePreviews, msg.imageFromGallery, msg.videoPreviews, isEn) {
        buildList {
            msg.imagePreviews.forEachIndexed { idx, bytes ->
                add(
                    MediaPreviewItem.ImageBytes(
                        bytes = bytes,
                        title = if (isEn) "Image ${idx + 1}" else "图片 ${idx + 1}",
                        alreadyInGallery = msg.imageFromGallery.getOrElse(idx) { true }
                    )
                )
            }
            msg.videoPreviews.forEach { vid ->
                add(
                    MediaPreviewItem.VideoSource(
                        pathOrUri = vid.uri,
                        title = vid.displayName.ifBlank { vid.uri.substringAfterLast('/') },
                        mimeType = vid.mimeType,
                        requiresRootCopy = vid.requiresRootCopy,
                        alreadyInGallery = vid.fromGallery
                    )
                )
            }
        }
    }

    fun openPreviewAt(index: Int) {
        if (allMediaItems.isEmpty()) return
        val safeIdx = index.coerceIn(0, allMediaItems.lastIndex)
        if (previewController != null) {
            previewController.open(allMediaItems, safeIdx)
        } else {
            localPreviewIndex = safeIdx
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        if (msg.imagePreviews.isNotEmpty() || msg.videoPreviews.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp)
            ) {
                msg.imagePreviews.forEachIndexed { idx, bytes ->
                    val bmp = remember(bytes) { decodeSampledThumbnail(bytes) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = trUi("点击预览图片", "Tap to preview image"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(84.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .appleSpringPress(pressedScale = 0.94f) { openPreviewAt(idx) }
                        )
                    }
                }
                msg.videoPreviews.forEachIndexed { vIdx, vid ->
                    val mediaIdx = msg.imagePreviews.size + vIdx
                    val thumbBmp = remember(vid.thumbnailBytes) {
                        vid.thumbnailBytes?.let { decodeSampledThumbnail(it) }
                    }
                    val extLabel = vid.displayName.substringAfterLast('.', "MP4").uppercase().take(4)
                    Box(
                        modifier = Modifier
                            .size(width = 104.dp, height = 84.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1A1C1F))
                            .border(0.6.dp, c.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                            .appleSpringPress(pressedScale = 0.94f) { openPreviewAt(mediaIdx) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (thumbBmp != null) {
                            Image(
                                bitmap = thumbBmp,
                                contentDescription = trUi("点击播放视频", "Tap to play video"),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.25f))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.58f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = trUi("播放视频", "Play video"),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.62f))
                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = extLabel,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
        if (localPreviewIndex >= 0 && previewController == null) {
            MediaPreviewDialog(
                items = allMediaItems,
                initialIndex = localPreviewIndex,
                resolveFile = { path, _ ->
                    val f = java.io.File(path.removePrefix("file://").trim())
                    if (f.isFile && f.canRead()) Result.success(f)
                    else Result.failure(IllegalStateException(AppI18n.tr("无法读取文件：$path", "Unable to read file: $path")))
                },
                onDismiss = { localPreviewIndex = -1 }
            )
        }
        if (msg.audioPreviews.isNotEmpty()) {
            val playingPath by AudioCaptureHelper.playingPath.collectAsState()
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = if (msg.text.isNotBlank()) 6.dp else 0.dp)
            ) {
                msg.audioPreviews.forEach { aud ->
                    val isPlaying = playingPath == aud.localPath && aud.localPath.isNotBlank()
                    val canPlay = aud.localPath.isNotBlank() && java.io.File(aud.localPath).isFile
                    val durLabel = if (aud.durationMs > 0L) AudioCaptureHelper.formatDuration(aud.durationMs) else trUi("语音消息", "Voice message")
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp))
                            .background(if (isPlaying) c.accentContainer else c.surfaceSubtle)
                            .border(
                                0.6.dp,
                                if (isPlaying) c.accent.copy(alpha = 0.55f) else c.border.copy(alpha = 0.7f),
                                RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp)
                            )
                            .clickable(enabled = canPlay) {
                                AudioCaptureHelper.togglePlayback(aud.localPath)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                            contentDescription = if (isPlaying) trUi("停止播放", "Stop playback") else trUi("播放语音", "Play voice"),
                            tint = if (isPlaying) c.onAccentContainer else c.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isPlaying) trUi("播放中 · $durLabel", "Playing · $durLabel") else trUi("语音 · $durLabel", "Voice · $durLabel"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isPlaying) c.onAccentContainer else c.textPrimary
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
                val parsed = remember(msg.text) { parseQuotedUserMessage(msg.text) }
                var quoteExpanded by remember(msg.id) { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (parsed.quotes.isNotEmpty()) {
                        val firstQuoteLine = remember(parsed.quotes) {
                            parsed.quotes.first().replace(Regex("\\s+"), " ").trim()
                        }
                        val headerPreview = if (parsed.quotes.size > 1) {
                            trUi("引用 ${parsed.quotes.size} 段 · $firstQuoteLine", "${parsed.quotes.size} quotes · $firstQuoteLine")
                        } else {
                            firstQuoteLine
                        }
                        val quoteCardBg = if (c.isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.045f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(quoteCardBg)
                                .clickable { quoteExpanded = !quoteExpanded }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FormatQuote,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = headerPreview,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = c.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                val qRot by animateFloatAsState(
                                    targetValue = if (quoteExpanded) 180f else 0f,
                                    animationSpec = AgyMotion.AppleChevronSpring,
                                    label = "userQuoteChevron"
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .graphicsLayer { rotationZ = qRot }
                                )
                            }
                            AnimatedVisibility(
                                visible = quoteExpanded,
                                enter = expandVertically(
                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                    expandFrom = Alignment.Top,
                                    clip = true
                                ) + fadeIn(tween(140)),
                                exit = shrinkVertically(
                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                    shrinkTowards = Alignment.Top,
                                    clip = true
                                ) + fadeOut(tween(100))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    parsed.quotes.forEach { q ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .width(2.dp)
                                                    .height(14.dp)
                                                    .clip(RoundedCornerShape(1.dp))
                                                    .background(c.textMuted.copy(alpha = 0.55f))
                                            )
                                            Text(
                                                text = q,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                color = c.textSecondary,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (parsed.body.isNotBlank()) {
                        val copyCtx = parsed.body
                        val slashSpans = remember(parsed.body) {
                            findLeadingSlashCommandSpans(parsed.body, requireTrailingSpace = false)
                        }
                        QuoteableSelectionContainer(
                            onQuote = onQuote,
                            onSideAsk = onSideAsk?.let { cb -> { sel -> cb(sel, copyCtx) } }
                        ) {
                            if (slashSpans.isEmpty()) {
                                Text(
                                    text = parsed.body,
                                    fontSize = 16.5.sp,
                                    lineHeight = 25.5.sp,
                                    letterSpacing = 0.1.sp,
                                    color = c.textPrimary
                                )
                            } else {
                                val density = LocalDensity.current
                                val textMeasurer = rememberTextMeasurer()
                                val pillFillColors = if (c.isDark) {
                                    listOf(Color.Black.copy(alpha = 0.36f), Color.Black.copy(alpha = 0.50f))
                                } else {
                                    listOf(Color.White.copy(alpha = 0.78f), Color(0xFFEBEBEB).copy(alpha = 0.52f))
                                }
                                val pillRimColors = if (c.isDark) {
                                    listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.12f))
                                } else {
                                    listOf(Color.White.copy(alpha = 0.85f), Color(0x289EB0C8).copy(alpha = 0.18f), Color.White.copy(alpha = 0.52f))
                                }
                                val pillTextStyle = remember {
                                    TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                }
                                val annotated = remember(parsed.body, slashSpans) {
                                    buildAnnotatedString {
                                        var cursor = 0
                                        slashSpans.forEachIndexed { idx, s ->
                                            if (s.start > cursor) {
                                                append(parsed.body.substring(cursor, s.start))
                                            }
                                            appendInlineContent("slash_$idx", alternateText = s.command)
                                            cursor = s.end
                                        }
                                        if (cursor < parsed.body.length) {
                                            append(parsed.body.substring(cursor))
                                        }
                                    }
                                }
                                val inlineMap = remember(slashSpans, density, pillFillColors, pillRimColors, c.textPrimary) {
                                    val padPx = with(density) { 22.dp.toPx() }
                                    slashSpans.mapIndexed { idx, s ->
                                        val measuredW = textMeasurer.measure(
                                            text = s.command,
                                            style = pillTextStyle
                                        ).size.width.toFloat()
                                        val widthSp = with(density) { (measuredW + padPx).toSp() }
                                        "slash_$idx" to InlineTextContent(
                                            placeholder = Placeholder(
                                                width = widthSp,
                                                height = 28.sp,
                                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                                            )
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Brush.verticalGradient(pillFillColors))
                                                    .drawWithContent {
                                                        drawContent()
                                                        val w = size.width
                                                        val h = size.height
                                                        if (w > 2f && h > 2f) {
                                                            val strokeW = 0.65.dp.toPx()
                                                            val half = strokeW * 0.5f
                                                            val r = (h - strokeW) * 0.5f
                                                            drawRoundRect(
                                                                brush = Brush.linearGradient(
                                                                    colors = pillRimColors,
                                                                    start = Offset.Zero,
                                                                    end = Offset(w, h)
                                                                ),
                                                                topLeft = Offset(half, half),
                                                                size = Size((w - strokeW).coerceAtLeast(1f), (h - strokeW).coerceAtLeast(1f)),
                                                                cornerRadius = CornerRadius(r, r),
                                                                style = Stroke(width = strokeW)
                                                            )
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = s.command,
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.textPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }.toMap()
                                }
                                Text(
                                    text = annotated,
                                    inlineContent = inlineMap,
                                    fontSize = 16.5.sp,
                                    lineHeight = 25.5.sp,
                                    letterSpacing = 0.1.sp,
                                    color = c.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
        if (msg.text.isNotBlank()) {
            val copyText = remember(msg.text) {
                val p = parseQuotedUserMessage(msg.text)
                p.body.ifBlank { msg.text }
            }
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MessageMiniAction(
                    icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    label = if (copied) trUi("已复制", "Copied") else trUi("复制", "Copy"),
                    tint = if (copied) c.green else c.textMuted,
                    onClick = {
                        copyTextToClipboard(context, copyText)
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

private fun computeActivityTiming(
    blocks: List<AssistantBlock>,
    allowFallback: Boolean,
    fallbackStartedAtMs: Long,
    fallbackDurationMs: Long
): Pair<Long, Long> {
    var minStart = Long.MAX_VALUE
    var maxEnd = 0L
    blocks.forEach { b ->
        when (b) {
            is AssistantBlock.ThoughtBlock -> if (b.startedAtMs > 0L) {
                minStart = minOf(minStart, b.startedAtMs)
                maxEnd = maxOf(maxEnd, b.startedAtMs + b.durationMs)
            }
            is AssistantBlock.ToolCallBlock -> if (b.startedAtMs > 0L) {
                minStart = minOf(minStart, b.startedAtMs)
                maxEnd = maxOf(maxEnd, b.startedAtMs + b.durationMs)
            }
            else -> Unit
        }
    }
    return if (minStart != Long.MAX_VALUE) {
        val span = (maxEnd - minStart).coerceAtLeast(0L)
        minStart to if (span > 0L || !allowFallback) span else fallbackDurationMs
    } else if (allowFallback) {
        fallbackStartedAtMs to fallbackDurationMs
    } else {
        0L to 0L
    }
}

private fun formatActivityDuration(durationMs: Long): String {
    if (durationMs < 1000L) return ""
    val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
    if (totalSec < 60L) return AppI18n.tr("$totalSec 秒", "${totalSec}s")
    val mins = totalSec / 60L
    val remSec = totalSec % 60L
    return if (remSec == 0L) AppI18n.tr("$mins 分钟", "${mins}m") else AppI18n.tr("$mins 分 $remSec 秒", "${mins}m ${remSec}s")
}

private enum class ToolCategory {
    READ, EDIT, DELETE, SEARCH, LIST, COMMAND, WEB, PHONE, MCP, USER_INPUT, OTHER
}

private data class ToolPresentation(
    val category: ToolCategory,
    val verb: String,
    val target: String,
    val secondary: String = "",
    val commandText: String = "",
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val isRunning: Boolean = false,
    val isFailed: Boolean = false,
    val useMonoTarget: Boolean = true,
    val summaryParams: List<Pair<String, String>> = emptyList()
)

private fun parseJsonObjectSafe(raw: String): JSONObject? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return runCatching { JSONObject(trimmed) }.getOrNull()
}

private fun cleanAndDecodePath(raw: String): String {
    val trimmed = raw.trim().trim('"', '\'', '`')
    val noScheme = when {
        trimmed.startsWith("file:///", ignoreCase = true) -> "/" + trimmed.substring(8)
        trimmed.startsWith("file://", ignoreCase = true) -> trimmed.substring(7)
        else -> trimmed
    }
    return decodePercentEncodedUtf8(noScheme)
}

private fun basenameOfPath(raw: String): String {
    val clean = cleanAndDecodePath(raw).trimEnd('/')
    if (clean.isEmpty()) return raw.trim()
    return clean.substringAfterLast('/').ifBlank { clean }
}

private fun shortenTailPath(raw: String, maxSegments: Int = 2): String {
    val clean = cleanAndDecodePath(raw).trimEnd('/')
    if (clean.isEmpty()) return ""
    val parts = clean.split('/').filter { it.isNotEmpty() }
    if (parts.size <= maxSegments) return clean
    return "…/" + parts.takeLast(maxSegments).joinToString("/")
}

private fun shortenPathsInCommand(cmd: String): String {
    return Regex("""(/(?:[A-Za-z0-9._\-*%+]+/){2,})([A-Za-z0-9._\-*%+]+)""")
        .replace(cmd) { m ->
            val segs = m.value.split('/').filter { it.isNotEmpty() }
            if (segs.size >= 3) "…/${segs.takeLast(2).joinToString("/")}" else m.value
        }
}

private fun tokenizeShellArgs(cmd: String): List<String> {
    val tokens = mutableListOf<String>()
    val buf = StringBuilder()
    var quote: Char? = null
    var i = 0
    while (i < cmd.length) {
        val ch = cmd[i]
        when {
            quote != null -> {
                if (ch == quote) quote = null else buf.append(ch)
            }
            ch == '"' || ch == '\'' -> quote = ch
            ch.isWhitespace() -> {
                if (buf.isNotEmpty()) {
                    tokens.add(buf.toString())
                    buf.clear()
                }
            }
            else -> buf.append(ch)
        }
        i++
    }
    if (buf.isNotEmpty()) tokens.add(buf.toString())
    return tokens
}

private fun countNonEmptyLines(text: String): Int {
    if (text.isEmpty()) return 0
    return text.lineSequence().count { it.isNotEmpty() }
}

private fun formatLineRangeBadge(obj: JSONObject?, locationLine: Int): String {
    if (obj != null) {
        val start = obj.optInt("StartLine", obj.optInt("startLine", obj.optInt("start_line", 0)))
        val end = obj.optInt("EndLine", obj.optInt("endLine", obj.optInt("end_line", 0)))
        if (start > 0 && end > start) return "L$start–$end"
        if (start > 0) return "L$start"
    }
    return if (locationLine > 0) "L$locationLine" else ""
}

private fun toolVerb(zh: String, en: String, enRunning: String, isRunning: Boolean): String =
    if (isRunning) AppI18n.tr("正在$zh", enRunning) else AppI18n.tr(zh, en)

private fun parseCommandPresentation(
    cmdRaw: String,
    customSummary: String,
    isRunning: Boolean
): Triple<ToolCategory, String, Pair<String, String>> {
    val cmd = cmdRaw.replace('\n', ' ').trim()
    val lower = cmd.lowercase()
    if (lower.contains("phone-ctl")) {
        val label = LiveTaskStateHolder.formatFriendlyToolLabel(cmd, "execute", "")
        return Triple(ToolCategory.PHONE, toolVerb("操控", "Control", "Controlling", isRunning), label to "")
    }

    val tokens = tokenizeShellArgs(cmd)
    val head = tokens.firstOrNull()?.substringAfterLast('/')?.lowercase().orEmpty()
    val nonFlags = tokens.drop(1).filter { !it.startsWith("-") }

    if (customSummary.isNotBlank()) {
        val cat = when (head) {
            "find", "grep", "rg", "ag", "fd" -> ToolCategory.SEARCH
            "ls", "dir", "tree" -> ToolCategory.LIST
            "cat", "head", "tail", "less" -> ToolCategory.READ
            "rm", "rmdir" -> ToolCategory.DELETE
            "curl", "wget" -> ToolCategory.WEB
            else -> ToolCategory.COMMAND
        }
        return Triple(cat, if (isRunning) AppI18n.tr("正在执行", "Running") else "", customSummary to "")
    }

    return when (head) {
        "ls", "dir", "tree" -> {
            val target = nonFlags.firstOrNull()?.let { shortenTailPath(it, 2) } ?: "."
            Triple(ToolCategory.LIST, toolVerb("列出", "List", "Listing", isRunning), target to "")
        }
        "find" -> {
            val firstArg = nonFlags.firstOrNull().orEmpty()
            val dir = if (firstArg.isNotEmpty() && !firstArg.startsWith("*")) basenameOfPath(firstArg) else "."
            val nameIdx = tokens.indexOfFirst { it == "-name" || it == "-iname" }
            val pattern = if (nameIdx >= 0) tokens.getOrNull(nameIdx + 1).orEmpty() else ""
            Triple(ToolCategory.SEARCH, toolVerb("查找", "Find", "Finding", isRunning), dir to pattern)
        }
        "grep", "egrep", "fgrep", "rg", "ag" -> {
            val pattern = nonFlags.firstOrNull().orEmpty().take(24)
            val fileHint = nonFlags.getOrNull(1)?.let { basenameOfPath(it) }.orEmpty()
            Triple(ToolCategory.SEARCH, toolVerb("搜索", "Search", "Searching", isRunning), pattern.ifEmpty { cmd.take(28) } to fileHint)
        }
        "cat", "head", "tail", "wc", "stat", "file" -> {
            val fileArg = nonFlags.lastOrNull()?.let { basenameOfPath(it) } ?: cmd.take(28)
            val hint = nonFlags.lastOrNull()?.let {
                val p = shortenTailPath(it, 2)
                if (p != fileArg && p != "…/$fileArg") p.substringBeforeLast('/') else ""
            }.orEmpty()
            Triple(ToolCategory.READ, toolVerb("查看", "Read", "Reading", isRunning), fileArg to hint)
        }
        "unzip", "tar", "7z" -> {
            val archiveArg = nonFlags.firstOrNull()?.let {
                val base = basenameOfPath(it)
                if (base == "*" || base.isBlank()) shortenTailPath(it, 2) else base
            }.orEmpty()
            val entryArg = nonFlags.getOrNull(1)?.let { basenameOfPath(it) }.orEmpty()
            val label = entryArg.ifEmpty { archiveArg.ifEmpty { cmd.take(28) } }
            val hint = if (entryArg.isNotEmpty() && archiveArg.isNotEmpty()) archiveArg else ""
            Triple(ToolCategory.COMMAND, toolVerb("解压", "Extract", "Extracting", isRunning), label to hint)
        }
        "rm", "rmdir" -> {
            val t = nonFlags.lastOrNull()?.let { basenameOfPath(it) } ?: cmd.take(24)
            Triple(ToolCategory.DELETE, toolVerb("删除", "Delete", "Deleting", isRunning), t to "")
        }
        "mv", "cp", "mkdir", "touch", "chmod", "chown" -> {
            val verb = when (head) {
                "mv" -> toolVerb("移动", "Move", "Moving", isRunning)
                "cp" -> toolVerb("复制", "Copy", "Copying", isRunning)
                "mkdir" -> toolVerb("创建", "Create", "Creating", isRunning)
                else -> toolVerb("操作", "Update", "Updating", isRunning)
            }
            val t = nonFlags.lastOrNull()?.let { basenameOfPath(it) } ?: cmd.take(24)
            Triple(ToolCategory.EDIT, verb, t to "")
        }
        "curl", "wget" -> {
            val url = tokens.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
            val host = url?.substringAfter("://")?.substringBefore('/') ?: cmd.take(28)
            Triple(ToolCategory.WEB, toolVerb("请求", "Fetch", "Fetching", isRunning), host to "")
        }
        else -> {
            val shortened = shortenPathsInCommand(cmd)
            Triple(ToolCategory.COMMAND, toolVerb("运行", "Run", "Running", isRunning), shortened to "")
        }
    }
}

private fun presentToolCall(tc: AssistantBlock.ToolCallBlock): ToolPresentation {
    val statusLower = tc.status.lowercase()
    val isFailed = statusLower == "failed" || statusLower == "error"
    val isRunning = statusLower == "pending" || statusLower == "in_progress" || statusLower == "running"
    val obj = parseJsonObjectSafe(tc.input)
    val kindLower = tc.kind.lowercase()
    val titleTrimmed = tc.title.trim()

    val customSummary = obj?.let {
        it.optString("toolSummary").ifBlank { it.optString("Description") }.trim()
    }.orEmpty()

    val cmdFromInput = obj?.let {
        it.optString("CommandLine").ifBlank { it.optString("command") }.trim()
    }.orEmpty()

    val pathFromInput = obj?.let {
        for (k in listOf("Path", "path", "TargetFile", "AbsolutePath", "file_path", "filePath", "uri")) {
            val v = it.optString(k, "").trim()
            if (v.isNotEmpty()) return@let v
        }
        ""
    }.orEmpty()

    val queryFromInput = obj?.let {
        for (k in listOf("query", "Query", "pattern", "Pattern", "search")) {
            val v = it.optString(k, "").trim()
            if (v.isNotEmpty()) return@let v
        }
        ""
    }.orEmpty()

    val urlFromInput = obj?.let {
        it.optString("Url").ifBlank { it.optString("url") }.trim()
    }.orEmpty()

    // Extract clean parameter key-values for expanded non-command detail cards
    val params = buildList {
        if (obj != null) {
            val skipKeys = setOf("CommandLine", "command", "WaitMsBeforeAsync", "NotificationTimeoutSeconds")
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k in skipKeys) continue
                val v = obj.opt(k)?.takeIf { it != JSONObject.NULL }?.toString()?.trim().orEmpty()
                if (v.isEmpty()) continue
                val isPathKey = k in setOf("Path", "path", "TargetFile", "AbsolutePath", "file_path", "filePath")
                val label = when (k) {
                    "Path", "path", "TargetFile", "AbsolutePath", "file_path", "filePath" -> AppI18n.tr("路径", "Path")
                    "StartLine", "startLine" -> AppI18n.tr("起始行", "Start")
                    "EndLine", "endLine" -> AppI18n.tr("结束行", "End")
                    "query", "Query" -> AppI18n.tr("检索", "Query")
                    "pattern", "Pattern" -> AppI18n.tr("匹配", "Pattern")
                    "toolSummary", "Description" -> AppI18n.tr("摘要", "Summary")
                    "Url", "url" -> AppI18n.tr("地址", "URL")
                    else -> k
                }
                val cleanVal = if (isPathKey) cleanAndDecodePath(v) else v.take(300)
                add(label to cleanVal)
            }
        }
    }

    val added = countNonEmptyLines(tc.diffNew)
    val removed = countNonEmptyLines(tc.diffOld)

    // 0. User elicitation / Q&A input recorded inside execution steps
    if (kindLower == "elicitation") {
        val isCanceled = statusLower == "canceled" || statusLower == "cancelled"
        val verbText = if (isCanceled) {
            AppI18n.tr("已取消补充", "Canceled")
        } else {
            AppI18n.tr("已补充", "Answered")
        }
        return ToolPresentation(
            category = ToolCategory.USER_INPUT,
            verb = verbText,
            target = titleTrimmed.ifEmpty { AppI18n.tr("补充信息", "User input") },
            isRunning = isRunning,
            isFailed = isFailed,
            useMonoTarget = false
        )
    }

    // 1. Diff / Edit tool calls
    if (tc.diffPath.isNotBlank()) {
        val base = basenameOfPath(tc.diffPath)
        val lineBadge = formatLineRangeBadge(obj, tc.locationLine)
        val isNew = tc.diffOld.isBlank() && tc.diffNew.isNotBlank()
        val verbText = if (isNew) {
            toolVerb("新建", "Create", "Creating", isRunning)
        } else {
            toolVerb("编辑", "Edit", "Editing", isRunning)
        }
        return ToolPresentation(
            category = ToolCategory.EDIT,
            verb = verbText,
            target = base,
            secondary = lineBadge,
            addedLines = added,
            removedLines = removed,
            isRunning = isRunning,
            isFailed = isFailed,
            summaryParams = params
        )
    }

    // 2. Command execution (explicit kind, CommandLine input, or raw shell title)
    val looksLikeShellTitle = Regex(
        "^(find|ls|grep|egrep|fgrep|rg|cat|head|tail|sed|awk|unzip|tar|rm|mv|cp|mkdir|chmod|chown|touch|echo|curl|wget|python3?|node|sh|bash|adb|git|su|pm|am|dumpsys|getprop|setprop|phone-ctl)\\b"
    ).containsMatchIn(titleTrimmed)
    if (cmdFromInput.isNotEmpty() || kindLower == "execute" || kindLower == "terminal" || looksLikeShellTitle) {
        val cmd = cmdFromInput.ifEmpty { titleTrimmed }
        val (cat, verbText, targetPair) = parseCommandPresentation(cmd, customSummary, isRunning)
        return ToolPresentation(
            category = cat,
            verb = verbText,
            target = targetPair.first,
            secondary = targetPair.second,
            commandText = cmd,
            isRunning = isRunning,
            isFailed = isFailed,
            useMonoTarget = customSummary.isBlank() && cat != ToolCategory.PHONE,
            summaryParams = params
        )
    }

    // 3. File read / view (e.g. "File sdcard/Android/data/.../options.txt" or kind == "read")
    val filePrefixMatch = Regex("^(?:File|Read|View|Open|read_file|view_file)\\s+(.+)$", RegexOption.IGNORE_CASE)
        .matchEntire(titleTrimmed)
    val candidatePath = pathFromInput
        .ifEmpty { tc.locationPath }
        .ifEmpty { filePrefixMatch?.groupValues?.getOrNull(1).orEmpty() }
    if (candidatePath.isNotEmpty() && (kindLower == "read" || kindLower == "edit" || kindLower == "delete" || filePrefixMatch != null || titleTrimmed.contains("/"))) {
        val base = basenameOfPath(candidatePath)
        val lineBadge = formatLineRangeBadge(obj, tc.locationLine)
        val (cat, verbText) = when (kindLower) {
            "edit" -> ToolCategory.EDIT to toolVerb("编辑", "Edit", "Editing", isRunning)
            "delete" -> ToolCategory.DELETE to toolVerb("删除", "Delete", "Deleting", isRunning)
            else -> ToolCategory.READ to toolVerb("读取", "Read", "Reading", isRunning)
        }
        return ToolPresentation(
            category = cat,
            verb = verbText,
            target = base,
            secondary = lineBadge,
            isRunning = isRunning,
            isFailed = isFailed,
            summaryParams = params
        )
    }

    // 4. Search / Web / List / Generic fallback
    if (queryFromInput.isNotEmpty() || kindLower == "search") {
        return ToolPresentation(
            category = ToolCategory.SEARCH,
            verb = toolVerb("搜索", "Search", "Searching", isRunning),
            target = queryFromInput.ifEmpty { titleTrimmed.take(36) },
            secondary = pathFromInput.takeIf { it.isNotEmpty() }?.let { basenameOfPath(it) }.orEmpty(),
            isRunning = isRunning,
            isFailed = isFailed,
            summaryParams = params
        )
    }

    if (urlFromInput.isNotEmpty() || kindLower == "fetch" || titleTrimmed.startsWith("http")) {
        val u = urlFromInput.ifEmpty { titleTrimmed }
        val host = u.substringAfter("://", u).substringBefore('/')
        return ToolPresentation(
            category = ToolCategory.WEB,
            verb = toolVerb("抓取", "Fetch", "Fetching", isRunning),
            target = host,
            isRunning = isRunning,
            isFailed = isFailed,
            summaryParams = params
        )
    }

    val cleanTitle = customSummary.ifEmpty {
        shortenPathsInCommand(
            titleTrimmed
                .replace("/data/adb/agy-root/bin/", "")
                .replace("/data/adb/agy-root/tmp/", "")
                .replace("/data/adb/agy-root/", "")
                .trim()
        )
    }.ifEmpty { tc.kind.ifEmpty { AppI18n.tr("执行工具", "Tool call") } }

    val fallbackCat = when {
        kindLower.contains("edit") -> ToolCategory.EDIT
        kindLower.contains("delete") -> ToolCategory.DELETE
        kindLower.contains("list") -> ToolCategory.LIST
        kindLower.contains("mcp") -> ToolCategory.MCP
        else -> ToolCategory.OTHER
    }
    return ToolPresentation(
        category = fallbackCat,
        verb = if (isRunning) AppI18n.tr("正在执行", "Running") else "",
        target = cleanTitle,
        isRunning = isRunning,
        isFailed = isFailed,
        useMonoTarget = customSummary.isBlank(),
        summaryParams = params
    )
}

private fun toolCategoryIcon(cat: ToolCategory): ImageVector = when (cat) {
    ToolCategory.READ -> Icons.Rounded.Description
    ToolCategory.EDIT -> Icons.Rounded.EditNote
    ToolCategory.DELETE -> Icons.Rounded.DeleteOutline
    ToolCategory.SEARCH -> Icons.Rounded.Search
    ToolCategory.LIST -> Icons.Rounded.FolderOpen
    ToolCategory.COMMAND -> Icons.Rounded.Terminal
    ToolCategory.WEB -> Icons.Rounded.Language
    ToolCategory.PHONE -> Icons.Rounded.Smartphone
    ToolCategory.MCP -> Icons.Rounded.Extension
    ToolCategory.USER_INPUT -> Icons.Rounded.QuestionAnswer
    ToolCategory.OTHER -> Icons.Rounded.Build
}

private fun thoughtPreviewLine(text: String): String {
    return text.lineSequence()
        .map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("#").trim() }
        .firstOrNull { it.isNotEmpty() }
        ?.replace("**", "")
        ?.replace("`", "")
        .orEmpty()
}

private fun buildActivitySummary(
    presentations: List<ToolPresentation>,
    isActivelyStreaming: Boolean,
    durText: String
): String {
    val active = presentations.lastOrNull { it.isRunning }
    if (isActivelyStreaming && active != null) {
        val stepText = listOf(active.verb, active.target).filter { it.isNotBlank() }.joinToString(" ")
        return if (durText.isNotEmpty()) "${stepText.take(22)} · $durText" else "$stepText…"
    }
    val total = presentations.size
    if (isActivelyStreaming) {
        return when {
            total > 0 && durText.isNotEmpty() -> AppI18n.tr(
                "已执行 $total 步 · $durText",
                "$total ${if (total == 1) "step" else "steps"} · $durText"
            )
            total > 0 -> AppI18n.tr(
                "已执行 $total 步",
                "$total ${if (total == 1) "step" else "steps"}"
            )
            durText.isNotEmpty() -> AppI18n.tr("已思考 $durText", "Thinking · $durText")
            else -> AppI18n.tr("正在执行…", "Running…")
        }
    }
    if (total == 0) {
        return if (durText.isNotEmpty()) AppI18n.tr("已思考 $durText", "Thought for $durText") else AppI18n.tr("思考过程", "Thoughts")
    }
    val editCount = presentations.count { it.category == ToolCategory.EDIT || it.category == ToolCategory.DELETE }
    val readCount = presentations.count { it.category == ToolCategory.READ || it.category == ToolCategory.LIST }
    val searchCount = presentations.count { it.category == ToolCategory.SEARCH }
    val cmdCount = presentations.count { it.category == ToolCategory.COMMAND || it.category == ToolCategory.PHONE }
    val inputCount = presentations.count { it.category == ToolCategory.USER_INPUT }

    val breakdown = buildList {
        if (readCount > 0) add(AppI18n.tr("$readCount 文件", if (readCount == 1) "1 file" else "$readCount files"))
        if (searchCount > 0) add(AppI18n.tr("$searchCount 搜索", if (searchCount == 1) "1 search" else "$searchCount searches"))
        if (editCount > 0) add(AppI18n.tr("$editCount 修改", if (editCount == 1) "1 edit" else "$editCount edits"))
        if (cmdCount > 0) add(AppI18n.tr("$cmdCount 命令", if (cmdCount == 1) "1 cmd" else "$cmdCount cmds"))
        if (inputCount > 0) add(AppI18n.tr("$inputCount 补充", if (inputCount == 1) "1 input" else "$inputCount inputs"))
    }.take(2).joinToString(" · ")

    return buildString {
        append(AppI18n.tr("已执行 $total 项", "$total ${if (total == 1) "action" else "actions"}"))
        if (breakdown.isNotEmpty()) {
            append(" · ")
            append(breakdown)
        }
        if (durText.isNotEmpty()) {
            append(" · ")
            append(durText)
        }
    }
}

@Composable
fun AssistantMessageCard(
    msg: ChatMessage.AssistantMessage,
    canRetry: Boolean,
    onRetry: () -> Unit,
    defaultExpandTimeline: Boolean = false,
    autoExpandThinking: Boolean = defaultExpandTimeline,
    showActionRow: Boolean = true,
    executionMode: ExecutionMode = ExecutionMode.NORMAL,
    sessionId: String? = null,
    isLiveStreamingVoice: Boolean = false,
    liveFocusText: String = "",
    fallbackPlanItems: List<PlanItem> = emptyList(),
    onInspectSubagent: ((SubagentRef) -> Unit)? = null,
    onQuote: ((String) -> Unit)? = null,
    onSideAsk: ((selectedText: String, surroundingContext: String) -> Unit)? = null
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
    val activitySegmentCount = remember(segments) { segments.count { it is AssistantSegment.ActivityRun } }
    val timelineSegIndices = remember(segments) {
        segments.mapIndexedNotNull { idx, seg ->
            if (seg is AssistantSegment.ActivityRun && seg.blocks.singleOrNull() !is AssistantBlock.ThoughtBlock) idx else null
        }
    }
    val lastTimelineSegIdx = timelineSegIndices.lastOrNull() ?: -1
    val msgInvokeBlocks = remember(msg.blocks) {
        msg.blocks.filterIsInstance<AssistantBlock.ToolCallBlock>()
            .filter { SubagentInspector.isInvokeSubagentTool(it) }
    }
    val hasUnresolvedSubagent = remember(msgInvokeBlocks) {
        msgInvokeBlocks.any { SubagentInspector.parseSubagentRef(it) == null }
    }
    var parentSubagents by remember(sessionId, executionMode, msgInvokeBlocks.size) {
        mutableStateOf<List<SubagentRef>>(emptyList())
    }
    LaunchedEffect(sessionId, executionMode, hasUnresolvedSubagent, msgInvokeBlocks.size, msg.isStreaming) {
        if (!hasUnresolvedSubagent || sessionId.isNullOrBlank()) return@LaunchedEffect
        val maxAttempts = if (msg.isStreaming) 30 else 8
        repeat(maxAttempts) {
            val found = SubagentInspector.readParentSubagents(executionMode, sessionId)
            parentSubagents = found
            val resolvedCount = msgInvokeBlocks.count { tc ->
                if (SubagentInspector.parseSubagentRef(tc) != null) true
                else {
                    val role = SubagentInspector.extractRoleFromInput(tc)
                    role.isNotBlank() && found.any { it.role.equals(role, ignoreCase = true) }
                }
            }
            if (resolvedCount >= msgInvokeBlocks.size) return@LaunchedEffect
            delay(1800L)
        }
    }

    val hasInlinePlanBlock = remember(msg.blocks) {
        msg.blocks.any { it is AssistantBlock.PlanBlock && it.items.isNotEmpty() }
    }
    val hasAnyActivitySegment = remember(segments) {
        segments.any { it is AssistantSegment.ActivityRun }
    }
    // Hoist steps checklist expansion state per (msg.id, planOrdinal) so streaming transitions
    // (thinking -> plan-only -> activity+plan -> final) never collapse a user-expanded checklist.
    val expandedPlanOrdinals = remember(msg.id) { mutableStateMapOf<Int, Boolean>() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val isThinkingTitle = msg.isStreaming && msg.blocks.isEmpty()
        if (isThinkingTitle) {
            if (fallbackPlanItems.isNotEmpty()) {
                val thinkingPlanExpanded = expandedPlanOrdinals[0] == true
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedEllipsisText(
                            text = trUi("正在思考...", "Thinking..."),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textSecondary,
                            animate = true
                        )
                        StepsProgressPill(
                            items = fallbackPlanItems,
                            expanded = thinkingPlanExpanded,
                            onClick = { expandedPlanOrdinals[0] = !thinkingPlanExpanded }
                        )
                    }
                    val activeStep = remember(fallbackPlanItems) {
                        fallbackPlanItems.firstOrNull { normalizePlanStatusUi(it.status) == "in_progress" }?.content.orEmpty()
                    }
                    val liveSub = remember(liveFocusText, activeStep) {
                        liveFocusText.trim().ifBlank { activeStep.trim() }
                    }
                    LiveFocusSubtitleLine(visible = liveSub.isNotBlank(), text = liveSub)
                    ExpandablePlanChecklistCard(visible = thinkingPlanExpanded, items = fallbackPlanItems)
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedEllipsisText(
                        text = trUi("正在思考...", "Thinking..."),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textSecondary,
                        animate = true
                    )
                    LiveFocusSubtitleLine(
                        visible = liveFocusText.isNotBlank(),
                        text = liveFocusText.trim()
                    )
                }
            }
        } else if (!hasInlinePlanBlock && !hasAnyActivitySegment && fallbackPlanItems.isNotEmpty()) {
            val fallbackPlanExpanded = expandedPlanOrdinals[0] == true
            StandaloneStepsBlock(
                items = fallbackPlanItems,
                expanded = fallbackPlanExpanded,
                onToggleExpanded = { expandedPlanOrdinals[0] = !fallbackPlanExpanded },
                isActivelyStreaming = msg.isStreaming,
                liveFocusText = if (msg.isStreaming) liveFocusText else ""
            )
        }

    val subagentImageMap = remember(msg.id) { mutableStateMapOf<String, List<GeneratedImageEntry>>() }
    val hiddenImagePathsFromSubagents = remember(subagentImageMap.values.toList()) {
        subagentImageMap.values.flatten().mapNotNull { it.imagePath }.toSet()
    }
    val hiddenImagePathsFromDirectTools = remember(msg.blocks) {
        val directTools = msg.blocks.filterIsInstance<AssistantBlock.ToolCallBlock>()
            .filter { isImageGenerationTool(it) }
        directTools.flatMap { tc ->
            buildList {
                if (tc.locationPath.isNotBlank() && classifyMediaPath(tc.locationPath).first) {
                    add(tc.locationPath.removePrefix("file://").trim())
                }
                Regex("""(?:file://)?(/[A-Za-z0-9._/\-\s\u4E00-\u9FFF]+?\.(?:png|jpe?g|webp))""", RegexOption.IGNORE_CASE)
                    .findAll(tc.output)
                    .forEach { add(it.groupValues[1].trim()) }
            }
        }.toSet()
    }
    val allDeckImagePaths = remember(hiddenImagePathsFromSubagents, hiddenImagePathsFromDirectTools) {
        hiddenImagePathsFromSubagents + hiddenImagePathsFromDirectTools
    }
    val allMergedSubagentEntries = remember(subagentImageMap.values.toList(), parentSubagents) {
        val orderedIds = parentSubagents.map { it.conversationId }
        val known = orderedIds.flatMap { subagentImageMap[it].orEmpty() }
        val extras = subagentImageMap.filterKeys { it !in orderedIds }.values.flatten()
        known + extras
    }
    val directImageGenBlocks = remember(msg.blocks) {
        msg.blocks.filterIsInstance<AssistantBlock.ToolCallBlock>().filter { isImageGenerationTool(it) }
    }
    val firstImageGenSegIdx = remember(segments, subagentImageMap.keys.toList(), directImageGenBlocks) {
        segments.indexOfFirst { seg ->
            seg is AssistantSegment.ActivityRun && seg.blocks.any { b ->
                b is AssistantBlock.ToolCallBlock && (
                    isImageGenerationTool(b) ||
                        (SubagentInspector.isInvokeSubagentTool(b) && (
                            b.input.contains("image-generator", ignoreCase = true) ||
                                SubagentInspector.parseSubagentRef(b)?.conversationId in subagentImageMap
                            ))
                    )
            }
        }
    }
    val lastTextSegIdx = remember(segments) {
        segments.indexOfLast { it is AssistantSegment.TextRun }
    }
    val hasCompletedDeckToAnchor = !msg.isStreaming &&
        firstImageGenSegIdx >= 0 &&
        lastTextSegIdx > firstImageGenSegIdx &&
        (allMergedSubagentEntries.any { it.imagePath != null || it.dataUri != null } || directImageGenBlocks.isNotEmpty())
    val interimTextIndices = remember(segments, hasCompletedDeckToAnchor, firstImageGenSegIdx, lastTextSegIdx) {
        if (!hasCompletedDeckToAnchor) emptyList()
        else ((firstImageGenSegIdx + 1) until lastTextSegIdx).filter { segments[it] is AssistantSegment.TextRun }
    }
    var showInterimTexts by remember(msg.id) { mutableStateOf(false) }

    QuoteableSelectionContainer(
        onQuote = onQuote,
        onSideAsk = onSideAsk?.let { cb -> { sel -> cb(sel, fullText) } }
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                segments.forEachIndexed { segIdx, segment ->
                    val isLastSegment = segIdx == segments.lastIndex
                    if (hasCompletedDeckToAnchor && segIdx == lastTextSegIdx) {
                        if (allMergedSubagentEntries.isNotEmpty()) {
                            NanoBananaEntriesDeckCard(
                                entries = allMergedSubagentEntries,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                        }
                        if (directImageGenBlocks.isNotEmpty()) {
                            NanoBananaImageDeckCard(
                                blocks = directImageGenBlocks,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                        }
                    }
                    if (hasCompletedDeckToAnchor && segIdx in interimTextIndices) {
                        if (segIdx == interimTextIndices.first()) {
                            DisableSelection {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(c.surfaceElevated)
                                            .border(0.6.dp, c.border.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                                            .clickable { showInterimTexts = !showInterimTexts }
                                            .padding(horizontal = 10.dp, vertical = 4.5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            text = trUi("过程播报 · ${interimTextIndices.size} 条", "Updates · ${interimTextIndices.size}"),
                                            fontSize = 11.5.sp,
                                            color = c.textMuted
                                        )
                                        Icon(
                                            imageVector = if (showInterimTexts) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = c.textMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    if (showInterimTexts) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(c.surfaceElevated.copy(alpha = 0.65f))
                                                .border(0.6.dp, c.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            interimTextIndices.forEach { iIdx ->
                                                val itSeg = segments[iIdx] as AssistantSegment.TextRun
                                                MarkdownText(
                                                    text = itSeg.text,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    hiddenImagePaths = allDeckImagePaths
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        return@forEachIndexed
                    }
                    when (segment) {
                        is AssistantSegment.TextRun -> {
                            val isLastTextSeg = segIdx == lastTextSegIdx
                            val isActiveRevealTail = isLastSegment && (msg.isStreaming || isLiveStreamingVoice)
                            MarkdownText(
                                text = segment.text,
                                modifier = Modifier.fillMaxWidth(),
                                hiddenImagePaths = allDeckImagePaths,
                                isStreamingReveal = isActiveRevealTail,
                                revealPace = if (isLiveStreamingVoice) StreamingRevealPace.LIVE_VOICE else StreamingRevealPace.NORMAL,
                                revealKey = if (isLastTextSeg) "${msg.id}_$segIdx" else Unit
                            )
                        }
                        is AssistantSegment.ActivityRun -> {
                            val planOrdinal = remember(segments, segIdx) {
                                segments.take(segIdx).count { s ->
                                    s is AssistantSegment.ActivityRun &&
                                        s.blocks.any { it is AssistantBlock.PlanBlock && it.items.isNotEmpty() }
                                }
                            }
                            val segPlanItems = remember(segment.blocks) {
                                segment.blocks.filterIsInstance<AssistantBlock.PlanBlock>()
                                    .lastOrNull { it.items.isNotEmpty() }?.items.orEmpty()
                            }
                            val useFallbackPlan = segPlanItems.isEmpty() &&
                                !hasInlinePlanBlock &&
                                isLastSegment &&
                                fallbackPlanItems.isNotEmpty()
                            val effectivePlanItems = if (segPlanItems.isNotEmpty()) segPlanItems else if (useFallbackPlan) fallbackPlanItems else emptyList()
                            val nonPlanBlocks = remember(segment.blocks) {
                                segment.blocks.filterNot { it is AssistantBlock.PlanBlock }
                            }
                            val singleBlock = nonPlanBlocks.singleOrNull()
                            val isActiveRun = msg.isStreaming && isLastSegment
                            val segFocusText = if (isActiveRun) liveFocusText else ""
                            if (singleBlock is AssistantBlock.ThoughtBlock && effectivePlanItems.isEmpty()) {
                                val shownThought = if (!msg.isStreaming && singleBlock.durationMs == 0L && activitySegmentCount == 1 && msg.durationMs > 0L) {
                                    singleBlock.copy(durationMs = msg.durationMs)
                                } else singleBlock
                                StandaloneThoughtCard(
                                    block = shownThought,
                                    isActivelyStreaming = isActiveRun && singleBlock.durationMs == 0L,
                                    autoExpandWhileRunning = autoExpandThinking
                                )
                                LiveFocusSubtitleLine(
                                    visible = isActiveRun && segFocusText.isNotBlank(),
                                    text = segFocusText.trim()
                                )
                            } else if (nonPlanBlocks.isEmpty() && effectivePlanItems.isNotEmpty()) {
                                val segPlanExpanded = expandedPlanOrdinals[planOrdinal] == true
                                StandaloneStepsBlock(
                                    items = effectivePlanItems,
                                    expanded = segPlanExpanded,
                                    onToggleExpanded = { expandedPlanOrdinals[planOrdinal] = !segPlanExpanded },
                                    isActivelyStreaming = isActiveRun,
                                    liveFocusText = segFocusText
                                )
                            } else {
                                val allowFallback = timelineSegIndices.size == 1 || segIdx == lastTimelineSegIdx
                                val (segStartedAtMs, segDurationMs) = computeActivityTiming(
                                    blocks = nonPlanBlocks,
                                    allowFallback = allowFallback,
                                    fallbackStartedAtMs = msg.startedAtMs,
                                    fallbackDurationMs = msg.durationMs
                                )
                                val segPlanExpanded = expandedPlanOrdinals[planOrdinal] == true
                                ActivityTimelineGroup(
                                    blocks = nonPlanBlocks,
                                    isActivelyStreaming = isActiveRun,
                                    startedAtMs = segStartedAtMs,
                                    totalDurationMs = segDurationMs,
                                    defaultExpanded = defaultExpandTimeline,
                                    autoExpandWhileRunning = autoExpandThinking,
                                    planItems = effectivePlanItems,
                                    planExpanded = segPlanExpanded,
                                    onTogglePlanExpanded = { expandedPlanOrdinals[planOrdinal] = !segPlanExpanded },
                                    liveFocusText = segFocusText
                                )
                                val segSubagents = remember(segment.blocks, parentSubagents) {
                                    val claimedIds = mutableSetOf<String>()
                                    val out = mutableListOf<SubagentRef>()
                                    segment.blocks.filterIsInstance<AssistantBlock.ToolCallBlock>()
                                        .filter { SubagentInspector.isInvokeSubagentTool(it) }
                                        .forEach { tc ->
                                            val direct = SubagentInspector.parseSubagentRef(tc)
                                            if (direct != null) {
                                                if (claimedIds.add(direct.conversationId)) out += direct
                                            } else if (parentSubagents.isNotEmpty()) {
                                                val tcRole = SubagentInspector.extractRoleFromInput(tc)
                                                val tcPrompt = SubagentInspector.extractPromptPrefix(tc)
                                                val matched = parentSubagents.firstOrNull { ref ->
                                                    ref.conversationId !in claimedIds &&
                                                        tcRole.isNotBlank() &&
                                                        ref.role.equals(tcRole, ignoreCase = true)
                                                } ?: parentSubagents.firstOrNull { ref ->
                                                    ref.conversationId !in claimedIds &&
                                                        tcPrompt.length >= 10 &&
                                                        ref.prompt.startsWith(tcPrompt)
                                                }
                                                if (matched != null && claimedIds.add(matched.conversationId)) {
                                                    out += matched
                                                }
                                            }
                                        }
                                    out
                                }
                                if (segSubagents.isNotEmpty()) {
                                    SubagentGroupCard(
                                        refs = segSubagents,
                                        mode = executionMode,
                                        onInspect = { ref -> onInspectSubagent?.invoke(ref) },
                                        onImageGenEntriesChanged = { convId, items ->
                                            if (items.isEmpty()) subagentImageMap.remove(convId)
                                            else subagentImageMap[convId] = items
                                        },
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                                if (!hasCompletedDeckToAnchor) {
                                    val segSubagentImgEntries = remember(segSubagents, subagentImageMap.values.toList()) {
                                        segSubagents.flatMap { subagentImageMap[it.conversationId].orEmpty() }
                                    }
                                    if (segSubagentImgEntries.isNotEmpty()) {
                                        NanoBananaEntriesDeckCard(
                                            entries = segSubagentImgEntries,
                                            modifier = Modifier.padding(top = 6.dp)
                                        )
                                    }
                                    val segImageGens = remember(segment.blocks) {
                                        segment.blocks.filterIsInstance<AssistantBlock.ToolCallBlock>()
                                            .filter { isImageGenerationTool(it) }
                                    }
                                    if (segImageGens.isNotEmpty()) {
                                        NanoBananaImageDeckCard(
                                            blocks = segImageGens,
                                            modifier = Modifier.padding(top = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showActionRow && !msg.isStreaming && fullText.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MessageMiniAction(
                    icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    label = if (copied) trUi("已复制", "Copied") else trUi("复制", "Copy"),
                    tint = if (copied) c.green else c.textMuted,
                    onClick = {
                        copyTextToClipboard(context, fullText)
                        copied = true
                    }
                )
            }
        }
    }
}

@Composable
private fun StandaloneThoughtCard(
    block: AssistantBlock.ThoughtBlock,
    isActivelyStreaming: Boolean,
    autoExpandWhileRunning: Boolean = false
) {
    val c = agyColors()
    var userToggled by remember(block.startedAtMs) { mutableStateOf(false) }
    var expanded by remember(block.startedAtMs) {
        mutableStateOf(isActivelyStreaming && autoExpandWhileRunning)
    }
    LaunchedEffect(isActivelyStreaming, autoExpandWhileRunning) {
        if (!userToggled) {
            expanded = isActivelyStreaming && autoExpandWhileRunning
        }
    }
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
            if (dur.isNotEmpty()) trUi("思考中 · $dur…", "Thinking · $dur…") else trUi("正在思考…", "Thinking…")
        }
        block.durationMs >= 1000L -> {
            val dur = formatActivityDuration(block.durationMs)
            trUi("已思考 $dur", "Thought for $dur")
        }
        else -> trUi("思考过程", "Thoughts")
    }
    val preview = remember(block.text) { thoughtPreviewLine(block.text) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.surfaceElevated.copy(alpha = if (c.isDark) 0.78f else 0.90f))
            .border(0.6.dp, c.border.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = block.text.isNotBlank()) {
                    userToggled = true
                    expanded = !expanded
                }
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (isActivelyStreaming) c.accent else c.textMuted,
                modifier = Modifier.size(13.5.dp)
            )
            AnimatedEllipsisText(
                text = label,
                fontSize = 12.5.sp,
                color = c.textSecondary,
                fontWeight = FontWeight.Medium,
                animate = isActivelyStreaming
            )
            if (!expanded && preview.isNotEmpty()) {
                Text(
                    text = "· $preview",
                    fontSize = 12.sp,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (block.text.isNotBlank()) {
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
        }
        AnimatedVisibility(
            visible = expanded && block.text.isNotBlank(),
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
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.5f))
                SmoothPlainText(
                    text = block.text.trim(),
                    style = TextStyle(
                        fontSize = 13.sp,
                        lineHeight = 20.5.sp,
                        color = c.textSecondary
                    ),
                    revealKey = "thought_standalone_${block.startedAtMs}",
                    isActivelyStreaming = isActivelyStreaming,
                    pace = StreamingRevealPace.NORMAL,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun InlineThoughtNoteRow(
    block: AssistantBlock.ThoughtBlock,
    isActivelyStreaming: Boolean,
    autoExpandWhileRunning: Boolean = false
) {
    val c = agyColors()
    var userToggled by remember(block.startedAtMs) { mutableStateOf(false) }
    var expanded by remember(block.startedAtMs) {
        mutableStateOf(isActivelyStreaming && autoExpandWhileRunning)
    }
    LaunchedEffect(isActivelyStreaming, autoExpandWhileRunning) {
        if (!userToggled) {
            expanded = isActivelyStreaming && autoExpandWhileRunning
        }
    }
    val preview = remember(block.text) { thoughtPreviewLine(block.text) }
    val dur = formatActivityDuration(block.durationMs)
    val headline = when {
        preview.isNotEmpty() -> preview
        isActivelyStreaming -> trUi("正在思考…", "Thinking…")
        dur.isNotEmpty() -> trUi("思考了 $dur", "Thought $dur")
        else -> trUi("思考", "Thought")
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = block.text.isNotBlank()) {
                    userToggled = true
                    expanded = !expanded
                }
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (isActivelyStreaming) c.accent else c.textMuted.copy(alpha = 0.72f),
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = headline,
                fontSize = 12.sp,
                fontStyle = if (preview.isNotEmpty()) FontStyle.Italic else FontStyle.Normal,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (dur.isNotEmpty() && preview.isNotEmpty()) {
                Text(
                    text = dur,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = c.textMuted.copy(alpha = 0.7f)
                )
            }
            if (block.text.isNotBlank()) {
                val chevronRot by animateFloatAsState(
                    targetValue = if (expanded) 90f else 0f,
                    animationSpec = AgyMotion.AppleChevronSpring,
                    label = "inlineThoughtChevronRot"
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = c.textMuted.copy(alpha = 0.65f),
                    modifier = Modifier
                        .size(13.dp)
                        .graphicsLayer { rotationZ = chevronRot }
                )
            }
        }
        AnimatedVisibility(
            visible = expanded && block.text.isNotBlank(),
            enter = expandVertically(
                animationSpec = AgyMotion.AppleExpandSizeSpring,
                expandFrom = Alignment.Top,
                clip = true
            ) + fadeIn(tween(140)),
            exit = shrinkVertically(
                animationSpec = AgyMotion.AppleExpandSizeSpring,
                shrinkTowards = Alignment.Top,
                clip = true
            ) + fadeOut(tween(100))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 11.dp, end = 6.dp, top = 2.dp, bottom = 6.dp)
                    .height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .background(c.borderStrong.copy(alpha = 0.65f))
                )
                Spacer(Modifier.width(9.dp))
                SmoothPlainText(
                    text = block.text.trim(),
                    style = TextStyle(
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = c.textSecondary
                    ),
                    revealKey = "thought_inline_${block.startedAtMs}",
                    isActivelyStreaming = isActivelyStreaming,
                    pace = StreamingRevealPace.NORMAL,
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
    defaultExpanded: Boolean = false,
    autoExpandWhileRunning: Boolean = defaultExpanded,
    planItems: List<PlanItem> = emptyList(),
    planExpanded: Boolean = false,
    onTogglePlanExpanded: () -> Unit = {},
    liveFocusText: String = ""
) {
    val c = agyColors()
    var userToggled by remember(startedAtMs) { mutableStateOf(false) }
    var expanded by remember(startedAtMs) {
        mutableStateOf(if (isActivelyStreaming) autoExpandWhileRunning else defaultExpanded)
    }
    LaunchedEffect(isActivelyStreaming, autoExpandWhileRunning, defaultExpanded) {
        if (!userToggled) {
            expanded = if (isActivelyStreaming) autoExpandWhileRunning else defaultExpanded
        }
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

    val isEn = isAppEn()
    val toolBlocks = remember(blocks) { blocks.filterIsInstance<AssistantBlock.ToolCallBlock>() }
    val presentations = remember(toolBlocks, isEn) { toolBlocks.map { presentToolCall(it) } }
    val failCount = remember(presentations) { presentations.count { it.isFailed } }
    val durText = formatActivityDuration(if (isActivelyStreaming) liveElapsedMs else totalDurationMs)
    val summaryText = remember(presentations, isActivelyStreaming, durText, isEn) {
        buildActivitySummary(presentations, isActivelyStreaming, durText)
    }

    // Filter out completely empty non-streaming thought blocks and PlanBlocks (extracted to top pill)
    val visibleBlocks = remember(blocks, isActivelyStreaming) {
        blocks.filterIndexed { idx, b ->
            when (b) {
                is AssistantBlock.ThoughtBlock -> {
                    val isLastRunning = isActivelyStreaming && idx == blocks.lastIndex && b.durationMs == 0L
                    b.text.isNotBlank() || isLastRunning
                }
                is AssistantBlock.TextBlock, is AssistantBlock.PlanBlock -> false
                else -> true
            }
        }
    }
    val presByToolId = remember(toolBlocks, presentations) {
        toolBlocks.zip(presentations).associate { (tc, pr) -> tc.toolCallId to pr }
    }
    val activeStepTitle = remember(planItems) {
        planItems.firstOrNull { normalizePlanStatusUi(it.status) == "in_progress" }?.content.orEmpty()
    }
    val liveSubtitle = remember(liveFocusText, activeStepTitle) {
        liveFocusText.trim().ifBlank { activeStepTitle.trim() }
    }

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        // Horizontal header row: [activity summary pill] [○ X / Y 步]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(11.dp))
                    .background(c.surfaceElevated.copy(alpha = if (c.isDark) 0.80f else 0.90f))
                    .border(
                        width = 0.6.dp,
                        color = if (failCount > 0) c.red.copy(alpha = 0.45f) else c.border.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(11.dp)
                    )
                    .clickable {
                        userToggled = true
                        expanded = !expanded
                    }
                    .padding(horizontal = 10.dp, vertical = 6.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                when {
                    isActivelyStreaming -> TriDotOrbitLoader(
                        modifier = Modifier.size(14.dp),
                        color = c.accent
                    )
                    failCount > 0 -> Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = c.red,
                        modifier = Modifier.size(14.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = c.green.copy(alpha = 0.9f),
                        modifier = Modifier.size(14.dp)
                    )
                }
                AnimatedEllipsisText(
                    text = summaryText,
                    fontSize = 12.5.sp,
                    color = c.textSecondary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    animate = isActivelyStreaming,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (failCount > 0 && !isActivelyStreaming) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.redBg.copy(alpha = 0.85f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = trUi("$failCount 失败", "$failCount failed"),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.red
                        )
                    }
                }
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

            if (planItems.isNotEmpty()) {
                StepsProgressPill(
                    items = planItems,
                    expanded = planExpanded,
                    onClick = onTogglePlanExpanded
                )
            }
        }

        // Live focus / active step muted subtitle while actively streaming
        LiveFocusSubtitleLine(
            visible = isActivelyStreaming && liveSubtitle.isNotBlank(),
            text = liveSubtitle
        )

        // Expandable Steps Checklist Card (default collapsed, userToggled preserved)
        if (planItems.isNotEmpty()) {
            ExpandablePlanChecklistCard(
                visible = planExpanded,
                items = planItems
            )
        }

        // Expanded timeline card (translucent backdrop shields steps from particles)
        AnimatedVisibility(
            visible = expanded && visibleBlocks.isNotEmpty(),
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.surface.copy(alpha = if (c.isDark) 0.86f else 0.94f))
                    .border(0.6.dp, c.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                visibleBlocks.forEachIndexed { bIdx, block ->
                    val isLastInRun = isActivelyStreaming && bIdx == visibleBlocks.lastIndex
                    if (bIdx > 0 && block is AssistantBlock.ToolCallBlock && visibleBlocks[bIdx - 1] is AssistantBlock.ToolCallBlock) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = c.border.copy(alpha = 0.30f),
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                    when (block) {
                        is AssistantBlock.ThoughtBlock -> InlineThoughtNoteRow(
                            block = block,
                            isActivelyStreaming = isLastInRun && block.durationMs == 0L,
                            autoExpandWhileRunning = autoExpandWhileRunning
                        )
                        is AssistantBlock.ToolCallBlock -> {
                            val pr = presByToolId[block.toolCallId] ?: presentToolCall(block)
                            ToolStepRow(tc = block, pres = pr)
                        }
                        is AssistantBlock.PlanBlock, is AssistantBlock.TextBlock -> Unit
                    }
                }
            }
        }
    }
}

@Composable
fun TriDotOrbitLoader(
    modifier: Modifier = Modifier.size(14.dp),
    color: Color = agyColors().accent
) {
    val transition = rememberInfiniteTransition(label = "triDotOrbit")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "triDotPhase"
    )
    Canvas(modifier = modifier) {
        val minDim = minOf(size.width, size.height)
        val cx = size.width / 2f
        val cy = size.height / 2f
        // Two gather-expand breathing cycles per full 360° orbit (matches reference animation rhythm)
        val wave = ((cos(phase * 4.0 * PI) + 1.0) * 0.5).toFloat()
        val eased = wave * wave
        val orbitR = minDim * (0.09f + 0.25f * eased)
        val dotR = minDim * (0.125f + 0.025f * eased)
        val baseAngle = phase * 2.0 * PI - PI / 2.0
        for (i in 0 until 3) {
            val theta = baseAngle + i * (2.0 * PI / 3.0)
            val dx = (cx + cos(theta) * orbitR).toFloat()
            val dy = (cy + sin(theta) * orbitR).toFloat()
            drawCircle(
                color = color.copy(alpha = 0.72f + 0.28f * (1f - i * 0.16f)),
                radius = dotR,
                center = Offset(dx, dy)
            )
        }
    }
}

@Composable
fun LiveVoiceMiniBars(
    modifier: Modifier = Modifier.size(width = 14.dp, height = 12.dp),
    color: Color = agyColors().accent,
    barCount: Int = 4
) {
    val count = barCount.coerceIn(3, 4)
    val transition = rememberInfiniteTransition(label = "liveVoiceMiniBars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "liveVoiceMiniPhase"
    )
    val weights = remember(count) {
        if (count == 3) floatArrayOf(0.76f, 1.0f, 0.78f) else floatArrayOf(0.70f, 1.0f, 0.90f, 0.66f)
    }
    val primaryOffsets = remember(count) {
        if (count == 3) doubleArrayOf(0.0, 0.75 * PI, 1.45 * PI)
        else doubleArrayOf(0.0, 0.72 * PI, 1.38 * PI, 0.35 * PI)
    }
    val harmonicOffsets = remember(count) {
        if (count == 3) doubleArrayOf(0.4, 1.8, 0.9)
        else doubleArrayOf(0.3, 1.7, 0.8, 2.4)
    }
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val barW = size.width / (count * 2f - 1f)
        val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
        val centerY = size.height * 0.5f
        val minH = maxOf(barW, size.height * 0.28f).coerceAtMost(size.height)
        val theta = phase * 2.0 * PI
        for (i in 0 until count) {
            val raw = (0.5 + 0.38 * sin(theta + primaryOffsets[i]) + 0.12 * sin(2.0 * theta + harmonicOffsets[i]))
                .toFloat()
                .coerceIn(0f, 1f)
            val eased = raw * raw * (3f - 2f * raw)
            val maxH = (size.height * weights[i]).coerceAtLeast(minH)
            val barH = minH + (maxH - minH) * eased
            val x = i * barW * 2f
            drawRoundRect(
                color = color.copy(alpha = 0.72f + 0.28f * eased),
                topLeft = Offset(x, centerY - barH * 0.5f),
                size = Size(barW, barH),
                cornerRadius = radius
            )
        }
    }
}

@Composable
fun SessionStatusIndicator(
    isLiveVoice: Boolean,
    isRunning: Boolean,
    isUnreadCompleted: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val c = agyColors()
    when {
        isLiveVoice -> LiveVoiceMiniBars(
            modifier = modifier.size(
                width = if (compact) 12.dp else 14.dp,
                height = if (compact) 10.dp else 12.dp
            ),
            color = c.accent
        )
        isRunning -> TriDotOrbitLoader(
            modifier = modifier.size(if (compact) 10.dp else 11.dp),
            color = c.accent
        )
        isUnreadCompleted -> Box(
            modifier = modifier
                .size(if (compact) 5.dp else 6.dp)
                .clip(CircleShape)
                .background(c.green)
        )
    }
}

private fun formatCompactDuration(durationMs: Long): String {
    if (durationMs < 1000L) return ""
    val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
    if (totalSec < 60L) return "${totalSec}s"
    val mins = totalSec / 60L
    val remSec = totalSec % 60L
    return String.format(java.util.Locale.US, "%d:%02d", mins, remSec)
}

@Composable
private fun SubagentGroupCard(
    refs: List<SubagentRef>,
    mode: ExecutionMode,
    onInspect: (SubagentRef) -> Unit,
    onImageGenEntriesChanged: ((String, List<GeneratedImageEntry>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(c.surfaceElevated)
            .border(0.6.dp, c.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
    ) {
        refs.forEachIndexed { idx, ref ->
            if (idx > 0) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = c.border.copy(alpha = 0.45f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
            SubagentCompactRow(
                ref = ref,
                mode = mode,
                onImageGenEntriesChanged = onImageGenEntriesChanged,
                onClick = { onInspect(ref) }
            )
        }
    }
}

private fun subagentItemsToDeckEntries(items: List<com.antigravity.mobile.core.SubagentImageGenItem>): List<GeneratedImageEntry> {
    val out = mutableListOf<GeneratedImageEntry>()
    items.forEach { item ->
        if (item.imagePaths.isEmpty()) {
            out += GeneratedImageEntry(
                key = item.key,
                prompt = item.prompt,
                isRunning = item.isRunning,
                isError = item.isError,
                imagePath = null,
                dataUri = null
            )
        } else {
            item.imagePaths.forEachIndexed { idx, p ->
                out += GeneratedImageEntry(
                    key = "${item.key}_p$idx:$p",
                    prompt = item.prompt,
                    isRunning = false,
                    isError = false,
                    imagePath = p,
                    dataUri = null
                )
            }
        }
    }
    return out
}

@Composable
private fun SubagentCompactRow(
    ref: SubagentRef,
    mode: ExecutionMode,
    onImageGenEntriesChanged: ((String, List<GeneratedImageEntry>) -> Unit)? = null,
    onClick: () -> Unit
) {
    val c = agyColors()
    var snap by remember(ref.conversationId, mode) { mutableStateOf<SubagentSnapshot?>(null) }
    val isImgGenType = ref.typeName.contains("image-generator", ignoreCase = true) ||
        ref.typeName.contains("image_gen", ignoreCase = true)

    LaunchedEffect(ref.conversationId, mode) {
        while (true) {
            val next = SubagentInspector.readSnapshot(mode, ref)
            snap = next
            if (onImageGenEntriesChanged != null) {
                onImageGenEntriesChanged(ref.conversationId, subagentItemsToDeckEntries(next.imageGenItems))
            }
            if (next.isCompleted || next.isKilled) break
            delay(if (isImgGenType || next.imageGenItems.isNotEmpty()) 1200L else 2500L)
        }
    }

    val cur = snap
    val isDone = cur?.isCompleted == true
    val isKilled = cur?.isKilled == true
    val isStopped = isDone || isKilled
    val durCompact = formatCompactDuration(cur?.durationMs ?: 0L)
    val isEn = isAppEn()
    val statText = buildString {
        val sc = cur?.stepCount ?: 0
        if (sc > 0) append(if (isEn) "$sc ${if (sc == 1) "step" else "steps"}" else "${sc}步")
        if (durCompact.isNotEmpty()) {
            if (isNotEmpty()) append("·")
            append(durCompact)
        }
        when {
            isKilled -> {
                if (isNotEmpty()) append(" · ")
                val isErr = cur?.latestSummary == "运行出错" || cur?.latestSummary == "Error"
                append(if (isErr) (if (isEn) "Failed" else "运行出错") else (if (isEn) "Killed" else "已 kill"))
            }
            isEmpty() -> append(if (isDone) (if (isEn) "Done" else "完成") else (if (isEn) "Running" else "运行中"))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when {
                isDone -> Icon(
                    imageVector = Icons.Rounded.CheckCircleOutline,
                    contentDescription = null,
                    tint = c.green.copy(alpha = 0.9f),
                    modifier = Modifier.size(13.5.dp)
                )
                isKilled -> Icon(
                    imageVector = Icons.Rounded.HighlightOff,
                    contentDescription = null,
                    tint = c.red.copy(alpha = 0.88f),
                    modifier = Modifier.size(13.5.dp)
                )
                else -> TriDotOrbitLoader(
                    modifier = Modifier.size(13.5.dp),
                    color = c.accent
                )
            }
            Text(
                text = ref.role,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = statText,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                color = when {
                    isKilled -> c.red.copy(alpha = 0.85f)
                    isDone -> c.textMuted
                    else -> c.accent
                },
                maxLines = 1
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = trUi("查看对话", "View conversation"),
                tint = c.textMuted.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
        }
        if (!isStopped && cur != null && cur.latestSummary.isNotBlank()) {
            Text(
                text = cur.latestSummary,
                fontSize = 10.5.sp,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.5.dp, end = 16.dp)
            )
        }
    }
}

@Composable
private fun SubagentLiveCard(
    ref: SubagentRef,
    mode: ExecutionMode,
    onClick: () -> Unit
) {
    SubagentGroupCard(
        refs = listOf(ref),
        mode = mode,
        onInspect = { onClick() }
    )
}

@Composable
fun SubagentConversationSheet(
    ref: SubagentRef,
    executionMode: ExecutionMode,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val maxHeightDp = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    val refStack = remember(ref.conversationId) { mutableStateListOf(ref) }
    val activeRef = refStack.last()
    BackHandler(enabled = refStack.size > 1) {
        refStack.removeAt(refStack.lastIndex)
    }

    var snap by remember(activeRef.conversationId, executionMode) { mutableStateOf<SubagentSnapshot?>(null) }
    var manualTick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(activeRef.conversationId, executionMode, manualTick) {
        while (true) {
            val next = SubagentInspector.readSnapshot(executionMode, activeRef)
            snap = next
            if (next.isCompleted || next.isKilled) break
            delay(2000L)
        }
    }

    val cur = snap
    LaunchedEffect(cur?.steps?.size, activeRef.conversationId) {
        val count = cur?.steps?.size ?: 0
        if (count > 0 && cur?.isCompleted == false && !cur.isKilled && !listState.isScrollInProgress) {
            listState.scrollToItem(count - 1)
        }
    }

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
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (refStack.size > 1) {
                        IconButton(
                            onClick = { refStack.removeAt(refStack.lastIndex) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = trUi("返回上一层", "Back"),
                                tint = c.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = activeRef.role,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (activeRef.typeName.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.surfaceElevated)
                                        .padding(horizontal = 7.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = activeRef.typeName,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = c.textSecondary
                                    )
                                }
                            }
                        }
                        val depthPrefix = if (refStack.size > 1) trUi("第 ${refStack.size} 层 · ", "Level ${refStack.size} · ") else ""
                        val statusLine = when {
                            cur == null -> trUi("${depthPrefix}读取中…", "${depthPrefix}Loading…")
                            cur.isKilled -> {
                                val kLabel = if (cur.latestSummary == "运行出错" || cur.latestSummary == "Error") trUi("运行出错", "Failed") else trUi("已 kill", "Killed")
                                val durPart = formatActivityDuration(cur.durationMs).takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                                val stepsEn = "${cur.stepCount} ${if (cur.stepCount == 1) "step" else "steps"}"
                                trUi(
                                    "${depthPrefix}$kLabel · ${cur.stepCount} 步$durPart",
                                    "${depthPrefix}$kLabel · $stepsEn$durPart"
                                )
                            }
                            cur.isCompleted -> {
                                val durPart = formatActivityDuration(cur.durationMs).takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                                val stepsEn = "${cur.stepCount} ${if (cur.stepCount == 1) "step" else "steps"}"
                                trUi(
                                    "${depthPrefix}已完成 · ${cur.stepCount} 步$durPart",
                                    "${depthPrefix}Completed · $stepsEn$durPart"
                                )
                            }
                            else -> {
                                val durPart = formatActivityDuration(cur.durationMs).takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                                val stepsEn = "${cur.stepCount} ${if (cur.stepCount == 1) "step" else "steps"}"
                                trUi(
                                    "${depthPrefix}运行中（自动刷新）· ${cur.stepCount} 步$durPart",
                                    "${depthPrefix}Running (auto-refresh) · $stepsEn$durPart"
                                )
                            }
                        }
                        Text(
                            text = statusLine,
                            fontSize = 11.5.sp,
                            color = when {
                                cur?.isKilled == true -> c.red
                                cur?.isCompleted == true -> c.green
                                else -> c.accent
                            }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { manualTick++ }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = trUi("刷新", "Refresh"), tint = c.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = trUi("关闭", "Close"), tint = c.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = c.border)

            when {
                cur == null -> {
                    Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        TriDotOrbitLoader(modifier = Modifier.size(26.dp), color = c.accent)
                    }
                }
                cur.steps.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        Text(cur.error ?: trUi("子智能体正在初始化…", "Initializing subagent…"), fontSize = 13.sp, color = c.textMuted)
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        val sheetDeckEntries = subagentItemsToDeckEntries(cur.imageGenItems)
                        if (sheetDeckEntries.isNotEmpty()) {
                            item(key = "__subagent_image_deck__") {
                                NanoBananaEntriesDeckCard(
                                    entries = sheetDeckEntries,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
                                )
                            }
                        }
                        items(cur.steps, key = { it.id }) { step ->
                            var expanded by remember(step.id) { mutableStateOf(false) }
                            when (step.kind) {
                                SubagentStepKind.TASK -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(c.surfaceElevated)
                                            .clickable { expanded = !expanded }
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(trUi("任务指令", "Task prompt"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
                                        Text(
                                            text = step.detail,
                                            fontSize = 12.5.sp,
                                            lineHeight = 18.sp,
                                            color = c.textPrimary,
                                            maxLines = if (expanded) Int.MAX_VALUE else 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                SubagentStepKind.THINKING -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(c.surfaceElevated.copy(alpha = 0.65f))
                                            .clickable { expanded = !expanded }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(12.dp))
                                            Text(
                                                text = step.title,
                                                fontSize = 11.5.sp,
                                                fontStyle = FontStyle.Italic,
                                                color = c.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (expanded && step.detail.isNotBlank()) {
                                            Text(step.detail, fontSize = 11.5.sp, lineHeight = 17.sp, color = c.textMuted)
                                        }
                                    }
                                }
                                SubagentStepKind.TOOL -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(c.surfaceElevated)
                                            .clickable(enabled = step.detail.isNotBlank()) { expanded = !expanded }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.Build, contentDescription = null, tint = c.accent, modifier = Modifier.size(12.dp))
                                            Text(step.title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                                        }
                                        if (step.detail.isNotBlank()) {
                                            Text(
                                                text = step.detail,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = c.textMuted,
                                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                SubagentStepKind.RESULT -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { expanded = !expanded }
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = step.detail,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = c.textMuted.copy(alpha = 0.85f),
                                            maxLines = if (expanded) Int.MAX_VALUE else 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                SubagentStepKind.REPLY -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(c.surfaceElevated)
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(trUi("子智能体汇报", "Subagent report"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
                                        MarkdownText(text = step.detail, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                                SubagentStepKind.STATUS -> {
                                    val nested = step.nestedSubagent
                                    if (nested != null) {
                                        SubagentLiveCard(
                                            ref = nested,
                                            mode = executionMode,
                                            onClick = { refStack.add(nested) }
                                        )
                                    } else {
                                        val tint = if (step.isError) c.red else c.green
                                        val icon = if (step.isError) Icons.Rounded.HighlightOff else Icons.Rounded.CheckCircleOutline
                                        Column(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                val localizedStatusTitle = when (step.title) {
                                                    "已 kill" -> trUi("已 kill", "Killed")
                                                    "运行出错" -> trUi("运行出错", "Failed")
                                                    "已完成" -> trUi("已完成", "Completed")
                                                    else -> step.title
                                                }
                                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                                                Text(localizedStatusTitle, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = tint)
                                            }
                                            if (step.isError && step.detail.isNotBlank()) {
                                                Text(
                                                    text = step.detail,
                                                    fontSize = 10.5.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = c.textMuted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(start = 20.dp)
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
private fun MiniCopyChip(textToCopy: String, label: String = trUi("复制", "Copy")) {
    val c = agyColors()
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (copied) c.greenBg.copy(alpha = 0.8f) else c.surfaceSubtle.copy(alpha = 0.8f))
            .clickable {
                copyTextToClipboard(context, textToCopy)
                copied = true
            }
            .padding(horizontal = 7.dp, vertical = 2.5.dp)
    ) {
        Icon(
            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
            contentDescription = label,
            tint = if (copied) c.green else c.textMuted,
            modifier = Modifier.size(11.dp)
        )
        Text(
            text = if (copied) trUi("已复制", "Copied") else label,
            fontSize = 10.sp,
            color = if (copied) c.green else c.textMuted
        )
    }
}

@Composable
private fun ToolStepRow(
    tc: AssistantBlock.ToolCallBlock,
    pres: ToolPresentation
) {
    val c = agyColors()
    var expanded by remember { mutableStateOf(false) }
    val hasDetails = pres.commandText.isNotBlank() ||
        tc.input.isNotBlank() ||
        tc.diffPath.isNotBlank() ||
        tc.output.isNotBlank()

    val isCanceled = tc.status.equals("canceled", ignoreCase = true) || tc.status.equals("cancelled", ignoreCase = true)
    val iconTint = when {
        pres.isFailed -> c.red
        pres.isRunning -> c.accent
        pres.category == ToolCategory.EDIT -> c.accent
        pres.category == ToolCategory.USER_INPUT && !isCanceled -> c.accent
        pres.category == ToolCategory.DELETE -> c.red.copy(alpha = 0.85f)
        else -> c.textMuted
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(
                    if (expanded) c.surfaceSubtle.copy(alpha = if (c.isDark) 0.45f else 0.55f) else Color.Transparent
                )
                .clickable(enabled = hasDetails) { expanded = !expanded }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (pres.isRunning) {
                TriDotOrbitLoader(
                    modifier = Modifier.size(13.5.dp),
                    color = c.accent
                )
            } else {
                Icon(
                    imageVector = if (pres.isFailed) Icons.Rounded.ErrorOutline else toolCategoryIcon(pres.category),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(14.dp)
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (pres.verb.isNotEmpty()) {
                    Text(
                        text = pres.verb,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (pres.isFailed) c.red else c.textSecondary,
                        maxLines = 1
                    )
                }
                Text(
                    text = pres.target,
                    fontSize = 12.5.sp,
                    fontFamily = if (pres.useMonoTarget && (
                        pres.category == ToolCategory.READ ||
                        pres.category == ToolCategory.EDIT ||
                        pres.category == ToolCategory.DELETE ||
                        pres.category == ToolCategory.COMMAND ||
                        pres.category == ToolCategory.LIST
                    )) FontFamily.Monospace else FontFamily.Default,
                    color = if (pres.isFailed) c.red else c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (pres.secondary.isNotEmpty()) {
                    Text(
                        text = pres.secondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp)
                    )
                }
            }

            if (pres.addedLines > 0 || pres.removedLines > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pres.addedLines > 0) {
                        Text(
                            text = "+${pres.addedLines}",
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = c.green
                        )
                    }
                    if (pres.removedLines > 0) {
                        Text(
                            text = "-${pres.removedLines}",
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = c.red
                        )
                    }
                }
            }

            if (hasDetails) {
                val chevronRot by animateFloatAsState(
                    targetValue = if (expanded) 90f else 0f,
                    animationSpec = AgyMotion.AppleChevronSpring,
                    label = "toolChevronRot"
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = c.textMuted.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = chevronRot }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded && hasDetails,
            enter = expandVertically(
                animationSpec = AgyMotion.AppleExpandSizeSpring,
                expandFrom = Alignment.Top,
                clip = true
            ) + fadeIn(tween(140)),
            exit = shrinkVertically(
                animationSpec = AgyMotion.AppleExpandSizeSpring,
                shrinkTowards = Alignment.Top,
                clip = true
            ) + fadeOut(tween(100))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.codeBg.copy(alpha = if (c.isDark) 0.94f else 0.98f))
                    .border(0.6.dp, c.border.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            ) {
                if (pres.category == ToolCategory.USER_INPUT) {
                    if (tc.input.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.surfaceElevated.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = trUi("需要补充的要求", "Input requested"),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textMuted
                            )
                            MiniCopyChip(textToCopy = tc.input)
                        }
                        Text(
                            text = tc.input,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = c.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    if (tc.output.isNotBlank()) {
                        if (tc.input.isNotBlank()) {
                            HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.55f))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.surfaceElevated.copy(alpha = 0.5f))
                                .padding(horizontal = 10.dp, vertical = 4.5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = trUi("我的补充", "Your response"),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textMuted
                            )
                            MiniCopyChip(textToCopy = tc.output)
                        }
                        Text(
                            text = tc.output,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = if (isCanceled) c.textMuted else c.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                } else {
                if (pres.commandText.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.surfaceElevated.copy(alpha = 0.65f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(trUi("命令", "Command"), fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = c.textMuted)
                        MiniCopyChip(textToCopy = pres.commandText)
                    }
                    Text(
                        text = pres.commandText.take(1200),
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                } else if (pres.summaryParams.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        pres.summaryParams.take(6).forEach { (label, value) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textMuted,
                                    modifier = Modifier.widthIn(min = 32.dp)
                                )
                                Text(
                                    text = value,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = c.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                } else if (tc.input.isNotBlank()) {
                    Text(
                        text = tc.input.take(600),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                if (tc.diffPath.isNotBlank()) {
                    if (pres.commandText.isNotBlank() || pres.summaryParams.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.55f))
                    }
                    val decodedDiffPath = cleanAndDecodePath(tc.diffPath)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.surfaceElevated.copy(alpha = 0.65f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = shortenTailPath(decodedDiffPath, 3),
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = c.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )
                        MiniCopyChip(textToCopy = decodedDiffPath, label = trUi("路径", "Path"))
                    }
                    val oldLines = tc.diffOld.lines().filter { it.isNotEmpty() }
                    val newLines = tc.diffNew.lines().filter { it.isNotEmpty() }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                    ) {
                        oldLines.take(40).forEach { ln ->
                            Text(
                                text = "- $ln",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.5.sp,
                                color = c.red,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(c.redBg.copy(alpha = if (c.isDark) 0.42f else 0.52f))
                                    .padding(horizontal = 10.dp, vertical = 1.dp)
                            )
                        }
                        if (oldLines.size > 40) {
                            Text(
                                text = trUi(
                                    "… 已省略 ${oldLines.size - 40} 行旧内容",
                                    "… ${oldLines.size - 40} removed lines omitted"
                                ),
                                fontSize = 10.5.sp,
                                color = c.textMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                            )
                        }
                        newLines.take(60).forEach { ln ->
                            Text(
                                text = "+ $ln",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.5.sp,
                                color = c.green,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(c.greenBg.copy(alpha = if (c.isDark) 0.42f else 0.52f))
                                    .padding(horizontal = 10.dp, vertical = 1.dp)
                            )
                        }
                        if (newLines.size > 60) {
                            Text(
                                text = trUi(
                                    "… 已省略 ${newLines.size - 60} 行新内容",
                                    "… ${newLines.size - 60} added lines omitted"
                                ),
                                fontSize = 10.5.sp,
                                color = c.textMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (tc.output.isNotBlank()) {
                    HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.55f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.surfaceElevated.copy(alpha = 0.5f))
                            .padding(horizontal = 10.dp, vertical = 4.5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(trUi("输出", "Output"), fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = c.textMuted)
                        MiniCopyChip(textToCopy = tc.output)
                    }
                    Text(
                        text = tc.output.take(2400),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.5.sp,
                        color = c.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                }
            }
        }
    }
}

private fun normalizePlanStatusUi(raw: String): String = normalizePlanStepStatus(raw)

@Composable
fun StepsProgressPill(
    items: List<PlanItem>,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val c = agyColors()
    val doneCount = remember(items) { items.count { normalizePlanStatusUi(it.status) == "completed" } }
    val hasFailed = remember(items) { items.any { normalizePlanStatusUi(it.status) == "failed" } }
    val allDone = doneCount == items.size
    val targetFraction = (doneCount.toFloat() / items.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 240),
        label = "stepsProgressRingFraction"
    )
    val ringColor by animateColorAsState(
        targetValue = when {
            allDone -> c.green
            hasFailed -> c.red
            else -> c.accent
        },
        animationSpec = tween(durationMillis = 200),
        label = "stepsProgressRingColor"
    )
    val trackColor = c.borderStrong.copy(alpha = 0.48f)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(c.surfaceElevated.copy(alpha = if (c.isDark) 0.80f else 0.90f))
            .border(
                width = 0.6.dp,
                color = if (expanded) c.borderStrong.copy(alpha = 0.85f) else c.border.copy(alpha = 0.72f),
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(13.dp)) {
            val strokePx = 1.8.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx)
            )
            if (animatedFraction > 0.001f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedFraction,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = trUi("$doneCount / ${items.size} 步", "$doneCount / ${items.size}"),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = c.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun LiveFocusSubtitleLine(
    visible: Boolean,
    text: String
) {
    val c = agyColors()
    AnimatedVisibility(
        visible = visible && text.isNotBlank(),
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
        AnimatedContent(
            targetState = text,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
            label = "liveFocusCrossfade"
        ) { subtitle ->
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp)
            )
        }
    }
}

@Composable
fun ExpandablePlanChecklistCard(
    visible: Boolean,
    items: List<PlanItem>,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    AnimatedVisibility(
        visible = visible && items.isNotEmpty(),
        modifier = modifier,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(c.surfaceElevated)
                .border(0.6.dp, c.border, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { item ->
                val status = normalizePlanStatusUi(item.status)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    when (status) {
                        "completed" -> Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            tint = c.green,
                            modifier = Modifier.padding(top = 2.dp).size(15.dp)
                        )
                        "in_progress" -> TriDotOrbitLoader(
                            modifier = Modifier.padding(top = 3.dp).size(14.dp),
                            color = c.accent
                        )
                        "failed" -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = c.red,
                            modifier = Modifier.padding(top = 2.dp).size(15.dp)
                        )
                        "skipped" -> Icon(
                            imageVector = Icons.Rounded.RemoveCircleOutline,
                            contentDescription = null,
                            tint = c.textMuted,
                            modifier = Modifier.padding(top = 2.dp).size(15.dp)
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = c.textMuted.copy(alpha = 0.78f),
                            modifier = Modifier.padding(top = 2.dp).size(15.dp)
                        )
                    }
                    Text(
                        text = item.content,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (status == "in_progress") FontWeight.Medium else FontWeight.Normal,
                        textDecoration = if (status == "skipped") TextDecoration.LineThrough else TextDecoration.None,
                        color = when (status) {
                            "completed" -> c.textSecondary
                            "in_progress" -> c.textPrimary
                            "failed" -> c.red
                            "skipped" -> c.textMuted
                            else -> c.textSecondary
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StandaloneStepsBlock(
    items: List<PlanItem>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    isActivelyStreaming: Boolean,
    liveFocusText: String
) {
    val activeStepTitle = remember(items) {
        items.firstOrNull { normalizePlanStatusUi(it.status) == "in_progress" }?.content.orEmpty()
    }
    val liveSubtitle = remember(liveFocusText, activeStepTitle) {
        liveFocusText.trim().ifBlank { activeStepTitle.trim() }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        StepsProgressPill(
            items = items,
            expanded = expanded,
            onClick = onToggleExpanded
        )
        LiveFocusSubtitleLine(
            visible = isActivelyStreaming && liveSubtitle.isNotBlank(),
            text = liveSubtitle
        )
        ExpandablePlanChecklistCard(
            visible = expanded,
            items = items
        )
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
        title = { Text(trUi("需要确认操作", "Permission required"), fontSize = 18.sp, fontWeight = FontWeight.Medium) },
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
            TextButton(onClick = { onSelect(null) }) { Text(trUi("取消", "Cancel"), color = c.textSecondary) }
        }
    )
}

@Composable
internal fun EffortParticleSlider(
    choices: List<ConfigChoice>,
    currentValue: String,
    title: String = trUi("推理强度", "Reasoning effort"),
    onSelect: (String) -> Unit
) {
    val c = agyColors()
    val haptic = LocalHapticFeedback.current
    val count = choices.size.coerceAtLeast(1)
    val maxIdx = (count - 1).coerceAtLeast(1)
    val committedIndex = choices.indexOfFirst { it.value == currentValue }.coerceAtLeast(0)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(committedIndex.toFloat() / maxIdx) }
    var previewIndex by remember(committedIndex, count) { mutableIntStateOf(committedIndex) }

    val targetFraction = if (count <= 1) 1f else {
        if (isDragging) dragFraction else (committedIndex.toFloat() / maxIdx)
    }
    val displayFraction by animateFloatAsState(
        targetValue = targetFraction.coerceIn(0f, 1f),
        animationSpec = if (isDragging) tween(durationMillis = 16) else spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "effortSliderProgress"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "effortThumbScale"
    )

    // Pre-seeded deterministic jewel-like star photons drifting smoothly right-to-left
    val stars = remember {
        val rng = Random(4207)
        List(24) { i ->
            EffortStar(
                x0 = rng.nextFloat(),
                yNorm = 0.18f + rng.nextFloat() * 0.64f,
                radiusDp = if (i % 5 == 0) 1.25f else 0.65f + rng.nextFloat() * 0.42f,
                speed = 0.022f + rng.nextFloat() * 0.045f,
                phase = rng.nextFloat() * 6.28318f,
                twinkleFreq = 1.6f + rng.nextFloat() * 2.4f,
                baseAlpha = 0.50f + rng.nextFloat() * 0.48f,
                hasHalo = i % 2 == 0
            )
        }
    }

    var driftTime by remember { mutableFloatStateOf(0f) }
    var twinkleTime by remember { mutableFloatStateOf(0f) }
    val sprintFactor = displayFraction * displayFraction * (0.45f + 0.55f * displayFraction)
    val currentSpeedScale by rememberUpdatedState(0.50f + 15.50f * sprintFactor)
    val currentTwinkleScale by rememberUpdatedState(0.90f + 0.80f * displayFraction)
    LaunchedEffect(Unit) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (lastNs != 0L) {
                    val dt = ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    driftTime += dt * currentSpeedScale
                    twinkleTime += dt * currentTwinkleScale
                }
                lastNs = ns
            }
        }
    }

    val activeChoice = choices.getOrElse(if (isDragging) previewIndex else committedIndex) { choices.first() }
    val cardBg = if (c.isDark) Color(0xFF0E1016) else Color(0xFFF4F7FC)
    val cardBorderColor = Color(0xFF6E8EFF).copy(alpha = if (c.isDark) 0.36f else 0.28f)
    val labelAccent = remember(displayFraction, c.isDark) {
        val stops = if (c.isDark) {
            arrayOf(
                Color(0xFF7FA6F8), // Calm Gemini Blue
                Color(0xFF96AEFF), // Periwinkle
                Color(0xFFB3B0FF), // Luminous Iris
                Color(0xFFD2C8FF)  // Ice Lavender
            )
        } else {
            arrayOf(
                Color(0xFF1A73E8),
                Color(0xFF3B6EF0),
                Color(0xFF6366F1),
                Color(0xFF7C6CF0)
            )
        }
        val scaled = displayFraction.coerceIn(0f, 1f) * (stops.size - 1)
        val lo = scaled.toInt().coerceIn(0, stops.lastIndex)
        val hi = (lo + 1).coerceIn(0, stops.lastIndex)
        val t = scaled - lo
        Color(
            red = stops[lo].red + (stops[hi].red - stops[lo].red) * t,
            green = stops[lo].green + (stops[hi].green - stops[lo].green) * t,
            blue = stops[lo].blue + (stops[hi].blue - stops[lo].blue) * t,
            alpha = 1f
        )
    }
    val trackBg = if (c.isDark) Color(0xFF12141C) else Color(0xFFE7ECF6)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(0.6.dp, cardBorderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (c.isDark) Color(0xFFF1F3F6) else c.textPrimary
            )
            Text(
                text = activeChoice.name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = labelAccent
            )
        }

        val trackHeight = 24.dp
        val thumbDiameter = 24.dp
        val thumbRadius = thumbDiameter / 2f
        val thumbInset = 0.dp
        val edgeCenter = thumbRadius

        val currentChoices by rememberUpdatedState(choices)
        val currentOnSelect by rememberUpdatedState(onSelect)
        val latestCurrentValue by rememberUpdatedState(currentValue)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .pointerInput(count) {
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    val edgePx = edgeCenter.toPx()
                    val spanPx = (widthPx - edgePx * 2f).coerceAtLeast(1f)

                    fun fractionAt(x: Float): Float = ((x - edgePx) / spanPx).coerceIn(0f, 1f)
                    fun indexFor(frac: Float): Int = if (count <= 1) 0 else (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)

                    detectTapGestures { pos ->
                        val idx = indexFor(fractionAt(pos.x))
                        previewIndex = idx
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val picked = currentChoices.getOrNull(idx)
                        if (picked != null && picked.value != latestCurrentValue) {
                            currentOnSelect(picked.value)
                        }
                    }
                }
                .pointerInput(count) {
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    val edgePx = edgeCenter.toPx()
                    val spanPx = (widthPx - edgePx * 2f).coerceAtLeast(1f)

                    fun fractionAt(x: Float): Float = ((x - edgePx) / spanPx).coerceIn(0f, 1f)
                    fun indexFor(frac: Float): Int = if (count <= 1) 0 else (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)

                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            val f = fractionAt(start.x)
                            dragFraction = f
                            previewIndex = indexFor(f)
                        },
                        onDragEnd = {
                            isDragging = false
                            val picked = currentChoices.getOrNull(previewIndex)
                            if (picked != null && picked.value != latestCurrentValue) {
                                currentOnSelect(picked.value)
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            previewIndex = committedIndex
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val f = fractionAt(change.position.x)
                            dragFraction = f
                            val idx = indexFor(f)
                            if (idx != previewIndex) {
                                previewIndex = idx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    )
                }
        ) {
            val totalW = maxWidth
            val span = (totalW - edgeCenter * 2f).coerceAtLeast(0.dp)
            val thumbCx = edgeCenter + span * displayFraction
            val fillWidth = (thumbCx + edgeCenter).coerceIn(trackHeight, totalW)

            // Soft outer atmospheric aura radiating onto the dark card behind the filled track
            if (c.isDark) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fillW = fillWidth.toPx()
                    val cy = size.height * 0.5f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF4F7BFF).copy(alpha = 0.22f * displayFraction + 0.06f),
                                Color.Transparent
                            ),
                            center = Offset(fillW * 0.55f, cy),
                            radius = (fillW * 0.62f).coerceAtLeast(size.height * 1.6f)
                        ),
                        radius = (fillW * 0.62f).coerceAtLeast(size.height * 1.6f),
                        center = Offset(fillW * 0.55f, cy)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFCBD5FF).copy(alpha = 0.28f),
                                Color(0xFF7B8BFF).copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(thumbCx.toPx(), cy),
                            radius = size.height * 1.45f
                        ),
                        radius = size.height * 1.45f,
                        center = Offset(thumbCx.toPx(), cy)
                    )
                }
            }

            // Unfilled track base + subtle discrete step dots
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(999.dp))
                    .background(trackBg)
                    .border(
                        0.55.dp,
                        Color(0xFF6E8EFF).copy(alpha = if (c.isDark) 0.26f else 0.20f),
                        RoundedCornerShape(999.dp)
                    )
            ) {
                if (count > 2) {
                    val edgePx = edgeCenter.toPx()
                    val spanPx = (size.width - edgePx * 2f).coerceAtLeast(1f)
                    val dotY = size.height * 0.5f
                    val dotColor = if (c.isDark) Color.White.copy(alpha = 0.20f) else Color(0xFF3B6EF0).copy(alpha = 0.22f)
                    for (i in 1 until count - 1) {
                        val cx = edgePx + spanPx * (i.toFloat() / (count - 1))
                        drawCircle(color = dotColor, radius = 1.4.dp.toPx(), center = Offset(cx, dotY))
                    }
                }
            }

            // Filled deep-obsidian-blue -> luminous Gemini ice-lavender capsule
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val refW = totalW.toPx().coerceAtLeast(1f)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFF0A1438), // Velvety midnight Google Navy
                                0.28f to Color(0xFF1A43B8), // Royal Google Sapphire
                                0.58f to Color(0xFF4285F4), // Official Gemini Blue
                                0.84f to Color(0xFF9384F8), // Silky Gemini Iris-Violet
                                1.00f to Color(0xFFE6ECFF)  // Radiant Ice-White-Blue glow
                            ),
                            startX = 0f,
                            endX = refW
                        )
                    )

                    // Subtle cool-white top sheen + grounded inner bottom edge
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                            startY = 0f,
                            endY = h * 0.42f
                        )
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x30050814)),
                            startY = h * 0.72f,
                            endY = h
                        )
                    )

                    // Soft bright mist blooming right behind the flush white thumb
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFF3F6FF).copy(alpha = 0.48f),
                                Color(0xFFBEB8FF).copy(alpha = 0.18f),
                                Color.Transparent
                            ),
                            center = Offset((w - h * 0.45f).coerceAtLeast(0f), h * 0.5f),
                            radius = (h * 1.65f).coerceAtLeast(1f)
                        )
                    )

                    val clearRightPx = (w - h * 0.92f).coerceAtLeast(0f)
                    val tailFactor = ((displayFraction - 0.20f) / 0.80f).coerceIn(0f, 1f)
                    stars.forEach { st ->
                        // Drift strictly right-to-left, clean jewel photons with ultra-subtle sprint whisper
                        val nx = ((st.x0 - driftTime * st.speed) % 1f + 1f) % 1f
                        val x = nx * refW
                        if (x <= w) {
                            val edgeFade = ((clearRightPx - x) / (h * 0.55f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val y = (st.yNorm + sin(twinkleTime * 1.1f + st.phase) * 0.04f).coerceIn(0.12f, 0.88f) * h
                            val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(twinkleTime * st.twinkleFreq + st.phase))
                            val alpha = (st.baseAlpha * twinkle * edgeFade).coerceIn(0f, 1f)
                            if (alpha > 0.02f) {
                                val r = st.radiusDp.dp.toPx()
                                if (tailFactor > 0.05f && st.hasHalo) {
                                    // Whisper-thin delicate streak only on bright photons (zero harsh toothpick clutter)
                                    val tailLen = (st.speed * 80f * tailFactor).dp.toPx() + r * 2.2f * tailFactor
                                    drawLine(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = alpha * 0.26f * tailFactor),
                                                Color.Transparent
                                            ),
                                            startX = x,
                                            endX = x + tailLen
                                        ),
                                        start = Offset(x, y),
                                        end = Offset(x + tailLen, y),
                                        strokeWidth = r * 0.65f
                                    )
                                }
                                // Soft circular photon bloom
                                val haloR = r * (if (st.hasHalo) 4.4f else 2.8f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = alpha * 0.62f),
                                            Color(0xFFDCE8FF).copy(alpha = alpha * 0.24f),
                                            Color.Transparent
                                        ),
                                        center = Offset(x, y),
                                        radius = haloR
                                    ),
                                    radius = haloR,
                                    center = Offset(x, y)
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = alpha),
                                    radius = r,
                                    center = Offset(x, y)
                                )
                            }
                        }
                    }
                }
            }

            // Flush full-height pure white pearl thumb (zero colored outer bezel wrapping right edge)
            Box(
                modifier = Modifier
                    .offset(x = thumbCx - thumbRadius, y = thumbInset)
                    .size(thumbDiameter)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val r = size.minDimension * 0.5f
                    if (r <= 0f || !r.isFinite()) return@Canvas
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFE6ECFF).copy(alpha = if (c.isDark) 0.50f else 0.30f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = r * 1.85f
                        ),
                        radius = r * 1.85f,
                        center = center
                    )
                    drawCircle(color = Color.White, radius = r, center = center)
                    if (!c.isDark) {
                        drawCircle(
                            color = Color(0x221A73E8),
                            radius = r,
                            center = center,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.6.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

private data class EffortStar(
    val x0: Float,
    val yNorm: Float,
    val radiusDp: Float,
    val speed: Float,
    val phase: Float,
    val twinkleFreq: Float,
    val baseAlpha: Float,
    val hasHalo: Boolean
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun ModelDropdownPopup(
    backdrop: SoftGlassBackdropState,
    isDark: Boolean,
    baseBg: Color,
    options: List<ConfigOption>,
    orchestratorPlanner: String = "",
    availableModels: List<ModelOption> = emptyList(),
    onSelectOption: (configId: String, value: String) -> Unit,
    onSelectOrchestratorEffort: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    val menuWidth = minOf(244, (cfg.screenWidthDp - 64).coerceAtLeast(220)).dp
    val maxListHeight = (cfg.screenHeightDp * 0.44f).dp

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
    val isOrchestratorSelected = remember(modelOpt) {
        modelOpt != null && OrchestratorModelCatalog.isOrchestratorModel(modelOpt.currentValue)
    }
    val extraShortControls = remember(options) {
        options.filter { opt ->
            opt.choices.size <= 5 &&
                !isModelOption(opt) &&
                !isThoughtOption(opt) &&
                !isModeOption(opt)
        }
    }

    val modelListScroll = rememberScrollState()
    val mTopFade by animateFloatAsState(
        targetValue = if (modelListScroll.canScrollBackward) 1f else 0f,
        animationSpec = tween(140),
        label = "mainModelTopFade"
    )
    val mBotFade by animateFloatAsState(
        targetValue = if (modelListScroll.canScrollForward) 1f else 0f,
        animationSpec = tween(140),
        label = "mainModelBotFade"
    )

    HyperSoftGlassSurface(
        backdrop = backdrop,
        isDark = isDark,
        baseBg = baseBg,
        shape = RoundedCornerShape(18.dp),
        cornerRadiusDp = 18.dp,
        blurRadiusDp = 12.dp,
        bodyVeilBoost = if (isDark) 0.16f else 0.14f,
        transparentBackdrop = false,
        lensRefraction = 0.25f,
        showAmbientShadow = true,
        contentAlignment = Alignment.TopStart,
        modifier = modifier.width(menuWidth)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxListHeight)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        val h = size.height
                        if (h > 4f) {
                            val fadePx = 16.dp.toPx().coerceAtMost(h * 0.28f)
                            if (mTopFade > 0.01f) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 1f - mTopFade), Color.Black),
                                        startY = 0f,
                                        endY = fadePx
                                    ),
                                    topLeft = Offset.Zero,
                                    size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                            if (mBotFade > 0.01f) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(Color.Black, Color.Black.copy(alpha = 1f - mBotFade)),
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
                    .verticalScroll(modelListScroll)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                        if (modelOpt == null || modelOpt.choices.isEmpty()) {
                            Text(
                                text = trUi("引擎就绪后可切换模型与推理强度", "Models and reasoning effort available when ready"),
                                fontSize = 12.sp,
                                color = c.textMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)
                            )
                        } else {
                            var optimisticModelVal by remember(modelOpt.currentValue) {
                                mutableStateOf(modelOpt.currentValue)
                            }
                            val selectedIdx = modelOpt.choices.indexOfFirst { it.value == optimisticModelVal }
                            val rowBounds = remember(modelOpt.choices.size) {
                                mutableStateMapOf<Int, Pair<Float, Float>>()
                            }
                            val targetBounds = if (selectedIdx >= 0) rowBounds[selectedIdx] else null
                            val pillY by animateFloatAsState(
                                targetValue = targetBounds?.first ?: 0f,
                                animationSpec = spring(dampingRatio = 0.74f, stiffness = 480f),
                                label = "modelDropPillY"
                            )
                            val pillH by animateFloatAsState(
                                targetValue = targetBounds?.second ?: 0f,
                                animationSpec = spring(dampingRatio = 0.74f, stiffness = 480f),
                                label = "modelDropPillH"
                            )
                            val pillAlpha by animateFloatAsState(
                                targetValue = if (targetBounds != null && targetBounds.second > 0f) 1f else 0f,
                                animationSpec = tween(140),
                                label = "modelDropPillAlpha"
                            )

                            Box(modifier = Modifier.fillMaxWidth()) {
                                // Single GPU-accelerated sliding highlight pill glides between models with spring physics
                                if (pillH > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(with(density) { pillH.toDp() })
                                            .graphicsLayer {
                                                translationY = pillY
                                                alpha = pillAlpha
                                            }
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.075f)
                                            )
                                    )
                                }

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    modelOpt.choices.forEachIndexed { idx, ch ->
                                        val selected = ch.value == optimisticModelVal
                                        val textColor by animateColorAsState(
                                            targetValue = if (selected) c.textPrimary else c.textSecondary,
                                            animationSpec = tween(150),
                                            label = "modelRowText"
                                        )
                                        val descColor by animateColorAsState(
                                            targetValue = if (selected) c.textSecondary else c.textMuted,
                                            animationSpec = tween(150),
                                            label = "modelRowDesc"
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onPlaced { coords ->
                                                    rowBounds[idx] = coords.positionInParent().y to coords.size.height.toFloat()
                                                }
                                                .clip(RoundedCornerShape(10.dp))
                                                .appleSpringPress(pressedScale = 0.98f) {
                                                    if (!selected) {
                                                        optimisticModelVal = ch.value
                                                        onSelectOption(modelOpt.id, ch.value)
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 6.dp)
                                            ) {
                                                Text(
                                                    text = ch.name,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = textColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (ch.description.isNotBlank()) {
                                                    Text(
                                                        text = ch.description,
                                                        fontSize = 10.5.sp,
                                                        color = descColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Fixed 18dp slot prevents text jitter when check badge springs in/out
                                            Box(
                                                modifier = Modifier.size(18.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AgyAnimatedCheck(visible = selected, size = 16.dp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Unified single EffortParticleSlider slot so switching Normal <-> Orchestrator never unmounts/flickers
                    val activeModelVal = modelOpt?.currentValue.orEmpty()
                    val sliderTitle: String
                    val sliderChoices: List<ConfigChoice>
                    val sliderCurrent: String
                    val sliderOnSelect: (String) -> Unit
                    when {
                        thoughtOpt != null && thoughtOpt.choices.isNotEmpty() -> {
                            sliderTitle = trUi("推理强度", "Reasoning effort")
                            sliderChoices = thoughtOpt.choices
                            sliderCurrent = thoughtOpt.currentValue
                            sliderOnSelect = { valId -> onSelectOption(thoughtOpt.id, valId) }
                        }
                        isOrchestratorSelected && onSelectOrchestratorEffort != null -> {
                            val plannerBase = OrchestratorModelCatalog.resolvePlannerBase(activeModelVal, orchestratorPlanner)
                            sliderTitle = trUi("编排推理强度", "Orchestrator effort")
                            sliderChoices = remember(plannerBase, availableModels) {
                                OrchestratorModelCatalog.effortChoicesForBase(plannerBase, availableModels)
                            }
                            sliderCurrent = remember(orchestratorPlanner, plannerBase, availableModels) {
                                OrchestratorModelCatalog.resolvePlannerEffort(orchestratorPlanner, plannerBase, availableModels)
                            }
                            sliderOnSelect = onSelectOrchestratorEffort
                        }
                        activeModelVal.isNotBlank() && !isOrchestratorSelected -> {
                            sliderTitle = trUi("推理强度", "Reasoning effort")
                            sliderChoices = remember(activeModelVal, availableModels) {
                                OrchestratorModelCatalog.effortChoicesForBase(activeModelVal, availableModels)
                            }
                            sliderCurrent = remember(activeModelVal, availableModels) {
                                OrchestratorModelCatalog.resolvePlannerEffort("", activeModelVal, availableModels)
                            }
                            sliderOnSelect = { valId -> onSelectOption("thought_level", valId) }
                        }
                        else -> {
                            sliderTitle = trUi("推理强度", "Reasoning effort")
                            sliderChoices = emptyList()
                            sliderCurrent = ""
                            sliderOnSelect = {}
                        }
                    }

                    if (sliderChoices.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 6.dp)
                        ) {
                            EffortParticleSlider(
                                choices = sliderChoices,
                                currentValue = sliderCurrent,
                                title = sliderTitle,
                                onSelect = sliderOnSelect
                            )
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
                                                    .background(
                                                        if (sel) {
                                                            if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
                                                        } else Color.Transparent
                                                    )
                                                    .border(
                                                        0.5.dp,
                                                        if (sel) {
                                                            if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f)
                                                        } else {
                                                            if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
                                                        },
                                                        RoundedCornerShape(999.dp)
                                                    )
                                                    .appleSpringPress(pressedScale = 0.94f) {
                                                        onSelectOption(opt.id, ch.value)
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = ch.name,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (sel) c.accent else c.textSecondary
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
fun ElicitationComposerCard(
    req: ElicitationRequest,
    onSubmit: (Map<String, Any>) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    textInputFocusable: Boolean = true,
    onRequestTextInputFocus: (() -> Unit)? = null,
    backdrop: SoftGlassBackdropState? = null,
    isDark: Boolean = agyColors().isDark,
    baseBg: Color = agyColors().bg,
    transparentBackdrop: Boolean = false
) {
    val c = agyColors()
    var collapsed by remember(req.rpcId) { mutableStateOf(false) }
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

    val totalMultiSelected = multiValues.values.sumOf { it.size }
    val meaningfulMsg = remember(req.message) {
        if (isBoilerplateElicitationMessage(req.message)) "" else req.message.trim()
    }
    val headerSummary = remember(req.fields, totalMultiSelected, meaningfulMsg) {
        when {
            totalMultiSelected > 0 -> AppI18n.tr("已选 $totalMultiSelected 项", "$totalMultiSelected selected")
            meaningfulMsg.isNotBlank() -> meaningfulMsg
            else -> req.fields.firstOrNull { !isOtherFreeformField(it) }?.title.orEmpty()
        }
    }
    val chevronRot by animateFloatAsState(
        targetValue = if (collapsed) 0f else 180f,
        animationSpec = AgyMotion.AppleChevronSpring,
        label = "elicitationChevron"
    )

    val cardRadius = if (compact) 18.dp else 22.dp
    val innerTileBg = if (isDark) Color.White.copy(alpha = 0.055f) else Color.Black.copy(alpha = 0.04f)
    val innerTileBorder = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    val selectedRowBg = if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)
    val hairlineColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.08f)
    val bodyScrollState = rememberScrollState()
    val topFadeAlpha by animateFloatAsState(
        targetValue = if (bodyScrollState.canScrollBackward) 1f else 0f,
        animationSpec = tween(150),
        label = "elicitationTopFade"
    )
    val bottomFadeAlpha by animateFloatAsState(
        targetValue = if (bodyScrollState.canScrollForward) 1f else 0f,
        animationSpec = tween(150),
        label = "elicitationBottomFade"
    )

    HyperSoftGlassSurface(
        backdrop = backdrop,
        isDark = isDark,
        baseBg = baseBg,
        shape = RoundedCornerShape(cardRadius),
        cornerRadiusDp = cardRadius,
        blurRadiusDp = 7.5.dp,
        bodyVeilBoost = if (isDark) 0.16f else 0.18f,
        transparentBackdrop = transparentBackdrop,
        lensRefraction = if (transparentBackdrop) 0.18f else 0.55f,
        showAmbientShadow = !transparentBackdrop,
        contentAlignment = Alignment.TopStart,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 0.dp else 12.dp)
            .padding(top = 4.dp, bottom = 2.dp)
    ) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Compact collapsible header (lets user tuck it away while reading context above)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { collapsed = !collapsed }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(c.accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(13.5.dp)
                )
            }
            Text(
                text = trUi("请补充信息", "Input needed"),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textPrimary
            )
            if (collapsed && headerSummary.isNotBlank()) {
                Text(
                    text = headerSummary,
                    fontSize = 12.sp,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else if (!collapsed && totalMultiSelected > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.accentContainer)
                        .padding(horizontal = 7.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = trUi("已选 $totalMultiSelected", "$totalMultiSelected"),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.onAccentContainer
                    )
                }
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (collapsed) trUi("展开", "Expand") else trUi("收起", "Collapse"),
                tint = c.textMuted,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = chevronRot }
            )
        }

        AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically(
                animationSpec = AgyMotion.AppleExpandSizeSpring,
                expandFrom = Alignment.Top,
                clip = true
            ) + fadeIn(tween(140)),
            exit = shrinkVertically(
                animationSpec = AgyMotion.AppleExpandSizeSpring,
                shrinkTowards = Alignment.Top,
                clip = true
            ) + fadeOut(tween(100))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 0.5.dp, color = hairlineColor)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (compact) 156.dp else 264.dp)
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val h = size.height
                            if (h > 4f) {
                                val topPx = 18.dp.toPx().coerceAtMost(h * 0.25f)
                                val botPx = 22.dp.toPx().coerceAtMost(h * 0.28f)
                                if (topFadeAlpha > 0.01f) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 1f - topFadeAlpha),
                                                Color.Black
                                            ),
                                            startY = 0f,
                                            endY = topPx
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(size.width, topPx),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                                if (bottomFadeAlpha > 0.01f) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Black,
                                                Color.Black.copy(alpha = 1f - bottomFadeAlpha)
                                            ),
                                            startY = h - botPx,
                                            endY = h
                                        ),
                                        topLeft = Offset(0f, h - botPx),
                                        size = Size(size.width, botPx),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                        }
                        .verticalScroll(bodyScrollState)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (meaningfulMsg.isNotBlank()) {
                        Text(
                            text = meaningfulMsg,
                            fontSize = 13.sp,
                            lineHeight = 18.5.sp,
                            color = c.textSecondary,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }

                    req.fields.forEach { field ->
                        val isOther = isOtherFreeformField(field)
                        val displayTitle = when {
                            isOther -> trUi("其他补充", "Other")
                            field.required -> "${field.title} *"
                            else -> field.title
                        }
                        val displayDesc = if (isOther && field.description.trim().startsWith("Optional free-form answer", ignoreCase = true)) {
                            ""
                        } else {
                            field.description.trim()
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (displayTitle.isNotBlank()) {
                                Text(
                                    text = displayTitle,
                                    fontSize = if (isOther) 12.sp else 13.sp,
                                    fontWeight = if (isOther) FontWeight.Medium else FontWeight.SemiBold,
                                    color = if (isOther) c.textSecondary else c.textPrimary,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                            if (displayDesc.isNotBlank()) {
                                Text(
                                    text = displayDesc,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = c.textMuted,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                            when (field.type) {
                                ElicitationFieldType.SINGLE_SELECT -> {
                                    val selectedVal = textValues[field.key].orEmpty()
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        field.choices.forEachIndexed { idx, ch ->
                                            val active = ch.value == selectedVal
                                            val nextActive = idx < field.choices.lastIndex && field.choices[idx + 1].value == selectedVal
                                            val (isRec, cleanLabel) = splitRecommendedOption(ch.label)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (active) selectedRowBg else Color.Transparent)
                                                    .clickable { textValues[field.key] = ch.value }
                                                    .padding(horizontal = 8.dp, vertical = 9.5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (active) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                                    contentDescription = null,
                                                    tint = if (active) c.accent else c.textMuted.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = cleanLabel,
                                                        fontSize = 13.sp,
                                                        lineHeight = 18.sp,
                                                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                                        color = if (active) c.textPrimary else c.textSecondary,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (isRec) {
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(c.accent.copy(alpha = 0.15f))
                                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                                        ) {
                                                            Text(
                                                                text = trUi("推荐", "Rec"),
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = c.accent
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (idx < field.choices.lastIndex && !active && !nextActive) {
                                                HorizontalDivider(
                                                    thickness = 0.5.dp,
                                                    color = hairlineColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                ElicitationFieldType.MULTI_SELECT -> {
                                    val currentSet = multiValues[field.key] ?: emptySet()
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        field.choices.forEachIndexed { idx, ch ->
                                            val active = ch.value in currentSet
                                            val nextActive = idx < field.choices.lastIndex && field.choices[idx + 1].value in currentSet
                                            val (isRec, cleanLabel) = splitRecommendedOption(ch.label)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (active) selectedRowBg else Color.Transparent)
                                                    .clickable {
                                                        multiValues[field.key] = if (active) currentSet - ch.value else currentSet + ch.value
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (active) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                    contentDescription = null,
                                                    tint = if (active) c.accent else c.textMuted.copy(alpha = 0.65f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    if (isRec) {
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(5.dp))
                                                                .background(c.accent.copy(alpha = 0.15f))
                                                                .padding(horizontal = 5.dp, vertical = 0.5.dp)
                                                        ) {
                                                            Text(
                                                                text = trUi("推荐", "Recommended"),
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = c.accent
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = cleanLabel,
                                                        fontSize = 13.sp,
                                                        lineHeight = 18.sp,
                                                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                                        color = c.textPrimary
                                                    )
                                                }
                                            }
                                            if (idx < field.choices.lastIndex && !active && !nextActive) {
                                                HorizontalDivider(
                                                    thickness = 0.5.dp,
                                                    color = hairlineColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                ElicitationFieldType.BOOLEAN -> {
                                    val checked = boolValues[field.key] ?: false
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(innerTileBg)
                                            .border(0.5.dp, innerTileBorder, RoundedCornerShape(14.dp))
                                            .clickable { boolValues[field.key] = !checked }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (checked) trUi("是", "Yes") else trUi("否", "No"),
                                            fontSize = 13.sp,
                                            color = c.textPrimary
                                        )
                                        Switch(
                                            checked = checked,
                                            onCheckedChange = { boolValues[field.key] = it },
                                            colors = agySwitchColors()
                                        )
                                    }
                                }
                                ElicitationFieldType.TEXT -> {
                                    val curVal = textValues[field.key].orEmpty()
                                    val placeholder = if (isOther) {
                                        trUi("补充其他说明（可选）", "Add a note (optional)…")
                                    } else {
                                        trUi("输入内容…", "Type answer…")
                                    }
                                    val fieldFocusRequester = remember(req.rpcId, field.key) { FocusRequester() }
                                    var pendingFocusThisField by remember(req.rpcId, field.key) { mutableStateOf(false) }
                                    LaunchedEffect(textInputFocusable, pendingFocusThisField) {
                                        if (textInputFocusable && pendingFocusThisField) {
                                            delay(60L)
                                            runCatching { fieldFocusRequester.requestFocus() }
                                            pendingFocusThisField = false
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 38.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(innerTileBg)
                                            .border(0.5.dp, innerTileBorder, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (curVal.isEmpty()) {
                                            Text(
                                                text = placeholder,
                                                fontSize = 13.sp,
                                                color = c.textMuted.copy(alpha = 0.8f)
                                            )
                                        }
                                        BasicTextField(
                                            value = curVal,
                                            onValueChange = { textValues[field.key] = it },
                                            textStyle = TextStyle(
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp,
                                                color = c.textPrimary
                                            ),
                                            cursorBrush = SolidColor(c.accent),
                                            maxLines = 3,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(fieldFocusRequester)
                                                .onFocusChanged { st ->
                                                    if (st.isFocused) onRequestTextInputFocus?.invoke()
                                                }
                                        )
                                        if (!textInputFocusable && onRequestTextInputFocus != null) {
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        pendingFocusThisField = true
                                                        onRequestTextInputFocus()
                                                    }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = hairlineColor)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = trUi("取消", "Cancel"),
                            fontSize = 13.sp,
                            color = c.textSecondary
                        )
                    }
                    val submitFillColors = if (isDark) {
                        listOf(Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.52f))
                    } else {
                        listOf(Color.White.copy(alpha = 0.85f), Color(0xFFEBEBEB).copy(alpha = 0.65f))
                    }
                    val submitRimColors = if (isDark) {
                        listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.13f))
                    } else {
                        listOf(Color.White.copy(alpha = 0.88f), Color(0x289EB0C8).copy(alpha = 0.18f), Color.White.copy(alpha = 0.56f))
                    }
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.verticalGradient(submitFillColors))
                            .drawWithContent {
                                drawContent()
                                val w = size.width
                                val h = size.height
                                if (w > 2f && h > 2f) {
                                    val strokeW = 0.65.dp.toPx()
                                    val half = strokeW * 0.5f
                                    val r = (h - strokeW) * 0.5f
                                    drawRoundRect(
                                        brush = Brush.linearGradient(
                                            colors = submitRimColors,
                                            start = Offset.Zero,
                                            end = Offset(w, h)
                                        ),
                                        topLeft = Offset(half, half),
                                        size = Size((w - strokeW).coerceAtLeast(1f), (h - strokeW).coerceAtLeast(1f)),
                                        cornerRadius = CornerRadius(r, r),
                                        style = Stroke(width = strokeW)
                                    )
                                }
                            }
                            .clickable {
                                val result = mutableMapOf<String, Any>()
                                req.fields.forEach { f ->
                                    when (f.type) {
                                        ElicitationFieldType.BOOLEAN -> result[f.key] = boolValues[f.key] ?: false
                                        ElicitationFieldType.MULTI_SELECT -> result[f.key] = (multiValues[f.key] ?: emptySet()).toList()
                                        ElicitationFieldType.SINGLE_SELECT, ElicitationFieldType.TEXT -> result[f.key] = textValues[f.key].orEmpty()
                                    }
                                }
                                onSubmit(result)
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (totalMultiSelected > 0) {
                                trUi("提交 ($totalMultiSelected)", "Submit ($totalMultiSelected)")
                            } else {
                                trUi("提交", "Submit")
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary
                        )
                    }
                }
            }
        }
    }
    }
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
                .padding(horizontal = 14.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(trUi("上下文与用量统计", "Context & Usage"), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)

            // 1. Context window occupancy
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(c.surfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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
                            trUi("等待首轮对话上报窗口容量", "Waiting for first turn to report window")
                        },
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = c.textPrimary
                    )
                    Text(
                        text = "$pct%",
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = barColor
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = barColor,
                    trackColor = c.surfaceSubtle
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = trUi("已用 ${formatExactTokens(usedTokens)}", "Used ${formatExactTokens(usedTokens)}"),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted
                    )
                    Text(
                        text = if (maxTokens > 0L) {
                            trUi("剩余 ${formatExactTokens(remainingTokens)}", "Left ${formatExactTokens(remainingTokens)}")
                        } else {
                            trUi("剩余 --", "Left --")
                        },
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textMuted
                    )
                }
            }

            // 2. Speed & latency
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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

                val avgSpeedSub = if (usageStats.weightedSpeedMs > 0L && usageStats.speedCount > 0) {
                    trUi(
                        "均值 ${String.format(java.util.Locale.US, "%.1f", usageStats.avgTokensPerSec)}",
                        "Avg ${String.format(java.util.Locale.US, "%.1f", usageStats.avgTokensPerSec)}"
                    )
                } else trUi("均值 --", "Avg --")
                val avgTtftSub = if (usageStats.ttftCount > 0) {
                    trUi(
                        "均值 ${String.format(java.util.Locale.US, "%.2fs", usageStats.avgTtftMs / 1000.0)}",
                        "Avg ${String.format(java.util.Locale.US, "%.2fs", usageStats.avgTtftMs / 1000.0)}"
                    )
                } else trUi("均值 --", "Avg --")
                val sampleRounds = maxOf(usageStats.speedCount, usageStats.ttftCount)
                val roundsSub = if (sampleRounds > 0) {
                    trUi("共 $sampleRounds 轮", if (sampleRounds == 1) "1 turn" else "$sampleRounds turns")
                } else ""

                listOf(
                    Triple(trUi("生成速度", "Speed"), speedText, avgSpeedSub),
                    Triple(trUi("首字延迟", "TTFT"), ttftText, avgTtftSub),
                    Triple(trUi("本轮耗时", "Duration"), durText, roundsSub)
                ).forEach { (title, value, sub) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.surfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(title, fontSize = 10.5.sp, color = c.textMuted)
                        Text(
                            text = value,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = sub.ifEmpty { " " },
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = c.textMuted,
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
                    .clip(RoundedCornerShape(13.dp))
                    .background(c.surfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(trUi("Token 明细", "Token breakdown"), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.accent)
                @Composable
                fun tokenRow(label: String, value: String) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, fontSize = 12.sp, color = c.textSecondary)
                        Text(
                            text = value,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary
                        )
                    }
                }

                tokenRow(
                    trUi("本轮输入", "Turn input"),
                    if (usageStats.lastInputTokens > 0L) formatExactTokens(usageStats.lastInputTokens) else "--"
                )
                tokenRow(
                    if (usageStats.speedIsEstimated) trUi("本轮输出 (估算)", "Turn output (est.)") else trUi("本轮输出", "Turn output"),
                    if (usageStats.lastOutputTokens > 0L) formatExactTokens(usageStats.lastOutputTokens) else "--"
                )
                if (usageStats.lastThoughtTokens > 0L) {
                    tokenRow(
                        if (usageStats.speedIsEstimated) trUi("思考推理 (估算)", "Reasoning (est.)") else trUi("思考推理", "Reasoning"),
                        formatExactTokens(usageStats.lastThoughtTokens)
                    )
                }
                if (usageStats.lastCachedReadTokens > 0L) {
                    val promptTotal = usageStats.lastInputTokens + usageStats.lastCachedReadTokens
                    val hitRatePct = if (promptTotal > 0L) {
                        (usageStats.lastCachedReadTokens.toDouble() / promptTotal.toDouble() * 100.0).coerceIn(0.0, 100.0)
                    } else 0.0
                    tokenRow(
                        trUi("缓存命中", "Cache hit"),
                        String.format(java.util.Locale.US, "%.1f%%", hitRatePct)
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.6f))
                val cumulative = if (usageStats.sessionTotalTokens > 0L) usageStats.sessionTotalTokens else usedTokens
                tokenRow(
                    trUi("会话累计", "Session total"),
                    if (cumulative > 0L) "${formatCompactTokens(cumulative)} (${formatExactTokens(cumulative)})" else "--"
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.34f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(c.surfaceElevated)
                        .appleSpringPress(pressedScale = 0.96f) { dismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(trUi("关闭", "Close"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                }

                Box(
                    modifier = Modifier
                        .weight(0.66f)
                        .height(38.dp)
                        .alpha(if (canCompact && maxTokens > 0L) 1f else 0.4f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(c.accent)
                        .appleSpringPress(
                            pressedScale = 0.96f,
                            enabled = canCompact && maxTokens > 0L
                        ) { dismiss { onCompact() } },
                    contentAlignment = Alignment.Center
                ) {
                    Text(trUi("压缩上下文 (/compact)", "Compact (/compact)"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.onAccent, maxLines = 1)
                }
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
                    text = session.cwd.ifBlank { trUi("默认工作区", "Default workspace") },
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
                        text = if (session.isPinned) trUi("取消置顶", "Unpin") else trUi("置顶对话", "Pin chat"),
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
                    Text(trUi("重命名", "Rename"), fontSize = 14.5.sp, color = c.textPrimary)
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
                    Text(trUi("删除对话", "Delete chat"), fontSize = 14.5.sp, color = c.red)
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
        title = { Text(trUi("重命名对话", "Rename conversation"), fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                singleLine = true,
                label = { Text(trUi("对话标题", "Title")) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(titleInput) },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) { Text(trUi("保存", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(trUi("取消", "Cancel"), color = c.textSecondary) }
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
        title = { Text(trUi("删除对话", "Delete conversation"), fontSize = 18.sp, fontWeight = FontWeight.Medium) },
        text = {
            Text(
                text = trUi(
                    "确定要删除「${session.title}」吗？该对话的本地记录也会一并清除。",
                    "Delete \"${session.title}\"? Local history for this conversation will also be removed."
                ),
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
            ) { Text(trUi("删除", "Delete")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(trUi("取消", "Cancel"), color = c.textSecondary) }
        }
    )
}

@Composable
fun CliUpdateSheet(
    appUpdate: AppUpdateState,
    state: CliUpdateState,
    onCheckAppUpdate: () -> Unit,
    onDownloadAppUpdate: () -> Unit,
    onInstallAppUpdate: () -> Unit,
    onCheckUpdate: () -> Unit,
    onStartUpdate: (forceReinstall: Boolean) -> Unit,
    onApplyPendingCliUpdate: () -> Unit = {},
    onResetToBundled: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val context = LocalContext.current
    val maxHeightDp = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    var appExpanded by remember { mutableStateOf(appUpdate.pendingInstallAfterIdle || appUpdate.isDownloading) }
    var cliExpanded by remember { mutableStateOf(state.isKernelMissing || state.pendingApplyVersion != null || state.isUpdating) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(trUi("版本", "Versions"), fontSize = 18.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)

            // Option 1: App Version (GitHub Releases)
            val appChevronRot by animateFloatAsState(
                targetValue = if (appExpanded) 90f else 0f,
                animationSpec = AgyMotion.AppleChevronSpring,
                label = "appVersionChevronRot"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceElevated)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            appExpanded = !appExpanded
                            if (appExpanded && appUpdate.releases.isEmpty() && !appUpdate.isChecking) {
                                onCheckAppUpdate()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = if (appUpdate.hasUpdate) c.accent else c.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(trUi("应用版本", "App version"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                            Text(
                                text = "v${appUpdate.currentVersion}",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = c.textMuted
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (appUpdate.pendingInstallAfterIdle && appUpdate.latestVersion != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accentContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = trUi("待安装", "Pending"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.onAccentContainer
                                )
                            }
                        } else if (appUpdate.hasUpdate && appUpdate.latestVersion != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accentContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = trUi("新版本 v${appUpdate.latestVersion}", "Update v${appUpdate.latestVersion}"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.onAccentContainer
                                )
                            }
                        } else if (appUpdate.isChecking) {
                            AnimatedEllipsisText(
                                text = trUi("检查中…", "Checking…"),
                                fontSize = 11.5.sp,
                                color = c.textMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = c.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = appChevronRot }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = appExpanded,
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
                    var showAllAppReleases by remember { mutableStateOf(false) }
                    var expandAppLatestItems by remember { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(thickness = 0.6.dp, color = c.border)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(trUi("当前安装", "Installed"), fontSize = 13.sp, color = c.textSecondary)
                            Text(
                                text = "v${appUpdate.currentVersion}",
                                fontSize = 13.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(trUi("GitHub 最新", "Latest on GitHub"), fontSize = 13.sp, color = c.textSecondary)
                            AnimatedEllipsisText(
                                text = appUpdate.latestVersion?.let { "v$it" }
                                    ?: if (appUpdate.isChecking) trUi("检查中...", "Checking...") else trUi("未检查", "Not checked"),
                                fontSize = 13.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                                color = if (appUpdate.hasUpdate) c.accent else c.textPrimary,
                                animate = appUpdate.latestVersion == null && appUpdate.isChecking
                            )
                        }

                        if (appUpdate.isDownloading) {
                            LinearProgressIndicator(
                                progress = { appUpdate.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = c.accent,
                                trackColor = c.surfaceSubtle
                            )
                        }

                        if (appUpdate.statusMessage.isNotBlank()) {
                            AnimatedEllipsisText(
                                text = appUpdate.statusMessage,
                                fontSize = 12.sp,
                                color = if (appUpdate.hasUpdate) c.accent else c.textSecondary,
                                animate = appUpdate.isChecking || appUpdate.isDownloading
                            )
                        }
                        if (!appUpdate.errorMessage.isNullOrBlank()) {
                            Text(
                                text = appUpdate.errorMessage,
                                fontSize = 12.sp,
                                color = c.red
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.surface)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = trUi("更新详情", "Release notes"),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.textPrimary
                                )
                                if (appUpdate.releases.size > 1) {
                                    Text(
                                        text = if (showAllAppReleases) trUi("收起更早", "Hide older") else trUi("更早版本", "Older"),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.accent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showAllAppReleases = !showAllAppReleases }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            when {
                                (appUpdate.isChecking || appUpdate.isLoadingReleases) && appUpdate.releases.isEmpty() -> {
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
                                            text = trUi("正在读取应用更新详情…", "Loading release notes…"),
                                            fontSize = 12.sp,
                                            color = c.textMuted
                                        )
                                    }
                                }
                                appUpdate.releases.isNotEmpty() -> {
                                    val displayed = if (showAllAppReleases) appUpdate.releases else appUpdate.releases.take(1)
                                    val appNotesScroll = rememberScrollState()
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 240.dp)
                                            .verticalScrollEdgeFade(appNotesScroll, fadeHeight = 18.dp)
                                            .verticalScroll(appNotesScroll),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        displayed.forEachIndexed { secIdx, rel ->
                                            val limitItems = !showAllAppReleases && secIdx == 0 && !expandAppLatestItems && rel.items.size > 6
                                            val visibleItems = if (limitItems) rel.items.take(6) else rel.items
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(c.accentContainer)
                                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = "v${rel.version}",
                                                            fontSize = 11.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = c.onAccentContainer
                                                        )
                                                    }
                                                    if (rel.publishedDate.isNotBlank()) {
                                                        Text(
                                                            text = rel.publishedDate,
                                                            fontSize = 11.sp,
                                                            color = c.textMuted
                                                        )
                                                    }
                                                }
                                                if (visibleItems.isEmpty()) {
                                                    Text(
                                                        text = trUi("暂无更新说明", "No release notes"),
                                                        fontSize = 12.sp,
                                                        color = c.textMuted
                                                    )
                                                } else {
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
                                                            Text("•", fontSize = 12.5.sp, lineHeight = 18.sp, color = c.accent)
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
                                                                        text = if (itemExpanded) trUi("收起", "Less") else trUi("展开", "More"),
                                                                        fontSize = 11.5.sp,
                                                                        fontWeight = FontWeight.Medium,
                                                                        color = c.accent,
                                                                        modifier = Modifier.padding(top = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                if (limitItems) {
                                                    Text(
                                                        text = trUi("展开其余 ${rel.items.size - 6} 条", "Show ${rel.items.size - 6} more"),
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = c.accent,
                                                        modifier = Modifier
                                                            .clickable { expandAppLatestItems = true }
                                                            .padding(start = 12.dp, top = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    Text(
                                        text = if (!appUpdate.errorMessage.isNullOrBlank()) {
                                            trUi("读取失败，请点下方重试", "Failed to load. Tap below to retry.")
                                        } else {
                                            trUi("暂无发布记录", "No releases found")
                                        },
                                        fontSize = 12.sp,
                                        color = c.textMuted
                                    )
                                }
                            }
                        }

                        val hasApkReady = appUpdate.downloadedApkPath?.let { path ->
                            java.io.File(path).isFile &&
                                (appUpdate.latestVersion == null || path.contains("v${appUpdate.latestVersion}.apk"))
                        } == true
                        val sizeLabel = if (appUpdate.latestApkSizeBytes > 0L) {
                            " (${String.format(java.util.Locale.US, "%.1f", appUpdate.latestApkSizeBytes / (1024.0 * 1024.0))} MB)"
                        } else ""
                        when {
                            appUpdate.isDownloading -> {
                                val pct = (appUpdate.downloadProgress * 100f).toInt().coerceIn(1, 100)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(0.65f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accent)
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AnimatedEllipsisText(
                                        text = trUi("正在下载 $pct%", "Downloading $pct%"),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onAccent,
                                        animate = true
                                    )
                                }
                            }
                            appUpdate.hasUpdate && appUpdate.latestVersion != null && hasApkReady -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accent)
                                        .clickable(onClick = onInstallAppUpdate)
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (appUpdate.pendingInstallAfterIdle) {
                                            trUi("立即安装 v${appUpdate.latestVersion}", "Install now v${appUpdate.latestVersion}")
                                        } else {
                                            trUi("安装新版本 v${appUpdate.latestVersion}", "Install v${appUpdate.latestVersion}")
                                        },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onAccent
                                    )
                                }
                            }
                            appUpdate.hasUpdate && appUpdate.latestVersion != null &&
                                (!appUpdate.latestApkUrl.isNullOrBlank() || appUpdate.latestHtmlUrl.isNotBlank()) -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accent)
                                        .clickable(onClick = onDownloadAppUpdate)
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = trUi("下载并安装 v${appUpdate.latestVersion}$sizeLabel", "Download & install v${appUpdate.latestVersion}$sizeLabel"),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onAccent
                                    )
                                }
                            }
                            else -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(if (!appUpdate.isChecking) 1f else 0.5f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accent)
                                        .clickable(enabled = !appUpdate.isChecking, onClick = onCheckAppUpdate)
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AnimatedEllipsisText(
                                        text = if (appUpdate.isChecking) trUi("正在检查...", "Checking...") else trUi("检查更新", "Check for updates"),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onAccent,
                                        animate = appUpdate.isChecking
                                    )
                                }
                            }
                        }

                        val releasePageUrl = appUpdate.latestHtmlUrl.ifBlank {
                            appUpdate.releases.firstOrNull()?.htmlUrl.orEmpty()
                        }
                        if (releasePageUrl.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(releasePageUrl))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = trUi("在 GitHub 查看发布页", "View releases on GitHub"),
                                    fontSize = 12.sp,
                                    color = c.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Option 2: CLI Kernel Version
            val cliChevronRot by animateFloatAsState(
                targetValue = if (cliExpanded) 90f else 0f,
                animationSpec = AgyMotion.AppleChevronSpring,
                label = "cliVersionChevronRot"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.surfaceElevated)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            cliExpanded = !cliExpanded
                            if (cliExpanded && state.latestVersion == null && !state.isChecking) {
                                onCheckUpdate()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = if (state.hasUpdate) c.accent else c.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(trUi("内核版本", "CLI kernel version"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                            Text(
                                text = if (state.currentVersion.isBlank()) trUi("未安装", "Not installed") else "v${state.currentVersion}",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = c.textMuted
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (state.pendingApplyVersion != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accentContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = trUi("待生效", "Pending"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.onAccentContainer
                                )
                            }
                        } else if (state.isKernelMissing) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accentContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = if (state.isUpdating) trUi("下载中", "Downloading") else trUi("待安装", "Missing"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.onAccentContainer
                                )
                            }
                        } else if (state.hasUpdate && state.latestVersion != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accentContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = trUi("新版本 v${state.latestVersion}", "Update v${state.latestVersion}"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.onAccentContainer
                                )
                            }
                        } else if (state.isChecking) {
                            AnimatedEllipsisText(
                                text = trUi("检查中…", "Checking…"),
                                fontSize = 11.5.sp,
                                color = c.textMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = c.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = cliChevronRot }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = cliExpanded,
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(thickness = 0.6.dp, color = c.border)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(trUi("当前内核", "Current kernel"), fontSize = 13.sp, color = c.textSecondary)
                            Text(
                                text = if (state.currentVersion.isBlank()) trUi("未安装", "Not installed") else "v${state.currentVersion}",
                                fontSize = 13.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(trUi("官方最新", "Official latest"), fontSize = 13.sp, color = c.textSecondary)
                            AnimatedEllipsisText(
                                text = state.latestVersion?.let { "v$it" }
                                    ?: if (state.isChecking) trUi("检查中...", "Checking...") else trUi("未检查", "Not checked"),
                                fontSize = 13.5.sp,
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
                                fontSize = 12.sp,
                                color = if (state.hasUpdate) c.accent else c.textSecondary,
                                animate = state.isChecking || state.isUpdating
                            )
                        }
                        if (!state.errorMessage.isNullOrBlank()) {
                            Text(
                                text = state.errorMessage,
                                fontSize = 12.sp,
                                color = c.red
                            )
                        }

                        Text(
                            text = trUi(
                                "直接从 Google 官方更新源拉取 Android ARM64 原生内核并校验 SHA-512，无需重新安装 APK 即可热切换。",
                                "Downloads the native Android ARM64 kernel directly from Google's official feed with SHA-512 verification. Hot-swaps without reinstalling the APK."
                            ),
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = c.textMuted
                        )

                        if (!state.isKernelMissing) {
                        // Built-in CLI Release Notes Section
                        var showAllVersions by remember { mutableStateOf(false) }
                        var showRawEnglish by remember { mutableStateOf(false) }
                        var expandLatestItems by remember { mutableStateOf(false) }
                        val isEn = isAppEn()
                        val hasAnyZh = remember(state.changelogSections, isEn) {
                            !isEn && state.changelogSections.any { it.zhItems.isNotEmpty() }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.surface)
                                .padding(12.dp),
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
                                        text = trUi("更新详情", "Release notes"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.textPrimary
                                    )
                                    if (!isEn && state.isLoadingChangelog && state.changelogSections.isNotEmpty() && !hasAnyZh) {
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
                                            text = if (showAllVersions) trUi("收起更早", "Hide older") else trUi("更早版本", "Older"),
                                            fontSize = 11.5.sp,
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
                                            text = trUi("正在读取内核更新日志…", "Loading kernel changelog…"),
                                            fontSize = 12.sp,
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
                                            text = trUi(
                                                "v${state.currentVersion} 暂无单独条目，以下为最近记录的 v${topSec.version} 变更",
                                                "No separate entry for v${state.currentVersion}; showing latest notes for v${topSec.version}."
                                            ),
                                            fontSize = 11.5.sp,
                                            color = c.textMuted
                                        )
                                    }
                                    val displayedSections = if (showAllVersions) {
                                        state.changelogSections
                                    } else {
                                        state.changelogSections.take(1)
                                    }
                                    val cliNotesScroll = rememberScrollState()
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 240.dp)
                                            .verticalScrollEdgeFade(cliNotesScroll, fadeHeight = 18.dp)
                                            .verticalScroll(cliNotesScroll),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        displayedSections.forEachIndexed { secIdx, sec ->
                                            val sourceItems = if (!isEn && !showRawEnglish && sec.zhItems.isNotEmpty()) {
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
                                                        Text("•", fontSize = 12.5.sp, lineHeight = 18.sp, color = c.accent)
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
                                                                    text = if (itemExpanded) trUi("收起", "Less") else trUi("展开", "More"),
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
                                                        text = trUi("展开其余 ${sourceItems.size - 5} 条", "Show ${sourceItems.size - 5} more"),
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
                                        text = trUi("暂无更新记录", "No changelog entries"),
                                        fontSize = 12.sp,
                                        color = c.textMuted
                                    )
                                }
                            }
                        }
                        }

                        if (state.pendingApplyVersion != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accent)
                                    .clickable(onClick = onApplyPendingCliUpdate)
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = trUi("立即更新至 v${state.pendingApplyVersion}", "Update now to v${state.pendingApplyVersion}"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.onAccent
                                )
                            }
                        } else if (state.isKernelMissing) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (state.isUpdating) 0.5f else 1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accent)
                                    .clickable(enabled = !state.isUpdating) { onStartUpdate(true) }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedEllipsisText(
                                    text = when {
                                        state.isUpdating -> trUi("正在下载内核...", "Downloading kernel...")
                                        state.latestVersion != null -> trUi("下载官方内核 v${state.latestVersion}", "Download kernel v${state.latestVersion}")
                                        else -> trUi("下载官方 CLI 内核", "Download official CLI kernel")
                                    },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.onAccent,
                                    animate = state.isUpdating
                                )
                            }
                        } else if (state.hasUpdate && state.latestVersion != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (state.isUpdating) 0.5f else 1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accent)
                                    .clickable(enabled = !state.isUpdating) { onStartUpdate(false) }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedEllipsisText(
                                    text = if (state.isUpdating) trUi("正在更新...", "Updating...") else trUi("一键更新至 v${state.latestVersion}", "Update to v${state.latestVersion}"),
                                    fontSize = 14.sp,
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
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedEllipsisText(
                                    text = if (state.isChecking) trUi("正在检查...", "Checking...") else trUi("检查更新", "Check for updates"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.onAccent,
                                    animate = state.isChecking
                                )
                            }
                        }

                        if (state.isHotUpdated && !state.isUpdating && (state.previousVersion != null || com.antigravity.mobile.BuildConfig.INCLUDES_BUNDLED_CLI)) {
                            val targetVer = state.previousVersion ?: BUNDLED_CLI_VERSION
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.redBg)
                                    .clickable(onClick = onResetToBundled)
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = trUi("回退上一个安装的版本 v$targetVer", "Rollback to previous version v$targetVer"),
                                    fontSize = 13.5.sp,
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
        return if (remainingPercent >= 100) AppI18n.tr("满额", "Full") else AppI18n.tr("重置时间待定", "Reset pending")
    }
    val epochMs = runCatching {
        val clean = raw.substringBefore('.').removeSuffix("Z")
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        sdf.parse(clean)?.time ?: 0L
    }.getOrDefault(0L)
    if (epochMs <= 86_400_000L) {
        return if (remainingPercent >= 100) AppI18n.tr("满额", "Full") else AppI18n.tr("重置时间待定", "Reset pending")
    }
    val diffMs = epochMs - System.currentTimeMillis()
    if (diffMs <= 0L) return AppI18n.tr("即将重置", "Resetting soon")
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
        days > 0 -> AppI18n.tr("${days}天${hours}小时后", "in ${days}d ${hours}h")
        hours > 0 -> AppI18n.tr("${hours}小时${mins}分后", "in ${hours}h ${mins}m")
        else -> AppI18n.tr("${mins.coerceAtLeast(1)}分钟后", "in ${mins.coerceAtLeast(1)}m")
    }
    return AppI18n.tr("$rel 重置 ($localClock)", "Resets $rel ($localClock)")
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
    onOpenSignIn: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val maxHeightDp = (LocalConfiguration.current.screenHeightDp * 0.85f).dp
    val isSignedIn = profile.email.isNotBlank() || profile.displayName.isNotBlank()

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
                Text(trUi("账号与模型额度", "Account & Quota"), fontSize = 18.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onRefresh, enabled = !quota.isLoading, modifier = Modifier.size(36.dp)) {
                        if (quota.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = trUi("刷新", "Refresh"), tint = c.textSecondary, modifier = Modifier.size(19.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.surfaceElevated)
                            .appleSpringPress(pressedScale = 0.94f) { dismiss() }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(trUi("关闭", "Close"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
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
                        .then(if (!isSignedIn) Modifier.clickable { onOpenSignIn() } else Modifier)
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
                                text = profile.displayName.ifBlank { profile.email.ifBlank { trUi("尚未获取账号信息", "No account info yet") } },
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
                            text = if (mode == ExecutionMode.ROOT) "ROOT" else trUi("普通", "Standard"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (mode == ExecutionMode.ROOT) c.onAccentContainer else c.textSecondary
                        )
                    }
                }

                if (isSignedIn && !quota.error.isNullOrBlank()) {
                    Text(
                        text = quota.error,
                        fontSize = 12.sp,
                        color = c.amber,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                if (!isSignedIn) {
                    Button(
                        onClick = onOpenSignIn,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Text(trUi("登录 Google 账号", "Sign in with Google"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                } else if (quota.groups.isEmpty()) {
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
                            text = if (quota.isLoading) {
                                trUi("正在拉取各模型实时额度...", "Loading live model quotas...")
                            } else {
                                trUi("暂无额度数据，请点击右上角刷新", "No quota data yet. Tap refresh above.")
                            },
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
                        Text(trUi("AI Credits 剩余额度", "AI Credits remaining"), fontSize = 13.sp, color = c.textSecondary)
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
                        text = trUi("数据更新于 $timeLabel", "Updated at $timeLabel"),
                        fontSize = 11.5.sp,
                        color = c.textMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

internal data class ActiveSlashToken(
    val startIndex: Int,
    val endIndex: Int,
    val query: String
)

internal fun extractActiveSlashToken(value: TextFieldValue): ActiveSlashToken? {
    if (!value.selection.collapsed) return null
    val text = value.text
    val cursor = value.selection.start.coerceIn(0, text.length)
    if (cursor == 0) return null
    var chunkStart = cursor
    while (chunkStart > 0 && !text[chunkStart - 1].isWhitespace()) {
        chunkStart--
    }
    val slashIdx = text.lastIndexOf('/', startIndex = cursor - 1)
    if (slashIdx < chunkStart) return null
    val chunk = text.substring(chunkStart, cursor)
    if (chunk.contains("://") || (slashIdx > 0 && text[slashIdx - 1] == ':')) return null
    if (text.indexOf('/', startIndex = chunkStart) != slashIdx) return null
    val query = text.substring(slashIdx + 1, cursor)
    if (query.length > 40) return null
    return ActiveSlashToken(startIndex = slashIdx, endIndex = cursor, query = query)
}

internal object UiForegroundGuard {
    val isMainScreenForeground = MutableStateFlow(false)
}

@Composable
fun PlanModeBanner(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val c = agyColors()
    val corner = if (compact) 13.dp else 14.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 0.dp else 14.dp, vertical = if (compact) 2.dp else 3.dp)
            .clip(RoundedCornerShape(corner))
            .background(c.surfaceElevated)
            .border(0.6.dp, c.border, RoundedCornerShape(corner))
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 6.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Visibility,
            contentDescription = null,
            tint = c.textSecondary,
            modifier = Modifier.size(14.5.dp)
        )
        Text(
            text = trUi("规划模式 · 仅分析与制定方案", "Plan mode · Read-only analysis & planning"),
            fontSize = if (compact) 11.5.sp else 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(c.surfaceSubtle)
                .border(0.5.dp, c.border.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                .appleSpringPress(pressedScale = 0.92f, onClick = onExit)
                .padding(horizontal = 9.dp, vertical = 3.dp)
        ) {
            Text(
                text = trUi("退出", "Exit"),
                fontSize = if (compact) 11.sp else 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
fun PlanApprovalCard(
    summary: String,
    onApprove: () -> Unit,
    onRevise: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val c = agyColors()
    val corner = if (compact) 16.dp else 18.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 0.dp else 14.dp, vertical = if (compact) 2.dp else 4.dp)
            .clip(RoundedCornerShape(corner))
            .background(c.surfaceElevated)
            .border(0.6.dp, c.border, RoundedCornerShape(corner))
            .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 10.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Checklist,
                contentDescription = null,
                tint = c.accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = trUi("方案已就绪", "Plan ready"),
                fontSize = if (compact) 13.sp else 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textPrimary
            )
        }
        if (summary.isNotBlank()) {
            Text(
                text = summary.trim(),
                fontSize = if (compact) 12.sp else 12.5.sp,
                lineHeight = if (compact) 17.sp else 18.sp,
                color = c.textSecondary,
                maxLines = if (compact) 2 else 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.surfaceSubtle)
                    .border(0.6.dp, c.border, RoundedCornerShape(999.dp))
                    .appleSpringPress(pressedScale = 0.94f, onClick = onRevise)
                    .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 6.dp else 7.dp)
            ) {
                Text(
                    text = trUi("继续修改", "Revise"),
                    fontSize = if (compact) 12.sp else 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.accent.copy(alpha = 0.16f))
                    .border(0.6.dp, c.accent.copy(alpha = 0.36f), RoundedCornerShape(999.dp))
                    .appleSpringPress(pressedScale = 0.94f, onClick = onApprove)
                    .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = if (compact) 6.dp else 7.dp)
            ) {
                Text(
                    text = trUi("批准执行", "Approve & Run"),
                    fontSize = if (compact) 12.sp else 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accent
                )
            }
        }
    }
}

@Composable
fun SshConfirmCardContent(
    serverName: String,
    host: String,
    username: String,
    command: String,
    reason: String,
    onDecision: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val c = agyColors()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = c.red,
                modifier = Modifier.size(if (compact) 17.dp else 18.dp)
            )
            Text(
                text = trUi("确认执行高危远程命令", "Confirm high-risk SSH command"),
                fontSize = if (compact) 14.sp else 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textPrimary
            )
        }
        Text(
            text = "$serverName ($username@$host)",
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (reason.isNotBlank()) {
            Text(
                text = reason,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = c.red.copy(alpha = 0.92f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = if (compact) 88.dp else 132.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.codeBg)
                .border(0.6.dp, c.border, RoundedCornerShape(12.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 11.dp, vertical = 9.dp)
        ) {
            Text(
                text = command,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = FontFamily.Monospace,
                color = c.textPrimary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AgyCompactButton(
                text = trUi("取消", "Cancel"),
                onClick = { onDecision(false) },
                style = AgyCompactButtonStyle.Tonal
            )
            AgyCompactButton(
                text = trUi("确认执行", "Run"),
                onClick = { onDecision(true) },
                style = AgyCompactButtonStyle.DangerTonal
            )
        }
    }
}

@Composable
fun SshConfirmDialog(
    req: SshConfirmRequest,
    onDecision: (Boolean) -> Unit
) {
    AgyCompactDialog(
        onDismissRequest = { onDecision(false) },
        maxWidth = 340.dp
    ) {
        SshConfirmCardContent(
            serverName = req.serverName,
            host = req.host,
            username = req.username,
            command = req.command,
            reason = req.reason,
            onDecision = onDecision,
            compact = false
        )
    }
}
