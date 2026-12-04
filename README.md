# BetterTube

BetterTube is a native Android app (Kotlin + Jetpack Compose) for downloading and playing media from YouTube and other platforms, built with `youtubedl-android`, ffmpeg, and aria2c.

[![Build & Release](https://github.com/weroperking/BetterTube/actions/workflows/release.yml/badge.svg)](https://github.com/weroperking/BetterTube/actions/workflows/release.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)
[![Platform: Android](https://img.shields.io/badge/platform-Android-brightgreen.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-blue.svg)](https://kotlinlang.org)

## Table of contents

1. [What gets released](#what-gets-released)
2. [Supported architectures](#supported-architectures)
3. [Download & install](#download--install)
4. [CI/CD overview](#cicd-overview)
5. [Required secrets](#required-secrets)
6. [Build locally](#build-locally)
7. [Releasing & announcements](#releasing--announcements)
8. [Contributing](#contributing)
9. [License](#license)

## What gets released

Every tagged release publishes **three optimized artifacts** to the GitHub Release page:

| Artifact | File name pattern | Purpose |
|----------|-------------------|---------|
| **ARMv7 APK** | `BetterTube-armv7-<version>.apk` | Standalone APK for 32-bit ARM devices (`armeabi-v7a`). |
| **ARMv8 APK** | `BetterTube-armv8-<version>.apk` | Standalone APK for 64-bit ARM devices (`arm64-v8a`). |
| **Universal APK** | `BetterTube-universal-<version>.apk` | Single APK containing all native architectures. |

All APKs are **signed with the release keystore**, **zipaligned**, and **verified** with `apksigner`.

## Supported architectures

- `armeabi-v7a` (ARM V7, 32-bit)
- `arm64-v8a` (ARM V8 / arm64, 64-bit)
- Universal (all of the above in one APK)

## Download & install

1. Go to the **[Releases](https://github.com/weroperking/BetterTube/releases)** page.
2. Pick the latest release.
3. Download the file you want:
   - Sideloading on one phone → use the matching `.apk` (armv7 or armv8).
   - One APK for every device → use `BetterTube-universal-<version>.apk`.
4. On your Android device, enable **"Install from unknown apps"** for your browser/file manager, then open the downloaded APK.

> **Note:** Because this app uses foreground services, downloads, and biometrics, it requests the permissions declared in `AndroidManifest.xml` at runtime.

## CI/CD overview

The workflow lives at `.github/workflows/release.yml` and runs on:

- **Git tags** matching `v*` (e.g. `v1.0.1`) — creates a real GitHub Release.
- **Release published** events — re-builds and re-attaches assets.
- **`workflow_dispatch`** — manual trigger with an optional version input.

Each run:

1. Sets up JDK 17, Android SDK, and NDK.
2. Restores Gradle caches.
3. Prepares the release keystore (from `KEYSTORE_B64`, or generates a temporary CI keystore).
4. Prepares the `.env` file for the Secrets Gradle Plugin (from `ENV_FILE_B64`, if provided).
5. Builds `assembleRelease` (APKs for all architectures).
6. Signs, zipaligns, and verifies every APK.
7. Uploads the three APK artifacts to the GitHub Release.
8. Announces the release via release notes (and optionally a GitHub Discussion).

## Required secrets

Add these in **Settings → Secrets and variables → Actions**:

| Secret | Description | Required |
|--------|-------------|----------|
| `KEYSTORE_B64` | Base64-encoded release keystore (`.jks`/`.keystore`) | Optional* |
| `STORE_PASSWORD` | Keystore store password | Optional* |
| `KEY_PASSWORD` | Key password | Optional* |
| `KEY_ALIAS` | Key alias (default: `upload`) | Optional |
| `ENV_FILE_B64` | Base64-encoded `.env` file for build-time secrets | Optional |
| `GITHUB_DISCUSSION_CATEGORY` | GitHub Discussions category for announcements | Optional |

\* If `KEYSTORE_B64` is not set, the workflow generates a temporary self-signed upload keystore so the release build still works — but **for real distribution you must provide your own signing keystore** so users can update the app. Keep your keystore and passwords safe; never commit them to the repo.

## Build locally

```bash
# Clone
git clone https://github.com/weroperking/BetterTube.git
cd BetterTube

# Debug build (debug keystore, no secrets needed)
./gradlew :app:assembleDebug

# Release build (requires KEYSTORE_PATH / STORE_PASSWORD / KEY_PASSWORD env vars,
# or it falls back to the default ${rootDir}/upload-keystore.jks)
export KEYSTORE_PATH="$PWD/upload-keystore.jks"
export STORE_PASSWORD=<your-store-password>
export KEY_PASSWORD=<your-key-password>
./gradlew :app:assembleRelease

# Outputs
ls app/build/outputs/apk/release/        # universal .apk
```

## Releasing & announcements

1. Bump `versionCode` / `versionName` in `app/build.gradle.kts` if desired.
2. Commit and push.
3. Create and push an annotated tag:

```bash
git tag -a v1.0.1 -m "Release 1.0.1"
git push origin v1.0.1
```

The GitHub Action builds everything and publishes a release with the three APKs. Release notes are auto-generated (and can be edited after the release is created), which notifies repository watchers — that is the primary announcement.

Optional extra announcement channels (commented steps in the workflow):

- **GitHub Discussion** — uncomment the "Announce in GitHub Discussions" step to post in the Announcements category.
- **GitHub Discussion** — set `GITHUB_DISCUSSION_CATEGORY` and the workflow will post in that category.

## Contributing

1. Fork the repo and create a feature branch from `main`.
2. Make your changes, then run `./gradlew :app:assembleDebug` to verify it compiles.
3. Open a Pull Request against `main`.

Please keep per-architecture native-library behavior in mind when touching dependencies that ship `.so` files (ffmpeg, aria2c, youtubedl).

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for details.

---

<sub>Links and badge above use `weroperking/BetterTube`.</sub>
