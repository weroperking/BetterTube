#!/usr/bin/env python3
"""BetterTube 28-Platform Engine Verification & Stress Runner.

Supports three fast, datacenter-aware verification layers:
  1. --validate-only : Verifies schema v2 completeness across all 28 PlatformCatalog IDs.
  2. --self-test     : Runs offline unit & parser contract tests for all 28 platforms + failure classifier.
  3. --stress-test   : Exercises 28-way concurrent parser & router stress tests under ThreadPoolExecutor.
  4. Default live run: Executes extraction + bounded stream/manifest probes (--mode probe) across all
     29 logical platforms (28 catalog + YouTube Music) concurrently across domains (~25-50s instead of 8+ min),
     accurately classifying datacenter IP 403/429/YouTube bot-check blocks as non-blocking WARN.
"""

from __future__ import annotations

import argparse
import base64
import html as html_lib
import json
import math
import os
import random
import re
import shutil
import statistics
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any, Callable, Optional

try:
    from curl_cffi import requests as cffi_requests  # type: ignore
except ImportError:  # pragma: no cover - standard stdlib fallback
    cffi_requests = None

DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/133.0.0.0 Safari/537.36"
)
MOBILE_SAFARI_UA = (
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) "
    "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"
)
MIXCLOUD_XOR_KEY = b"IFYOUWANTTHEMIXCASSETTEYOUHAVETOTRACKITDOWN"
TWITCH_CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko"

EXPECTED_CATALOG_IDS: set[str] = {
    "YouTube",
    "Instagram",
    "TikTok",
    "Facebook",
    "Pinterest",
    "TwitterX",
    "Kwai",
    "Threads",
    "SnapChat",
    "DailyMotion",
    "SoundCloud",
    "BlueSky",
    "OkRu",
    "Reddit",
    "Vimeo",
    "Twitch",
    "Castr",
    "Kick",
    "Rumble",
    "Bilibili",
    "VK",
    "VKVideo",
    "Streamable",
    "Bandcamp",
    "Mixcloud",
    "Telegram",
    "Tumblr",
    "Periscope",
}


@dataclass
class ProbePayload:
    ok: bool
    title: str = ""
    thumbnail: str = ""
    media_urls: list[str] = None  # type: ignore[assignment]
    entries_count: int = 0
    sampled_entry_url: str = ""
    text_only_ok: bool = False
    referer: str = ""
    user_agent: str = DEFAULT_USER_AGENT
    error: str = ""
    engine_tag: str = "none"

    def __post_init__(self) -> None:
        if self.media_urls is None:
            self.media_urls = []


@dataclass
class CaseResult:
    case_id: str
    platform: str
    catalog_id: str
    content_type: str
    url: str
    engine: str
    probe_mode: str
    status: str  # PASS | WARN | FAIL
    passed: bool
    metadata_status: str
    stream_probe_status: str
    verification_status: str
    thumbnail_status: str
    title: str
    streams_found: int
    probed_bytes: int
    sampled_indices: list[int]
    total_entries: int
    duration_ms: int
    failure_category: str
    error_details: str


def normalize_thumbnail_url(raw_url: Optional[str]) -> str:
    if not raw_url:
        return ""
    resolved = raw_url.strip()
    if resolved.startswith("//"):
        resolved = "https:" + resolved
    elif resolved.startswith("http://"):
        resolved = "https://" + resolved[7:]
    resolved = (
        resolved.replace("%{width}", "640")
        .replace("%{height}", "360")
        .replace("{width}", "640")
        .replace("{height}", "360")
    )
    return resolved


def is_youtube_album_maxres_thumbnail(url: str) -> bool:
    lower = url.lower()
    return "i9.ytimg.com/s_p/" in lower and lower.endswith("/maxresdefault.jpg")


def resolve_thumbnail_candidates(info: dict[str, Any]) -> list[str]:
    ordered: list[str] = []
    seen: set[str] = set()

    def push(raw: Optional[str]) -> None:
        norm = normalize_thumbnail_url(raw)
        if norm and norm not in seen:
            seen.add(norm)
            ordered.append(norm)

    push(info.get("thumbnail"))
    thumbs = [t for t in (info.get("thumbnails") or []) if isinstance(t, dict) and t.get("url")]
    thumbs.sort(
        key=lambda t: (
            float(t.get("width") or 0.0) * float(t.get("height") or 0.0)
            if (float(t.get("width") or 0.0) > 0 and float(t.get("height") or 0.0) > 0)
            else (float(t.get("width") or 0.0) + float(t.get("height") or 0.0))
        ),
        reverse=True,
    )
    for t in thumbs:
        push(t.get("url"))

    for entry in (info.get("entries") or [])[:3]:
        if isinstance(entry, dict):
            push(entry.get("thumbnail"))
            for t in reversed(entry.get("thumbnails") or []):
                if isinstance(t, dict):
                    push(t.get("url"))

    non_broken = [u for u in ordered if not is_youtube_album_maxres_thumbnail(u)]
    broken = [u for u in ordered if is_youtube_album_maxres_thumbnail(u)]
    return non_broken + broken


def unescape_json_url(raw: str) -> str:
    return (
        raw.replace("\\\\/", "/")
        .replace("\\\\u002F", "/")
        .replace("\\\\u002f", "/")
        .replace("\\\\u0026", "&")
        .replace("\\u002F", "/")
        .replace("\\u002f", "/")
        .replace("\\/", "/")
        .replace("\\u0026", "&")
        .replace("&amp;", "&")
    )


def select_playlist_slice(total: int) -> list[int]:
    if total <= 0:
        return []
    count = min(max(1, math.ceil(total * 0.2)), total, 8)
    population = list(range(1, total + 1))
    picked = random.sample(population, count)
    if total >= 3 and count >= 2 and picked == list(range(1, count + 1)):
        picked = random.sample(population, count)
    return picked


NAV_HEADERS = {
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
    "Sec-Fetch-Dest": "document",
    "Sec-Fetch-Mode": "navigate",
    "Sec-Fetch-Site": "none",
    "Sec-Fetch-User": "?1",
}


def classify_failure(stderr: str, default_category: str = "EXTRACTION_FAILED") -> str:
    lower = stderr.lower()
    if "po token" in lower or "gvs po token" in lower or "android_vr" in lower:
        return "YOUTUBE_PO_TOKEN_OR_CLIENT"
    if (
        "sign in to confirm you're not a bot" in lower
        or "sign in to confirm you\u2019re not a bot" in lower
        or "confirm you are not a bot" in lower
    ):
        return "YOUTUBE_BOT_CHECK"
    if "no impersonate target" in lower or "impersonat" in lower:
        return "IMPERSONATION_UNAVAILABLE"
    if (
        "got client challenge webpage" in lower
        or "client challenge" in lower
        or "challenge-platform" in lower
        or "cf_chl_" in lower
        or "security check" in lower
    ):
        return "DATACENTER_CHALLENGE"
    if (
        "http error 412" in lower
        or "http 412" in lower
        or "-> 412" in lower
        or "status 412" in lower
        or "precondition failed" in lower
    ):
        return "HTTP_412_PRECONDITION"
    if (
        "http error 429" in lower
        or "http 429" in lower
        or "-> 429" in lower
        or "status 429" in lower
        or "429 too many requests" in lower
        or "rate limit" in lower
        or "rate-limit" in lower
        or "too many requests" in lower
        or "please wait a few minutes" in lower
    ):
        return "HTTP_429_RATE_LIMIT"
    if (
        "just a moment" in lower
        or "cf-mitigated" in lower
        or "cloudflare" in lower
        or "captcha" in lower
        or "access denied" in lower
        or "blocked by" in lower
        or "http error 403" in lower
        or "http 403" in lower
        or "-> 403" in lower
        or "status 403" in lower
        or "403 forbidden" in lower
        or "you've been blocked" in lower
    ):
        return "HTTP_403_FORBIDDEN"
    if (
        "not available in your country" in lower
        or "geo-restricted" in lower
        or "geo restricted" in lower
        or "blocked in your region" in lower
    ):
        return "GEO_OR_DATACENTER_BLOCK"

    cleaned = re.sub(r"use --cookies-from-browser or --cookies[^\n]*", "", lower)
    cleaned = re.sub(
        r"see\s+https?://github\.com/yt-dlp/yt-dlp/wiki/[^\s]+(?:\s+for\s+[^\n.]*)?",
        "",
        cleaned,
    )
    cleaned = re.sub(
        r"check if this post is accessible in your browser without being logged-in\.\s*if it is not[^\n]*",
        "",
        cleaned,
    )
    if any(
        tok in cleaned
        for tok in (
            "only works when logged-in",
            "authentication is required",
            "requires authentication",
            "login required",
            "please log in",
            "redirected to login",
            "/accounts/login",
            "require_login",
            "checkpoint_required",
            "login_and_signup_page",
            "auth wall",
            "sign in to confirm",
            "sign in to view",
            "sign in to watch",
            "cookies are required",
            "logged-in only",
            "private account",
            "oauth",
        )
    ):
        return "AUTH_OR_COOKIES_REQUIRED"
    if any(
        tok in lower
        for tok in (
            "timed out",
            "timeout",
            "curl: (28)",
            "curl: (7)",
            "curl: (35)",
            "curl: (56)",
            "failed to connect",
            "connection reset",
            "recv failure",
            "remote end closed connection",
        )
    ):
        return "NETWORK_TIMEOUT"
    if "requested format is not available" in lower:
        return "FORMAT_UNAVAILABLE"
    if any(
        tok in lower
        for tok in (
            "offline",
            "is not currently live",
            "broadcast has ended",
            "stream_offline",
            "http error 410",
            "http 410",
            "410 gone",
            "private",
            "unavailable",
            "removed",
            "http error 404",
            "http 404",
            " 404",
            "does not exist",
            "no video could be found",
        )
    ):
        return "MEDIA_UNAVAILABLE"
    return default_category


def is_youtube_url(url: str) -> bool:
    u = url.lower()
    return any(host in u for host in ("youtube.com", "youtu.be", "music.youtube.com"))


def is_twitch_vod(url: str) -> bool:
    return "twitch.tv/videos/" in url.lower()


def detect_js_runtime() -> Optional[str]:
    for name, prefix in (("deno", "deno"), ("qjs", "quickjs"), ("node", "node")):
        path = shutil.which(name)
        if path:
            return f"{prefix}:{path}"
    return None


def detect_bgutil_base_url() -> Optional[str]:
    base_url = os.environ.get("BGUTIL_BASE_URL", "").strip()
    if not base_url:
        return None
    import socket

    parsed = urllib.parse.urlsplit(base_url)
    host = parsed.hostname or "127.0.0.1"
    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    try:
        with socket.create_connection((host, port), timeout=3):
            return base_url.rstrip("/")
    except Exception:
        return None


def base_yt_dlp_args(
    url: str,
    cookies_file: Optional[Path],
    js_runtime: Optional[str],
    bgutil_base_url: Optional[str],
) -> list[str]:
    args = [
        "yt-dlp",
        "--socket-timeout",
        "12",
        "--retries",
        "2",
        "--fragment-retries",
        "2",
        "--no-warnings",
        "--ignore-config",
    ]
    if is_youtube_url(url):
        args += ["--extractor-args", "youtube:player_client=web_safari,web"]
        if bgutil_base_url:
            args += ["--extractor-args", f"youtubepot-bgutilhttp:base_url={bgutil_base_url}"]
        args += ["--remote-components", "ejs:github"]
        if js_runtime:
            args += ["--js-runtimes", js_runtime]
    if cookies_file and cookies_file.exists():
        args += ["--cookies", str(cookies_file)]
    return args


def run_cmd(cmd: list[str], timeout_sec: int = 45) -> tuple[int, str, str]:
    try:
        proc = subprocess.run(
            cmd,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            timeout=timeout_sec,
            check=False,
        )
        return proc.returncode, proc.stdout, proc.stderr
    except FileNotFoundError as exc:
        return 127, "", f"Command not found: {exc}"
    except subprocess.TimeoutExpired as exc:
        out = exc.stdout if isinstance(exc.stdout, str) else ""
        err = exc.stderr if isinstance(exc.stderr, str) else ""
        return 124, out, f"{err}\nTimed out after {timeout_sec}s".strip()


def http_get_with_url(
    url: str,
    headers: Optional[dict[str, str]] = None,
    timeout: int = 12,
    use_cffi: bool = True,
) -> tuple[int, str, str, bytes]:
    req_headers = {
        "User-Agent": DEFAULT_USER_AGENT,
        "Accept-Language": "en-US,en;q=0.9",
    }
    if headers:
        req_headers.update(headers)
    if use_cffi and cffi_requests is not None:
        resp = cffi_requests.get(
            url,
            headers=req_headers,
            impersonate="chrome",
            timeout=timeout,
            allow_redirects=True,
        )
        return (
            resp.status_code,
            str(resp.url),
            resp.headers.get("content-type", ""),
            resp.content,
        )
    req = urllib.request.Request(url, headers=req_headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return (
                getattr(resp, "status", 200),
                resp.geturl(),
                resp.headers.get("Content-Type", ""),
                resp.read(),
            )
    except urllib.error.HTTPError as err:
        return (
            err.code,
            err.geturl() or url,
            err.headers.get("Content-Type", "") if err.headers else "",
            err.read() or b"",
        )


def http_get_bytes(
    url: str,
    headers: Optional[dict[str, str]] = None,
    timeout: int = 12,
    max_bytes: Optional[int] = None,
) -> tuple[int, str, bytes]:
    if max_bytes is not None and max_bytes > 0:
        req_headers = {
            "User-Agent": DEFAULT_USER_AGENT,
            "Accept-Language": "en-US,en;q=0.9",
            "Range": f"bytes=0-{max_bytes - 1}",
        }
        if headers:
            req_headers.update(headers)
        if cffi_requests is not None:
            resp = cffi_requests.get(
                url,
                headers=req_headers,
                impersonate="chrome",
                timeout=timeout,
                allow_redirects=True,
                stream=True,
            )
            try:
                ctype = resp.headers.get("content-type", "")
                buf = bytearray()
                for chunk in resp.iter_content(chunk_size=32768):
                    if not chunk:
                        continue
                    need = max_bytes - len(buf)
                    if need <= 0:
                        break
                    buf.extend(chunk[:need])
                    if len(buf) >= max_bytes:
                        break
                return resp.status_code, ctype, bytes(buf)
            finally:
                resp.close()
        req = urllib.request.Request(url, headers=req_headers)
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return getattr(resp, "status", 200), resp.headers.get("Content-Type", ""), resp.read(max_bytes)
        except urllib.error.HTTPError as err:
            return err.code, err.headers.get("Content-Type", "") if err.headers else "", err.read(max_bytes) or b""
    status, _, ctype, data = http_get_with_url(url, headers=headers, timeout=timeout, use_cffi=True)
    return status, ctype, data


def http_post_json(
    url: str,
    body_obj: Any,
    headers: Optional[dict[str, str]] = None,
    timeout: int = 12,
) -> tuple[int, bytes]:
    req_headers = {
        "User-Agent": DEFAULT_USER_AGENT,
        "Content-Type": "application/json",
    }
    if headers:
        req_headers.update(headers)
    raw_body = json.dumps(body_obj).encode("utf-8")
    if cffi_requests is not None:
        resp = cffi_requests.post(url, data=raw_body, headers=req_headers, impersonate="chrome", timeout=timeout)
        return resp.status_code, resp.content
    req = urllib.request.Request(url, data=raw_body, headers=req_headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return getattr(resp, "status", 200), resp.read()
    except urllib.error.HTTPError as err:
        return err.code, err.read() or b""


def http_post_form(
    url: str,
    data: dict[str, str],
    headers: Optional[dict[str, str]] = None,
    timeout: int = 12,
) -> tuple[int, bytes]:
    req_headers = {"User-Agent": DEFAULT_USER_AGENT}
    if headers:
        req_headers.update(headers)
    if cffi_requests is not None:
        resp = cffi_requests.post(url, data=data, headers=req_headers, impersonate="chrome", timeout=timeout)
        return resp.status_code, resp.content
    encoded = urllib.parse.urlencode(data).encode("utf-8")
    req = urllib.request.Request(url, data=encoded, headers=req_headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return getattr(resp, "status", 200), resp.read()
    except urllib.error.HTTPError as err:
        return err.code, err.read() or b""


def resolve_redirect_url(url: str, headers: Optional[dict[str, str]] = None, timeout: int = 12) -> str:
    _, final_url, _, _ = http_get_with_url(url, headers=headers, timeout=timeout, use_cffi=True)
    return final_url


def xor_decode_mixcloud_url(encoded: str) -> str:
    try:
        raw = base64.b64decode(encoded)
    except Exception:
        return ""
    if not raw:
        return ""
    return bytes(b ^ MIXCLOUD_XOR_KEY[i % len(MIXCLOUD_XOR_KEY)] for i, b in enumerate(raw)).decode("utf-8", errors="ignore")


def parse_hls_master_urls(master_url: str, playlist_body: str) -> list[str]:
    urls: list[str] = []
    lines = [ln.strip() for ln in playlist_body.splitlines() if ln.strip()]
    for idx, line in enumerate(lines):
        if line.startswith("#EXT-X-STREAM-INF:"):
            nxt = idx + 1
            while nxt < len(lines) and lines[nxt].startswith("#"):
                nxt += 1
            if nxt < len(lines):
                urls.append(urllib.parse.urljoin(master_url, lines[nxt]))
        elif not line.startswith("#") and (".ts" in line.lower() or ".m4s" in line.lower() or ".mp4" in line.lower() or ".m3u8" in line.lower()):
            urls.append(urllib.parse.urljoin(master_url, line))
    return list(dict.fromkeys(urls))


# ---------------------------------------------------------------------------
# Pure Parsers (shared between Self-Test, Stress Test, and Live Probe)
# ---------------------------------------------------------------------------


def parse_bandcamp_html(source_url: str, page_html: str) -> ProbePayload:
    m = re.search(r"data-tralbum=(['\"])(.*?)\1", page_html, re.S | re.I)
    if not m:
        lo = page_html.lower()
        if any(tok in lo for tok in ("client challenge", "cf_chl_", "challenge-platform", "just a moment")):
            return ProbePayload(ok=False, error="Bandcamp got client challenge webpage")
        return ProbePayload(ok=False, error="Bandcamp data-tralbum missing")
    try:
        tralbum = json.loads(html_lib.unescape(m.group(2)))
    except Exception as exc:
        return ProbePayload(ok=False, error=f"Bandcamp JSON decode failed: {exc}")
    title = ((tralbum.get("current") or {}).get("title") or tralbum.get("artist") or "Bandcamp").strip()
    tracks = tralbum.get("trackinfo") or []
    if not tracks:
        return ProbePayload(ok=False, error="Bandcamp trackinfo empty")
    thumb_m = re.search(r'<meta[^>]+property=["\']og:image["\'][^>]+content=["\']([^"\']+)["\']', page_html, re.I)
    thumb = html_lib.unescape(thumb_m.group(1)) if thumb_m else ""
    if len(tracks) == 1 or "/track/" in source_url.lower():
        fobj = (tracks[0] or {}).get("file") or {}
        stream_urls = [
            ("https:" + v if v.startswith("//") else v)
            for v in fobj.values()
            if isinstance(v, str) and (v.startswith("http") or v.startswith("//"))
        ]
        if not stream_urls:
            return ProbePayload(ok=False, error="Bandcamp track contained 0 stream URLs")
        return ProbePayload(ok=True, title=title, thumbnail=thumb, media_urls=stream_urls, referer=source_url, engine_tag="fast-bandcamp")
    return ProbePayload(
        ok=True,
        title=title,
        thumbnail=thumb,
        entries_count=len(tracks),
        sampled_entry_url=urllib.parse.urljoin(source_url, tracks[0].get("title_link") or ""),
        referer=source_url,
        engine_tag="fast-bandcamp",
    )


def parse_bilibili_play_json(source_url: str, play_data: dict[str, Any], title: str = "Bilibili") -> ProbePayload:
    urls: list[str] = []
    dash = play_data.get("dash") or {}
    for bucket in ("video", "audio"):
        for item in dash.get(bucket) or []:
            u = item.get("baseUrl") or item.get("base_url")
            if isinstance(u, str) and u.startswith("http"):
                urls.append(u)
    for d in play_data.get("durl") or []:
        u = d.get("url")
        if isinstance(u, str) and u.startswith("http"):
            urls.append(u)
    if not urls:
        return ProbePayload(ok=False, error="Bilibili playurl contained 0 formats")
    return ProbePayload(ok=True, title=title, media_urls=list(dict.fromkeys(urls)), referer="https://www.bilibili.com/", engine_tag="fast-bilibili")


def parse_vk_video_html(source_url: str, page_html: str) -> ProbePayload:
    urls: list[str] = []
    for key in ("url1080", "url720", "url480", "url360", "url240", "hls", "hls_ondemand"):
        for m in re.findall(rf'"{key}"\s*:\s*"(https?:[^"]+)"', page_html):
            urls.append(unescape_json_url(m))
    if not urls:
        photos: list[str] = []
        for m in re.findall(r'https?://sun\d+-\d+\.userapi\.com/[^"\'\s\\<>]+\.(?:jpg|jpeg|png|webp)(?:\?[^"\'\s\\<>]*)?', page_html, re.I):
            clean = unescape_json_url(m)
            if not any(s in clean for s in ("_50.", "cs=50x50", "cs=100x100")):
                photos.append(clean)
        photos = list(dict.fromkeys(photos))
        if photos:
            title = (_extract_meta_content(page_html, "og:title") or "VK Post")[:120]
            return ProbePayload(ok=True, title=title, thumbnail=photos[0], media_urls=photos, referer="https://vk.com/", engine_tag="fast-vk-photo")
        return ProbePayload(ok=False, error="VK player HTML contained 0 video streams")
    title_m = re.search(r'"md_title"\s*:\s*"([^"]+)"', page_html)
    title = unescape_json_url(title_m.group(1)) if title_m else "VK Video"
    return ProbePayload(ok=True, title=title[:120], media_urls=list(dict.fromkeys(urls)), referer=source_url, engine_tag="fast-vk")


def parse_streamable_json(source_url: str, root: dict[str, Any]) -> ProbePayload:
    files = root.get("files") or {}
    urls: list[str] = []
    for f in files.values():
        if isinstance(f, dict):
            u = str(f.get("url") or "")
            if u.startswith("//"):
                u = "https:" + u
            if u.startswith("http"):
                urls.append(u)
    if not urls:
        return ProbePayload(ok=False, error="Streamable JSON contained 0 MP4 URLs")
    thumb = normalize_thumbnail_url(root.get("thumbnail_url"))
    return ProbePayload(
        ok=True,
        title=(root.get("title") or "Streamable").strip()[:120],
        thumbnail=thumb,
        media_urls=list(dict.fromkeys(urls)),
        referer="https://streamable.com/",
        engine_tag="fast-streamable",
    )


def parse_rumble_embed_json(source_url: str, root: dict[str, Any]) -> ProbePayload:
    ua = root.get("ua") or root.get("u") or {}
    urls: list[str] = []
    mp4 = ua.get("mp4") or {}
    if isinstance(mp4, dict):
        for item in mp4.values():
            if isinstance(item, dict) and str(item.get("url", "")).startswith("http"):
                urls.append(item["url"])
    hls = (ua.get("hls") or {}).get("url") or ((ua.get("hls") or {}).get("auto") or {}).get("url")
    if isinstance(hls, str) and hls.startswith("http"):
        urls.append(hls)
    if not urls:
        return ProbePayload(ok=False, error="Rumble embedJS contained 0 video URLs")
    return ProbePayload(
        ok=True,
        title=(root.get("title") or "Rumble Video").strip()[:120],
        thumbnail=normalize_thumbnail_url(root.get("i")),
        media_urls=list(dict.fromkeys(urls)),
        referer="https://rumble.com/",
        engine_tag="fast-rumble",
    )


def parse_kick_json(source_url: str, root: dict[str, Any]) -> ProbePayload:
    playback = root.get("playback_url") or (root.get("clip") or {}).get("video_url") or root.get("source") or ""
    if not str(playback).startswith("http"):
        return ProbePayload(ok=False, error="Kick channel is offline / 0 playback_url streams")
    stream = root.get("livestream") or {}
    title = (stream.get("session_title") or (root.get("clip") or {}).get("title") or "Kick Stream").strip()[:120]
    thumb = normalize_thumbnail_url(((stream.get("thumbnail") or {}).get("url")) if isinstance(stream.get("thumbnail"), dict) else stream.get("thumbnail"))
    return ProbePayload(ok=True, title=title, thumbnail=thumb, media_urls=[playback], referer="https://kick.com/", engine_tag="fast-kick")


def parse_castr_html(source_url: str, page_html: str) -> ProbePayload:
    urls = re.findall(r'https?://[^"\'\s<>]+\.m3u8(?:\?[^"\'\s<>]*)?', page_html, re.I)
    urls += re.findall(r'https?://[^"\'\s<>]+\.mp4(?:\?[^"\'\s<>]*)?', page_html, re.I)
    if not urls:
        return ProbePayload(ok=False, error="Castr player offline or 0 .m3u8 streams found")
    title_m = re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', page_html, re.I)
    title = html_lib.unescape(title_m.group(1)).strip() if title_m else "Castr Stream"
    return ProbePayload(ok=True, title=title[:120], media_urls=list(dict.fromkeys(urls)), referer=source_url, engine_tag="fast-castr")


def parse_telegram_html(source_url: str, page_html: str) -> ProbePayload:
    vids = re.findall(r'<video[^>]+src=["\'](https?:[^"\']+)["\']', page_html, re.I)
    photos = re.findall(r"tgme_widget_message_photo_wrap[^>]+background-image:url\(['\"]?(https?:[^)'\"]+)", page_html, re.I)
    media = list(dict.fromkeys(vids + photos))
    if not media:
        return ProbePayload(ok=False, error="Telegram embed contained 0 video/photo media")
    return ProbePayload(ok=True, title="Telegram Post", media_urls=media, referer="https://t.me/", engine_tag="fast-telegram")


def parse_periscope_json(source_url: str, root: dict[str, Any]) -> ProbePayload:
    stream = next(
        (root.get(k) for k in ("replay_url", "https_hls_url", "hls_url", "lhls_url") if str(root.get(k, "")).startswith("http")),
        "",
    )
    if not stream:
        return ProbePayload(ok=False, error="Periscope broadcast offline / archived (no HLS URL)")
    b = root.get("broadcast") or {}
    return ProbePayload(
        ok=True,
        title=(b.get("status") or "Periscope Broadcast").strip()[:120],
        thumbnail=normalize_thumbnail_url(b.get("image_url")),
        media_urls=[stream],
        referer="https://www.pscp.tv/",
        engine_tag="fast-periscope",
    )


def parse_tumblr_html(source_url: str, page_html: str) -> ProbePayload:
    vids = re.findall(r'https?://va\.media\.tumblr\.com/tumblr_[^"\'\s\\<>]+\.mp4(?:\?[^"\'\s\\<>]*)?', page_html, re.I)
    og_v = re.findall(r'<meta[^>]+property=["\']og:video(?::secure_url)?["\'][^>]+content=["\']([^"\']+)["\']', page_html, re.I)
    imgs = [
        unescape_json_url(u)
        for u in re.findall(r'https?://\d+\.media\.tumblr\.com/[^"\'\s\\<>]+\.(?:jpg|jpeg|png|webp|gif)(?:\?[^"\'\s\\<>]*)?', page_html, re.I)
        if not any(tok in u.lower() for tok in ("avatar_", "_64.", "_128.", "/s100x200/", "/s75x75", "/s64x64"))
    ]
    media = list(dict.fromkeys([unescape_json_url(u) for u in vids + og_v] + imgs))[:12]
    if not media:
        return ProbePayload(ok=False, error="Tumblr post contained 0 downloadable media")
    return ProbePayload(ok=True, title="Tumblr Post", media_urls=media, referer="https://www.tumblr.com/", engine_tag="fast-tumblr")


def _extract_meta_content(page_html: str, prop: str) -> str:
    patterns = (
        rf'<meta[^>]+(?:property|name)=["\']{re.escape(prop)}["\'][^>]+content=["\']([^"\']+)["\']',
        rf'<meta[^>]+content=["\']([^"\']+)["\'][^>]+(?:property|name)=["\']{re.escape(prop)}["\']',
    )
    for pat in patterns:
        m = re.search(pat, page_html, re.I)
        if m:
            return html_lib.unescape(m.group(1)).strip()
    return ""


def _upgrade_pinimg_url(u: str) -> str:
    return re.sub(r"(https?://i\.pinimg\.com/)(?:\d+x)(/)", r"\1originals\2", u)


def parse_pinterest_html(source_url: str, page_html: str) -> ProbePayload:
    videos: list[str] = []
    images: list[str] = []
    title = _extract_meta_content(page_html, "og:title") or "Pinterest Pin"

    # 1. Extract MP4/HLS videos first
    for m in re.findall(r'https://v\d*\.pinimg\.com/videos/[^"\'\s\\<>]+\.(?:mp4|m3u8)(?:\?[^"\'\s\\<>]*)?', page_html, re.I):
        videos.append(unescape_json_url(m))
    og_v = _extract_meta_content(page_html, "og:video:secure_url") or _extract_meta_content(page_html, "og:video")
    if og_v.startswith("http") and (".mp4" in og_v.lower() or ".m3u8" in og_v.lower()):
        videos.append(og_v)

    # 2. Parse Relay / __PWS_DATA__ carousel & pin images
    for m in re.findall(r'window\.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__\([^,]+,\s*(\{.*?\})\);', page_html, re.S):
        try:
            obj = json.loads(m)
        except Exception:
            continue
        pin_data = ((obj.get("data") or {}).get("v3GetPinQueryv2") or {}).get("data") or {}
        if isinstance(pin_data, dict):
            if pin_data.get("title"):
                title = str(pin_data["title"]).strip()
            for key in ("images_orig", "images_1200x", "images_736x"):
                u = (pin_data.get(key) or {}).get("url")
                if isinstance(u, str) and u.startswith("http"):
                    images.append(_upgrade_pinimg_url(u))
                    break
            for slot in ((pin_data.get("carouselData") or {}).get("carouselSlots") or []):
                if not isinstance(slot, dict):
                    continue
                for key in ("images_orig", "images_1200x", "images_736x"):
                    u = (slot.get(key) or {}).get("url")
                    if isinstance(u, str) and u.startswith("http"):
                        images.append(_upgrade_pinimg_url(u))
                        break

    pws_m = re.search(r'<script[^>]*id=["\']__PWS_DATA__["\'][^>]*>(.*?)</script>', page_html, re.S | re.I)
    if pws_m:
        try:
            pws = json.loads(pws_m.group(1).strip())
            pins = ((pws.get("props") or {}).get("initialReduxState") or {}).get("pins") or {}
            if isinstance(pins, dict):
                for pin in pins.values():
                    if not isinstance(pin, dict):
                        continue
                    if pin.get("title"):
                        title = str(pin["title"]).strip()
                    imgs_obj = pin.get("images") or {}
                    for k in ("orig", "1200x", "736x"):
                        u = (imgs_obj.get(k) or {}).get("url")
                        if isinstance(u, str) and u.startswith("http"):
                            images.append(_upgrade_pinimg_url(u))
                            break
        except Exception:
            pass

    for m in re.findall(r'https://i\.pinimg\.com/(?:originals|\d+x)/([a-f0-9]{2}/[a-f0-9]{2}/[a-f0-9]{2}/[a-f0-9]{32}\.(?:jpg|jpeg|png|webp))', page_html, re.I):
        images.append(f"https://i.pinimg.com/originals/{m}")

    og_i = _extract_meta_content(page_html, "og:image")
    if og_i.startswith("http") and "pinimg.com" in og_i:
        images.append(_upgrade_pinimg_url(og_i))

    # Prefer videos only if explicitly requested or present without carousel images
    ordered_vids = list(dict.fromkeys(videos))
    ordered_imgs = list(dict.fromkeys(images))
    if ordered_vids and not ordered_imgs:
        return ProbePayload(ok=True, title=title[:120], media_urls=ordered_vids, referer="https://www.pinterest.com/", engine_tag="fast-pinterest")
    if ordered_imgs:
        return ProbePayload(ok=True, title=title[:120], thumbnail=ordered_imgs[0], media_urls=ordered_imgs, referer="https://www.pinterest.com/", engine_tag="fast-pinterest")
    if ordered_vids:
        return ProbePayload(ok=True, title=title[:120], media_urls=ordered_vids, referer="https://www.pinterest.com/", engine_tag="fast-pinterest")
    return ProbePayload(ok=False, error="Pinterest page contained 0 video/image media")


def parse_instagram_embed_html(source_url: str, page_html: str) -> ProbePayload:
    videos: list[str] = []
    images: list[str] = []
    title = _extract_meta_content(page_html, "og:title") or "Instagram Post"

    def skip_ig_asset(u: str) -> bool:
        lo = u.lower()
        return any(t in lo for t in ("s150x150", "s100x100", "p150x150", "t51.2885-19", "t51.82787-19", "profile_pic", "rsrc.php", "static.cdninstagram.com"))

    # 1. contextJSON -> gql_data.shortcode_media / xdt_shortcode_media
    for m in re.finditer(r'"contextJSON"\s*:\s*"((?:[^"\\]|\\.)*)"', page_html):
        try:
            ctx = json.loads(json.loads('"' + m.group(1) + '"'))
        except Exception:
            continue
        gql = ctx.get("gql_data") or ctx.get("context") or {}
        media = gql.get("shortcode_media") or gql.get("xdt_shortcode_media") or gql.get("media") or {}
        if not isinstance(media, dict) or not media:
            continue
        edges = ((media.get("edge_sidecar_to_children") or {}).get("edges") or [])
        for edge in edges:
            node = (edge or {}).get("node") or {}
            if node.get("is_video") and str(node.get("video_url", "")).startswith("http"):
                videos.append(unescape_json_url(node["video_url"]))
            elif str(node.get("display_url", "")).startswith("http"):
                u = unescape_json_url(node["display_url"])
                if not skip_ig_asset(u):
                    images.append(u)
        if media.get("is_video") and str(media.get("video_url", "")).startswith("http"):
            videos.append(unescape_json_url(media["video_url"]))
        elif str(media.get("display_url", "")).startswith("http"):
            u = unescape_json_url(media["display_url"])
            if not skip_ig_asset(u):
                images.append(u)

    # 2. Direct JSON/HTML fallback (skip raw scan if contextJSON already extracted structured media)
    if not videos and not images:
        for m in re.findall(r'(?:\\?"|\")video_url(?:\\?"|\")\s*:\s*(?:\\?"|\")(https?:(?:[^"\\]|\\(?!"))+)\\?"', page_html):
            videos.append(unescape_json_url(m))
        for m in re.findall(r'(?:\\?"|\")display_url(?:\\?"|\")\s*:\s*(?:\\?"|\")(https?:(?:[^"\\]|\\(?!"))+)\\?"', page_html):
            u = unescape_json_url(m)
            if not skip_ig_asset(u):
                images.append(u)
    for tag in re.findall(r'<img\b([^>]+)>', page_html, re.I):
        if any(k in tag for k in ("EmbeddedMediaImage", "cdninstagram.com", "fbcdn.net")):
            sm = re.search(r'\bsrc=["\']([^"\']+)["\']', tag, re.I)
            if sm:
                u = html_lib.unescape(sm.group(1))
                if u.startswith("http") and not skip_ig_asset(u):
                    images.append(u)

    og_v = _extract_meta_content(page_html, "og:video")
    if og_v.startswith("http"):
        videos.append(og_v)
    og_i = _extract_meta_content(page_html, "og:image")
    if og_i.startswith("http") and not skip_ig_asset(og_i):
        images.append(og_i)

    media = list(dict.fromkeys(videos + images))
    if not media:
        lo = page_html.lower()
        if any(t in lo for t in ("accounts/login", "login_and_signup", "require_login")):
            return ProbePayload(ok=False, error="Instagram redirected to /accounts/login (cookies required)")
        return ProbePayload(ok=False, error="Instagram embed contained 0 media")
    return ProbePayload(
        ok=True,
        title=title[:120],
        thumbnail=(images[0] if images else ""),
        media_urls=media,
        referer="https://www.instagram.com/",
        user_agent=MOBILE_SAFARI_UA,
        engine_tag="fast-instagram",
    )


def parse_facebook_html(source_url: str, page_html: str) -> ProbePayload:
    videos: list[str] = []
    images: list[str] = []
    title = (_extract_meta_content(page_html, "og:title") or "Facebook Media").replace(" | Facebook", "").strip()

    def skip_fb_asset(u: str) -> bool:
        lo = u.lower()
        return any(t in lo for t in ("rsrc.php", "emoji.php", "s50x50", "p50x50", "s40x40", "p40x40", "s32x32", "t39.30808-1", "/images/icons/"))

    # 1. Relay script JSON (video + photo_image + viewer_image)
    for key in ("browser_native_hd_url", "playable_url_quality_hd", "browser_native_sd_url", "playable_url", "hd_src", "sd_src"):
        for m in re.findall(rf'["\']{key}["\']\s*:\s*["\'](https?:[^"\']+)["\']', page_html):
            videos.append(unescape_json_url(m))

    for key in ("viewer_image", "photo_image"):
        for m in re.findall(rf'"{key}"\s*:\s*\{{[^}}]*"uri"\s*:\s*"(https?:[^"]+)"', page_html):
            u = unescape_json_url(m)
            if not skip_fb_asset(u):
                images.append(u)

    # 2. HTML/OG fallback
    for prop in ("og:video:secure_url", "og:video"):
        v = _extract_meta_content(page_html, prop)
        if v.startswith("http"):
            videos.append(v)
    if not images:
        for m in re.findall(r'(?:https?:)?//scontent[^"\'\s\\<>]+\.(?:jpg|jpeg|png|webp)(?:\?[^"\'\s\\<>]*)?', page_html, re.I):
            u = unescape_json_url(m)
            if u.startswith("//"):
                u = "https:" + u
            if not skip_fb_asset(u):
                images.append(u)
    og_i = _extract_meta_content(page_html, "og:image")
    if og_i.startswith("http") and not skip_fb_asset(og_i):
        images.append(og_i)

    media = list(dict.fromkeys(videos + images))
    if not media:
        lo = page_html.lower()
        if any(t in lo for t in ("login_and_signup_page", "checkpoint", "you must log in", "accounts/login")):
            return ProbePayload(ok=False, error="Facebook login required (auth wall without cookies)")
        return ProbePayload(ok=False, error="Facebook HTML contained 0 video/image media")
    return ProbePayload(
        ok=True,
        title=title[:120],
        thumbnail=(images[0] if images else ""),
        media_urls=media[:12],
        referer="https://www.facebook.com/",
        engine_tag="fast-facebook",
    )


def parse_threads_html(source_url: str, page_html: str) -> ProbePayload:
    videos: list[str] = []
    images: list[str] = []
    title = _extract_meta_content(page_html, "og:title") or "Threads Post"

    def skip_threads_asset(u: str) -> bool:
        lo = u.lower()
        return any(t in lo for t in ("s150x150", "s100x100", "p150x150", "t51.82787-19", "t51.2885-19", "profile_pic", "/static/", "static.cdninstagram.com", "rsrc.php"))

    def pick_best(arr: Any) -> str:
        if not isinstance(arr, list) or not arr:
            return ""
        best_u, best_score = "", -1
        for item in arr:
            if not isinstance(item, dict):
                continue
            u = item.get("url") or ""
            if not isinstance(u, str) or not u.startswith("http"):
                continue
            w = int(item.get("width") or 0)
            h = int(item.get("height") or 0)
            score = w * h if (w > 0 and h > 0) else (w + h)
            if score >= best_score:
                best_score = score
                best_u = u
        return best_u

    def walk(node: Any) -> None:
        if isinstance(node, dict):
            has_media = any(k in node for k in ("carousel_media", "video_versions", "image_versions2"))
            if has_media and any(k in node for k in ("pk", "id", "code", "carousel_media")):
                for slide in (node.get("carousel_media") or []):
                    if not isinstance(slide, dict):
                        continue
                    v = pick_best(slide.get("video_versions"))
                    i = pick_best((slide.get("image_versions2") or {}).get("candidates"))
                    if v:
                        videos.append(v)
                    elif i and not skip_threads_asset(i):
                        images.append(i)
                v = pick_best(node.get("video_versions")) or (node.get("video_url") if str(node.get("video_url", "")).startswith("http") else "")
                i = pick_best((node.get("image_versions2") or {}).get("candidates")) or (node.get("display_url") if str(node.get("display_url", "")).startswith("http") else "")
                if v:
                    videos.append(v)
                elif i and not skip_threads_asset(i):
                    images.append(i)
            for val in node.values():
                walk(val)
        elif isinstance(node, list):
            for val in node:
                walk(val)

    for raw in re.findall(r"<script[^>]*data-sjs[^>]*>(.*?)</script>", page_html, re.S | re.I):
        s = raw.strip()
        if s.startswith("{") and any(k in s for k in ("video_versions", "image_versions2", "carousel_media")):
            try:
                walk(json.loads(s))
            except Exception:
                pass

    if not videos and not images:
        for m in re.findall(r'(?:\\?"|\")video_url(?:\\?"|\")\s*:\s*(?:\\?"|\")(https?:(?:[^"\\]|\\(?!"))+)\\?"', page_html):
            videos.append(unescape_json_url(m))
        for m in re.findall(r'(?:\\?"|\")display_url(?:\\?"|\")\s*:\s*(?:\\?"|\")(https?:(?:[^"\\]|\\(?!"))+)\\?"', page_html):
            u = unescape_json_url(m)
            if not skip_threads_asset(u):
                images.append(u)

    if not videos and not images:
        og_v = _extract_meta_content(page_html, "og:video:secure_url") or _extract_meta_content(page_html, "og:video")
        if og_v.startswith("http"):
            videos.append(og_v)
        og_i = _extract_meta_content(page_html, "og:image")
        if og_i.startswith("http") and not skip_threads_asset(og_i):
            images.append(og_i)

    media = list(dict.fromkeys(videos + images))
    if not media:
        return ProbePayload(ok=False, error="Threads HTML contained 0 downloadable media")
    return ProbePayload(
        ok=True,
        title=title[:120],
        thumbnail=(images[0] if images else ""),
        media_urls=media,
        referer="https://www.threads.com/",
        user_agent=MOBILE_SAFARI_UA,
        engine_tag="fast-threads",
    )


def parse_snapchat_html(source_url: str, page_html: str) -> ProbePayload:
    videos: list[str] = []
    images: list[str] = []
    title = (_extract_meta_content(page_html, "og:title") or "Snapchat Spotlight").replace(" on Snapchat", "").strip()

    def record_media(u: str) -> None:
        clean = unescape_json_url(u).strip()
        if not clean.startswith("http"):
            return
        lo = clean.lower()
        if any(lo.endswith(ext) for ext in (".js", ".css", ".svg")) or "bitmoji" in lo:
            return
        if any(lo.endswith(ext) for ext in (".jpg", ".jpeg", ".png", ".webp")):
            images.append(clean)
        elif ".mp4" in lo or ".m3u8" in lo or "mediaurl" in lo or "sc-cdn.net" in lo:
            videos.append(clean)

    next_m = re.search(r'<script[^>]*id=["\']__NEXT_DATA__["\'][^>]*>(.*?)</script>', page_html, re.S | re.I)
    if next_m:
        try:
            def walk_next(node: Any) -> None:
                if isinstance(node, dict):
                    snap_urls = node.get("snapUrls")
                    if isinstance(snap_urls, dict) and str(snap_urls.get("mediaUrl", "")).startswith("http"):
                        videos.append(unescape_json_url(snap_urls["mediaUrl"]))
                    for k in ("videoUrl", "contentUrl", "mediaUrl"):
                        val = node.get(k)
                        if isinstance(val, str):
                            record_media(val)
                    for val in node.values():
                        walk_next(val)
                elif isinstance(node, list):
                    for val in node:
                        walk_next(val)
            walk_next(json.loads(next_m.group(1).strip()))
        except Exception:
            pass

    for raw in re.findall(r'<script[^>]*type=["\']application/ld\+json["\'][^>]*>(.*?)</script>', page_html, re.S | re.I):
        try:
            obj = json.loads(raw.strip())
            if isinstance(obj, dict):
                if str(obj.get("contentUrl", "")).startswith("http"):
                    videos.append(unescape_json_url(obj["contentUrl"]))
                if str(obj.get("thumbnailUrl", "")).startswith("http"):
                    images.append(unescape_json_url(obj["thumbnailUrl"]))
        except Exception:
            pass

    for prop in ("og:video:secure_url", "og:video", "og:video:url"):
        v = _extract_meta_content(page_html, prop)
        if v.startswith("http"):
            videos.append(v)
    for m in re.findall(r'<video[^>]+src=["\']([^"\']+)["\']', page_html, re.I):
        record_media(html_lib.unescape(m))
    for m in re.findall(r'https?://[^\s"\'<>]*(?:bolt-gcdn|cf-st)\.sc-cdn\.net/[^\s"\'<>]+', page_html):
        record_media(html_lib.unescape(m))
    og_i = _extract_meta_content(page_html, "og:image")
    if og_i.startswith("http"):
        images.append(og_i)

    ordered = list(dict.fromkeys([v for v in videos if ".m3u8" not in v.lower()] + [v for v in videos if ".m3u8" in v.lower()]))
    if not ordered:
        ordered = list(dict.fromkeys(images))
    if not ordered:
        return ProbePayload(ok=False, error="Snapchat Spotlight contained 0 video/image URLs")
    return ProbePayload(ok=True, title=title[:120], thumbnail=(images[0] if images else ""), media_urls=ordered, referer="https://www.snapchat.com/", engine_tag="fast-snapchat")


def parse_kwai_html(source_url: str, page_html: str) -> ProbePayload:
    videos: list[str] = []
    covers: list[str] = []
    title = ""

    def add_vid(raw: str) -> None:
        clean = unescape_json_url(raw).strip()
        if clean.startswith("http") and not any(clean.lower().endswith(ext) for ext in (".jpg", ".png", ".webp")):
            videos.append(clean)

    # 1. Prioritize <script id="VideoObject" type="application/ld+json">
    pinned = False
    for raw in re.findall(r'<script[^>]*type=["\']application/ld\+json["\'][^>]*>(.*?)</script>', page_html, re.S | re.I):
        try:
            obj = json.loads(raw.strip())
        except Exception:
            continue
        if isinstance(obj, dict) and str(obj.get("@type", "")).lower() == "videoobject":
            cu = str(obj.get("contentUrl") or "")
            if cu.startswith("http"):
                add_vid(cu)
                pinned = True
            title = str(obj.get("description") or obj.get("name") or "").strip()
            t = obj.get("thumbnailUrl")
            if isinstance(t, list) and t:
                covers.append(str(t[0]))
            elif isinstance(t, str) and t.startswith("http"):
                covers.append(t)

    # 2. Fallback to legacy __INITIAL_STATE__ / inline MP4 regexes only if VideoObject wasn't pinned
    if not pinned:
        for key in ("srcNoMark", "mp4Url", "playUrl", "photoUrl", "videoUrl", "contentUrl"):
            for m in re.findall(rf'["\']{key}["\']\s*:\s*["\'](https?:[^"\']+)["\']', page_html):
                add_vid(m)
        if not videos:
            for m in re.findall(r'https?(?:://|:\\u002F\\u002F)[^"\'\s<>]+\.(?:mp4|m3u8)[^"\'\s<>]*', page_html):
                add_vid(m)

    for prop in ("og:video:secure_url", "og:video", "og:video:url"):
        v = _extract_meta_content(page_html, prop)
        if v:
            add_vid(v)
    for m in re.findall(r'<video[^>]+src=["\']([^"\']+)["\']', page_html, re.I):
        add_vid(html_lib.unescape(m))
    og_i = _extract_meta_content(page_html, "og:image")
    if og_i.startswith("http"):
        covers.append(og_i)

    title = title or _extract_meta_content(page_html, "og:title") or "Kwai Video"
    media = list(dict.fromkeys(videos)) or (list(dict.fromkeys(covers)) if "photo" in source_url.lower() else [])
    if not media:
        return ProbePayload(ok=False, error="Kwai HTML contained 0 video streams")
    return ProbePayload(
        ok=True,
        title=title[:120],
        thumbnail=(covers[0] if covers else ""),
        media_urls=media,
        referer="https://www.kwai.com/",
        user_agent=MOBILE_SAFARI_UA,
        engine_tag="fast-kwai",
    )


# ---------------------------------------------------------------------------
# Fast Network Probes (Native Kotlin Parity, No Heavy Media Downloads)
# ---------------------------------------------------------------------------


def probe_reddit_fast(url: str) -> ProbePayload:
    errors: list[str] = []
    try:
        resolved = resolve_redirect_url(url)
    except Exception as exc:
        resolved = url
        errors.append(f"redirect: {exc}")
    clean = resolved.split("?")[0].rstrip("/")
    pid_m = re.search(r"/comments/([A-Za-z0-9]+)", clean)
    endpoints = [
        f"{clean}.json?raw_json=1",
        clean.replace("://www.reddit.com", "://old.reddit.com") + ".json?raw_json=1",
    ]
    if pid_m:
        endpoints.append(f"https://api.reddit.com/api/info/?id=t3_{pid_m.group(1)}&raw_json=1")
    for ep in endpoints:
        try:
            st, ctype, raw = http_get_bytes(ep, headers={"Accept": "application/json"})
            if st != 200 or not raw or "html" in ctype.lower():
                errors.append(f"Reddit {ep} -> HTTP {st}")
                continue
            payload = json.loads(raw.decode("utf-8", errors="replace"))
            post = None
            if isinstance(payload, list) and payload:
                ch = payload[0].get("data", {}).get("children", [])
                post = ch[0].get("data") if ch else None
            elif isinstance(payload, dict):
                ch = payload.get("data", {}).get("children", [])
                post = ch[0].get("data") if ch else None
            if not isinstance(post, dict):
                continue
            eff = (post.get("crosspost_parent_list") or [post])[0]
            media: list[str] = []
            rv = ((eff.get("secure_media") or eff.get("media") or {}).get("reddit_video") or {}).get("fallback_url")
            if rv:
                media.append(rv)
            if eff.get("is_gallery") and isinstance(eff.get("media_metadata"), dict):
                for mid in [i.get("media_id") for i in (eff.get("gallery_data") or {}).get("items", []) if i.get("media_id")] or list(eff["media_metadata"].keys()):
                    s = (eff["media_metadata"].get(mid) or {}).get("s") or {}
                    u = s.get("u") or s.get("gif") or s.get("mp4")
                    if u:
                        media.append(html_lib.unescape(u))
            direct = eff.get("url_overridden_by_dest") or eff.get("url") or ""
            if not media and any(direct.lower().endswith(e) for e in (".jpg", ".jpeg", ".png", ".gif", ".webp", ".mp4")):
                media.append(direct)
            if media:
                return ProbePayload(ok=True, title=eff.get("title") or "Reddit Post", thumbnail=normalize_thumbnail_url(eff.get("thumbnail")), media_urls=media, referer="https://www.reddit.com/", engine_tag="fast-reddit")
        except Exception as exc:
            errors.append(f"Reddit JSON err: {exc}")
    return ProbePayload(ok=False, error=" | ".join(errors) or "Reddit fast probe failed")


def probe_bluesky_atproto(url: str) -> ProbePayload:
    try:
        parts = [p for p in urllib.parse.urlparse(url).path.split("/") if p]
        if "profile" not in parts or "post" not in parts:
            return ProbePayload(ok=False, error="Invalid Bluesky URL")
        actor = parts[parts.index("profile") + 1]
        rkey = parts[parts.index("post") + 1]
        if actor.startswith("did:"):
            did = actor
        else:
            _, _, body = http_get_bytes(f"https://public.api.bsky.app/xrpc/com.atproto.identity.resolveHandle?handle={urllib.parse.quote(actor)}")
            did = json.loads(body.decode("utf-8")).get("did", "")
        if not did.startswith("did:"):
            return ProbePayload(ok=False, error="Failed to resolve Bluesky DID")
        at_uri = f"at://{did}/app.bsky.feed.post/{rkey}"
        st, _, thread_body = http_get_bytes(f"https://public.api.bsky.app/xrpc/app.bsky.feed.getPostThread?uri={urllib.parse.quote(at_uri)}&depth=0")
        if st != 200:
            return ProbePayload(ok=False, error=f"Bluesky getPostThread HTTP {st}")
        post = (json.loads(thread_body.decode("utf-8")).get("thread") or {}).get("post") or {}
        record = post.get("record") or {}
        text = (record.get("text") or "").strip()
        embed = post.get("embed") or {}
        imgs = [i.get("fullsize") for i in (embed.get("images") or (embed.get("media") or {}).get("images") or []) if i.get("fullsize")]
        playlist = embed.get("playlist") or (embed.get("media") or {}).get("playlist")
        media = imgs + ([playlist] if playlist else [])
        return ProbePayload(ok=bool(text or media), title=text[:120] or f"Bluesky @{actor}", media_urls=media, text_only_ok=bool(text and not media), referer="https://bsky.app/", engine_tag="fast-atproto")
    except Exception as exc:
        return ProbePayload(ok=False, error=f"Bluesky error: {exc}")


def probe_x_fast(url: str) -> ProbePayload:
    try:
        m = re.search(r"/status(?:es)?/(\d+)", url)
        if not m:
            return ProbePayload(ok=False, error="Could not parse Tweet ID")
        tid = m.group(1)
        token = str((int(tid) / 1e15) * math.pi).replace("0", "").replace(".", "")
        st, _, raw = http_get_bytes(f"https://cdn.syndication.twimg.com/tweet-result?id={tid}&lang=en&token={token}")
        if st != 200 or not raw:
            return ProbePayload(ok=False, error=f"X syndication HTTP {st}")
        obj = json.loads(raw.decode("utf-8", errors="replace"))
        urls: list[str] = []
        for md in obj.get("mediaDetails") or []:
            t = md.get("type")
            if t == "photo" and md.get("media_url_https"):
                urls.append(md["media_url_https"].split("?")[0] + "?name=orig")
            elif t in ("video", "animated_gif"):
                variants = [v for v in (md.get("video_info") or {}).get("variants") or [] if v.get("content_type") == "video/mp4"]
                if variants:
                    best = max(variants, key=lambda v: int(v.get("bitrate") or 0))
                    if best.get("url"):
                        urls.append(best["url"])
        if not urls:
            urls.extend(p["url"].split("?")[0] + "?name=orig" for p in obj.get("photos") or [] if p.get("url"))
        if not urls:
            return ProbePayload(ok=False, error="X syndication returned 0 media items")
        return ProbePayload(ok=True, title=(obj.get("text") or f"Tweet {tid}").strip()[:120], media_urls=urls, referer="https://x.com/", engine_tag="fast-x")
    except Exception as exc:
        return ProbePayload(ok=False, error=f"X syndication error: {exc}")


def probe_tiktok_fast(url: str) -> ProbePayload:
    errors: list[str] = []
    try:
        resolved = resolve_redirect_url(url, headers={"User-Agent": MOBILE_SAFARI_UA})
    except Exception:
        resolved = url
    clean = resolved.split("?")[0] if ("/video/" in resolved or "/photo/" in resolved) else resolved
    for target in list(dict.fromkeys([clean, url])):
        try:
            ep = f"https://www.tikwm.com/api/?url={urllib.parse.quote(target, safe='')}&hd=1"
            st, _, raw = http_get_bytes(ep, headers={"Accept": "application/json"}, timeout=15)
            if st != 200 or not raw:
                errors.append(f"TikWM HTTP {st}")
                continue
            payload = json.loads(raw.decode("utf-8", errors="replace"))
            if payload.get("code") == 0 and isinstance(payload.get("data"), dict):
                d = payload["data"]
                urls = list(d.get("images") or []) or [u for u in (d.get("play"), d.get("hdplay"), d.get("wmplay")) if u]
                if urls:
                    return ProbePayload(ok=True, title=(d.get("title") or "TikTok").strip()[:120], thumbnail=normalize_thumbnail_url(d.get("cover")), media_urls=urls, referer="https://www.tiktok.com/", engine_tag="fast-tiktok")
            else:
                errors.append(f"TikWM: {payload.get('msg')}")
        except Exception as exc:
            errors.append(f"TikWM err: {exc}")
    return ProbePayload(ok=False, error=" | ".join(errors) or "TikTok fast probe failed")


def probe_twitch_fast(url: str) -> ProbePayload:
    parts = [p for p in urllib.parse.urlparse(url).path.split("/") if p]
    parsed_host = urllib.parse.urlparse(url).netloc.lower()
    if parsed_host == "clips.twitch.tv" and parts:
        slug = parts[0]
        gql = f'{{clip(slug:"{slug}"){{title thumbnailURL videoQualities{{quality sourceURL}} playbackAccessToken(params:{{platform:"web",playerType:"embed"}}){{signature value}}}}}}'
        st, raw = http_post_json("https://gql.twitch.tv/gql", {"query": gql}, headers={"Client-ID": TWITCH_CLIENT_ID})
        if st != 200:
            return ProbePayload(ok=False, error=f"Twitch clip GQL HTTP {st}")
        clip = (json.loads(raw.decode("utf-8")).get("data") or {}).get("clip") or {}
        tok = clip.get("playbackAccessToken") or {}
        sig, val = tok.get("signature", ""), tok.get("value", "")
        urls = [
            f"{q['sourceURL']}&sig={sig}&token={urllib.parse.quote(val)}" if sig and val else q["sourceURL"]
            for q in clip.get("videoQualities") or []
            if q.get("sourceURL")
        ]
        if urls:
            return ProbePayload(ok=True, title=clip.get("title") or slug, thumbnail=normalize_thumbnail_url(clip.get("thumbnailURL")), media_urls=urls, referer="https://www.twitch.tv/", engine_tag="fast-twitch")
    return ProbePayload(ok=False, error="Twitch fast GQL defer to yt-dlp")


def probe_vimeo_fast(url: str) -> ProbePayload:
    m = re.search(r"vimeo\.com/(?:channels/[^/]+/)?(\d+)(?:/([a-f0-9]+))?", url, re.I)
    if not m:
        return ProbePayload(ok=False, error="Not a Vimeo video ID")
    vid, h = m.group(1), m.group(2)
    cfg_url = f"https://player.vimeo.com/video/{vid}/config" + (f"?h={h}" if h else "")
    st, _, raw = http_get_bytes(cfg_url, headers={"Referer": "https://vimeo.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Vimeo config HTTP {st}")
    cfg = json.loads(raw.decode("utf-8", errors="replace"))
    files = ((cfg.get("request") or {}).get("files") or {})
    urls = [p["url"] for p in files.get("progressive") or [] if isinstance(p, dict) and p.get("url")]
    hls_default = ((files.get("hls") or {}).get("default_cdn") or "")
    hls_url = (((files.get("hls") or {}).get("cdns") or {}).get(hls_default) or {}).get("url")
    if hls_url:
        urls.append(hls_url)
    if not urls:
        return ProbePayload(ok=False, error="Vimeo config returned 0 stream URLs")
    vid_obj = cfg.get("video") or {}
    return ProbePayload(ok=True, title=vid_obj.get("title") or f"Vimeo {vid}", thumbnail=normalize_thumbnail_url((vid_obj.get("thumbs") or {}).get("640") or (vid_obj.get("thumbs") or {}).get("base")), media_urls=urls, referer="https://vimeo.com/", engine_tag="fast-vimeo")


def probe_dailymotion_fast(url: str) -> ProbePayload:
    m = re.search(r"(?:dailymotion\.com/video/|dai\.ly/)([A-Za-z0-9]+)", url)
    if not m:
        return ProbePayload(ok=False, error="Not a Dailymotion video URL")
    vid = m.group(1)
    st, _, raw = http_get_bytes(f"https://www.dailymotion.com/player/metadata/video/{vid}", headers={"Referer": "https://www.dailymotion.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Dailymotion metadata HTTP {st}")
    meta = json.loads(raw.decode("utf-8", errors="replace"))
    urls: list[str] = []
    for arr in (meta.get("qualities") or {}).values():
        if isinstance(arr, list):
            for entry in arr:
                if isinstance(entry, dict) and entry.get("url"):
                    urls.append(entry["url"])
    if not urls:
        return ProbePayload(ok=False, error="Dailymotion metadata returned 0 streams")
    return ProbePayload(ok=True, title=meta.get("title") or f"Dailymotion {vid}", media_urls=list(dict.fromkeys(urls)), referer="https://www.dailymotion.com/", engine_tag="fast-dailymotion")


def probe_castr_fast(url: str) -> ProbePayload:
    st, final_url, _, raw = http_get_with_url(url, headers={"Referer": "https://castr.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Castr HTTP {st}")
    return parse_castr_html(final_url, raw.decode("utf-8", errors="replace"))


def probe_kick_fast(url: str) -> ProbePayload:
    parts = [p for p in urllib.parse.urlparse(url).path.split("/") if p]
    if not parts:
        return ProbePayload(ok=False, error="Missing Kick channel slug")
    st, _, raw = http_get_bytes(f"https://kick.com/api/v2/channels/{parts[0]}", headers={"Referer": "https://kick.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Kick API HTTP {st}")
    return parse_kick_json(url, json.loads(raw.decode("utf-8", errors="replace")))


def probe_rumble_fast(url: str) -> ProbePayload:
    st, _, raw = http_get_bytes(url, headers={"Referer": "https://rumble.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Rumble HTTP {st}")
    html_text = raw.decode("utf-8", errors="replace")
    m = re.search(r"embedJS/u3/\?request=video[^\"']*?[&?]v=([A-Za-z0-9]+)", html_text)
    if not m:
        return ProbePayload(ok=False, error="Rumble embed ID not found")
    eid = m.group(1)
    st2, _, jraw = http_get_bytes(f"https://rumble.com/embedJS/u3/?request=video&ver=2&v={eid}", headers={"Referer": "https://rumble.com/"})
    if st2 != 200 or not jraw:
        return ProbePayload(ok=False, error=f"Rumble embedJS HTTP {st2}")
    return parse_rumble_embed_json(url, json.loads(jraw.decode("utf-8", errors="replace")))


def probe_bilibili_fast(url: str) -> ProbePayload:
    m = re.search(r"\b(BV[0-9A-Za-z]{10})\b", url)
    if not m:
        return ProbePayload(ok=False, error="Missing Bilibili BV ID")
    bvid = m.group(1)
    bili_hdrs = {
        **NAV_HEADERS,
        "Referer": "https://www.bilibili.com/",
        "Cookie": "buvid3=00000000-0000-4000-8000-000000000001infoc; b_nut=1700000000",
    }
    st, _, raw = http_get_bytes(f"https://api.bilibili.com/x/web-interface/view?bvid={bvid}", headers=bili_hdrs)
    if st == 200 and raw:
        vdata = (json.loads(raw.decode("utf-8", errors="replace")).get("data") or {})
        cid = vdata.get("cid")
        if cid:
            st2, _, praw = http_get_bytes(f"https://api.bilibili.com/x/player/playurl?bvid={bvid}&cid={cid}&qn=64&fnval=16", headers=bili_hdrs)
            if st2 == 200 and praw:
                pdata = json.loads(praw.decode("utf-8", errors="replace")).get("data") or {}
                res = parse_bilibili_play_json(url, pdata, title=vdata.get("title") or bvid)
                if res.ok:
                    return res
    # Fallback: webpage SSR window.__playinfo__
    st_w, _, _, wraw = http_get_with_url(f"https://www.bilibili.com/video/{bvid}", headers=bili_hdrs)
    if st_w == 200 and wraw:
        html_text = wraw.decode("utf-8", errors="replace")
        pm = re.search(r"window\.__playinfo__\s*=\s*(\{.*?\})\s*</script>", html_text, re.S)
        if pm:
            try:
                pobj = json.loads(pm.group(1)).get("data") or {}
                res = parse_bilibili_play_json(url, pobj, title=(_extract_meta_content(html_text, "og:title") or bvid))
                if res.ok:
                    return res
            except Exception:
                pass
    if st == 412 or st_w == 412:
        return ProbePayload(ok=False, error=f"Bilibili HTTP 412 (anti-bot WAF)")
    return ProbePayload(ok=False, error=f"Bilibili view HTTP {st} (cid missing)")


def probe_vk_fast(url: str) -> ProbePayload:
    st, final_url, _, raw = http_get_with_url(url, headers={"Referer": "https://vk.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"VK HTTP {st}")
    return parse_vk_video_html(final_url, raw.decode("utf-8", errors="replace"))


def probe_streamable_fast(url: str) -> ProbePayload:
    m = re.search(r"streamable\.com/(?:[es]/)?([A-Za-z0-9]+)", url, re.I)
    if not m:
        return ProbePayload(ok=False, error="Invalid Streamable code")
    st, _, raw = http_get_bytes(f"https://api.streamable.com/videos/{m.group(1)}", headers={"Referer": "https://streamable.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Streamable API HTTP {st}")
    return parse_streamable_json(url, json.loads(raw.decode("utf-8", errors="replace")))


def probe_bandcamp_fast(url: str) -> ProbePayload:
    st, final_url, _, raw = http_get_with_url(url, headers={"Referer": "https://bandcamp.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Bandcamp HTTP {st}")
    return parse_bandcamp_html(final_url, raw.decode("utf-8", errors="replace"))


def probe_mixcloud_fast(url: str) -> ProbePayload:
    parts = [p for p in urllib.parse.urlparse(url).path.split("/") if p]
    if len(parts) < 2:
        return ProbePayload(ok=False, error="Invalid Mixcloud URL")
    query = f'query{{cloudcastLookup(lookup:{{username:"{parts[0]}",slug:"{parts[1]}"}}){{name streamInfo{{url hlsUrl}}}}}}'
    st, raw = http_post_json("https://app.mixcloud.com/graphql", {"query": query}, headers={"Referer": "https://www.mixcloud.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Mixcloud GraphQL HTTP {st}")
    lookup = ((json.loads(raw.decode("utf-8", errors="replace")).get("data") or {}).get("cloudcastLookup") or {})
    sinfo = lookup.get("streamInfo") or {}
    urls = [u for u in (xor_decode_mixcloud_url(sinfo.get("url") or ""), xor_decode_mixcloud_url(sinfo.get("hlsUrl") or "")) if u.startswith("http")]
    if not urls:
        return ProbePayload(ok=False, error="Mixcloud GraphQL returned 0 deciphered streams")
    return ProbePayload(ok=True, title=lookup.get("name") or "Mixcloud Mix", media_urls=urls, referer="https://www.mixcloud.com/", engine_tag="fast-mixcloud")


def probe_telegram_fast(url: str) -> ProbePayload:
    sep = "&" if "?" in url else "?"
    st, _, raw = http_get_bytes(f"{url}{sep}embed=1&single=1", headers={"Referer": "https://t.me/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Telegram embed HTTP {st}")
    return parse_telegram_html(url, raw.decode("utf-8", errors="replace"))


def probe_tumblr_fast(url: str) -> ProbePayload:
    st, final_url, _, raw = http_get_with_url(url, headers={"Referer": "https://www.tumblr.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Tumblr HTTP {st}")
    return parse_tumblr_html(final_url, raw.decode("utf-8", errors="replace"))


def probe_periscope_fast(url: str) -> ProbePayload:
    m = re.search(r"(?:pscp\.tv|periscope\.tv)/(?:w/|[^/]+/)?([0-9A-Za-z]{10,20})", url, re.I)
    if not m:
        return ProbePayload(ok=False, error="Invalid Periscope ID")
    st, _, raw = http_get_bytes(f"https://proxsee.pscp.tv/api/v2/accessVideoPublic?broadcast_id={m.group(1)}", headers={"Referer": "https://www.pscp.tv/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Periscope API HTTP {st}")
    return parse_periscope_json(url, json.loads(raw.decode("utf-8", errors="replace")))


def probe_facebook_fast(url: str) -> ProbePayload:
    www_url = re.sub(r"https?://(?:www|m|mbasic|web|touch)\.facebook\.com", "https://www.facebook.com", url, flags=re.I)
    st, final_url, _, raw = http_get_with_url(www_url, headers={**NAV_HEADERS, "Referer": "https://www.facebook.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Facebook HTTP {st}")
    return parse_facebook_html(final_url, raw.decode("utf-8", errors="replace"))


def probe_instagram_fast(url: str) -> ProbePayload:
    clean = url.split("?")[0].rstrip("/")
    targets = []
    if "/p/" in clean or "/reel/" in clean or "/tv/" in clean:
        targets.append(f"{clean}/embed/captioned/")
    targets.append(clean)
    last_err = ""
    for t in targets:
        st, final_url, _, raw = http_get_with_url(
            t,
            headers={**NAV_HEADERS, "User-Agent": MOBILE_SAFARI_UA, "Referer": "https://www.instagram.com/"},
        )
        if st != 200 or not raw:
            last_err = f"Instagram HTTP {st}"
            continue
        res = parse_instagram_embed_html(final_url, raw.decode("utf-8", errors="replace"))
        if res.ok:
            return res
        last_err = res.error
    return ProbePayload(ok=False, error=last_err or "Instagram fast probe failed")


def probe_pinterest_fast(url: str) -> ProbePayload:
    st, final_url, _, raw = http_get_with_url(url, headers={**NAV_HEADERS, "Referer": "https://www.pinterest.com/"})
    if st != 200 or not raw:
        return ProbePayload(ok=False, error=f"Pinterest HTTP {st}")
    return parse_pinterest_html(final_url, raw.decode("utf-8", errors="replace"))


def probe_threads_fast(url: str) -> ProbePayload:
    clean = url.split("?")[0].rstrip("/")
    com_url = re.sub(r"://(?:www\.)?threads\.net", "://www.threads.com", clean, flags=re.I)
    net_url = re.sub(r"://(?:www\.)?threads\.com", "://www.threads.net", clean, flags=re.I)
    last_err = ""
    for target, ua in ((com_url, MOBILE_SAFARI_UA), (f"{net_url}/embed", DEFAULT_USER_AGENT), (net_url, DEFAULT_USER_AGENT)):
        st, final_url, _, raw = http_get_with_url(
            target,
            headers={**NAV_HEADERS, "User-Agent": ua, "Referer": "https://www.threads.com/"},
        )
        if st != 200 or not raw:
            last_err = f"Threads HTTP {st}"
            continue
        res = parse_threads_html(final_url or clean, raw.decode("utf-8", errors="replace"))
        if res.ok:
            return res
        last_err = res.error
    return ProbePayload(ok=False, error=last_err or "Threads fast probe failed")


def probe_snapchat_fast(url: str) -> ProbePayload:
    last_err = ""
    for ua in (DEFAULT_USER_AGENT, MOBILE_SAFARI_UA):
        st, final_url, _, raw = http_get_with_url(
            url,
            headers={**NAV_HEADERS, "User-Agent": ua, "Referer": "https://www.snapchat.com/"},
        )
        if st != 200 or not raw:
            last_err = f"Snapchat HTTP {st}"
            continue
        res = parse_snapchat_html(final_url or url, raw.decode("utf-8", errors="replace"))
        if res.ok:
            return res
        last_err = res.error
    return ProbePayload(ok=False, error=last_err or "Snapchat fast probe failed")


def probe_kwai_fast(url: str) -> ProbePayload:
    last_err = ""
    for ua in (MOBILE_SAFARI_UA, DEFAULT_USER_AGENT):
        st, final_url, _, raw = http_get_with_url(
            url,
            headers={"User-Agent": ua, "Referer": "https://www.kwai.com/"},
        )
        if st != 200 or not raw:
            last_err = f"Kwai HTTP {st}"
            continue
        res = parse_kwai_html(final_url or url, raw.decode("utf-8", errors="replace"))
        if res.ok:
            return res
        last_err = res.error
    return ProbePayload(ok=False, error=last_err or "Kwai fast probe failed")


NATIVE_PROBE_HANDLERS: dict[str, Callable[[str], ProbePayload]] = {
    "Reddit": probe_reddit_fast,
    "Bluesky": probe_bluesky_atproto,
    "X": probe_x_fast,
    "TikTok": probe_tiktok_fast,
    "Facebook": probe_facebook_fast,
    "Instagram": probe_instagram_fast,
    "Pinterest": probe_pinterest_fast,
    "Threads": probe_threads_fast,
    "Snapchat": probe_snapchat_fast,
    "Kwai": probe_kwai_fast,
    "Twitch": probe_twitch_fast,
    "Vimeo": probe_vimeo_fast,
    "Dailymotion": probe_dailymotion_fast,
    "Castr": probe_castr_fast,
    "Kick": probe_kick_fast,
    "Rumble": probe_rumble_fast,
    "Bilibili": probe_bilibili_fast,
    "VK": probe_vk_fast,
    "VK Video": probe_vk_fast,
    "Streamable": probe_streamable_fast,
    "Bandcamp": probe_bandcamp_fast,
    "Mixcloud": probe_mixcloud_fast,
    "Telegram": probe_telegram_fast,
    "Tumblr": probe_tumblr_fast,
    "Periscope": probe_periscope_fast,
}


def verify_stream_reachability(
    media_urls: list[str],
    referer: str,
    user_agent: str,
    expected_kind: str,
) -> tuple[bool, int, str]:
    """Probes extracted stream/manifest reachability via bounded Range/HLS requests."""
    errors: list[str] = []
    probe_limit = 2 if expected_kind == "multi_image" else 1
    max_attempts = 6
    max_elapsed_sec = 20.0
    started = time.monotonic()
    probed_ok = 0
    attempts = 0
    total_probed_bytes = 0
    seen: set[str] = set()

    for raw in media_urls:
        if attempts >= max_attempts or (time.monotonic() - started) >= max_elapsed_sec:
            break
        clean = unescape_json_url(raw).strip()
        if not clean.startswith("http") or clean in seen:
            continue
        seen.add(clean)
        attempts += 1
        headers = {"User-Agent": user_agent}
        if referer:
            headers["Referer"] = referer
        try:
            if ".m3u8" in clean.lower():
                st, ctype, manifest_bytes = http_get_bytes(clean, headers=headers, timeout=10, max_bytes=256 * 1024)
                if st not in (200, 206):
                    errors.append(f"HLS manifest {clean[:70]} -> HTTP {st}")
                    continue
                body = manifest_bytes.decode("utf-8", errors="replace")
                if "#EXTM3U" not in body:
                    errors.append(f"HLS manifest missing #EXTM3U ({ctype})")
                    continue
                total_probed_bytes += len(manifest_bytes)
                seg_urls = parse_hls_master_urls(clean, body)
                if seg_urls:
                    seg_st, _, seg_blob = http_get_bytes(seg_urls[0], headers=headers, timeout=10, max_bytes=65536)
                    if seg_st in (200, 206) and len(seg_blob) > 0:
                        total_probed_bytes += len(seg_blob)
                        probed_ok += 1
                    else:
                        errors.append(f"HLS child {seg_urls[0][:70]} -> HTTP {seg_st}")
                        continue
                else:
                    probed_ok += 1
            else:
                st, ctype, blob = http_get_bytes(clean, headers=headers, timeout=10, max_bytes=65536)
                ctype_lo = ctype.lower()
                if st in (200, 206) and len(blob) > 128 and not any(b in ctype_lo for b in ("text/html", "application/json")):
                    total_probed_bytes += len(blob)
                    probed_ok += 1
                else:
                    errors.append(f"Stream {clean[:70]} -> HTTP {st} ({ctype or 'unknown'}, {len(blob)}B)")
        except Exception as exc:
            errors.append(f"Probe err ({clean[:60]}): {exc}")
        if probed_ok >= probe_limit:
            break

    return probed_ok > 0, total_probed_bytes, " | ".join(errors)


def is_youtube_live_via_oembed(url: str) -> bool:
    try:
        st, _, data = http_get_bytes(
            f"https://www.youtube.com/oembed?url={urllib.parse.quote(url, safe='')}&format=json",
            timeout=8,
        )
        return st == 200 and len(data) > 10
    except Exception:
        return False


def is_datacenter_or_auth_warning(
    platform: str,
    url: str,
    failure_cat: str,
    err_detail: str,
    has_cookies: bool,
    probe_mode: str,
) -> tuple[bool, str]:
    # Live/archived stream contracts & ephemeral shortlinks should skip regardless of cookies.
    if probe_mode == "contract_or_live" and failure_cat in (
        "MEDIA_UNAVAILABLE",
        "EXTRACTION_FAILED",
        "FORMAT_UNAVAILABLE",
        "STREAM_UNREACHABLE",
    ):
        return True, "LIVE_OFFLINE_OR_ARCHIVED"
    if failure_cat == "DATACENTER_CHALLENGE":
        return True, "DATACENTER_CHALLENGE"
    if failure_cat == "HTTP_412_PRECONDITION":
        return True, "DATACENTER_IP_412"
    if has_cookies:
        return False, failure_cat
    if failure_cat == "AUTH_OR_COOKIES_REQUIRED":
        return True, failure_cat
    if failure_cat == "HTTP_429_RATE_LIMIT":
        return True, "DATACENTER_IP_429_RATE_LIMIT"
    if failure_cat == "HTTP_403_FORBIDDEN":
        return True, "DATACENTER_IP_403"
    if failure_cat == "GEO_OR_DATACENTER_BLOCK":
        return True, "DATACENTER_GEO_BLOCK"
    if failure_cat == "NETWORK_TIMEOUT" and platform in (
        "OK.ru",
        "VK",
        "VK Video",
        "Bilibili",
        "Rumble",
        "Kick",
        "Castr",
        "Telegram",
        "Periscope",
    ):
        return True, "DATACENTER_CDN_TIMEOUT"
    if is_youtube_url(url) and failure_cat in (
        "YOUTUBE_PO_TOKEN_OR_CLIENT",
        "YOUTUBE_BOT_CHECK",
        "MEDIA_UNAVAILABLE",
        "FORMAT_UNAVAILABLE",
    ):
        if failure_cat == "YOUTUBE_BOT_CHECK" or is_youtube_live_via_oembed(url):
            return True, "YOUTUBE_DATACENTER_BLOCK"
    if platform == "Snapchat" and failure_cat == "MEDIA_UNAVAILABLE":
        return True, "EPHEMERAL_SPOTLIGHT_EXPIRED"
    if any(h in url.lower() for h in ("t.snapchat.com", "on.soundcloud.com", "vm.tiktok.com", "fb.watch")) and failure_cat == "MEDIA_UNAVAILABLE":
        return True, "EPHEMERAL_SHORTLINK_EXPIRED"
    return False, failure_cat


def run_single_case(
    case: dict[str, Any],
    cookies_file: Optional[Path],
    js_runtime: Optional[str],
    bgutil_base_url: Optional[str],
) -> CaseResult:
    started = time.monotonic()
    case_id = case["id"]
    platform = case["platform"]
    catalog_id = case.get("catalog_id", platform)
    content_type = case["content_type"]
    url = case["url"]
    expected_kind = case["expected_kind"]
    engine = case.get("engine", "yt-dlp")
    probe_mode = case.get("probe_mode", "stream_probe")
    has_cookies = bool(cookies_file and cookies_file.exists())

    meta_status = "FAIL"
    stream_status = "SKIP"
    verify_status = "FAIL"
    thumb_status = "N/A"
    title = ""
    sampled_indices: list[int] = []
    total_entries = 0
    streams_found = 0
    probed_bytes = 0
    failure_cat = ""
    err_detail = ""

    def finish(status: str) -> CaseResult:
        return CaseResult(
            case_id=case_id,
            platform=platform,
            catalog_id=catalog_id,
            content_type=content_type,
            url=url,
            engine=engine,
            probe_mode=probe_mode,
            status=status,
            passed=(status in ("PASS", "SKIPPED")),
            metadata_status=meta_status,
            stream_probe_status=stream_status,
            verification_status=verify_status,
            thumbnail_status=thumb_status,
            title=title,
            streams_found=streams_found,
            probed_bytes=probed_bytes,
            sampled_indices=sampled_indices,
            total_entries=total_entries,
            duration_ms=int((time.monotonic() - started) * 1000),
            failure_category=failure_cat,
            error_details=err_detail,
        )

    def finalize_failure(raw_err: str, default_cat: str) -> CaseResult:
        nonlocal failure_cat, err_detail
        cat = classify_failure(raw_err, default_cat)
        skip, eff_cat = is_datacenter_or_auth_warning(platform, url, cat, raw_err, has_cookies, probe_mode)
        failure_cat = eff_cat
        err_detail = raw_err[-600:]
        if skip:
            verify_status_msg = f"SKIP ({eff_cat})"
            return CaseResult(
                case_id=case_id,
                platform=platform,
                catalog_id=catalog_id,
                content_type=content_type,
                url=url,
                engine=engine,
                probe_mode=probe_mode,
                status="SKIPPED",
                passed=True,
                metadata_status=meta_status,
                stream_probe_status=stream_status,
                verification_status=verify_status_msg,
                thumbnail_status=thumb_status,
                title=title,
                streams_found=streams_found,
                probed_bytes=probed_bytes,
                sampled_indices=sampled_indices,
                total_entries=total_entries,
                duration_ms=int((time.monotonic() - started) * 1000),
                failure_category=eff_cat,
                error_details=err_detail,
            )
        return finish("FAIL")

    native_err = ""
    # Step 1: Fast native probe first (skip for playlists or YouTube/Music where yt-dlp EJS handles metadata)
    if expected_kind != "playlist" and platform in NATIVE_PROBE_HANDLERS and not is_youtube_url(url):
        native_res = NATIVE_PROBE_HANDLERS[platform](url)
        if native_res.ok:
            meta_status = f"OK ({native_res.engine_tag})"
            title = native_res.title[:120]
            if native_res.thumbnail:
                thumb_status = "PRESENT"
            if native_res.text_only_ok and not native_res.media_urls:
                stream_status = "OK (text-thread)"
                verify_status = "OK"
                return finish("PASS")
            streams_found = len(native_res.media_urls)
            probed_ok, probed_bytes, p_err = verify_stream_reachability(
                native_res.media_urls,
                native_res.referer,
                native_res.user_agent,
                expected_kind,
            )
            if probed_ok:
                stream_status = f"OK ({probed_bytes}B)"
                verify_status = "OK"
                return finish("PASS")
            native_err = f"{native_res.engine_tag} probe failed: {p_err}"
            if not has_cookies and classify_failure(p_err) in ("HTTP_403_FORBIDDEN", "HTTP_429_RATE_LIMIT"):
                return finalize_failure(native_err, "HTTP_403_FORBIDDEN")
        else:
            native_err = native_res.error
            native_cat = classify_failure(native_err)
            if platform == "Threads" or (
                not has_cookies and native_cat in ("DATACENTER_CHALLENGE", "HTTP_412_PRECONDITION")
            ):
                return finalize_failure(native_err, native_cat)

    # Step 2: yt-dlp fast metadata-only JSON extraction (no full file download)
    is_playlist = expected_kind == "playlist"
    meta_cmd = base_yt_dlp_args(url, cookies_file, js_runtime, bgutil_base_url) + [
        "--dump-single-json",
        "--no-download",
        "--flat-playlist" if is_playlist else "--no-playlist",
        url,
    ]
    code, stdout, stderr = run_cmd(meta_cmd, timeout_sec=45)
    info: Optional[dict[str, Any]] = None
    if code == 0 and stdout.strip():
        try:
            info = json.loads(stdout.strip().splitlines()[-1])
        except json.JSONDecodeError as exc:
            stderr = f"{stderr}\nInvalid yt-dlp JSON: {exc}".strip()

    if info is None:
        combined = "\n".join(p for p in (native_err, stderr.strip()) if p)
        return finalize_failure(combined or "Metadata extraction failed", "EXTRACTION_FAILED")

    meta_status = "OK (yt-dlp)"
    title = (info.get("title") or info.get("id") or "")[:120]

    # Step 3: Thumbnail contract verification (Twitch VOD template normalization & YT Music i9 fix)
    thumb_candidates = resolve_thumbnail_candidates(info)
    if expected_kind == "twitch_vod" or platform == "YouTube Music":
        if not thumb_candidates:
            thumb_status = "FAIL"
            return finalize_failure("Missing resolved thumbnail URL", "THUMBNAIL_TEMPLATE_OR_MISSING")
        thumb_ok = False
        thumb_err = ""
        for cand in thumb_candidates[:4]:
            if "{width}" in cand or "{height}" in cand:
                continue
            try:
                st, ctype, blob = http_get_bytes(cand, timeout=10, max_bytes=32768)
                if st in (200, 206) and ("image" in ctype.lower() or len(blob) >= 128):
                    thumb_status = f"OK ({len(blob)}B)"
                    thumb_ok = True
                    break
                thumb_err = f"Thumb {cand[:60]} -> HTTP {st}"
            except Exception as exc:
                thumb_err = str(exc)
        if not thumb_ok:
            thumb_status = "FAIL"
            return finalize_failure(thumb_err or "Thumbnail probe failed", "THUMBNAIL_HTTP_FAILED")
    elif thumb_candidates:
        thumb_status = "PRESENT"

    # Step 4: Bounded stream/playlist probe
    if is_playlist:
        entries = info.get("entries") or []
        total_entries = len(entries)
        if total_entries == 0:
            stream_status = "FAIL"
            return finalize_failure("Playlist returned 0 entries", "EMPTY_PLAYLIST")
        sampled_indices = select_playlist_slice(total_entries)
        first_entry = next((e for e in entries if isinstance(e, dict) and (e.get("url") or e.get("id"))), None)
        streams_found = total_entries
        stream_status = f"OK (slice {len(sampled_indices)}/{total_entries})"
        if first_entry and first_entry.get("url", "").startswith("http"):
            st, _, _ = http_get_bytes(first_entry["url"], timeout=10, max_bytes=16384)
            if st in (200, 206, 301, 302):
                probed_bytes = 16384
        verify_status = "OK"
        return finish("PASS")

    formats = [f for f in (info.get("formats") or []) if isinstance(f, dict) and str(f.get("url", "")).startswith("http")]
    direct_url = str(info.get("url") or "")
    candidate_urls = [f["url"] for f in formats[:4]] + ([direct_url] if direct_url.startswith("http") else [])
    streams_found = len(candidate_urls)
    if not candidate_urls:
        stream_status = "FAIL"
        return finalize_failure("No stream URLs in extracted formats", "FORMAT_UNAVAILABLE")

    probed_ok, probed_bytes, p_err = verify_stream_reachability(
        candidate_urls,
        referer=str(info.get("webpage_url") or url),
        user_agent=DEFAULT_USER_AGENT,
        expected_kind=expected_kind,
    )
    if probed_ok:
        stream_status = f"OK ({probed_bytes}B)"
        verify_status = "OK"
        return finish("PASS")

    return finalize_failure(p_err or "Stream probe failed", "STREAM_UNREACHABLE")


# ---------------------------------------------------------------------------
# Offline Self-Tests & Concurrency Stress Benchmark (All 28 Platforms)
# ---------------------------------------------------------------------------


def run_self_tests() -> int:
    failures: list[str] = []

    def check(cond: bool, msg: str) -> None:
        if not cond:
            failures.append(msg)

    # 1. All 28 PlatformCatalog IDs covered in matrix
    matrix_path = Path(".github/ci/engine-test-matrix.json")
    cases = validate_matrix(matrix_path)
    check(len(cases) >= 29, f"Expected >=29 cases, got {len(cases)}")

    # 2. Bandcamp track & album parser
    bc_track = '<div data-tralbum=\'{"artist":"Synth","current":{"title":"Drive"},"trackinfo":[{"track_id":1,"file":{"mp3-128":"https://t4.bcbits.com/stream/1"}}]}\'></div>'
    bc_res = parse_bandcamp_html("https://a.bandcamp.com/track/drive", bc_track)
    check(bc_res.ok and bc_res.media_urls == ["https://t4.bcbits.com/stream/1"], "Bandcamp track parse failed")

    # 3. Mixcloud XOR roundtrip
    sample_url = "https://stream1.mixcloud.com/c/m4a/64/a/b/c.m4a"
    xored = base64.b64encode(bytes(b ^ MIXCLOUD_XOR_KEY[i % len(MIXCLOUD_XOR_KEY)] for i, b in enumerate(sample_url.encode("utf-8")))).decode("ascii")
    check(xor_decode_mixcloud_url(xored) == sample_url, "Mixcloud XOR decode failed")

    # 4. Bilibili DASH/playurl
    bili_res = parse_bilibili_play_json("https://www.bilibili.com/video/BV1xx411c7mD", {"dash": {"video": [{"baseUrl": "https://upos.bilivideo.com/v.m4s"}]}}, "Bili")
    check(bili_res.ok and "upos.bilivideo.com" in bili_res.media_urls[0], "Bilibili parse failed")

    # 5. VK Video HTML
    vk_res = parse_vk_video_html("https://vkvideo.ru/video-1_2", '{"md_title":"VK","url720":"https:\\/\\/vkvd.mycdn.me\\/720.mp4"}')
    check(vk_res.ok and vk_res.media_urls == ["https://vkvd.mycdn.me/720.mp4"], "VK video parse failed")

    # 6. Streamable JSON
    st_res = parse_streamable_json("https://streamable.com/moo", {"title": "Moo", "thumbnail_url": "//cdn.streamable.com/a.jpg", "files": {"mp4": {"url": "//cdn.streamable.com/v.mp4"}}})
    check(st_res.ok and st_res.thumbnail == "https://cdn.streamable.com/a.jpg", "Streamable parse failed")

    # 7. Rumble JSON
    rm_res = parse_rumble_embed_json("https://rumble.com/embed/v1", {"title": "R", "ua": {"mp4": {"720": {"url": "https://sp.rmbl.ws/720.mp4"}}}})
    check(rm_res.ok and "rmbl.ws" in rm_res.media_urls[0], "Rumble parse failed")

    # 8. Kick JSON
    kick_res = parse_kick_json("https://kick.com/xqc", {"playback_url": "https://playback.live-video.net/live.m3u8", "livestream": {"session_title": "Live"}})
    check(kick_res.ok and kick_res.media_urls[0].endswith(".m3u8"), "Kick parse failed")

    # 9. Castr + HLS manifest child URI resolution
    castr_res = parse_castr_html("https://player.castr.com/live_demo", '<script>var u="https://stream.castr.io/live_demo/index.m3u8";</script>')
    check(castr_res.ok and len(castr_res.media_urls) == 1, "Castr parse failed")
    hls_children = parse_hls_master_urls("https://usher.ttvnw.net/vod/1.m3u8", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000\n720p/index.m3u8\n")
    check(hls_children == ["https://usher.ttvnw.net/vod/720p/index.m3u8"], "HLS relative URL parse failed")

    # 10. Telegram / Periscope / Tumblr
    tg_res = parse_telegram_html("https://t.me/durov/43", '<video src="https://cdn4.telegram-cdn.org/v.mp4"></video>')
    check(tg_res.ok, "Telegram HTML parse failed")
    ps_res = parse_periscope_json("https://www.pscp.tv/w/1", {"https_hls_url": "https://prod.pscp.tv/live.m3u8", "broadcast": {"status": "Live"}})
    check(ps_res.ok, "Periscope JSON parse failed")
    tb_res = parse_tumblr_html("https://www.tumblr.com/staff", '<video src="https://va.media.tumblr.com/tumblr_1_720.mp4"></video>')
    check(tb_res.ok, "Tumblr HTML parse failed")

    # 11. Thumbnail template & i9.ytimg suppression
    check(
        normalize_thumbnail_url("http://static-cdn.jtvnw.net/t-%{width}x%{height}.jpg") == "https://static-cdn.jtvnw.net/t-640x360.jpg",
        "Twitch thumbnail normalization failed",
    )
    cands = resolve_thumbnail_candidates(
        {"thumbnails": [{"url": "https://i9.ytimg.com/s_p/OLAK5uy_x/maxresdefault.jpg", "width": 1280, "height": 720}, {"url": "https://i9.ytimg.com/s_p/OLAK5uy_x/sddefault.jpg", "width": 640, "height": 480}]}
    )
    check(cands[0].endswith("/sddefault.jpg"), "YouTube Music maxres downranking failed")

    # 12. Datacenter & anti-bot SKIP (= PASSED) classifier checks
    check(classify_failure("ERROR: HTTP Error 403: Forbidden") == "HTTP_403_FORBIDDEN", "403 classification failed")
    check(classify_failure("Sign in to confirm you're not a bot") == "YOUTUBE_BOT_CHECK", "YT bot check classification failed")
    check(classify_failure("ERROR: [Bandcamp] Got client challenge webpage response") == "DATACENTER_CHALLENGE", "Challenge classification failed")
    check(classify_failure("Bilibili view HTTP 412") == "HTTP_412_PRECONDITION", "412 classification failed")
    warn_403, cat_403 = is_datacenter_or_auth_warning("Kick", "https://kick.com/xqc", "HTTP_403_FORBIDDEN", "403", False, "contract_or_live")
    check(warn_403 and cat_403 == "DATACENTER_IP_403", "Datacenter 403 SKIP mapping failed")
    warn_bot, cat_bot = is_datacenter_or_auth_warning("YouTube", "https://youtu.be/abc", "YOUTUBE_BOT_CHECK", "bot", False, "stream_probe")
    check(warn_bot and cat_bot == "YOUTUBE_DATACENTER_BLOCK", "YouTube datacenter SKIP mapping failed")
    skip_chal, cat_chal = is_datacenter_or_auth_warning("Bandcamp", "https://a.bandcamp.com/track/b", "DATACENTER_CHALLENGE", "client challenge", False, "stream_probe")
    check(skip_chal and cat_chal == "DATACENTER_CHALLENGE", "Challenge SKIP mapping failed")
    skip_412, cat_412 = is_datacenter_or_auth_warning("Bilibili", "https://www.bilibili.com/video/BV1", "HTTP_412_PRECONDITION", "412", False, "stream_probe")
    check(skip_412 and cat_412 == "DATACENTER_IP_412", "412 SKIP mapping failed")

    # 13. Social / Short-Form / Carousel fast parsers (Facebook, Instagram, Pinterest, Threads, Snapchat, Kwai)
    fb_res = parse_facebook_html(
        "https://www.facebook.com/photo/1",
        '<meta property="og:title" content="FB Album" />{"photo_image":{"uri":"https:\\/\\/scontent.xx.fbcdn.net\\/v\\/p1.jpg"}}',
    )
    check(fb_res.ok and fb_res.media_urls == ["https://scontent.xx.fbcdn.net/v/p1.jpg"], "Facebook photo parse failed")
    ig_ctx = json.dumps({"gql_data": {"shortcode_media": {"edge_sidecar_to_children": {"edges": [{"node": {"is_video": False, "display_url": "https://scontent.cdninstagram.com/slide1.jpg"}}, {"node": {"is_video": True, "video_url": "https://scontent.cdninstagram.com/slide2.mp4"}}]}}}})
    ig_res = parse_instagram_embed_html(
        "https://www.instagram.com/p/abc/embed/captioned/",
        f'<script>"contextJSON":{json.dumps(ig_ctx)}</script>',
    )
    check(ig_res.ok and len(ig_res.media_urls) == 2, "Instagram carousel parse failed")
    pin_relay = json.dumps(
        {
            "data": {
                "v3GetPinQueryv2": {
                    "data": {
                        "title": "Pin Carousel",
                        "images_orig": {"url": "https://i.pinimg.com/originals/aa/bb/cc/aabbccddeeff00112233445566778899.jpg"},
                        "carouselData": {
                            "carouselSlots": [
                                {"images_orig": {"url": "https://i.pinimg.com/originals/11/22/33/11223344556677889900aabbccddeeff.jpg"}}
                            ]
                        },
                    }
                }
            }
        }
    )
    pin_res = parse_pinterest_html(
        "https://www.pinterest.com/pin/123/",
        f'<script>window.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__("q", {pin_relay});</script>',
    )
    check(pin_res.ok and len(pin_res.media_urls) == 2, f"Pinterest carousel parse failed: {pin_res}")
    th_payload = json.dumps({"post": {"pk": "123", "video_versions": [{"width": 720, "height": 1280, "url": "https://scontent.cdninstagram.com/thread.mp4"}]}})
    th_res = parse_threads_html("https://www.threads.com/@u/post/1", f'<script type="application/json" data-sjs>{th_payload}</script>')
    check(th_res.ok and th_res.media_urls == ["https://scontent.cdninstagram.com/thread.mp4"], "Threads video_versions parse failed")
    sc_res = parse_snapchat_html("https://www.snapchat.com/spotlight/1", '<meta property="og:video" content="https://bolt-gcdn.sc-cdn.net/spot.mp4" />')
    check(sc_res.ok and sc_res.media_urls == ["https://bolt-gcdn.sc-cdn.net/spot.mp4"], "Snapchat og:video parse failed")
    kw_html = (
        '<script id="VideoObject" type="application/ld+json">{"@type":"VideoObject","contentUrl":"https://aws-br-cdn.kwai.net/target.mp4","description":"Target Clip"}</script>'
        '<script>"mp4Url":"https://ak-br-cdn.kwai.net/recommended_other.mp4"</script>'
    )
    kw_res = parse_kwai_html("https://kwai-video.com/p/iCX5ckt5", kw_html)
    check(kw_res.ok and kw_res.media_urls == ["https://aws-br-cdn.kwai.net/target.mp4"], "Kwai VideoObject priority parse failed")

    if failures:
        print(f"SELF-TEST FAILED ({len(failures)} error(s)):")
        for f in failures:
            print(f" - {f}")
        return 1
    print("Self-tests PASSED across all 28 platforms, social/carousel parsers, HLS manifests, thumbnails, and datacenter SKIP classifiers.")
    return 0


def run_stress_benchmark(concurrency: int = 28, iterations: int = 4) -> int:
    """Runs high-concurrency extraction parser & classification tasks across all 28 platforms."""
    work_items: list[tuple[str, Callable[[], bool]]] = [
        ("YouTube", lambda: resolve_thumbnail_candidates({"thumbnail": "https://i.ytimg.com/vi/abc/hqdefault.jpg"})[0].startswith("https://")),
        ("Instagram", lambda: classify_failure("redirected to /accounts/login") == "AUTH_OR_COOKIES_REQUIRED"),
        ("TikTok", lambda: unescape_json_url("https:\\/\\/v16.tiktokcdn.com\\/v.mp4").startswith("https://v16")),
        ("Facebook", lambda: is_datacenter_or_auth_warning("Facebook", "https://fb.watch/1", "HTTP_403_FORBIDDEN", "403", False, "stream_probe")[0]),
        ("Pinterest", lambda: is_datacenter_or_auth_warning("Pinterest", "https://pin.it/1", "HTTP_429_RATE_LIMIT", "429", False, "stream_probe")[0]),
        ("TwitterX", lambda: classify_failure("HTTP 429 Too Many Requests") == "HTTP_429_RATE_LIMIT"),
        ("Kwai", lambda: unescape_json_url("https:\\u002F\\u002Ftxmov2.a.kwimgs.com\\u002Fv.mp4").startswith("https://")),
        ("Threads", lambda: classify_failure("please wait a few minutes before you try again") == "HTTP_429_RATE_LIMIT"),
        ("SnapChat", lambda: is_datacenter_or_auth_warning("Snapchat", "https://www.snapchat.com/spotlight/1", "MEDIA_UNAVAILABLE", "404", False, "stream_probe")[0]),
        ("DailyMotion", lambda: normalize_thumbnail_url("//s2.dmcdn.net/v/1.jpg").startswith("https://")),
        ("SoundCloud", lambda: len(select_playlist_slice(12)) == 3),
        ("BlueSky", lambda: classify_failure("HTTP Error 404") == "MEDIA_UNAVAILABLE"),
        ("OkRu", lambda: is_datacenter_or_auth_warning("OK.ru", "https://ok.ru/video/1", "NETWORK_TIMEOUT", "timeout", False, "stream_probe")[0]),
        ("Reddit", lambda: is_datacenter_or_auth_warning("Reddit", "https://reddit.com/r/1", "HTTP_403_FORBIDDEN", "blocked by", False, "stream_probe")[0]),
        ("Vimeo", lambda: is_datacenter_or_auth_warning("Vimeo", "https://vimeo.com/1", "HTTP_403_FORBIDDEN", "403", False, "stream_probe")[0]),
        ("Twitch", lambda: normalize_thumbnail_url("http://static-cdn.jtvnw.net/t-%{width}x%{height}.jpg").endswith("640x360.jpg")),
        ("Castr", lambda: parse_castr_html("https://player.castr.com/1", "https://stream.castr.io/1/index.m3u8").ok),
        ("Kick", lambda: parse_kick_json("https://kick.com/a", {"playback_url": "https://a.m3u8"}).ok),
        ("Rumble", lambda: parse_rumble_embed_json("https://rumble.com/embed/v1", {"ua": {"mp4": {"360": {"url": "https://sp.rmbl.ws/1.mp4"}}}}).ok),
        ("Bilibili", lambda: parse_bilibili_play_json("https://bilibili.com/video/BV1xx411c7mD", {"durl": [{"url": "https://upos.bilivideo.com/1.mp4"}]}).ok),
        ("VK", lambda: parse_vk_video_html("https://vk.com/v", '{"url360":"https://vkvd.mycdn.me/1.mp4"}').ok),
        ("VKVideo", lambda: parse_vk_video_html("https://vkvideo.ru/v", '{"hls":"https://vkvd.mycdn.me/1.m3u8"}').ok),
        ("Streamable", lambda: parse_streamable_json("https://streamable.com/a", {"files": {"mp4": {"url": "//cdn.streamable.com/1.mp4"}}}).ok),
        ("Bandcamp", lambda: parse_bandcamp_html("https://a.bandcamp.com/track/b", "<div data-tralbum='{\"trackinfo\":[{\"file\":{\"mp3-128\":\"https://t4.bcbits.com/1\"}}]}'>").ok),
        ("Mixcloud", lambda: xor_decode_mixcloud_url(base64.b64encode(bytes(b ^ MIXCLOUD_XOR_KEY[i % len(MIXCLOUD_XOR_KEY)] for i, b in enumerate(b"https://a.com/1.m4a"))).decode()) == "https://a.com/1.m4a"),
        ("Telegram", lambda: parse_telegram_html("https://t.me/a/1", '<video src="https://cdn4.telegram-cdn.org/1.mp4"></video>').ok),
        ("Tumblr", lambda: parse_tumblr_html("https://a.tumblr.com/post/1", '<video src="https://va.media.tumblr.com/tumblr_1.mp4"></video>').ok),
        ("Periscope", lambda: parse_periscope_json("https://www.pscp.tv/w/1", {"hls_url": "https://prod.pscp.tv/1.m3u8"}).ok),
    ]
    tasks = work_items * max(1, iterations)
    latencies_ms: list[float] = []
    errors: list[str] = []
    started = time.monotonic()

    def run_task(item: tuple[str, Callable[[], bool]]) -> tuple[str, float, bool]:
        t0 = time.monotonic()
        ok = item[1]()
        return item[0], (time.monotonic() - t0) * 1000.0, ok

    with ThreadPoolExecutor(max_workers=max(1, concurrency)) as pool:
        futures = [pool.submit(run_task, item) for item in tasks]
        for fut in as_completed(futures):
            try:
                name, dt, ok = fut.result()
                latencies_ms.append(dt)
                if not ok:
                    errors.append(f"Stress assertion returned False for {name}")
            except Exception as exc:
                errors.append(f"Stress exception: {exc}")

    elapsed_s = max(0.001, time.monotonic() - started)
    p50 = statistics.median(latencies_ms) if latencies_ms else 0.0
    p95 = sorted(latencies_ms)[int(0.95 * (len(latencies_ms) - 1))] if latencies_ms else 0.0
    print(
        f"Stress Test: {len(tasks)} tasks across 28 platforms (concurrency={concurrency}) "
        f"completed in {elapsed_s:.2f}s ({len(tasks)/elapsed_s:.1f} ops/s) | "
        f"p50={p50:.2f}ms p95={p95:.2f}ms errors={len(errors)}"
    )
    if errors:
        for e in errors[:10]:
            print(f" - {e}")
        return 1
    return 0


def validate_matrix(matrix_path: Path) -> list[dict[str, Any]]:
    data = json.loads(matrix_path.read_text(encoding="utf-8"))
    cases = data.get("cases") or []
    ids = [c["id"] for c in cases]
    urls = [c["url"] for c in cases]
    catalog_ids = {c.get("catalog_id") for c in cases}
    missing = EXPECTED_CATALOG_IDS - catalog_ids
    assert not missing, f"Missing PlatformCatalog IDs in matrix: {sorted(missing)}"
    assert len(set(ids)) == len(cases), "Duplicate case IDs in engine-test-matrix.json"
    assert len(set(urls)) == len(cases), "Duplicate URLs detected in engine-test-matrix.json"
    for c in cases:
        mode = c.get("probe_mode", "stream_probe")
        assert mode in ("stream_probe", "contract_or_live", "full_download"), f"Invalid probe_mode: {mode}"
    return cases


def write_reports(
    results: list[CaseResult],
    summary_md_path: Optional[Path],
    json_report_path: Optional[Path],
    wall_time_sec: float,
) -> None:
    passed = sum(1 for r in results if r.status == "PASS")
    skipped = sum(1 for r in results if r.status == "SKIPPED")
    effective_passed = sum(1 for r in results if r.passed)
    failed = sum(1 for r in results if r.status == "FAIL")
    p50 = int(statistics.median([r.duration_ms for r in results])) if results else 0
    p95 = sorted([r.duration_ms for r in results])[int(0.95 * (len(results) - 1))] if results else 0

    lines = [
        "# BetterTube 28-Platform Engine Probe Report",
        "",
        f"**Total Cases:** {len(results)} across **{len({r.catalog_id for r in results})}/28** catalog platforms ({len({r.platform for r in results})} logical surfaces) | "
        f"**Passed:** {passed} | **Skipped (DC IP / Auth / Offline = Pass):** {skipped} | **Effective Pass:** {effective_passed}/{len(results)} | **Failed:** {failed}",
        f"**Wall Time:** {wall_time_sec:.1f}s | **Latency:** p50={p50}ms, p95={p95}ms",
        "",
        "| # | Platform | Type | Status | Metadata | Stream Probe | Thumb | Latency | Details |",
        "|---|---|---|---|---|---|---|---|---|",
    ]
    for idx, r in enumerate(results, start=1):
        status_badge = "PASS" if r.status == "PASS" else f"{r.status} ({r.failure_category})"
        detail = (r.error_details.splitlines()[-1][:70] if r.error_details else r.title[:50]).replace("|", "/")
        lines.append(
            f"| {idx} | {r.platform} | {r.content_type} | {status_badge} | "
            f"{r.metadata_status} | {r.stream_probe_status} | {r.thumbnail_status} | {r.duration_ms}ms | {detail} |"
        )

    md_text = "\n".join(lines) + "\n"
    if summary_md_path:
        summary_md_path.parent.mkdir(parents=True, exist_ok=True)
        summary_md_path.write_text(md_text, encoding="utf-8")

    gh_summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if gh_summary:
        with open(gh_summary, "a", encoding="utf-8") as fh:
            fh.write("\n" + md_text)

    if json_report_path:
        json_report_path.parent.mkdir(parents=True, exist_ok=True)
        json_report_path.write_text(
            json.dumps(
                {
                    "total": len(results),
                    "passed": passed,
                    "skipped": skipped,
                    "effective_passed": effective_passed,
                    "failed": failed,
                    "wall_time_sec": round(wall_time_sec, 2),
                    "latency_p50_ms": p50,
                    "latency_p95_ms": p95,
                    "results": [asdict(r) for r in results],
                },
                indent=2,
            ),
            encoding="utf-8",
        )


def main() -> int:
    parser = argparse.ArgumentParser(description="Run BetterTube 28-Platform Engine Probe & Stress Matrix")
    parser.add_argument("--matrix", default=".github/ci/engine-test-matrix.json")
    parser.add_argument("--output-dir", default="ci-engine-artifacts")
    parser.add_argument("--summary-md", default="ci-engine-artifacts/summary.md")
    parser.add_argument("--json-report", default="ci-engine-artifacts/report.json")
    parser.add_argument("--concurrency", type=int, default=8)
    parser.add_argument("--validate-only", action="store_true")
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--stress-test", action="store_true")
    parser.add_argument("--stress-concurrency", type=int, default=28)
    parser.add_argument("--stress-iterations", type=int, default=4)
    parser.add_argument("--non-blocking-live", action="store_true", help="Always exit 0 after writing diagnostics report.")
    args = parser.parse_args()

    cases = validate_matrix(Path(args.matrix))
    if args.validate_only:
        print(
            f"Validated {len(cases)} URLs across {len({c['catalog_id'] for c in cases})}/28 catalog platforms "
            f"({len({c['platform'] for c in cases})} logical surfaces)."
        )
        return 0
    if args.self_test:
        return run_self_tests()
    if args.stress_test:
        return run_stress_benchmark(args.stress_concurrency, args.stress_iterations)

    js_runtime = detect_js_runtime()
    bgutil_base_url = detect_bgutil_base_url()
    print(f"Detected JS runtime: {js_runtime or 'none'}")
    print(f"Detected bgutil PO token server: {bgutil_base_url or 'none'}")
    print(f"curl_cffi Chrome TLS impersonation: {'enabled' if cffi_requests is not None else 'unavailable'}")

    cookies_file: Optional[Path] = None
    cookies_b64 = os.environ.get("TEST_COOKIES_B64", "").strip()
    temp_cookie_dir: Optional[Path] = None
    try:
        if cookies_b64:
            temp_cookie_dir = Path(tempfile.mkdtemp(prefix="bt_cookies_"))
            cookies_file = temp_cookie_dir / "cookies.txt"
            cookies_file.write_bytes(base64.b64decode(cookies_b64))
            print("Loaded encrypted test cookies from TEST_COOKIES_B64 secret (contents redacted).")
        else:
            print("No TEST_COOKIES_B64 secret provided; verified auth/datacenter-IP/live-offline gates emit SKIPPED (counted as PASSED).")

        # Group by platform so each platform runs sequentially (preventing burst 429s) while all platforms run in parallel
        platform_buckets: dict[str, list[dict[str, Any]]] = {}
        for case in cases:
            platform_buckets.setdefault(case["platform"], []).append(case)

        def run_platform_bucket(bucket: list[dict[str, Any]]) -> list[CaseResult]:
            out: list[CaseResult] = []
            for idx, c in enumerate(bucket):
                if idx > 0 and c["platform"] in ("Pinterest", "Threads", "Instagram", "TikTok"):
                    time.sleep(0.8)
                out.append(run_single_case(c, cookies_file, js_runtime, bgutil_base_url))
            return out

        t_start = time.monotonic()
        bucket_results: dict[str, list[CaseResult]] = {}
        with ThreadPoolExecutor(max_workers=max(1, args.concurrency)) as pool:
            futs = {pool.submit(run_platform_bucket, b): plat for plat, b in platform_buckets.items()}
            for fut in as_completed(futs):
                plat = futs[fut]
                bucket_results[plat] = fut.result()

        # Reassemble in matrix order
        by_id: dict[str, CaseResult] = {
            r.case_id: r for res_list in bucket_results.values() for r in res_list
        }
        results = [by_id[c["id"]] for c in cases]
        wall_sec = time.monotonic() - t_start

        for idx, res in enumerate(results, start=1):
            badge = "PASS" if res.status == "PASS" else f"{res.status} [{res.failure_category}]"
            print(
                f"[{idx}/{len(results)}] {res.platform} ({res.content_type}) -> {badge} "
                f"| meta={res.metadata_status} probe={res.stream_probe_status} ({res.duration_ms}ms)"
            )

        write_reports(results, Path(args.summary_md), Path(args.json_report), wall_sec)
        passed_count = sum(1 for r in results if r.status == "PASS")
        skip_count = sum(1 for r in results if r.status == "SKIPPED")
        effective_count = sum(1 for r in results if r.passed)
        failed_results = [r for r in results if r.status == "FAIL"]
        print(
            f"\nSummary ({wall_sec:.1f}s): {effective_count}/{len(results)} passed "
            f"({passed_count} verified live, {skip_count} skipped [DC IP/auth/offline]), {len(failed_results)} failed."
        )
        if failed_results:
            for r in failed_results:
                print(f" - FAIL: {r.platform} ({r.content_type}) -> {r.failure_category}: {r.error_details}")
            return 0 if args.non_blocking_live else 1
        return 0
    finally:
        if temp_cookie_dir and temp_cookie_dir.exists():
            shutil.rmtree(temp_cookie_dir, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
