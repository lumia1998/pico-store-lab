# 更新日志

## [vr-v0.1.16](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.16) - 2026-12-18

- 安装前检查签名。签名兼容时直接请求覆盖安装，确认不兼容时提供「卸载并重装」。
- 修复系统卸载窗口提前返回时可能中断续装的问题。确认卸载后，商店会用已下载的 APK 唤起系统安装窗口。
- 卸载会清除该应用的本地数据，请先备份。系统预装应用和商店自身不会触发卸载引导。
- 两款 GitHub 安装包的版本码均为 17，可覆盖安装对应机型的 v0.1.15。

## [vr-v0.1.15](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.15) - 2026-12-18

- PICO Store Lab 和 PICO Store P4 版统一使用蓝底白色 VR 购物袋图标。
- 更新了普通启动图标、圆形图标、PICO 空间图层及对应的轮廓数据，修复安装后显示模板图标的问题。
- 版本码为 16，可覆盖安装同一机型的 GitHub v0.1.14。

## [vr-v0.1.14](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.14) - 2026-12-17

- 默认分支 `main` 用于 PICO OS 6，`os5` 分支用于 PICO OS 5。每个分支从根目录构建时只生成一个 Release APK。
- GitHub 签名版保留客户端自更新。其他签名的版本通过原安装渠道更新，避免因渠道版本码不同收到错误的升级提示。
- 两款 GitHub 安装包均采用 Release 构建，版本码为 15，可覆盖安装对应机型的 v0.1.13。

## [vr-v0.1.13](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.13) - 2026-12-17

- 商店和搜索列表接近底部时自动加载下一页，筛选后不足一屏会继续加载，网络失败可原地重试。
- 本地查更记住应用的收录地区，优先查询已匹配地区。连续失败后逐步延长重查间隔，最长两小时。
- 查更约 9 秒后先显示已有结果，剩余请求在后台继续，整轮联网最多约 60 秒。
- 客户端自更新并行检查多个来源，保留已检测到的最高有效版本，减少缓存过期造成的漏报。

## [vr-v0.1.12](https://github.com/lumia1998/pico-store-lab/releases/tag/vr-v0.1.12) - 2026-12-15

- **全球区搜索**开启镜像后，同时查询官方和镜像，合并去重并优先显示同名应用。详情连续两次直连超时后，30 秒内优先使用镜像。
- **双区查更**优先比对官方版本，区分检测未完成和商店未收录。安装、替换或卸载应用后自动刷新列表。
- **下载与安装**遇到过期链接时重新取链。大小或 MD5 持续不匹配时停止安装。确认签名冲突后才提供卸载选项，支持卸载后续装。
- **目录与界面**统一过滤预约、停售和无有效报价的应用，修复卡片高度不一、收藏重启后丢失简介和评分等问题。
- **清理安装包**可单独删除安装包并保留图片缓存。下载或等待续装期间禁用清理。
- 两端版本码升至 13，沿用 v0.1.11 的签名证书并关闭应用调试。

## [vr-v0.1.11] - 2026-12-15

### 体验与稳定性优化（阶段 A）
- **后台下载前台服务保活（`DownloadKeepAliveService`）**：下载大体积 VR 应用或自更新包时自动启动低干扰前台服务（`foregroundServiceType="dataSync"`）并同步通知进度，避免头显息屏或切窗口导致系统回收进程中断下载；下载完成、取消或失败时自动停止清理。
- **2× 安装余量存储预检**：下载前空间预检升级为「剩余待下载字节 + 1× APK 解包安装余量」（全新下载需 2× 包体空间，50% 断点续传需 1.5×），提前规避下完数 GB 后因解包空间不足安装失败。
- **Compose 高频重组作用域隔离**：为 `SpatialStoreController` 添加 `@Stable` 注解，并将双端底部下载进度条与提示条抽离为独立子 Composable 槽位，120ms 实时网速与进度刷新不再触发主列表与详情页重组。

### 工程架构重构与规范统一（阶段 B）
- **单根多模块 Gradle 架构（`:core` + `:apps:p4-series` + `:apps:spatial`）**：将双端完全共享的 SDK 协议、加密账号存储、下载安装引擎、自更新、本地扫描、状态控制器、WebView 活动与前台服务抽取到独立 `:core` Android Library 模块，彻底消除双端代码复制与同步漂移风险，同时 100% 保持既有用户加密会话、收藏与偏好向后兼容。
- **拆分超大 UI/状态文件**：将 `P4StoreRoot.kt`（2,100+ 行）拆分为 `P4StoreRoot.kt`、`P4DiscoverAndDetailViews.kt`、`P4UpdatesAndFavoritesViews.kt`、`P4AccountsViews.kt`、`P4Dialogs.kt`；将 PSP 版 `UpdatesAndAccountsViews.kt` 拆分为 `UpdatesAndFavoritesViews.kt`、`DualAccountsViews.kt`、`SpatialDialogs.kt`；从 `SpatialStoreController.kt` 抽离 `StoreUiModels.kt` 与 `CatalogSeedLoader.kt`。
- **资源瘦身与配置规范统一**：去除 PSP 端重复的 456 KB 启动图 `ic_launcher_foreground.png` 并将 `ic_spatial_launcher.png` 转为 25 KB WebP（合计节省近 900 KB，同时保留 OS 6 3D/SDF 图标层完整兼容）；为 P4 Series 版补齐 `proguard-rules.pro`、`backup_rules.xml` 与 `data_extraction_rules.xml`，并收紧双端备份排除规则。

## [vr-v0.1.10] - 2026-12-15

### 安全加固
- **自更新签名证书与包名强校验**：
  - 拒绝缺失或格式无效 `sha256` 的更新清单，并严格校验更新包 `downloadUrl` 归属本仓库 GitHub Releases；
  - 调用系统安装器前通过 `PackageManager.getPackageArchiveInfo(..., GET_SIGNING_CERTIFICATES)` 强校验 **APK 实际包名 == 自身包名** 且 **APK 签名证书 SHA-256 指纹 == 当前客户端签名证书**，并配合 `SessionParams.setAppPackageName()` 约束，即使第三方代理节点被劫持也无法投毒或替换成其他包名应用，且完全保留大陆无梯子自更新能力。
- **游戏安装包名核对 & CF CDN 域名白名单**：
  - 所有应用安装前强校验 APK 实际包名与目标应用一致，并在系统 `PackageInstaller` 会话中绑定目标包名；
  - `pico.kanglives.top` CF 节点返回的 `directUrl` 增加官方 PICO / 字节系 / 主流合规 CDN 域名白名单与公网 HTTPS 校验，防止恶意跳转。
- **内嵌 WebView 安全加固**：
  - 所有注入的会话 Cookie（`sessionid`、`sessionid_ss`、`sid_tt`、`sid_guard`、`uid_tt`、`uid_tt_ss`、`psl_session`）均强制添加 `HttpOnly`，并收紧注入范围至精确子域（移除宽泛的 `https://picoxr.com` 顶级域注入）；
  - 禁止非 `https://` 明文降级与危险 scheme（拦截 `intent://`、`file://`、`javascript:` 等），购买页仅白名单放行支付宝/微信支付 scheme（`alipays`、`alipay`、`weixin`、`wxpay`），同时关闭 `allowFileAccess` / `allowContentAccess`；
  - 严格校验内嵌页初始 `startUrl` 域名，并在顶部标题栏实时显示当前页面真实域名（跳至第三方 OAuth 或外部支付网关时自动切换提示，防止域名欺骗且不影响正常第三方登录与付款）。

## [vr-v0.1.9] - 2026-12-15

### 全面体验与稳定性优化
- **自更新源防缓存滞后**：大陆优先模式改为优先请求实时 Raw 代理节点（`gh-proxy` / `ghfast` / `hk.gh-proxy` + 时间戳防缓存参数与 `Cache-Control: no-cache`），jsDelivr 作为兜底，彻底消除 `@main` 长缓存导致的更新延迟 12~24 小时问题。
- **安装完成后自动清理 APK 缓存 & 一键清理缓存**：应用安装成功（`STATUS_SUCCESS`）自动删除已装完的 APK 文件（签名冲突待续装的保留至装完再删），避免多款大作吃掉头显数 GB 存储；图片磁盘缓存增加 80MB 上限自动淘汰最旧文件；更新页新增 **「清理缓存（XX.X MB）」** 按钮。
- **下载进度条新增实时网速与一键取消**：支持随时中断大包下载并自动清理 `.part` 临时文件，同步实时展示 `MB/s` / `KB/s` 传输速率。
- **超大游戏支持 HTTP Range 断点续传**：下载引擎记录强 `ETag` 并在传输中断重试时自动发送 `Range` + `If-Range`，命中 `206 Partial Content` 直接从断点续传，并仍执行全量 `ZipFile` + `AndroidManifest.xml` + MD5 完整性校验。
- **全球区发现页首页镜像分页兜底**：开启全球镜像时，若大陆 IP 直连 `section/info` 被屏蔽或返回为空，自动通过 `pico.kanglives.top/api/apps` 分页拉取完整海外应用列表（同步过滤预约条目）。
- **WebView CF Cookie 保护**：打开官方网页购买页或官方 SSO 登录页时自动保留 `pico.kanglives.top` 的 `psl_session` Cookie，不再误清已同步的 CF 会话。

## [vr-v0.1.8] - 2026-12-15

### 优化与修复
- **自动过滤「预约 / 未发售」不可下载应用**：
  - 发现页列表、PICO 官方直连搜索与全球镜像搜索解析器统一过滤 `version_code <= 0`、`sales_status != 1`（如 `sales_status = 3`）、`booking_status_switch == 1` 或 `is_offer_exist == false` 的预约/未发售条目，列表仅展示真正可下载安装的应用；
  - 若通过收藏或链接误入预约条目详情，返回明确中文提示「该应用目前处于预约或未发售状态，暂未提供安装包下载」。

## [vr-v0.1.7] - 2026-12-15

### 新增与优化
- **全球区下载三段式自动容错（官方直连 → CF 海外节点自动入库取官链 → 弹窗直达网页）**：
  - 官方直连失败（如大陆 IP 触发 `110004`）时，若账号已同步 `pico.kanglives.top` CF 会话（`psl_session`，AES-256-GCM 独立加密持久化），客户端**自动调用 CF `/api/download/acquire` 在海外节点完成免费入库并提取 `directUrl`（100% PICO 官方 CDN 直链，不消耗 CF APK 流量）**；
  - 若尚未同步 CF 会话或 CF 也失败，弹窗直接提示「下载失败 · 请从网页领取或下载」，支持一键打开内置 CF 节点登录页自动捕获 `psl_session` 并续下，或直达官方网页商店 / `pico.kanglives.top` 网页领取下载。
- **全球区新增「邮箱 + 密码」登录 & 验证码自动切 CF 节点**：
  - 接入 `matrix-us.picovr.com/passport/user/login/` 实现原生邮箱 + 密码登录，账号卡片重构为 **「官方网页 / 邮箱密码 / 邮箱验证码」** 三标签切换；
  - 全球区邮箱验证码发码或登录触发风控时，自动回退通过 `pico.kanglives.top` CF 海外节点发码与登录，同时顺带完成 30 天 CF 会话同步。

## [vr-v0.1.6] - 2026-12-15

### 优化与修复
- **本地更新扫描提速 & 升级后实时同步最新状态**：
  - 扫描引擎重构为 **8 线程并发 + 4.5s 快速单次超时 + 全球镜像目录 O(1) 优先匹配 + 不可达直连主机自动熔断**，并修复镜像空搜索结果触发 5 次直连超时的瓶颈，数十款应用扫描由数分钟压缩至数秒；
  - 安装完成回调（`onInstalled`）与返回前台（`onResume`）实时重算已扫描列表，升级完的应用**立即**由「可更新」移至「已是最新」，不再延迟数分钟。
- **启动自动检测客户端更新弹窗**：
  - 每次启动自动检查 GitHub Release / 大陆加速镜像，发现新版本直接弹出醒目的 **「发现客户端新版本」升级弹窗**（含更新日志、体积、线路切换与「立即更新本体」按钮），不再只靠底部小条提示。
- **第三方渠道旧包签名冲突一键卸载续装**：
  - 安装遇到 `STATUS_FAILURE_CONFLICT`（如非官方渠道安装的 VRChat）时，直接弹出 **「签名冲突 · 需先卸载旧版」** 引导窗，支持应用内一键拉起系统卸载，卸载返回后**免重新下载**自动续装已校验的官方新版 APK。
- **全球区登录体验与风控引导修复**：
  - 全球区邮箱登录在 `send_code -> code_login` 间透传会话 Cookie 并在缺 UID 时自动校验补全，遇到 PICO 安全验证/风控（`1105/1109/1110/7/1027` 或 `captcha`）时在卡片内显示明确提示与一键「打开全球区官方网页登录」按钮，同时将内置官方网页登录提升为首选推荐方式，并修正网页 SSO 捕获 Cookie 域名优先级（`.picoxr.com` 优先）。
- **全球区 `110004` 地区限制深度加固与直达引导**：
  - 扩展全球区多币种与机型（`A8A10 -> A8110/A9210`、`B3110 -> A9210`）回退，仅在地区/币种不匹配错误码时重试（避免无谓卡顿），并将 `item_id` 改为原样 JSON 整数发送；若因大陆 IP 触发 PICO 全球区 `item/price` 地理围栏仍报 `110004`，弹出专属恢复弹窗一键跳转官方网页或 `pico.kanglives.top` 领入库后再直连 PICO CDN 下载。

## [vr-v0.1.5] - 2026-12-14

### 修复
- **修复美区等外区账号下载未入库免费应用（如 VRChat）报 `110004 (no offer in this region)` 的问题**：
  - 全球区免费领取入库（`/api/app/v1/item/price`，严格锁定 `is_free_entitlment=true` 与 `amount=0`）在遇到币种/地区不匹配（如镜像默认返回日区 `JPY` 而账号属美区 `USD`）时，自动按常见外区结算币种（`USD / JPY / EUR / GBP / SGD / HKD / TWD / KRW / AUD / CAD`）回退重试；认证失效（`10006` 等）立即中止不刷接口。
  - **PICO 4 Pro（`A8A10`）全球区自动兼容回退 `PICO 4（A8110）`**：国行独有机型在部分全球区应用无独立报价或取链失败时，自动以同二进制架构的 `A8110` 获取权益与 PICO CDN 下载链接。
- **完善接口与安装器报错详情**：保留 PICO 接口原文 `msg` 与 Android `PackageInstaller.EXTRA_STATUS_MESSAGE`，失败原因更直观，并在最终地区受限时引导使用详情页「网页商店详情」或 `pico.kanglives.top` 领取后再直连下载。

## [vr-v0.1.4] - 2026-12-14

### 界面与适配优化
- **PSP 空间版回归纯正原生 SpatialUI 素雅灰阶风格**：
  - 清除多余高饱和亮蓝/亮绿/亮橙/大红实底色块与硬编码亮黄星标，严格遵循 PICO SpatialUI 中性玻璃语义层次；
  - 卡片右上角收藏图标改为无底框炭黑实心星 / 淡灰描边星，右下角「下载 / 更新」按钮与左侧「我的收藏」角标统一中性灰；
  - 双区账号页去除左侧突兀蓝条，左右双卡完全对称；错误提示、风控提示与退出按钮改为中性底 + 克制红字；快捷登录弹窗新增滚动防截断；
  - 内置官方网页登录与网页购买窗口顶栏重构为素雅浅灰白单栏 + 圆角胶囊按钮。
- **P4 Series 版极简炭灰重构 & 按 OS 6 画幅 1:1 等比缩放**：
  - 全界面由多色暗夜风收敛为低饱和中性石墨炭灰 + 雾白高亮胶囊；
  - 内置网页登录与网页购买顶栏同步改为紧凑中性炭灰单栏 + 石墨/雾白圆角按钮；
  - 根视图根据 PICO 2D 兼容窗实际视口动态缩放 `LocalDensity`（映射约 `1100×640dp` 逻辑画布），使商店发现页呈现与 OS 6 版一致的 **3 列整齐卡片网格（同屏 6~9 卡、底边对齐）**，双区账号页完整并排显示中国区与全球区登录卡片，彻底消除小窗裁切。

## [vr-v0.1.3] - 2026-12-14

### 修复与增强
- **应用卡片交互重构**：每个应用卡片右下角按钮改为一键 **「下载」**（已有新版时显示 **「更新」**），直接触发下载安装（未登录自动弹窗登录、付费未购自动跳转网页购买）；卡片右上角新增 **五角星图标（★ / ☆）** 作为收藏快捷键。
- **修复部分应用封面显示文字占位符的问题**：卡片优先加载方形封面 `cover.square`（并保留 `cover.landscape` 作为备用图自动回退）；重构 `StoreImageLoader`，解码前通过 `inSampleSize` 降采样（320px 缩略图 / 960px 详情大图，内存占用降低约 75 倍，避免大图挤爆缓存/OOM），增加 6 线程并发、失败自动重试与主线程回调。
- **本机应用更新扫描支持识别外区被地区屏蔽应用（如 Reality 系列、疯狂过山车 VR 等）**：
  - 扫描更新时通过 `pico.kanglives.top/api/apps` 一次拉取完整全球区目录索引（仅 1 次请求，不逐包刷镜像），配合已追踪应用 `/api/item` 与未匹配第三方应用的按名精准 `packageName` 核对，确保外区被按 IP 隐藏的已装应用也能正常识别并提示更新；
  - 检测到更新后点击下载，APK 仍 **100% 直连 PICO 官方 CDN**。

## [vr-v0.1.2] - 2026-12-14

### 新增与修复
- **修复中国 IP 无法打开外区应用详情页的问题**：全球区详情页接入 `pico.kanglives.top/api/item` 轻量元数据镜像兜底（仅约 2 KB JSON）；已登录全球账号时优先直连获取权益，直连失败走镜像并自动用 `download/info` 校验真实已购状态。
- **APK 仍 100% 直连 PICO 官方 CDN 下载**：点击「获取并安装」优先直连 PICO `download/info` 获取官方 CDN 地址（未领取免费应用先领取再直连取链），完全不通过镜像中转 APK 流量。

## [vr-v0.1.1] - 2026-12-14

### 新增
- **全球区镜像搜索补全**：默认接入 `pico.kanglives.top/api/search` 补全海外搜索结果（顶部支持一键开关，失败自动回退直连），大陆直连无代理也能搜到「疯狂过山车 VR」等完整海外应用。
- **客户端内置自更新（大陆加速优先）**：新增 `releases/vr-latest.json` 清单与在线升级卡片，支持启动静默检测与一键升级，默认轮询 jsDelivr / gh-proxy / ghfast 等大陆加速节点并强制校验 SHA-256 + APK 压缩包完整性。

### 修复
- 搜索与目录请求自动携带已登录账号鉴权，失效自动回退匿名。
- 修复搜索“加载更多”未使用 `next_id` 游标的翻页问题。

## [vr-v0.1.0] - 2026-12-14

### 新增
- **PSP 空间版（`apps/spatial`）**：面向 PICO Space Pro（PICO OS 6 / `minSdk 35`），基于 PICO Spatial SDK `6.3.4` 与纯 SpatialUI 构建。
- **P4 Series 轻量化版（`apps/p4-series`）**：面向 PICO 4 / 4 Pro / 4 Ultra / Neo3（PICO OS 5 / `minSdk 29`），零毛玻璃深邃暗夜横屏 UI。
- **双区同时登录**：国区与全球区独立 AES-256-GCM 加密会话，支持原生验证码与国区风控内置官方网页 SSO。
- **付费应用网页购买**：内置同步 Cookie 的官方网页商店窗口 + 纯系统浏览器兜底 + 返回自动刷新购买状态。
- **本地应用跨区更新中心**：扫描本机已安装应用并跨国区/全球区比对最新版本，支持一键更新。

### 修复
- 加固 APK 下载与校验（`Accept-Encoding: identity`、`Content-Length` 截断重试、真实 `ZipFile` + `AndroidManifest.xml` 校验、滞后元数据容错、移除安装会话元数据包名强绑定），解决旧版客户端「下载的文件不完整或已损坏」报错。
