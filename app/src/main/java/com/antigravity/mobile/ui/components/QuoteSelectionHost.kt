package com.antigravity.mobile.ui.components

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.antigravity.mobile.core.QuotedSnippet
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

private class InterceptingClipboard(
    private val delegate: Clipboard,
    private val pendingCapture: AtomicReference<((String) -> Unit)?>
) : Clipboard {
    override suspend fun getClipEntry(): ClipEntry? = delegate.getClipEntry()

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val cb = pendingCapture.getAndSet(null)
        if (cb != null) {
            val text = clipEntry?.clipData
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.text
                ?.toString()
                .orEmpty()
            withContext(Dispatchers.Main.immediate) {
                cb(text)
            }
            return
        }
        delegate.setClipEntry(clipEntry)
    }

    override val nativeClipboard: android.content.ClipboardManager
        get() = delegate.nativeClipboard
}

private data class ActiveSelectionMenu(
    val dataProvider: TextContextMenuDataProvider,
    val session: TextContextMenuSession
)

internal class SelectionToolbarOverlayData(
    val token: Any,
    val anchorBoundsInWindow: Rect,
    val showQuote: Boolean,
    val showSideAsk: Boolean,
    val showCopy: Boolean,
    val showSelectAll: Boolean,
    val onQuoteClick: () -> Unit,
    val onSideAskClick: () -> Unit,
    val onCopyClick: () -> Unit,
    val onSelectAllClick: () -> Unit,
    val onDismiss: () -> Unit
)

class SelectionToolbarOverlayState {
    internal var activeOverlay by mutableStateOf<SelectionToolbarOverlayData?>(null)
}

val LocalSelectionToolbarHost = staticCompositionLocalOf<SelectionToolbarOverlayState?> { null }

/**
 * SelectionContainer with a Liquid Glass floating pill toolbar offering:
 * 「引用」 (quote into composer), 「提问」 (open side-question sheet), 「复制」, and 「全选」.
 * When hosted inside a [LocalSelectionToolbarHost], delegates rendering to [SelectionToolbarOverlayLayer]
 * so the pill shares the exact window backdrop blur (true glass, live particles, zero cross-window glitches).
 */
@Composable
fun QuoteableSelectionContainer(
    modifier: Modifier = Modifier,
    onQuote: ((String) -> Unit)? = null,
    onSideAsk: ((String) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val c = agyColors()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val overlayHost = LocalSelectionToolbarHost.current
    val isOverlayWindow = remember(view) {
        (view.rootView.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    }
    val outerClipboard = LocalClipboard.current
    val pendingCapture = remember { AtomicReference<((String) -> Unit)?>(null) }
    val interceptingClipboard = remember(outerClipboard) {
        InterceptingClipboard(outerClipboard, pendingCapture)
    }

    val latestOnQuote by rememberUpdatedState(onQuote)
    val latestOnSideAsk by rememberUpdatedState(onSideAsk)

    var hostCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var activeMenu by remember { mutableStateOf<ActiveSelectionMenu?>(null) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }

    val toolbarProvider = remember {
        object : TextContextMenuProvider {
            override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
                val closed = CompletableDeferred<Unit>()
                val session = object : TextContextMenuSession {
                    override fun close() {
                        closed.complete(Unit)
                    }
                }
                val entry = ActiveSelectionMenu(dataProvider = dataProvider, session = session)
                activeMenu = entry
                try {
                    closed.await()
                } finally {
                    if (activeMenu === entry) {
                        activeMenu = null
                    }
                    pendingCapture.set(null)
                }
            }
        }
    }

    val menu = activeMenu
    val coords = hostCoords

    val components = menu?.dataProvider?.data()?.components
    val copyItem = components?.filterIsInstance<TextContextMenuItem>()
        ?.firstOrNull { it.key == TextContextMenuKeys.CopyKey }
    val selectAllItem = components?.filterIsInstance<TextContextMenuItem>()
        ?.firstOrNull { it.key == TextContextMenuKeys.SelectAllKey }

    val showQuote = menu != null && latestOnQuote != null && copyItem != null
    val showSideAsk = menu != null && latestOnSideAsk != null && copyItem != null
    val showCopy = menu != null && copyItem != null
    val showSelectAll = menu != null && selectAllItem != null
    val hasAnyAction = showQuote || showSideAsk || showCopy || showSelectAll

    val onQuoteAction: () -> Unit = {
        val m = menu
        val ci = copyItem
        if (m != null && ci != null) {
            pendingCapture.set { captured ->
                val clean = captured.trim()
                m.session.close()
                focusManager.clearFocus()
                if (clean.isNotEmpty()) {
                    latestOnQuote?.invoke(clean)
                }
            }
            ci.onClick.invoke(m.session)
        }
    }
    val onSideAskAction: () -> Unit = {
        val m = menu
        val ci = copyItem
        if (m != null && ci != null) {
            pendingCapture.set { captured ->
                val clean = captured.trim()
                m.session.close()
                focusManager.clearFocus()
                if (clean.isNotEmpty()) {
                    latestOnSideAsk?.invoke(clean)
                }
            }
            ci.onClick.invoke(m.session)
        }
    }
    val onCopyAction: () -> Unit = {
        val m = menu
        val ci = copyItem
        if (m != null && ci != null) {
            pendingCapture.set(null)
            ci.onClick.invoke(m.session)
            scope.launch {
                m.session.close()
                focusManager.clearFocus()
            }
        }
    }
    val onSelectAllAction: () -> Unit = {
        val m = menu
        val sa = selectAllItem
        if (m != null && sa != null) {
            sa.onClick.invoke(m.session)
        }
    }
    val onDismissAction: () -> Unit = {
        menu?.session?.close()
    }

    // Publish into same-window overlay layer when available so pill renders real blurred glass
    if (overlayHost != null) {
        val anchorWindowRect = if (menu != null && hasAnyAction && coords != null && coords.isAttached) {
            val localBounds = runCatching { menu.dataProvider.contentBounds(coords) }.getOrNull()
            if (localBounds != null) {
                val tl = coords.localToWindow(localBounds.topLeft)
                val br = coords.localToWindow(localBounds.bottomRight)
                Rect(tl, br)
            } else {
                coords.boundsInWindow()
            }
        } else {
            null
        }
        val latestOnQuoteClick by rememberUpdatedState(onQuoteAction)
        val latestOnSideAskClick by rememberUpdatedState(onSideAskAction)
        val latestOnCopyClick by rememberUpdatedState(onCopyAction)
        val latestOnSelectAllClick by rememberUpdatedState(onSelectAllAction)
        val latestOnDismiss by rememberUpdatedState(onDismissAction)

        SideEffect {
            if (menu != null && anchorWindowRect != null) {
                overlayHost.activeOverlay = SelectionToolbarOverlayData(
                    token = menu.session,
                    anchorBoundsInWindow = anchorWindowRect,
                    showQuote = showQuote,
                    showSideAsk = showSideAsk,
                    showCopy = showCopy,
                    showSelectAll = showSelectAll,
                    onQuoteClick = { latestOnQuoteClick() },
                    onSideAskClick = { latestOnSideAskClick() },
                    onCopyClick = { latestOnCopyClick() },
                    onSelectAllClick = { latestOnSelectAllClick() },
                    onDismiss = { latestOnDismiss() }
                )
            }
        }

        DisposableEffect(overlayHost, menu?.session) {
            val token = menu?.session
            onDispose {
                if (token != null && overlayHost.activeOverlay?.token === token) {
                    overlayHost.activeOverlay = null
                }
            }
        }
    }

    Box(
        modifier = modifier.onGloballyPositioned { hostCoords = it }
    ) {
        CompositionLocalProvider(
            LocalTextContextMenuToolbarProvider provides toolbarProvider,
            LocalClipboard provides interceptingClipboard
        ) {
            SelectionContainer(content = content)
        }

        // Fallback when no same-window SelectionToolbarOverlayLayer is mounted above
        if (overlayHost == null && menu != null && hasAnyAction && coords != null && coords.isAttached) {
            val bounds = runCatching { menu.dataProvider.contentBounds(coords) }.getOrNull()
            val gapAbovePx = with(density) { 46.dp.roundToPx() }
            val gapBelowPx = with(density) { 10.dp.roundToPx() }
            val minPadPx = with(density) { 4.dp.roundToPx() }
            val estWidthPx = pillSize.width.takeIf { it > 0 } ?: with(density) { 210.dp.roundToPx() }
            val estHeightPx = pillSize.height.takeIf { it > 0 } ?: with(density) { 38.dp.roundToPx() }
            val popupOffset = if (bounds != null) {
                val centerX = ((bounds.left + bounds.right) * 0.5f).roundToInt()
                val clampedX = (centerX - estWidthPx / 2).coerceIn(
                    minPadPx,
                    (coords.size.width - estWidthPx - minPadPx).coerceAtLeast(minPadPx)
                )
                val topY = bounds.top.roundToInt() - gapAbovePx
                val rawY = if (topY >= -with(density) { 12.dp.roundToPx() }) {
                    topY
                } else {
                    bounds.bottom.roundToInt() + gapBelowPx
                }
                val finalY = if (isOverlayWindow) {
                    rawY.coerceIn(0, (coords.size.height - estHeightPx).coerceAtLeast(0))
                } else {
                    rawY
                }
                IntOffset(clampedX, finalY)
            } else {
                IntOffset(0, if (isOverlayWindow) 0 else -gapAbovePx)
            }

            val fallbackPill: @Composable () -> Unit = {
                SelectionGlassPill(
                    backdrop = null,
                    isDark = c.isDark,
                    baseBg = c.bg,
                    transparentBackdrop = false,
                    showQuote = showQuote,
                    showSideAsk = showSideAsk,
                    showCopy = showCopy,
                    showSelectAll = showSelectAll,
                    onQuoteClick = onQuoteAction,
                    onSideAskClick = onSideAskAction,
                    onCopyClick = onCopyAction,
                    onSelectAllClick = onSelectAllAction,
                    modifier = Modifier.onSizeChanged { pillSize = it }
                )
            }

            if (isOverlayWindow) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { popupOffset }
                        .zIndex(50f)
                ) {
                    fallbackPill()
                }
            } else {
                Popup(
                    alignment = Alignment.TopStart,
                    offset = popupOffset,
                    onDismissRequest = onDismissAction,
                    properties = PopupProperties(
                        focusable = false,
                        dismissOnClickOutside = true,
                        dismissOnBackPress = true,
                        clippingEnabled = false
                    )
                ) {
                    fallbackPill()
                }
            }
        }
    }
}

/**
 * Same-window non-blocking overlay layer that renders the active text-selection pill
 * using real [HyperSoftGlassSurface] blur & refraction against [backdrop].
 */
@Composable
fun SelectionToolbarOverlayLayer(
    host: SelectionToolbarOverlayState,
    backdrop: SoftGlassBackdropState?,
    isDark: Boolean,
    baseBg: Color,
    transparentBackdrop: Boolean = false,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var layerOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var layerSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }

    val data = host.activeOverlay

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                layerOriginInWindow = coords.positionInWindow()
                layerSize = coords.size
            }
    ) {
        if (data != null && layerSize.width > 0 && layerSize.height > 0) {
            val edgePadPx = with(density) { 8.dp.roundToPx() }
            val gapPx = with(density) { 10.dp.roundToPx() }
            val estW = pillSize.width.takeIf { it > 0 } ?: with(density) { 216.dp.roundToPx() }
            val estH = pillSize.height.takeIf { it > 0 } ?: with(density) { 40.dp.roundToPx() }

            val localLeft = data.anchorBoundsInWindow.left - layerOriginInWindow.x
            val localRight = data.anchorBoundsInWindow.right - layerOriginInWindow.x
            val localTop = data.anchorBoundsInWindow.top - layerOriginInWindow.y
            val localBottom = data.anchorBoundsInWindow.bottom - layerOriginInWindow.y

            val centerX = ((localLeft + localRight) * 0.5f).roundToInt()
            val clampedX = (centerX - estW / 2).coerceIn(
                edgePadPx,
                (layerSize.width - estW - edgePadPx).coerceAtLeast(edgePadPx)
            )
            val aboveY = localTop.roundToInt() - estH - gapPx
            val rawY = if (aboveY >= edgePadPx) {
                aboveY
            } else {
                localBottom.roundToInt() + gapPx
            }
            val clampedY = rawY.coerceIn(
                edgePadPx,
                (layerSize.height - estH - edgePadPx).coerceAtLeast(edgePadPx)
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(clampedX, clampedY) }
            ) {
                SelectionGlassPill(
                    backdrop = backdrop,
                    isDark = isDark,
                    baseBg = baseBg,
                    transparentBackdrop = transparentBackdrop,
                    showQuote = data.showQuote,
                    showSideAsk = data.showSideAsk,
                    showCopy = data.showCopy,
                    showSelectAll = data.showSelectAll,
                    onQuoteClick = data.onQuoteClick,
                    onSideAskClick = data.onSideAskClick,
                    onCopyClick = data.onCopyClick,
                    onSelectAllClick = data.onSelectAllClick,
                    modifier = Modifier.onSizeChanged { pillSize = it }
                )
            }
        }
    }
}

@Composable
private fun SelectionGlassPill(
    backdrop: SoftGlassBackdropState?,
    isDark: Boolean,
    baseBg: Color,
    transparentBackdrop: Boolean,
    showQuote: Boolean,
    showSideAsk: Boolean,
    showCopy: Boolean,
    showSelectAll: Boolean,
    onQuoteClick: () -> Unit,
    onSideAskClick: () -> Unit,
    onCopyClick: () -> Unit,
    onSelectAllClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)

    HyperSoftGlassSurface(
        backdrop = backdrop,
        isDark = isDark,
        baseBg = baseBg,
        shape = RoundedCornerShape(999.dp),
        cornerRadiusDp = 20.dp,
        blurRadiusDp = 7.5.dp,
        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
        transparentBackdrop = transparentBackdrop,
        lensRefraction = if (transparentBackdrop) 0.22f else 0.72f,
        showAmbientShadow = !transparentBackdrop,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            if (showQuote) {
                SelectionActionPillItem(
                    label = trUi("引用", "Quote"),
                    color = c.textPrimary,
                    fontWeight = FontWeight.Medium,
                    onClick = onQuoteClick
                )
            }
            if (showSideAsk) {
                SelectionActionPillItem(
                    label = trUi("提问", "Ask"),
                    color = c.textPrimary,
                    fontWeight = FontWeight.Medium,
                    onClick = onSideAskClick
                )
            }
            if ((showQuote || showSideAsk) && (showCopy || showSelectAll)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .width(0.6.dp)
                        .height(14.dp)
                        .background(dividerColor)
                )
            }
            if (showCopy) {
                SelectionActionPillItem(
                    label = trUi("复制", "Copy"),
                    color = c.textPrimary,
                    fontWeight = FontWeight.Medium,
                    onClick = onCopyClick
                )
            }
            if (showSelectAll) {
                SelectionActionPillItem(
                    label = trUi("全选", "All"),
                    color = c.textPrimary,
                    fontWeight = FontWeight.Medium,
                    onClick = onSelectAllClick
                )
            }
        }
    }
}

@Composable
private fun SelectionActionPillItem(
    label: String,
    color: Color,
    fontWeight: FontWeight,
    onClick: () -> Unit
) {
    Text(
        text = label,
        fontSize = 13.sp,
        fontWeight = fontWeight,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

/**
 * Compact stackable quote strip displayed inside the composer card above attachments.
 */
@Composable
fun ComposerQuoteStrip(
    quotes: List<QuotedSnippet>,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val c = agyColors()
    AnimatedVisibility(
        visible = quotes.isNotEmpty(),
        enter = expandVertically(
            animationSpec = AgyMotion.AppleExpandSizeSpring,
            expandFrom = Alignment.Top,
            clip = true
        ) + fadeIn(tween(150)) + scaleIn(initialScale = 0.98f, transformOrigin = TransformOrigin(0.5f, 1f)),
        exit = shrinkVertically(
            animationSpec = AgyMotion.AppleExpandSizeSpring,
            shrinkTowards = Alignment.Top,
            clip = true
        ) + fadeOut(tween(110))
    ) {
        val rowCorner = if (compact) 11.dp else 14.dp
        val fillColors = if (c.isDark) {
            listOf(Color.Black.copy(alpha = 0.36f), Color.Black.copy(alpha = 0.48f))
        } else {
            listOf(Color.White.copy(alpha = 0.74f), Color(0xFFEBEBEB).copy(alpha = 0.50f))
        }
        val rimColors = if (c.isDark) {
            listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.12f))
        } else {
            listOf(Color.White.copy(alpha = 0.85f), Color(0x289EB0C8).copy(alpha = 0.18f), Color.White.copy(alpha = 0.52f))
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = if (compact) 88.dp else 118.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
        ) {
            quotes.forEach { q ->
                val preview = remember(q.text) {
                    q.text.replace(Regex("\\s+"), " ").trim()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(rowCorner))
                        .background(Brush.verticalGradient(fillColors))
                        .drawWithContent {
                            drawContent()
                            val w = size.width
                            val h = size.height
                            if (w > 2f && h > 2f) {
                                val strokeW = 0.65.dp.toPx()
                                val half = strokeW * 0.5f
                                val r = (rowCorner.toPx() - half).coerceAtLeast(0f)
                                drawRoundRect(
                                    brush = Brush.linearGradient(
                                        colors = rimColors,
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
                        .padding(
                            horizontal = if (compact) 9.dp else 11.dp,
                            vertical = if (compact) 5.5.dp else 7.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FormatQuote,
                        contentDescription = null,
                        tint = c.textMuted,
                        modifier = Modifier.size(if (compact) 12.dp else 13.5.dp)
                    )
                    Text(
                        text = preview,
                        fontSize = if (compact) 11.sp else 12.sp,
                        lineHeight = if (compact) 14.sp else 16.sp,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = trUi("移除引用", "Remove quote"),
                        tint = c.textMuted,
                        modifier = Modifier
                            .size(if (compact) 13.dp else 15.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onRemove(q.id) }
                    )
                }
            }
        }
    }
}
