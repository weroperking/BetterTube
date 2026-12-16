# Contributing to BetterTube

Thanks for helping improve BetterTube! This project is an open-source, ad-free Android media utility built with Kotlin and Jetpack Compose. Please read [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) and, if you are an AI agent, [AGENTS.md](AGENTS.md) before contributing.

## Ways to Contribute

- Report bugs with device/Android version, steps to reproduce, expected vs. actual behavior, and logs/screenshots where possible.
- Suggest features that fit BetterTube’s honest, offline-first, ad-free mission.
- Improve extractor support and add tests for platform edge cases.
- Improve UI/UX, accessibility, translations, and documentation/screenshots.
- Fix bugs with a focused pull request and a regression test.

## Development Setup

### Requirements

- JDK 21 (matches CI)
- Android SDK platform 36 and build-tools 36.0.0
- Git and the included Gradle wrapper (9.3.1)

Set `ANDROID_HOME` or create a git-ignored `local.properties` file:

```properties
sdk.dir=/path/to/android-sdk
```

Generate a local debug keystore if `assembleDebug` reports it missing (the file is git-ignored and must never be committed):

```bash
keytool -genkeypair -v -storetype PKCS12 \
  -keystore debug.keystore -storepass android -alias androiddebugkey \
  -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

### Build and test

```bash
# Full unit/Compose test suite
./gradlew :app:testDebugUnitTest --no-daemon

# Debug APK
./gradlew :app:assembleDebug --no-daemon

# Fast compile check
./gradlew :app:compileDebugKotlin --no-daemon

# Engine catalog/parser checks
python3 .github/ci/run_engine_matrix.py --validate-only
python3 .github/ci/run_engine_matrix.py --self-test
python3 .github/ci/run_engine_matrix.py --stress-test --stress-concurrency 28 --stress-iterations 4
```

## Coding Guidelines

- Follow the existing Kotlin/Compose style: explicit imports, trailing commas in multi-line argument lists, immutable state, stateless composables with callbacks, and `collectAsStateWithLifecycle()` in screen hosts.
- Keep all user-facing text in `app/src/main/res/values/strings.xml` and use `stringResource(...)`; add translations where practical.
- Use theme tokens (`MaterialTheme.colorScheme`, `MaterialTheme.betterTubeColors`); do not hardcode colors or bypass the BetterTube orange/amber identity.
- Preserve accessibility: 48dp touch targets, labels/content descriptions, selection/toggle semantics, readable contrast.
- Preserve existing `Modifier.testTag(...)` contracts unless you intentionally update tests in the same PR.
- Do not hardcode update APK paths or remove the public Downloads copy (MediaStore on Android 10+ with fallback).
- Do not edit the signing config blocks in `app/build.gradle.kts`, and never commit keystores, `.env`, `local.properties`, or secrets.
- Keep PRs focused. Do not mix refactors or unrelated formatting with behavior changes.

## Branch, Commit, and PR Conventions

- Branch names: `feat/<short-description>`, `fix/<short-description>`, `docs/<short-description>`, `chore/<short-description>`.
- Commit subjects use Conventional Commits format, imperative mood, under ~72 characters: `fix(ui): avoid clipping Play empty-state actions on short screens`.
- Open a pull request; do not push directly to `main` or force-push shared branches.
- Fill out `.github/PULL_REQUEST_TEMPLATE.md` with what/why, exact test commands/results, and screenshots for UI changes.
- Include regression tests for bug fixes. Do not delete or weaken tests to make CI pass.
- Update `README.md`, `AGENTS.md`, and screenshots under `docs/screenshots/` when behavior or UI changes permanently.

## Reporting Security Issues

Please do **not** open a public issue for security vulnerabilities. Follow [SECURITY.md](SECURITY.md).

## Community

Be respectful and constructive. Harassment, discrimination, or abuse is not tolerated — see [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
