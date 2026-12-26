<p align="center">
  <img src="manager/src/main/res/drawable-nodpi/ic_launcher.png" alt="MonetSU 应用图标" width="120" height="120">
</p>

<h1 align="center">MonetSU</h1>

<p align="center">简体中文 | <a href="README.en.md">English</a></p>

<p align="center">
  <strong>支持无线调试、电脑 ADB 和 Root 启动，提供应用授权、ADB 插件、应用冻结、超级外置工具、自动化接入和终端工具</strong>
</p>

<p align="center">
  <a href="https://github.com/monetcarlos2026/MonetSU"><img src="docs/badges/github.svg" alt="GitHub · monetcarlos2026/MonetSU"></a>
  <a href="LICENSE"><img src="docs/badges/license.svg" alt="License · Apache-2.0"></a>
  <a href="https://github.com/monetcarlos2026/MonetSU/releases"><img src="https://raw.githubusercontent.com/monetcarlos2026/MonetSU/badge-data/downloads.svg" alt="GitHub 累计发行附件下载次数"></a>
</p>

<p align="center">
  <a href="#兼容性"><img src="docs/badges/platform.svg" alt="Platform · Android"></a>
  <a href="#兼容性"><img src="docs/badges/android.svg" alt="最低支持 Android 12（API 31）"></a>
  <a href="#兼容性"><img src="docs/badges/api-level.svg" alt="Android API Level 31 及以上"></a>
  <a href="#兼容性"><img src="docs/badges/shizuku-api.svg" alt="兼容 Shizuku API 13.6"></a>
</p>

<p align="center">
  <a href="https://github.com/monetcarlos2026/MonetSU/releases"><img src="docs/badges/download-github.svg" alt="GitHub Releases"></a>
  <a href="https://gitee.com/monetcarlos/monetsu/releases"><img src="docs/badges/download-gitee.svg" alt="Gitee Releases"></a>
</p>

## 项目简介

MonetSU 是基于 [Shizuku](https://github.com/RikkaApps/Shizuku) 深度定制的 Android 授权管理器，以独立 GitHub 仓库维护完整源码。项目提供 MonetSU 授权接口、Shizuku API 13.6 兼容能力和面向开发者的特权 API。应用包名为 `com.monetcarlos.monetsu`。

通过无线调试、电脑 ADB 或已有的 Root 环境启动 MonetSU 服务后，获得用户授权的第三方应用可以通过服务调用其运行身份允许的系统 API，无需应用本身取得 Root 权限。MonetSU 支持 Android 12（API 31）及以上版本，推荐在 Android 17 或更新版本上体验。

## 核心特性与改进

### 应用授权与开发接口

- **逐应用授权**。根据请求选择「始终允许」「仅本次允许」或「拒绝」。授权页支持应用筛选、状态查看和多选撤销。授权诊断可查看最近连接和授权请求。
- **客户端接入**。应用可使用 MonetSU API 检查和申请权限、监听授权结果、绑定用户服务。服务启动后可向已声明兼容 Provider 的客户端交付 Binder，客户端获得对应授权后即可使用服务。
- **Shizuku 兼容插件**。提供可选安装的内置插件，适配依赖 Shizuku 包名的部分客户端。设置页可安装、卸载插件，并提示与原版 Shizuku 的安装冲突。
- **Dhizuku 兼容插件**。提供可选安装的内置插件，适配依赖 Dhizuku 接口的部分客户端，支持安装、卸载及安装冲突提示
- **身份验证**。可使用指纹、受支持的人脸或锁屏密码保护应用授权、服务控制等敏感操作，并可优先使用锁屏密码，不限制正常打开应用

### 服务启动、恢复与降权

- **多种启动方式**。支持电脑 ADB、无线调试、Root 和已授权本机 TCP 连接。无线调试支持自动发现端口、手动输入连接端口及确认系统配对码后自动启动
- **离线启动与无 Wi-Fi 激活**。通过已授权的无线调试成功启动后，可为本次开机准备离线启动，在断开 Wi-Fi 后停止并重新启动服务
- **ADB TCP 模式**。支持固定端口、随机端口及发现已授权本机端口，并提供可选的 Root 持久 TCP 设置。需要已有 ADB 授权，默认关闭；非 TLS 监听可能被局域网访问，请仅在可信网络使用
- **开机启动**。支持开机广播、Root、无线调试、离线预热以及系统仍保留的已授权 TCP 连接等模式，实际可用方式取决于设备系统和既有授权
- **掉线自动恢复与进程守护**。服务意外停止或卡死时有限重试，支持服务停止通知、常驻服务状态及恢复时刷新状态；尊重手动停止和系统限制
- **启动与保活设置**。提供启动时自动开启 USB 调试（需已授予相应权限）、电池优化豁免、厂商自启动引导及启动时保持屏幕常亮选项。支持识别多个主流品牌，并在厂商入口不可用时提供手动设置引导
- **华为兼容启动**。主要供仍支持 Android 应用及 ADB 的华为设备（非纯血鸿蒙）尝试使用，仅连接本应用已有授权的本机 ADB 服务，不绕过系统安全限制
- **Root 降权启动**。可开启「降权启动」，在使用已有的 Root 权限启动后，让服务以 Shell 身份运行。

### 应用管理与扩展工具

- **应用防火墙**。让你的设备管理更安全。
- **应用权限管理器**。让你能够自定义管理应用的单个/多个权限。
- **免 Root 冻结和恢复**。ADB 服务运行时，可按用户应用、系统应用和冻结状态筛选，单选或批量冻结、恢复应用。冻结前需要二次确认。
- **独立 ADB 激活**。可在 MonetSU 内按包名启动已适配应用的独立 ADB 服务，并在授权页查看状态或停止服务。
- **终端与系统日志**。内置 Shell 命令工具，支持导出 rish 和运行文件，并提供实时日志、启动诊断、日志搜索、来源与级别筛选、录制、快照、导出、分享及闪退日志
- **ADB 插件管理**。支持 ZIP 导入、查看代码和运行输出、启动、停止及卸载。提供安全、自定义、完全访问三种模块访问模式，可配置 Action 确认和已手动启动模块的短时后台继续运行，不提供 WebUI Shell 桥接或自动任务
- **Wi-Fi 热点共享**。检测设备的 Wi-Fi 与热点并发能力、Wi-Fi 连接及热点状态，并提供系统热点设置入口。实际网络共享由 Android 系统决定
- **超级工具**。首页可打开已安装的超级莫奈。
- **自动化 Intent**。支持通过 Tasker、MacroDroid 或 ADB 控制 MonetSU 服务
- **无障碍管理器**。支持搜索、查看服务状态，在系统允许且已获授权时通过 ADB 或 Root 启停无障碍服务，并提供已授权服务的监控及开机恢复选项
- **设备所有者管理**。提供设备所有者状态检查及解除引导，兼容 Dhizuku 特性插件

### 界面与项目结构

- **Liquid Glass 交互**。界面沿用超级莫奈的液态玻璃控件，重做启动引导和授权管理界面。支持 HDR 玻璃高光和 HDR 选项背景。HDR 效果需要 Android 14 或更新版本及支持 HDR 的屏幕。
- **个性化设置**。可自定义底栏显示的功能，选择浅色、深色或跟随系统，并可将 MonetSU 从最近任务中隐藏
- **设置搜索与统一交互**。支持根据设置名称和描述快速查找选项，统一搜索栏与列表按压反馈；弹窗标题和底部操作按钮固定，中间内容独立滚动
- **多语言适配**。提供 12 种界面语言，支持跟随系统或手动切换，适配阿拉伯语、维吾尔语等从右向左的界面布局
- **分模块维护**。管理端、服务端和客户端 API 分模块组织。项目以 Kotlin 和 Java 为主，另包含 C++、C、AIDL、CMake 和 Shell。启动流程包含连接重试、恢复策略和可查看的诊断记录。

## 使用说明

1. 安装后打开 MonetSU，选择一种启动方式。使用电脑时，在「电脑启动」里复制当前设备的命令，开启 USB 调试并在授权电脑上执行。安装路径可能随升级变化，每次升级后应重新复制。
2. 无线启动需先允许通知，在 Android 17 及以上版本还需要允许本地网络访问。在系统开发者选项中开启无线调试，选择使用配对码配对设备，在 MonetSU 通知中输入配对码。配对成功后可自动启动或回到首页点「启动」。

   开启「离线启动」后，通过无线调试成功启动一次即可为本次开机准备离线启动。停止服务并断开 Wi-Fi 后，可在首页点「离线启动」重新启动服务。手机重启或更新 MonetSU 后，原离线启动准备可能失效，需根据设备实际状态重新授权启动。已有授权的 TCP 连接可作为可选启动方式。
3. 在需要使用服务的应用中发起请求，核对应用名称和包名后再授权。授权将允许应用使用服务的 ADB 或 Root 权限。关闭授权会停止相关应用及其远程服务，请先保存工作。
4. 在「设置」中可调整开机启动模式、掉线自动恢复和进程守护。无线预热需已有配对并在首次解锁后连上 Wi-Fi；Root 和已授权 TCP 自启需相应权限或连接仍可用。掉线自动恢复和进程守护默认开启。手动停止会暂停本次开机期间的自动恢复，手动启动服务后可恢复。可通过电池优化豁免和厂商自启动引导管理后台限制。
5. 「超级工具」会打开已安装的超级莫奈。没有安装时会请求浏览器打开 [Gitee 发行页](https://gitee.com/monetcarlos/super-monet-catalog/releases)，由用户自行选择版本下载。
6. 「终端工具」将 rish 和 rish_monetsu.dex 写入选定的文件夹，不覆盖同名文件。
7. 「Wi-Fi 热点共享」可检查设备并发能力并打开系统热点设置。上游网络由 Android 选择，如需避免移动数据费用，请先关闭所有 SIM 卡的移动数据，Wi-Fi 断开后关闭热点。

## 日志

「系统日志」提供实时、录制和已保存三个页面，仅显示 MonetSU 应用、服务及启动和恢复诊断日志。支持关键词搜索、来源及信息／警告／错误级别筛选、刷新、保存快照、导出、分享和清除。日志保留期限可选择 1 天、3 天或 7 天；录制仅在页面可见时进行，最长 5 分钟或达到容量上限后停止。本机快照保存在应用私有目录。服务尚未连接时仍可查看已有日志。设置中的「实时运行日志」可关闭相关记录，「闪退日志」可查看、导出、分享或清除最近一次崩溃记录。

## 兼容性

MonetSU 保留 Shizuku 客户端所需的 Binder 接口、序列化类型、参数键与客户端 Provider 约定，并在此基础上提供独立的授权记录与管理工具。客户端清单中的原有权限名称用于识别客户端，访问服务仍需在 MonetSU 中获得授权。

超级莫奈 2.2.23 起，配合 MonetSU 27.0.2 或更新版本可同时连接 MonetSU 和 Shizuku，并分别申请授权。只提供 Shizuku 接口的其他客户端建议只运行一个服务。客户端可以继续显示原有的服务名称。强制检查上游签名或系统运行时权限的客户端仍可能受限。

首页状态卡显示 Android 版本、服务运行身份和兼容的 Shizuku API 版本。界面支持简体中文、繁體中文、བོད་སྐད།（藏语）、English、Türkçe、العربية、Bahasa Indonesia、Русский、日本語、한국어、ئۇيغۇرچە（维吾尔语）和 हिन्दी（印地语），也可跟随系统语言。

## 构建

使用 JDK 21、Android SDK 36 和 37、Build Tools 36.0.0、NDK 29.0.14206865 和 CMake 3.31.6。设置 ANDROID_HOME 或本地 sdk.dir 后在仓库根目录运行以下命令。

```sh
./gradlew :manager:assembleRelease
```

未签名 APK 位于 `manager/build/outputs/apk/release/`。用 Android SDK 的 apksigner 在本地签名。调试可单独运行 `./gradlew :manager:assembleDebug`。两种构建共享 rish 的生成路径，请分别构建。

要在发行包内附带 Shizuku 兼容插件，构建前通过环境变量提供 `MONETSU_SIGNING_STORE`、`MONETSU_SIGNING_PASSWORD` 和 `MONETSU_SIGNING_ALIAS`（默认 `monetcarlos`）。主程序与插件必须使用同一张签名证书。

## 来源与许可

MonetSU 由 MonetCarlos 维护，源码发布于 [MonetSU 官方 GitHub 仓库](https://github.com/monetcarlos2026/MonetSU)。再分发源码或 APK 时，请按适用许可证保留 [NOTICE](NOTICE) 中与所分发内容有关的署名和来源信息。

本项目独立修改自 [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku/tree/b844bc491f1790c72328e1a8e5b2349f8978f0ea)，并内含 [Shizuku-API](https://github.com/RikkaApps/Shizuku-API/tree/a27f6e4151ba7b39965ca47edb2bf0aeed7102e5) 的适配版本。界面控件来自超级莫奈 2.2.22，包含 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) 的改编代码。详见 [NOTICE](NOTICE)、[Apache 2.0](LICENSE) 和 [API 的 MIT 许可](api/LICENSE)。

### MonetSU 名称使用

依据 [Apache-2.0 第 6 条](LICENSE)，使用 MonetSU 项目名称作为第三方应用品牌须另行取得 MonetCarlos 的许可。

- 未经许可，第三方应用及衍生版本不得以 `MonetSU` 或 `MonetSU+`、`MonetSU Plus`、`MonetSU Pro` 等易混淆的变体命名，也不得将这些名称用作其包名、应用 ID 或自定义权限名称的组成部分。
- 可以合理引用 MonetSU 名称来注明源码来源、保留 [NOTICE](NOTICE) 署名或说明兼容性，例如「基于 MonetSU」或「兼容 MonetSU」。客户端可按公开接口约定引用 MonetSU 已定义的权限名称。

### 衍生版本与原作者署名

- Fork、修改版、合并版和重新打包的版本须保留原作者名 **MonetCarlos** 与 [MonetSU 原仓库地址](https://github.com/monetcarlos2026/MonetSU)。请在衍生项目的 README 与适用的分发署名中保留这两项，并随分发保留相关的 [NOTICE](NOTICE) 内容。衍生项目可另列自己的维护者和仓库。
- 衍生版的版本号第一段不得超过 MonetSU 官方仓库公布的上限。以 `46.26.1227` 为例，比较的是第一个点前的主版本号 `46`。当前上限为 **46**，`46.x.x` 符合本项规则，`47.x.x` 超过上限。构建时会校验 [版本检查](gradle/version-policy.gradle)。

提交到本仓库或使用 AI 工具合并、修改及打包时，请遵循 [AGENTS.md](AGENTS.md)。源码的许可条款见 [LICENSE](LICENSE) 和 [API 许可](api/LICENSE)。
