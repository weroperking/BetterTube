# BetterTube UI Reference: Full Screenshot Index (43 images)

This file replaces the batch-1 index. Images are numbered **01-43 in the order they were uploaded**.
- Batch 1 = images 01-20
- Batch 2 = images 21-40
- Batch 3 = images 41-43

Paste this file into AI Studio first, then send the images in numeric order within each batch.
Each image has an ID (for example `F2_quality_sheet`) so prompts can refer to it by name.

## Ground rules for using these references
- Layout and flow references only. Rebuild every screen in our own design.
- App name is **BetterTube**. Use our own logo, wordmark, platform marks and illustrations. Do not copy the original app's name, logo or artwork.
- Dark theme first, yellow accent. Colors estimated from screenshots: background ~#161616, card/surface ~#1E1E1E, accent ~#FFCC1F, secondary text grey ~#9E9E9E, progress bar and speed text blue, RETRY text orange ~#FFA000, links blue.
- Anything marked **SKIP** below should not be built.
- Screenshots contain personal details (an account name, a profile photo, unrelated phone notifications). Ignore them. They are not part of the design.

## App shell (applies to every screen)
- **Bottom navigation, 3 tabs:** Download (search icon), Play (media icon), Settings (gear icon).
  - Active: white bold label and filled icon. Inactive: grey label and outlined icon.
- **Download tab only: scrollable top tab row:** Search | YouTube | Music | More | Sub.
  - Active: white bold text with a yellow underline. Inactive: grey. The row scrolls horizontally.
- Full-screen sub-pages (settings pages, vault, playlist, more formats) hide the bottom nav on some screens and show a back arrow (or X) plus a bold title.

## Reusable components seen across screens
| Component | Seen in | Description |
|-----------|---------|-------------|
| Offline state | 03, 11 | Wifi-off icon, "You are offline", subtitle, orange RETRY text button. One component for all tabs. |
| Primary button | 08-10, 30-33, 41 | Full-width yellow pill, black bold label. Disabled state = dark grey. |
| Extended FAB | 21, 23 | Yellow pill with plus icon and label. Expands into a vertical stack of pills plus a round close button over a dark scrim. |
| Radio row | 25, 30-35 | Row with an empty circle. Selected = yellow filled circle with a dark check. |
| Toggle row | 16, 17, 22 | Title, grey subtitle, switch. On = yellow thumb. |
| Bottom sheet | 26, 30, 39 | Dark rounded-top sheet with drag handle. |
| Centered dialog | 36 | Rounded dark card, yellow icon, title, two buttons (grey secondary, yellow primary). |
| Video card | 02, 42 | Full-width thumbnail with duration badge bottom-right. Below: channel avatar, 2-line title, channel name, download icon. |
| Song row | 43 | Square album art, title, "artist . plays", download icon on the right. |

---

## Group A: Download tab, top tabs

| Img | ID | What it shows |
|-----|----|---------------|
| 01 | `A1_search_home` | **Search tab.** Faded tilted platform icons as background. Large centered wordmark. Pill search field ("Search to download", download icon left, round yellow search button right). Empty space below. |
| 02 | `A2_youtube_feed` | **YouTube tab.** Vertical feed of video cards (thumbnail, duration badge, channel avatar, title, channel name, download icon). |
| 03 | `A3_music_offline` | **Music tab, offline state.** |
| 04 | `A4_more_platforms_1` | **More tab, top.** Rounded-outline platform cards: YouTube, WhatsApp Status, Instagram, TikTok. Each: small download icon plus name, yellow "How to start" pill, large tilted platform logo cropped at the bottom-right. |
| 05 | `A5_more_platforms_2` | More tab scrolled: Facebook, Pinterest, Twitter/X, Kwai. |
| 06 | `A6_more_platforms_3` | More tab scrolled: Threads, SnapChat, DailyMotion, SoundCloud. |
| 07 | `A7_more_platforms_4` | More tab scrolled: DailyMotion, SoundCloud, BlueSky, OkRu. (The list may continue past OkRu.) |
| 11 | `A8_sub_offline` | **Sub tab, offline state.** Same component as A3. |
| 42 | `A9_sub_feed` | **Sub tab with content.** A horizontal row of round channel avatars (subscribed channels, scrolls sideways), then the same video-card feed as the YouTube tab. This is a subscriptions feed and needs a YouTube sign-in. |
| 43 | `A10_music_feed` | **Music tab with content.** Section "Song mixes": 4 song rows plus a down-chevron to expand. Section "Trending songs for you": more song rows. Each row has a download icon. |

Notes:
- A3 and A8 are one reusable offline component.
- The More list is data-driven (name, logo, how-to text, app package, fallback URL). Adding a platform = one line.
- A9 and A10 need content sources and sign-in. See the master prompt for how to phase them.

---

## Group B: "How to download" guide screens

| Img | ID | What it shows |
|-----|----|---------------|
| 08 | `B1_howto_youtube` | Back arrow plus "How to download". Three numbered steps with an illustration card each: 1) Open [Platform], tap Share. 2) Tap "More". 3) Find the app in the share sheet. Big yellow button at the bottom: "Open [Platform]". |
| 09 | `B2_howto_pinterest` | Same template with a different illustration style (white cards, yellow ring, tapping hand). Button: "Open Pinterest". |
| 10 | `B3_howto_okru` | Same as B2 with the platform name swapped. |

One shared `HowToDownloadScreen(platform)` composable. Redraw the illustrations in our own style.

---

## Group C: Play tab (library and downloads)

| Img | ID | What it shows |
|-----|----|---------------|
| 12 | `C1_downloaded_list` | Header "Downloaded" with filter, trash and search icons. Rows: thumbnail, title (middle-truncated with a quality tag like "(360P)"), meta line (type icon, duration, divider, size), three-dot menu. |
| 13 | `C2_filter_menu` | Filter dropdown under the filter icon: Music only, Video only, Picture etc. |
| 37 | `C3_downloading_section` | **Active download.** Section "Downloading (1)" above "Downloaded". Row: thumbnail, title, blue progress bar, blue speed text on the left ("1.4MB/S"), grey percent on the right (75.9%), chevron. |
| 38 | `C4_downloaded_new_item` | Downloaded list after completion. The new item is on top. Its meta line has an extra **CC badge** after the size (subtitles available). The "Downloading" section is gone. |
| 39 | `C5_item_actions_sheet` | Bottom sheet from the three-dot menu. Header: thumbnail, full title, source domain link, pencil icon (rename). Actions: Lock into Vault, Convert to audio, Share, Delete file. |

---

## Group D: Settings

| Img | ID | What it shows |
|-----|----|---------------|
| 14 | `D1_settings_top` | Page title "Settings". **General:** Download settings, Notification settings, Theme. **Download tools:** Recover deleted files, WhatsApp status saver, Vault. **Phone clean:** Junk clean, Boost, Battery saver. |
| 15 | `D2_settings_bottom` | Rest of Phone clean (Large files clean, Trash clean, WhatsApp clean, Photos clean, App uninstaller, each with a size or count on the right). **Info:** Account (shows the user name on the right), Language (current language), Feedback, Share app, About. |
| 16 | `D3_download_settings` | Rows: Download path (shows the current path), Max download tasks ("Wi-Fi: 10 tasks / Mobile data: 2 tasks"), Download speed limit (Unlimited), Download via mobile data (toggle with subtitle). |
| 17 | `D4_notification_settings` | **Download notifications:** Download progress (on), Download completed (on). **Push notifications:** Recommended content, Tool notifications, Toolbar (all off). |
| 18 | `D5_theme` | "App theme": Use system setting (check), Light, Dark. |
| 25 | `D6_language` | "Suggested languages": English (US) with yellow check, Arabic, Deutsch. "All languages": long list with radio circles. |
| 26 | `D7_share_app_sheet` | Bottom sheet over Settings: app icon, app name, website link; "Share [app]" heading; grid of share targets (messengers, Bluetooth, an APK option, More). |
| 27 | `D8_send_feedback` | Title "Send feedback" with a mail icon on the right. "Details" (required, multiline, 0/1000 counter), "Contact details" (WhatsApp number or email), "Photos and videos (0/9)" with an add tile, disabled Send button. |
| 28 | `D9_about` | Centered logo, app name, version string, website link. "Check for updates" row (status "Up to date" plus spinner, chevron). Footer links: Policies & Guidelines, Credits; copyright line. |

---

## Group E: Download tools (Recover, Vault)

| Img | ID | What it shows |
|-----|----|---------------|
| 19 | `E1_recover_deleted` | Title "Select 0 files" (updates with the selection count). Tabs: All, Video, Audio, Photo, Other. Rows: select circle, thumbnail with a "21 days" badge (days since deletion), title, duration, size. Footer: "Files will be permanently deleted after 30 days" plus a link to deleted download history. Bottom: Delete and Recover buttons (disabled until selection). |
| 20 | `E2_vault_pin` | Back arrow, "Vault", three-dot menu. "Enter your password" with four PIN dots and a numeric keypad. |
| 21 | `E3_vault_home_empty` | Top bar: back, "Vault", three icons (lock now, multi-select, search). Tabs with counts: Video 5, Music, Photo 13. Empty state: folder-with-shield illustration, "Keep your private files here", "Files in Vault won't be seen in Play tab". Yellow extended FAB "+ LOCK". |
| 22 | `E4_vault_security` | "Security settings": Vault password (toggle on), Change password, Security email ("To reset password in case you forget it"). |
| 23 | `E5_vault_lock_fab_open` | Same as E3 with a dark scrim. The FAB has expanded into three yellow pills (Video, Music, Photo) with icons, plus a round grey X to close. |

---

## Group F: Share, quality picker and download flow (the core flow)

Flow order: **F1 > F2 > (F3/F4/F5) > (F6/F7) > F8 > C3 > C4 > F9 > C5**

| Img | ID | What it shows |
|-----|----|---------------|
| 29 | `F1_system_share_sheet` | The system share sheet opened from a video in another app (the video player is visible above). Shows the video URL with a copy button, system share shortcuts, and a grid of apps that includes our app. This is the entry point for the share-intent flow. |
| 30 | `F2_quality_sheet` | **"Download video as"** sheet sliding over the other app's video (translucent overlay, source app still visible above). Section **Music:** Fast (3.4 MB), Classic MP3 (3.6 MB). Section **Video:** Fast (240p, 7.8 MB, selected), High quality (720p, 29.9 MB). Row "More formats / All >". Yellow button at the bottom. |
| 31 | `F3_more_formats_music` | "More formats" page, Music: Fast (M4A 128K, "best for mobile play"), Classic MP3 70K (badge "Low"), MP3 128K, MP3 160K, MP3 320K (badge "Slow"). Each row: icon, title, optional badge, grey description, size, radio. |
| 32 | `F4_more_formats_video_1` | Video list, top: 144p (badge "Low", "Poor video quality"), 240p (selected, "Low quality for quick play"), 360p and 480p ("Normal quality for quick play"), 720p ("Clear view and quick play"), 1080p ("High details for full screen play"), 2K and 4K ("High details for big screen play"). |
| 33 | `F5_more_formats_video_2` | Same list scrolled to the end: 4K row and, below it, a **Subtitles/CC** row with a chevron. |
| 34 | `F6_subtitles_picker` | "Subtitles/CC" page. Top section: the video's available subtitle languages (including an auto-generated one) with radio circles. Section "Auto translate": a long alphabetical language list. Nothing selected. |
| 35 | `F7_subtitles_selected` | Same screen with two languages checked. It is **multi-select**. |
| 36 | `F8_download_started_dialog` | Centered dialog over the source app: yellow circular icon, "Download started!", buttons "Not now" (grey) and "View" (yellow). |
| 40 | `F9_completed_notification` | Notification shade: a notification with a green check, the video title, "Download completed, click to...", time, and a thumbnail on the right. Other notifications in the shade are unrelated; ignore them. |

Notes:
- In the original app the primary button is ad-gated ("Watch ad to download"). **BetterTube has no ads: the button says "Download".**
- The sheet is shown by a translucent activity over the source app (F1 > F2 > F8), so the user never leaves YouTube, TikTok or Instagram.

---

## Group G: Playlist download

| Img | ID | What it shows |
|-----|----|---------------|
| 41 | `G1_playlist_download` | Close (X) and title "Playlist download". A "Select all" row with a yellow check. List rows: check circle, 16:9 thumbnail with a duration badge, numbered title ("1. Title..."). Bottom yellow button "Download (66)" with a download icon. The count updates with the selection. |

---

## Group H: Account (optional, later)

| Img | ID | What it shows |
|-----|----|---------------|
| 24 | `H1_youtube_library` | Back arrow, round avatar, user name. Section "YouTube library": History, Playlists, Watch later (chevrons). Then: Restricted mode (toggle), Switch Account, Sign out. Needs a YouTube sign-in. |

---

## Not in the 43 screenshots (needs to be designed by us)
- In-app browser with media detection and the floating download button
- Built-in video/audio player
- Download detail sheet (pause, resume, cancel) behind the chevron in C3
- Search results list (after typing a keyword on A1)
- Clipboard "Download copied link?" banner

## Build priority

| Priority | Screens |
|----------|---------|
| **Core (first)** | App shell and theme, A1 search, F1-F8 share-to-download flow, C1-C5 Play tab, D1/D3/D4/D5 settings |
| **Next** | G1 playlist, B1-B3 how-to and A4-A7 platform list, D6 language, D8 feedback, D9 about, D7 share app |
| **Then** | E1 recover deleted, E2-E5 vault |
| **Later (needs content source or sign-in)** | A2 YouTube feed, A9 Sub feed, A10 Music feed, H1 account |
| **SKIP** | "Phone clean" tools (D1/D2: junk clean, boost, battery saver, large files, trash, WhatsApp clean, photos clean, app uninstaller), push notifications (recommended content, tool notifications, toolbar), ad-gated download button |
