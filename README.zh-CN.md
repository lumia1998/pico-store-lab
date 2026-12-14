![PICO Store Lab 横幅](assets/brand/banner.svg)

# PICO Store Lab

[![CI](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-b13a22.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/lumia1998/pico-store-lab?include_prereleases&color=b13a22)](https://github.com/lumia1998/pico-store-lab/releases)

[English](README.md) · [VR 头显版下载（Latest Release）](https://github.com/lumia1998/pico-store-lab/releases/latest) · [PSP OS 6 空间版](apps/spatial/README.md) · [P4 系列轻量化版](apps/p4-series/README.md) · [原项目网页端（兜底下载）](https://pico.kanglives.top/)

基于上游 [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab) 扩展的第三方 PICO 应用商店工具集，现已提供**面向 PICO VR 头显的 2 个独立原生 2D 应用包（PSP 版与 P4 Series 版）**，支持**国区（CN）与国际区（Global）双账号同时登录**、一键切换商店目录、付费应用网页购买，以及**本地已装应用跨区更新检测与一键更新**。

- **PICO Space Pro（PICO OS 6）用户**：直接安装 `pico-store-psp-os6-v0.1.1.apk`（原生 SpatialUI 空间玻璃面板 + 悬停高光）。
- **PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5）用户**：直接安装 `pico-store-p4-series-os5-v0.1.1.apk`（**零毛玻璃**深邃暗夜横屏 UI，无额外实时模糊渲染开销）。
- 同时也保留网页端、桌面端（Windows / macOS / Linux）与 Python / TypeScript / Rust / Kotlin 多语言 SDK。

> **兜底提示**：如果遇到个别应用在头显客户端内**无法下载、无法安装、触发风控限制，或需要全球登录适配（Matrix 适配）**，请直接前往原项目官方网页端 **[https://pico.kanglives.top/](https://pico.kanglives.top/)** 下载 APK 后再通过头显文件管理器或 ADB 安装（详见原项目[安装指南](https://pico.kanglives.top/guides/install-global-apps/)与[客户端下载页](https://pico.kanglives.top/download/)）。

**[VRChat PICO 版](https://pico.kanglives.top/apps/vrchat/)** · **[YouTube VR PICO 版](https://pico.kanglives.top/apps/youtube-vr/)** · **[Virtual Desktop PICO 版](https://pico.kanglives.top/apps/virtual-desktop/)** · [浏览全部应用](https://pico.kanglives.top/)

![PICO Store Lab 中文首页与应用搜索](assets/screenshots/website-home-zh-CN.webp)

## 网页端

网站拆成独立的**首页**、**搜索**、**全部应用**、**收藏**和**应用详情**页面。选择的商店区域和设备会保留在网址里，切换设备时目录和下载兼容性会跟着刷新，不会丢掉当前页面。

- **首页**说明两个商店共用一台头显的方式，并随所选商店区域和设备切换推荐应用。
- **搜索**按应用名称检索当前商店，并可按分类、价格和排序筛选结果。
- **全部应用**按页加载所选设备对应的目录，每页可选 20、50、100 条或全部；分类、价格和排序由接口处理，接近页尾时预加载下一页，点击表头也能排序。
- **收藏**把应用及其区域、设备保存在当前浏览器；列表同时显示区域、版本、价格，并可切换列表、网格和紧凑视图。
- **应用详情**展示当前区域和设备对应的版本、发行商、支持头显、截图与下载面板。只在其他头显上架的应用仍可从搜索结果进入详情。

中国商店首页固定推荐 JigSpace 与 WPS Office；中间一张在 PICO Space Pro 上显示 **PICO TV**，其他机型显示 **PICO 视频**。

![带分类、价格和排序菜单的搜索页](assets/screenshots/website-search-filters-zh-CN.webp)

![全部应用页，支持分类、价格和排序筛选](assets/screenshots/website-all-apps-filters-zh-CN.webp)

![收藏页，支持区域筛选与列表、网格、紧凑视图](assets/screenshots/website-favorites-zh-CN.webp)

<a id="player-guide"></a>
## 下载与安装

你需要一个 **PICO 全球账号**。还没有账号？[前往 PICO 官网](https://sso-global.picoxr.com/)，选择 **Sign Up** 注册，完成后回到这里登录。

注册、下载、安装的完整步骤和常见问题，都在[安装指南](https://pico.kanglives.top/guides/install-global-apps/)中。需要 PICO 账号的应用可按[全球登录适配指南](https://pico.kanglives.top/guides/international-sign-in/)操作；想了解内部流程，可以读[技术原理](https://pico.kanglives.top/guides/how-adaptation-works/)。

不同账号地区可获取的应用可能不同。付费应用请先在 PICO 商店购买，再下载。

### 1. 在网页下载

1. 打开 [VRChat](https://pico.kanglives.top/apps/vrchat/) 或 [YouTube VR](https://pico.kanglives.top/apps/youtube-vr/) 页面，也可以[搜索其他应用](https://pico.kanglives.top/)。
2. 在**网页下载**区域填写 PICO 账号邮箱，点击**发送验证码**，输入收到的邮件验证码后点击**登录**。
3. 尚未领取的免费应用，先点击**领取免费应用**。
4. 点击**下载 APK**。下载完成后，使用头显的 APK 安装器或 ADB 安装。

如果没收到邮件，请查看垃圾邮件，并确认填写的是 PICO 全球账号的注册邮箱。

**中国商店。** 网页下载面板提供**全球 / 中国**切换。选择**中国**后会搜索中国商店（`appstore-cn.picoxr.com`），并使用中国手机号登录：填写手机号（国家码默认 86），点击**发送验证码**，输入短信验证码后点击**登录**。搜索与查看应用详情无需登录；下载则需要登录中国账号。全球（邮箱）与中国（手机号）会话分别保存，可以同时登录，下载时各自使用对应区域的授权。短信验证码经由 PICO Matrix 服务发送，可能触发限流；若发送失败，请等待后再试，不要重复频繁请求。还没有中国账号？请先在 [PICO 官方通行证页面](https://sso.picoxr.com/passport)注册。

![网页下载面板，展示应用版本、文件大小与下载按钮](assets/screenshots/web-download-zh-CN.webp)

### 2. 在 PICO VR 头显上直接安装使用（推荐，提供两个独立版本）

无需电脑与转区，直接在头显内完成双区浏览、双账号在线、下载安装、网页购软和本地应用更新检测。请根据头显型号选择对应的独立安装包（从 [Latest Release](https://github.com/lumia1998/pico-store-lab/releases/latest) 下载）：

| 版本 | 适用头显 / 系统 | 包名 | 界面与渲染特点 | 下载链接 |
| --- | --- | --- | --- | --- |
| **PSP 版**（[源码](apps/spatial/README.md)） | PICO Space Pro（PICO OS 6 / Android 15+，`minSdk 35`） | `dev.nkanf.picostore.spatial` | PICO Spatial SDK `6.3.4` + 纯 SpatialUI 空间玻璃面板与悬停高光 | [pico-store-psp-os6-v0.1.1.apk](https://github.com/lumia1998/pico-store-lab/releases/latest/download/pico-store-psp-os6-v0.1.1.apk) |
| **P4 Series 版**（[源码](apps/p4-series/README.md)） | PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5 / Android 10+，`minSdk 29`） | `dev.nkanf.picostore.p4` | **零毛玻璃**深邃暗夜横屏 UI，无实时模糊 GPU 开销 | [pico-store-p4-series-os5-v0.1.1.apk](https://github.com/lumia1998/pico-store-lab/releases/latest/download/pico-store-p4-series-os5-v0.1.1.apk) |

**主要能力：**

- **双区同时登录与一键切换**：国区与国际区会话使用 AndroidKeyStore（AES-256-GCM）独立加密存储，可同时保持双区在线，顶部随时切换**中国区 / 国际区**商店与目标设备型号。
- **原生验证码登录 + 官方网页 SSO 兜底**：国际区支持原生邮箱验证码登录；国区支持原生短信验证码登录，若遇到国区设备风控（错误码 7 / 16），可直接点击一键打开内置官方网页 SSO 登录并自动回填会话。
- **付费应用网页购买**：付费未购应用点击后会拉起内置官方网页商店（自动同步对应区域已登录 Cookie），并提供「仅用系统浏览器打开」规避国区原生商店 App-Link 劫持；付款返回后自动刷新入库状态。
- **本地应用更新中心**：扫描本机已安装的第三方应用，跨国区与国际区比对商店最新版本，发现新版本后一键下载更新。
- **全球区镜像搜索补全**：全球区默认开启镜像搜索补全（可在发现页一键开关），大陆直连无需代理也能搜出完整海外应用（例如「疯狂过山车 VR」等），且搜索与目录自动携带已登录账号鉴权。
- **客户端内置自更新（大陆加速优先）**：启动时静默检测并在「更新」页提供一键检测与升级；检测优先走 `jsDelivr` 多 CDN + `gh-proxy` / `ghfast`（回退 GitHub Raw / API），下载自动轮询多个大陆 GitHub 镜像与直连，并强制执行 **SHA-256 + APK 结构双重校验**。
- **APK 下载完整性加固**：强制 `Accept-Encoding: identity`、检测 HTTP `Content-Length` 截断并自动重试、校验真实 `ZipFile` 与 `AndroidManifest.xml` 完整性（容错处理 PICO CDN 滞后元数据），并移除安装会话对元数据包名的硬绑定，修复旧版客户端“下载的文件不完整或已损坏”的问题。

**安装与完整使用步骤：**

1. **安装对应机型 APK**（头显文件管理器直接点击安装，或电脑连接 ADB 安装）：

   ```sh
   adb devices                                      # 在头显中同意 USB 调试授权
   # PICO Space Pro (PICO OS 6)
   adb install -r pico-store-psp-os6-v0.1.1.apk
   # PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5)
   adb install -r pico-store-p4-series-os5-v0.1.1.apk
   ```

2. **启动应用**：在头显应用库的**未知来源**中找到并打开对应应用。
3. **双区同时登录**：
   - 点击底部/左侧导航的 **双区账号**。
   - **国际区账号**：输入 PICO 国际区邮箱 → 点击 **发送验证码** → 填入邮件验证码并登录（也支持官方网页 SSO）。
   - **中国区账号**：输入手机号与短信验证码登录；若遇到国区设备风控（错误码 7 / 16），直接点击 **官方网页 SSO 一键登录**，在内置官方页面完成短信/滑块验证后会自动捕获会话并返回。
   - 两个区域会话相互独立，可同时保持登录，互不影响。
4. **切区、切机型、搜索与收藏**：
   - 顶部一键切换 **中国区 / 国际区** 商店，并可切换目标头显档案（`PICO Space Pro` / `PICO 4 Ultra` / `PICO 4 Pro` / `PICO 4` / `Neo3`）。
   - 支持按关键字搜索及 **全部 / 免费 / 付费** 价格筛选，跨区收藏的应用统一保存在 **收藏** 页。
5. **下载安装与付费购买**：
   - **免费 / 已购应用**：进入详情页点击 **获取并安装**（首次安装会引导授予“允许安装未知应用”权限），自动完成下载、压缩包完整性校验并调起系统安装器。
   - **付费未购应用**：点击 **前往网页商店购买**，应用会打开内置官方网页商店并同步已登录 Cookie（也可点右上角 **在系统浏览器中打开**，避免未装国际区商店或被国区原生商店拦截）；付款完成后返回详情页会自动刷新已购状态，随后即可点击下载安装。
6. **本地应用更新检测**：
   - 切换到 **更新** 页点击 **扫描更新**，自动扫描头显内已安装的第三方应用，同时查询国区与国际区商店比对版本号，发现新版后一键更新，或直接点击 **启动**。

> **无法下载 / 无法安装时的兜底方案**：
> 若个别应用因账号风控、地区限制、系统兼容或需要全球登录适配（Matrix 适配）导致头显客户端内无法下载或安装失败，请直接访问原项目网页端 **[https://pico.kanglives.top/](https://pico.kanglives.top/)** 下载 APK 到电脑/头显后再手动安装（也可参考原项目[安装指南](https://pico.kanglives.top/guides/install-global-apps/)）。

#### UI 界面预览：PSP 版（PICO Space Pro / PICO OS 6 空间玻璃版）

| 国区发现页（空间玻璃面板） | 价格筛选（仅免费） | 应用详情页（评分/机型/购买与安装） |
| --- | --- | --- |
| ![PSP 国区发现页](assets/screenshots/vr/01_cn_discover.webp) | ![PSP 免费筛选](assets/screenshots/vr/02_cn_free_filter.webp) | ![PSP 应用详情页](assets/screenshots/vr/03_app_detail.webp) |

| 未登录快捷登录弹窗 | 国际区发现页（一键切区） | 跨区收藏页 |
| --- | --- | --- |
| ![PSP 快捷登录弹窗](assets/screenshots/vr/04_quick_login_dialog.webp) | ![PSP 国际区发现页](assets/screenshots/vr/05_global_discover.webp) | ![PSP 收藏页](assets/screenshots/vr/06_favorites.webp) |

| 本地应用跨区更新中心 | 国区 + 国际区双账号中心 | 国区内置官方网页 SSO 登录 |
| --- | --- | --- |
| ![PSP 更新中心](assets/screenshots/vr/07_updates_center.webp) | ![PSP 双区账号中心](assets/screenshots/vr/08_dual_accounts.webp) | ![PSP 国区官方网页 SSO](assets/screenshots/vr/09_cn_official_web_sso.webp) |

#### UI 界面预览：P4 Series 版（PICO 4 / 4 Pro / 4 Ultra / Neo3 零毛玻璃轻量化版）

| 国区发现页（零毛玻璃暗夜横屏） | 国际区发现页（一键切区） |
| --- | --- |
| ![P4 国区发现页](assets/screenshots/vr/10_p4_cn_discover.webp) | ![P4 国际区发现页](assets/screenshots/vr/11_p4_global_discover.webp) |

| 国区 + 国际区双账号中心 | 本地应用跨区更新中心 |
| --- | --- |
| ![P4 双区账号中心](assets/screenshots/vr/12_p4_dual_accounts.webp) | ![P4 更新中心](assets/screenshots/vr/13_p4_updates_center.webp) |

### 3. Windows、macOS 与 Linux 桌面客户端

下载对应系统的安装包，打开 **PICO Store Lab**，即可在窗口中搜索应用、登录账号并下载。

| 系统 | x64 / Intel | ARM64 / Apple 芯片 |
| --- | --- | --- |
| Windows | [Windows x64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-windows-x64.exe) | [Windows ARM64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-windows-arm64.exe) |
| macOS | [macOS x64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-macos-x64.dmg) | [macOS ARM64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-macos-arm64.dmg) |
| Linux | [Linux x64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-linux-x64.AppImage) | [Linux ARM64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-linux-arm64.AppImage) |

- **Windows**：运行安装程序，从开始菜单打开应用。
- **macOS**：打开 DMG，将应用拖入 Applications。
- **Linux**：在文件属性中允许 AppImage 作为程序执行，然后双击打开。

在应用中选择一款应用，使用 PICO 全球账号登录，点击**下载 APK**并选择保存位置。下载完成后，使用头显的 APK 安装器或 ADB 安装。

桌面窗口和 Android 的账号菜单中均可点击**检查更新**，获取新版本。

### 4. Python 命令行

需要 Python 3.11 或更高版本。先创建并激活虚拟环境，再安装 CLI：

```sh
python3 -m venv .venv
. .venv/bin/activate                       # Windows PowerShell 改用：.venv\Scripts\Activate.ps1
python -m pip install pico-store-lab
```

以下命令都在已激活的虚拟环境中运行。

**用全球账号登录。** 先向邮箱发送一次性验证码，再用收到的验证码换取登录会话：

```sh
pico-store-py send-code --email you@example.com
pico-store-py login --email you@example.com
```

**搜索与查看应用。** 搜索应用并查看某个应用的详情；若想单独只查免费应用、或只查需要付费的应用，可分别加 `--price free`（仅显示免费）或 `--price paid`（仅显示付费），全球、中国均适用：

```sh
pico-store-py search 'YouTube VR'
pico-store-py search VRChat --price free
pico-store-py status --item-id 7270207384512020485 --package com.google.android.apps.youtube.vr.pico
```

**下载并安装。** 输出文件名必须尚不存在；下载后用头显安装器或 ADB 安装。需要清除已保存的会话时使用 `logout`：

```sh
pico-store-py download --item-id 7270207384512020485 --package com.google.android.apps.youtube.vr.pico --output ./selected-app.apk
adb install -r ./selected-app.apk
pico-store-py logout
```

完整选项见 `pico-store-py --help`，SDK 用法见 [Python 指南](packages/python/README.md)。

如需中文界面，可加 `--locale zh-CN`，它会把帮助（含各子命令的 `--help`）、隐藏的验证码提示、参数校验报错和结果消息翻译为简体中文，例如 `pico-store-py --locale zh-CN --region cn search AeriPane`。该选项只改变界面语言，不会切换商店区域。

如需缩小搜索范围，可加 `--price free` 或 `--price paid`，例如 `pico-store-py --region cn search 视频 --price free`。筛选作用于当前搜索页。

Python 命令行也支持中国商店。搜索和查看详情在 `--region cn` 下无需登录即可使用： 中国和全球会话分别保存；不加 `--region` 时仍使用全球商店。

```sh
pico-store-py --region cn search AeriPane
pico-store-py --region cn download --item-id 7680447105202274345 --package com.aeripane.pico --output ./AeriPane.apk
```

中国账号推荐使用弹窗登录命令 `login-window`（别名 `login-gui`）。它会打开 PICO 官方登录窗口，让官方页面自行完成设备指纹与验证（必要时包括滑块），登录成功后自动关闭窗口，校验会话并按区域保存：

```sh
pico-store-py --region cn login-window
```

在官方窗口里用手机号和短信验证码完成登录即可。还没有中国账号？先到 [PICO 官网注册](https://sso.picoxr.com/passport/)。本机需要安装基于 Chromium 的浏览器：优先识别 Microsoft Edge 和 Google Chrome，也支持 Brave、Vivaldi、Opera、Arc、Thorium 等其他 Chromium 内核浏览器作为后备。窗口使用独立的临时浏览器配置，不会读取或改动你日常浏览器的资料；在登录前关闭窗口即取消本次登录。

> 命令行直连短信流程（`pico-store-py --region cn send-code --mobile ...` 后再 `login --mobile ...`）直接请求账号接口，可能被 PICO 设备风控拒绝（例如 error 7），因为命令行客户端无法运行官方的设备注册与风控 SDK（官方 App 和官方网页会运行）。该流程保留以兼容旧用法，但推荐改用 `login-window`。

中国和全球分别登录；不加 `--region` 时仍使用全球商店。更多用法见 [Python 指南](packages/python/README.md)。

## 开发者文档

项目提供四种语言的 SDK，支持应用搜索、详情查询、邮箱登录和下载。使用示例和配置方法见各 SDK 的 README。

| 组件 | 用途 | 安装 |
| --- | --- | --- |
| [TypeScript SDK](packages/ts/README.md) | Node.js 客户端，也是网站使用的 SDK | `npm install @nkanf-dev/pico-store-sdk` |
| [Python SDK](packages/python/README.md) | Python 客户端与命令行工具 | `pip install pico-store-lab` |
| [Rust SDK](packages/rust/README.md) | 桌面应用使用的 Rust 客户端 | `cargo add pico-store-lab` |
| [Kotlin SDK](packages/kotlin/README.md) | Android 应用使用的 Kotlin 客户端 | — |
| [网站](apps/website) | 中英文应用目录与网页下载 | — |
| [桌面客户端](apps/desktop-rs) | GPUI 原生桌面应用 | `cargo install pico-store-desktop --locked` |
| [PSP 空间版 VR 客户端](apps/spatial/README.md) | 面向 PICO Space Pro（PICO OS 6）的纯 SpatialUI 双区商店应用 | [Release APK](https://github.com/lumia1998/pico-store-lab/releases/latest) |
| [P4 系列轻量化 VR 客户端](apps/p4-series/README.md) | 面向 PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5）的零毛玻璃双区商店应用 | [Release APK](https://github.com/lumia1998/pico-store-lab/releases/latest) |
| [Android 客户端（旧版保留）](apps/android) | 上游原有 Android 手机/头显通用客户端 | — |

### 本地开发

克隆仓库后，运行你需要开发的组件：

```sh
git clone https://github.com/lumia1998/pico-store-lab.git
cd pico-store-lab

# PSP 空间版 VR 客户端（PICO OS 6）：JDK 21、Android SDK 35、PICO Spatial SDK 6.3.4
cd apps/spatial
./gradlew testDebugUnitTest assembleDebug

# P4 Series 轻量化 VR 客户端（PICO OS 5）：JDK 21、Android SDK 35（minSdk 29）
cd apps/p4-series
./gradlew testDebugUnitTest assembleDebug

# TypeScript SDK 与网站：Node.js 25+
npm ci
npm run build:ts
node apps/website/src/dev.js                 # http://127.0.0.1:8787

# Python SDK：Python 3.11+
python3 -m pip install -e packages/python
pico-store-py --help

# Rust SDK 与桌面客户端：Rust stable
cargo run -p pico-store-desktop

# Kotlin SDK 与原 Android 客户端：Java 17、Android SDK 37
cd apps/android
./gradlew assembleDebug
```

VR 两个版本的构建产物分别位于 `apps/spatial/app/build/outputs/apk/debug/app-debug.apk` 与 `apps/p4-series/app/build/outputs/apk/debug/app-debug.apk`。

开发与测试方法见[参与贡献](CONTRIBUTING.zh-CN.md)，部署和发布方法见[发布流程](RELEASING.zh-CN.md)，安全问题请按[安全报告](SECURITY.md)中的方式反馈。

## 许可证

[MIT](LICENSE)。PICO Store Lab 是独立社区项目，与 PICO 无隶属关系。
