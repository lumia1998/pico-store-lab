# PICO Store VR — PSP Edition (`apps/spatial`)

面向 **PICO Space Pro（PICO OS 6 / Android 15+）** 的独立空间 2D 商店客户端，基于 **PICO Spatial SDK `6.3.4`** 与纯 **SpatialUI（`PicoTheme`）** 构建，不引入任何 Material / Material3 依赖。

## 规格参数

| 项目 | 说明 |
| --- | --- |
| 包名 | `dev.nkanf.picostore.spatial` |
| 最低系统 | `minSdk 35`（PICO OS 6 / Android 15+） |
| 架构 | `arm64-v8a` |
| UI 风格 | SpatialUI 原生空间玻璃面板、系统级毛玻璃材质与悬停高光 |
| 默认设备目录 | PICO Space Pro（`B3110`），可切换 PICO 4 Ultra / 4 Pro / 4 / Neo3 |

## 核心功能

- **双区同时登录**：国区（CN）与国际区（Global）使用 AndroidKeyStore（AES-256-GCM）独立加密存储，可同时在线并一键切换商店。
- **原生登录 + 官方网页 SSO**：国际区支持原生邮箱验证码登录；国区支持原生短信验证码，若触发风控（错误码 7 / 16）可一键进入内置官方网页 SSO 自动回填会话。
- **付费应用网页购买**：内置带已登录 Cookie 的官方网页商店窗口，支持「仅用系统浏览器打开」兜底（避免被国区原生商店劫持），返回后自动刷新购买状态。
- **本地应用更新中心**：扫描本机已安装第三方应用，跨国区与国际区检测最新版本并一键更新。
- **APK 下载完整性加固**：强制 `Accept-Encoding: identity`、`Content-Length` 截断自动重试、`ZipFile` + `AndroidManifest.xml` 真完整性校验（兼容 PICO CDN 滞后元数据）、可用空间检查、原子落盘及无元数据包名强绑定的 `PackageInstaller` 安装。

## 构建与测试

需要 JDK 21 与 Android SDK Platform 35：

```powershell
cd apps/spatial
.\gradlew.bat testDebugUnitTest assembleDebug
```

输出 APK 位于 `apps/spatial/app/build/outputs/apk/debug/app-debug.apk`。
