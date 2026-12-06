# BetterTube — Open GitHub Issues

**Repository:** https://github.com/weroperking/BetterTube  
**Snapshot date:** 2026-12-06  
**Scope:** All open issues returned by GitHub search for `repo:weroperking/BetterTube is:issue is:open`.

There are **6 open issues** in this snapshot. Issue bodies are transcribed below. No issue attachments or comment attachments were present in the fetched issue bodies or comments at the time of export. Each issue had zero comments.

## Issue index

| Issue | Title | Attachments |
|---|---|---|
| [#23](https://github.com/weroperking/BetterTube/issues/23) | Broken site: www.reddit.com | None found |
| [#24](https://github.com/weroperking/BetterTube/issues/24) | Broken site: www.reddit.com | None found |
| [#25](https://github.com/weroperking/BetterTube/issues/25) | Broken site: music.youtube.com | None found |
| [#26](https://github.com/weroperking/BetterTube/issues/26) | Twitch VOD thumbnail missing and downloads stuck at 0% | None found |
| [#27](https://github.com/weroperking/BetterTube/issues/27) | Restore downloaded media after reinstall and add swipe navigation | None found |
| [#28](https://github.com/weroperking/BetterTube/issues/28) | Add engine integration CI and gate releases on the full platform test matrix | None found; test URLs are included inline |

---

## Issue #23 — Broken site: www.reddit.com

**Status:** Open  
**URL:** https://github.com/weroperking/BetterTube/issues/23  
**Created:** 2026-12-06  
**Attachments:** None found

### Site host
`www.reddit.com`

### yt-dlp version
`2026.12.06.003813`

### Error excerpt

```text
WARNING: [Reddit] Session request failed: HTTP Error 403: Blocked
WARNING: [Reddit] The extractor is attempting impersonation, but no impersonate target is available. If you encounter errors, then see  https://github.com/...  for information on installing the required dependencies
WARNING: [Reddit] 1y8hozu: Session request failed: HTTP Error 403: Blocked
ERROR: [Reddit] 1y8hozu: Account authentication is required. Use --cookies-from-browser or --cookies for the authentication. See  https://github.com/...  for how to manually pass cookies
```

### Device info
- App: `1.0.5 (10005)`
- Device: `OPPO CPH1911`
- Android: `11 (API 30)`

---

## Issue #24 — Broken site: www.reddit.com

**Status:** Open  
**URL:** https://github.com/weroperking/BetterTube/issues/24  
**Created:** 2026-12-06  
**Attachments:** None found

### Site host
`www.reddit.com`

### yt-dlp version
`2026.12.06.003813`

### Error excerpt

```text
WARNING: [Reddit] Session request failed: HTTP Error 403: Blocked
WARNING: [Reddit] The extractor is attempting impersonation, but no impersonate target is available. If you encounter errors, then see  https://github.com/...  for information on installing the required dependencies
WARNING: [Reddit] 1ycv1ep: Session request failed: HTTP Error 403: Blocked
ERROR: [Reddit] 1ycv1ep: Account authentication is required. Use --cookies-from-browser or --cookies for the authentication. See  https://github.com/...  for how to manually pass cookies
```

### Device info
- App: `1.0.5 (10005)`
- Device: `OPPO CPH1911`
- Android: `11 (API 30)`

---

## Issue #25 — Broken site: music.youtube.com

**Status:** Open  
**URL:** https://github.com/weroperking/BetterTube/issues/25  
**Created:** 2026-12-06  
**Attachments:** None found

### Site host
`music.youtube.com`

### yt-dlp version
`2026.12.06.003813`

### Error excerpt

```text
WARNING: [youtube] fNzWDihfDJM: android_vr client https formats require a GVS PO Token which was not provided. They will be skipped as they may yield HTTP Error 403. You can manually pass a GVS PO Token for this client with --extractor-args "youtube:po_token=android_vr.gvs+XXX". For more information, refer to  https://github.com/...
WARNING: Unable to download video thumbnail 50: The read operation timed out
ERROR: unable to download video data: HTTP Error 403: Forbidden
```

### Device info
- App: `1.0.5 (10005)`
- Device: `OPPO CPH1911`
- Android: `11 (API 30)`

---

## Issue #26 — Twitch VOD thumbnail missing and downloads stuck at 0%

**Status:** Open  
**URL:** https://github.com/weroperking/BetterTube/issues/26  
**Created:** 2026-12-06  
**Attachments:** None found

### Description
Twitch VODs are detected and their video information is retrieved, but the thumbnail image does not load.

When attempting to download the VOD, the download progress remains at 0% indefinitely and the download never completes.

### Expected behavior
- The Twitch VOD thumbnail should load when its video information is available.
- The download should start, show accurate progress, and complete successfully.

### Actual behavior
- Video metadata loads, but the thumbnail is missing.
- Download progress stays at 0% indefinitely.

---

## Issue #27 — Restore downloaded media after reinstall and add swipe navigation

**Status:** Open  
**URL:** https://github.com/weroperking/BetterTube/issues/27  
**Created:** 2026-12-06  
**Attachments:** None found

### 1. Restore downloaded media after reinstall

#### Description
When the app is uninstalled and then reinstalled, previously downloaded media files remain on the device inside the `BetterTube` folder. However, the reinstalled app does not detect them, so the Downloaded Media section appears empty.

The app seems to rely on its previous internal download records instead of discovering media that already exists on the device.

#### Expected behavior
- On installation or first launch after reinstall, scan the `BetterTube` folder for existing downloaded media.
- Rebuild or restore the app's downloaded-media list from the files found.
- Display the discovered videos, images, and audio files in the Downloaded Media section.
- Avoid downloading duplicate files or requiring users to download everything again.

#### Actual behavior
- Downloaded files remain in the `BetterTube` folder.
- The app does not rediscover or display those files after reinstall.

### 2. Add swipe navigation to the media viewer

#### Description
The current media player and image viewer open only the item selected from the list. To view another item, the user has to close the viewer and select the next item manually.

#### Expected behavior
When a media item is opened from a list, allow horizontal swipes to move to the previous or next item in that same list, following its existing order. This should work consistently across videos, images, and audio items, with the appropriate viewer or playback interface for each type.

The user should be able to browse the list without repeatedly closing the viewer and reopening individual items.

---

## Issue #28 — Add engine integration CI and gate releases on the full platform test matrix

**Status:** Open  
**URL:** https://github.com/weroperking/BetterTube/issues/28  
**Created:** 2026-12-06  
**Attachments:** None found. The regression test collection is embedded below.

### Goal
Add a CI pipeline for the media extraction/download engine. The pipeline must run before the existing release workflow in `release.yaml` is allowed to build and publish a release.

The test collection below is the initial regression matrix. Each URL represents a real-world test case for a platform and content type.

### Required workflow

1. Run the engine integration tests on changes targeting `main` (and on pull requests targeting `main`, where applicable).
2. Feed every URL in the test matrix into the relevant engine programmatically. Keep the platform, content type, URL, and engine/test-case identity attached to each result.
3. For each test case:
   - Resolve the URL and identify the expected platform/content type.
   - Run the extraction flow and record whether metadata was returned.
   - Attempt the download using the engine's normal download path.
   - Verify that the download completed and produced a valid, non-empty media output. Where applicable, verify the expected media structure (for example, multi-image posts or playlists) rather than treating metadata extraction alone as success.
4. Emit readable CI logs for every case, including:
   - Platform and content type
   - Input URL
   - Engine/test case
   - Metadata/extraction result
   - Download result and verification result
   - Error details when a step fails
5. Run the complete matrix. A single failed test case must fail the overall CI job/workflow; do not silently skip failures or report success based only on partial coverage.
6. Make the release workflow depend on successful CI. If CI fails, the release build, publishing, and release announcement must not run. Preserve the existing release behavior after the CI gate passes.

### Acceptance criteria

- The test matrix runs automatically for changes targeting `main`.
- Every listed test case is accounted for in the CI summary, including failures.
- Logs make it clear which platform, content type, URL, and engine failed.
- A case passes only when extraction and the expected download/output verification succeed.
- Any failed case produces a non-zero CI result and blocks the release workflow.
- A fully passing matrix allows the existing release workflow to proceed.
- Secrets or authenticated test credentials, if required by a platform, are supplied through GitHub Actions secrets; never hard-code them in the workflow or logs.

### Initial regression test collection

The following URLs are copied from the supplied `Bettertube test.md` collection. Preserve them as the baseline matrix; do not silently remove or replace cases.

#### Reddit

| Content type | URL |
|---|---|
| Image | https://www.reddit.com/r/AlexandriaEgy/s/KdBRi5iuQE |
| Multi images | https://www.reddit.com/r/egyfoods/s/uZ29KvexcR |
| Video | https://www.reddit.com/r/Masr_Memes/s/4KrxmJqMLg |

#### Facebook

| Content type | URL |
|---|---|
| Video | https://www.facebook.com/share/v/1E5pqxnacq/ |
| Multi images | https://www.facebook.com/share/15814sYK7Jt/ |
| Multi image | https://www.facebook.com/share/p/1EMQeYnbrp/ |

#### TikTok

| Content type | URL |
|---|---|
| Video | https://vm.tiktok.com/ZSsvkgMYo/ |
| Image | https://vm.tiktok.com/ZSsvka8dH/ |
| Multi images | https://vm.tiktok.com/ZSsvk3etV/ |

#### Instagram

| Content type | URL |
|---|---|
| Multi images | https://www.instagram.com/p/DgDu3-EI08l/?img_index=2&jplx=Yzd2ZDRsbjR5bzk4 |
| Video | https://www.instagram.com/reel/Dgmnkd_ROGX/?avpt=djFuMHdldGo4ZW81 |
| Image | https://www.instagram.com/p/DgfFE-xjUeT/?lqvp=dGE5N2U2NnM2ZDV1 |

#### YouTube

| Content type | URL |
|---|---|
| Video | https://youtu.be/fxV_7Plp1f8?si=vAoU8wXwYRGfk_Uo |
| Short | https://youtube.com/shorts/cVmc5XApZ0U?si=LEy4O4xNQa9_OzxD |
| Playlist | https://youtube.com/playlist?list=PLdNCznBZ77NqqZMrLPRb1RLm7LObOCb21&si=2RrMATD3iCXTu9Pe |

#### X

| Content type | URL |
|---|---|
| Multi images | https://x.com/VadimStrizheus/status/2129378137045901707?a=FkhPURqLZ8Orj6o7Oac&s=20 |
| Video | https://x.com/theo/status/2128945195287023872?a=pfKrnjrTxEGXKTmwcMA&s=20 |
| Image | https://x.com/bernoussama/status/2129357049435951392?a=pEXZna7wWwaOuw7ijR4&s=20 |

#### Pinterest

| Content type | URL |
|---|---|
| Video | https://pin.it/3NtfY89Pu |
| Image | https://pin.it/U5IP7gGhS |
| Multi images | https://pin.it/3zjbO76qI |

#### YouTube Music

| Content type | URL |
|---|---|
| Song | https://music.youtube.com/watch?v=fNzWDihfDJM |
| Album | https://music.youtube.com/playlist?list=OLAK5uy_mEnNiYvdllHTPwgwZh7rXxVtTZuHGpt7E&si=6XeWHZeUVEXAFBTw |
| Playlist | https://music.youtube.com/playlist?list=PL6cNvEgPhyguTTosBVc85GyPGVSCn6KhX&si=lgGgAAK1TQkAfvXz |

#### SoundCloud

| Content type | URL |
|---|---|
| Track | https://soundcloud.com/violinbutterflynet/8768434t |
| Short link | https://on.soundcloud.com/dNVwVsAMRdchnaJF6O |
| Playlist (Set) | https://soundcloud.com/banana_harm/sets/penetrating-squid |

#### Vimeo

| Content type | URL |
|---|---|
| Video | https://vimeo.com/63944696 |
| Staff Picks | https://vimeo.com/channels/staffpicks/132719619 |
| Showcase | https://vimeo.com/showcase/6931887 |

#### Twitch

| Content type | URL |
|---|---|
| VOD | https://www.twitch.tv/videos/2950711597 |
| Clip | https://clips.twitch.tv/MistyCorrectVelociraptorPicoMause |

#### Dailymotion

| Content type | URL |
|---|---|
| Video | https://www.dailymotion.com/video/x6pa9zc |
| Playlist | https://www.dailymotion.com/playlist/x718ct |

#### Threads

| Content type | URL |
|---|---|
| Post (threads.net) | https://www.threads.net/@roux_en_kai/post/DIUVU5NPGL9 |
| Video | https://www.threads.net/@ca.bhagyashreethakkar/post/DCqy3yNzDNy |
| Post (threads.com) | https://www.threads.com/@xxaz1arw/post/DaaIMeACKvC |

#### Snapchat

| Content type | URL |
|---|---|
| Spotlight | https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEniNoMPwAAYbW5naWZhZmR5AZ7wa5ofAZ7wa4VeAAAAAQ?share_id=9Ga1bhGYu8s&locale=en-US |
| Short link | https://t.snapchat.com/AYfk4lIq |

#### Bluesky

| Content type | URL |
|---|---|
| Image | https://bsky.app/profile/stopskeletons.bsky.social/post/3n3lchew4zs2m |
| Video | https://bsky.app/profile/splatartistotd.bsky.social/post/3munszifyu22x |
| Text / Thread | https://bsky.app/profile/bsky.app/post/3lqv2pprabs2i |

#### OK.ru

| Content type | URL |
|---|---|
| Video | https://ok.ru/video/7681093339859 |
| Video (alt) | https://ok.ru/video/17168814443041 |

#### Kwai

| Content type | URL |
|---|---|
| Video | https://kwai-video.com/p/iCX5ckt5 |
| Video (alt) | https://kwai-video.com/p/nCClaJcJ |

### Implementation notes

- Treat this as a CI/CD design and implementation task, not merely a manual test checklist.
- Inspect the current engine architecture and existing `release.yaml` before choosing the workflow structure.
- Keep the test matrix maintainable (for example, data-driven test cases) so new platforms and content types can be added without duplicating workflow logic.
- Ensure the release workflow has an explicit dependency on the successful CI workflow. A failed or cancelled required CI run must not permit a release.
- Do not assume all platforms expose the same media shape: the test runner must validate each case according to its declared content type.

---

## Agent handoff notes

- This file is a snapshot of the six open issues found in the repository at export time. Re-check GitHub before implementation in case issue states or descriptions have changed.
- Issues #23 and #24 are separate reports for Reddit with different reported Reddit post IDs in their error logs (`1y8hozu` and `1ycv1ep`).
- No attachments were returned by the issue/comment inspection. Do not assume screenshots, videos, or other uploaded files exist for these reports.
- Issue #28 contains the platform test collection inline; there is no separate attachment to retrieve.
