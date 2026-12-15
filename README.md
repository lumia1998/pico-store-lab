# PICO Store VR

[![CI](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/lumia1998/pico-store-lab?include_prereleases&color=b13a22)](https://github.com/lumia1998/pico-store-lab/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-b13a22.svg)](LICENSE)

面向 **PICO VR 头显**的第三方双区 2D 应用商店（基于 [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab) 协议扩展），无需转区即可在同一台头显上**同时登录中国区与全球区账号**、一键切换商店、下载安装与检测本地应用更新，并内置**大陆加速客户端自更新**。

## [v0.1.12](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.12) 新增与修复

- 全球区搜索可合并官方和镜像结果，减少漏搜。双区查更会单独列出检测未完成的应用。
- 安装、升级和卸载后自动刷新本地列表。更新页新增“清理安装包”，可保留图片缓存。
- 修复卡片高度不一致、收藏重启后信息丢失和预约应用出现在更新页的问题。

从本仓库 v0.1.11 升级时，请选择相同机型版本直接覆盖安装。详见[更新日志](CHANGELOG.md)。

---

## 下载安装包

按头显系统选择对应版本（前往 [Latest Release](https://github.com/lumia1998/pico-store-lab/releases/latest) 获取最新版与 `SHA256SUMS.txt`）：

| 版本 | 适用头显 / 系统 | 界面特点 | 直链下载 |
| --- | --- | --- | --- |
| **PSP 版**（`:apps:spatial`） | PICO Space Pro（PICO OS 6 / Android 15+） | 纯 SpatialUI 素雅灰阶玻璃面板与悬停高光 | [pico-store-psp-os6-v0.1.12.apk](https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.1.12/pico-store-psp-os6-v0.1.12.apk) |
| **P4 Series 版**（`:apps:p4-series`） | PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5 / Android 10+） | **零毛玻璃**极简炭灰横屏，按 OS 6 画幅 1:1 等比缩放 | [pico-store-p4-series-os5-v0.1.12.apk](https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.1.12/pico-store-p4-series-os5-v0.1.12.apk) |

---

## 快速用法

1. **安装到头显**：在头显文件管理器直接点击 APK 安装，或通过 ADB 安装：
   ```sh
   # PICO Space Pro (PICO OS 6)
   adb install -r pico-store-psp-os6-v0.1.12.apk
   # PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5)
   adb install -r pico-store-p4-series-os5-v0.1.12.apk
   ```
2. **双区同时登录**：打开 **双区账号** 页，分别登录中国区和全球区账号（AndroidKeyStore 独立加密保存，可同时在线）：
   - **全球区**：支持 **官方网页 SSO（推荐）**、**邮箱 + 密码直登** 与 **邮箱验证码（直连遇风控自动切 CF 海外节点）** 三种登录方式，并支持加密保存 `pico.kanglives.top` CF 会话。
   - **中国区**：手机号 + 短信验证码；若触发风控（错误码 7 / 16），点击 **官方网页 SSO 一键登录**，在内置官方页完成后会自动回填会话。
3. **浏览与搜索**：
   - 顶部一键切换 **中国区 / 全球区** 与目标头显型号，支持免费/付费筛选与跨区收藏，并自动过滤仅支持预约/未发售（无安装包）的应用。
   - 开启全球镜像时，全球区搜索并行查询官方和镜像，按应用去重，优先显示名称完全匹配的结果。详情连续两次直连超时后，30 秒内优先查询镜像。关闭全球镜像后仅直连全球官方服务。目录及查更仍优先访问官方服务。未标明价格或有效版本、预约、停售和无可用报价的项目不列入可获取列表。
4. **下载安装与付费购买**：
   - **免费 / 已购应用**可直接下载安装。支持下载过程中断重试、存储空间预检、网速显示和取消。安装前检查大小、MD5、包名和版本。安装成功后清理已安装版本及旧版安装包，也可在更新页单独清理安装包。
   - **签名冲突**时，确认新版和本机应用签名不兼容后才提供卸载选项。卸载可能导致本地数据丢失，请先备份。在系统界面确认卸载后可续装缓存包。进程重启后需重新确认续装。
   - **付费应用**可在内置官方商店购买。购买状态未确认时，可先核对对应地区的账号权益。
   - **下载链接失效**时，客户端尝试重新获取官方地址。全球区开启镜像且已同步独立 CF 会话时，还可通过 [pico.kanglives.top](https://pico.kanglives.top/) 获取官方 CDN 直链。网络重试失败后可选择网页下载。大小或 MD5 持续不匹配时会停止安装。
5. **应用更新 & 客户端自更新**：
   - 打开 **更新** 页，最多 8 个线程并发比对两区官方版本。全球区直连未命中时可用镜像补查，网络异常时限制重复请求。更新条目标注可用商店来源。检测不完整时单独列出，安装、替换和卸载后自动同步本地版本。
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
