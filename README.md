![PICO Store Lab banner](assets/brand/banner.svg)

# PICO Store Lab

[![CI](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/lumia1998/pico-store-lab/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-b13a22.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/lumia1998/pico-store-lab?include_prereleases\&color=b13a22)](https://github.com/lumia1998/pico-store-lab/releases)

[简体中文](README.zh-CN.md) · [VR Headset Releases](https://github.com/lumia1998/pico-store-lab/releases/latest) · [PSP OS 6 Edition](apps/spatial/README.md) · [P4 Series OS 5 Edition](apps/p4-series/README.md) · [Original Web Store (Fallback)](https://pico.kanglives.top/en/)

Extended from [nkanf-dev/pico-store-lab](https://github.com/nkanf-dev/pico-store-lab), this fork adds **two standalone native 2D VR headset store apps (PSP Edition & P4 Series Edition)** with **simultaneous China + Global dual-region login**, instant storefront switching, built-in web purchasing for paid apps, and a **local app cross-region update center**.

- **PICO Space Pro (PICO OS 6)**: install `pico-store-psp-os6-v0.1.1.apk` (pure PICO SpatialUI glass panel & hover effects).
- **PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5)**: install `pico-store-p4-series-os5-v0.1.1.apk` (**zero-blur** lightweight dark landscape UI for smooth VR rendering).
- Also retains the website, desktop app (Windows / macOS / Linux), and TypeScript / Python / Rust / Kotlin SDKs.

> **Fallback tip**: If a specific app **cannot be downloaded or installed directly in the VR client** (due to account risk control, region restrictions, or needing Matrix international sign-in adaptation), please use the original upstream web storefront at **[https://pico.kanglives.top/en/](https://pico.kanglives.top/en/)** to download the APK and install it manually (see the [installation guide](https://pico.kanglives.top/en/guides/install-global-apps/)).

**[VRChat for PICO](https://pico.kanglives.top/en/apps/vrchat/)** · **[YouTube VR for PICO](https://pico.kanglives.top/en/apps/youtube-vr/)** · **[Virtual Desktop for PICO](https://pico.kanglives.top/en/apps/virtual-desktop/)** · [Browse all apps](https://pico.kanglives.top/en/)

![PICO Store Lab homepage with app search](assets/screenshots/website-home-en.webp)

## Website

The website is split into standalone **Home**, **Search**, **All apps**, **Favorites**, and **App details** pages. The selected store region and headset stay in the URL, so switching devices refreshes the catalog and download compatibility without losing your place.

- **Home** introduces the shared-store idea and changes its recommendation set with the selected store region and headset.
- **Search** finds apps by name in the selected store, then filters results by category, price and sort order.
- **All apps** loads one page at a time for the selected headset, with 20, 50, 100 or all items per page. Category, price and sort filters are applied by the API, the next page is prefetched near the end of the current page, and every column header sorts the list.
- **Favorites** keeps saved apps in this browser together with their region and device, then shows region, version, price and the current filters in list, grid or compact views.
- **App details** shows the store metadata, supported headsets, screenshots and download panel for the selected region and device. Apps listed only for another headset still open from search.

On the China storefront, JigSpace and WPS Office stay in the first and third recommendation slots; the middle card switches between **PICO TV** on PICO Space Pro and **PICO Video** on other headsets.

![Search page with category, price and sort menus](assets/screenshots/website-search-filters-en.webp)

![All apps page with category, price and sort filters](assets/screenshots/website-all-apps-filters-en.webp)

![Favorites page with saved apps, region filters and view controls](assets/screenshots/website-favorites-en.webp)

<a id="player-guide"></a>

## Download and install

You’ll need a **PICO global account**. Don’t have one? [Register on PICO’s website](https://sso-global.picoxr.com/) by choosing **Sign Up**, then return here to sign in.

The [installation guide](https://pico.kanglives.top/en/guides/install-global-apps/) covers account registration, downloading, installing, and common questions. For apps that use PICO accounts, follow the [global sign-in guide](https://pico.kanglives.top/en/guides/international-sign-in/). The [technical guide](https://pico.kanglives.top/en/guides/how-adaptation-works/) explains how adaptation works.

App availability depends on your account’s region. For paid apps, purchase them in PICO Store before downloading.

### 1. Download from the website

1. Open the [VRChat](https://pico.kanglives.top/en/apps/vrchat/) or [YouTube VR](https://pico.kanglives.top/en/apps/youtube-vr/) page, or [search for another app](https://pico.kanglives.top/en/).
2. In **Web download**, enter your PICO account email, choose **Send code**, then enter the code from your inbox and choose **Sign in**.
3. For a free app you haven’t added to your account yet, choose **Get free app**.
4. Choose **Download APK**. Once it finishes, install the file on your headset using its APK installer or ADB.

If the email hasn’t arrived, check your spam folder and confirm you entered the email used for your PICO global account.

**China store.** The web download panel has a **Global / China** switch. Choose **China** to search the China store (`appstore-cn.picoxr.com`) and sign in with a China mobile number: enter the number (the country code defaults to 86), choose **Send code**, then enter the SMS code and choose **Sign in**. Searching and viewing app details works without signing in; downloading requires a China sign-in. Global (email) and China (mobile) sessions are stored separately, so you can remain signed in to both and each download is authorized against its own region. Don't have a China account yet? Register first on the [official PICO passport site](https://sso.picoxr.com/passport).

![Web download panel with app version, file size and download buttons](assets/screenshots/web-download-en.webp)

### 2. Install directly on your PICO VR headset (Recommended — 2 standalone editions)

Browse both storefronts, stay signed in to China and Global accounts simultaneously, purchase paid apps in the web store, and detect/install updates for locally installed apps directly inside your headset. Download the APK matching your headset from the [latest release](https://github.com/lumia1998/pico-store-lab/releases/latest):

| Edition | Target Headset / OS | Package Name | UI & Rendering | Download |
| --- | --- | --- | --- | --- |
| **PSP Edition** ([docs](apps/spatial/README.md)) | PICO Space Pro (PICO OS 6 / Android 15+, `minSdk 35`) | `dev.nkanf.picostore.spatial` | PICO Spatial SDK `6.3.4` + pure SpatialUI glass panels & hover feedback | [pico-store-psp-os6-v0.1.1.apk](https://github.com/lumia1998/pico-store-lab/releases/latest/download/pico-store-psp-os6-v0.1.1.apk) |
| **P4 Series Edition** ([docs](apps/p4-series/README.md)) | PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5 / Android 10+, `minSdk 29`) | `dev.nkanf.picostore.p4` | **Zero-blur** dark widescreen 2D UI with minimal GPU overhead | [pico-store-p4-series-os5-v0.1.1.apk](https://github.com/lumia1998/pico-store-lab/releases/latest/download/pico-store-p4-series-os5-v0.1.1.apk) |

**Highlights:**

- **Simultaneous dual-region login & instant switching**: China and Global sessions are stored independently with AndroidKeyStore (AES-256-GCM). Switch between **China / Global** storefronts and target headset profiles without signing out.
- **Native OTP + Official Web SSO fallback**: Global supports native email OTP; China supports native SMS OTP plus one-click built-in official WebView SSO when risk control (error 7 / 16) triggers, capturing and verifying the session automatically.
- **Web store purchase for paid apps**: Paid unowned apps open the official web store inside an embedded cookie-synced window, with an external browser-only fallback (avoiding China native store App-Link hijacking) and automatic ownership refresh upon returning.
- **Cross-region local app update center**: Scans installed third-party apps on the headset, queries both China and Global catalogs for newer versions, and updates them with one click.
- **Global search web mirror**: Enabled by default on Global search (toggleable in the Discover bar) so headsets on Mainland China IPs without VPN still see the full overseas search results (e.g., Epic Roller Coasters VR), with automatic fallback to authenticated PICO search.
- **Built-in self-updater with Mainland China acceleration**: Silently checks for new client releases on startup and offers one-click in-app upgrade in the Updates tab via multi-tier CDNs (`jsDelivr`, `gh-proxy.com`, `ghfast.top`, `hk.gh-proxy.com`, `v6.gh-proxy.com`, plus GitHub direct fallback) with mandatory **SHA-256 + APK archive** verification.
- **Hardened APK download & integrity checks**: Forces `Accept-Encoding: identity`, retries truncated HTTP `Content-Length` transfers, verifies real `ZipFile` + `AndroidManifest.xml` readability (tolerating stale PICO CDN metadata instead of false-failing as corrupted), checks free storage before downloading, writes with `fd.sync()` + atomic rename, and removes strict metadata package-name binding on `PackageInstaller` sessions.

**Installation & Usage:**

1. **Install the matching APK** via your headset's file manager or ADB:
   ```sh
   adb devices                                      # accept the USB debugging prompt in the headset
   # PICO Space Pro (PICO OS 6)
   adb install -r pico-store-psp-os6-v0.1.1.apk
   # PICO 4 / 4 Pro / 4 Ultra / Neo3 (PICO OS 5)
   adb install -r pico-store-p4-series-os5-v0.1.1.apk
   ```
2. **Launch** the app from **Unknown Sources** in your headset's app library.
3. **Sign in to both regions simultaneously**:
   - Open the **Accounts** tab.
   - **Global account**: enter your PICO Global email → tap **Send code** → enter the verification code and sign in (official Web SSO is also supported).
   - **China account**: enter your mobile number and SMS code; if PICO risk control (error 7 / 16) blocks direct SMS login, tap **Official Web SSO Login** to complete verification inside the built-in official page and auto-capture the session.
   - China and Global sessions are stored independently and stay active at the same time.
4. **Switch regions, headset profiles, search & favorite**:
   - Use the top bar to switch between **China / Global** storefronts and target headset catalogs (`PICO Space Pro`, `PICO 4 Ultra`, `PICO 4 Pro`, `PICO 4`, `Neo3`).
   - Filter by keyword and **All / Free / Paid** price; bookmarked apps from both regions appear in **Favorites**.
5. **Download, install & purchase paid apps**:
   - **Free / owned apps**: open the detail view and tap **Get & Install** (grant install-unknown-apps permission when prompted). The app downloads, verifies archive integrity, and launches the system installer.
   - **Paid unowned apps**: tap **Purchase on Web Store** to open the embedded cookie-synced official web store (or use **Open in System Browser** to avoid China native store App-Link hijacking). Ownership refreshes automatically when you return.
6. **Check & update locally installed apps**:
   - Open the **Updates** tab and tap **Scan Updates** to match installed third-party apps across both China and Global storefronts and update them in one click.

> **Fallback when an app cannot be downloaded or installed**:
> If a specific app fails to download/install inside the VR client (for example due to risk control, regional restrictions, or requiring Matrix sign-in adaptation), please visit the original upstream web storefront at **[https://pico.kanglives.top/en/](https://pico.kanglives.top/en/)** to download the APK and install it via your headset's file manager or ADB.

#### UI Gallery — PSP Edition (PICO Space Pro / PICO OS 6 Spatial Glass)

| China Discover | Free Filter | App Detail |
| --- | --- | --- |
| ![PSP China Discover](assets/screenshots/vr/01_cn_discover.webp) | ![PSP Free Filter](assets/screenshots/vr/02_cn_free_filter.webp) | ![PSP App Detail](assets/screenshots/vr/03_app_detail.webp) |

| Quick Login Prompt | Global Discover | Cross-Region Favorites |
| --- | --- | --- |
| ![PSP Quick Login](assets/screenshots/vr/04_quick_login_dialog.webp) | ![PSP Global Discover](assets/screenshots/vr/05_global_discover.webp) | ![PSP Favorites](assets/screenshots/vr/06_favorites.webp) |

| Cross-Region Updates Center | Dual-Region Accounts | China Built-in Web SSO |
| --- | --- | --- |
| ![PSP Updates Center](assets/screenshots/vr/07_updates_center.webp) | ![PSP Dual Accounts](assets/screenshots/vr/08_dual_accounts.webp) | ![PSP China Web SSO](assets/screenshots/vr/09_cn_official_web_sso.webp) |

#### UI Gallery — P4 Series Edition (PICO 4 / 4 Pro / 4 Ultra / Neo3 Zero-Blur)

| China Discover (Zero-Blur Dark) | Global Discover |
| --- | --- |
| ![P4 China Discover](assets/screenshots/vr/10_p4_cn_discover.webp) | ![P4 Global Discover](assets/screenshots/vr/11_p4_global_discover.webp) |

| Dual-Region Accounts | Cross-Region Updates Center |
| --- | --- |
| ![P4 Dual Accounts](assets/screenshots/vr/12_p4_dual_accounts.webp) | ![P4 Updates Center](assets/screenshots/vr/13_p4_updates_center.webp) |

### 3. Desktop app for Windows, macOS, and Linux

Download the installer for your computer and open **PICO Store Lab** to search, sign in, and download apps.

| System  | x64 / Intel                                                                                                             | ARM64 / Apple silicon                                                                                                       |
| ------- | ----------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| Windows | [Windows x64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-windows-x64.exe)  | [Windows ARM64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-windows-arm64.exe)  |
| macOS   | [macOS x64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-macos-x64.dmg)      | [macOS ARM64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-macos-arm64.dmg)      |
| Linux   | [Linux x64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-linux-x64.AppImage) | [Linux ARM64](https://github.com/nkanf-dev/pico-store-lab/releases/latest/download/pico-store-desktop-linux-arm64.AppImage) |

- **Windows:** Run the installer, then open the app from the Start menu.
- **macOS:** Open the DMG and drag the app into Applications.
- **Linux:** Allow the AppImage to run as a program in its file properties, then double-click to open it.

Choose an app, sign in to your PICO global account, click **Download APK**, and choose a save location. Install the downloaded APK using your headset’s installer or ADB.

Use **Check for updates** in the desktop window or Android account menu to find a newer version.

### 4. Python command line

Requires Python 3.11 or later. First create and activate a virtual environment, then install the CLI:

```sh
python3 -m venv .venv
. .venv/bin/activate                       # Windows PowerShell: .venv\Scripts\Activate.ps1
python -m pip install pico-store-lab
```

Run the commands below inside this activated environment.

**Sign in with your global account.** Send a one-time code to your email, then exchange the code you receive for a session:

```sh
pico-store-py send-code --email you@example.com
pico-store-py login --email you@example.com
```

**Search and inspect apps.** Find apps and view one app's details. To look up only free apps or only paid apps separately, add `--price free` or `--price paid` respectively (works in either region):

```sh
pico-store-py search 'YouTube VR'
pico-store-py search VRChat --price free
pico-store-py status --item-id 7270207384512020485 --package com.google.android.apps.youtube.vr.pico
```

**Download and install.** Pick an output filename that does not exist yet, then install the APK on your headset with its installer or ADB. Use `logout` to clear the saved session when you are done:

```sh
pico-store-py download --item-id 7270207384512020485 --package com.google.android.apps.youtube.vr.pico --output ./selected-app.apk
adb install -r ./selected-app.apk
pico-store-py logout
```

Run `pico-store-py --help` for every option, or read the [Python guide](packages/python/README.md).

To localize the interface, add `--locale zh-CN`; it translates help (including each subcommand's `--help`), the hidden verification-code prompts, validation errors and result messages into Simplified Chinese, for example `pico-store-py --locale zh-CN --region cn search AeriPane`. The locale changes interface language only and never switches the store region.

To narrow search results, add `--price free` or `--price paid`, for example `pico-store-py --region cn search 视频 --price free`. The filter applies to the current search page.

The Python CLI also supports the China store. Searching and app details work anonymously with `--region cn`: Global and China sessions are stored separately; omit `--region` to use the global store.

```sh
pico-store-py --region cn search AeriPane
pico-store-py --region cn download --item-id 7680447105202274345 --package com.aeripane.pico --output ./AeriPane.apk
```

The reliable way to sign in to a China account is `login-window` (alias `login-gui`). It opens PICO's official sign-in page in a dedicated browser window, lets that page run its own device-fingerprint and verification checks (including any slider), closes the window automatically after you sign in, verifies the session against the account service, and saves that region's sign-in:

```sh
pico-store-py --region cn login-window
```

Sign in with your phone number and SMS code inside the official window. Need a China account? [Register with PICO](https://sso.picoxr.com/passport/) first. A Chromium-based browser must be installed; Microsoft Edge and Google Chrome are detected first, and other Chromium-family browsers (Brave, Vivaldi, Opera, Arc, Thorium, and similar) are used as fallbacks. The window uses an isolated temporary profile, so your normal browser profile and cookies are never touched. Closing the window before signing in cancels the command.

> The command-line SMS flow (`pico-store-py --region cn send-code --mobile ...` followed by `login --mobile ...`) calls the account API directly and may be rejected by PICO's device risk control (for example error 7), because a command-line client cannot run the official device-registration and risk SDKs that the app and the official web page use. It is retained for compatibility, but `login-window` is the recommended path.

Global and China sign-ins stay separate; omit `--region` to continue using the global store. See the [Python guide](packages/python/README.md) for more options.

## For developers

PICO Store Lab includes SDKs for searching apps, retrieving app details, email sign-in, and downloads. See each package’s README for examples and configuration.

| Component                               | Description                                          | Install                                     |
| --------------------------------------- | ---------------------------------------------------- | ------------------------------------------- |
| [TypeScript SDK](packages/ts/README.md) | Node.js client and the SDK used by the website       | `npm install @nkanf-dev/pico-store-sdk`     |
| [Python SDK](packages/python/README.md) | Python client and CLI                                | `pip install pico-store-lab`                |
| [Rust SDK](packages/rust/README.md)     | Rust client used by the desktop app                  | `cargo add pico-store-lab`                  |
| [Kotlin SDK](packages/kotlin/README.md) | Kotlin client used by the Android app                | —                                           |
| [Website](apps/website)                 | Chinese and English app catalog and web downloads    | —                                           |
| [Desktop app](apps/desktop-rs)          | Native GPUI desktop app                              | `cargo install pico-store-desktop --locked` |
| [PSP VR app (PICO OS 6)](apps/spatial/README.md) | Pure SpatialUI dual-region store app for PICO Space Pro | [Release APK](https://github.com/lumia1998/pico-store-lab/releases/latest) |
| [P4 Series VR app (PICO OS 5)](apps/p4-series/README.md) | Zero-blur dual-region store app for PICO 4 / 4 Pro / 4 Ultra / Neo3 | [Release APK](https://github.com/lumia1998/pico-store-lab/releases/latest) |
| [Legacy Android app](apps/android) | Upstream Android phone/headset client (retained untouched) | — |

### Local development

Clone the repository and run the commands for the component you want to work on:

```sh
git clone https://github.com/lumia1998/pico-store-lab.git
cd pico-store-lab

# PSP VR app (PICO OS 6) — JDK 21, Android SDK 35, PICO Spatial SDK 6.3.4
cd apps/spatial
./gradlew testDebugUnitTest assembleDebug

# P4 Series VR app (PICO OS 5) — JDK 21, Android SDK 35 (minSdk 29)
cd apps/p4-series
./gradlew testDebugUnitTest assembleDebug

# TypeScript SDK and website — Node.js 25+
npm ci
npm run build:ts
node apps/website/src/dev.js                 # http://127.0.0.1:8787

# Python SDK — Python 3.11+
python3 -m pip install -e packages/python
pico-store-py --help

# Rust SDK and desktop app — Rust stable
cargo run -p pico-store-desktop

# Kotlin SDK and legacy Android app — Java 17, Android SDK 37
cd apps/android
./gradlew assembleDebug
```

The VR builds are saved to `apps/spatial/app/build/outputs/apk/debug/app-debug.apk` and `apps/p4-series/app/build/outputs/apk/debug/app-debug.apk`.

See [Contributing](CONTRIBUTING.md) for development and test instructions, [Releasing](RELEASING.md) for deployment and publishing, and [Security](SECURITY.md) to report a vulnerability.

## License

[MIT](LICENSE). PICO Store Lab is an independent community project and is not affiliated with PICO.
