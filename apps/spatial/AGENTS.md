# PICO Store Lab — Spatial Edition (`apps/spatial`)

## Overview
`apps/spatial` is an independent PICO OS 6 Spatial 2D Planar application (`dev.nkanf.picostore.spatial`) designed for PICO Space Pro (`B3110`) and other PICO Spatial headsets. It keeps the legacy `apps/android` Material3 mobile client untouched.

## Capabilities
- **Dual-Region Storefront**: Instant switching between mainland China (`appstore-cn.picoxr.com`, sections `96`/`97`) and Global (`appstore-us.picoxr.com`, section `51`), plus headset catalog switching (`PICO Space Pro B3110` default, `PICO 4 Ultra`, `PICO 4 Pro`, `PICO 4`, `PICO Neo3`).
- **Simultaneous Dual-Region Accounts**: Independent AES-256-GCM AndroidKeyStore session storage (`pico-session-cn.bin` and `pico-session-global.bin`) allowing CN and Global accounts to stay signed in at the same time.
  - Global: native email OTP (`matrix-us.picovr.com`) + official WebView SSO fallback.
  - CN: native SMS OTP (`sso.picoxr.com`) + risk-control detection (error 7/16) + one-click built-in official WebView SSO (`SsoWebLoginActivity`) with automatic cookie capture & UID verification.
- **Local App Scanner & Cross-Region Update Center**: Scans installed third-party/tracked apps via `PackageManager`, queries both CN and Global stores by `package_name`, highlights available updates, and supports one-click download (`Accept-Encoding: identity`, HTTP `Content-Length` truncation retry, ZIP + `AndroidManifest.xml` integrity verification with stale metadata tolerance) and `PackageInstaller` installation.
- **Paid App Web Purchase**: Opens built-in official web store (`StoreWebPurchaseActivity`) with logged-in cookies pre-seeded, browser-only fallback avoiding native CN store hijacking, and automatic entitlement refresh on return.

## SpatialUI-Only Rule
All 2D UI in `apps/spatial` MUST use PICO SpatialUI (`com.pico.spatial.ui.design.*`) wrapped in `PicoTheme` inside `DefaultWindowContainer`. Material and Material3 dependencies/components are forbidden.

## Key Files
- `app/src/main/java/dev/nkanf/picostore/spatial/Main.kt` — `DefaultWindowContainer` + `PicoTheme` + `windowConstraints`.
- `app/src/main/java/dev/nkanf/picostore/spatial/sdk/` — `StoreRegion.kt`, `DualRegionProtocol.kt`, `DualRegionClient.kt`.
- `app/src/main/java/dev/nkanf/picostore/spatial/data/` — `DualAccountStore.kt`, `LocalAppUpdater.kt`, `SpatialInstaller.kt`, `StoreImageLoader.kt`.
- `app/src/main/java/dev/nkanf/picostore/spatial/platform/` — `SpatialApplication.kt`, `LaunchActivity.kt`, `SsoWebLoginActivity.kt`, `StoreWebPurchaseActivity.kt`.
- `app/src/main/java/dev/nkanf/picostore/spatial/state/SpatialStoreController.kt` — Unified state coordinator.
- `app/src/main/java/dev/nkanf/picostore/spatial/content/` — `HomePage.kt`, `StoreComponents.kt`, `DiscoverAndDetailViews.kt`, `UpdatesAndAccountsViews.kt`.

## Build, Test & Run
```powershell
cd apps/spatial
.\gradlew.bat testDebugUnitTest assembleDebug
```
Output APK: `apps/spatial/app/build/outputs/apk/debug/app-debug.apk`.
