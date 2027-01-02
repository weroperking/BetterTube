# Growth brief: BetterTube

Version: 3 | Updated: 2026-12-16

## Product
BetterTube (`v1.4.6`) is an open-source, ad-free Android media downloader and offline player built in Kotlin + Jetpack Compose + Material 3 (Room, Koin, Media3, Coil, `youtubedl-android` / FFmpeg / aria2c). Supports 28+ platforms via native extraction, YouTube/Music/Subscription discovery, an in-app turbo browser with media sniffer, playlist import (MetroList), a PIN/biometric encrypted Vault, a 30-day Recover Deleted trash, interactive mascot welcome/update flows, and update APKs saved to public Downloads. Free / open-source utility (no paywalls or ads).

## People and jobs
1. **Quick link saver (daily utility):** "When I copy a video or music link from YouTube, Instagram, TikTok, or X, help me pick quality/audio fast and save it offline without ads or broken redirects."
2. **Offline listener / collector:** "Let me browse playlists, music tracks, and saved videos offline with reliable progress, retry recovery, and subtitles."
3. **Privacy-conscious saver:** "Keep sensitive downloads hidden and encrypted in Vault, and protect me from accidental permanent file deletion."

## Success
- **Primary activation event:** First successful download queued/completed via pasted URL, search result, or in-app browser capture.
- **Core engagement metric:** Repeat download completion rate and offline library playback usage.
- **Guardrails:** Metadata/download failure recovery rate, accidental permanent deletion prevention, zero misleading offline states when online, >=48dp interactive touch targets and full TalkBack selection semantics.

## Identity
- **Palette:** Dark-first surface system (`#000000` canvas, `#161618` surface card, `#1E1E22` elevated surface, `#FF5A00` BetterTube orange accent, `#F5A623` amber secondary accent, `#22C55E` success green, `#F5A623` warning, `#FF453A` error red). Tokens in `app/src/main/java/com/bettertube/app/ui/theme/Theme.kt` are the source of truth.
- **Shape & Components:** 50% rounded pill CTAs (`PrimaryButton`), `RoundedCornerShape(14-20.dp)` sheets/dialogs, `RadioRow`, `ToggleRow`, `SettingsRow`, 3-destination `BetterTubeBottomBar` / `BetterTubeNavRail` (`Download`, `Play`, `Settings`).
- **Tone:** Direct, honest, ad-free technical utility — never pushy, never fake urgency, never shame copy.
- **Invariants:** Keep the orange/amber BetterTube identity from `Theme.kt`, 3-tab structure, all existing `Modifier.testTag(...)` contracts, localized strings in `app/src/main/res/values/strings.xml`, and the public Downloads update-APK fallback.

## Language and layout
- LTR base (`LocalLayoutDirection provides LayoutDirection.Ltr` in `Theme.kt`), localized across 40+ `res/values-*` resource folders; source strings live in `app/src/main/res/values/strings.xml`.
- Adaptive `WindowWidthSizeClass`: compact bottom bar vs expanded `NavigationRail` + constrained `widthIn(max = 560-720.dp)` content containers.

## Constraints
- Offline-capable utility; no fabricated stats, ads, dark patterns, or coerced permissions (`POST_NOTIFICATIONS` requested only right on download trigger on Android 13+). Uses always-on, anonymous, non-PII PostHog Cloud product telemetry (`BetterTubeTelemetry`) that is never linked to YouTube accounts, cookies, URLs, titles, or Vault contents.
- Play-compliant Photo Picker (`PickVisualMedia`) for Vault image/video imports.
- All user-facing strings must live in `strings.xml`; all UI colors must come from `MaterialTheme.colorScheme` or `MaterialTheme.betterTubeColors`.

## Tried and learned
- **2026-12-14 (`/audit` + `/brief`):** Audited Search, Onboarding, Quality Picker, Play Library, Vault, and Recover Deleted flows using `growth-by-design`. Identified critical gaps: (1) `SearchUiState.Error` showed "You are offline" even when online; (2) zero-tap/one-tap clipboard paste action missing in active/idle search bar; (3) empty `Play` library had no primary action to jump to discovery or reset active filters; (4) `DownloadingTaskRow` lacked failed-state visual differentiation and inline reason; (5) quick quality sheet hid subtitle availability (`CC`) behind `More formats`; (6) radio/tab rows lacked Compose `selectable`/`toggleable` accessibility semantics and had `indication = null` suppressing tap feedback; (7) permanent delete actions lacked warning styling and item counts in confirmation dialogs.
- **2026-12-14 (`/onboarding`, `/trust`, `/retention`, `/redesign`, `/checklist`):** Shipped full fix set while preserving `#161616`/`#FFCC1F` identity and existing `testTag` contracts:
  - Added hero `"Paste link"` & `"28+ sites"` chips, active top-bar one-tap Paste button (`search_paste_button`), and honest online `FeedErrorState` (plus browser fallback for link queries) in `SearchTabScreen.kt`.
  - Wired `"Browse & download"` (`play_empty_discover_button`) & `"Reset filter & search"` (`play_empty_reset_filter_button`) empty-state CTAs plus warning/error progress tints and inline failure text (`downloading_error_*`) in `PlayTabScreen.kt` + `PlayTabViewModel.kt`.
  - Surfaced `Subtitles (CC)` right on `QuickQualitySheetContent` when subtitles exist, added selected-format summary above CTA (`quality_selected_summary`), and added loading helper copy in `QualityPickerSheet.kt`.
  - Upgraded TalkBack `selectable`/`toggleable` semantics and Material ripples across `BetterTubeBottomBar`, `DownloadTopTabRow`, `RadioRow`, `ToggleRow`, `MoreFormatsAndSubtitlesSheet`, `PlaylistDownloadScreen`, `RecoverDeletedScreen`, `VaultScreens`, plus icon descriptions & summary text on `WelcomeScreen`.
  - Applied error warning tint, item count labels, and pluralized permanent-delete confirmation copy in `RecoverDeletedScreen` and `VaultScreens`, plus inline email mismatch & local-verification note in `ForgotPinEmailDialog`.

## Open questions
- Measure how often users tap the quick "Paste link" pill vs the automatic clipboard banner on real devices (`DownloadTabViewModel`).
- Measure Play tab empty-state CTA conversion ("Browse & download" vs "Restore from BetterTube folder") across new installs.
