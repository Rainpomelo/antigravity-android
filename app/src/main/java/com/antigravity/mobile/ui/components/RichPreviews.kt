package com.antigravity.mobile.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.Base64
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.AssistantBlock
import com.antigravity.mobile.core.isAppEn
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

private val remoteImageCache = object : LruCache<String, ByteArray>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ByteArray): Int = value.size
}

private val webPreviewSnapshotCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

private val htmlSnapshotHeightDpCache = LruCache<String, Float>(64)

private fun isUniformBitmap(bmp: Bitmap): Boolean {
    if (bmp.width < 4 || bmp.height < 4) return true
    val base = bmp.getPixel(bmp.width / 2, bmp.height / 2)
    val pts = arrayOf(
        bmp.width / 5 to bmp.height / 5,
        bmp.width * 4 / 5 to bmp.height / 5,
        bmp.width / 5 to bmp.height * 4 / 5,
        bmp.width * 4 / 5 to bmp.height * 4 / 5,
        bmp.width / 2 to bmp.height / 6,
        bmp.width / 2 to bmp.height * 5 / 6
    )
    return pts.all { (x, y) -> bmp.getPixel(x, y) == base }
}

private val revealedImageKeys = mutableSetOf<String>()

internal fun isSvgPath(rawPath: String): Boolean {
    val clean = rawPath.substringBefore('#').substringBefore('?').trim()
    return clean.lowercase(Locale.ROOT).endsWith(".svg")
}

internal fun isHtmlPath(rawPath: String): Boolean {
    val clean = rawPath.substringBefore('#').substringBefore('?').trim().lowercase(Locale.ROOT)
    return clean.endsWith(".html") || clean.endsWith(".htm") || clean.endsWith(".xhtml")
}

internal fun isPreviewableCodeBlock(lang: String, code: String): Boolean {
    val norm = lang.trim().lowercase(Locale.ROOT)
    val trimmed = code.trimStart()
    return when (norm) {
        "html", "htm", "xhtml", "svg", "mermaid" -> trimmed.isNotEmpty()
        "xml" -> trimmed.contains("<svg", ignoreCase = true)
        else -> (trimmed.startsWith("<svg", ignoreCase = true) && trimmed.contains("</svg>", ignoreCase = true)) ||
            trimmed.startsWith("<!doctype html", ignoreCase = true) ||
            (trimmed.startsWith("<html", ignoreCase = true) && trimmed.contains("</html>", ignoreCase = true))
    }
}

internal fun isSvgCodeBlock(lang: String, code: String): Boolean {
    val norm = lang.trim().lowercase(Locale.ROOT)
    val trimmed = code.trimStart()
    if (norm == "svg") return trimmed.contains("<svg", ignoreCase = true)
    if (norm == "xml") return trimmed.contains("<svg", ignoreCase = true) && trimmed.contains("</svg>", ignoreCase = true)
    return trimmed.startsWith("<svg", ignoreCase = true) && trimmed.contains("</svg>", ignoreCase = true)
}

internal fun isHtmlCodeBlock(lang: String, code: String): Boolean {
    val norm = lang.trim().lowercase(Locale.ROOT)
    if (norm in setOf("html", "htm", "xhtml")) return code.trim().isNotEmpty()
    val trimmed = code.trimStart()
    return trimmed.startsWith("<!doctype html", ignoreCase = true) ||
        (trimmed.startsWith("<html", ignoreCase = true) && trimmed.contains("</html>", ignoreCase = true))
}

private fun sanitizeSvgMarkup(raw: String): String {
    var out = raw
    out = out.replace(Regex("<script\\b[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
    out = out.replace(Regex("<foreignObject\\b[^>]*>[\\s\\S]*?</foreignObject>", RegexOption.IGNORE_CASE), "")
    out = out.replace(Regex("\\s+on[a-zA-Z]+\\s*=\\s*\"[^\"]*\"", RegexOption.IGNORE_CASE), "")
    out = out.replace(Regex("\\s+on[a-zA-Z]+\\s*=\\s*'[^']*'", RegexOption.IGNORE_CASE), "")
    out = out.replace(Regex("\\s+on[a-zA-Z]+\\s*=\\s*[^\\s>]+", RegexOption.IGNORE_CASE), "")
    out = out.replace(
        Regex("(xlink:href|href)\\s*=\\s*([\"'])(?!#|data:image/)[^\"']*\\2", RegexOption.IGNORE_CASE),
        "$1=$2#$2"
    )
    return out
}

private fun parseSvgAspectRatio(svgRaw: String): Float {
    val svgTag = Regex("<svg\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        .find(svgRaw)?.value ?: return 1.5f
    val viewBoxMatch = Regex("""\bviewBox\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(svgTag)
    if (viewBoxMatch != null) {
        val nums = viewBoxMatch.groupValues[1].trim().split(Regex("""[\s,]+""")).mapNotNull { it.toFloatOrNull() }
        if (nums.size >= 4 && nums[2] > 0f && nums[3] > 0f) {
            return (nums[2] / nums[3]).coerceIn(0.35f, 3.2f)
        }
    }
    val wMatch = Regex("""(?:^|\s)width\s*=\s*["']\s*([0-9]+(?:\.[0-9]+)?)(px|pt|mm|cm|in|em|rem)?\s*["']""", RegexOption.IGNORE_CASE).find(svgTag)
    val hMatch = Regex("""(?:^|\s)height\s*=\s*["']\s*([0-9]+(?:\.[0-9]+)?)(px|pt|mm|cm|in|em|rem)?\s*["']""", RegexOption.IGNORE_CASE).find(svgTag)
    if (wMatch != null && hMatch != null) {
        val w = wMatch.groupValues[1].toFloatOrNull() ?: 0f
        val h = hMatch.groupValues[1].toFloatOrNull() ?: 0f
        val wu = wMatch.groupValues[2].lowercase(Locale.ROOT)
        val hu = hMatch.groupValues[2].lowercase(Locale.ROOT)
        if (w > 0f && h > 0f && wu == hu) {
            return (w / h).coerceIn(0.35f, 3.2f)
        }
    }
    return 1.5f
}

private fun wrapSvgInSandboxedHtml(svgRaw: String, isDark: Boolean, interactiveFit: Boolean): String {
    val bgHex = when {
        interactiveFit -> "#000000"
        isDark -> "#16181C"
        else -> "#FFFFFF"
    }
    val safeSvg = sanitizeSvgMarkup(svgRaw.trim())
    val viewport = if (interactiveFit) {
        "width=device-width, initial-scale=1.0, minimum-scale=1.0, maximum-scale=8.0, user-scalable=yes"
    } else {
        "width=device-width, initial-scale=1.0, user-scalable=no"
    }
    val bodyOverflow = if (interactiveFit) "auto" else "hidden"
    return """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="$viewport"/>
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline';"/>
<style>
html, body {
  margin: 0; padding: 0; box-sizing: border-box;
  width: 100%; height: 100%;
  background: $bgHex;
  display: flex; align-items: center; justify-content: center;
  overflow: $bodyOverflow;
}
svg {
  width: 100%;
  height: 100%;
  display: block;
}
</style>
</head>
<body>$safeSvg</body>
</html>
""".trimIndent()
}

private fun wrapHtmlForSandbox(rawHtml: String, isDark: Boolean, inlineThumbnail: Boolean = false): String {
    val csp = """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none';"/>"""
    val inlineOverride = if (inlineThumbnail) {
        """<style>html,body{height:auto!important;min-height:0!important;max-height:none!important;overflow:hidden!important;}body{justify-content:flex-start!important;}</style>"""
    } else ""
    val trimmed = rawHtml.trim()
    val hasViewport = trimmed.contains(Regex("""<meta\b[^>]*name\s*=\s*["']?viewport["']?""", RegexOption.IGNORE_CASE))
    val viewportMeta = if (hasViewport) "" else """<meta name="viewport" content="width=device-width, initial-scale=1.0"/>"""
    val injectedHead = if (viewportMeta.isNotEmpty()) "$viewportMeta\n$csp" else csp
    val hasDoctypeOrHtml = trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<!doctype", ignoreCase = true)
    return if (hasDoctypeOrHtml) {
        val withHead = run {
            val headIdx = trimmed.indexOf("<head", ignoreCase = true)
            if (headIdx >= 0) {
                val closeBracket = trimmed.indexOf('>', headIdx)
                if (closeBracket > headIdx) {
                    trimmed.substring(0, closeBracket + 1) + "\n" + injectedHead + "\n" + trimmed.substring(closeBracket + 1)
                } else {
                    injectedHead + "\n" + trimmed
                }
            } else {
                val htmlIdx = trimmed.indexOf("<html", ignoreCase = true)
                val closeBracket = trimmed.indexOf('>', htmlIdx)
                if (closeBracket > htmlIdx) {
                    trimmed.substring(0, closeBracket + 1) + "\n<head><meta charset=\"utf-8\"/>$injectedHead</head>\n" + trimmed.substring(closeBracket + 1)
                } else {
                    injectedHead + "\n" + trimmed
                }
            }
        }
        if (inlineOverride.isNotEmpty()) {
            val closeHeadRegex = Regex("</head>", RegexOption.IGNORE_CASE)
            if (closeHeadRegex.containsMatchIn(withHead)) {
                withHead.replaceFirst(closeHeadRegex, "$inlineOverride\n</head>")
            } else {
                "$inlineOverride\n$withHead"
            }
        } else {
            withHead
        }
    } else {
        val bgHex = if (isDark) "#16181C" else "#FFFFFF"
        val fgHex = if (isDark) "#E5E7EB" else "#1F2937"
        """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0"/>
$csp
<style>
body { margin: 12px; font-family: -apple-system, BlinkMacSystemFont, sans-serif; background: $bgHex; color: $fgHex; }
</style>
$inlineOverride
</head>
<body>
$trimmed
</body>
</html>
""".trimIndent()
    }
}

private fun escapeHtmlForJs(raw: String): String {
    return raw
        .replace("\\", "\\\\")
        .replace("`", "\\`")
        .replace("\${", "\\\${")
        .replace("</script", "<\\/script", ignoreCase = true)
}

private fun wrapMermaidForSandbox(
    code: String,
    isDark: Boolean,
    unsupportedHint: String = AppI18n.tr(
        "离线沙箱暂不支持该 Mermaid 图表类型，已展示源码：",
        "This Mermaid diagram type is not supported in the offline sandbox. Showing source:"
    )
): String {
    val bg = if (isDark) "#16181C" else "#F8F9FB"
    val fg = if (isDark) "#E5E7EB" else "#1F2937"
    val nodeBg = if (isDark) "#232830" else "#FFFFFF"
    val nodeBorder = if (isDark) "#4B5563" else "#CBD5E1"
    val accent = if (isDark) "#60A5FA" else "#2563EB"
    val muted = if (isDark) "#9CA3AF" else "#64748B"
    val escapedSrc = escapeHtmlForJs(code.trim())
    val quotedUnsupportedHint = JSONObject.quote(unsupportedHint)
    return """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=yes"/>
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline';"/>
<style>
html, body { margin:0; padding:12px; background:$bg; color:$fg; font-family:-apple-system,BlinkMacSystemFont,sans-serif; }
#wrap { display:flex; flex-direction:column; align-items:center; justify-content:center; min-height:60vh; }
svg { max-width:100%; height:auto; }
pre { width:100%; box-sizing:border-box; white-space:pre-wrap; font-size:12px; background:$nodeBg; border:1px solid $nodeBorder; padding:12px; border-radius:10px; color:$fg; }
.hint { font-size:12px; color:$muted; margin-bottom:10px; }
</style>
</head>
<body>
<div id="wrap"></div>
<script>
const SRC = `$escapedSrc`;
const NS = "http://www.w3.org/2000/svg";
function el(tag, attrs, text) {
  const e = document.createElementNS(NS, tag);
  if (attrs) Object.keys(attrs).forEach(k => e.setAttribute(k, String(attrs[k])));
  if (text !== undefined) e.textContent = text;
  return e;
}
function cleanLabel(s) {
  return (s || "").trim()
    .replace(/^\["|"\]$/g, "")
    .replace(/^\[|\]$/g, "")
    .replace(/^\(\(|\)\)$/g, "")
    .replace(/^\(|\)$/g, "")
    .replace(/^\{|\}$/g, "")
    .replace(/^"|"$/g, "")
    .trim();
}
function parseNode(tok) {
  const t = tok.trim();
  const m = t.match(/^([A-Za-z0-9_.\-]+)\s*(\[\"?([\s\S]*?)\"?\]|\(\"?([\s\S]*?)\"?\)|\{\"?([\s\S]*?)\"?\}|\(\(\"?([\s\S]*?)\"?\)\))?$/);
  if (!m) return { id: t, label: cleanLabel(t), shape: "rect" };
  const id = m[1];
  const raw = m[3] || m[4] || m[5] || m[6] || id;
  let shape = "rect";
  if (m[5] !== undefined) shape = "diamond";
  else if (m[4] !== undefined || m[6] !== undefined) shape = "round";
  return { id, label: cleanLabel(raw), shape };
}
function renderFlow(lines, dir) {
  const nodes = new Map();
  const edges = [];
  const addNode = n => {
    if (!nodes.has(n.id)) nodes.set(n.id, n);
    else if (n.label !== n.id && nodes.get(n.id).label === n.id) nodes.set(n.id, n);
  };
  lines.forEach(line => {
    const s = line.trim();
    if (!s || s.startsWith("%%") || /^(subgraph|end|classDef|class|style|linkStyle)\b/i.test(s)) return;
    const m = s.match(/^(.+?)\s*(-->|-.->|==>|--)\s*(?:\|([^|]+)\|\s*)?(.+)$/);
    if (m) {
      const a = parseNode(m[1]), b = parseNode(m[4]);
      addNode(a); addNode(b);
      edges.push({ from: a.id, to: b.id, label: (m[3] || "").trim() });
    } else if (/^[A-Za-z0-9_.\-]+\s*[\[\(\{]/.test(s)) {
      addNode(parseNode(s));
    }
  });
  if (nodes.size === 0) return null;
  const order = Array.from(nodes.keys());
  const horiz = (dir === "LR" || dir === "RL");
  const lvl = new Map();
  order.forEach(id => lvl.set(id, 0));
  for (let pass = 0; pass < order.length; pass++) {
    edges.forEach(e => {
      const nf = lvl.get(e.from) || 0;
      if ((lvl.get(e.to) || 0) <= nf && e.from !== e.to) lvl.set(e.to, Math.min(nf + 1, order.length));
    });
  }
  const groups = new Map();
  order.forEach(id => {
    const l = lvl.get(id) || 0;
    if (!groups.has(l)) groups.set(l, []);
    groups.get(l).push(nodes.get(id));
  });
  const sortedLvls = Array.from(groups.keys()).sort((a,b) => a - b);
  const nw = 152, nh = 46, gx = 64, gy = 64, pad = 28;
  const maxPerLvl = Math.max(...sortedLvls.map(l => groups.get(l).length));
  const pos = new Map();
  sortedLvls.forEach((l, li) => {
    const arr = groups.get(l);
    arr.forEach((n, idx) => {
      const span = arr.length;
      if (horiz) {
        const x = pad + li * (nw + gx);
        const totalH = maxPerLvl * nh + (maxPerLvl - 1) * 28;
        const grpH = span * nh + (span - 1) * 28;
        const y = pad + (totalH - grpH) / 2 + idx * (nh + 28);
        pos.set(n.id, { x, y, w: nw, h: nh, cx: x + nw/2, cy: y + nh/2 });
      } else {
        const y = pad + li * (nh + gy);
        const totalW = maxPerLvl * nw + (maxPerLvl - 1) * 28;
        const grpW = span * nw + (span - 1) * 28;
        const x = pad + (totalW - grpW) / 2 + idx * (nw + 28);
        pos.set(n.id, { x, y, w: nw, h: nh, cx: x + nw/2, cy: y + nh/2 });
      }
    });
  });
  const W = horiz ? pad*2 + sortedLvls.length*nw + (sortedLvls.length-1)*gx : pad*2 + maxPerLvl*nw + (maxPerLvl-1)*28;
  const H = horiz ? pad*2 + maxPerLvl*nh + (maxPerLvl-1)*28 : pad*2 + sortedLvls.length*nh + (sortedLvls.length-1)*gy;
  const svg = el("svg", { viewBox: "0 0 " + W + " " + H, width: W, height: H });
  const defs = el("defs");
  const marker = el("marker", { id:"arr", viewBox:"0 0 10 10", refX:9, refY:5, markerWidth:7, markerHeight:7, orient:"auto-start-reverse" });
  marker.appendChild(el("path", { d:"M 0 1 L 10 5 L 0 9 z", fill:"$accent" }));
  defs.appendChild(marker);
  svg.appendChild(defs);
  edges.forEach(e => {
    const a = pos.get(e.from), b = pos.get(e.to);
    if (!a || !b) return;
    let x1=a.cx, y1=a.cy, x2=b.cx, y2=b.cy;
    if (horiz) { x1 = a.x + a.w; x2 = b.x; } else { y1 = a.y + a.h; y2 = b.y; }
    const mx = (x1+x2)/2, my = (y1+y2)/2;
    const d = horiz ? "M"+x1+","+y1+" C"+mx+","+y1+" "+mx+","+y2+" "+x2+","+y2 : "M"+x1+","+y1+" C"+x1+","+my+" "+x2+","+my+" "+x2+","+y2;
    svg.appendChild(el("path", { d, fill:"none", stroke:"$accent", "stroke-width":1.8, "marker-end":"url(#arr)" }));
    if (e.label) {
      svg.appendChild(el("rect", { x:mx-24, y:my-9, width:48, height:18, rx:6, fill:"$bg", stroke:"$nodeBorder", "stroke-width":0.8 }));
      svg.appendChild(el("text", { x:mx, y:my+4, "text-anchor":"middle", "font-size":10.5, fill:"$muted" }, e.label.slice(0,12)));
    }
  });
  nodes.forEach(n => {
    const p = pos.get(n.id);
    const rx = n.shape === "round" ? 23 : 10;
    svg.appendChild(el("rect", { x:p.x, y:p.y, width:p.w, height:p.h, rx, fill:"$nodeBg", stroke:"$nodeBorder", "stroke-width":1.4 }));
    const label = n.label.length > 20 ? n.label.slice(0, 19) + "…" : n.label;
    svg.appendChild(el("text", { x:p.cx, y:p.cy+4.5, "text-anchor":"middle", "font-size":12.5, "font-weight":"500", fill:"$fg" }, label));
  });
  return svg;
}
function renderSequence(lines) {
  const parts = [];
  const pSet = new Set();
  const msgs = [];
  lines.forEach(line => {
    const s = line.trim();
    if (!s || s.startsWith("%%")) return;
    let m = s.match(/^(?:participant|actor)\s+([A-Za-z0-9_.\-]+)(?:\s+as\s+(.+))?$/i);
    if (m) { if (!pSet.has(m[1])) { pSet.add(m[1]); parts.push({ id:m[1], label:(m[2]||m[1]).trim() }); } return; }
    m = s.match(/^([A-Za-z0-9_.\-]+)\s*(->>|-->>|->|-->)\s*([A-Za-z0-9_.\-]+)\s*:\s*(.*)$/);
    if (m) {
      [m[1], m[3]].forEach(id => { if (!pSet.has(id)) { pSet.add(id); parts.push({ id, label:id }); } });
      msgs.push({ from:m[1], to:m[3], dashed:m[2].startsWith("--"), text:m[4].trim() });
    }
  });
  if (parts.length === 0 || msgs.length === 0) return null;
  const colW = 140, pad = 32, topY = 26, rowH = 44;
  const W = pad*2 + parts.length * colW;
  const H = topY + 62 + msgs.length * rowH + 24;
  const svg = el("svg", { viewBox:"0 0 "+W+" "+H, width:W, height:H });
  const defs = el("defs");
  const marker = el("marker", { id:"sarr", viewBox:"0 0 10 10", refX:9, refY:5, markerWidth:7, markerHeight:7, orient:"auto" });
  marker.appendChild(el("path", { d:"M 0 1 L 10 5 L 0 9 z", fill:"$accent" }));
  defs.appendChild(marker);
  svg.appendChild(defs);
  const xMap = new Map();
  parts.forEach((p, i) => {
    const cx = pad + i * colW + colW/2;
    xMap.set(p.id, cx);
    svg.appendChild(el("rect", { x:cx-54, y:topY, width:108, height:34, rx:8, fill:"$nodeBg", stroke:"$nodeBorder", "stroke-width":1.3 }));
    svg.appendChild(el("text", { x:cx, y:topY+21, "text-anchor":"middle", "font-size":12, "font-weight":"600", fill:"$fg" }, p.label.slice(0,14)));
    svg.appendChild(el("line", { x1:cx, y1:topY+34, x2:cx, y2:H-16, stroke:"$nodeBorder", "stroke-dasharray":"4,4" }));
  });
  msgs.forEach((msg, i) => {
    const y = topY + 70 + i * rowH;
    const x1 = xMap.get(msg.from), x2 = xMap.get(msg.to);
    if (x1 === undefined || x2 === undefined) return;
    svg.appendChild(el("line", { x1, y1:y, x2, y2:y, stroke:"$accent", "stroke-width":1.6, "stroke-dasharray": msg.dashed ? "5,4" : "", "marker-end":"url(#sarr)" }));
    svg.appendChild(el("text", { x:(x1+x2)/2, y:y-7, "text-anchor":"middle", "font-size":11.5, fill:"$fg" }, msg.text.slice(0,30)));
  });
  return svg;
}
(function() {
  const wrap = document.getElementById("wrap");
  const lines = SRC.split(/\r?\n/);
  const first = (lines.find(l => l.trim() && !l.trim().startsWith("%%")) || "").trim();
  let svg = null;
  if (/^(flowchart|graph)\s+(LR|RL|TD|TB|BT)/i.test(first)) {
    const dir = first.split(/\s+/)[1].toUpperCase();
    svg = renderFlow(lines.slice(1), dir);
  } else if (/^stateDiagram/i.test(first)) {
    svg = renderFlow(lines.slice(1), "TD");
  } else if (/^sequenceDiagram/i.test(first)) {
    svg = renderSequence(lines.slice(1));
  }
  if (svg) {
    wrap.appendChild(svg);
  } else {
    const h = document.createElement("div");
    h.className = "hint";
    h.textContent = $quotedUnsupportedHint;
    const p = document.createElement("pre");
    p.textContent = SRC;
    wrap.appendChild(h);
    wrap.appendChild(p);
  }
})();
</script>
</body>
</html>
""".trimIndent()
}

@Suppress("DEPRECATION")
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createSandboxedWebView(
    context: android.content.Context,
    enableJs: Boolean,
    bgColor: Int,
    enableZoom: Boolean = enableJs,
    onMeasureContentHeight: ((Float) -> Boolean)? = null,
    onSnapshotCaptured: ((Bitmap) -> Unit)? = null
): WebView = WebView(context).apply {
    layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    setBackgroundColor(bgColor)
    setLayerType(if (enableZoom) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_SOFTWARE, null)
    if (!enableZoom) {
        isClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        setOnTouchListener { _, _ -> false }
    }
    settings.apply {
        javaScriptEnabled = enableJs
        allowFileAccess = false
        allowContentAccess = false
        allowFileAccessFromFileURLs = false
        allowUniversalAccessFromFileURLs = false
        blockNetworkLoads = true
        blockNetworkImage = true
        cacheMode = WebSettings.LOAD_NO_CACHE
        domStorageEnabled = false
        databaseEnabled = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportZoom(enableZoom)
        builtInZoomControls = enableZoom
        displayZoomControls = false
        loadWithOverviewMode = enableZoom
        useWideViewPort = enableZoom
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        setGeolocationEnabled(false)
    }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val scheme = request?.url?.scheme?.lowercase(Locale.ROOT)
            if (scheme == "data" || scheme == "about" || (enableJs && scheme == "blob")) {
                return null
            }
            return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            val cb = onSnapshotCaptured ?: return
            val wv = view ?: return
            val expectedTag = wv.tag ?: return
            val captured = java.util.concurrent.atomic.AtomicBoolean(false)
            fun tryCapture(attempt: Int) {
                if (captured.get() || !wv.isAttachedToWindow || wv.tag != expectedTag || wv.width <= 0 || wv.height <= 0) return
                val targetW = wv.width.coerceAtMost(1440)
                val targetH = wv.height.coerceAtMost(2400)
                val bmp = runCatching {
                    val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    if (targetW != wv.width || targetH != wv.height) {
                        canvas.scale(targetW.toFloat() / wv.width.toFloat(), targetH.toFloat() / wv.height.toFloat())
                    }
                    wv.draw(canvas)
                    out
                }.getOrNull() ?: return
                if (attempt < 2 && isUniformBitmap(bmp)) {
                    bmp.recycle()
                    wv.postDelayed({ tryCapture(attempt + 1) }, 160L)
                    return
                }
                if (captured.compareAndSet(false, true)) {
                    cb(bmp)
                } else {
                    bmp.recycle()
                }
            }
            val measured = java.util.concurrent.atomic.AtomicBoolean(false)
            fun startCapture() {
                wv.postVisualStateCallback(
                    expectedTag.hashCode().toLong(),
                    object : WebView.VisualStateCallback() {
                        override fun onComplete(requestId: Long) {
                            wv.postDelayed({ tryCapture(0) }, if (enableJs) 120L else 60L)
                        }
                    }
                )
                // Fallback in case software-layered WebView omits VisualStateCallback.
                wv.postDelayed({ tryCapture(0) }, if (enableJs) 320L else 280L)
            }
            if (onMeasureContentHeight != null && enableJs) {
                wv.postDelayed({
                    if (!measured.compareAndSet(false, true) || !wv.isAttachedToWindow || wv.tag != expectedTag) return@postDelayed
                    wv.evaluateJavascript(
                        "(function(){var b=document.body;return b?Math.ceil(b.getBoundingClientRect().height):0;})()"
                    ) { raw ->
                        val cssH = raw?.trim()?.trim('"')?.toFloatOrNull() ?: 0f
                        val resized = if (cssH >= 40f) onMeasureContentHeight(cssH) else false
                        wv.postDelayed({ startCapture() }, if (resized) 160L else 40L)
                    }
                }, 160L)
            } else {
                startCapture()
            }
        }
    }
}

@Composable
internal fun InlineSvgPreviewCard(
    svgCode: String,
    title: String = "",
    modifier: Modifier = Modifier,
    showCaptionBelow: Boolean = false,
    onOpenFull: (() -> Unit)? = null
) {
    val c = agyColors()
    val aspect = remember(svgCode) { parseSvgAspectRatio(svgCode) }
    val html = remember(svgCode, c.isDark) {
        wrapSvgInSandboxedHtml(svgCode, isDark = c.isDark, interactiveFit = false)
    }
    val cacheKey = remember(svgCode, c.isDark) {
        "svg_${svgCode.hashCode()}_${svgCode.length}_${c.isDark}"
    }
    var cachedBmp by remember(cacheKey) { mutableStateOf(webPreviewSnapshotCache.get(cacheKey)) }
    val imageBitmap = remember(cachedBmp) { cachedBmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val bgInt = if (c.isDark) AndroidColor.parseColor("#16181C") else AndroidColor.parseColor("#FFFFFF")
    val cardShape = RoundedCornerShape(14.dp)
    val sizeMod = if (aspect >= 0.72f) {
        Modifier.fillMaxWidth().aspectRatio(aspect)
    } else {
        Modifier.heightIn(max = 380.dp).aspectRatio(aspect, matchHeightConstraintsFirst = true)
    }

    DisableSelection {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = sizeMod
                        .clip(cardShape)
                        .background(if (c.isDark) Color(0xFF16181C) else Color(0xFFFFFFFF))
                        .border(0.6.dp, c.border.copy(alpha = 0.72f), cardShape)
                ) {
                    if (imageBitmap != null) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = title.ifBlank { trUi("SVG 预览", "SVG preview") },
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AndroidView(
                            factory = { ctx ->
                                createSandboxedWebView(
                                    ctx,
                                    enableJs = false,
                                    bgColor = bgInt,
                                    enableZoom = false,
                                    onSnapshotCaptured = { bmp ->
                                        webPreviewSnapshotCache.put(cacheKey, bmp)
                                        cachedBmp = bmp
                                    }
                                ).apply {
                                    tag = html.hashCode()
                                    loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                                }
                            },
                            update = { wv ->
                                val hKey = html.hashCode()
                                if (wv.tag != hKey) {
                                    wv.tag = hKey
                                    wv.setBackgroundColor(bgInt)
                                    wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                                }
                            },
                            onRelease = { wv ->
                                runCatching {
                                    wv.tag = null
                                    wv.stopLoading()
                                    wv.loadUrl("about:blank")
                                    wv.destroy()
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (onOpenFull != null) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(onClick = onOpenFull)
                        )
                    }
                }
            }
            if (showCaptionBelow && title.isNotBlank() && !title.startsWith("file://", ignoreCase = true) && title.length <= 60) {
                Text(
                    text = title,
                    fontSize = 11.5.sp,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun InlineHtmlPreviewCard(
    htmlCode: String,
    title: String = "",
    modifier: Modifier = Modifier,
    showCaptionBelow: Boolean = false,
    onOpenFull: (() -> Unit)? = null
) {
    val c = agyColors()
    val html = remember(htmlCode, c.isDark) {
        wrapHtmlForSandbox(htmlCode, isDark = c.isDark, inlineThumbnail = true)
    }
    val cacheKey = remember(htmlCode, c.isDark) {
        "html_${htmlCode.hashCode()}_${htmlCode.length}_${c.isDark}"
    }
    var cardHeightDp by remember(cacheKey) {
        mutableFloatStateOf(htmlSnapshotHeightDpCache.get(cacheKey) ?: 260f)
    }
    var cachedBmp by remember(cacheKey) { mutableStateOf(webPreviewSnapshotCache.get(cacheKey)) }
    val imageBitmap = remember(cachedBmp) { cachedBmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val bgInt = if (c.isDark) AndroidColor.parseColor("#16181C") else AndroidColor.parseColor("#FFFFFF")
    val cardShape = RoundedCornerShape(14.dp)

    DisableSelection {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeightDp.dp)
                    .clip(cardShape)
                    .background(if (c.isDark) Color(0xFF16181C) else Color(0xFFFFFFFF))
                    .border(0.6.dp, c.border.copy(alpha = 0.72f), cardShape)
            ) {
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = title.ifBlank { trUi("HTML 预览", "HTML preview") },
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            createSandboxedWebView(
                                ctx,
                                enableJs = true,
                                bgColor = bgInt,
                                enableZoom = false,
                                onMeasureContentHeight = { cssH ->
                                    val clamped = cssH.coerceIn(120f, 440f)
                                    htmlSnapshotHeightDpCache.put(cacheKey, clamped)
                                    val changed = kotlin.math.abs(clamped - cardHeightDp) > 6f
                                    if (changed) cardHeightDp = clamped
                                    changed
                                },
                                onSnapshotCaptured = { bmp ->
                                    webPreviewSnapshotCache.put(cacheKey, bmp)
                                    cachedBmp = bmp
                                }
                            ).apply {
                                tag = html.hashCode()
                                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                            }
                        },
                        update = { wv ->
                            val hKey = html.hashCode()
                            if (wv.tag != hKey) {
                                wv.tag = hKey
                                wv.setBackgroundColor(bgInt)
                                wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                            }
                        },
                        onRelease = { wv ->
                            runCatching {
                                wv.tag = null
                                wv.stopLoading()
                                wv.loadUrl("about:blank")
                                wv.destroy()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (onOpenFull != null) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(onClick = onOpenFull)
                    )
                }
            }
            if (showCaptionBelow && title.isNotBlank() && !title.startsWith("file://", ignoreCase = true) && title.length <= 60) {
                Text(
                    text = title,
                    fontSize = 11.5.sp,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun SandboxedCodePreviewDialog(
    lang: String,
    code: String,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val normLang = lang.trim().lowercase(Locale.ROOT)
    val isSvg = isSvgCodeBlock(normLang, code)
    val isMermaid = normLang == "mermaid"
    var showRawSource by remember { mutableStateOf(false) }

    val isEn = isAppEn()
    val mermaidUnsupportedHint = trUi(
        "离线沙箱暂不支持该 Mermaid 图表类型，已展示源码：",
        "This Mermaid diagram type is not supported in the offline sandbox. Showing source:"
    )

    val htmlPayload = remember(normLang, code, c.isDark, isEn) {
        when {
            isSvg -> wrapSvgInSandboxedHtml(code, isDark = c.isDark, interactiveFit = true)
            isMermaid -> wrapMermaidForSandbox(code, isDark = c.isDark, unsupportedHint = mermaidUnsupportedHint)
            else -> wrapHtmlForSandbox(code, isDark = c.isDark)
        }
    }
    val allowIsolatedJs = !isSvg
    val bgInt = if (c.isDark) AndroidColor.parseColor("#16181C") else AndroidColor.parseColor("#FFFFFF")

    if (isSvg) {
        val scope = rememberCoroutineScope()
        var isClosing by remember { mutableStateOf(false) }
        val backdropAlpha = remember { Animatable(0f) }
        val contentScale = remember { Animatable(0.92f) }

        LaunchedEffect(Unit) {
            launch { backdropAlpha.animateTo(1f, tween(200)) }
            launch { contentScale.animateTo(1f, AgyMotion.ApplePopupScaleSpring) }
        }

        fun requestDismiss() {
            if (isClosing) return
            isClosing = true
            scope.launch {
                val j1 = launch { backdropAlpha.animateTo(0f, tween(160)) }
                val j2 = launch { contentScale.animateTo(0.92f, AgyMotion.ApplePopupExitSpring) }
                j1.join()
                j2.join()
                onDismiss()
            }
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
                    setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
                    setWindowAnimations(0)
                    setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    @Suppress("DEPRECATION")
                    statusBarColor = AndroidColor.TRANSPARENT
                    @Suppress("DEPRECATION")
                    navigationBarColor = AndroidColor.TRANSPARENT
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = backdropAlpha.value.coerceIn(0f, 1f)))
            ) {
                AndroidView(
                    factory = { ctx ->
                        createSandboxedWebView(ctx, enableJs = false, bgColor = AndroidColor.BLACK, enableZoom = true).apply {
                            tag = htmlPayload.hashCode()
                            loadDataWithBaseURL(null, htmlPayload, "text/html", "UTF-8", null)
                        }
                    },
                    update = { wv ->
                        val key = htmlPayload.hashCode()
                        if (wv.tag != key) {
                            wv.tag = key
                            wv.loadDataWithBaseURL(null, htmlPayload, "text/html", "UTF-8", null)
                        }
                    },
                    onRelease = { wv ->
                        runCatching {
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            wv.destroy()
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = contentScale.value
                            scaleX = s
                            scaleY = s
                            alpha = backdropAlpha.value.coerceIn(0f, 1f)
                        }
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(14.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable { requestDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = trUi("关闭", "Close"),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    attributes = attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    attributes = attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                WindowCompat.setDecorFitsSystemWindows(this, false)
                setBackgroundDrawable(ColorDrawable(bgInt))
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                @Suppress("DEPRECATION")
                statusBarColor = AndroidColor.TRANSPARENT
                @Suppress("DEPRECATION")
                navigationBarColor = AndroidColor.TRANSPARENT
                val controller = WindowCompat.getInsetsController(this, decorView)
                controller.isAppearanceLightStatusBars = !c.isDark
                controller.isAppearanceLightNavigationBars = !c.isDark
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.surface)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.surfaceElevated)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { showRawSource = !showRawSource },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (showRawSource) Icons.Rounded.Visibility else Icons.Rounded.Code,
                            contentDescription = if (showRawSource) trUi("显示预览", "Show preview") else trUi("查看源码", "View source"),
                            tint = c.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = trUi("关闭", "Close"),
                            tint = c.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

                if (showRawSource) {
                    Text(
                        text = code,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.textPrimary,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(c.codeBg)
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(14.dp)
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            createSandboxedWebView(ctx, enableJs = allowIsolatedJs, bgColor = bgInt, enableZoom = true).apply {
                                tag = htmlPayload.hashCode()
                                loadDataWithBaseURL(null, htmlPayload, "text/html", "UTF-8", null)
                            }
                        },
                        update = { wv ->
                            val key = htmlPayload.hashCode()
                            if (wv.tag != key) {
                                wv.tag = key
                                wv.loadDataWithBaseURL(null, htmlPayload, "text/html", "UTF-8", null)
                            }
                        },
                        onRelease = { wv ->
                            runCatching {
                                wv.stopLoading()
                                wv.loadUrl("about:blank")
                                wv.destroy()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
        }
    }
}

private fun decodeSampledBytesForCard(bytes: ByteArray, maxDim: Int = 1080): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

private fun decodeSampledFileForCard(file: File, maxDim: Int = 1080): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

private suspend fun fetchRemoteImageBytes(urlStr: String, maxBytes: Int = 10 * 1024 * 1024): Result<ByteArray> =
    withContext(Dispatchers.IO) {
        remoteImageCache.get(urlStr)?.let { return@withContext Result.success(it) }
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "AntigravityMobile")
            }
            try {
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val buf = ByteArray(16 * 1024)
                val out = java.io.ByteArrayOutputStream()
                conn.inputStream.use { inp ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        if (out.size() + n > maxBytes) error(AppI18n.tr("图片过大", "Image too large"))
                        out.write(buf, 0, n)
                    }
                }
                val bytes = out.toByteArray()
                remoteImageCache.put(urlStr, bytes)
                bytes
            } finally {
                conn.disconnect()
            }
        }
    }

private sealed class LoadedInlineVisual {
    data object Loading : LoadedInlineVisual()
    data class Raster(
        val bitmap: ImageBitmap,
        val previewItem: MediaPreviewItem,
        val aspectRatio: Float = 1.5f
    ) : LoadedInlineVisual()
    data class Svg(val code: String) : LoadedInlineVisual()
    data class Html(val code: String) : LoadedInlineVisual()
    data class Failed(val reason: String) : LoadedInlineVisual()
}

@Composable
internal fun InlineMarkdownImageCard(
    alt: String,
    target: String,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val previewController = LocalMediaPreviewState.current
    val isEn = isAppEn()
    val cleanTarget = remember(target) { target.trim().removeSurrounding("<", ">") }
    var visual by remember(cleanTarget) { mutableStateOf<LoadedInlineVisual>(LoadedInlineVisual.Loading) }
    var openSvgDialog by remember { mutableStateOf(false) }

    LaunchedEffect(cleanTarget, previewController, isEn) {
        visual = LoadedInlineVisual.Loading
        val lower = cleanTarget.lowercase(Locale.ROOT)
        visual = when {
            lower.startsWith("data:image/svg+xml") -> {
                val decoded = runCatching {
                    val idx = cleanTarget.indexOf(',')
                    val header = cleanTarget.substring(0, idx)
                    val payload = cleanTarget.substring(idx + 1)
                    if (header.contains(";base64", ignoreCase = true)) {
                        String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
                    } else {
                        decodePercentEncodedUtf8(payload)
                    }
                }.getOrNull()
                if (!decoded.isNullOrBlank()) LoadedInlineVisual.Svg(decoded)
                else LoadedInlineVisual.Failed(AppI18n.tr("SVG 数据无效", "Invalid SVG data"))
            }
            lower.startsWith("data:text/html") -> {
                val decoded = runCatching {
                    val idx = cleanTarget.indexOf(',')
                    val header = cleanTarget.substring(0, idx)
                    val payload = cleanTarget.substring(idx + 1)
                    if (header.contains(";base64", ignoreCase = true)) {
                        String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
                    } else {
                        decodePercentEncodedUtf8(payload)
                    }
                }.getOrNull()
                if (!decoded.isNullOrBlank()) LoadedInlineVisual.Html(decoded)
                else LoadedInlineVisual.Failed(AppI18n.tr("HTML 数据无效", "Invalid HTML data"))
            }
            lower.startsWith("data:image/") -> {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val idx = cleanTarget.indexOf(',')
                        require(idx > 0)
                        val bytes = Base64.decode(cleanTarget.substring(idx + 1), Base64.DEFAULT)
                        val bmp = decodeSampledBytesForCard(bytes) ?: error(AppI18n.tr("无法解码图片", "Unable to decode image"))
                        val ratio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceIn(0.5f, 2.4f)
                        LoadedInlineVisual.Raster(
                            bitmap = bmp.asImageBitmap(),
                            previewItem = MediaPreviewItem.ImageBytes(bytes = bytes, title = alt.ifBlank { AppI18n.tr("图片", "Image") }),
                            aspectRatio = ratio
                        )
                    }
                }
                res.getOrElse { LoadedInlineVisual.Failed(it.message ?: AppI18n.tr("解码失败", "Decode failed")) }
            }
            lower.startsWith("http://") || lower.startsWith("https://") -> {
                val bytesRes = fetchRemoteImageBytes(cleanTarget)
                bytesRes.fold(
                    onSuccess = { bytes ->
                        if (isSvgPath(cleanTarget)) {
                            LoadedInlineVisual.Svg(String(bytes, Charsets.UTF_8))
                        } else {
                            val bmp = withContext(Dispatchers.IO) { decodeSampledBytesForCard(bytes) }
                            if (bmp != null) {
                                val ratio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceIn(0.5f, 2.4f)
                                LoadedInlineVisual.Raster(
                                    bitmap = bmp.asImageBitmap(),
                                    previewItem = MediaPreviewItem.ImageBytes(
                                        bytes = bytes,
                                        title = alt.ifBlank { cleanTarget.substringAfterLast('/').substringBefore('?') },
                                        mimeType = guessMediaMimeType(cleanTarget)
                                    ),
                                    aspectRatio = ratio
                                )
                            } else LoadedInlineVisual.Failed(AppI18n.tr("无法解码图片", "Unable to decode image"))
                        }
                    },
                    onFailure = { LoadedInlineVisual.Failed(it.message ?: AppI18n.tr("加载失败", "Load failed")) }
                )
            }
            else -> {
                val (decodedPath, _) = parseFileLinkTarget(cleanTarget)
                val fileRes = if (previewController != null) {
                    previewController.resolveFile(decodedPath, false)
                } else {
                    withContext(Dispatchers.IO) {
                        val f = File(decodedPath)
                        if (f.isFile && f.canRead()) Result.success(f)
                        else Result.failure(IllegalStateException(AppI18n.tr("无法读取图片", "Unable to read image")))
                    }
                }
                fileRes.fold(
                    onSuccess = { file ->
                        if (isSvgPath(decodedPath)) {
                            val svgText = withContext(Dispatchers.IO) {
                                runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                            }
                            if (!svgText.isNullOrBlank()) LoadedInlineVisual.Svg(svgText)
                            else LoadedInlineVisual.Failed(AppI18n.tr("SVG 读取失败", "Failed to read SVG"))
                        } else if (isHtmlPath(decodedPath)) {
                            val htmlText = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (file.length() > 2 * 1024 * 1024) error(AppI18n.tr("HTML 文件过大", "HTML file too large"))
                                    file.readText(Charsets.UTF_8)
                                }
                            }
                            htmlText.fold(
                                onSuccess = { txt ->
                                    if (txt.isNotBlank()) LoadedInlineVisual.Html(txt)
                                    else LoadedInlineVisual.Failed(AppI18n.tr("HTML 文件为空", "HTML file is empty"))
                                },
                                onFailure = { err ->
                                    LoadedInlineVisual.Failed(err.message ?: AppI18n.tr("HTML 读取失败", "Failed to read HTML"))
                                }
                            )
                        } else {
                            val bmp = withContext(Dispatchers.IO) { decodeSampledFileForCard(file) }
                            if (bmp != null) {
                                val ratio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceIn(0.5f, 2.4f)
                                LoadedInlineVisual.Raster(
                                    bitmap = bmp.asImageBitmap(),
                                    previewItem = MediaPreviewItem.ImagePath(
                                        path = decodedPath,
                                        title = alt.ifBlank { decodedPath.substringAfterLast('/') },
                                        mimeType = guessMediaMimeType(decodedPath)
                                    ),
                                    aspectRatio = ratio
                                )
                            } else LoadedInlineVisual.Failed(AppI18n.tr("无法解码本地图片", "Unable to decode local image"))
                        }
                    },
                    onFailure = { LoadedInlineVisual.Failed(it.message ?: AppI18n.tr("图片不可用", "Image unavailable")) }
                )
            }
        }
    }

    DisableSelection {
        when (val cur = visual) {
            LoadedInlineVisual.Loading -> Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.surfaceElevated)
                    .border(0.6.dp, c.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 1.8.dp, color = c.accent)
                    Text(trUi("加载图片...", "Loading image..."), fontSize = 12.sp, color = c.textMuted)
                }
            }
            is LoadedInlineVisual.Svg -> {
                InlineSvgPreviewCard(
                    svgCode = cur.code,
                    title = alt.ifBlank { cleanTarget.substringAfterLast('/').substringBefore('?') },
                    modifier = modifier,
                    showCaptionBelow = true,
                    onOpenFull = { openSvgDialog = true }
                )
                if (openSvgDialog) {
                    SandboxedCodePreviewDialog(lang = "svg", code = cur.code, onDismiss = { openSvgDialog = false })
                }
            }
            is LoadedInlineVisual.Html -> {
                InlineHtmlPreviewCard(
                    htmlCode = cur.code,
                    title = alt.ifBlank { cleanTarget.substringAfterLast('/').substringBefore('?') },
                    modifier = modifier,
                    showCaptionBelow = true,
                    onOpenFull = { openSvgDialog = true }
                )
                if (openSvgDialog) {
                    SandboxedCodePreviewDialog(lang = "html", code = cur.code, onDismiss = { openSvgDialog = false })
                }
            }
            is LoadedInlineVisual.Raster -> Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Image(
                        bitmap = cur.bitmap,
                        contentDescription = alt.ifBlank { trUi("图片预览", "Image preview") },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .let { base ->
                                if (cur.aspectRatio >= 0.85f) {
                                    base.fillMaxWidth().aspectRatio(cur.aspectRatio)
                                } else {
                                    base.heightIn(max = 320.dp).aspectRatio(cur.aspectRatio, matchHeightConstraintsFirst = true)
                                }
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .border(0.6.dp, c.border.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .appleSpringPress(pressedScale = 0.97f) {
                                previewController?.open(listOf(cur.previewItem), 0)
                            }
                    )
                }
                if (alt.isNotBlank() && !alt.startsWith("file://", ignoreCase = true) && alt.length <= 60) {
                    Text(
                        text = alt,
                        fontSize = 11.5.sp,
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }
            is LoadedInlineVisual.Failed -> Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.surfaceElevated)
                    .border(0.6.dp, c.border.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = c.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = alt.ifBlank { cleanTarget.substringAfterLast('/') }.ifBlank { trUi("图片预览失败", "Image preview failed") },
                    fontSize = 12.sp,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = cur.reason.take(18),
                    fontSize = 10.5.sp,
                    color = c.textMuted
                )
            }
        }
    }
}

// ---------- Nano Banana (generate_image) shimmer → blur-to-clear → stacked deck ----------

internal data class GeneratedImageEntry(
    val key: String,
    val prompt: String,
    val isRunning: Boolean,
    val isError: Boolean,
    val imagePath: String?,
    val dataUri: String?
)

internal fun isImageGenerationTool(tc: AssistantBlock.ToolCallBlock): Boolean {
    val kind = tc.kind.trim().lowercase(Locale.ROOT)
    if (kind in setOf("search", "fetch", "read", "edit", "delete", "think", "execute")) return false
    val title = tc.title.trim().lowercase(Locale.ROOT)
    val id = tc.toolCallId.trim().lowercase(Locale.ROOT)
    if (title.startsWith("搜索") || title.startsWith("search") || title.startsWith("read ") ||
        title.startsWith("check ") || title.startsWith("run ")
    ) return false
    val tokens = listOf("generate_image", "generateimage", "submit_image", "image_gen")
    return tokens.any { tok ->
        id == tok || id.contains(tok) || title == tok ||
            Regex("""(?:^|[\s:/._-])\Q$tok\E(?:$|[\s:/._-])""").containsMatchIn(title)
    }
}

private val GENERATED_PATH_REGEX = Regex(
    """(?:file://)?(/[A-Za-z0-9._/\-\s\u4E00-\u9FFF]+?\.(?:png|jpe?g|webp))""",
    RegexOption.IGNORE_CASE
)
private val DATA_IMAGE_REGEX = Regex("""data:image/[a-zA-Z0-9.+-]+;base64,[A-Za-z0-9+/=]+""")

private fun extractImagePrompt(tc: AssistantBlock.ToolCallBlock): String {
    val rawIn = tc.input.trim()
    if (rawIn.startsWith("{")) {
        val obj = runCatching { JSONObject(rawIn) }.getOrNull()
        val p = obj?.optString("Prompt")?.ifBlank { null }
            ?: obj?.optString("prompt")?.ifBlank { null }
            ?: obj?.optString("description")?.ifBlank { null }
        if (!p.isNullOrBlank()) return p.replace(Regex("""\n?<truncated\s+\d+\s+bytes>.*$""", RegexOption.DOT_MATCHES_ALL), "").trim().trim('"')
    }
    return rawIn.lineSequence().firstOrNull()?.trim()?.trim('"')?.take(80).orEmpty()
}

private fun extractGeneratedImageEntries(tc: AssistantBlock.ToolCallBlock): List<GeneratedImageEntry> {
    val prompt = extractImagePrompt(tc)
    val normStatus = tc.status.trim().lowercase(Locale.ROOT)
    val isFinished = normStatus == "completed" || normStatus == "done" || normStatus == "success"
    val isRunning = normStatus.isEmpty() || normStatus == "pending" || normStatus == "running" ||
        normStatus == "in_progress" || normStatus == "executing"
    val isError = normStatus == "failed" || normStatus == "error" || (isFinished && tc.output.isBlank())

    val paths = linkedSetOf<String>()
    val dataUris = linkedSetOf<String>()

    if (tc.locationPath.isNotBlank() && classifyMediaPath(tc.locationPath).first) {
        paths += tc.locationPath.removePrefix("file://").trim()
    }
    val hay = tc.output
    GENERATED_PATH_REGEX.findAll(hay).forEach { m ->
        val p = m.groupValues[1].trim()
        if (p.length >= 5 && !p.contains('\n')) paths += p
    }
    DATA_IMAGE_REGEX.findAll(hay).forEach { m ->
        dataUris += m.value
    }

    if (paths.isEmpty() && dataUris.isEmpty()) {
        return listOf(
            GeneratedImageEntry(
                key = tc.toolCallId.ifBlank { "${tc.title}_${prompt.hashCode()}" },
                prompt = prompt,
                isRunning = isRunning,
                isError = isError,
                imagePath = null,
                dataUri = null
            )
        )
    }
    val out = mutableListOf<GeneratedImageEntry>()
    paths.forEachIndexed { idx, p ->
        out += GeneratedImageEntry(
            key = "${tc.toolCallId}_p$idx:$p",
            prompt = prompt,
            isRunning = false,
            isError = false,
            imagePath = p,
            dataUri = null
        )
    }
    dataUris.forEachIndexed { idx, u ->
        out += GeneratedImageEntry(
            key = "${tc.toolCallId}_d$idx:${u.hashCode()}",
            prompt = prompt,
            isRunning = false,
            isError = false,
            imagePath = null,
            dataUri = u
        )
    }
    return out
}

@Composable
internal fun NanoBananaImageDeckCard(
    blocks: List<AssistantBlock.ToolCallBlock>,
    modifier: Modifier = Modifier
) {
    val entries = remember(blocks) { blocks.flatMap { extractGeneratedImageEntries(it) } }
    NanoBananaEntriesDeckCard(entries = entries, modifier = modifier)
}

@Composable
internal fun NanoBananaEntriesDeckCard(
    entries: List<GeneratedImageEntry>,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val previewController = LocalMediaPreviewState.current
    val displayEntries = remember(entries) {
        val validOrRunning = entries.filter { !it.isError || it.imagePath != null || it.dataUri != null }
        when {
            validOrRunning.isNotEmpty() -> validOrRunning
            else -> entries
        }
    }
    if (displayEntries.isEmpty()) return

    val isEn = isAppEn()
    val readyPreviewItems = remember(displayEntries, isEn) {
        displayEntries.mapNotNull { entry ->
            when {
                entry.imagePath != null -> MediaPreviewItem.ImagePath(
                    path = entry.imagePath,
                    title = entry.prompt.take(30).ifBlank { entry.imagePath.substringAfterLast('/') },
                    mimeType = guessMediaMimeType(entry.imagePath)
                )
                entry.dataUri != null -> {
                    val idx = entry.dataUri.indexOf(',')
                    val bytes = if (idx > 0) runCatching {
                        Base64.decode(entry.dataUri.substring(idx + 1), Base64.DEFAULT)
                    }.getOrNull() else null
                    bytes?.let { MediaPreviewItem.ImageBytes(it, title = entry.prompt.take(30).ifBlank { if (isEn) "AI generated image" else "AI 生成图片" }) }
                }
                else -> null
            }
        }
    }

    DisableSelection {
        if (displayEntries.size == 1) {
            NanoBananaSingleCard(
                entry = displayEntries.first(),
                isInDeck = false,
                onTap = {
                    if (readyPreviewItems.isNotEmpty()) {
                        previewController?.open(readyPreviewItems, 0)
                    }
                },
                modifier = modifier.fillMaxWidth()
            )
        } else {
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { displayEntries.size })
            val anyRunning = displayEntries.any { it.isRunning }
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        pageSpacing = (-16).dp,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                        val absOff = abs(pageOffset).coerceIn(0f, 1.5f)
                        val entry = displayEntries[page]
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(10f - absOff)
                                .graphicsLayer {
                                    val s = 1f - 0.08f * absOff.coerceAtMost(1f)
                                    scaleX = s
                                    scaleY = s
                                    rotationZ = (-pageOffset * 4.5f).coerceIn(-6f, 6f)
                                    translationY = absOff * 10f
                                    alpha = (1f - 0.25f * absOff).coerceIn(0.65f, 1f)
                                }
                        ) {
                            NanoBananaSingleCard(
                                entry = entry,
                                isInDeck = true,
                                onTap = {
                                    val readyIdx = displayEntries.take(page + 1).count { it.imagePath != null || it.dataUri != null } - 1
                                    if (readyIdx >= 0 && readyIdx < readyPreviewItems.size) {
                                        previewController?.open(readyPreviewItems, readyIdx)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.surfaceElevated)
                            .border(0.6.dp, c.border.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        displayEntries.forEachIndexed { i, _ ->
                            val selected = pagerState.currentPage == i
                            Box(
                                modifier = Modifier
                                    .size(width = if (selected) 14.dp else 5.dp, height = 5.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) c.accent else c.textMuted.copy(alpha = 0.4f))
                            )
                        }
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = if (anyRunning) {
                                trUi(
                                    "生成中 · ${pagerState.currentPage + 1}/${displayEntries.size}",
                                    "Generating · ${pagerState.currentPage + 1}/${displayEntries.size}"
                                )
                            } else {
                                trUi(
                                    "${pagerState.currentPage + 1}/${displayEntries.size} · 左右滑翻页",
                                    "${pagerState.currentPage + 1}/${displayEntries.size} · Swipe"
                                )
                            },
                            fontSize = 10.5.sp,
                            color = c.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NanoBananaSingleCard(
    entry: GeneratedImageEntry,
    isInDeck: Boolean = false,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    val previewController = LocalMediaPreviewState.current
    var loadedBmp by remember(entry.key) { mutableStateOf<ImageBitmap?>(null) }
    var loadedAspectRatio by remember(entry.key) { mutableFloatStateOf(0.8f) }
    var loadFailed by remember(entry.key) { mutableStateOf(false) }
    val blurAnim = remember(entry.key) {
        Animatable(if (entry.key in revealedImageKeys) 0f else 24f)
    }
    val revealAlpha = remember(entry.key) {
        Animatable(if (entry.key in revealedImageKeys) 1f else 0.45f)
    }
    val revealScale = remember(entry.key) {
        Animatable(if (entry.key in revealedImageKeys) 1f else 1.045f)
    }

    LaunchedEffect(entry.imagePath, entry.dataUri, previewController) {
        loadedBmp = null
        loadFailed = false
        when {
            entry.dataUri != null -> {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        val idx = entry.dataUri.indexOf(',')
                        val bytes = Base64.decode(entry.dataUri.substring(idx + 1), Base64.DEFAULT)
                        decodeSampledBytesForCard(bytes)
                    }.getOrNull()
                }
                if (bmp != null) {
                    loadedAspectRatio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceIn(0.55f, 2.2f)
                    loadedBmp = bmp.asImageBitmap()
                } else loadFailed = true
            }
            entry.imagePath != null -> {
                val fileRes = if (previewController != null) {
                    previewController.resolveFile(entry.imagePath, false)
                } else {
                    withContext(Dispatchers.IO) {
                        val f = File(entry.imagePath)
                        if (f.isFile && f.canRead()) Result.success(f)
                        else Result.failure(IllegalStateException("missing"))
                    }
                }
                val bmp = fileRes.getOrNull()?.let { f ->
                    withContext(Dispatchers.IO) { decodeSampledFileForCard(f) }
                }
                if (bmp != null) {
                    loadedAspectRatio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceIn(0.55f, 2.2f)
                    loadedBmp = bmp.asImageBitmap()
                } else loadFailed = true
            }
        }
    }

    LaunchedEffect(loadedBmp) {
        if (loadedBmp != null && entry.key !in revealedImageKeys) {
            revealedImageKeys += entry.key
            blurAnim.animateTo(0f, tween(durationMillis = 620, easing = AgyMotion.StrongEaseOut))
        }
    }
    LaunchedEffect(loadedBmp) {
        if (loadedBmp != null && revealAlpha.value < 1f) {
            revealAlpha.animateTo(1f, tween(durationMillis = 520, easing = AgyMotion.StrongEaseOut))
        }
    }
    LaunchedEffect(loadedBmp) {
        if (loadedBmp != null && revealScale.value > 1f) {
            revealScale.animateTo(1f, tween(durationMillis = 620, easing = AgyMotion.StrongEaseOut))
        }
    }

    val shimmerInf = rememberInfiniteTransition(label = "nanoBananaShimmer")
    val shimmerShift by shimmerInf.animateFloat(
        initialValue = -320f,
        targetValue = 980f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1650, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "nanoShimmerShift"
    )
    val shimmerColors = if (c.isDark) {
        listOf(
            Color(0xFF1D222D),
            Color(0xFF2E2A48),
            Color(0xFF3E3828),
            Color(0xFF23324A),
            Color(0xFF1D222D)
        )
    } else {
        listOf(
            Color(0xFFEFF2F7),
            Color(0xFFE7E2FB),
            Color(0xFFFBF1D3),
            Color(0xFFDFECFD),
            Color(0xFFEFF2F7)
        )
    }

    val cardShape = RoundedCornerShape(20.dp)
    val sizeMod = when {
        isInDeck -> Modifier.fillMaxSize()
        loadedBmp != null -> {
            if (loadedAspectRatio >= 0.85f) {
                Modifier.fillMaxWidth().aspectRatio(loadedAspectRatio)
            } else {
                Modifier.heightIn(max = 360.dp).aspectRatio(loadedAspectRatio, matchHeightConstraintsFirst = true)
            }
        }
        else -> Modifier.fillMaxWidth().height(238.dp)
    }
    Box(
        modifier = modifier
            .then(sizeMod)
            .clip(cardShape)
            .border(0.6.dp, c.border.copy(alpha = 0.72f), cardShape)
            .background(
                if (loadedBmp != null) c.surfaceElevated
                else Color.Transparent
            )
            .appleSpringPress(pressedScale = 0.97f, enabled = loadedBmp != null) { onTap() }
    ) {
        val bmp = loadedBmp
        when {
            bmp != null -> {
                Image(
                    bitmap = bmp,
                    contentDescription = entry.prompt.ifBlank { trUi("AI 生成图片", "AI generated image") },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = revealAlpha.value
                            scaleX = revealScale.value
                            scaleY = revealScale.value
                        }
                        .let { base ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurAnim.value > 0.2f) {
                                base.blur(blurAnim.value.dp)
                            } else base
                        }
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFFFFD86B),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = entry.prompt.ifBlank { trUi("点击全屏查看或保存", "Tap to view or save") },
                            fontSize = 11.5.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            entry.isError || loadFailed -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(c.surfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = c.textMuted,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = if (entry.isError) trUi("生图失败", "Generation failed") else trUi("图片暂无法预览", "Preview unavailable"),
                            fontSize = 12.5.sp,
                            color = c.textSecondary
                        )
                    }
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = shimmerColors,
                                start = Offset(shimmerShift - 260f, 0f),
                                end = Offset(shimmerShift + 260f, 380f)
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (c.isDark) Color(0xFFFFD86B) else Color(0xFFD99A14),
                            modifier = Modifier.size(28.dp)
                        )
                        AnimatedEllipsisText(
                            text = trUi("正在绘制…", "Generating…"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.textPrimary,
                            animate = true
                        )
                    }
                    if (entry.prompt.isNotBlank()) {
                        Text(
                            text = entry.prompt,
                            fontSize = 11.sp,
                            color = c.textSecondary.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}
