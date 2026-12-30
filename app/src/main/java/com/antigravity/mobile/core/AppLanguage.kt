package com.antigravity.mobile.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    ZH("zh"),
    EN("en");

    fun label(isEn: Boolean): String = when (this) {
        SYSTEM -> if (isEn) "System" else "跟随系统"
        ZH -> "简体中文"
        EN -> "English"
    }

    companion object {
        fun fromCode(raw: String?): AppLanguage = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "zh", "zh-cn", "zh-hans" -> ZH
            "en", "en-us", "en-gb" -> EN
            else -> SYSTEM
        }
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.SYSTEM }

object AppI18n {
    private val _languageFlow = MutableStateFlow(AppLanguage.SYSTEM)
    val languageFlow: StateFlow<AppLanguage> = _languageFlow.asStateFlow()

    @Volatile
    var currentLanguage: AppLanguage = AppLanguage.SYSTEM
        private set

    fun resolveIsEnglish(mode: AppLanguage = currentLanguage): Boolean = when (mode) {
        AppLanguage.ZH -> false
        AppLanguage.EN -> true
        AppLanguage.SYSTEM -> !Locale.getDefault().language.startsWith("zh", ignoreCase = true)
    }

    val isEnglish: Boolean
        get() = resolveIsEnglish(currentLanguage)

    fun apply(mode: AppLanguage) {
        currentLanguage = mode
        _languageFlow.value = mode
    }

    fun tr(zh: String, en: String): String = if (isEnglish) en else zh

    val DEFAULT_SLASH_COMMANDS: List<SlashCommand> = listOf(
        SlashCommand("plan", ""),
        SlashCommand("grill-me", ""),
        SlashCommand("goal", ""),
        SlashCommand("boost", ""),
        SlashCommand("schedule", ""),
        SlashCommand("teamwork", ""),
        SlashCommand("swarm", ""),
        SlashCommand("learn", ""),
        SlashCommand("browser", ""),
        SlashCommand("compact", ""),
        SlashCommand("clear", ""),
        SlashCommand("diff", ""),
        SlashCommand("usage", ""),
        SlashCommand("context", ""),
        SlashCommand("credits", ""),
        SlashCommand("model", "")
    )

    /**
     * Bilingual dictionary for built-in and official Antigravity CLI / skill slash commands.
     * Falls back to the server-provided description for custom/user-installed skills.
     */
    private val SLASH_COMMAND_DESCRIPTIONS: Map<String, Pair<String, String>> = mapOf(
        // App local & default commands
        "clear" to ("清空当前画面并开启新对话" to "Clear current chat and start a new conversation"),
        "compact" to ("压缩当前对话上下文，释放窗口空间" to "Compact conversation history to free up the context window"),
        "diff" to ("查看当前工作区未提交的文件变更" to "Show uncommitted file changes in the workspace"),
        "usage" to ("查看会话 Token 用量与账号额度" to "Show session token usage and account quota"),
        "context" to ("查看当前上下文窗口占用情况" to "Inspect current context window usage"),
        "credits" to ("查看或管理 AI Credits 余额" to "View or manage AI Credits balance"),
        "model" to ("查看当前模型与思考强度详情" to "Inspect current model and reasoning details"),

        // Core Antigravity CLI task-mode slash commands
        "plan" to ("规划模式：先分析并制定分步方案，确认后再执行" to "Plan mode: analyze and outline steps before executing"),
        "grill-me" to ("多轮问答澄清需求细节，对齐方案后再动手" to "Interview me with clarifying questions to align on a plan"),
        "goal" to ("目标模式：持续推进直到指定目标彻底完成" to "Goal mode: keep working until the specified goal is done"),
        "boost" to ("复杂任务多步编排，自动拆解并深度执行" to "Multi-step orchestration for complex tasks"),
        "schedule" to ("创建定时循环任务或一次性倒计时提醒" to "Run a task on a recurring schedule or one-time timer"),
        "teamwork" to ("多智能体协同分工完成大型任务" to "Coordinate multiple agents on a large task"),
        "swarm" to ("开启共享看板的多智能体并行协作" to "Run a parallel agent swarm on a shared board"),
        "learn" to ("复盘近期经验与纠正，沉淀为可复用技能或规则" to "Reflect on recent work to capture reusable skills or rules"),
        "browser" to ("调用浏览器执行网页访问、交互与自动化" to "Browse and interact with web pages using the browser agent"),
        "automation" to ("设计、创建或排查定时后台自动化任务" to "Design, create, or troubleshoot scheduled background automations."),
        "theme" to ("创建、自定义或调整界面配色主题插件" to "Create, customize, or package UI theme plugins."),
        "plugin" to ("管理、安装、启用或创建插件包" to "Manage, enable, disable, install, or create plugins."),
        "help" to ("查看可用命令与帮助信息" to "Show available commands and help."),
        "status" to ("查看当前会话与引擎运行状态" to "Show current session and engine status."),
        "mcp" to ("管理与查看已配置的 MCP 服务" to "Manage and inspect configured MCP servers."),
        "skills" to ("查看与管理已加载的技能" to "Inspect and manage loaded skills."),
        "agents" to ("查看可用的子智能体与自定义代理" to "List available subagents and custom agents."),
        "login" to ("登录 Google 账号" to "Sign in to your Google account."),
        "logout" to ("退出当前 Google 账号" to "Sign out of your Google account."),
        "settings" to ("打开 CLI 或应用设置" to "Open CLI or app settings."),
        "config" to ("查看或修改当前配置" to "View or update current configuration."),
        "version" to ("查看应用与 CLI 内核版本" to "Show app and CLI kernel versions."),
        "doctor" to ("诊断环境、依赖与连接问题" to "Diagnose environment, dependencies, and connectivity."),
        "init" to ("初始化项目级规则与配置" to "Initialize project-level rules and configuration."),
        "memory" to ("查看或管理持久化记忆" to "Inspect or manage persistent memory."),
        "export" to ("导出当前对话内容" to "Export the current conversation."),
        "undo" to ("撤销上一步操作" to "Undo the previous action."),
        "redo" to ("重做上一步撤销的操作" to "Redo the last undone action."),
        "sessions" to ("查看与切换历史会话" to "List and switch between saved sessions."),
        "resume" to ("恢复之前的会话" to "Resume a previous session."),
        "cost" to ("查看本次会话的 Token 与费用估算" to "Show token usage and estimated cost."),

        // Official built-in & plugin workflow slash commands
        "agy-customizations" to ("Antigravity 自定义体系完整指南（技能、规则、插件、Hooks 与 MCP）" to "Comprehensive guide and reference for the Antigravity Customization System (skills, rules, plugins, hooks, and MCP servers)."),
        "antigravity-guide" to ("Google Antigravity 官方功能、模型、套餐、配额与文档检索指南" to "Guide and live docs workflow for Google Antigravity features, models, plans, quotas, and docs."),
        "run-workflow" to ("编写并运行动态 Python 工作流以编排多智能体并发与流水线" to "Write and run dynamic Python workflows to orchestrate multi-agent fan-out and pipelines."),
        "migrate-workflows" to ("将旧版工作流自动迁移为新版 Skill" to "Migrate legacy workflows to modern skills automatically."),
        "migrate-agent-settings" to ("从 Claude Code / Codex / Cursor / Gemini CLI 导入配置与技能" to "Import MCP servers, skills, commands, and rules from other coding agents."),
        "stitch-plugin" to ("Google Stitch 入口：创建、打开、分享项目或路由至各设计工作流" to "Entry point for Google Stitch projects and design workflow routing."),
        "code-to-design" to ("将本地或在线网页应用导入 Stitch 画布作为可编辑界面" to "Import an existing web app or HTML pages into Stitch as editable screens."),
        "design-critique" to ("对 Stitch 设计稿进行 UX、视觉与无障碍评审并标注建议" to "Get a UX, visual, and accessibility review of Stitch screens with canvas comments."),
        "design-md" to ("从前端代码或网站提取并应用 DESIGN.md 设计规范" to "Extract, create, and apply a Stitch project's DESIGN.md design system."),
        "design-to-code" to ("将选定的 Stitch 设计稿还原为本地可运行前端代码" to "Build a chosen Stitch screen or flow into your local codebase."),
        "edit-design" to ("对已有 Stitch 设计稿做精准局部微调（间距、配色、排版等）" to "Make targeted tweaks to an existing Stitch screen without regenerating it."),
        "explore-designs" to ("在 Stitch 中生成多套界面方案、线框图与交互流程对比" to "Explore new screens, side-by-side layout variants, and user flows in Stitch."),
        "slide-decks" to ("在 Stitch 中制作 16:9 演示文稿、路演与汇报幻灯片" to "Design 16:9 visual presentations and pitch decks in Stitch."),
        "visual-boards" to ("在 Stitch 中搭建对比看板、情绪板、海报及文档/图片展板" to "Build comparison boards, moodboards, brand kits, and visual boards in Stitch.")
    )

    fun localizeSlashCommand(cmd: SlashCommand, isEn: Boolean = isEnglish): SlashCommand {
        val cleanName = cmd.name.trim().removePrefix("/")
        val key = cleanName.lowercase(Locale.ROOT)
        val pair = SLASH_COMMAND_DESCRIPTIONS[key]
        return if (pair != null) {
            cmd.copy(name = cleanName, description = if (isEn) pair.second else pair.first)
        } else if (cleanName != cmd.name) {
            cmd.copy(name = cleanName)
        } else {
            cmd
        }
    }

    fun localizeSlashCommands(list: List<SlashCommand>, isEn: Boolean = isEnglish): List<SlashCommand> =
        list.map { localizeSlashCommand(it, isEn) }

    fun mergeRawSlashCommands(serverCommands: List<SlashCommand>): List<SlashCommand> {
        val normalizedServer = serverCommands.mapNotNull { cmd ->
            val cleanName = cmd.name.trim().removePrefix("/")
            if (cleanName.isEmpty() || cleanName.equals("rewind", ignoreCase = true)) {
                null
            } else {
                cmd.copy(name = cleanName)
            }
        }
        return (normalizedServer + DEFAULT_SLASH_COMMANDS)
            .distinctBy { it.name.trim().lowercase(Locale.ROOT) }
    }

    fun mergeAndLocalizeSlashCommands(
        serverCommands: List<SlashCommand>,
        isEn: Boolean = isEnglish
    ): List<SlashCommand> = localizeSlashCommands(mergeRawSlashCommands(serverCommands), isEn)
}

@Composable
fun isAppEn(): Boolean = AppI18n.resolveIsEnglish(LocalAppLanguage.current)

@Composable
fun trUi(zh: String, en: String): String = if (isAppEn()) en else zh
