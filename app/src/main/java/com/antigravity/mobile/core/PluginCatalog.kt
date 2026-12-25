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
    val note: String = "",
    val categoryEn: String = category,
    val descriptionEn: String = description,
    val noteEn: String = note
) {
    val installTarget: String
        get() = "$id@antigravity-plugins-official"

    fun categoryLabel(isEn: Boolean): String = if (isEn) categoryEn else category
    fun descriptionLabel(isEn: Boolean): String = if (isEn) descriptionEn else description
    fun noteLabel(isEn: Boolean): String = if (isEn) noteEn else note
}

/**
 * Curated catalog of real plugin IDs verified from agy-bin v1.6.4 (antigravity-plugins-official).
 */
object OfficialPluginCatalog {
    private const val CAT_GOOGLE = "使用 Google 构建"
    private const val CAT_GOOGLE_EN = "Build with Google"
    private const val CAT_WORKSPACE = "Google Workspace"
    private const val CAT_SCI = "科学 / 机器人 / 硬件"
    private const val CAT_SCI_EN = "Science / Robotics / Hardware"
    private const val NOTE_OAUTH = "含桌面二进制与 OAuth 授权，手机 CLI 暂无原生授权流"
    private const val NOTE_OAUTH_EN = "Includes desktop binaries & OAuth; mobile CLI lacks native auth flow"

    val entries: List<OfficialPluginEntry> = listOf(
        OfficialPluginEntry(
            id = "gemini-api",
            displayName = "Gemini API",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "Gemini 模型、多模态、语音、视频生成与 RAG 开发技能与官方文档 MCP",
            descriptionEn = "Gemini models, multimodal, voice, video gen, RAG skills & official docs MCP"
        ),
        OfficialPluginEntry(
            id = "android-cli-plugin",
            displayName = "Android CLI",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "Android 开发、项目创建、AVD/设备调试与 Compose 预览规范",
            descriptionEn = "Android development, project setup, AVD/device debugging & Compose previews"
        ),
        OfficialPluginEntry(
            id = "chrome-devtools-plugin",
            displayName = "Chrome DevTools",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "网页调试、性能/LCP、无障碍与 Cookie 排查技能",
            descriptionEn = "Web debugging, LCP/performance, accessibility & cookie inspection skills"
        ),
        OfficialPluginEntry(
            id = "modern-web-guidance-plugin",
            displayName = "Modern Web Guidance",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "现代 HTML/CSS/Web API 与 Chrome 扩展开发最佳实践",
            descriptionEn = "Modern HTML/CSS/Web API & Chrome Extension best practices"
        ),
        OfficialPluginEntry(
            id = "firebase",
            displayName = "Firebase",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "Firebase 后端、AI、数据库与运维基础设施指南",
            descriptionEn = "Firebase backend, AI, database & infrastructure guidance"
        ),
        OfficialPluginEntry(
            id = "flutter",
            displayName = "Flutter",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "Flutter 跨平台界面、状态管理与工程规范",
            descriptionEn = "Flutter cross-platform UI, state management & engineering guide"
        ),
        OfficialPluginEntry(
            id = "google-antigravity-sdk",
            displayName = "Google Antigravity SDK",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "使用官方 Python SDK 编排 Agent 与自定义工具",
            descriptionEn = "Build and orchestrate agents & custom tools with the Python SDK"
        ),
        OfficialPluginEntry(
            id = "google-cloud-developer",
            displayName = "Google Cloud Developer",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "GCP 服务部署、权限与云原生开发技能",
            descriptionEn = "GCP deployment, IAM & cloud-native development skills"
        ),
        OfficialPluginEntry(
            id = "google-developer-knowledge",
            displayName = "Google Developer Knowledge",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "Google 官方开发者知识库检索",
            descriptionEn = "Search official Google Developer documentation and guides"
        ),
        OfficialPluginEntry(
            id = "data-agent-kit-plugin",
            displayName = "Data Agent Kit",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "面向数据工程与数据库从业者的分析套件",
            descriptionEn = "Analytics toolkit for data engineers and database practitioners"
        ),
        OfficialPluginEntry(
            id = "google-home-developer",
            displayName = "Google Home Developer",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "Google Home 智能家居接口与自动化开发",
            descriptionEn = "Google Home smart device APIs and automation development"
        ),
        OfficialPluginEntry(
            id = "google-health-developer",
            displayName = "Google Health Developer",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "健康与运动平台 API 开发指南",
            descriptionEn = "Health and fitness platform API development guide"
        ),
        OfficialPluginEntry(
            id = "stitch",
            displayName = "Stitch",
            category = CAT_GOOGLE,
            categoryEn = CAT_GOOGLE_EN,
            description = "界面原型与前端设计生成协作",
            descriptionEn = "UI prototyping and generative frontend design collaboration"
        ),
        OfficialPluginEntry(
            id = "gmail",
            displayName = "Gmail",
            category = CAT_WORKSPACE,
            description = "搜索、阅读、起草与发送 Gmail 邮件",
            descriptionEn = "Search, read, draft, and send emails in Gmail",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = NOTE_OAUTH,
            noteEn = NOTE_OAUTH_EN
        ),
        OfficialPluginEntry(
            id = "gdrive",
            displayName = "Google Drive",
            category = CAT_WORKSPACE,
            description = "搜索、上传、下载与共享云端硬盘文件",
            descriptionEn = "Search, upload, download, and share Google Drive files",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = NOTE_OAUTH,
            noteEn = NOTE_OAUTH_EN
        ),
        OfficialPluginEntry(
            id = "gdocs",
            displayName = "Google Docs",
            category = CAT_WORKSPACE,
            description = "读取、起草、编辑与导出 Google 文档",
            descriptionEn = "Read, draft, edit, and export Google Docs",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = NOTE_OAUTH,
            noteEn = NOTE_OAUTH_EN
        ),
        OfficialPluginEntry(
            id = "gsheets",
            displayName = "Google Sheets",
            category = CAT_WORKSPACE,
            description = "读取、写入与格式化电子表格",
            descriptionEn = "Read, write, format, and manage Google Sheets",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = NOTE_OAUTH,
            noteEn = NOTE_OAUTH_EN
        ),
        OfficialPluginEntry(
            id = "gslides",
            displayName = "Google Slides",
            category = CAT_WORKSPACE,
            description = "读取、创建与导出演示文稿",
            descriptionEn = "Read, create, and export Google Slides decks",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = NOTE_OAUTH,
            noteEn = NOTE_OAUTH_EN
        ),
        OfficialPluginEntry(
            id = "gcalendar",
            displayName = "Google Calendar",
            category = CAT_WORKSPACE,
            description = "查看日程、创建/修改事件与管理忙闲",
            descriptionEn = "Check schedules, manage events, and check availability",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = NOTE_OAUTH,
            noteEn = NOTE_OAUTH_EN
        ),
        OfficialPluginEntry(
            id = "scientific-literature",
            displayName = "Scientific Literature",
            category = CAT_SCI,
            categoryEn = CAT_SCI_EN,
            description = "检索、综述学术论文、临床试验与预印本",
            descriptionEn = "Search and synthesize papers, clinical trials, and preprints"
        ),
        OfficialPluginEntry(
            id = "science-overview",
            displayName = "Science Overview",
            category = CAT_SCI,
            categoryEn = CAT_SCI_EN,
            description = "科学插件套件总览与路由指引",
            descriptionEn = "Overview and routing guide for the Science plugin suite"
        ),
        OfficialPluginEntry(
            id = "robotics-overview",
            displayName = "Robotics Overview",
            category = CAT_SCI,
            categoryEn = CAT_SCI_EN,
            description = "机器人仿真、规划控制与硬件插件总览",
            descriptionEn = "Overview of robotics simulation, planning, and hardware plugins"
        ),
        OfficialPluginEntry(
            id = "cad",
            displayName = "CAD and Simulation",
            category = CAT_SCI,
            categoryEn = CAT_SCI_EN,
            description = "参数化 3D CAD、PCB 与物理仿真建模",
            descriptionEn = "Parametric 3D CAD, PCB design, and physics simulation",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "部分仿真与查看器依赖桌面环境",
            noteEn = "Some viewers and simulations require a desktop environment"
        ),
        OfficialPluginEntry(
            id = "blender",
            displayName = "Blender",
            category = CAT_SCI,
            categoryEn = CAT_SCI_EN,
            description = "Blender 建模、材质与渲染自动化",
            descriptionEn = "Automate Blender modeling, materials, and rendering",
            compat = PluginCompat.NEEDS_DESKTOP_OR_OAUTH,
            note = "需要桌面端 Blender 与 MCP 服务",
            noteEn = "Requires desktop Blender and its MCP server"
        )
    )
}
