# Antigravity Android

[![License: MITNC-1.1](https://img.shields.io/badge/License-MITNC--1.1-red.svg)](LICENSE)

Antigravity CLI 的原生 Android 客户端（Jetpack Compose，ARM64）。

## 界面预览

| 主界面 | 侧边栏与额度 | 桌面悬浮窗 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home.jpg" width="240" alt="主界面" /> | <img src="docs/screenshots/drawer.png" width="240" alt="侧边栏与额度" /> | <img src="docs/screenshots/overlay.jpg" width="240" alt="桌面悬浮窗" /> |

## 主要功能

- **双模式本地引擎**：在手机本地通过 ACP 协议运行 Antigravity CLI，支持普通模式与 Root 模式切换，可随时重连、停启及查看日志。
- **对话与工具链交互**：支持 Markdown 排版渲染、思维链与工具执行时间线（分类摘要与分段计时）、图片/视频全屏预览、文本及大文件附件（2 MB 内联 / 200 MB 分流）、`/` 斜杠命令补全，以及按工作区分组的多会话管理（置顶、重命名、删除、附加目录）。
- **模型与权限控制**：顶部弹窗可切换模型与推理强度（动态粒子滑块），输入栏支持快速切换审批策略（Turbo / 默认询问 / 自动改文件 / 仅规划）。
- **内核热更新与用量统计**：内置 SHA-512 校验的 CLI 内核热更新与更新日志摘要，支持上下文占用统计、缓存命中率、`/compact` 压缩及实时账号额度查询。
- **手机操控与悬浮任务窗**：结合无障碍服务 / Root 工具与 `TYPE_ACCESSIBILITY_OVERLAY` 快捷浮窗（支持原生语音直发、图片/视频/文件选择、Root 穿透避让及焦点说明），方便在不切出当前应用的情况下查看进度与发指令。
- **自定义外观与设置中心**：支持深浅色、动态取色、自定义配色方案、可选 OpenGL ES 3.0 粒子背景及独立软光玻璃顶栏；提供 MCP、插件、Skills、全局规则、Hooks 与代理配置管理。

## 直接安装

1. 前往 [Releases](https://github.com/Rainpomelo/antigravity-android/releases) 下载对应版本的 `arm64-v8a` 安装包（`.apk`）。
2. 系统要求：Android 10+（API 29+），ARM64 架构设备。

## 从源码编译

### 环境要求

- JDK 17
- Android SDK（`compileSdk 36`，`targetSdk 35`，`minSdk 29`）
- Gradle 8.14.5

### 准备依赖与签名

1. **CLI 内核文件**：由于 `app/src/main/jniLibs/arm64-v8a/libagy.so`（约 199 MB）超过 GitHub 单文件 100 MB 限制，仓库未包含该二进制文件。编译前可：
   - 将 Android ARM64 版 `agy` 可执行文件放入 `app/src/main/jniLibs/arm64-v8a/libagy.so` 后再打包；
   - 或直接编译安装后，通过设置中的「CLI 内核更新」从官方更新源拉取内核（仓库已附带 `librg.so`、`libbash.so`、`libjq.so`、`libbusybox.so`、`libphonectl.so`）。
2. **Release 签名（可选）**：复制 `keystore.properties.example` 为 `keystore.properties` 并填入你的签名信息；未配置时 `assembleRelease` 会自动回退为 debug 签名。

### 构建命令

```bash
gradle assembleRelease
```

输出产物位于 `app/build/outputs/apk/release/app-release.apk`。

## 网络说明

- **普通模式**：若开启了带分应用代理的 VPN（如 FlClash 等），请勿将本应用加入绕过/排除列表，否则普通模式子进程流量会直连超时。
- **HTTP 代理**：如保留分应用绕过，可在「设置 → 常规 → HTTP / HTTPS 代理」填入本地代理地址（例如 `http://127.0.0.1:7890`）后重连。

## 目录结构

- `app/src/main/java/com/antigravity/mobile/core/`：ACP 通信客户端、CLI 生命周期与热更新、无障碍/手机控制服务、配置持久化。
- `app/src/main/java/com/antigravity/mobile/ui/`：主对话界面、设置中心、主题、动画及粒子/玻璃组件。
- `app/src/main/jniLibs/arm64-v8a/`：随包携带的 ARM64 底层辅助工具二进制。

## 许可协议

- 本仓库客户端源码采用 [MIT + No Capture License (MITNC-1.1)](LICENSE)（Source-Available，非 OSI 开源）。
- `libagy.so`（Antigravity CLI）版权归其权利人（Google）所有，不随源码仓库分发，仅在使用时从官方源拉取。
- 随包辅助工具二进制（`librg.so`、`libbash.so`、`libjq.so`、`libbusybox.so`、`libphonectl.so`）适用各自原有的开源协议。
