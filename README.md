# PICO Store VR

[![CI](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/lumia1998/pico-store-lab?include_prereleases&color=b13a22)](https://github.com/lumia1998/pico-store-lab/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-b13a22.svg)](LICENSE)

面向 **PICO VR 头显**的第三方双区 2D 应用商店（基于 [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab) 协议扩展），无需转区即可在同一台头显上**同时登录中国区与全球区账号**、一键切换商店、下载安装与检测本地应用更新，并内置**大陆加速客户端自更新**。

## [v0.1.15](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.15) 新增与修复

<img src="apps/p4-series/app/src/main/res/mipmap-xxxhdpi/ic_p4_store.png" alt="蓝底白色 VR 购物袋" width="80" />

- PICO Store Lab 和 PICO Store P4 版统一使用蓝底白色 VR 购物袋图标。
- 更新了普通启动图标、圆形图标、PICO 空间图层及对应的轮廓数据，修复安装后显示模板图标的问题。
- 版本码为 16，可覆盖安装同一机型的 GitHub v0.1.14。

详见[更新日志](CHANGELOG.md)。

---

## 下载安装包

按头显系统选择对应版本（前往 [Latest Release](https://github.com/lumia1998/pico-store-lab/releases/latest) 获取最新版与 `SHA256SUMS.txt`）：

| 版本 | 适用头显 / 系统 | 界面特点 | 直链下载 |
| --- | --- | --- | --- |
| **PSP 版**（[main](https://github.com/lumia1998/pico-store-lab/tree/main)） | PICO Space Pro（PICO OS 6 / Android 15+） | SpatialUI 玻璃面板与悬停高光 | [pico-store-psp-os6-v0.1.15.apk](https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.1.15/pico-store-psp-os6-v0.1.15.apk) |
| **P4 Series 版**（[os5](https://github.com/lumia1998/pico-store-lab/tree/os5)） | PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5 / Android 10+） | 炭灰横屏，按 OS 6 画幅等比缩放 | [pico-store-p4-series-os5-v0.1.15.apk](https://github.com/lumia1998/pico-store-lab/releases/download/vr-v0.1.15/pico-store-p4-series-os5-v0.1.15.apk) |

---

## 快速用法

1. **安装到头显**：在头显文件管理器直接点击 APK 安装，或通过 ADB 安装：
   ```sh
   # PICO Space Pro (PICO OS 6)
   adb install -r pico-store-psp-os6-v0.1.15.apk
   # PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5)
   adb install -r pico-store-p4-series-os5-v0.1.15.apk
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
   - 打开 **更新** 页后，客户端并行比对两区版本，优先查询曾匹配该应用的地区。发现新版立即显示。联网检测约 9 秒后仍未完成时，先显示已有结果，剩余请求在应用进程内继续，整轮联网最多约 60 秒。补查到新版会自动刷新列表。安装、替换和卸载后也会同步本地版本。
   - 首次检测和本地版本变更后并发查询两区，双区均收录时继续并发检查。自动检测和点击检查更新均复用区域记录。确认未收录的地区隔 30 分钟再查，连续失败两次后依次等待 15、30、60、120 分钟，到期后在下次检测时重查。失败期间显示检测未完成，成功后恢复正常频率。
   - 商店和搜索列表滚动到最后约 6 个应用时自动续页，筛选后不足一屏也会继续加载。网络出错时可原地重试。
   - GitHub 签名版启动时并行检查 GitHub Raw、GitHub Releases 和加速节点，比较有效版本并记住曾检测到的最高版本。若只收到旧数据，会提示更新源尚未同步。下载后核对仓库、SHA-256、包名和签名，再提交系统安装。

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

当前分支 `os5` 构建 **PICO OS 5**，包含 `:core` 和 `:apps:p4-series`。使用 JDK 17 和 Android SDK Platform 35，在仓库根目录执行以下命令。

```sh
./gradlew :core:testDebugUnitTest assembleDebug
./gradlew assembleRelease
```

未签名的 Release APK 位于 `apps/p4-series/app/build/outputs/apk/release/`。PICO Space Pro 的源码和送审入口见 [main 分支](https://github.com/lumia1998/pico-store-lab/tree/main)。

两个 GitHub 版本共用 `main` 分支的 `releases/vr-latest.json`，按 `psp` 和 `p4` 匹配各自的安装包。

## 许可证

[MIT](LICENSE)。独立社区项目，与 PICO 无隶属关系；协议基础来自 [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab)。
