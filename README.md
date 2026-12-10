# BetterTube

A fast, feature-rich Android app (Kotlin + Jetpack Compose) for searching, streaming, and saving videos, music, photos, GIFs, and multi-image carousels from YouTube and 28+ platforms — featuring offline playback, a PIN/biometric-protected private vault, FastInnerTube feed engine, direct audio fallbacks, and automatic in-app updates.

[![Build & Release](https://github.com/weroperking/BetterTube/actions/workflows/release.yml/badge.svg)](https://github.com/weroperking/BetterTube/actions/workflows/release.yml)
[![Platform: Android](https://img.shields.io/badge/platform-Android%207.0%2B-brightgreen.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-blue.svg)](https://kotlinlang.org)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue.svg)](LICENSE)
[![Install with Obtainium](https://img.shields.io/badge/Install%20with-Obtainium-FFC800?style=for-the-badge)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/weroperking/BetterTube)

---

## What's New in v1.2.5 & Core Features

- **Expanded Platform Catalog & Native Extractors:** High-performance native extraction engine supporting 28+ platforms including YouTube, YouTube Music, Instagram, TikTok, Facebook, X, Pinterest, Reddit, SoundCloud, Bluesky, Threads, Snapchat, Kwai, and more.
- **FastInnerTube Feed Engine:** Lightning-fast YouTube subscription, trending, and music feeds with robust rate-limit handling (429 mitigation) and search caching.
- **Direct YouTube Audio Stream Fallback:** Instant audio extraction and playback fallback support for offline and background listening.
- **Vault Sharing & Security:** Lock downloaded media and files into a PIN and fingerprint/face unlock protected vault, with direct sharing support via **Lock into Vault**.
- **Multi-Image Carousel & GIF Downloader:** Seamlessly browse and download multi-image carousels, TikTok photo modes, animated GIFs, and videos via a horizontal picker sheet.
- **In-App Browser Media Sniffer:** Sniff and capture video/audio streams directly from login-protected web pages.
- **Automatic In-App Updates & OTA Dialog:** Built-in OTA updater and seamless version transitions.

---

## Supported Platforms

YouTube · YouTube Music · Instagram · TikTok · Facebook · X (Twitter) · Pinterest · Reddit · SoundCloud · Vimeo · Twitch · Dailymotion · Threads · Snapchat · Bluesky · OK.ru · Kwai & more

---

## Download & Install

1. **Obtainium (Recommended):** Click the **Install with Obtainium** badge above to track and auto-update BetterTube directly from GitHub releases.
2. **Direct APK:** Open the **[Releases](https://github.com/weroperking/BetterTube/releases)** page and download the APK matching your device:
   - **`BetterTube-armv8-<version>.apk`** — 64-bit ARM (most modern Android phones).
   - **`BetterTube-armv7-<version>.apk`** — 32-bit ARM (older devices).
   - **`BetterTube-universal-<version>.apk`** — Universal build for all architectures.

---

## Tech Stack & Architecture

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3
- **Architecture:** MVVM with Coroutines, `StateFlow`, and Koin dependency injection
- **Media Engine:** `youtubedl-android` (`yt-dlp`), FFmpeg, aria2c, and fast OkHttp native extractors
- **Storage & Networking:** Room Database, MMKV, OkHttp, Coil, Kotlin Serialization

---

## Build Locally

```bash
# Clone the repository
git clone https://github.com/weroperking/BetterTube.git
cd BetterTube

# Build debug APK
./gradlew :app:assembleDebug
```

To build release APKs locally:
```bash
export KEYSTORE_PATH="$PWD/upload-keystore.jks"
export STORE_PASSWORD="<store-password>"
export KEY_PASSWORD="<key-password>"
./gradlew :app:assembleRelease
```

---

## Contributing & License

This project is licensed under the GNU General Public License v3.0 (GPLv3). See [LICENSE](LICENSE) for details.
