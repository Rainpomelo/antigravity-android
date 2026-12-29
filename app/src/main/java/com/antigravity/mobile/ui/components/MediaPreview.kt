package com.antigravity.mobile.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.theme.AgyMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

sealed class MediaPreviewItem {
    abstract val title: String
    abstract val mimeType: String
    abstract val alreadyInGallery: Boolean

    data class ImageBytes(
        val bytes: ByteArray,
        override val title: String = "",
        override val mimeType: String = "image/jpeg",
        override val alreadyInGallery: Boolean = false
    ) : MediaPreviewItem()

    data class ImagePath(
        val path: String,
        override val title: String = "",
        override val mimeType: String = "image/*",
        override val alreadyInGallery: Boolean = false
    ) : MediaPreviewItem()

    data class VideoSource(
        val pathOrUri: String,
        override val title: String = "",
        override val mimeType: String = "video/mp4",
        val requiresRootCopy: Boolean = false,
        override val alreadyInGallery: Boolean = false
    ) : MediaPreviewItem()
}

class MediaPreviewController(
    val open: (items: List<MediaPreviewItem>, initialIndex: Int) -> Unit,
    val resolveFile: suspend (path: String, isVideo: Boolean) -> Result<File> = { path, _ ->
        withContext(Dispatchers.IO) {
            val f = File(path.removePrefix("file://").trim())
            if (f.isFile && f.canRead()) Result.success(f)
            else Result.failure(IllegalStateException(AppI18n.tr("无法读取文件：$path", "Unable to read file: $path")))
        }
    }
)

val LocalMediaPreviewState = staticCompositionLocalOf<MediaPreviewController?> { null }

private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
private val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "mov", "m4v", "3gp", "avi")

private val GALLERY_DIR_PATH_REGEX = Regex(
    """^/(?:sdcard|storage/emulated/0|storage/[^/]+)/(?:dcim|pictures|movies)(?:/|$)""",
    RegexOption.IGNORE_CASE
)
private val GALLERY_EXTERNAL_DOC_REGEX = Regex(
    """^[^:]+:(?:dcim|pictures|movies)(?:/|$)""",
    RegexOption.IGNORE_CASE
)

internal fun isLocalPathInGallery(rawPath: String): Boolean {
    val clean = rawPath.removePrefix("file://").trim()
    if (clean.isEmpty()) return false
    val lower = clean.lowercase(Locale.ROOT)
    if (lower.startsWith("http://") || lower.startsWith("https://")) return false
    if (lower.startsWith("content://media/") || lower.startsWith("content://com.android.providers.media")) {
        return true
    }
    return GALLERY_DIR_PATH_REGEX.containsMatchIn(clean)
}

internal fun isUriFromGallery(context: Context, uri: Uri): Boolean {
    val authority = uri.authority.orEmpty()
    if (authority.equals("${context.packageName}.fileprovider", ignoreCase = true)) {
        return false
    }
    val lowerAuth = authority.lowercase(Locale.ROOT)
    if (uri.scheme.equals("content", ignoreCase = true)) {
        if (lowerAuth == "media" ||
            lowerAuth == "com.android.providers.media" ||
            lowerAuth == "com.android.providers.media.documents" ||
            lowerAuth.contains("photopicker") ||
            lowerAuth.contains("gallery")
        ) {
            return true
        }
        if (lowerAuth == "com.android.externalstorage.documents") {
            val docId = runCatching {
                android.provider.DocumentsContract.getDocumentId(uri)
            }.getOrNull().orEmpty()
            if (GALLERY_EXTERNAL_DOC_REGEX.containsMatchIn(docId)) return true
        }
    }
    return isLocalPathInGallery(uri.toString()) || isLocalPathInGallery(uri.path.orEmpty())
}

internal fun classifyMediaPath(rawPath: String): Pair<Boolean, Boolean> {
    val clean = rawPath.substringBefore('#').substringBefore('?').trim()
    val ext = clean.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return (ext in IMAGE_EXTS) to (ext in VIDEO_EXTS)
}

internal fun guessMediaMimeType(rawPath: String): String {
    val clean = rawPath.substringBefore('#').substringBefore('?').trim()
    return when (clean.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "heic", "heif" -> "image/heic"
        "jpg", "jpeg" -> "image/jpeg"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "avi" -> "video/x-msvideo"
        else -> "*/*"
    }
}

private fun decodeSampledBitmapBytes(bytes: ByteArray, maxDimPx: Int = 2560): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while ((bounds.outWidth / sample) > maxDimPx || (bounds.outHeight / sample) > maxDimPx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}.getOrNull()

private fun decodeSampledBitmapFile(file: File, maxDimPx: Int = 2560): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while ((bounds.outWidth / sample) > maxDimPx || (bounds.outHeight / sample) > maxDimPx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeFile(file.absolutePath, opts)
}.getOrNull()

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return if (mins >= 60L) {
        val hrs = mins / 60L
        val remMin = mins % 60L
        String.format(Locale.US, "%d:%02d:%02d", hrs, remMin, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private suspend fun saveMediaItemToGallery(
    context: Context,
    item: MediaPreviewItem,
    resolveFile: suspend (String, Boolean) -> Result<File>
): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val isVideo = item is MediaPreviewItem.VideoSource
        val fallbackExt = when {
            isVideo -> "mp4"
            item.mimeType.contains("png", true) -> "png"
            item.mimeType.contains("webp", true) -> "webp"
            else -> "jpg"
        }
        val rawName = item.title.ifBlank { "antigravity_${System.currentTimeMillis()}.$fallbackExt" }
        val fileName = if (rawName.contains('.')) rawName else "$rawName.$fallbackExt"
        val resolvedMime = guessMediaMimeType(fileName).takeIf { it != "*/*" }
            ?: if (isVideo) "video/mp4" else "image/jpeg"

        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                if (isVideo) "Movies/Antigravity" else "Pictures/Antigravity"
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val outUri = resolver.insert(collection, values) ?: error(AppI18n.tr("创建相册记录失败", "Failed to create gallery entry"))
        try {
            resolver.openOutputStream(outUri)?.use { out ->
                when (item) {
                    is MediaPreviewItem.ImageBytes -> out.write(item.bytes)
                    is MediaPreviewItem.ImagePath -> {
                        val f = resolveFile(item.path, false).getOrThrow()
                        f.inputStream().use { it.copyTo(out) }
                    }
                    is MediaPreviewItem.VideoSource -> {
                        if (item.pathOrUri.startsWith("http://", true) || item.pathOrUri.startsWith("https://", true)) {
                            error(AppI18n.tr("暂不支持直接保存网络视频链接", "Saving remote video URLs directly is not supported"))
                        }
                        val f = resolveFile(item.pathOrUri, true).getOrThrow()
                        f.inputStream().use { it.copyTo(out) }
                    }
                }
            } ?: error(AppI18n.tr("写入相册失败", "Failed to write to gallery"))
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(outUri, values, null, null)
            fileName
        } catch (e: Exception) {
            resolver.delete(outUri, null, null)
            throw e
        }
    }
}

@Composable
fun MediaPreviewDialog(
    items: List<MediaPreviewItem>,
    initialIndex: Int = 0,
    resolveFile: suspend (path: String, isVideo: Boolean) -> Result<File>,
    onDismiss: () -> Unit
) {
    if (items.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeStart = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart) { items.size }

    var chromeVisible by remember { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }

    val backdropAlpha = remember { Animatable(0f) }
    val contentScale = remember { Animatable(0.90f) }

    LaunchedEffect(Unit) {
        launch { backdropAlpha.animateTo(1f, tween(200)) }
        launch { contentScale.animateTo(1f, AgyMotion.ApplePopupScaleSpring) }
    }

    fun requestDismiss() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            val j1 = launch { backdropAlpha.animateTo(0f, tween(170)) }
            val j2 = launch { contentScale.animateTo(0.90f, AgyMotion.ApplePopupExitSpring) }
            j1.join()
            j2.join()
            onDismiss()
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    Dialog(
        onDismissRequest = { requestDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.apply {
                setDimAmount(0f)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                setWindowAnimations(0)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                @Suppress("DEPRECATION")
                statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                navigationBarColor = android.graphics.Color.TRANSPARENT
            }
        }

        val currentItem = items.getOrNull(pagerState.currentPage) ?: items.first()
        val isInGallery = currentItem.alreadyInGallery || when (currentItem) {
            is MediaPreviewItem.ImagePath -> isLocalPathInGallery(currentItem.path)
            is MediaPreviewItem.VideoSource -> isLocalPathInGallery(currentItem.pathOrUri)
            is MediaPreviewItem.ImageBytes -> false
        }
        val canSave = !isInGallery && (
            currentItem !is MediaPreviewItem.VideoSource ||
                (!currentItem.pathOrUri.startsWith("http://", true) && !currentItem.pathOrUri.startsWith("https://", true))
            )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha.value.coerceIn(0f, 1f)))
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isCurrentPageZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = contentScale.value
                        scaleX = s
                        scaleY = s
                        alpha = backdropAlpha.value.coerceIn(0f, 1f)
                    }
            ) { page ->
                val item = items[page]
                val isActive = pagerState.currentPage == page
                when (item) {
                    is MediaPreviewItem.ImageBytes -> ZoomableImagePage(
                        itemKey = item,
                        isActivePage = isActive,
                        loadBitmap = { withContext(Dispatchers.IO) { decodeSampledBitmapBytes(item.bytes) } },
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onZoomChanged = { z -> if (isActive) isCurrentPageZoomed = z },
                        errorFallbackPath = null
                    )
                    is MediaPreviewItem.ImagePath -> ZoomableImagePage(
                        itemKey = item.path,
                        isActivePage = isActive,
                        loadBitmap = {
                            val res = resolveFile(item.path, false)
                            val f = res.getOrThrow()
                            withContext(Dispatchers.IO) { decodeSampledBitmapFile(f) }
                                ?: error(AppI18n.tr("无法解码图片", "Unable to decode image"))
                        },
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onZoomChanged = { z -> if (isActive) isCurrentPageZoomed = z },
                        errorFallbackPath = item.path
                    )
                    is MediaPreviewItem.VideoSource -> VideoPlayerPage(
                        item = item,
                        isActivePage = isActive && !isClosing,
                        chromeVisible = chromeVisible,
                        resolveFile = resolveFile,
                        onToggleChrome = { chromeVisible = !chromeVisible }
                    )
                }
            }

            // Top chrome bar
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        val titleText = currentItem.title.ifBlank {
                            if (currentItem is MediaPreviewItem.VideoSource) trUi("视频预览", "Video preview") else trUi("图片预览", "Image preview")
                        }
                        Text(
                            text = titleText,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (items.size > 1) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${items.size}",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (canSave) {
                            Row(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .appleSpringPress(pressedScale = 0.90f, enabled = !isSaving) {
                                        isSaving = true
                                        scope.launch {
                                            val res = saveMediaItemToGallery(context, currentItem, resolveFile)
                                            isSaving = false
                                            res.onSuccess { name ->
                                                Toast.makeText(context, AppI18n.tr("已保存到相册：$name", "Saved to Photos: $name"), Toast.LENGTH_SHORT).show()
                                            }.onFailure { err ->
                                                Toast.makeText(context, AppI18n.tr("保存失败：${err.message}", "Save failed: ${err.message}"), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 1.8.dp,
                                        color = Color.White
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.AddPhotoAlternate,
                                        contentDescription = trUi("存相册", "Save"),
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Text(
                                    text = if (isSaving) trUi("保存中", "Saving") else trUi("存相册", "Save"),
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .appleSpringPress(pressedScale = 0.88f) { requestDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = trUi("关闭预览", "Close preview"),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImagePage(
    itemKey: Any,
    isActivePage: Boolean,
    loadBitmap: suspend () -> Bitmap?,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    errorFallbackPath: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var imageBitmap by remember(itemKey) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(itemKey) { mutableStateOf(true) }
    var errorMsg by remember(itemKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(itemKey) {
        isLoading = true
        errorMsg = null
        val res = runCatching { loadBitmap() }
        res.onSuccess { bmp ->
            if (bmp != null) imageBitmap = bmp.asImageBitmap() else errorMsg = AppI18n.tr("无法解码图片", "Unable to decode image")
        }.onFailure { e ->
            errorMsg = e.message ?: AppI18n.tr("加载图片失败", "Failed to load image")
        }
        isLoading = false
    }

    val scale = remember(itemKey) { Animatable(1f) }
    val offsetX = remember(itemKey) { Animatable(0f) }
    val offsetY = remember(itemKey) { Animatable(0f) }

    LaunchedEffect(isActivePage) {
        if (!isActivePage && scale.value > 1f) {
            scale.snapTo(1f)
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
        }
    }

    LaunchedEffect(scale.value) {
        onZoomChanged(scale.value > 1.05f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(itemKey) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = { tapOffset ->
                        scope.launch {
                            if (scale.value > 1.05f) {
                                launch { scale.animateTo(1f, AgyMotion.AppleDialogScaleSpring) }
                                launch { offsetX.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
                                launch { offsetY.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
                            } else {
                                val targetScale = 2.5f
                                val maxTx = (size.width * (targetScale - 1f)) / 2f
                                val maxTy = (size.height * (targetScale - 1f)) / 2f
                                val tx = ((size.width / 2f - tapOffset.x) * (targetScale - 1f)).coerceIn(-maxTx, maxTx)
                                val ty = ((size.height / 2f - tapOffset.y) * (targetScale - 1f)).coerceIn(-maxTy, maxTy)
                                launch { scale.animateTo(targetScale, AgyMotion.AppleDialogScaleSpring) }
                                launch { offsetX.animateTo(tx, AgyMotion.AppleDialogScaleSpring) }
                                launch { offsetY.animateTo(ty, AgyMotion.AppleDialogScaleSpring) }
                            }
                        }
                    }
                )
            }
            .pointerInput(itemKey) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val isZoomed = scale.value > 1.02f
                        if (pointerCount >= 2 || isZoomed) {
                            val nextScale = (scale.value * zoomChange).coerceIn(1f, 5f)
                            val maxTx = (size.width * (nextScale - 1f)) / 2f
                            val maxTy = (size.height * (nextScale - 1f)) / 2f
                            val nextX = if (nextScale > 1.01f) (offsetX.value + panChange.x).coerceIn(-maxTx, maxTx) else 0f
                            val nextY = if (nextScale > 1.01f) (offsetY.value + panChange.y).coerceIn(-maxTy, maxTy) else 0f
                            scope.launch {
                                scale.snapTo(nextScale)
                                offsetX.snapTo(nextX)
                                offsetY.snapTo(nextY)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale.value < 1.03f) {
                        scope.launch {
                            launch { scale.animateTo(1f, AgyMotion.AppleDialogScaleSpring) }
                            launch { offsetX.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
                            launch { offsetY.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoading -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            errorMsg != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 32.dp)
            ) {
                Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(40.dp))
                Text(errorMsg.orEmpty(), color = Color.White.copy(alpha = 0.85f), fontSize = 13.5.sp)
                if (!errorFallbackPath.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable {
                                copyTextToClipboard(context, errorFallbackPath)
                                Toast.makeText(context, AppI18n.tr("已复制路径", "Path copied"), Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(trUi("复制路径", "Copy path"), color = Color.White, fontSize = 12.5.sp)
                    }
                }
            }
            imageBitmap != null -> Image(
                bitmap = imageBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        translationX = offsetX.value
                        translationY = offsetY.value
                    }
            )
        }

        if (scale.value > 1.08f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable {
                        scope.launch {
                            launch { scale.animateTo(1f, AgyMotion.AppleDialogScaleSpring) }
                            launch { offsetX.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
                            launch { offsetY.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = String.format(Locale.US, trUi("%.1f×  点击还原", "%.1f×  Tap to reset"), scale.value),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun VideoPlayerPage(
    item: MediaPreviewItem.VideoSource,
    isActivePage: Boolean,
    chromeVisible: Boolean,
    resolveFile: suspend (path: String, isVideo: Boolean) -> Result<File>,
    onToggleChrome: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var playableUri by remember(item.pathOrUri) { mutableStateOf<Uri?>(null) }
    var isStaging by remember(item.pathOrUri) { mutableStateOf(true) }
    var errorMsg by remember(item.pathOrUri) { mutableStateOf<String?>(null) }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(item.pathOrUri) { mutableStateOf(false) }
    var isPlaying by remember(item.pathOrUri) { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var durationMs by remember(item.pathOrUri) { mutableLongStateOf(0L) }
    var positionMs by remember(item.pathOrUri) { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(item.pathOrUri) {
        isStaging = true
        errorMsg = null
        val src = item.pathOrUri.trim()
        if (src.startsWith("http://", true) || src.startsWith("https://", true) || src.startsWith("content://", true)) {
            playableUri = Uri.parse(src)
        } else {
            val res = resolveFile(src, true)
            res.onSuccess { f ->
                playableUri = Uri.fromFile(f)
            }.onFailure { e ->
                errorMsg = e.message ?: AppI18n.tr("无法读取视频文件", "Unable to read video file")
            }
        }
        isStaging = false
    }

    LaunchedEffect(isActivePage, isPrepared) {
        val vv = videoViewRef ?: return@LaunchedEffect
        if (!isActivePage) {
            if (vv.isPlaying) vv.pause()
            isPlaying = false
        } else if (isPrepared && !vv.isPlaying && positionMs == 0L) {
            vv.start()
            isPlaying = true
        }
    }

    LaunchedEffect(isMuted, mediaPlayerRef) {
        val vol = if (isMuted) 0f else 1f
        runCatching { mediaPlayerRef?.setVolume(vol, vol) }
    }

    LaunchedEffect(isPlaying, isScrubbing, isPrepared) {
        while (isPlaying && isPrepared && !isScrubbing) {
            val vv = videoViewRef
            if (vv != null) {
                positionMs = vv.currentPosition.toLong().coerceAtLeast(0L)
                if (!vv.isPlaying) {
                    isPlaying = false
                }
            }
            delay(200L)
        }
    }

    DisposableEffect(lifecycleOwner, videoViewRef) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                videoViewRef?.takeIf { it.isPlaying }?.pause()
                isPlaying = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
        }
    }

    DisposableEffect(item.pathOrUri) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            videoViewRef = null
            mediaPlayerRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onToggleChrome() },
        contentAlignment = Alignment.Center
    ) {
        when {
            isStaging -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            errorMsg != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 32.dp)
            ) {
                Icon(Icons.Rounded.VideocamOff, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(40.dp))
                Text(errorMsg.orEmpty(), color = Color.White.copy(alpha = 0.85f), fontSize = 13.5.sp)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable {
                            copyTextToClipboard(context, item.pathOrUri)
                            Toast.makeText(context, AppI18n.tr("已复制视频路径", "Video path copied"), Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(trUi("复制路径", "Copy path"), color = Color.White, fontSize = 12.5.sp)
                }
            }
            playableUri != null -> {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            val vv = VideoView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    Gravity.CENTER
                                )
                                setOnPreparedListener { mp ->
                                    mediaPlayerRef = mp
                                    mp.isLooping = false
                                    val vol = if (isMuted) 0f else 1f
                                    mp.setVolume(vol, vol)
                                    durationMs = mp.duration.toLong().coerceAtLeast(0L)
                                    isPrepared = true
                                    if (isActivePage) {
                                        start()
                                        isPlaying = true
                                    }
                                }
                                setOnCompletionListener {
                                    isPlaying = false
                                    positionMs = durationMs
                                }
                                setOnErrorListener { _, what, extra ->
                                    errorMsg = AppI18n.tr(
                                        "无法播放视频（code=$what/$extra）",
                                        "Unable to play video (code=$what/$extra)"
                                    )
                                    isPlaying = false
                                    true
                                }
                                setVideoURI(playableUri)
                            }
                            videoViewRef = vv
                            addView(vv)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (!isPrepared) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                }

                // Center Play/Pause button overlay
                AnimatedVisibility(
                    visible = isPrepared && (chromeVisible || !isPlaying),
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .appleSpringPress(pressedScale = 0.88f) {
                                val vv = videoViewRef ?: return@appleSpringPress
                                if (vv.isPlaying) {
                                    vv.pause()
                                    isPlaying = false
                                } else {
                                    if (durationMs > 0L && positionMs >= durationMs - 200L) {
                                        vv.seekTo(0)
                                        positionMs = 0L
                                    }
                                    vv.start()
                                    isPlaying = true
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) trUi("暂停", "Pause") else trUi("播放", "Play"),
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // Bottom playback control bar
                AnimatedVisibility(
                    visible = isPrepared && chromeVisible,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val vv = videoViewRef ?: return@IconButton
                                if (vv.isPlaying) {
                                    vv.pause()
                                    isPlaying = false
                                } else {
                                    if (durationMs > 0L && positionMs >= durationMs - 200L) {
                                        vv.seekTo(0)
                                        positionMs = 0L
                                    }
                                    vv.start()
                                    isPlaying = true
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) trUi("暂停", "Pause") else trUi("播放", "Play"),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Text(
                            text = formatDurationMs(positionMs),
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )

                        Slider(
                            value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            onValueChange = { frac ->
                                isScrubbing = true
                                positionMs = (frac * durationMs).toLong().coerceIn(0L, durationMs)
                            },
                            onValueChangeFinished = {
                                videoViewRef?.seekTo(positionMs.toInt())
                                isScrubbing = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = formatDurationMs(durationMs),
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )

                        IconButton(
                            onClick = { isMuted = !isMuted },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuted) trUi("取消静音", "Unmute") else trUi("静音", "Mute"),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
