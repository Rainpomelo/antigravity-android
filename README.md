# Antigravity Android

[![License: MITNC-1.1](https://img.shields.io/badge/License-MITNC--1.1-red.svg)](LICENSE)

Antigravity CLI 的原生 Android 客户端（Jetpack Compose，ARM64）。

## 界面预览

| 主界面 | 模型与推理强度 | 侧边栏与额度 | 设置中心 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home-v2.jpg" width="190" alt="主界面" /> | <img src="docs/screenshots/models.jpg" width="190" alt="模型与推理强度" /> | <img src="docs/screenshots/drawer-v2.png" width="190" alt="侧边栏与额度" /> | <img src="docs/screenshots/settings.jpg" width="190" alt="设置中心" /> |

## 主要功能

- **双模式本地引擎与启动体验**：在手机本地通过 ACP 协议运行 Antigravity CLI，支持普通 / Root 模式切换与后台静默保活（从最近任务划掉即彻底停止）；冷启动配有流光胶囊阶段提示与 Gemini 星标滚动擦字唤醒动画。
- **多会话并发与插话纠偏**：按工作区分组管理会话（置顶、重命名、删除、附加目录）；运行中切走或新建会话时原任务在后台保活，侧边栏和菜单角标提示「运行中 / 已回复」；支持运行中直接插话补充指令。
- **对话交互与执行追踪**：
  - Markdown 排版、思考链（可选运行时自动展开）、工具执行时间线（分类摘要与分段耗时持久化）、可折叠「请补充信息」卡片（问答记录写入步骤并跨重启保留）；
  - 并行子智能体紧凑分组卡片，支持逐层下钻查看嵌套对话及识别 `kill` / 出错状态；
  - 语音与发送智能切换按钮（空输入显示麦克风直发，打字后切换为发送，重启保留语音记录）。
- **富媒体与离线沙箱预览**：
  - 图片与视频全屏预览、原比例内联图片去重与存相册，2 MB 文本内联 / 大文件与短视频分流传输；
  - SVG（真实比例卡片、纯黑灯箱双指缩放）、HTML 与 Mermaid 离线沙箱预览（内联快照缓存，长列表流畅滑动，全屏无边框）；
  - 生图过程支持流光绘制、模糊揭示与多图滑动叠卡。
- **模型、编排器与插件生态**：支持切换普通模型与编排器（Orchestrator）、按模型记忆推理强度、动态星点强度滑块与快速审批预设；接入官方插件市场，支持管理 MCP、Skills、全局规则、Hooks 与代理。
- **版本更新、用量统计与双语**：应用版本支持应用内下载、校验并安装（`lite` 优先）；内核支持官方热更新、回退上一版本及中英文日志；提供生成速度 / 首字延迟会话均值统计与免重启中英双语切换。
- **手机操控与悬浮任务窗**：结合无障碍 / Root 操控接口（支持多步合批与穿透避让）及 `TYPE_ACCESSIBILITY_OVERLAY` 快捷浮窗（不抢焦点、原生语音直发、智能贴底跟随）。
- **自定义外观**：支持深浅色、动态取色、自定义配色、可选 OpenGL ES 3.0 粒子背景与软光玻璃顶栏。

## 直接安装

1. 前往 [Releases](https://github.com/Rainpomelo/antigravity-android/releases) 下载 `arm64-v8a` 安装包：
   - **`lite`（精简版，约 8.3 MB）**：日常升级推荐，复用已有 CLI 内核（首次安装打开后可在「版本」里下载内核）。
   - **`full`（全量版，约 70.4 MB）**：首次全新安装，内置完整 ARM64 内核（仅在大版本或内核升级时随发）。
2. 系统要求：Android 10+（API 29+），ARM64 架构设备。

## 从源码编译

### 环境要求

- JDK 17
- Android SDK（`compileSdk 36`，`targetSdk 35`，`minSdk 29`）
- Gradle 8.14.5

### 准备依赖与签名

1. **CLI 内核文件**：由于 `app/src/main/jniLibs/arm64-v8a/libagy.so` 超过 GitHub 单文件 100 MB 限制，仓库未包含该二进制文件。编译前可：
   - 编译 `lite` 包（无需放置 `libagy.so`），安装后在「版本」中拉取官方内核；
   - 或将 Android ARM64 版 `agy` 可执行文件放入 `app/src/main/jniLibs/arm64-v8a/libagy.so` 后再编 `full` 包（仓库已附带 `librg.so`、`libbash.so`、`libjq.so`、`libbusybox.so`、`libphonectl.so`）。
2. **Release 签名（可选）**：复制 `keystore.properties.example` 为 `keystore.properties` 并填入你的签名信息；未配置时自动回退为 debug 签名。

### 构建命令

```bash
gradle assembleLiteRelease   # 精简版（约 8.3 MB）
gradle assembleFullRelease   # 全量版（需先放入 libagy.so）
```

输出产物分别位于 `app/build/outputs/apk/lite/release/` 与 `app/build/outputs/apk/full/release/`。

## 网络说明

- **普通模式**：若开启了带分应用代理的 VPN（如 FlClash 等），请勿将本应用加入绕过/排除列表，否则普通模式子进程流量会直连超时。
- **HTTP 代理**：如保留分应用绕过，可在「设置 → 常规 → HTTP / HTTPS 代理」填入本地代理地址（例如 `http://127.0.0.1:7890`）后重连。

## 目录结构

- `app/src/main/java/com/antigravity/mobile/core/`：ACP 通信客户端、CLI 生命周期与热更新、插件市场、无障碍/手机控制服务、配置持久化与国际化。
- `app/src/main/java/com/antigravity/mobile/ui/`：主对话界面、设置中心、主题、动画、富媒体预览及粒子/玻璃组件。
- `app/src/main/jniLibs/arm64-v8a/`：随包携带的 ARM64 底层辅助工具二进制。

## 许可协议

- 本仓库客户端源码采用 [MIT + No Capture License (MITNC-1.1)](LICENSE)（Source-Available，非 OSI 开源）。
- `libagy.so`（Antigravity CLI）版权归其权利人（Google）所有，不随源码仓库分发，仅在使用时从官方源拉取。
- 随包辅助工具二进制（`librg.so`、`libbash.so`、`libjq.so`、`libbusybox.so`、`libphonectl.so`）适用各自原有的开源协议。
