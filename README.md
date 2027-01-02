# BetterTube

**BetterTube** is a fast, ad-free Android app for searching, streaming, and downloading videos, music, photos, GIFs, and multi-image carousels from **YouTube, YouTube Music, Instagram, TikTok, and 28+ platforms** — with offline playback, a PIN/biometric-encrypted Vault, a native Kotlin extraction engine, and built-in updates.

[![Build & Release](https://github.com/weroperking/BetterTube/actions/workflows/release.yml/badge.svg)](https://github.com/weroperking/BetterTube/actions/workflows/release.yml)
[![Engine CI](https://github.com/weroperking/BetterTube/actions/workflows/engine-ci.yml/badge.svg)](https://github.com/weroperking/BetterTube/actions/workflows/engine-ci.yml)
[![Platform: Android](https://img.shields.io/badge/platform-Android%207.0%2B-brightgreen.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-blue.svg)](https://kotlinlang.org)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue.svg)](LICENSE)
[![Install with Obtainium](https://img.shields.io/badge/Install%20with-Obtainium-FFC800?style=for-the-badge)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/weroperking/BetterTube)

---

## Table of Contents

- [For Users](#for-users)
  - [What's New in v1.4.6](#whats-new-in-v146)
  - [Core Features](#core-features)
  - [Supported Platforms](#supported-platforms)
  - [Screenshots](#screenshots)
  - [Download & Install](#download--install)
  - [Updating BetterTube](#updating-bettertube)
  - [Private Vault & Privacy](#private-vault--privacy)
  - [FAQ & Troubleshooting](#faq--troubleshooting)
- [For Developers](#for-developers)
  - [Tech Stack & Architecture](#tech-stack--architecture)
  - [Repository Layout](#repository-layout)
  - [Prerequisites](#prerequisites)
  - [Build & Test](#build--test)
  - [CI & Release](#ci--release)
  - [Coding Standards](#coding-standards)
  - [Contributing & Documentation](#contributing--documentation)
- [License](#license)

---

# For Users

## What's New in v1.4.6

- **Fresh interactive welcome experience:** the mascot glides to center, pulses a glow ring, and launches a burst of supported-platform and download icons before entering the app.
- **Cleaner update screen:** the update flow now features the BetterTube mascot and a clear **New update** headline instead of GitHub commit/release clutter.
- **Safer update downloads:** every downloaded update APK is also saved to your public **Downloads** folder as `BetterTube-vX.Y.Z.apk`, so you can install it later from any file manager if you dismiss the installer or the app is interrupted.
- **Decluttered About screen:** app version, package name, updater controls, native engine, and yt-dlp now live inside one polished **Updates & components** bottom sheet.
- **UI reliability:** fixed clipped empty-state actions on short screens and improved lazy-list scrolling in the Music feed.
- **Version:** 1.3.2 (versionCode 10302).

## Core Features

- **28+ platforms with native extraction:** YouTube, YouTube Music, Instagram, TikTok, Facebook, X (Twitter), Pinterest, Reddit, SoundCloud, Vimeo, Twitch, Dailymotion, Threads, Snapchat, Bluesky, OK.ru, Kwai, Streamable, Telegram, Bandcamp, Mixcloud, Tumblr, and more.
- **FastInnerTube feed engine:** fast YouTube subscription, trending, and Music feeds with rate-limit handling, search caching, and direct audio fallback.
- **Quality picker & format control:** choose quick music/video presets (M4A, MP3, 360p, 720p) or open **More formats** for full quality lists and subtitles.
- **Playlist & batch downloads:** import playlists (including MetroList), select tracks, and download in queue with live progress.
- **In-app browser media sniffer:** capture video/audio streams from login-protected or unsupported pages inside the built-in browser.
- **Offline library & player:** play downloaded video and audio offline with subtitles, playback speed, queue controls, and a full-screen media viewer.
- **Encrypted Vault:** hide private videos, music, and photos behind a 4-digit PIN and optional biometrics, with encrypted backup/restore and direct **Lock into Vault** sharing.
- **Recover Deleted:** 30-day trash for accidentally deleted media.
- **Multi-image carousel & GIF support:** browse and download carousels, TikTok photo modes, and animated GIFs.
- **Built-in updater:** release checks, full-screen update prompt, progress, install-permission handling, and public-Downloads APK fallback.
- **Zero ads, no personal data:** no paywalls or ads, and no PostHog API keys packaged in the APK. Uses always-on, anonymous batched telemetry packets (events, 60-second KPI rollups, operation traces, scrubbed error logs, and sanitized crashes) sent through BetterTube's ingestion proxy to PostHog Cloud using a random install ID—never linked to your YouTube account, cookies, URLs, titles, or Vault. All client telemetry code lives in `TelemetrySchema.kt`, `TelemetryPacket.kt`, `TelemetryPacketTransport.kt`, and `BetterTubeTelemetry.kt` for full open-source inspection.

## Supported Platforms

YouTube · YouTube Music · Instagram · TikTok · Facebook · X (Twitter) · Pinterest · Reddit · SoundCloud · Vimeo · Twitch · Dailymotion · Threads · Snapchat · Bluesky · OK.ru · Kwai · Streamable · Telegram · Bandcamp · Mixcloud · Tumblr · and more.

## Screenshots

All screenshots below are from the current BetterTube UI (`docs/screenshots`).

| | | |
|:---:|:---:|:---:|
| [<img src="docs/screenshots/screenshot_1.png" width="220" alt="Welcome screen">](docs/screenshots/screenshot_1.png) | [<img src="docs/screenshots/screenshot_2.png" width="220" alt="Home and Search tab">](docs/screenshots/screenshot_2.png) | [<img src="docs/screenshots/screenshot_3.png" width="220" alt="YouTube feed">](docs/screenshots/screenshot_3.png) |
| **Welcome** — mascot intro and Get started | **Search & Home** — paste any link or search | **YouTube feed** — subscriptions and discovery |
| [<img src="docs/screenshots/screenshot_4.png" width="220" alt="Music search and quick quality picker">](docs/screenshots/screenshot_4.png) | [<img src="docs/screenshots/screenshot_5.png" width="220" alt="Download started dialog">](docs/screenshots/screenshot_5.png) | [<img src="docs/screenshots/screenshot_6.png" width="220" alt="Downloading task details sheet">](docs/screenshots/screenshot_6.png) |
| **Music search** — quick audio/video picker | **Download started** — background download confirmation | **Active download** — live progress, pause, and cancel |
| [<img src="docs/screenshots/screenshot_7.png" width="220" alt="Video quality picker">](docs/screenshots/screenshot_7.png) | [<img src="docs/screenshots/screenshot_8.png" width="220" alt="Play tab with active download">](docs/screenshots/screenshot_8.png) | [<img src="docs/screenshots/screenshot_9.png" width="220" alt="Audio playback screen">](docs/screenshots/screenshot_9.png) |
| **Quality picker** — choose music, video, or more formats | **Play tab** — downloads and saved library | **Audio playback** — offline player with speed and sleep timer |
| [<img src="docs/screenshots/screenshot_10.png" width="220" alt="Vault setup screen">](docs/screenshots/screenshot_10.png) | [<img src="docs/screenshots/screenshot_11.png" width="220" alt="Vault library screen">](docs/screenshots/screenshot_11.png) | [<img src="docs/screenshots/screenshot_12.png" width="220" alt="More platforms top section">](docs/screenshots/screenshot_12.png) |
| **Vault setup** — PIN and encrypted backup | **Vault library** — private media, hidden from Play | **More platforms** — YouTube, Instagram, TikTok, Twitch, Vimeo |
| [<img src="docs/screenshots/screenshot_13.png" width="220" alt="More platforms lower section">](docs/screenshots/screenshot_13.png) | [<img src="docs/screenshots/screenshot_14.png" width="220" alt="Full-screen media viewer">](docs/screenshots/screenshot_14.png) | [<img src="docs/screenshots/screenshot_15.png" width="220" alt="Playlist info fetch sheet">](docs/screenshots/screenshot_15.png) |
| **More platforms** — Streamable, Facebook, X, Reddit, Telegram | **Media viewer** — full-screen in-app viewer | **Playlist import** — fetching playlist metadata |
| [<img src="docs/screenshots/screenshot_16.png" width="220" alt="Playlist download selection">](docs/screenshots/screenshot_16.png) | [<img src="docs/screenshots/screenshot_17.png" width="220" alt="Play tab with queue and downloaded library">](docs/screenshots/screenshot_17.png) | |
| **Playlist download** — select items and batch download | **Play queue** — active queue and completed library | |

## Download & Install

1. **Obtainium (recommended):** install BetterTube and receive automatic updates directly from GitHub releases. Tap the **Install with Obtainium** badge at the top.
2. **Direct APK:** open the [Releases](https://github.com/weroperking/BetterTube/releases) page and download the APK for your device:
   - `BetterTube-armv8-<version>.apk` — 64-bit ARM (most modern Android phones)
   - `BetterTube-armv7-<version>.apk` — 32-bit ARM (older devices)
   - `BetterTube-universal-<version>.apk` — universal build for all architectures

**Requirements:** Android 7.0 (API 24) or newer. Allow installation from your browser or file manager when Android asks. BetterTube does not require an account or root access.

## Updating BetterTube

- When a new release is available, BetterTube opens the full-screen **New update** screen and shows the version, highlights, and download progress.
- The app downloads the update, then opens the Android package installer. If you have not allowed **Install unknown apps** for BetterTube, Android sends you to the matching settings screen.
- Once downloaded, the APK is also copied to your public **Downloads** folder as `BetterTube-vX.Y.Z.apk`. If you dismiss the installer, miss the prompt, or the app closes during the update, open **Files → Downloads** (or any file manager) and tap that APK to install the update without downloading it again.
- You can also trigger an update check from **Settings → About → Updates & components**.

## Private Vault & Privacy

- **Vault:** media locked in Vault is stored encrypted and hidden from the Play tab and gallery. Set a 4-digit PIN and optionally enable biometric unlock. Encrypted backups can be exported and restored from the Vault screen.
- **Recover Deleted:** deleted library items stay recoverable for 30 days before permanent removal.
- **Local-first:** download history, settings, cookies, and saved media stay on your device unless you choose to share or export them.
- **Permissions:** network access for searching/downloading, notifications for download progress (Android 13+), biometrics for Vault, and install-packages permission only for in-app updates. No contacts, location, camera, or advertising permissions are requested.

## FAQ & Troubleshooting

**A download failed or a site changed — what now?**
Open the item's details in the Play tab or retry from the source page. BetterTube falls back between native extractors and yt-dlp, and the in-app browser can capture streams from login-protected pages.

**The update installer disappeared before I tapped Install.**
Open your file manager and check **Downloads** for `BetterTube-vX.Y.Z.apk`. Tap it to install. You can also trigger the update again from **Settings → About → Updates & components**.

**Where are my downloads saved?**
Media downloads are saved under BetterTube's app storage and managed in the **Play** tab. Update APKs are saved in the public **Downloads** folder.

**Vault PIN forgotten?**
Vault data is encrypted; use **Forgot password?** on the Vault screen to reset the Vault and restore from an encrypted backup if you created one.

**A platform stopped working.**
Update the extraction engine from **Settings → About → Updates & components → Update yt-dlp**, then retry. If the issue persists, report it from the in-app feedback options.

---

# For Developers

## Tech Stack & Architecture

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3, Navigation Compose
- **Architecture:** MVVM with Coroutines, `StateFlow`, and Koin dependency injection
- **Media engine:** custom Kotlin extractors + `youtubedl-android` (`yt-dlp`), FFmpeg, aria2c, and OkHttp parallel range downloads
- **Storage & networking:** Room, MMKV, OkHttp, Coil, Kotlin Serialization
- **Testing:** JUnit + Robolectric + Compose UI tests

## Repository Layout

```text
app/
  src/main/java/com/bettertube/app/
    data/        # Feed engines, catalog, repositories, caches
    database/    # Room database, DAOs, backup helpers
    download/    # Task models, downloader V2, task factory
    ui/          # Compose shell, pages, components, theme
    util/        # Extractors, update flow, vault crypto, preferences
    work/        # WorkManager jobs
  src/main/res/  # Strings (values/ + localized values-*), drawables, xml
  src/test/      # Robolectric and Compose contract tests
.github/         # CI engines, release workflow, contribution templates
.agents/         # Product/growth brief for agent context
docs/            # Screenshots and project documentation
```

## Prerequisites

- **JDK 21** (matches CI and `setup-java@v4` config)
- **Android SDK platform 36** and **build-tools 36.0.0**
- Gradle wrapper **9.3.1** (included)
- A local Android SDK path via `ANDROID_HOME` or `local.properties` (`sdk.dir=...`)
- For local debug APK builds, a debug keystore at the repository root (`debug.keystore`, git-ignored). If missing, generate one:

```bash
keytool -genkeypair -v -storetype PKCS12 \
  -keystore debug.keystore -storepass android -alias androiddebugkey \
  -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

## Build & Test

```bash
# Clone
git clone https://github.com/weroperking/BetterTube.git
cd BetterTube

# Unit / Compose tests (what CI runs)
./gradlew :app:testDebugUnitTest --no-daemon

# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDebug --no-daemon

# Compile only (fast feedback)
./gradlew :app:compileDebugKotlin --no-daemon
```

Release APK builds use a keystore from environment variables:

```bash
export KEYSTORE_PATH="$PWD/upload-keystore.jks"
export STORE_PASSWORD="<store-password>"
export KEY_PASSWORD="<key-password>"
./gradlew :app:assembleRelease --no-daemon
```

Do **not** edit the signing configuration blocks in `app/build.gradle.kts`; they are required for AI Studio and release signing. Never commit `debug.keystore`, `*.jks`, `.env`, `local.properties`, or secrets.

## CI & Release

- **Engine CI (`engine-ci.yml`):** validates the 28-platform catalog, runs extractor self-tests and stress tests via `.github/ci/run_engine_matrix.py`, then runs `./gradlew :app:testDebugUnitTest --no-daemon` on JDK 21 + Android SDK 36.
- **Release (`release.yml`):** generates or uses the release keystore and builds signed release APKs (split armv8/armv7 + universal).
- **Versioning:** `versionName` / `versionCode` defaults live in `app/build.gradle.kts` and can be overridden by `RELEASE_VERSION_NAME` / `RELEASE_VERSION_CODE` build properties or environment variables used by CI.

### Manual workflow checks

```bash
python3 .github/ci/run_engine_matrix.py --validate-only
python3 .github/ci/run_engine_matrix.py --self-test
python3 .github/ci/run_engine_matrix.py --stress-test --stress-concurrency 28 --stress-iterations 4
```

## Coding Standards

- **Compose:** stateless screens with explicit callbacks; hoist state; use `collectAsStateWithLifecycle`; avoid blocking work on the main thread; keep touch targets at least 48dp and preserve accessibility semantics.
- **Strings & localization:** all user-facing copy must use `stringResource(...)` and live in `app/src/main/res/values/strings.xml` (add translations where practical). Do not hardcode UI text.
- **Theme:** use `MaterialTheme.colorScheme` and `MaterialTheme.betterTubeColors`; never hardcode colors or bypass the orange/amber BetterTube identity in `ui/theme/Theme.kt`.
- **Tests & contracts:** preserve existing `Modifier.testTag(...)` contracts unless the change intentionally updates tests. Add or update Robolectric/Compose tests for every bug fix. Never weaken tests to hide a bug.
- **Update flow:** keep the public Downloads APK copy working (MediaStore on Android 10+ with direct-file fallback) and keep the private FileProvider install path intact.
- **Data & network:** run I/O on `Dispatchers.IO`, handle failures honestly, never log secrets, and avoid adding unnecessary dependencies.

## Contributing & Documentation

- **Agents / AI contributors:** read [AGENTS.md](AGENTS.md) first — it covers code rules, testing, and PR style from the first line to the pull request.
- **Human contributors:** see [CONTRIBUTING.md](CONTRIBUTING.md) for setup, branch/commit conventions, and the pull-request checklist.
- **Code of Conduct:** [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)
- **Security policy:** [SECURITY.md](SECURITY.md)
- **Product/growth brief:** [.agents/growth-brief.md](.agents/growth-brief.md)
- **Pull-request template:** [.github/PULL_REQUEST_TEMPLATE.md](.github/PULL_REQUEST_TEMPLATE.md)

---

## License

BetterTube is free and open-source software licensed under the **GNU General Public License v3.0 (GPLv3)**. See [LICENSE](LICENSE) for details.
