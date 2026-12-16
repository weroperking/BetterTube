# AGENTS.md — BetterTube Contributor Rules for AI Agents

This file is the operating contract for any AI agent (or coding assistant) contributing to **BetterTube**. Read it completely **before** changing a single line of code, and follow it through the final pull request. Human contributors should also read [CONTRIBUTING.md](CONTRIBUTING.md).

## 1. Read Before You Touch Code

1. Read this file.
2. Read [CONTRIBUTING.md](CONTRIBUTING.md), [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md), and the root [README.md](README.md).
3. Read [.agents/growth-brief.md](.agents/growth-brief.md) for product context, tone, and UI invariants.
4. Inspect the repository state with `git status` and recent history before editing.
5. Read the files you are about to change and the tests that cover them. Never claim a file or test was inspected without reading it.

## 2. Golden Rules / Invariants

- **Preserve user work.** Do not revert, overwrite, or delete unrelated changes in the working tree. If concurrent edits appear, investigate before acting and never use blind `git reset --hard`, `git checkout .`, or force-push on a shared branch.
- **Never edit the signing configuration blocks** or the `// Do not remove or modify` comments in `app/build.gradle.kts`. They are required for AI Studio and release signing.
- **Never commit secrets or generated secrets:** `debug.keystore`, `upload-keystore.jks`, `*.jks`, `.env`, `local.properties`, tokens, keystore passwords, or signing keys. If a secret is needed for local testing, keep it untracked and out of docs.
- **Keep BetterTube’s identity:** dark-first surfaces and orange/amber accent tokens defined in `app/src/main/java/com/bettertube/app/ui/theme/Theme.kt` (`CanvasBlack`, `SurfaceCard`, `SurfaceElevated`, `Accent`, `AccentSecondary`, etc.). Use `MaterialTheme.colorScheme` / `MaterialTheme.betterTubeColors`; do not hardcode colors in screens.
- **Keep the 3-tab shell structure:** `Download`, `Play`, `Settings`. Do not remove existing navigation destinations or redesign the shell without an explicit request.
- **Preserve test-tag contracts.** Existing `Modifier.testTag(...)` values are API for Compose tests. If a UI restructure must move a control, keep the tag on the equivalent control or intentionally update the tests in the same PR with a clear reason.
- **All user-facing strings go through resources:** `stringResource(...)` / `context.getString(...)` backed by `app/src/main/res/values/strings.xml`. Add new keys to the default `values/strings.xml` and translate where practical. Do not hardcode UI copy in Kotlin.
- **No ads, trackers, fabricated stats, fake urgency, or dark patterns.** BetterTube is an honest, offline-first, open-source utility.
- **No unnecessary dependencies.** Prefer the existing stack: Kotlin, Compose/Material 3, Koin, Room, MMKV, OkHttp, Coil, Kotlin Serialization, Media3, youtubedl-android.
- **Quality over scope creep.** Make the smallest coherent change that fixes the request, and do not mix unrelated refactors into the same PR.

## 3. Architecture Map

```text
app/src/main/java/com/bettertube/app/
  data/        Feed engines, PlatformCatalog, FeedRepository, caches
  database/    Room database, DAOs, backup utilities
  download/    Task model, DownloaderV2, TaskFactory
  ui/          AppShell, theme, reusable components, page screens
  util/        Extractors, UpdateUtil, Vault crypto, preferences
  work/        WorkManager jobs
app/src/main/res/values/strings.xml   # source of truth for UI copy
app/src/test/                          # Robolectric + Compose contract tests
.github/ci/run_engine_matrix.py        # engine validation/self-test/stress checks
```

## 4. Code Style — From the First Line

### Kotlin & Compose

- Use Kotlin idioms: immutable `val` by default, data classes, sealed interfaces/classes for UI state, exhaustive `when` branches. Avoid `!!`; fix nullability properly.
- Formatting: 4-space indentation, one statement per line, trailing commas in multi-line argument lists, explicit imports (no wildcard imports), remove unused imports before finishing.
- Compose screens should be **stateless** where practical: pass state and callbacks in, collect flows with `collectAsStateWithLifecycle()` in the route/screen host, and use `remember`/`rememberSaveable` only for local UI state.
- Hoist state and avoid side effects in composables. Use `LaunchedEffect`/`DisposableEffect` with correct keys. Never do network, disk, or database work on the main thread.
- Preserve accessibility: every clickable control should have a clear content description or visible label, touch targets at least `48.dp`, and selection/toggle semantics (`selectable`, `toggleable`, `Role`) where relevant.
- Use `Modifier.testTag(...)` on interactive containers and important UI states so tests remain stable. Add tests when adding new test tags.
- Follow the existing visual language: rounded pill CTAs, 14–24dp rounded cards/sheets, the BetterTube mascot components (`BetterTubeMascot`, `BetterTubeBadge`, `BetterTubeArtwork`), and the gripping-mascot `BetterBottomSheet` for modal sheets.
- Keep layout safe on short/small screens: no fixed-height containers around content that can clip buttons; verify with Robolectric/small viewport tests when changing lists or empty states.

### Strings, localization, and resources

- Add every new user-facing string to `app/src/main/res/values/strings.xml` with a descriptive `snake_case` key and format placeholders (`%1$s`, `%1$d`) where needed.
- Do not hardcode English strings in composables, toasts, notifications, or error messages.
- Respect the existing localized folders (`values-ar`, `values-b+zh+Hans`, etc.); if you can add translations, update them, otherwise rely on the default fallback.
- Icons: use existing Material icons or bundled `PlatformLogo`/brand drawables; avoid adding external icon/network dependencies for core UI unless explicitly requested.

### Data, networking, and updates

- Perform OkHttp/Room/disk work on `Dispatchers.IO`; expose results via `Flow`/`StateFlow` and update UI state safely.
- Handle network failures honestly. The UI must not claim “offline” when the device is online, and must not claim success before a file is verified/written.
- **Update APK rule:** keep both paths working: (1) private app-file copy for FileProvider installation, and (2) public Downloads copy named `BetterTube-v<version>.apk` using MediaStore on Android 10+ with a direct-file fallback for older devices. If you change update state, preserve `downloadsFileName` so the UI can tell the user where the APK is saved.
- **Vault/security:** never log PINs, backup passwords, keys, decrypted paths, or tokens. Keep encryption code deterministic and covered by tests.
- **Feed/extractor changes:** preserve rate-limit handling and honest error states; validate against `.github/ci/run_engine_matrix.py --validate-only`, `--self-test`, and `--stress-test`.

### Tests

- Use JUnit + Robolectric + Compose UI tests consistent with existing files in `app/src/test/java/com/bettertube/app/`.
- Every bug fix needs a regression test; every new UI flow needs at least a Compose test for the primary action and important state changes.
- Do not delete, skip, or weaken existing assertions to make a build pass. If a UI contract intentionally changed, update the test and document the reason in the PR.
- Run the **full** suite, not only the one test you touched:

```bash
./gradlew :app:testDebugUnitTest --no-daemon
```

- Verify the build/compile as relevant:

```bash
./gradlew :app:compileDebugKotlin --no-daemon
./gradlew :app:assembleDebug --no-daemon
```

- A local `debug.keystore` is git-ignored and may be required for `assembleDebug`. Generate it with the `keytool` command in [README.md](README.md#prerequisites) if missing; never commit it.

## 5. UI/UX Methodology

1. **User-first clarity:** every screen should make the next action obvious. Prefer one clear primary CTA (`PrimaryButton`) over competing actions.
2. **Honest states:** loading, empty, filtered-empty, failed, offline, permission-needed, downloading, ready-to-install, and error states must each be visually distinct and explain what happened.
3. **Mascot personality:** use the interactive `BetterTubeMascot` where it adds warmth (welcome, update, sheets, Vault, empty states) — but never let motion block input or hide required actions.
4. **Motion with purpose:** entrances, pulses, and transitions should feel springy and quick, preserve readability, and not delay dismissal past roughly 1.5s for first-launch/update flows. Keep animations deterministic enough for tests.
5. **No clutter:** consolidate related settings/metadata into cards or bottom sheets rather than stacking many independent rows. About keeps one updates/components entry with details in a sheet.
6. **Polish:** align spacing, rounded corners, borders, and color tokens with the existing BetterTube look; check both dark and light behavior where theme-dependent.

## 6. Workflow for Agents

1. **Orient:** `git status`, inspect relevant files/tests, identify the root cause. Do not start editing based on a guess.
2. **Plan:** note the concrete files and verification steps. For multi-step work, track a short todo list.
3. **Implement:** edit in cohesive patches, keep formatting clean, add/update strings/tests/docs as needed.
4. **Verify locally:** compile, run targeted tests, then run the full test suite and workflow checks when relevant. Read actual output; never report success without seeing it.
5. **Review your diff:** run `git diff --check`, inspect changed files for accidental edits, whitespace, secrets, or unrelated changes.
6. **Document:** update README/AGENTS/docs if user-facing behavior, commands, screenshots, or contributor rules changed.
7. **Report honestly:** state what changed, what commands ran, and any remaining limitations or unrelated worktree changes you did not touch.

### Commands agents must know

```bash
# Full tests
./gradlew :app:testDebugUnitTest --no-daemon

# Build debug APK
./gradlew :app:assembleDebug --no-daemon

# Fast compile check
./gradlew :app:compileDebugKotlin --no-daemon

# Engine catalog + extractor contract checks
python3 .github/ci/run_engine_matrix.py --validate-only
python3 .github/ci/run_engine_matrix.py --self-test
python3 .github/ci/run_engine_matrix.py --stress-test --stress-concurrency 28 --stress-iterations 4
```

## 7. Git, Commit, and PR Style

### Branches

Use short, descriptive branches:

- `feat/<short-description>` for new user-facing behavior
- `fix/<short-description>` for bug/CI fixes
- `docs/<short-description>` for documentation or screenshots
- `chore/<short-description>` for maintenance/build changes

### Commit messages

Use Conventional Commit style, imperative mood, and keep the subject under ~72 characters:

```text
<type>(<scope>): <short summary>

<optional body explaining why and what changed>
<optional footer: Refs #123 / BREAKING CHANGE: ...>
```

Allowed types include `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`. Examples:

- `fix(ui): avoid clipping Play empty-state actions on short screens`
- `feat(update): save downloaded APK to public Downloads`
- `docs: add screenshot gallery and contributor guides`

Keep commits focused. Do not include generated build outputs, screenshots unrelated to the change, or secrets.

### Pull requests

Fill out `.github/PULL_REQUEST_TEMPLATE.md` and include:
- **What changed** and **why** (link issues if any).
- **How it was tested** with exact commands and results.
- **Screenshots or recordings** for UI changes (store under `docs/screenshots/` when adding permanent docs).
- **Checklist:** tests pass, strings localized/defaulted, existing `testTag` contracts preserved or tests updated, no secrets/signing edits, docs updated, no unrelated changes.
- Keep the PR small and reviewable; call out any behavior/API change explicitly.

## 8. Things Agents Must Not Do

- Do not modify the signing config blocks in `app/build.gradle.kts`.
- Do not commit secrets, keystores, `.env`, or `local.properties`.
- Do not delete or weaken tests to turn CI green.
- Do not push directly to `main` or force-push shared branches; open a PR instead.
- Do not rewrite history or revert other contributors’ work.
- Do not add analytics, tracking, ads, or network calls that compromise offline-first behavior.
- Do not report a build/test as passing unless you ran it and saw the result.

## 9. Definition of Done

- [ ] The requested behavior works and root cause is addressed (not just symptoms).
- [ ] `./gradlew :app:testDebugUnitTest --no-daemon` passes (or failures are clearly explained as pre-existing/unrelated with evidence).
- [ ] `./gradlew :app:assembleDebug --no-daemon` succeeds for build/UI changes.
- [ ] Engine workflow checks pass when extractors/catalog/engine code changed.
- [ ] New user-facing strings are in `values/strings.xml`; theme tokens and test tags are respected.
- [ ] Tests cover the change; docs/README/screenshots updated when relevant.
- [ ] Diff is clean (`git diff --check`), no secrets or unrelated files included.
- [ ] PR title/body follows the style above and includes test evidence.
