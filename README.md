# PICO Store VR

[![CI](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/lumia1998/pico-store-lab?include_prereleases&color=b13a22)](https://github.com/lumia1998/pico-store-lab/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-b13a22.svg)](LICENSE)

面向 **PICO VR 头显**的第三方双区 2D 应用商店（基于 [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab) 协议扩展），无需转区即可在同一台头显上**同时登录中国区与全球区账号**、一键切换商店、下载安装与检测本地应用更新，并内置**大陆加速客户端自更新**。

> **兜底提示**：如遇个别应用在头显客户端内**无法下载、无法安装、触发风控或需要全球登录适配（Matrix 适配）**，请直接前往原项目网页端 **[https://pico.kanglives.top/](https://pico.kanglives.top/)** 下载 APK 后手动安装。

---

## 下载安装包

按头显系统选择对应版本（前往 [Latest Release](https://github.com/lumia1998/pico-store-lab/releases/latest) 获取最新版与 `SHA256SUMS.txt`）：

| 版本 | 适用头显 / 系统 | 界面特点 | 直链下载 |
| --- | --- | --- | --- |
| **PSP 版**（`:apps:spatial`） | PICO Space Pro（PICO OS 6 / Android 15+） | 纯 SpatialUI 素雅灰阶玻璃面板与悬停高光 | [pico-store-psp-os6-v0.1.11.apk](https://github.com/lumia1998/pico-store-lab/releases/latest/download/pico-store-psp-os6-v0.1.11.apk) |
| **P4 Series 版**（`:apps:p4-series`） | PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5 / Android 10+） | **零毛玻璃**极简炭灰横屏，按 OS 6 画幅 1:1 等比缩放 | [pico-store-p4-series-os5-v0.1.11.apk](https://github.com/lumia1998/pico-store-lab/releases/latest/download/pico-store-p4-series-os5-v0.1.11.apk) |

---

## 快速用法

1. **安装到头显**：在头显文件管理器直接点击 APK 安装，或通过 ADB 安装：
   ```sh
   # PICO Space Pro (PICO OS 6)
   adb install -r pico-store-psp-os6-v0.1.11.apk
   # PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5)
   adb install -r pico-store-p4-series-os5-v0.1.11.apk
   ```
2. **双区同时登录**：打开 **双区账号** 页，分别登录中国区和全球区账号（AndroidKeyStore 独立加密保存，可同时在线）：
   - **全球区**：支持 **官方网页 SSO（推荐）**、**邮箱 + 密码直登** 与 **邮箱验证码（直连遇风控自动切 CF 海外节点）** 三种登录方式，并支持加密保存 `pico.kanglives.top` CF 会话。
   - **中国区**：手机号 + 短信验证码；若触发风控（错误码 7 / 16），点击 **官方网页 SSO 一键登录**，在内置官方页完成后会自动回填会话。
3. **浏览与搜索**：
   - 顶部一键切换 **中国区 / 全球区** 与目标头显型号，支持免费/付费筛选与跨区收藏，并自动过滤仅支持预约/未发售（无安装包）的应用。
   - 全球区默认开启 **全球镜像**（顶部可随时开关），大陆直连不开代理也能搜出完整海外应用（如「疯狂过山车 VR」）、打开外区详情页并在更新中心识别外区被隐藏应用（如 Reality 系列），而 APK 安装包仍 **100% 直连 PICO 官方 CDN 下载**（不消耗镜像流量）。
4. **下载安装与付费购买**：
   - **免费 / 已购应用**：详情页点 **获取并安装**（首次需授予“允许安装未知应用”权限），支持大包 **ETag + HTTP Range 断点续传**、**前台服务后台下载保活**、**2× 下载+解包存储余量预检**、**实时下载网速显示与一键取消**、APK 完整性与包名校验及**安装完成后自动清理缓存安装包**；若本机旧版来自第三方渠道导致签名冲突，弹窗提供 **「先卸载旧版（卸载后自动续装已下载官方包）」**，无需重新下载。
   - **付费未购应用 & 全球区自动 CF 兜底**：付费未购应用点击 **前往网页商店购买**，自动同步已登录 Cookie 打开官方网页商店；全球区免费应用下载如直连官方失败（如大陆 IP 触发 `110004`），客户端**先自动走 `pico.kanglives.top` CF 海外节点完成入库并取回 PICO 官方 CDN 直链**（0 字节 APK 走 CF），若 CF 也失败或尚未同步 CF 会话则弹出引导窗，一键同步 CF 自动重试或直达网页领取/下载。
5. **应用更新 & 客户端自更新**：
   - 打开 **更新** 页，并发扫描（8 线程 + 镜像直查 + 不可达熔断）快速比对双区最新版本，应用升级完成后**实时自动同步为最新状态**，无需反复等待。
   - **每次启动自动检测客户端本体更新**，优先走实时大陆代理节点（`gh-proxy` / `ghfast` 防缓存，避开 jsDelivr 长缓存滞后），发现新版本直接弹出升级提示窗口，强制校验仓库归属、SHA-256、APK 包名与自身签名证书指纹一致后原地升级；更新页同时提供 **缓存占用统计与一键清理缓存**。

---

## UI 界面预览

### PSP 版（PICO Space Pro / PICO OS 6 空间玻璃版）

| 国区发现页 | 仅免费筛选 | 应用详情页 |
| --- | --- | --- |
| <img src="assets/screenshots/vr/01_cn_discover.webp" alt="PSP 国区发现页" width="420" /> | <img src="assets/screenshots/vr/02_cn_free_filter.webp" alt="PSP 免费筛选" width="420" /> | <img src="assets/screenshots/vr/03_app_detail.webp" alt="PSP 应用详情页" width="420" /> |

| 快捷登录弹窗 | 全球区发现页 | 跨区收藏页 |
| --- | --- | --- |
| <img src="assets/screenshots/vr/04_quick_login_dialog.webp" alt="PSP 快捷登录弹窗" width="420" /> | <img src="assets/screenshots/vr/05_global_discover.webp" alt="PSP 全球区发现页" width="420" /> | <img src="assets/screenshots/vr/06_favorites.webp" alt="PSP 收藏页" width="420" /> |

| 本地应用更新中心 | 双区账号中心 | 国区内置官方网页 SSO |
| --- | --- | --- |
| <img src="assets/screenshots/vr/07_updates_center.webp" alt="PSP 更新中心" width="420" /> | <img src="assets/screenshots/vr/08_dual_accounts.webp" alt="PSP 双区账号中心" width="420" /> | <img src="assets/screenshots/vr/09_cn_official_web_sso.webp" alt="PSP 国区官方网页 SSO" width="420" /> |

### P4 Series 版（PICO 4 / 4 Pro / 4 Ultra / Neo3 零毛玻璃轻量化版）

| 国区发现页 | 全球区发现页 |
| --- | --- |
| <img src="assets/screenshots/vr/10_p4_cn_discover.webp" alt="P4 国区发现页" width="560" /> | <img src="assets/screenshots/vr/11_p4_global_discover.webp" alt="P4 全球区发现页" width="560" /> |

| 双区账号中心 | 本地应用更新中心 |
| --- | --- |
| <img src="assets/screenshots/vr/12_p4_dual_accounts.webp" alt="P4 双区账号中心" width="560" /> | <img src="assets/screenshots/vr/13_p4_updates_center.webp" alt="P4 更新中心" width="560" /> |

---

## 本地构建

单根多模块 Gradle 工程（`:core` 共享核心库 + `:apps:p4-series` + `:apps:spatial`），环境要求：JDK 21、Android SDK Platform 35。

```sh
# 一次性运行共享核心单元测试并构建双端 APK
./gradlew :core:testDebugUnitTest :apps:p4-series:assembleDebug :apps:spatial:assembleDebug
```

## 许可证

[MIT](LICENSE)。独立社区项目，与 PICO 无隶属关系；协议基础来自 [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab)。
