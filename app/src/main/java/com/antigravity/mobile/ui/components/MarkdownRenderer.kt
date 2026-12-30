package com.antigravity.mobile.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.isAppEn
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.theme.AgyColors
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.ceil

internal fun decodePercentEncodedUtf8(raw: String): String {
    if ('%' !in raw) return raw
    val out = ByteArrayOutputStream(raw.length)
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        if (ch == '%' && i + 2 < raw.length) {
            val hi = raw[i + 1].digitToIntOrNull(16)
            val lo = raw[i + 2].digitToIntOrNull(16)
            if (hi != null && lo != null) {
                out.write((hi shl 4) or lo)
                i += 3
                continue
            }
        }
        val bytes = ch.toString().toByteArray(Charsets.UTF_8)
        out.write(bytes)
        i++
    }
    return runCatching { out.toString(Charsets.UTF_8.name()) }.getOrDefault(raw)
}

internal fun parseFileLinkTarget(rawUrl: String): Pair<String, String> {
    val withoutScheme = when {
        rawUrl.startsWith("file:///", ignoreCase = true) -> "/" + rawUrl.substring(8)
        rawUrl.startsWith("file://", ignoreCase = true) -> rawUrl.substring(7)
        else -> rawUrl
    }
    val hashIdx = withoutScheme.indexOf('#')
    val pathPart = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
    val fragment = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""
    val decodedPath = decodePercentEncodedUtf8(pathPart)
    val lineSuffix = if (fragment.isNotBlank()) {
        val m = Regex("^L(\\d+)(?:-L?(\\d+))?$").find(fragment)
        if (m != null) {
            val start = m.groupValues[1]
            val end = m.groupValues[2]
            if (end.isNotEmpty() && end != start) ":$start-$end" else ":$start"
        } else ""
    } else ""
    return decodedPath to lineSuffix
}

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data object Divider : MdBlock()
    data object BlankLine : MdBlock()
    data class CodeBlock(val lang: String, val code: String) : MdBlock()
    data class InlineImage(val alt: String, val target: String) : MdBlock()
    data class Quote(val lines: List<String>) : MdBlock()
    data class BulletItem(val depth: Int, val text: String) : MdBlock()
    data class NumberedItem(val depth: Int, val marker: String, val text: String) : MdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock()
    data class TextLine(val text: String) : MdBlock()
}

private val ORDERED_ITEM_REGEX = Regex("^(\\d{1,3}[.)])\\s+(.*)$")
private val BULLET_ITEM_REGEX = Regex("^[-*+]\\s+(.*)$")
private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.*)$")
private val TABLE_SEP_CELL_REGEX = Regex("^:?-{2,}:?$")
private val STANDALONE_MD_IMAGE_REGEX = Regex("^!\\[([^]]*)]\\(([^)]+)\\)$")
private val STANDALONE_LOCAL_IMAGE_REGEX = Regex("^file://[^\\s]+\\.(?:png|jpe?g|webp|gif|bmp|heic|heif|svg|html?|xhtml)(?:[?#][^\\s]*)?$", RegexOption.IGNORE_CASE)
private val INLINE_MD_IMAGE_EXTRACT_REGEX = Regex("!\\[([^]]*)]\\(([^)]+)\\)")
private val INLINE_FILE_IMAGE_EXTRACT_REGEX = Regex("file://[^\\s)>\"']+\\.(?:png|jpe?g|webp|gif|bmp|heic|heif|svg|html?|xhtml)(?:[?#][^\\s)>\"']*)?", RegexOption.IGNORE_CASE)

private fun countLeadingIndentColumns(line: String): Int {
    var cols = 0
    for (ch in line) {
        when (ch) {
            ' ' -> cols += 1
            '\t' -> cols += 2
            else -> break
        }
    }
    return cols
}

private fun splitTableRow(line: String): List<String> {
    var s = line.trim()
    if (s.startsWith("|")) s = s.substring(1)
    if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
    val cells = mutableListOf<String>()
    val buf = StringBuilder()
    var i = 0
    while (i < s.length) {
        if (s[i] == '\\' && i + 1 < s.length && s[i + 1] == '|') {
            buf.append('|')
            i += 2
        } else if (s[i] == '|') {
            cells.add(buf.toString().trim())
            buf.clear()
            i++
        } else {
            buf.append(s[i])
            i++
        }
    }
    cells.add(buf.toString().trim())
    return cells
}

private fun isTableSeparatorRow(line: String): Boolean {
    if (!line.contains('|') && !line.contains('-')) return false
    val cells = splitTableRow(line)
    return cells.isNotEmpty() && cells.all { TABLE_SEP_CELL_REGEX.matches(it) }
}

private fun normalizeImageKey(raw: String): String {
    val clean = raw.trim().removeSurrounding("<", ">").substringBefore('#').substringBefore('?')
    return if (clean.startsWith("http://", true) || clean.startsWith("https://", true) || clean.startsWith("data:", true)) {
        clean
    } else {
        parseFileLinkTarget(clean).first.trim().trimEnd('/')
    }
}

private val REDUNDANT_IMAGE_LINK_LINE_REGEX = Regex(
    """^(?:\*\*)?(?:(?:图片|图像|立绘|配图|生成)?(?:文件|路径|链接|地址)?(?:\*\*)?\s*[:：]\s*)?(?:`?\[[^]]*]\((?:file://)?([^)]+)\)`?|(file://[^\s]+)|(/[A-Za-z0-9._/\-\u4E00-\u9FFF]+?\.(?:png|jpe?g|webp|gif|bmp|heic|heif|svg)))\s*[。.;；]?\s*$""",
    RegexOption.IGNORE_CASE
)

private fun isRedundantHiddenImageLine(trimmedLine: String, hiddenKeys: Set<String>): Boolean {
    if (hiddenKeys.isEmpty()) return false
    val m = REDUNDANT_IMAGE_LINK_LINE_REGEX.matchEntire(trimmedLine) ?: return false
    val candidate = m.groupValues[1].ifBlank { m.groupValues[2].ifBlank { m.groupValues[3] } }.trim()
    if (candidate.isBlank()) return false
    return normalizeImageKey(candidate) in hiddenKeys
}

private fun parseMarkdownBlocks(
    text: String,
    hiddenImagePaths: Set<String> = emptySet()
): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    val hiddenKeys = hiddenImagePaths.mapTo(mutableSetOf()) { normalizeImageKey(it) }
    val renderedImageKeys = hiddenKeys.toMutableSet()
    val lines = text.lines()
    var i = 0

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()

        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            val fence = if (trimmed.startsWith("```")) "```" else "~~~"
            val lang = trimmed.removePrefix(fence).trim()
            val codeBuf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith(fence)) {
                if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                codeBuf.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            result.add(MdBlock.CodeBlock(lang, codeBuf.toString()))
            continue
        }

        // Inline standalone <svg>...</svg> block in model text
        if (trimmed.startsWith("<svg", ignoreCase = true)) {
            val svgBuf = StringBuilder(line)
            if (!line.contains("</svg>", ignoreCase = true)) {
                i++
                while (i < lines.size) {
                    svgBuf.append('\n').append(lines[i])
                    if (lines[i].contains("</svg>", ignoreCase = true)) {
                        i++
                        break
                    }
                    i++
                }
            } else {
                i++
            }
            result.add(MdBlock.CodeBlock("svg", svgBuf.toString()))
            continue
        }

        val standaloneImgMatch = STANDALONE_MD_IMAGE_REGEX.matchEntire(trimmed)
        if (standaloneImgMatch != null) {
            val target = standaloneImgMatch.groupValues[2].trim()
            val key = normalizeImageKey(target)
            if (renderedImageKeys.add(key)) {
                result.add(
                    MdBlock.InlineImage(
                        alt = standaloneImgMatch.groupValues[1].trim(),
                        target = target
                    )
                )
            }
            i++
            continue
        }

        if (STANDALONE_LOCAL_IMAGE_REGEX.matches(trimmed)) {
            val key = normalizeImageKey(trimmed)
            if (renderedImageKeys.add(key)) {
                result.add(
                    MdBlock.InlineImage(
                        alt = parseFileLinkTarget(trimmed).first.substringAfterLast('/'),
                        target = trimmed
                    )
                )
            }
            i++
            continue
        }

        if (trimmed.isEmpty()) {
            if (result.isNotEmpty() && result.last() !is MdBlock.BlankLine) {
                result.add(MdBlock.BlankLine)
            }
            i++
            continue
        }

        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            result.add(MdBlock.Divider)
            i++
            continue
        }

        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            result.add(
                MdBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2].trim()
                )
            )
            i++
            continue
        }

        if (trimmed.startsWith("> ") || trimmed == ">") {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size) {
                val qt = lines[i].trimStart()
                if (qt.startsWith("> ")) {
                    quoteLines.add(qt.removePrefix("> "))
                    i++
                } else if (qt == ">") {
                    quoteLines.add("")
                    i++
                } else {
                    break
                }
            }
            result.add(MdBlock.Quote(quoteLines))
            continue
        }

        if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparatorRow(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size) {
                val rt = lines[i].trim()
                if (rt.isEmpty() || !rt.contains('|')) break
                rows.add(splitTableRow(rt))
                i++
            }
            result.add(MdBlock.Table(headers, rows))
            continue
        }

        val indentCols = countLeadingIndentColumns(line)
        val depth = (indentCols / 2).coerceIn(0, 4)

        val bulletMatch = BULLET_ITEM_REGEX.matchEntire(trimmed)
        if (bulletMatch != null) {
            val bText = bulletMatch.groupValues[1]
            if (isRedundantHiddenImageLine(bText.trim(), hiddenKeys)) {
                i++
                continue
            }
            result.add(MdBlock.BulletItem(depth = depth, text = bText))
            i++
            continue
        }

        val orderedMatch = ORDERED_ITEM_REGEX.matchEntire(trimmed)
        if (orderedMatch != null) {
            result.add(
                MdBlock.NumberedItem(
                    depth = depth,
                    marker = orderedMatch.groupValues[1],
                    text = orderedMatch.groupValues[2]
                )
            )
            i++
            continue
        }

        if (isRedundantHiddenImageLine(trimmed, hiddenKeys)) {
            i++
            continue
        }
        result.add(MdBlock.TextLine(trimmed))
        val embeddedMdImgs = INLINE_MD_IMAGE_EXTRACT_REGEX.findAll(trimmed).toList()
        if (embeddedMdImgs.isNotEmpty()) {
            embeddedMdImgs.forEach { m ->
                val target = m.groupValues[2].trim()
                if (renderedImageKeys.add(normalizeImageKey(target))) {
                    result.add(
                        MdBlock.InlineImage(
                            alt = m.groupValues[1].trim(),
                            target = target
                        )
                    )
                }
            }
        }
        INLINE_FILE_IMAGE_EXTRACT_REGEX.findAll(trimmed).forEach { m ->
            val rawUrl = m.value.trimEnd('.', ',', ';', ')', ']')
            if (renderedImageKeys.add(normalizeImageKey(rawUrl))) {
                result.add(
                    MdBlock.InlineImage(
                        alt = parseFileLinkTarget(rawUrl).first.substringAfterLast('/'),
                        target = rawUrl
                    )
                )
            }
        }
        i++
    }

    while (result.lastOrNull() is MdBlock.BlankLine) {
        result.removeAt(result.lastIndex)
    }
    return result
}

private fun findClosingBracket(raw: String, openIdx: Int): Int {
    var depth = 0
    var i = openIdx
    while (i < raw.length) {
        when (raw[i]) {
            '\\' -> i += 2
            '[' -> {
                depth++
                i++
            }
            ']' -> {
                depth--
                if (depth == 0) return i
                i++
            }
            else -> i++
        }
    }
    return -1
}

private fun findClosingParen(raw: String, openIdx: Int): Int {
    var depth = 0
    var i = openIdx
    while (i < raw.length) {
        when (raw[i]) {
            '\\' -> i += 2
            '(' -> {
                depth++
                i++
            }
            ')' -> {
                depth--
                if (depth == 0) return i
                i++
            }
            else -> i++
        }
    }
    return -1
}

private fun isWordChar(ch: Char?): Boolean =
    ch != null && (ch.isLetterOrDigit() || ch == '_')

private val MARKDOWN_LINK_REGEX = Regex("\\[([^]]+)]\\([^)]+\\)")

private fun isWrappedInBold(raw: String): Boolean {
    val s = raw.trim()
    return s.startsWith("**") &&
        s.endsWith("**") &&
        s.length > 4 &&
        s.indexOf("**", 2) == s.length - 2
}

private fun plainInlineTextLength(raw: String): Int =
    MARKDOWN_LINK_REGEX.replace(raw, "$1")
        .replace("*", "")
        .replace("`", "")
        .trim()
        .length

private fun isSectionHeader(block: MdBlock): Boolean = when (block) {
    is MdBlock.NumberedItem -> {
        if (block.depth != 0) {
            false
        } else {
            val trimmed = block.text.trim()
            if (isWrappedInBold(trimmed)) {
                plainInlineTextLength(trimmed) <= 64
            } else {
                val plain = MARKDOWN_LINK_REGEX.replace(trimmed, "$1")
                    .replace("*", "")
                    .replace("`", "")
                    .trim()
                plain.isNotEmpty() && plain.length <= 42 && plain.last() in charArrayOf('?', '？', ':', '：')
            }
        }
    }
    is MdBlock.TextLine -> {
        val trimmed = block.text.trim()
        isWrappedInBold(trimmed) && plainInlineTextLength(trimmed) <= 64
    }
    else -> false
}

private const val INLINE_CODE_TAG = "agy_inline_code"

@Composable
private fun MdInlineText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val chipColor = if (c.isDark) Color.White.copy(alpha = 0.095f) else Color(0xFFECEFF4)
    val hasCode = remember(text) {
        text.length > 0 && text.getStringAnnotations(INLINE_CODE_TAG, 0, text.length).isNotEmpty()
    }
    var layoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        style = style,
        onTextLayout = { if (hasCode) layoutResult = it },
        modifier = if (hasCode) {
            modifier.drawBehind {
                val layout = layoutResult ?: return@drawBehind
                val len = text.length
                if (len <= 0) return@drawBehind
                val r = 4.dp.toPx()
                val padX = 1.2.dp.toPx()
                val vInset = 2.0.dp.toPx()
                val annotations = text.getStringAnnotations(INLINE_CODE_TAG, 0, len)
                for (ann in annotations) {
                    val start = ann.start.coerceIn(0, len - 1)
                    val end = (ann.end - 1).coerceIn(start, len - 1)
                    val startLine = layout.getLineForOffset(start)
                    val endLine = layout.getLineForOffset(end)
                    for (line in startLine..endLine) {
                        val segStart = if (line == startLine) start else layout.getLineStart(line)
                        val segEnd = if (line == endLine) end else (layout.getLineEnd(line, visibleEnd = true) - 1).coerceAtLeast(segStart)
                        val firstBox = layout.getBoundingBox(segStart)
                        val lastBox = layout.getBoundingBox(segEnd)
                        val lineTop = layout.getLineTop(line)
                        val lineBottom = layout.getLineBottom(line)
                        val top = (lineTop + vInset).coerceAtMost(lineBottom - 2f)
                        val bottom = (lineBottom - vInset).coerceAtLeast(top + 2f)
                        val left = minOf(firstBox.left, lastBox.left) - padX
                        val right = maxOf(firstBox.right, lastBox.right) + padX
                        if (right > left) {
                            drawRoundRect(
                                color = chipColor,
                                topLeft = Offset(left, top),
                                size = Size(right - left, bottom - top),
                                cornerRadius = CornerRadius(r, r)
                            )
                        }
                    }
                }
            }
        } else {
            modifier
        }
    )
}

private fun AnnotatedString.Builder.appendInlineFormatted(
    raw: String,
    c: AgyColors,
    context: Context,
    baseFontSizeSp: Float,
    previewController: MediaPreviewController?,
    isEn: Boolean = AppI18n.isEnglish,
    insideLink: Boolean = false,
    onOpenWebFile: ((String) -> Unit)? = null
) {
    val inlineCodeSize = (baseFontSizeSp - 1.5f).coerceAtLeast(11f).sp
    val inlineCodeColor = if (c.isDark) Color(0xFFDCE1E8) else Color(0xFF1F2328)
    val strongColor = if (c.isDark) Color(0xFFF5F6F8) else Color(0xFF0D1117)
    val fileChipBg = if (c.isDark) c.accentContainer.copy(alpha = 0.26f) else c.accentContainer.copy(alpha = 0.42f)

    var i = 0
    while (i < raw.length) {
        // Escaped punctuation
        if (raw[i] == '\\' && i + 1 < raw.length && raw[i + 1] in "\\`*_{}[]()#+-.!|") {
            append(raw[i + 1])
            i += 2
            continue
        }

        // Inline Markdown link or image: [label](url) or ![alt](url)
        val isBangImage = !insideLink && raw[i] == '!' && i + 1 < raw.length && raw[i + 1] == '['
        if (!insideLink && (raw[i] == '[' || isBangImage)) {
            val bracketStart = if (isBangImage) i + 1 else i
            val closeBracket = findClosingBracket(raw, bracketStart)
            if (closeBracket > bracketStart && closeBracket + 1 < raw.length && raw[closeBracket + 1] == '(') {
                val closeParen = findClosingParen(raw, closeBracket + 1)
                if (closeParen > closeBracket + 2) {
                    val labelRaw = raw.substring(bracketStart + 1, closeBracket)
                    val urlRaw = raw.substring(closeBracket + 2, closeParen).trim()
                    val isFileLink = urlRaw.startsWith("file://", ignoreCase = true)
                    val isWebLink = urlRaw.startsWith("http://", ignoreCase = true) ||
                        urlRaw.startsWith("https://", ignoreCase = true)

                    if (isFileLink) {
                        val (decodedPath, lineSuffix) = parseFileLinkTarget(urlRaw)
                        val baseName = decodedPath.trimEnd('/').substringAfterLast('/').ifBlank { decodedPath }
                        val (isImg, isVid) = classifyMediaPath(decodedPath)
                        val isWebDoc = isHtmlPath(decodedPath) || isSvgPath(decodedPath)
                        val displayLabel = when {
                            labelRaw.isBlank() ||
                                labelRaw.startsWith("file://", ignoreCase = true) ||
                                (labelRaw.length > 36 && labelRaw.contains('/')) -> "$baseName$lineSuffix"
                            lineSuffix.isNotEmpty() && !labelRaw.contains(':') -> "$labelRaw$lineSuffix"
                            else -> labelRaw
                        }
                        val linkStyles = TextLinkStyles(
                            style = SpanStyle(
                                color = c.accent,
                                background = fileChipBg,
                                fontWeight = FontWeight.Medium,
                                fontSize = (baseFontSizeSp - 1.2f).coerceAtLeast(12f).sp
                            ),
                            pressedStyle = SpanStyle(
                                color = c.onAccentContainer,
                                background = c.accentContainer.copy(alpha = 0.72f),
                                fontWeight = FontWeight.Medium,
                                fontSize = (baseFontSizeSp - 1.2f).coerceAtLeast(12f).sp
                            )
                        )
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "file:$decodedPath$lineSuffix",
                                styles = linkStyles,
                                linkInteractionListener = {
                                    if (previewController != null && (isImg || isVid)) {
                                        val item = if (isVid) {
                                            MediaPreviewItem.VideoSource(
                                                pathOrUri = decodedPath,
                                                title = baseName,
                                                mimeType = guessMediaMimeType(decodedPath)
                                            )
                                        } else {
                                            MediaPreviewItem.ImagePath(
                                                path = decodedPath,
                                                title = baseName,
                                                mimeType = guessMediaMimeType(decodedPath)
                                            )
                                        }
                                        previewController.open(listOf(item), 0)
                                    } else if (isWebDoc && onOpenWebFile != null) {
                                        onOpenWebFile(decodedPath)
                                    } else {
                                        copyTextToClipboard(context, "$decodedPath$lineSuffix")
                                        Toast.makeText(
                                            context,
                                            AppI18n.tr(
                                                "已复制路径：$baseName$lineSuffix",
                                                "Path copied: $baseName$lineSuffix"
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        ) {
                            append('\u200A')
                            append(displayLabel.removeSurrounding("`"))
                            append('\u200A')
                        }
                        i = closeParen + 1
                        continue
                    } else if (isWebLink) {
                        val (_, isWebVid) = classifyMediaPath(urlRaw)
                        if (previewController != null && isWebVid) {
                            val webName = labelRaw.ifBlank { urlRaw.substringAfterLast('/').substringBefore('?') }.ifBlank { if (isEn) "Video" else "视频" }
                            val linkStyles = TextLinkStyles(
                                style = SpanStyle(
                                    color = c.accent,
                                    background = fileChipBg,
                                    fontWeight = FontWeight.Medium
                                ),
                                pressedStyle = SpanStyle(
                                    color = c.onAccentContainer,
                                    background = c.accentContainer.copy(alpha = 0.72f),
                                    fontWeight = FontWeight.Medium
                                )
                            )
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "video:$urlRaw",
                                    styles = linkStyles,
                                    linkInteractionListener = {
                                        previewController.open(
                                            listOf(
                                                MediaPreviewItem.VideoSource(
                                                    pathOrUri = urlRaw,
                                                    title = webName,
                                                    mimeType = guessMediaMimeType(urlRaw)
                                                )
                                            ),
                                            0
                                        )
                                    }
                                )
                            ) {
                                append('\u200A')
                                append(webName)
                                append('\u200A')
                            }
                        } else {
                            val linkStyles = TextLinkStyles(
                                style = SpanStyle(
                                    color = c.accent,
                                    textDecoration = TextDecoration.Underline
                                ),
                                pressedStyle = SpanStyle(
                                    color = c.accent,
                                    background = fileChipBg,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                            withLink(LinkAnnotation.Url(url = urlRaw, styles = linkStyles)) {
                                    appendInlineFormatted(
                                        raw = labelRaw.ifBlank { urlRaw },
                                        c = c,
                                        context = context,
                                        baseFontSizeSp = baseFontSizeSp,
                                        previewController = previewController,
                                        isEn = isEn,
                                        insideLink = true
                                    )
                            }
                        }
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }

        // Inline code: `code`
        if (raw[i] == '`') {
            val end = raw.indexOf('`', i + 1)
            if (end > i + 1) {
                val codeText = raw.substring(i + 1, end)
                if (!insideLink) pushStringAnnotation(INLINE_CODE_TAG, "1")
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = if (insideLink) c.accent else inlineCodeColor,
                        fontSize = inlineCodeSize,
                        fontWeight = FontWeight.Normal
                    )
                ) {
                    if (!insideLink) append('\u200A')
                    append(codeText)
                    if (!insideLink) append('\u200A')
                }
                if (!insideLink) pop()
                i = end + 1
                continue
            }
        }

        // Bold + Italic: ***text***
        if (raw.startsWith("***", i)) {
            val end = raw.indexOf("***", i + 3)
            if (end > i + 3) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = strongColor)) {
                    appendInlineFormatted(raw.substring(i + 3, end), c, context, baseFontSizeSp, previewController, isEn, insideLink, onOpenWebFile)
                }
                i = end + 3
                continue
            }
        }

        // Bold: **text**
        if (raw.startsWith("**", i)) {
            val end = raw.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strongColor)) {
                    appendInlineFormatted(raw.substring(i + 2, end), c, context, baseFontSizeSp, previewController, isEn, insideLink, onOpenWebFile)
                }
                i = end + 2
                continue
            }
        }

        // Strikethrough: ~~text~~
        if (raw.startsWith("~~", i)) {
            val end = raw.indexOf("~~", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = c.textMuted)) {
                    appendInlineFormatted(raw.substring(i + 2, end), c, context, baseFontSizeSp, previewController, isEn, insideLink, onOpenWebFile)
                }
                i = end + 2
                continue
            }
        }

        // Italic: *text* (non-space right after opening *)
        if (raw[i] == '*' && i + 1 < raw.length && !raw[i + 1].isWhitespace()) {
            val end = raw.indexOf('*', i + 1)
            if (end > i + 1 && !raw[end - 1].isWhitespace()) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineFormatted(raw.substring(i + 1, end), c, context, baseFontSizeSp, previewController, isEn, insideLink, onOpenWebFile)
                }
                i = end + 1
                continue
            }
        }

        // Italic: _text_ (respect word boundaries so foo_bar_baz stays plain)
        if (raw[i] == '_' && i + 1 < raw.length && !raw[i + 1].isWhitespace() && !isWordChar(raw.getOrNull(i - 1))) {
            val end = raw.indexOf('_', i + 1)
            if (end > i + 1 && !raw[end - 1].isWhitespace() && !isWordChar(raw.getOrNull(end + 1))) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineFormatted(raw.substring(i + 1, end), c, context, baseFontSizeSp, previewController, isEn, insideLink, onOpenWebFile)
                }
                i = end + 1
                continue
            }
        }

        append(raw[i])
        i++
    }
}

private val LocalWebFilePreviewOpener = staticCompositionLocalOf<((String) -> Unit)?> { null }

private fun buildInlineAnnotated(
    raw: String,
    c: AgyColors,
    context: Context,
    baseFontSizeSp: Float,
    previewController: MediaPreviewController?,
    isEn: Boolean,
    onOpenWebFile: ((String) -> Unit)?
): AnnotatedString = buildAnnotatedString {
    appendInlineFormatted(
        raw = raw,
        c = c,
        context = context,
        baseFontSizeSp = baseFontSizeSp,
        previewController = previewController,
        isEn = isEn,
        onOpenWebFile = onOpenWebFile
    )
}

@Composable
private fun formatInline(raw: String, baseFontSizeSp: Float = 16f): AnnotatedString {
    val c = agyColors()
    val context = LocalContext.current
    val previewController = LocalMediaPreviewState.current
    val isEn = isAppEn()
    val onOpenWebFile = LocalWebFilePreviewOpener.current
    return remember(raw, c, baseFontSizeSp, previewController, isEn, onOpenWebFile) {
        buildInlineAnnotated(
            raw = raw,
            c = c,
            context = context,
            baseFontSizeSp = baseFontSizeSp,
            previewController = previewController,
            isEn = isEn,
            onOpenWebFile = onOpenWebFile
        )
    }
}

private sealed class PrecomputedMdPayload {
    object Empty : PrecomputedMdPayload()
    data class Inline(val annotated: AnnotatedString, val defaultColor: Color) : PrecomputedMdPayload()
    data class Quote(val lines: List<AnnotatedString>, val defaultColor: Color) : PrecomputedMdPayload()
    data class RawCode(val length: Int) : PrecomputedMdPayload()
    object VirtualFade : PrecomputedMdPayload()
}

private data class PreparedMdBlock(
    val block: MdBlock,
    val payload: PrecomputedMdPayload,
    val startOffset: Int,
    val length: Int
)

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    hiddenImagePaths: Set<String> = emptySet(),
    isStreamingReveal: Boolean = false,
    revealPace: StreamingRevealPace = StreamingRevealPace.NORMAL,
    revealKey: Any = Unit
) {
    val c = agyColors()
    val context = LocalContext.current
    val previewController = LocalMediaPreviewState.current
    val isEn = isAppEn()
    val scope = rememberCoroutineScope()
    var activeWebPreview by remember { mutableStateOf<Pair<String, String>?>(null) }
    val openWebFile = remember(previewController, context, scope) {
        { path: String ->
            val lang = if (isSvgPath(path)) "svg" else "html"
            scope.launch {
                val fileRes = if (previewController != null) {
                    previewController.resolveFile(path, false)
                } else {
                    withContext(Dispatchers.IO) {
                        val f = File(path)
                        if (f.isFile && f.canRead()) Result.success(f)
                        else Result.failure(IllegalStateException(AppI18n.tr("无法读取文件", "Unable to read file")))
                    }
                }
                val contentRes = fileRes.mapCatching { file ->
                    withContext(Dispatchers.IO) {
                        if (file.length() > 2 * 1024 * 1024) error(AppI18n.tr("文件过大", "File too large"))
                        val txt = file.readText(Charsets.UTF_8)
                        if (txt.isBlank()) error(AppI18n.tr("文件为空", "File is empty"))
                        txt
                    }
                }
                contentRes.onSuccess { txt ->
                    activeWebPreview = lang to txt
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: AppI18n.tr("预览失败", "Preview failed"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            Unit
        }
    }
    val blocks = remember(text, hiddenImagePaths) { parseMarkdownBlocks(text, hiddenImagePaths) }
    val bodySizeSp = 14.5f
    val bodyColor = if (c.isDark) Color(0xFFD8DCE2) else Color(0xFF1F2328)
    val strongColor = if (c.isDark) Color(0xFFF5F6F8) else Color(0xFF0D1117)
    val bodyStyle = TextStyle(
        fontSize = bodySizeSp.sp,
        lineHeight = 22.5.sp,
        letterSpacing = 0.05.sp,
        color = bodyColor
    )
    val sectionHeaderStyle = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
        fontWeight = FontWeight.SemiBold,
        color = strongColor
    )

    val useSmoothReveal = revealKey != Unit || isStreamingReveal
    val preparedBlocks = remember(blocks, c, previewController, isEn, openWebFile, useSmoothReveal) {
        if (!useSmoothReveal) {
            emptyList()
        } else {
            var cursor = 0
            blocks.mapIndexed { idx, block ->
                val prev = blocks.getOrNull(idx - 1)
                val prevNonBlank = if (prev is MdBlock.BlankLine) blocks.getOrNull(idx - 2) else prev
                val isCurrHeader = isSectionHeader(block)
                val payload: PrecomputedMdPayload
                val len: Int
                when (block) {
                    MdBlock.BlankLine -> {
                        payload = PrecomputedMdPayload.Empty
                        len = 0
                    }
                    MdBlock.Divider, is MdBlock.InlineImage, is MdBlock.Table -> {
                        payload = PrecomputedMdPayload.VirtualFade
                        len = 4
                    }
                    is MdBlock.CodeBlock -> {
                        len = block.code.length.coerceAtLeast(1)
                        payload = PrecomputedMdPayload.RawCode(len)
                    }
                    is MdBlock.Heading -> {
                        val sizeSp = when (block.level) {
                            1 -> 18.5f
                            2 -> 16.5f
                            3 -> 15f
                            else -> 14.5f
                        }
                        val ann = buildInlineAnnotated(block.text, c, context, sizeSp, previewController, isEn, openWebFile)
                        payload = PrecomputedMdPayload.Inline(ann, strongColor)
                        len = ann.length
                    }
                    is MdBlock.Quote -> {
                        val qLines = block.lines.map { ql ->
                            if (ql.isEmpty()) AnnotatedString("")
                            else buildInlineAnnotated(ql, c, context, 14f, previewController, isEn, openWebFile)
                        }
                        payload = PrecomputedMdPayload.Quote(qLines, c.textSecondary)
                        len = qLines.sumOf { it.length }
                    }
                    is MdBlock.BulletItem -> {
                        val ann = buildInlineAnnotated(block.text, c, context, bodySizeSp, previewController, isEn, openWebFile)
                        payload = PrecomputedMdPayload.Inline(ann, bodyColor)
                        len = ann.length
                    }
                    is MdBlock.NumberedItem -> {
                        val itemBaseSp = if (isCurrHeader) 15f else bodySizeSp
                        val ann = buildInlineAnnotated(block.text, c, context, itemBaseSp, previewController, isEn, openWebFile)
                        payload = PrecomputedMdPayload.Inline(ann, if (isCurrHeader) strongColor else bodyColor)
                        len = ann.length
                    }
                    is MdBlock.TextLine -> {
                        val baseSp = if (isCurrHeader) 15f else bodySizeSp
                        val ann = buildInlineAnnotated(block.text, c, context, baseSp, previewController, isEn, openWebFile)
                        payload = PrecomputedMdPayload.Inline(ann, if (isCurrHeader) strongColor else bodyColor)
                        len = ann.length
                    }
                }
                val entry = PreparedMdBlock(block = block, payload = payload, startOffset = cursor, length = len)
                cursor += len
                entry
            }
        }
    }
    val totalRenderedLen = if (useSmoothReveal) {
        preparedBlocks.lastOrNull()?.let { it.startOffset + it.length } ?: 0
    } else 0
    val revealPos = if (useSmoothReveal) {
        rememberSmoothRevealPosition(
            revealKey = revealKey,
            targetText = text,
            renderedTotalLen = totalRenderedLen,
            isActivelyStreaming = isStreamingReveal,
            pace = revealPace,
            animateFirstShortChunk = (revealPace == StreamingRevealPace.LIVE_VOICE)
        )
    } else {
        Float.MAX_VALUE
    }
    val revealCeil = if (useSmoothReveal) ceil(revealPos).toInt() else Int.MAX_VALUE

    CompositionLocalProvider(LocalWebFilePreviewOpener provides openWebFile) {
    Column(modifier = modifier) {
        blocks.forEachIndexed { idx, block ->
            val prepared = if (useSmoothReveal) preparedBlocks.getOrNull(idx) else null
            if (prepared != null && prepared.length > 0 && prepared.startOffset >= revealCeil) {
                return@forEachIndexed
            }
            val localReveal = if (prepared != null) revealPos - prepared.startOffset else Float.MAX_VALUE
            val blockAlpha = if (prepared != null && localReveal < STREAM_FADE_WINDOW_CHARS) {
                easeOutCubic((localReveal / STREAM_FADE_WINDOW_CHARS).coerceIn(0f, 1f))
            } else 1f

            val prev = blocks.getOrNull(idx - 1)
            val hadBlankLine = prev is MdBlock.BlankLine
            val prevNonBlank = if (hadBlankLine) blocks.getOrNull(idx - 2) else prev
            val isCurrHeader = isSectionHeader(block)
            val isPrevHeader = prevNonBlank != null && isSectionHeader(prevNonBlank)
            val topGap = when {
                idx == 0 || prevNonBlank == null -> 0.dp
                block is MdBlock.BlankLine -> 0.dp
                block is MdBlock.Heading -> when (block.level) {
                    1 -> 14.dp
                    2 -> 12.dp
                    3 -> 10.dp
                    else -> 9.dp
                }
                isCurrHeader -> if (isPrevHeader && !hadBlankLine) 6.dp else 11.dp
                block is MdBlock.Divider -> 8.dp
                prevNonBlank is MdBlock.Divider -> 8.dp
                block is MdBlock.CodeBlock || block is MdBlock.Table || block is MdBlock.Quote || block is MdBlock.InlineImage -> 8.dp
                prevNonBlank is MdBlock.CodeBlock || prevNonBlank is MdBlock.Table || prevNonBlank is MdBlock.Quote || prevNonBlank is MdBlock.InlineImage -> 8.dp
                prevNonBlank is MdBlock.Heading || isPrevHeader -> 4.dp
                hadBlankLine -> 8.dp
                block is MdBlock.NumberedItem && prevNonBlank is MdBlock.BulletItem -> 8.dp
                block is MdBlock.BulletItem && prevNonBlank is MdBlock.NumberedItem -> 5.dp
                block is MdBlock.BulletItem -> if (block.depth == 0) 5.dp else 3.5.dp
                block is MdBlock.NumberedItem -> if (block.depth == 0) 5.dp else 3.5.dp
                else -> 4.dp
            }
            if (topGap > 0.dp) Spacer(Modifier.height(topGap))

            when (block) {
                MdBlock.BlankLine -> Unit
                MdBlock.Divider -> HorizontalDivider(
                    thickness = 0.6.dp,
                    color = c.border.copy(alpha = 0.72f),
                    modifier = Modifier
                        .padding(vertical = 3.dp)
                        .graphicsLayer { alpha = blockAlpha }
                )
                is MdBlock.CodeBlock -> {
                    val codeText = if (prepared != null && localReveal < block.code.length) {
                        block.code.substring(0, safeSliceLength(block.code, ceil(localReveal).toInt()))
                    } else {
                        block.code
                    }
                    CodeBlockView(lang = block.lang, code = codeText)
                }
                is MdBlock.InlineImage -> Box(modifier = Modifier.graphicsLayer { alpha = blockAlpha }) {
                    InlineMarkdownImageCard(alt = block.alt, target = block.target)
                }
                is MdBlock.Table -> Box(modifier = Modifier.graphicsLayer { alpha = blockAlpha }) {
                    MarkdownTableView(headers = block.headers, rows = block.rows)
                }
                is MdBlock.Heading -> {
                    val (sizeSp, lineSp, weight, letterSp) = when (block.level) {
                        1 -> Quad(18.5f, 26f, FontWeight.Bold, -0.2f)
                        2 -> Quad(16.5f, 24f, FontWeight.Bold, -0.1f)
                        3 -> Quad(15f, 22.5f, FontWeight.SemiBold, 0f)
                        else -> Quad(14.5f, 22f, FontWeight.SemiBold, 0f)
                    }
                    val renderedText = if (prepared != null && prepared.payload is PrecomputedMdPayload.Inline) {
                        applyTrailingRevealFade(prepared.payload.annotated, localReveal, prepared.payload.defaultColor)
                    } else {
                        formatInline(block.text, baseFontSizeSp = sizeSp)
                    }
                    MdInlineText(
                        text = renderedText,
                        style = TextStyle(
                            fontSize = sizeSp.sp,
                            lineHeight = lineSp.sp,
                            letterSpacing = letterSp.sp,
                            fontWeight = weight,
                            color = strongColor
                        )
                    )
                }
                is MdBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                        .background(c.surface.copy(alpha = if (c.isDark) 0.62f else 0.78f))
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(c.accent.copy(alpha = 0.72f))
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        var innerCursor = 0
                        val quotePayload = prepared?.payload as? PrecomputedMdPayload.Quote
                        block.lines.forEachIndexed { qIdx, ql ->
                            if (ql.isEmpty()) {
                                Spacer(Modifier.height(4.dp))
                            } else {
                                val preAnn = quotePayload?.lines?.getOrNull(qIdx)
                                val qLen = preAnn?.length ?: ql.length
                                if (prepared != null && innerCursor >= localReveal) {
                                    return@forEachIndexed
                                }
                                val qText = if (prepared != null && preAnn != null) {
                                    applyTrailingRevealFade(preAnn, localReveal - innerCursor, quotePayload.defaultColor)
                                } else {
                                    formatInline(ql, baseFontSizeSp = 14f)
                                }
                                innerCursor += qLen
                                MdInlineText(
                                    text = qText,
                                    style = bodyStyle.copy(
                                        fontSize = 14.sp,
                                        lineHeight = 21.5.sp,
                                        color = c.textSecondary
                                    )
                                )
                            }
                        }
                    }
                }
                is MdBlock.BulletItem -> {
                    val bulletGlyph = when {
                        block.depth <= 0 -> "•"
                        block.depth == 1 -> "◦"
                        else -> "▪"
                    }
                    val bulletColor = if (block.depth == 0) c.textMuted else c.textMuted.copy(alpha = 0.8f)
                    val indentDp = (block.depth * 14).dp
                    val renderedText = if (prepared != null && prepared.payload is PrecomputedMdPayload.Inline) {
                        applyTrailingRevealFade(prepared.payload.annotated, localReveal, prepared.payload.defaultColor)
                    } else {
                        formatInline(block.text, baseFontSizeSp = bodySizeSp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indentDp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = bulletGlyph,
                            color = bulletColor,
                            fontSize = if (block.depth == 0) 14.5.sp else 13.sp,
                            lineHeight = 22.5.sp,
                            modifier = Modifier.width(13.dp)
                        )
                        MdInlineText(
                            text = renderedText,
                            style = bodyStyle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MdBlock.NumberedItem -> {
                    val indentDp = (block.depth * 14).dp
                    val itemBaseSp = if (isCurrHeader) 15f else bodySizeSp
                    val itemLineSp = if (isCurrHeader) 22.sp else 22.5.sp
                    val renderedText = if (prepared != null && prepared.payload is PrecomputedMdPayload.Inline) {
                        applyTrailingRevealFade(prepared.payload.annotated, localReveal, prepared.payload.defaultColor)
                    } else {
                        formatInline(block.text, baseFontSizeSp = itemBaseSp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indentDp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            color = if (isCurrHeader) strongColor.copy(alpha = 0.9f) else c.textSecondary,
                            fontSize = itemBaseSp.sp,
                            lineHeight = itemLineSp,
                            fontWeight = if (isCurrHeader) FontWeight.SemiBold else FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.widthIn(min = 20.dp).padding(end = 4.dp)
                        )
                        MdInlineText(
                            text = renderedText,
                            style = if (isCurrHeader) sectionHeaderStyle else bodyStyle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MdBlock.TextLine -> {
                    val renderedText = if (prepared != null && prepared.payload is PrecomputedMdPayload.Inline) {
                        applyTrailingRevealFade(prepared.payload.annotated, localReveal, prepared.payload.defaultColor)
                    } else {
                        formatInline(block.text, baseFontSizeSp = if (isCurrHeader) 15f else bodySizeSp)
                    }
                    MdInlineText(
                        text = renderedText,
                        style = if (isCurrHeader) sectionHeaderStyle else bodyStyle
                    )
                }
            }
        }
    }
    }

    activeWebPreview?.let { (lang, content) ->
        SandboxedCodePreviewDialog(
            lang = lang,
            code = content,
            onDismiss = { activeWebPreview = null }
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun MarkdownTableView(
    headers: List<String>,
    rows: List<List<String>>
) {
    val c = agyColors()
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface.copy(alpha = if (c.isDark) 0.88f else 0.96f))
            .border(0.6.dp, c.border.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier
                .background(c.surfaceElevated)
                .padding(vertical = 8.dp, horizontal = 6.dp)
        ) {
            for (col in 0 until colCount) {
                Text(
                    text = formatInline(headers.getOrElse(col) { "" }, baseFontSizeSp = 14.5f),
                    style = TextStyle(
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.textPrimary
                    ),
                    modifier = Modifier
                        .widthIn(min = 72.dp, max = 220.dp)
                        .padding(horizontal = 8.dp)
                )
            }
        }
        rows.forEachIndexed { rowIdx, row ->
            HorizontalDivider(thickness = 0.5.dp, color = c.border.copy(alpha = 0.6f))
            Row(
                modifier = Modifier
                    .background(
                        if (rowIdx % 2 == 1) c.surfaceSubtle.copy(alpha = 0.25f) else Color.Transparent
                    )
                    .padding(vertical = 7.dp, horizontal = 6.dp)
            ) {
                for (col in 0 until colCount) {
                    Text(
                        text = formatInline(row.getOrElse(col) { "" }, baseFontSizeSp = 14.5f),
                        style = TextStyle(
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp,
                            color = c.textSecondary
                        ),
                        modifier = Modifier
                            .widthIn(min = 72.dp, max = 220.dp)
                            .padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(lang: String, code: String) {
    val c = agyColors()
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    val canPreview = remember(lang, code) { isPreviewableCodeBlock(lang, code) }
    val isInlineSvg = remember(lang, code) { isSvgCodeBlock(lang, code) }
    val isInlineHtml = remember(lang, code) { !isInlineSvg && isHtmlCodeBlock(lang, code) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.codeBg.copy(alpha = if (c.isDark) 0.94f else 1f))
            .border(0.6.dp, c.border.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surfaceElevated.copy(alpha = if (c.isDark) 0.92f else 1f))
                .padding(horizontal = 13.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = lang.ifEmpty { "code" },
                fontSize = 11.5.sp,
                color = c.textMuted,
                fontFamily = FontFamily.Monospace
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canPreview) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.accentContainer.copy(alpha = 0.78f))
                            .clickable { showPreviewDialog = true }
                            .padding(horizontal = 9.dp, vertical = 3.5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = trUi("预览", "Preview"),
                            tint = c.onAccentContainer,
                            modifier = Modifier.size(12.5.dp)
                        )
                        Text(
                            text = trUi("预览", "Preview"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.onAccentContainer
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (copied) c.greenBg else c.surfaceSubtle)
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("code", code))
                            copied = true
                        }
                        .padding(horizontal = 9.dp, vertical = 3.5.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = trUi("复制", "Copy"),
                        tint = if (copied) c.green else c.textSecondary,
                        modifier = Modifier.size(12.5.dp)
                    )
                    Text(
                        text = if (copied) trUi("已复制", "Copied") else trUi("复制", "Copy"),
                        fontSize = 11.sp,
                        color = if (copied) c.green else c.textSecondary
                    )
                }
            }
        }
        if (isInlineSvg) {
            InlineSvgPreviewCard(
                svgCode = code,
                title = trUi("放大查看", "Expand"),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                onOpenFull = { showPreviewDialog = true }
            )
        } else if (isInlineHtml) {
            InlineHtmlPreviewCard(
                htmlCode = code,
                title = trUi("HTML 预览", "HTML preview"),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                onOpenFull = { showPreviewDialog = true }
            )
        }
        Text(
            text = code,
            fontSize = 13.5.sp,
            lineHeight = 21.5.sp,
            fontFamily = FontFamily.Monospace,
            color = c.textPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(13.dp)
        )
    }

    if (showPreviewDialog) {
        SandboxedCodePreviewDialog(
            lang = lang,
            code = code,
            onDismiss = { showPreviewDialog = false }
        )
    }
}
