package com.antigravity.mobile.core

enum class PluginCompat {
    READY,
    NEEDS_DESKTOP_OR_OAUTH
}

data class OfficialPluginEntry(
    val id: String,
    val displayName: String,
    val category: String,
    val description: String,
    val compat: PluginCompat = PluginCompat.READY,
    val note: String = ""
) {
    val installTarget: String
        get() = "$id@antigravity-plugins-official"
}

/**
 * Curated catalog of real plugin IDs verified from agy-bin v1.6.4 (antigravity-plugins-official).
 */
object OfficialPluginCatalog {
    val entries: List<OfficialPluginEntry> = listOf(
        // 使用 Google 构建（技能 / 远程 MCP 为主，手机端直装友好）
        OfficialPluginEntry(
            id = "gemini-api",
            displayName = "Gemini API",
            category = "使用 Google 构建",
            description = "Gemini 模型、多模态、语音、视频生成与 RAG 开发技能与官方文档 MCP"
        ),
        OfficialPluginEntry(
            id = "android-cli-plugin",
            displayName = "Android CLI",
            category = "使用 Google 构建",
            description = "Android 开发、项目创建、AVD/设备调试与 Compose 预览规范"
        ),
        OfficialPluginEntry(
            id = "chrome-devtools-plugin",
            displayName = "Chrome DevTools",
            category = "使用 Google 构建",
            description = "网页调试、性能/LCP、无障碍与 Cookie 排查技能"
        ),
        OfficialPluginEntry(
            id = "modern-web-guidance-plugin",
            displayName = "Modern Web Guidance",
            category = "使用 Google 构建",
            description = "现代 HTML/CSS/Web API 与 Chrome 扩展开发最佳实践"
        ),
        OfficialPluginEntry(
            id = "firebase",
            displayName = "Firebase",
            category = "使用 Google 构建",
            description = "Firebase 后端、AI、数据库与运维基础设施指南"
        ),
        OfficialPluginEntry(
            id = "flutter",
            displayName = "Flutter",
            category = "使用 Google 构建",
            description = "Flutter 跨平台界面、状态管理与工程规范"
        ),
        OfficialPluginEntry(
            id = "google-antigravity-sdk",
            displayName = "Google Antigravity SDK",
            category = "使用 Google 构建",
            description = "使用官方 Python SDK 编排 Agent 与自定义工具"
        ),
        OfficialPluginEntry(
            id = "google-cloud-developer",
            displayName = "Google Cloud Developer",
            category = "使用 Google 构建",
            description = "GCP 服务部署、权限与云原生开发技能"
        ),
        OfficialPluginEntry(
            id = "google-developer-knowledge",
            displayName = "Google Developer Knowledge",
            category = "使用 Google 构建",
            description = "Google 官方开发者知识库检索"
        ),
        OfficialPluginEntry(
            id = "data-agent-kit-plugin",
            displayName = "Data Agent Kit",
            category = "使用 Google 构建",
            description = "面向数据工程与数据库从业者的分析套件"
        ),
        OfficialPluginEntry(
            id = "google-home-developer",
            displayName = "Google Home Developer",
            category = "使用 Google 构建",
            description = "Google Home 智能家居接口与自动化开发"
        ),
        OfficialPluginEntry(
            id = "google-health-developer",
            displayName = "Google Health Developer",
            category = "使用 Google 构建",
            description = "健康与运动平台 API 开发指南"
        ),
        OfficialPluginEntry(
            id = "stitch",
            displayName = "Stitch",
            category = "使用 Google 构建",
            description = "界面原型与前端设计生成协作"
        ),

        // Google Workspace（含桌面端预编译二进制与独立 OAuth 授权）
        OfficialPluginEntry(
            id = "gmail",
            displayName = "Gmail",
            category = "Google Workspace",
            description = "搜索、阅读、起草与发送 Gmail 邮件",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
        ),
        OfficialPluginEntry(
            id = "gdrive",
            displayName = "Google Drive",
            category = "Google Workspace",
            description = "搜索、上传、下载与共享云端硬盘文件",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
        ),
        OfficialPluginEntry(
            id = "gdocs",
            displayName = "Google Docs",
            category = "Google Workspace",
            description = "读取、起草、编辑与导出 Google 文档",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
        ),
        OfficialPluginEntry(
            id = "gsheets",
            displayName = "Google Sheets",
            category = "Google Workspace",
            description = "读取、写入与格式化电子表格",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
        ),
        OfficialPluginEntry(
            id = "gslides",
            displayName = "Google Slides",
            category = "Google Workspace",
            description = "读取、创建与导出演示文稿",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
        ),
        OfficialPluginEntry(
            id = "gcalendar",
            displayName = "Google Calendar",
            category = "Google Workspace",
            description = "查看日程、创建/修改事件与管理忙闲",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
        ),

        // 科学 / 机器人 / 硬件
        OfficialPluginEntry(
            id = "scientific-literature",
            displayName = "Scientific Literature",
            category = "科学 / 机器人 / 硬件",
            description = "检索、综述学术论文、临床试验与预印本"
        ),
        OfficialPluginEntry(
            id = "science-overview",
            displayName = "Science Overview",
            category = "科学 / 机器人 / 硬件",
            description = "科学插件套件总览与路由指引"
        ),
        OfficialPluginEntry(
            id = "robotics-overview",
            displayName = "Robotics Overview",
            category = "科学 / 机器人 / 硬件",
            description = "机器人仿真、规划控制与硬件插件总览"
        ),
        OfficialPluginEntry(
            id = "cad",
            displayName = "CAD and Simulation",
            category = "科学 / 机器人 / 硬件",
            description = "参数化 3D CAD、PCB 与物理仿真建模",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "部分仿真与查看器依赖桌面环境"
        ),
        OfficialPluginEntry(
            id = "blender",
            displayName = "Blender",
            category = "科学 / 机器人 / 硬件",
            description = "Blender 建模、材质与渲染自动化",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "需要桌面端 Blender 与 MCP 服务"
        )
    )
}
