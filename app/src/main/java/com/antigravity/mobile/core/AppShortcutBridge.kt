package com.antigravity.mobile.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Cross-OEM high-frequency DeepLink & Intent shortcut dispatcher.
 * Skips home-screen navigation, splash ads, and search-box clicking in one hop.
 * Never performs irreversible actions (uses ACTION_DIAL instead of ACTION_CALL, opens compose UI for SMS).
 */
object AppShortcutBridge {

    data class ShortcutResult(
        val ok: Boolean,
        val code: Int,
        val message: String
    )

    private data class AppShortcutSpec(
        val name: String,
        val pkg: String,
        val needsArg: Boolean,
        val desc: String
    )

    private val APP_SHORTCUTS = listOf(
        AppShortcutSpec("alipay_scan", "com.eg.android.AlipayGphone", false, "Open Alipay QR scanner"),
        AppShortcutSpec("alipay_pay", "com.eg.android.AlipayGphone", false, "Open Alipay payment code"),
        AppShortcutSpec("alipay_transit", "com.eg.android.AlipayGphone", false, "Open Alipay transit card"),
        AppShortcutSpec("wechat_scan", "com.tencent.mm", false, "Open WeChat QR scanner"),
        AppShortcutSpec("taobao_search", "com.taobao.taobao", true, "Search Taobao products"),
        AppShortcutSpec("jd_search", "com.jingdong.app.mall", true, "Search JD products"),
        AppShortcutSpec("pdd_search", "com.xunmeng.pinduoduo", true, "Search Pinduoduo products"),
        AppShortcutSpec("meituan_search", "com.sankuai.meituan", true, "Search Meituan"),
        AppShortcutSpec("bilibili_search", "tv.danmaku.bili", true, "Search Bilibili videos"),
        AppShortcutSpec("douyin_search", "com.ss.android.ugc.aweme", true, "Search Douyin"),
        AppShortcutSpec("xhs_search", "com.xingin.xhs", true, "Search Xiaohongshu"),
        AppShortcutSpec("zhihu_search", "com.zhihu.android", true, "Search Zhihu")
    )

    private fun isInstalled(context: Context, pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private fun enc(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    fun listAvailable(context: Context): String {
        val universal = listOf(
            "dial <phone>",
            "sms <phone> [body]",
            "web <url_or_query>",
            "map_search <query>",
            "map_nav <dest>"
        )
        val installed = APP_SHORTCUTS.filter { isInstalled(context, it.pkg) }
            .map { spec ->
                if (spec.needsArg) "${spec.name} <query>" else spec.name
            }
        val maps = buildList {
            if (isInstalled(context, "com.autonavi.minimap")) add("amap")
            if (isInstalled(context, "com.baidu.BaiduMap")) add("baidu_map")
            if (isEmpty()) add("geo_fallback")
        }
        return buildString {
            append("universal: ").append(universal.joinToString(", "))
            append("\nmap_backend: ").append(maps.joinToString(", "))
            append("\napp_shortcuts: ")
            if (installed.isEmpty()) {
                append("(none installed)")
            } else {
                append(installed.joinToString(", "))
            }
        }
    }

    fun execute(
        context: Context,
        rawName: String,
        rawArg: String,
        startActivity: (Intent) -> Pair<Boolean, String?>
    ): ShortcutResult {
        val name = rawName.trim().lowercase()
        val arg = rawArg.trim()
        if (name.isEmpty() || name == "list") {
            return ShortcutResult(true, 200, listAvailable(context))
        }

        val intent: Intent = when (name) {
            "dial" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut dial <phone>")
                val cleaned = arg.filter { it.isDigit() || it == '+' || it == '#' || it == '*' || it == '-' }
                if (cleaned.isEmpty()) return ShortcutResult(false, 400, "Invalid phone number: $arg")
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned"))
            }
            "sms" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut sms <phone> [body]")
                val sp = arg.indexOf(' ')
                val phone = (if (sp < 0) arg else arg.substring(0, sp))
                    .filter { it.isDigit() || it == '+' || it == '-' }
                val body = if (sp < 0) "" else arg.substring(sp + 1).trim()
                if (phone.isEmpty()) return ShortcutResult(false, 400, "Invalid phone number for sms")
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
                    if (body.isNotEmpty()) putExtra("sms_body", body)
                }
            }
            "web" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut web <url_or_query>")
                val uri = if (arg.startsWith("http://", true) || arg.startsWith("https://", true)) {
                    Uri.parse(arg)
                } else {
                    Uri.parse("https://www.bing.com/search?q=${enc(arg)}")
                }
                Intent(Intent.ACTION_VIEW, uri)
            }
            "map_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut map_search <query>")
                when {
                    isInstalled(context, "com.autonavi.minimap") ->
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("androidamap://poi?sourceApplication=Antigravity&keywords=${enc(arg)}&dev=0")
                        ).setPackage("com.autonavi.minimap")
                    isInstalled(context, "com.baidu.BaiduMap") ->
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("baidumap://map/place/search?query=${enc(arg)}&src=Antigravity")
                        ).setPackage("com.baidu.BaiduMap")
                    else ->
                        Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${enc(arg)}"))
                }
            }
            "map_nav" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut map_nav <destination>")
                when {
                    isInstalled(context, "com.autonavi.minimap") ->
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("amapuri://route/plan/?dname=${enc(arg)}&dev=0&t=0")
                        ).setPackage("com.autonavi.minimap")
                    isInstalled(context, "com.baidu.BaiduMap") ->
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("baidumap://map/direction?destination=${enc(arg)}&mode=driving&src=Antigravity")
                        ).setPackage("com.baidu.BaiduMap")
                    else ->
                        Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${enc(arg)}"))
                }
            }
            "alipay_scan" -> requireInstalledUri(context, "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?saId=10000007")
            "alipay_pay" -> requireInstalledUri(context, "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?saId=20000056")
            "alipay_transit" -> requireInstalledUri(context, "com.eg.android.AlipayGphone", "alipays://platformapi/startapp?saId=200011235")
            "wechat_scan" -> {
                if (!isInstalled(context, "com.tencent.mm")) {
                    return ShortcutResult(false, 404, "App not installed: com.tencent.mm")
                }
                Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName("com.tencent.mm", "com.tencent.mm.ui.LauncherUI")
                    putExtra("LauncherUI.From.Scaner.Shortcut", true)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            }
            "taobao_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut taobao_search <query>")
                requireInstalledUri(context, "com.taobao.taobao", "taobao://s.m.taobao.com/h5?q=${enc(arg)}")
            }
            "jd_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut jd_search <query>")
                val json = JSONObject().apply {
                    put("category", "jump")
                    put("des", "search")
                    put("keyWord", arg)
                }.toString()
                requireInstalledUri(context, "com.jingdong.app.mall", "openapp.jdmobile://virtual?params=${enc(json)}")
            }
            "pdd_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut pdd_search <query>")
                requireInstalledUri(
                    context,
                    "com.xunmeng.pinduoduo",
                    "pinduoduo://com.xunmeng.pinduoduo/search_result.html?search_key=${enc(arg)}"
                )
            }
            "meituan_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut meituan_search <query>")
                requireInstalledUri(context, "com.sankuai.meituan", "imeituan://www.meituan.com/search?q=${enc(arg)}")
            }
            "bilibili_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut bilibili_search <query>")
                requireInstalledUri(context, "tv.danmaku.bili", "bilibili://search?keyword=${enc(arg)}")
            }
            "douyin_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut douyin_search <query>")
                requireInstalledUri(context, "com.ss.android.ugc.aweme", "snssdk1128://search?keyword=${enc(arg)}")
            }
            "xhs_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut xhs_search <query>")
                requireInstalledUri(context, "com.xingin.xhs", "xhsdiscover://search/result?keyword=${enc(arg)}")
            }
            "zhihu_search" -> {
                if (arg.isEmpty()) return ShortcutResult(false, 400, "Usage: shortcut zhihu_search <query>")
                requireInstalledUri(context, "com.zhihu.android", "zhihu://search?q=${enc(arg)}")
            }
            else -> return ShortcutResult(
                false,
                404,
                "Unknown shortcut '$name'. Available:\n${listAvailable(context)}"
            )
        } ?: return ShortcutResult(false, 404, "Shortcut target app not installed for '$name'")

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val (ok, err) = startActivity(intent)
        return if (ok) {
            ShortcutResult(true, 200, if (arg.isNotEmpty()) "SHORTCUT $name ($arg)" else "SHORTCUT $name")
        } else {
            ShortcutResult(false, 500, err ?: "Failed to launch shortcut '$name'")
        }
    }

    private fun requireInstalledUri(context: Context, pkg: String, uriStr: String): Intent? {
        if (!isInstalled(context, pkg)) return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).setPackage(pkg)
    }
}
