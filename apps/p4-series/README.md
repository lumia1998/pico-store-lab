# PICO Store VR — P4 Series Edition (`apps/p4-series`)

面向 **PICO 4 / PICO 4 Pro / PICO 4 Ultra / PICO Neo3（PICO OS 5 / Android 10+）** 的独立轻量化 2D VR 商店客户端。界面采用**零毛玻璃**深邃暗夜横屏设计，完全避免实时高斯模糊带来的 GPU/内存开销，在 P4 系列头显上更流畅省电。

## 规格参数

| 项目 | 说明 |
| --- | --- |
| 包名 | `dev.nkanf.picostore.p4` |
| 最低系统 | `minSdk 29`（PICO OS 5 / Android 10+），`targetSdk 34` |
| UI 风格 | 零毛玻璃 Midnight VR Dark 宽屏 2D 布局（`sensorLandscape` + 默认宽屏窗口） |
| 默认设备目录 | PICO 4 Ultra（`A9210`），可切换 PICO Space Pro / 4 Pro / 4 / Neo3 |

## 核心功能

与 PSP 空间版共享完整业务逻辑：

- **双区同时登录**：国区（CN）与国际区（Global）使用 AndroidKeyStore（AES-256-GCM）独立加密存储，可同时在线并一键切换商店。
- **原生登录 + 官方网页 SSO**：国际区支持原生邮箱验证码登录；国区支持原生短信验证码，若触发风控（错误码 7 / 16）可一键进入内置官方网页 SSO 自动回填会话。
- **付费应用网页购买**：内置带已登录 Cookie 的官方网页商店窗口，支持「仅用系统浏览器打开」兜底（避免被国区原生商店劫持），返回后自动刷新购买状态。
- **本地应用更新中心**：扫描本机已安装第三方应用，跨国区与国际区检测最新版本并一键更新。
- **APK 下载完整性加固**：强制 `Accept-Encoding: identity`、`Content-Length` 截断自动重试、`ZipFile` + `AndroidManifest.xml` 真完整性校验（兼容 PICO CDN 滞后元数据）、可用空间检查、原子落盘及兼容 Android 10–14 的 `PackageInstaller` 安装。

## 界面截图

| 国区发现页（零毛玻璃暗夜横屏） | 国际区发现页 |
| --- | --- |
| ![国区发现页](../../assets/screenshots/vr/10_p4_cn_discover.webp) | ![国际区发现页](../../assets/screenshots/vr/11_p4_global_discover.webp) |

| 双区账号中心 | 本地应用更新中心 |
| --- | --- |
| ![双区账号中心](../../assets/screenshots/vr/12_p4_dual_accounts.webp) | ![本地应用更新中心](../../assets/screenshots/vr/13_p4_updates_center.webp) |

## 使用说明

1. 从 [GitHub Release](https://github.com/lumia1998/pico-store-lab/releases/latest) 下载 `pico-store-p4-series-os5-v0.1.0.apk` 并安装到 PICO 4 / 4 Pro / 4 Ultra / Neo3。
2. 在 **双区账号** 页分别登录中国区（手机号短信或内置官方网页 SSO）和国际区（邮箱验证码），双区会话独立加密保存，可同时在线。
3. 在 **发现** 页顶部切换区域与头显档案；免费或已购应用点击 **获取并安装**，付费应用点击 **前往网页商店购买**（支持“仅用系统浏览器打开”），完成付款返回后自动刷新购买状态。
4. 在 **更新** 页点击 **扫描更新**，自动跨区检测并更新本机已装应用。

> **兜底下载**：如遇到个别应用在客户端内无法下载或安装失败，请前往原项目网页端 **[https://pico.kanglives.top/](https://pico.kanglives.top/)** 下载 APK 后手动安装。

## 构建与测试

需要 JDK 21 与 Android SDK Platform 35：

```powershell
cd apps/p4-series
.\gradlew.bat testDebugUnitTest assembleDebug
```

输出 APK 位于 `apps/p4-series/app/build/outputs/apk/debug/app-debug.apk`。
