package com.antigravity.mobile.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.mobile.ui.theme.agyColors

private sealed class MdSegment {
    data class Paragraph(val lines: List<String>) : MdSegment()
    data class CodeBlock(val lang: String, val code: String) : MdSegment()
}

private fun parseMarkdownSegments(text: String): List<MdSegment> {
    val result = mutableListOf<MdSegment>()
    val lines = text.lines()
    var i = 0
    val paraBuf = mutableListOf<String>()

    fun flushPara() {
        if (paraBuf.isNotEmpty()) {
            result.add(MdSegment.Paragraph(paraBuf.toList()))
            paraBuf.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        if (line.trimStart().startsWith("```")) {
            flushPara()
            val lang = line.trimStart().removePrefix("```").trim()
            val codeBuf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                codeBuf.append(lines[i])
                i++
            }
            result.add(MdSegment.CodeBlock(lang, codeBuf.toString()))
            i++
        } else {
            paraBuf.add(line)
            i++
        }
    }
    flushPara()
    return result
}

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val segments = remember(text) { parseMarkdownSegments(text) }
    val bodyStyle = TextStyle(fontSize = 15.5.sp, lineHeight = 24.sp, color = c.textPrimary)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        segments.forEach { seg ->
            when (seg) {
                is MdSegment.CodeBlock -> CodeBlockView(lang = seg.lang, code = seg.code)
                is MdSegment.Paragraph -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        seg.lines.forEach { line ->
                            val trimmed = line.trimStart()
                            when {
                                trimmed.isEmpty() -> Spacer(Modifier.height(3.dp))
                                trimmed == "---" || trimmed == "***" -> HorizontalDivider(
                                    thickness = 0.8.dp,
                                    color = c.border,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                                trimmed.startsWith("### ") -> Text(
                                    text = formatInline(trimmed.removePrefix("### ")),
                                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp, color = c.textPrimary),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                trimmed.startsWith("## ") -> Text(
                                    text = formatInline(trimmed.removePrefix("## ")),
                                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, color = c.textPrimary),
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                                trimmed.startsWith("# ") -> Text(
                                    text = formatInline(trimmed.removePrefix("# ")),
                                    style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp, color = c.textPrimary),
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                                trimmed.startsWith("> ") -> Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .height(IntrinsicSize.Min)
                                            .background(c.borderStrong)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = formatInline(trimmed.removePrefix("> ")),
                                        style = bodyStyle.copy(color = c.textSecondary)
                                    )
                                }
                                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Row(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "•",
                                        color = c.textMuted,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                    Text(
                                        text = formatInline(trimmed.drop(2)),
                                        style = bodyStyle
                                    )
                                }
                                else -> Text(
                                    text = formatInline(line),
                                    style = bodyStyle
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
private fun formatInline(raw: String): AnnotatedString {
    val c = agyColors()
    return buildAnnotatedString {
        var i = 0
        while (i < raw.length) {
            when {
                raw.startsWith("**", i) -> {
                    val end = raw.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = c.textPrimary)) {
                            append(raw.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                raw[i] == '`' -> {
                    val end = raw.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = c.surfaceSubtle,
                                color = c.textPrimary,
                                fontSize = 13.sp
                            )
                        ) {
                            append(" ${raw.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                else -> {
                    append(raw[i])
                    i++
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.codeBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surfaceElevated)
                .padding(horizontal = 14.dp, vertical = 8.dp),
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
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (copied) c.greenBg else c.surfaceSubtle)
                    .clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("code", code))
                        copied = true
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "复制",
                    tint = if (copied) c.green else c.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (copied) "已复制" else "复制",
                    fontSize = 11.sp,
                    color = if (copied) c.green else c.textSecondary
                )
            }
        }
        Text(
            text = code,
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            fontFamily = FontFamily.Monospace,
            color = c.textPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(14.dp)
        )
    }
}
