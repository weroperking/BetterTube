# BetterTube Worker — Complete AI-Agent Blueprint (`backend/worker.md`)

> **Purpose:** This document is a self-contained specification for an AI agent (or engineer) to create, test, and deploy the **`bettertube-worker`** Cloudflare Worker repository from scratch.
>
> BetterTube (Android, GPLv3, currently **v1.3.2 / versionCode 10302**) sends **batched, compressed, anonymous telemetry packets** (events, KPIs, traces, structured logs, and sanitized crashes/errors) to this Worker **instead of talking directly to PostHog Cloud**. The Worker validates, rate-limits, scrubs, and forwards each packet to PostHog Cloud's `/batch/` endpoint while keeping **`POSTHOG_API_KEY` completely out of the Android APK**.

---

## 1. Repository Visibility: Private or Public?

**Recommendation: Make `bettertube-worker` a PRIVATE repository.**

Why:
- **Anti-abuse / operational security:** Keeping your rate-limit thresholds, heuristic abuse checks, internal routing, optional shared headers/HMAC logic, and Cloudflare config private makes it harder for spammers to craft bypasses against your Worker and burn your PostHog quota.
- **Zero secret leaks:** Even in a private repo, **never commit `POSTHOG_API_KEY`** (or any token). Store it exclusively in **Cloudflare Worker Secrets** (`wrangler secret put POSTHOG_API_KEY`).
- **Transparency still preserved:** The main **BetterTube Android app** repository remains **open-source (GPLv3)**. Users and auditors can inspect `TelemetrySchema.kt` and `BetterTubeTelemetry.kt` to verify *exactly* what leaves the device (random install UUID, no YouTube account IDs, no raw URLs, no titles, no cookies, no Vault contents, no file paths).
- **Optional public note:** In the Android repo's `README.md`, simply state that batched anonymous packets are sent to BetterTube's ingestion proxy before reaching PostHog Cloud.

---

## 2. System Architecture

```text
┌────────────────────────────────────────────────────────────────────────┐
│ BetterTube Android App (v1.3.2, GPLv3 — NO PostHog API key in APK)     │
│                                                                        │
│  BetterTubeTelemetry + Crash/Log/Trace/KPI Collector                   │
│   ├─ Allowlisted Events (sessions, dwell, downloads, confusion)        │
│   ├─ Window KPI Rollups (success rate, active sec, retries, latency)   │
│   ├─ Operation Traces (yt_dlp, metadata_fetch, ffmpeg_mux, download)   │
│   ├─ Structured Logs (WARN/ERROR codes, sanitized non-PII)             │
│   └─ Sanitized Crashes (App.kt UncaughtExceptionHandler + init errors) │
│                                                                        │
│  On-device Ring Buffer + Disk Queue (max 20 packets / 1 MB)            │
│   Flush triggers:                                                      │
│     • Every 60s while foregrounded                                     │
│     • Immediately on background (onStop)                               │
│     • When buffer reaches 50 items OR 64 KB                            │
│     • Fatal crash persisted to disk & flushed on next app launch       │
└───────────────────────────────┬────────────────────────────────────────┘
                                │ HTTPS POST /v1/packet
                                │ Content-Type: application/json
                                │ Content-Encoding: gzip (optional)
                                │ (1 HTTP request per ~60s packet)
                                ▼
┌────────────────────────────────────────────────────────────────────────┐
│ Cloudflare Edge + bettertube-worker (PRIVATE repo)                     │
│                                                                        │
│  1. Cloudflare WAF / Bot Fight Mode (free tier)                        │
│  2. Method & Route Guard (only GET /health & POST /v1/packet)          │
│  3. Body Size Guard (≤ 128 KB compressed, ≤ 512 KB decompressed)       │
│  4. Rate Limiter (per-IP + per-anon_id sliding window, Free-tier OK)   │
│  5. Idempotency Check (dedupe packet_id via Cache API / KV)            │
│  6. Strict Schema Validation + Timestamp Skew Check (±24h)             │
│  7. Defense-in-Depth PII Scrubber (URLs, emails, paths, cookies)       │
│  8. Item Caps + Sampling (drop invalid items, keep valid items)        │
│  9. PostHog Transformer (maps packet → PostHog /batch/ payload,        │
│     injects env.POSTHOG_API_KEY server-side)                           │
└───────────────────────────────┬────────────────────────────────────────┘
                                │ HTTPS POST ${POSTHOG_HOST}/batch/
                                │ (1 single upstream HTTP request!)
                                ▼
┌────────────────────────────────────────────────────────────────────────┐
│ PostHog Cloud (US: https://us.i.posthog.com | EU: https://eu.i.posthog)│
│  Receives clean, typed, anonymous events & exceptions                  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 3. Repository & Folder Structure (`bettertube-worker`)

Create a new private GitHub repository named **`bettertube-worker`** with this exact layout:

```text
bettertube-worker/
├── .github/
│   └── workflows/
│       └── deploy.yml            # CI: typecheck, test, wrangler deploy on main
├── src/
│   ├── index.ts                  # Worker entry point & router
│   ├── config.ts                 # Constants, rate limits, caps, allowlists
│   ├── env.ts                    # TypeScript Env bindings (secrets, vars, KV)
│   ├── routes/
│   │   ├── health.ts             # GET /health
│   │   └── packet.ts             # POST /v1/packet (main ingestion pipeline)
│   ├── middleware/
│   │   ├── sizeGuard.ts          # Compressed & decompressed size cap (anti zip-bomb)
│   │   ├── rateLimit.ts          # Per-IP + per-anon_id limiting (Cache API / KV)
│   │   ├── idempotency.ts        # Duplicate packet_id suppression
│   │   └── validate.ts           # Strict runtime schema validation (no heavy deps)
│   └── lib/
│       ├── types.ts              # TelemetryPacket v1 & PostHog batch types
│       ├── decompress.ts         # Safe streaming gzip decompression with byte cap
│       ├── sanitize.ts           # Defense-in-depth PII / URL / path / cookie scrubber
│       ├── posthog.ts            # Packet → PostHog /batch/ mapper + retry sender
│       └── response.ts           # Standardized JSON responses & security headers
├── test/
│   ├── packet.test.ts            # End-to-end Worker tests (valid, gzip, malformed)
│   ├── rateLimit.test.ts         # IP & anon_id throttle tests
│   ├── sanitize.test.ts          # Ensures URLs, emails, paths, cookies are stripped
│   └── posthog.test.ts           # Verifies exact PostHog /batch/ transformation
├── .dev.vars.example             # Local secret template (never commit .dev.vars)
├── .gitignore                    # Ignores .dev.vars, node_modules, .wrangler, dist
├── package.json                  # Scripts: dev, deploy, test, typecheck
├── tsconfig.json                 # Strict TypeScript for Cloudflare Workers
├── vitest.config.ts              # Vitest + @cloudflare/vitest-pool-workers
├── wrangler.toml                 # Cloudflare Worker configuration
└── README.md                     # Operator runbook & dashboard quick links
```

---

## 4. Endpoints Contract

Only two active endpoints exist. **All other paths and HTTP methods return `404 Not Found` or `405 Method Not Allowed`.**

### 4.1 `GET /health`
Lightweight uptime/liveness probe. **Must never expose secrets, env values, or PostHog config.**

- **Response `200 OK`:**
```json
{
  "ok": true,
  "service": "bettertube-worker",
  "schema_version": 1,
  "server_time_ms": 1798897200000
}
```

### 4.2 `POST /v1/packet`
Accepts one batched telemetry packet from the BetterTube Android app.

- **Required / supported headers:**
  - `Content-Type: application/json` (reject others with `415 Unsupported Media Type`)
  - `Content-Encoding: gzip` (optional, recommended for packets > 2 KB)
  - `X-BetterTube-Schema: 1` (optional hint; must match body `schema_version`)
  - `User-Agent: BetterTube/<version> (Android <api>)` (validated lightly; reject empty/obvious bot UAs if desired)
  - Optional future abuse guard: `X-BetterTube-Signature: sha256=<hex>` (HMAC using a rotating app header—note: client secrets in an OSS APK are only a speed bump, never true auth)

- **Success response `202 Accepted`:**
```json
{
  "ok": true,
  "packet_id": "9f1c2b3a-4d5e-6f7a-8b9c-0d1e2f3a4b5c",
  "accepted_count": 18,
  "dropped_count": 0,
  "deduplicated": false,
  "server_time_ms": 1798897200000,
  "next_flush_sec": 60
}
```
  - Clients can use `next_flush_sec` to dynamically slow down flushing during load spikes (e.g., Worker returns `180` if approaching PostHog quota).

- **Error responses:**
  | Status | Reason | Client Behavior |
  | --- | --- | --- |
  | `400 Bad Request` | Invalid JSON, invalid `schema_version`, missing `anon_id`/`packet_id`, clock skew > ±24h | Drop packet (do not retry infinitely) |
  | `405 Method Not Allowed` | Non-POST to `/v1/packet` | Drop |
  | `413 Payload Too Large` | > 128 KB compressed or > 512 KB decompressed | Split or drop packet |
  | `415 Unsupported Media Type` | Content-Type is not `application/json` or unsupported encoding | Drop |
  | `429 Too Many Requests` | Rate limit exceeded (includes `Retry-After` header in seconds) | Back off with jitter |
  | `502 Bad Gateway` | PostHog Cloud returned 5xx/network failure (after 1 quick Worker retry) | Queue locally, retry with exponential backoff |

- **CORS / Browser traffic:** BetterTube is a native Android app, **not a web app**. Do **not** send permissive `Access-Control-Allow-Origin: *`. Return `403` / `405` on `OPTIONS /v1/packet` to block browser-based spam scripts.

---

## 5. Packet Schema v1 (`TelemetryPacket`)

This schema directly mirrors BetterTube's existing `TelemetrySchema.kt` and `App.kt` crash handler, while adding `kpis`, `traces`, `logs`, and `crashes`.

### 5.1 Example Full Packet Payload
```json
{
  "schema_version": 1,
  "packet_id": "9f1c2b3a-4d5e-6f7a-8b9c-0d1e2f3a4b5c",
  "sent_at_ms": 1798897200000,
  "anon_id": "550e8400-e29b-41d4-a716-446655440000",
  "app": {
    "version": "1.3.2",
    "build_code": 10302,
    "abi": "arm64-v8a",
    "debug": false
  },
  "device": {
    "android_api": 35,
    "manufacturer": "Google",
    "language": "en",
    "region": "US",
    "theme_mode": "dark",
    "network_type": "wifi",
    "is_youtube_signed_in": false
  },
  "events": [
    {
      "event": "download_completed",
      "ts_ms": 1798897150000,
      "props": {
        "platform": "youtube",
        "media_type": "video",
        "source_surface": "share_intent",
        "format_choice": "quick_default",
        "duration_ms": 14230,
        "retry_count": 0
      }
    },
    {
      "event": "screen_dwell",
      "ts_ms": 1798897180000,
      "props": {
        "screen_name": "download",
        "previous_screen": "play",
        "duration_sec": 42,
        "actions_taken_count": 3
      }
    },
    {
      "event": "confusion_signal",
      "ts_ms": 1798897192000,
      "props": {
        "signal_type": "rage_tap",
        "screen_name": "search",
        "target_tag": "paste_link_button",
        "tap_count": 4,
        "window_ms": 1500
      }
    }
  ],
  "kpis": [
    {
      "window_start_ms": 1798897140000,
      "window_end_ms": 1798897200000,
      "active_sec": 60,
      "downloads_queued": 2,
      "downloads_completed": 1,
      "downloads_failed": 1,
      "downloads_canceled": 0,
      "downloads_retried": 1,
      "metadata_fetches": 2,
      "metadata_failures": 0,
      "browser_fallbacks": 0,
      "avg_download_ms": 14230,
      "avg_metadata_ms": 1850
    }
  ],
  "traces": [
    {
      "span_id": "a1b2c3d4e5f6",
      "operation": "metadata_fetch",
      "platform": "instagram",
      "ts_ms": 1798897160000,
      "duration_ms": 2340,
      "outcome": "error",
      "error_category": "auth_required"
    }
  ],
  "logs": [
    {
      "level": "WARN",
      "tag": "DownloaderV2",
      "code": "META_AUTH_REQUIRED",
      "message": "Extractor requested authentication; prompted browser fallback",
      "platform": "instagram",
      "ts_ms": 1798897160050
    }
  ],
  "crashes": [
    {
      "crash_id": "c7d8e9f0-1234-4567-89ab-cdef01234567",
      "fatal": true,
      "source": "uncaught_exception",
      "thread_group": "main",
      "exception_class": "java.lang.IllegalStateException",
      "error_category": "unknown",
      "sanitized_message": "Cannot perform action after state saved",
      "sanitized_stack_top": [
        "com.bettertube.app.ui.AppShellKt.showSheet(AppShell.kt:412)",
        "com.bettertube.app.MainActivity.onCreate(MainActivity.kt:88)"
      ],
      "app_version": "1.3.2",
      "yt_dlp_version": "2026.x.y",
      "ffmpeg_ready": true,
      "ts_ms": 1798897199000
    }
  ]
}
```

### 5.2 Strict Allowlists (must match `TelemetrySchema.kt`)

**Allowed `events[].event` values (15 exact names):**
- `app_session_started`
- `app_session_ended`
- `screen_viewed`
- `screen_dwell`
- `download_queued`
- `download_completed`
- `download_failed`
- `download_canceled`
- `download_retried`
- `metadata_fetch_outcome`
- `feature_used`
- `flow_opened`
- `flow_completed`
- `flow_abandoned`
- `confusion_signal`

**Allowed `events[].props` keys:**
`app_version`, `app_build_code`, `android_api`, `device_manufacturer`, `app_language`, `content_region`, `theme_mode`, `is_youtube_signed_in`, `is_debug`, `build_channel`, `environment`, `duration_sec`, `entry_source`, `network_type`, `screen_name`, `previous_screen`, `actions_taken_count`, `platform`, `media_type`, `source_surface`, `format_choice`, `duration_ms`, `latency_ms`, `retry_count`, `error_category`, `outcome`, `item_count`, `has_subtitles`, `opened_browser_fallback`, `feature_name`, `surface`, `flow_name`, `step_reached`, `time_spent_ms`, `reason`, `signal_type`, `target_tag`, `tap_count`, `window_ms`.

**Allowed `traces[].operation` values:**
`app_startup`, `ffmpeg_init`, `yt_dlp_init`, `aria2c_init`, `metadata_fetch`, `yt_dlp_extract`, `download_task`, `ffmpeg_mux`, `playlist_import`, `vault_decrypt`, `update_check`.

**Allowed `logs[].level` values:**
`INFO` (optional, drop by default in Worker unless `ALLOW_INFO_LOGS=true`), `WARN`, `ERROR`.

**Allowed `crashes[].source` values (matching `App.kt`):**
`uncaught_exception`, `ffmpeg_init`, `yt_dlp_init`, `aria2c_init`, `caught_fatal`.

### 5.3 Hard Per-Packet Caps (`src/config.ts`)
- `MAX_COMPRESSED_BYTES = 131_072` (128 KB)
- `MAX_DECOMPRESSED_BYTES = 524_288` (512 KB)
- `MAX_EVENTS_PER_PACKET = 100`
- `MAX_KPIS_PER_PACKET = 10`
- `MAX_TRACES_PER_PACKET = 50`
- `MAX_LOGS_PER_PACKET = 40`
- `MAX_CRASHES_PER_PACKET = 10`
- `MAX_STACK_FRAMES = 15` (each frame ≤ 180 chars)
- `MAX_LOG_MESSAGE_LEN = 200`
- `MAX_CLOCK_SKEW_MS = 86_400_000` (±24 hours)

> **Important:** Prefer **dropping individual invalid items** (and incrementing `dropped_count`) instead of rejecting the entire packet if the envelope itself is valid. That prevents a single buggy event from discarding a crucial crash report in the same packet.

---

## 6. Mapping Rules: Worker → PostHog Cloud (`/batch/`)

Send **one single HTTP POST** to `${env.POSTHOG_HOST}/batch/` per accepted packet:

```json
{
  "api_key": "<env.POSTHOG_API_KEY>",
  "batch": [ /* flattened PostHog events */ ]
}
```

Every mapped event includes:
- `distinct_id`: `packet.anon_id`
- `timestamp`: ISO-8601 string converted from item's `ts_ms` (preserves accurate timing across 60s batches and deferred crash uploads)
- `properties`: merged envelope context (`app_version`, `app_build_code`, `abi`, `android_api`, `device_manufacturer`, `app_language`, `content_region`, `theme_mode`, `network_type`, `is_youtube_signed_in`, **`is_debug: packet.app.debug`**, **`build_channel: packet.app.debug ? "debug" : "release"`**, **`environment: packet.app.debug ? "debug" : "production"`**, `packet_id`, `$process_person_profile: false` to save PostHog billing/person-profile costs if desired, or omit if you want person profiles for anonymous UUID cohorts)

Mapping per bucket:
| Packet Bucket | PostHog `event` Name | Key Properties |
| --- | --- | --- |
| `events[]` | Exact `item.event` (from allowlist) | Sanitized `item.props` |
| `kpis[]` | `kpi_snapshot` | `window_start_ms`, `window_end_ms`, `active_sec`, `downloads_queued`, `downloads_completed`, `downloads_failed`, `downloads_canceled`, `downloads_retried`, `metadata_fetches`, `metadata_failures`, `browser_fallbacks`, `avg_download_ms`, `avg_metadata_ms` |
| `traces[]` | `trace_span` | `span_id`, `operation`, `platform`, `duration_ms`, `outcome`, `error_category` |
| `logs[]` | `app_log` | `level`, `tag`, `code`, `message` (scrubbed), `platform` |
| `crashes[]` | `app_crash` **AND** `$exception` | `crash_id`, `fatal`, `source`, `thread_group`, `exception_class`, `error_category`, `sanitized_message`, `sanitized_stack_top` (joined `\n`), `yt_dlp_version`, `ffmpeg_ready`. Also emit `$exception` with `$exception_type`, `$exception_message`, and `$exception_list` so crashes appear inside PostHog's **Error tracking** tab automatically. |

---

## 7. Rate Limits, Quota Protection & Anti-Abuse Best Practices

### 7.1 Free-Plan Friendly Cloudflare Defaults
Design so the Worker runs comfortably on the **Cloudflare Workers Free Plan** (100,000 requests/day):
- **Client batching:** 1 request every **60 seconds** while active ≈ ~10–30 requests per user/day (vs. hundreds of per-event requests). Even 3,000–5,000 DAU stays well under the free tier.
- **Per-IP rate limit:** `20 req / 60s` and `200 req / 3600s` (blocks spam scripts from a single IP).
- **Per-`anon_id` rate limit:** `6 req / 60s` and `120 packets / 24h` (blocks runaway client loops or spoofed UUID reuse).
- **Note on Free-tier consistency:** Use **KV** (optional) or **Workers Cache API** (`caches.default`) per PoP for fast, zero-cost throttling. Cache API is best-effort per data center (good enough to block naive floods on Free tier). If you later upgrade to Workers Paid ($5/mo), swap `rateLimit.ts` to use **Durable Objects** or **Cloudflare Rate Limiting Binding** for globally atomic limits.
- **Packet idempotency:** Cache `packet_id` for **10 minutes** in `caches.default` (or KV with `expirationTtl: 600`). If the client retries a packet whose response timed out, return `202` with `deduplicated: true` **without re-sending to PostHog** (prevents duplicate billing and inflated download counts).

### 7.2 Zip-Bomb & Payload Abuse Protection
- Check `Content-Length` header early (if present and > `131_072` bytes, return `413` before buffering).
- When `Content-Encoding: gzip`, decompress via `DecompressionStream("gzip")` while **counting output bytes chunk-by-chunk** and abort immediately with `413` if output exceeds `524_288` bytes. Never call `await response.text()` unbounded on untrusted gzip input.

### 7.3 Defense-in-Depth PII Scrubbing (`src/lib/sanitize.ts`)
Even though the Android client scrubs data before sending, **never trust client input**. Re-scrub every string in the Worker:
- Redact URLs: `/https?:\/\/\S+/gi` → `[url]`
- Redact bare `www.` domains: `/\bwww\.\S+/gi` → `[url]`
- Redact email addresses: `/[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}/g` → `[email]`
- Redact Android/POSIX file paths: `/(\/storage\/|\/data\/|\/sdcard\/|content:\/\/|file:\/\/)\S+/gi` → `[path]`
- Redact auth/cookie tokens: `/(cookie|sessionid|sapisid|authorization|bearer|token|data_sync_id)[=:\s]+\S+/gi` → `[redacted]`
- Redact IPv4 addresses in log messages/stack traces.
- Strip unknown keys from `events[].props` (allowlist only).
- Truncate all strings to their bucket's max length.

### 7.4 PostHog API Quota Savings
1. **Batching:** One `/batch/` call per packet keeps PostHog ingestion cheap and avoids HTTP 429s.
2. **Debug-build tagging (enabled by default):** Set `ACCEPT_DEBUG_PACKETS = "true"` so AI Studio / local test builds are forwarded to PostHog instead of silently dropped, tagged on every event with `is_debug: true`, `build_channel: "debug"`, and `environment: "debug"` (vs. `false`, `"release"`, `"production"` for GitHub Actions release builds). This lets you filter debug vs. real users cleanly in any PostHog dashboard or insight.
3. **Log level gating:** Only forward `WARN` and `ERROR` logs by default (`env.ALLOW_INFO_LOGS === "true"` to override).
4. **Trace sampling:** Support `env.TRACE_SAMPLE_RATE` (default `"1.0"`; drop to `"0.2"` if volume grows large—always keep `outcome === "error"` traces at 100%).
5. **Kill switch:** Support `env.INGESTION_ENABLED` (`"true"` / `"false"`). During an active spam attack, flip to `"false"` in the Cloudflare dashboard to immediately shed load with `202` or `503` without redeploying code.
6. **Dynamic backoff hint:** Return `next_flush_sec` (default `60`; configurable via `env.NEXT_FLUSH_SEC`, e.g., `180` or `300` during traffic spikes).

### 7.5 Cloudflare Dashboard Hardening (Free Tier)
After deploying:
1. **Custom domain route** (recommended): `telemetry.yourdomain.com` instead of exposing `*.workers.dev`.
2. **Bot Fight Mode:** Enable in Cloudflare Dashboard → Security → Bots.
3. **WAF Custom Rule:** Allow `POST /v1/packet` and `GET /health`; challenge/block all other paths and empty `User-Agent` requests.
4. **Alerts:** Set a Cloudflare Workers usage notification at 75% of daily request quota and a PostHog billing/event-volume alert.

---

## 8. Configuration Files

### 8.1 `wrangler.toml`
```toml
name = "bettertube-worker"
main = "src/index.ts"
compatibility_date = "2026-01-01"
workers_dev = true # Set false after attaching a custom domain

[vars]
# US Cloud: https://us.i.posthog.com
# EU Cloud: https://eu.i.posthog.com
POSTHOG_HOST = "https://us.i.posthog.com"
INGESTION_ENABLED = "true"
ACCEPT_DEBUG_PACKETS = "true"
ALLOW_INFO_LOGS = "false"
TRACE_SAMPLE_RATE = "1.0"
NEXT_FLUSH_SEC = "60"
MAX_IP_PER_MIN = "20"
MAX_IP_PER_HOUR = "200"
MAX_ANON_PER_MIN = "6"
MAX_ANON_PER_DAY = "120"

# Optional KV namespace for cross-PoP idempotency & stricter limits:
# [[kv_namespaces]]
# binding = "RATE_KV"
# id = "YOUR_KV_NAMESPACE_ID"

# Secret (NEVER put this in wrangler.toml — set via CLI):
# npx wrangler secret put POSTHOG_API_KEY
```

### 8.2 `.dev.vars.example`
```env
POSTHOG_API_KEY=phc_REPLACE_WITH_YOUR_PROJECT_TOKEN
POSTHOG_HOST=https://us.i.posthog.com
ACCEPT_DEBUG_PACKETS=true
```

### 8.3 `.gitignore`
```gitignore
node_modules/
dist/
.wrangler/
.dev.vars
.env
.env.*
!.dev.vars.example
coverage/
```

### 8.4 `package.json`
```json
{
  "name": "bettertube-worker",
  "version": "1.0.0",
  "private": true,
  "type": "module",
  "scripts": {
    "dev": "wrangler dev",
    "deploy": "wrangler deploy",
    "typecheck": "tsc --noEmit",
    "test": "vitest run",
    "test:watch": "vitest"
  },
  "devDependencies": {
    "@cloudflare/vitest-pool-workers": "^0.8.0",
    "@cloudflare/workers-types": "^4.20250101.0",
    "typescript": "^5.7.0",
    "vitest": "^2.1.0",
    "wrangler": "^3.100.0"
  }
}
```
*(Zero runtime dependencies needed — smaller cold starts, smaller attack surface, faster deploys.)*

---

## 9. Step-by-Step Cloudflare Setup & Deployment Instructions

Run these commands locally after your AI agent scaffolds `bettertube-worker`:

1. **Create the private GitHub repository:**
   - Go to GitHub → New Repository → Name: **`bettertube-worker`** → Visibility: **Private**.
   - Clone it locally and place the generated files inside.

2. **Install dependencies and log into Cloudflare:**
   ```bash
   npm install
   npx wrangler login
   ```

3. **Verify tests and types before deploying:**
   ```bash
   npm run typecheck
   npm test
   ```

4. **Set your PostHog region in `wrangler.toml`:**
   - US Cloud: `POSTHOG_HOST = "https://us.i.posthog.com"`
   - EU Cloud: `POSTHOG_HOST = "https://eu.i.posthog.com"`

5. **Store your PostHog Project API Key as an encrypted Cloudflare Secret (NEVER in git or Android APK):**
   ```bash
   npx wrangler secret put POSTHOG_API_KEY
   # Paste your phc_... project token when prompted
   ```

6. **(Optional) Add a KV namespace for stronger idempotency/limits:**
   ```bash
   npx wrangler kv namespace create RATE_KV
   # Paste the returned id into wrangler.toml under [[kv_namespaces]]
   ```

7. **Deploy to Cloudflare:**
   ```bash
   npm run deploy
   ```
   Copy your live URL (e.g. `https://bettertube-worker.<subdomain>.workers.dev` or your custom domain `https://telemetry.yourdomain.com`).

8. **Smoke-test the deployed Worker:**
   ```bash
   # Health check
   curl -i https://YOUR_WORKER_URL/health

   # Test valid packet (set debug: false so it forwards to PostHog)
   curl -i -X POST https://YOUR_WORKER_URL/v1/packet \
     -H "Content-Type: application/json" \
     -d '{
       "schema_version": 1,
       "packet_id": "00000000-0000-4000-8000-000000000001",
       "sent_at_ms": '"$(date +%s000)"',
       "anon_id": "11111111-1111-4111-8111-111111111111",
       "app": { "version": "1.3.2", "build_code": 10302, "abi": "arm64-v8a", "debug": false },
       "device": { "android_api": 35, "manufacturer": "Google", "language": "en", "region": "US", "theme_mode": "dark", "network_type": "wifi", "is_youtube_signed_in": false },
       "events": [{ "event": "app_session_started", "ts_ms": '"$(date +%s000)"', "props": { "entry_source": "launcher" } }],
       "kpis": [],
       "traces": [],
       "logs": [],
       "crashes": []
     }'
   ```
   Confirm:
   - Worker returns `HTTP 202 Accepted` with `accepted_count: 1`.
   - Re-sending the **exact same** `packet_id` returns `deduplicated: true`.
   - Event `app_session_started` appears inside your PostHog Cloud Live Events tab within seconds.

9. **Set up GitHub Actions CI/CD (`.github/workflows/deploy.yml`):**
   - Add GitHub repo secrets `CLOUDFLARE_API_TOKEN` (Workers Scripts Edit permission) and `CLOUDFLARE_ACCOUNT_ID`.
   - Push to `main` → auto-runs `typecheck`, `test`, and `wrangler deploy`.

10. **Send the Worker URL back to BetterTube:**
    Once live, share your Worker URL (e.g., `https://telemetry.yourdomain.com`). The Android app will then be wired to flush 60s batched gzip packets directly to `POST /v1/packet` — with **no PostHog API key anywhere inside the APK**.

---

## 10. Copy-Paste Instructions for Your AI Agent

> Give this entire `worker.md` file to your AI agent along with the prompt below:

```text
Read worker.md completely and build the entire `bettertube-worker` Cloudflare Worker
repository matching every section, file path, endpoint contract, schema allowlist,
rate limiter, gzip byte-cap decompressor, PII scrubber, idempotency check, PostHog
/batch/ transformer, wrangler.toml, GitHub Actions deploy workflow, and Vitest suite.

Requirements:
- TypeScript strict mode, zero runtime npm dependencies.
- Never hardcode POSTHOG_API_KEY or commit .dev.vars.
- Handle individual malformed items gracefully (drop item, increment dropped_count).
- Run `npm run typecheck` and `npm test`, fix any issues, and show the exact outputs.
- Finish with the exact CLI commands I need to run `wrangler secret put POSTHOG_API_KEY`
  and `npm run deploy`.
```

---

## 11. Android Client Alignment Notes (Next Phase After Worker Is Live)

When BetterTube v1.3.2+ is wired to this Worker:
- Remove `POSTHOG_API_KEY` / `POSTHOG_HOST` from `.env.example` / `BuildConfig` (eliminating any APK secret warning completely).
- Add `TELEMETRY_WORKER_URL` (public endpoint URL, e.g. `https://telemetry.yourdomain.com/v1/packet`).
- Replace direct `PostHogAndroid` HTTP calls with a lightweight **60-second packet buffer** (`OkHttp` + `GZIPOutputStream`) that bundles:
  - `TelemetryEvents` (existing 15 events in `TelemetrySchema.kt`)
  - `kpis[]` (rolled up every 60s window)
  - `traces[]` (metadata fetch, yt-dlp, FFmpeg, download spans)
  - `logs[]` (`WARN`/`ERROR` codes, scrubbed)
  - `crashes[]` (captured inside `App.kt` before launching `CrashReportActivity`, persisted to disk, sent on next launch)
- Keep all privacy invariants: always-on (no opt-out toggle), random MMKV UUID, zero raw URLs/titles/cookies/Vault/YouTube account IDs, fully auditable in the open-source Android repository.

---

## 12. Quick Update Prompt for Existing `bettertube-worker` Deployment

Paste this to your `bettertube-worker` AI agent to enable debug builds (tagged clearly vs. release builds) and populate PostHog's **Error tracking** tab:

```text
Update bettertube-worker and redeploy to Cloudflare:
1. In wrangler.toml (and the live Cloudflare Worker vars), change:
   ACCEPT_DEBUG_PACKETS = "true"
2. In src/config.ts / validator allowlist, add: "is_debug", "build_channel", "environment".
3. In src/lib/posthog.ts, attach these properties to EVERY forwarded PostHog event
   (derived from packet.app.debug so already-installed APKs work too):
   - is_debug: packet.app.debug
   - build_channel: packet.app.debug ? "debug" : "release"
   - environment: packet.app.debug ? "debug" : "production"
4. In src/lib/posthog.ts, when mapping crashes[], emit BOTH the custom `app_crash`
   event AND a native PostHog `$exception` event with:
   - $exception_type: crash.exception_class
   - $exception_message: crash.sanitized_message
   - $exception_list: [{ type: crash.exception_class, value: crash.sanitized_message }]
   - $exception_fingerprint: `${crash.source}:${crash.exception_class}`
   so crashes automatically show up in PostHog's Error tracking tab.
5. Run `npm run typecheck && npm test`, commit/push to main, and redeploy to Cloudflare.
```
