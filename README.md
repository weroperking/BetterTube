# BetterTube

A fast, dark-mode Android app for searching, streaming, and saving videos, music, photos, GIFs, and image carousels from YouTube and 16+ social platforms — with offline playback, a PIN-protected private vault, and automatic in-app updates.

[![Build & Release](https://github.com/weroperking/BetterTube/actions/workflows/release.yml/badge.svg)](https://github.com/weroperking/BetterTube/actions/workflows/release.yml)
[![Platform: Android](https://img.shields.io/badge/platform-Android%207.0%2B-brightgreen.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-blue.svg)](https://kotlinlang.org)
[![License: GPLv3](https://img.shields.io/badge/license-GPLv3-blue.svg)](LICENSE)

---

## What You Can Do with BetterTube

- **Search & Save Anything:** Search YouTube directly or paste/share a link from Instagram, TikTok, Pinterest, X, Bluesky, Facebook, Reddit, SoundCloud, and more.
- **Videos, Audio, Photos & GIFs:** Choose 4K/1080p/720p video, MP3/M4A audio, playlists, subtitles, or save photos, animated GIFs (with optional MP4-to-GIF conversion), and multi-image carousels from TikTok Photo Mode, Instagram, Pinterest, Bluesky, and X via a fast horizontal picker sheet.
- **Fast Hybrid Extraction:** Native HTTP/JSON extractors and metadata caching open image/carousel posts and direct media links in a fraction of a second, seamlessly backed by `yt-dlp`.
- **Built-in Browser Capture:** Open any login-protected page inside BetterTube's browser and grab playing video or audio streams directly.
- **Personalized YouTube & Music Feeds:** Link your YouTube account to access your subscriptions, playlists, and personalized music mixes.
- **Offline Library, Swipe Viewer & Private Vault:** Browse saved videos, music, and photos in a swipeable viewer, recover deleted files within 30 days, or lock private files behind a PIN and fingerprint/face unlock — including directly from your phone's Share menu using **Lock into Vault**.
- **Seamless In-App Updates:** When a new version drops, BetterTube downloads and installs the update right inside the app.

---

## Screenshots

| Home, Search & Platforms | Downloaded Library | Settings & Vault Tools |
|:---:|:---:|:---:|
| ![Home and Search](docs/screenshots/home-search.jpg) | ![Downloaded Library](docs/screenshots/downloaded-library.jpg) | ![Settings and Vault Tools](docs/screenshots/settings.jpg) |

---

## Supported Platforms

YouTube · YouTube Music · Instagram · TikTok · Facebook · X (Twitter) · Pinterest · Reddit · SoundCloud · Vimeo · Twitch · Dailymotion · Threads · Snapchat · Bluesky · OK.ru · Kwai

---

## Download & Install

1. Open the **[Releases](https://github.com/weroperking/BetterTube/releases)** page and select the latest version.
2. Expand **Assets** and download the APK for your phone:
   - **`BetterTube-armv8-<version>.apk`** — Best for most modern Android phones (64-bit ARM).
   - **`BetterTube-armv7-<version>.apk`** — For older 32-bit Android devices.
   - **`BetterTube-universal-<version>.apk`** — Works on every Android phone if you are unsure which to pick.
3. Open the downloaded `.apk` file on your phone. If Android asks, enable **Install unknown apps** for your browser or file manager.
4. Once installed, BetterTube will automatically notify and update you inside the app whenever new releases are published.

---

## Developer Guide

The sections below cover project architecture, local builds, automated CI/CD releases, and contributions.

### Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3
- **Architecture:** MVVM with `StateFlow` and Koin dependency injection
- **Media Engine:** `youtubedl-android` (`yt-dlp`), FFmpeg, aria2c, plus fast OkHttp native extractors for images, GIFs, and carousels
- **Storage & Networking:** Room, MMKV, OkHttp, Coil, Kotlin Serialization

### Build Locally

```bash
# Clone the repository
git clone https://github.com/weroperking/BetterTube.git
cd BetterTube

# Build a debug APK
./gradlew :app:assembleDebug
```

To build a release APK locally:

```bash
export KEYSTORE_PATH="$PWD/upload-keystore.jks"
export STORE_PASSWORD="<your-store-password>"
export KEY_PASSWORD="<your-key-password>"
./gradlew :app:assembleRelease
```

Compiled APKs are output to `app/build/outputs/apk/release/`.

### CI/CD & Releases

Automated builds live in [`.github/workflows/release.yml`](.github/workflows/release.yml) and run automatically on:

- **Pushes or merges to `main`** — auto-increments the patch version, compiles `armv7`, `armv8`, and `universal` APKs, signs and zipaligns them, tags the commit, and publishes a GitHub Release.
- **Version tags (`v*`)** — builds and publishes a release matching the pushed tag (for example `v1.2.0`).
- **Pull requests to `main`** — builds and verifies release artifacts without creating a release.
- **Manual workflow dispatch** — run from the **Actions** tab with an optional custom version input.

To trigger a specific version release manually via Git:

```bash
git tag -a v1.2.0 -m "Release 1.2.0"
git push origin v1.2.0
```

Release notes are generated automatically from commit history between tags.

### Contributing

1. Fork the repository and create a feature branch from `main`.
2. Make your changes and run `./gradlew :app:assembleDebug` to verify the build passes.
3. Open a Pull Request against `main`.

> Please keep per-architecture native `.so` packaging in mind when updating `youtubedl-android`, FFmpeg, or aria2c dependencies.

### License

This project is licensed under the GNU General Public License v3.0 (GPLv3). See [LICENSE](LICENSE) for details.
