# 更新日志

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
