# BetterTube — Changelog (CI/CD & Release Setup)

This document contains the **full code** of every file changed during this session, so you can apply the same changes to any other fork of the repository.

---

## Table of Contents

1. [`.github/workflows/release.yml`](#github-workflows-releaseyml)
2. [`app/build.gradle.kts`](#appbuildgradlekts)
3. [`settings.gradle.kts`](#settingsgradlekts)
4. [`.gitignore`](#gitignore)
5. [`README.md`](#readmemd)
6. [GitHub Secrets to configure](#github-secrets)
7. [Generating a release keystore](#generating-a-release-keystore)
8. [Triggering a release](#triggering-a-release)

---

## `.github/workflows/release.yml`

This is the complete release workflow file. Copy it to `.github/workflows/release.yml` in your fork.

```yaml
name: Build & Release BetterTube

on:
  push:
    tags: ["v*"]
  workflow_dispatch:
    inputs:
      version:
        description: "Release version (e.g. 1.0.1). Leave empty to auto-bump the latest tag."
        required: false
        default: ""
  release:
    types: [published]

env:
  APP_MODULE: app
  KEYSTORE_PATH: ${{ github.workspace }}/upload-keystore.jks

permissions:
  contents: write

jobs:
  build:
    name: Build release artifacts
    runs-on: ubuntu-latest
    outputs:
      version: ${{ steps.version.outputs.version }}
      tag: ${{ steps.version.outputs.tag }}
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4
        with:
          fetch-tags: true
          fetch-depth: 0

      - name: Setup JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17

      - name: Setup Android SDK & NDK
        id: android
        uses: android-actions/setup-android@v4
        with:
          sdk-path: /opt/android-sdk
          build-tools: 36.0.0
          compile-sdk: 36
          ndk: 26.1.10909125
          accept-licenses: true

      - name: Gradle cache
        uses: actions/cache@v4
        with:
          path: |
            ~/.gradle/caches
            ~/.gradle/wrapper
          key: ${{ runner.os }}-gradle-${{ hashFiles('**/*.gradle.kts', '**/gradle.properties', 'gradlew') }}
          restore-keys: |
            ${{ runner.os }}-gradle-

      - name: Prepare release keystore
        id: keystore
        env:
          KEYSTORE_B64: ${{ secrets.KEYSTORE_B64 }}
          STORE_PASSWORD: ${{ secrets.STORE_PASSWORD }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
        run: |
          if [ -n "$KEYSTORE_B64" ]; then
            echo "$KEYSTORE_B64" | base64 -d > "$KEYSTORE_PATH"
            echo "Using provided release keystore."
          else
            echo "No KEYSTORE_B64 secret found; generating a temporary CI upload keystore."
            : "${STORE_PASSWORD:=ci_store_pass}"
            : "${KEY_PASSWORD:=ci_key_pass}"
            : "${KEY_ALIAS:=upload}"
            keytool -genkeypair -v \
              -keystore "$KEYSTORE_PATH" \
              -alias "$KEY_ALIAS" \
              -keyalg RSA -keysize 2048 \
              -validity 10000 \
              -dname "CN=BetterTube CI" \
              -storepass "$STORE_PASSWORD" \
              -keypass "$KEY_PASSWORD"
            echo "Using a temporary keystore. For real distribution, add KEYSTORE_B64/STORE_PASSWORD/KEY_PASSWORD secrets."
          fi
          echo "KEYSTORE_PATH=$KEYSTORE_PATH" >> $GITHUB_ENV
          echo "STORE_PASSWORD=$STORE_PASSWORD" >> $GITHUB_ENV
          echo "KEY_PASSWORD=$KEY_PASSWORD" >> $GITHUB_ENV
          echo "KEY_ALIAS=$KEY_ALIAS" >> $GITHUB_ENV
          echo "keystore_path=$KEYSTORE_PATH" >> $GITHUB_OUTPUT
          echo "key_alias=$KEY_ALIAS" >> $GITHUB_OUTPUT

      - name: Prepare env file (Secrets Gradle Plugin)
        env:
          ENV_FILE_B64: ${{ secrets.ENV_FILE_B64 }}
        run: |
          if [ -n "$ENV_FILE_B64" ]; then
            echo "$ENV_FILE_B64" | base64 -d > .env
            echo "Wrote .env from ENV_FILE_B64 secret."
          elif [ ! -f .env ]; then
            cp .env.example .env 2>/dev/null || : > .env
            echo "No .env found; created an empty one."
          fi

      - name: Determine release version
        id: version
        run: |
          set -euo pipefail
          TAG_REF="${GITHUB_REF##refs/tags/}"
          INPUT_VERSION="${{ github.event.inputs.version }}"

          if [ -n "$TAG_REF" ] && [ "$TAG_REF" != "$GITHUB_REF" ]; then
            # Triggered by a tag push.
            VERSION="${TAG_REF#v}"
            GIT_TAG="$TAG_REF"
          elif [ -n "$INPUT_VERSION" ]; then
            VERSION="${INPUT_VERSION#v}"
            GIT_TAG="v$VERSION"
          else
            # Auto-bump the patch version of the latest tag.
            LATEST=$(git tag --sort=-version:refname --list 'v*' | head -n1 || true)
            if [ -z "$LATEST" ]; then
              VERSION="1.0.0"
            else
              BASE="${LATEST#v}"
              MAJOR="${BASE%%.*}"
              REST="${BASE#*.}"
              MINOR="${REST%%.*}"
              PATCH="${REST#*.}"
              PATCH=$((PATCH + 1))
              VERSION="$MAJOR.$MINOR.$PATCH"
            fi
            GIT_TAG="v$VERSION"
          fi

          echo "version=$VERSION" >> $GITHUB_OUTPUT
          echo "tag=$GIT_TAG" >> $GITHUB_OUTPUT
          echo "Release version: $VERSION (tag: $GIT_TAG)"

      - name: Create tag for manual dispatches
        if: github.event_name == 'workflow_dispatch'
        env:
          GIT_TAG: ${{ steps.version.outputs.tag }}
        run: |
          if ! git rev-parse --verify --quiet "$GIT_TAG" >/dev/null 2>&1; then
            git config user.name "GitHub Actions"
            git config user.email "actions@github.com"
            git tag -a "$GIT_TAG" -m "Release $GIT_TAG"
            git push origin "$GIT_TAG"
          fi

      - name: Build release APKs (armv7, armv8, universal)
        env:
          STORE_PASSWORD: ${{ env.STORE_PASSWORD }}
          KEY_PASSWORD: ${{ env.KEY_PASSWORD }}
          KEY_ALIAS: ${{ env.KEY_ALIAS }}
        run: |
          ./gradlew :app:assembleRelease

      - name: Post-process, align & rename artifacts
        id: artifacts
        env:
          VERSION: ${{ steps.version.outputs.version }}
          KEYSTORE_PATH: ${{ env.KEYSTORE_PATH }}
          STORE_PASSWORD: ${{ env.STORE_PASSWORD }}
          KEY_PASSWORD: ${{ env.KEY_PASSWORD }}
          KEY_ALIAS: ${{ env.KEY_ALIAS }}
        run: |
          set -euo pipefail
          VERSION="${VERSION}"
          APK_DIR="app/build/outputs/apk/release"
          mkdir -p dist

          ZIPALIGN=$(ls "$ANDROID_HOME"/build-tools/*/zipalign | sort -V | tail -n1)
          APKSIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -n1)

          copy_apk() {
            local src="$1" final="$2"
            local aligned="${src}.aligned"
            "$ZIPALIGN" -p -f 4 "$src" "$aligned"
            mv "$aligned" "$src"
            "$APKSIGNER" sign --ks "$KEYSTORE_PATH" --ks-key-alias "$KEY_ALIAS" \
              --ks-pass "pass:$STORE_PASSWORD" --key-pass "pass:$KEY_PASSWORD" "$src"
            "$APKSIGNER" verify --verbose "$src"
            cp "$src" "dist/$final"
            echo "✓ dist/$final"
          }

          # Per-architecture APKs + universal APK
          case "$(basename "$APK_DIR"/app-armeabi-v7a-release.apk)" in
            *.apk) copy_apk "$APK_DIR/app-armeabi-v7a-release.apk" "BetterTube-armv7-${VERSION}.apk" ;;
          esac
          case "$(basename "$APK_DIR"/app-arm64-v8a-release.apk)" in
            *.apk) copy_apk "$APK_DIR/app-arm64-v8a-release.apk" "BetterTube-armv8-${VERSION}.apk" ;;
          esac
          case "$(basename "$APK_DIR"/app-universal-release.apk)" in
            *.apk) copy_apk "$APK_DIR/app-universal-release.apk" "BetterTube-universal-${VERSION}.apk" ;;
          esac

          ls -lh dist/
          echo "artifacts_dir=dist" >> $GITHUB_OUTPUT

      - name: Upload APK artifacts
        uses: actions/upload-artifact@v4
        with:
          name: apk-armv7
          path: dist/BetterTube-armv7-${{ steps.version.outputs.version }}.apk
          retention-days: 30

      - name: Upload APK artifacts (armv8)
        uses: actions/upload-artifact@v4
        with:
          name: apk-armv8
          path: dist/BetterTube-armv8-${{ steps.version.outputs.version }}.apk
          retention-days: 30

      - name: Upload APK artifacts (universal)
        uses: actions/upload-artifact@v4
        with:
          name: apk-universal
          path: dist/BetterTube-universal-${{ steps.version.outputs.version }}.apk
          retention-days: 30

  release:
    name: Create GitHub Release & announce
    needs: build
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4
        with:
          fetch-tags: true
          fetch-depth: 0

      - name: Download APK artifact (armv7)
        uses: actions/download-artifact@v4
        with:
          name: apk-armv7
          path: dist/armv7

      - name: Download APK artifact (armv8)
        uses: actions/download-artifact@v4
        with:
          name: apk-armv8
          path: dist/armv8

      - name: Download APK artifact (universal)
        uses: actions/download-artifact@v4
        with:
          name: apk-universal
          path: dist/universal

      - name: List downloaded artifacts
        run: |
          ls -R dist

      - name: Create or update GitHub Release
        id: release
        env:
          GH_TOKEN: ${{ github.token }}
          VERSION: ${{ needs.build.outputs.version }}
          GIT_TAG: v${{ needs.build.outputs.version }}
        run: |
          set -euo pipefail
          VERSION="${VERSION}"
          GIT_TAG="${GIT_TAG}"

          # Make sure the tag exists on remote (covers manual dispatches).
          if ! git ls-remote --tags origin | grep -q "refs/tags/${GIT_TAG}$"; then
            git config user.name "GitHub Actions"
            git config user.email "actions@github.com"
            git tag -a "$GIT_TAG" -m "Release $GIT_TAG"
            git push origin "$GIT_TAG"
          fi

          # Changelog since the previous tag.
          PREV_TAG=$(git tag --sort=-version:refname --list 'v*' | grep -v "^${GIT_TAG}$" | head -n1 || true)
          if [ -n "$PREV_TAG" ]; then
            CHANGELOG=$(git log "${PREV_TAG}..HEAD" --pretty=format:"- %s" --reverse 2>/dev/null || true)
          else
            CHANGELOG=$(git log --pretty=format:"- %s" --reverse --max-count=20 2>/dev/null || true)
          fi

          : > release-notes.md
          printf '%s\n' \
            "# BetterTube ${VERSION}" \
            "" \
            "## 📦 Downloads" \
            "" \
            "| Target | Artifact |" \
            "|--------|----------|" \
            "| ARM V7 (32-bit) | BetterTube-armv7-${VERSION}.apk |" \
            "| ARM V8 / arm64 (64-bit) | BetterTube-armv8-${VERSION}.apk |" \
            "| Universal (all architectures) | BetterTube-universal-${VERSION}.apk |" \
            "" \
            "All files are attached to this release. The APKs are signed, zipaligned, and verified." \
            "" \
            "## 📲 Installation" \
            "" \
            "1. Download the file you need from the **Assets** section below." \
            "2. **APK**: transfer to your Android device, enable \"Install from unknown apps\" for your browser/file manager, then open the APK." \
            "4. Pick **armv7** for older 32-bit devices, **armv8** for modern 64-bit devices, or **universal** if you want a single APK for every device." \
            "" \
            "## 📝 Changelog" \
            "" \
            "${CHANGELOG:-_No commit messages found._}" \
            "" \
            "---" \
            "" \
            "_Built automatically by GitHub Actions._" \
            >> release-notes.md

          APK7=$(find dist/armv7 -name '*.apk' | head -1)
          APK8=$(find dist/armv8 -name '*.apk' | head -1)
          APKU=$(find dist/universal -name '*.apk' | head -1)

          if gh release view "${GIT_TAG}" >/dev/null 2>&1; then
            gh release edit "${GIT_TAG}" \
              --title "BetterTube ${VERSION}" \
              --notes-file release-notes.md \
              --draft=false --prerelease=false
          else
            gh release create "${GIT_TAG}" \
              --title "BetterTube ${VERSION}" \
              --notes-file release-notes.md \
              --draft=false --prerelease=false
          fi

          gh release upload "${GIT_TAG}" \
            "${APK7}" "${APK8}" "${APKU}" \
            --clobber

          echo "release_tag=${GIT_TAG}" >> $GITHUB_OUTPUT
          echo "release_version=${VERSION}" >> $GITHUB_OUTPUT

      - name: Announce in GitHub Discussions
        if: ${{ success() }}
        env:
          GH_TOKEN: ${{ github.token }}
          CATEGORY: ${{ secrets.GITHUB_DISCUSSION_CATEGORY }}
        run: |
          if [ -n "${CATEGORY}" ]; then
            gh discussion create \
              --title "🚀 BetterTube ${{ needs.build.outputs.version }} released" \
              --body-file release-notes.md \
              --category "${CATEGORY}" || true
          fi
```

---

## `app/build.gradle.kts`

Complete application build configuration with signing config and ABI splits.

```kotlin
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.bettertube.app"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.bettertube.zfbnrc"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    vectorDrawables { useSupportLibrary = true }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/upload-keystore.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  packaging {
    resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    jniLibs.useLegacyPackaging = true
  }
  splits {
    abi {
      isEnable = true
      reset()
      include("armeabi-v7a", "arm64-v8a")
      isUniversalApk = true
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
  arg("room.incremental", "true")
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  implementation(libs.accompanist.permissions)
  implementation(libs.android.material)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.work.runtime.ktx)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.window.size)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.koin.android)
  implementation(libs.koin.androidx.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  // implementation(libs.logging.interceptor)
  implementation(libs.mmkv)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  implementation(libs.youtubedl.android.library)
  implementation(libs.youtubedl.android.ffmpeg)
  implementation(libs.youtubedl.android.aria2c)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
```

---

## `settings.gradle.kts`

Complete settings file with the `foojay-resolver-convention` plugin removed.

```kotlin
pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "BetterTube"

include(":app")
```

---

## `.gitignore`

Complete gitignore with keystore and secret file exclusions.

```
*.iml
.gradle
.kotlin
/local.properties
/.idea/caches
/.idea/libraries
/.idea/modules.xml
/.idea/workspace.xml
/.idea/navEditor.xml
/.idea/assetWizardSettings.xml
.DS_Store
/build
/captures
.externalNativeBuild
.cxx
local.properties
.env
debug.keystore
upload-keystore.jks
*.jks
KEYSTORE_AND_SECRETS_INFO.txt
```

---

## `README.md`

Complete README with `weroperking` username, AAB removed, and updated build instructions.

```markdown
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
```

---

## GitHub Secrets to configure

Go to **Repo → Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value | Required |
|--------|-------|----------|
| `KEYSTORE_B64` | Run `base64 -w0 upload-keystore.jks` and paste the full output | Yes |
| `STORE_PASSWORD` | Your keystore store password | Yes |
| `KEY_PASSWORD` | Your keystore key password (**must equal** `STORE_PASSWORD` for PKCS12) | Yes |
| `KEY_ALIAS` | `upload` | Yes |
| `ENV_FILE_B64` | Run `base64 -w0 .env` (optional, falls back to `.env.example`) | No |
| `GITHUB_DISCUSSION_CATEGORY` | Numeric category ID for release announcements (optional) | No |

> `github.token` is auto-provided by GitHub Actions — do **not** add it as a secret.

---

## Generating a release keystore

Run this on your local machine:

```bash
keytool -genkeypair -v \
  -keystore upload-keystore.jks \
  -alias upload \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=BetterTube Release" \
  -storepass <your-password> \
  -keypass <your-password>
```

> PKCS12 keystores (default in modern JDKs) require the store password and key password to be identical.

Then base64-encode it for the GitHub Secret:

```bash
base64 -w0 upload-keystore.jks
```

---

## Triggering a release

On your fork:

```bash
git tag v1.0.0
git push origin v1.0.0
```

Or go to **Actions → "Build & Release BetterTube" → Run workflow**.

---

## Release artifacts produced

| Artifact | File name pattern | Architecture |
|----------|-------------------|--------------|
| ARMv7 APK | `BetterTube-armv7-<version>.apk` | 32-bit ARM (`armeabi-v7a`) |
| ARMv8 APK | `BetterTube-armv8-<version>.apk` | 64-bit ARM (`arm64-v8a`) |
| Universal APK | `BetterTube-universal-<version>.apk` | All architectures |

No AAB (Android App Bundle) is produced.

---

## Files NOT to copy to another fork

| File | Reason |
|------|--------|
| `upload-keystore.jks` | **DO NOT commit to git.** Generate your own with `keytool`. |
| `KEYSTORE_AND_SECRETS_INFO.txt` | Local documentation only; gitignored. |

---

## Summary of all files changed

| File | Change |
|------|--------|
| `.github/workflows/release.yml` | Added `contents: write` permission; `fetch-depth: 0`; removed `secrets.` from `if:`; removed init script; removed AAB; added explicit `apksigner sign`; removed `-I` flag |
| `app/build.gradle.kts` | Keystore path changed to `upload-keystore.jks`; added `splits.abi` block |
| `settings.gradle.kts` | Removed `foojay-resolver-convention` plugin |
| `.gitignore` | Added `upload-keystore.jks`, `*.jks`, `KEYSTORE_AND_SECRETS_INFO.txt` |
| `README.md` | Username placeholders → `weroperking`; AAB removed; keystore path updated; artifact count updated |
