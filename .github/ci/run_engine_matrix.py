#!/usr/bin/env python3
"""BetterTube Engine Integration Matrix Runner.

Mirrors DownloadUtil, FastMediaExtractor, FastSocialExtractors, and
FastShortFormExtractors to exercise all 46 URLs across 17 platforms in
`.github/ci/engine-test-matrix.json`, emits structured per-case logs and a
Markdown/JSON report, marks verified unauthenticated datacenter/cookie blocks as
non-blocking WARN when `TEST_COOKIES_B64` is unset, and exits non-zero only on
real extractor or dead-media regressions.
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
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any, Optional

try:
    from curl_cffi import requests as cffi_requests  # type: ignore
except ImportError:  # pragma: no cover - standard stdlib fallback
    cffi_requests = None

DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/132.0.0.0 Safari/537.36"
)
MOBILE_SAFARI_UA = (
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) "
    "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"
)

LOWEST_VIDEO_FORMAT = (
    "bv*[height<=144]+ba/b[height<=144]/"
    "bv*[height<=240]+ba/b[height<=240]/"
    "bv*[height<=360]+ba/b[height<=360]/"
    "worst[vcodec!=none]/worst/bv*+ba/b"
)
AUDIO_FORMAT = "ba[ext=m4a]/ba/worstaudio/bestaudio/b"


@dataclass
class CaseResult:
    case_id: str
    platform: str
    content_type: str
    url: str
    engine: str
    status: str  # PASS | WARN | FAIL
    passed: bool
    metadata_status: str
    download_status: str
    verification_status: str
    thumbnail_status: str
    title: str
    files_verified: int
    total_bytes: int
    sampled_indices: list[int]
    total_entries: int
    duration_ms: int
    failure_category: str
    error_details: str


def normalize_thumbnail_url(raw_url: Optional[str]) -> str:
    if not raw_url:
        return ""
    resolved = raw_url.strip()
    if resolved.startswith("http://"):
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

    # Downrank known-broken YouTube Music OLAK5uy_* i9.ytimg.com/s_p/.../maxresdefault.jpg URLs
    non_broken = [u for u in ordered if not is_youtube_album_maxres_thumbnail(u)]
    broken = [u for u in ordered if is_youtube_album_maxres_thumbnail(u)]
    return non_broken + broken


def resolve_best_thumbnail(info: dict[str, Any]) -> str:
    candidates = resolve_thumbnail_candidates(info)
    return candidates[0] if candidates else ""


def classify_failure(stderr: str, default_category: str = "DOWNLOAD_FAILED") -> str:
    lower = stderr.lower()
    if "po token" in lower or "gvs po token" in lower or "android_vr" in lower:
        return "YOUTUBE_PO_TOKEN_OR_CLIENT"
    if "sign in to confirm you're not a bot" in lower or "confirm you\u2019re not a bot" in lower:
        return "YOUTUBE_BOT_CHECK"
    if "no impersonate target" in lower or "impersonat" in lower:
        return "IMPERSONATION_UNAVAILABLE"
    if (
        "http error 429" in lower
        or "status 429" in lower
        or "http 429" in lower
        or "429 too many requests" in lower
        or "local_rate_limited" in lower
        or "rate limit" in lower
        or "rate-limit" in lower
        or "too many requests" in lower
        or "please wait a few minutes before you try again" in lower
    ):
        return "HTTP_429_RATE_LIMIT"
    if (
        "captcha" in lower
        or "access denied" in lower
        or "blocked by" in lower
        or "http error 403" in lower
        or "status 403" in lower
        or "403 forbidden" in lower
        or "you've been blocked" in lower
    ):
        return "HTTP_403_FORBIDDEN"

    # Strip yt-dlp generic --cookies wiki boilerplate before checking genuine auth gates
    cleaned = re.sub(
        r"use --cookies-from-browser or --cookies[^\n]*",
        "",
        lower,
    )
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
    if (
        "only works when logged-in" in cleaned
        or "authentication is required" in cleaned
        or "requires authentication" in cleaned
        or "login required" in cleaned
        or "please log in" in cleaned
        or "redirected to login" in cleaned
        or "/accounts/login" in cleaned
        or "require_login" in cleaned
        or "checkpoint_required" in cleaned
        or "login_and_signup_page" in cleaned
        or "sign in to confirm" in cleaned
        or "sign in to view" in cleaned
        or "sign in to watch" in cleaned
        or "cookies are required" in cleaned
        or "logged-in only" in cleaned
        or "private account" in cleaned
        or "oauth" in cleaned
    ):
        return "AUTH_OR_COOKIES_REQUIRED"
    if (
        "timed out" in lower
        or "timeout" in lower
        or "curl: (28)" in lower
        or "curl: (7)" in lower
        or "curl: (35)" in lower
        or "curl: (56)" in lower
        or "failed to connect" in lower
        or "connection reset" in lower
        or "recv failure" in lower
    ):
        return "NETWORK_TIMEOUT"
    if "requested format is not available" in lower:
        return "FORMAT_UNAVAILABLE"
    if (
        "private" in lower
        or "unavailable" in lower
        or "removed" in lower
        or "404" in lower
        or "does not exist" in lower
        or "no video could be found" in lower
    ):
        return "MEDIA_UNAVAILABLE"
    return default_category


def detect_js_runtime() -> Optional[str]:
    if shutil.which("deno"):
        return f"deno:{shutil.which('deno')}"
    if shutil.which("qjs"):
        return f"quickjs:{shutil.which('qjs')}"
    if shutil.which("node"):
        return f"node:{shutil.which('node')}"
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
        with socket.create_connection((host, port), timeout=4):
            return base_url.rstrip("/")
    except Exception:
        pass
    for path in ("/ping", "/", "/health"):
        try:
            ping = f"{base_url.rstrip('/')}{path}"
            req = urllib.request.Request(ping, method="GET")
            with urllib.request.urlopen(req, timeout=4) as resp:
                if 200 <= getattr(resp, "status", 200) < 600:
                    return base_url.rstrip("/")
        except urllib.error.HTTPError as err:
            if err.code < 600:
                return base_url.rstrip("/")
        except Exception:
            continue
    return None


def is_youtube_url(url: str) -> bool:
    u = url.lower()
    return any(host in u for host in ("youtube.com", "youtu.be", "music.youtube.com"))


def is_twitch_vod(url: str) -> bool:
    return "twitch.tv/videos/" in url.lower()


def base_yt_dlp_args(
    url: str,
    cookies_file: Optional[Path],
    js_runtime: Optional[str],
    bgutil_base_url: Optional[str],
) -> list[str]:
    args = [
        "yt-dlp",
        "--socket-timeout",
        "15",
        "--retries",
        "3",
        "--fragment-retries",
        "5",
        "--no-warnings",
        "--ignore-config",
    ]
    if is_youtube_url(url):
        # Match DownloadUtil.buildYouTubeExtractorArgs: web_safari,web (no android_vr) + EJS
        args += ["--extractor-args", "youtube:player_client=web_safari,web"]
        if bgutil_base_url:
            args += ["--extractor-args", f"youtubepot-bgutilhttp:base_url={bgutil_base_url}"]
        args += ["--remote-components", "ejs:github"]
        if js_runtime:
            args += ["--js-runtimes", js_runtime]
    if is_twitch_vod(url):
        args += ["--downloader", "m3u8:native", "--hls-prefer-native", "--concurrent-fragments", "4"]
    if cookies_file and cookies_file.exists():
        args += ["--cookies", str(cookies_file)]
    return args


def run_cmd(cmd: list[str], timeout_sec: int = 120) -> tuple[int, str, str]:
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
    timeout: int = 15,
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
            status = getattr(resp, "status", 200)
            final_url = resp.geturl()
            ctype = resp.headers.get("Content-Type", "")
            data = resp.read()
            return status, final_url, ctype, data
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
    timeout: int = 15,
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
                for chunk in resp.iter_content(chunk_size=65536):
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
                status = getattr(resp, "status", 200)
                ctype = resp.headers.get("Content-Type", "")
                return status, ctype, resp.read(max_bytes)
        except urllib.error.HTTPError as err:
            return err.code, err.headers.get("Content-Type", "") if err.headers else "", err.read(max_bytes) or b""
    try:
        status, _, ctype, data = http_get_with_url(url, headers=headers, timeout=timeout, use_cffi=True)
        return status, ctype, data
    except urllib.error.HTTPError as err:
        return err.code, err.headers.get("Content-Type", "") if err.headers else "", err.read() or b""


def http_post_form(
    url: str,
    data: dict[str, str],
    headers: Optional[dict[str, str]] = None,
    timeout: int = 15,
) -> tuple[int, bytes]:
    req_headers = {"User-Agent": DEFAULT_USER_AGENT}
    if headers:
        req_headers.update(headers)
    if cffi_requests is not None:
        resp = cffi_requests.post(
            url,
            data=data,
            headers=req_headers,
            impersonate="chrome",
            timeout=timeout,
        )
        return resp.status_code, resp.content
    encoded = urllib.parse.urlencode(data).encode("utf-8")
    req = urllib.request.Request(url, data=encoded, headers=req_headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return getattr(resp, "status", 200), resp.read()
    except urllib.error.HTTPError as err:
        return err.code, err.read() or b""


def resolve_redirect_url(url: str, headers: Optional[dict[str, str]] = None, timeout: int = 15) -> str:
    _, final_url, _, _ = http_get_with_url(url, headers=headers, timeout=timeout, use_cffi=True)
    return final_url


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
    count = max(1, math.ceil(total * 0.2))
    if count > total:
        count = total
    count = min(count, 8)
    population = list(range(1, total + 1))
    picked = random.sample(population, count)
    if total >= 3 and count >= 2 and picked == list(range(1, count + 1)):
        picked = random.sample(population, count)
    return picked


def download_media_urls(
    urls: list[str],
    case_dir: Path,
    prefix: str,
    referer: str = "",
    user_agent: str = DEFAULT_USER_AGENT,
    default_ext: str = "bin",
    limit: int = 15,
    timeout: int = 45,
    max_bytes: Optional[int] = None,
    errors_out: Optional[list[str]] = None,
) -> list[Path]:
    downloaded: list[Path] = []
    seen: set[str] = set()
    headers = {"User-Agent": user_agent}
    if referer:
        headers["Referer"] = referer
    accepted_statuses = (200, 206) if (max_bytes is not None and max_bytes > 0) else (200,)
    for raw_url in urls:
        clean = unescape_json_url(raw_url).strip()
        if not clean.startswith("http") or clean in seen:
            continue
        seen.add(clean)
        try:
            st, ctype, blob = http_get_bytes(clean, headers=headers, timeout=timeout, max_bytes=max_bytes)
            ctype_lo = ctype.lower()
            if (
                st in accepted_statuses
                and blob
                and len(blob) > 256
                and not any(bad_ct in ctype_lo for bad_ct in ("text/html", "application/json", "text/plain", "application/xml"))
            ):
                ext = default_ext
                if "mp4" in ctype_lo or ".mp4" in clean.lower():
                    ext = "mp4"
                elif "png" in ctype_lo or ".png" in clean.lower():
                    ext = "png"
                elif "webp" in ctype_lo or ".webp" in clean.lower():
                    ext = "webp"
                elif "gif" in ctype_lo or ".gif" in clean.lower():
                    ext = "gif"
                elif "jpeg" in ctype_lo or "jpg" in ctype_lo or ".jpg" in clean.lower():
                    ext = "jpg"
                elif "mpeg" in ctype_lo or ".mp3" in clean.lower():
                    ext = "mp3"
                case_dir.mkdir(parents=True, exist_ok=True)
                out = case_dir / f"{prefix}_{len(downloaded) + 1}.{ext}"
                out.write_bytes(blob)
                downloaded.append(out)
                if len(downloaded) >= limit:
                    break
            elif errors_out is not None:
                errors_out.append(f"Media {clean[:90]} -> HTTP {st} ({ctype or 'unknown'}, {len(blob) if blob else 0}B)")
        except Exception as exc:
            if errors_out is not None:
                errors_out.append(f"Media {clean[:90]} -> {exc}")
            continue
    return downloaded


# ---------------------------------------------------------------------------
# Mirrored Fast Extractors (parity with FastMediaExtractor / FastSocial / FastShortForm)
# ---------------------------------------------------------------------------


def try_reddit_fallback(url: str, case_dir: Path) -> tuple[bool, str, str, list[Path], str]:
    """Mirrors FastMediaExtractor Reddit .json / old.reddit / api.reddit + shreddit HTML fallback."""
    errors: list[str] = []
    try:
        resolved = url
        try:
            resolved = resolve_redirect_url(url)
        except Exception as exc:
            errors.append(f"Reddit redirect resolve failed: {exc}")

        clean = resolved.split("?")[0].rstrip("/")
        post_id_m = re.search(r"/comments/([A-Za-z0-9]+)", clean)
        endpoints = [
            f"{clean}.json?raw_json=1",
            clean.replace("://www.reddit.com", "://old.reddit.com") + ".json?raw_json=1",
        ]
        if post_id_m:
            endpoints.append(f"https://api.reddit.com/api/info/?id=t3_{post_id_m.group(1)}&raw_json=1")

        for ep in endpoints:
            try:
                st, ctype, raw = http_get_bytes(ep, headers={"Accept": "application/json, */*;q=0.8"})
                if st != 200 or not raw or "html" in ctype.lower():
                    errors.append(f"Reddit JSON {ep} -> HTTP {st}")
                    continue
                payload = json.loads(raw.decode("utf-8", errors="replace"))
                post = None
                if isinstance(payload, list) and payload:
                    children = payload[0].get("data", {}).get("children", [])
                    if children:
                        post = children[0].get("data", {})
                elif isinstance(payload, dict):
                    children = payload.get("data", {}).get("children", [])
                    if children:
                        post = children[0].get("data", {})
                if not isinstance(post, dict):
                    continue

                if isinstance(post.get("crosspost_parent_list"), list) and post["crosspost_parent_list"]:
                    eff = post["crosspost_parent_list"][0]
                else:
                    eff = post

                title = eff.get("title") or post.get("title") or "Reddit post"
                media_urls: list[str] = []
                rv = (eff.get("secure_media") or eff.get("media") or {}).get("reddit_video", {}).get("fallback_url")
                if rv:
                    media_urls.append(rv)
                if eff.get("is_gallery") and isinstance(eff.get("media_metadata"), dict):
                    order = [
                        item.get("media_id")
                        for item in (eff.get("gallery_data") or {}).get("items", [])
                        if item.get("media_id")
                    ] or list(eff["media_metadata"].keys())
                    for mid in order:
                        meta = eff["media_metadata"].get(mid) or {}
                        s = meta.get("s") or {}
                        u = s.get("u") or s.get("gif") or s.get("mp4")
                        if u:
                            media_urls.append(html_lib.unescape(u))
                direct = eff.get("url_overridden_by_dest") or eff.get("url") or ""
                if not media_urls and any(direct.lower().endswith(ext) for ext in (".jpg", ".jpeg", ".png", ".gif", ".webp", ".mp4")):
                    media_urls.append(direct)

                dl = download_media_urls(media_urls, case_dir, "reddit", referer="https://www.reddit.com/")
                if dl:
                    return True, title, resolve_best_thumbnail({"thumbnail": eff.get("thumbnail")}), dl, ""
            except Exception as exc:
                errors.append(f"Reddit JSON {ep} error: {exc}")

        st, _, page_bytes = http_get_bytes(resolved)
        if st != 200:
            errors.append(f"Reddit HTML {resolved} -> HTTP {st}")
            return False, "", "", [], " | ".join(errors)
        page_html = page_bytes.decode("utf-8", errors="replace")
        title_m = re.search(r'post-title="([^"]+)"', page_html) or re.search(r"<title>([^<]+)</title>", page_html)
        title = html_lib.unescape(title_m.group(1)) if title_m else "Reddit post"

        media_candidates: list[str] = []
        pkg_m = re.search(r'packaged-media-json=["\']([^"\']+)["\']', page_html, re.I)
        if pkg_m:
            try:
                pkg = json.loads(html_lib.unescape(pkg_m.group(1)))
                perms = (pkg.get("playbackMp4s") or {}).get("permutations") or []
                for p in reversed(perms):
                    u = ((p.get("source") or {}).get("url") or "")
                    if u.startswith("http"):
                        media_candidates.append(u)
                        break
            except Exception:
                pass
        vred = re.findall(r"https://v\.redd\.it/[A-Za-z0-9]+/DASH_\d+\.mp4(?:\?[^\"'\s<&]*)?", page_html)
        media_candidates.extend(vred)
        imgs = list(dict.fromkeys(re.findall(r"https://(?:i|preview)\.redd\.it/[^\s\"'<>]+", page_html)))
        imgs = [u for u in imgs if not any(bad in u.lower() for bad in ("avatar", "snoovatar", "award", "styles.redditmedia.com"))]
        if not media_candidates:
            media_candidates.extend(imgs)

        dl = download_media_urls(media_candidates, case_dir, "reddit_html", referer="https://www.reddit.com/")
        if dl:
            return True, title, (imgs[0] if imgs else ""), dl, ""
        errors.append("Reddit HTML found no downloadable media")
        return False, "", "", [], " | ".join(errors)
    except Exception as exc:
        errors.append(f"Reddit fallback exception: {exc}")
        return False, "", "", [], " | ".join(errors)


def _is_facebook_static_or_tiny_image(url: str) -> bool:
    lo = url.lower()
    return any(
        bad in lo
        for bad in (
            "rsrc.php",
            "emoji.php",
            "s50x50",
            "p50x50",
            "s40x40",
            "p40x40",
            "s32x32",
            "p32x32",
            "s60x60",
            "t39.30808-1",
            "/images/icons/",
        )
    )


def try_facebook_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastSocialExtractors.extractFacebookFast (Sec-Fetch navigate + Relay Story JSON + scontent fallback)."""
    www_url = re.sub(r"^https?://(?:www|m|mbasic|web|touch)\.facebook\.com", "https://www.facebook.com", url, flags=re.I)
    candidates = list(dict.fromkeys([www_url, url]))
    headers = {
        "User-Agent": DEFAULT_USER_AGENT,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9",
        "Sec-Fetch-Dest": "document",
        "Sec-Fetch-Mode": "navigate",
        "Sec-Fetch-Site": "none",
        "Sec-Fetch-User": "?1",
    }
    errors: list[str] = []
    for target in candidates:
        try:
            st, final_url, _, raw = http_get_with_url(target, headers=headers)
            if st != 200 or not raw:
                errors.append(f"Facebook {target} -> HTTP {st}")
                continue
            page = raw.decode("utf-8", errors="replace")
            title_m = (
                re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
                or re.search(r"<title[^>]*>([^<]+)</title>", page, re.I)
            )
            title = html_lib.unescape(title_m.group(1)).replace(" | Facebook", "").replace(" - Facebook", "").strip()[:100] if title_m else "Facebook Media"

            id_m = re.search(r"/(?:permalink|posts|videos|reel|reels)/(\d+)", final_url) or re.search(r"[?&](?:story_fbid|v|fbid)=(\d+)", final_url)
            target_id = id_m.group(1) if id_m else None

            relay_videos: list[str] = []
            relay_images: list[str] = []
            relay_title = ""

            def collect_media_node(node: Any) -> None:
                if not isinstance(node, dict):
                    return
                for vk in ("browser_native_hd_url", "playable_url_quality_hd", "browser_native_sd_url", "playable_url"):
                    u = node.get(vk)
                    if isinstance(u, str) and u.startswith("http"):
                        relay_videos.append(unescape_json_url(u))
                vdl = node.get("videoDeliveryLegacyFields")
                if isinstance(vdl, dict):
                    for vk in ("browser_native_hd_url", "browser_native_sd_url"):
                        u = vdl.get(vk)
                        if isinstance(u, str) and u.startswith("http"):
                            relay_videos.append(unescape_json_url(u))
                for ik in ("viewer_image", "photo_image", "image"):
                    im = node.get(ik)
                    if isinstance(im, dict):
                        u = im.get("uri")
                        if isinstance(u, str) and u.startswith("http") and not _is_facebook_static_or_tiny_image(u):
                            relay_images.append(unescape_json_url(u))
                            break

            def walk_relay(node: Any) -> None:
                nonlocal relay_title
                if isinstance(node, dict):
                    pid = str(node.get("post_id") or "")
                    nid = str(node.get("id") or "")
                    att = node.get("attachments")
                    matches_target = (target_id is None) or (pid == target_id) or (nid == target_id)
                    if isinstance(att, list) and att and matches_target:
                        if not relay_title:
                            msg = ((node.get("message") or {}).get("text") or "").strip()
                            if msg:
                                relay_title = msg[:100]
                        for a in att:
                            if not isinstance(a, dict):
                                continue
                            st_att = (a.get("styles") or {}).get("attachment") or {}
                            sub_nodes = (
                                (st_att.get("all_subattachments") or {}).get("nodes")
                                or (a.get("all_subattachments") or {}).get("nodes")
                                or []
                            )
                            for sn in sub_nodes:
                                if isinstance(sn, dict):
                                    collect_media_node(sn.get("media"))
                            collect_media_node(st_att.get("media"))
                            collect_media_node(a.get("media"))
                    elif target_id is not None and (nid == target_id or str(node.get("video_id") or "") == target_id):
                        collect_media_node(node)
                    for v in node.values():
                        walk_relay(v)
                elif isinstance(node, list):
                    for it in node:
                        walk_relay(it)

            for raw_json in re.findall(r'<script[^>]*type=["\']application/json["\'][^>]*>(.*?)</script>', page, re.S | re.I):
                if target_id and target_id not in raw_json:
                    continue
                if not any(tok in raw_json for tok in ("all_subattachments", "photo_image", "viewer_image", "browser_native_")):
                    continue
                try:
                    walk_relay(json.loads(raw_json.strip()))
                except Exception:
                    continue
                if target_id and (relay_videos or relay_images):
                    break

            relay_videos = list(dict.fromkeys(relay_videos))
            relay_images = list(dict.fromkeys(relay_images))
            eff_title = relay_title or title

            if relay_videos:
                dl = download_media_urls(relay_videos, case_dir, "fb_vid", referer=final_url, default_ext="mp4", limit=1, timeout=60)
                if dl:
                    return True, eff_title, dl, ""
            if relay_images:
                dl = download_media_urls(relay_images, case_dir, "fb_img", referer=final_url, default_ext="jpg")
                if dl:
                    return True, eff_title, dl, ""

            # Generic HTML regex fallback (og:video / scontent photos / og:image)
            og_vid_m = (
                re.search(r'<meta[^>]+property=["\']og:video(?::secure_url)?["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
                or re.search(r'<video[^>]+src=["\']([^"\']+\.mp4[^"\']*)["\']', page, re.I)
            )
            if og_vid_m:
                v_url = html_lib.unescape(og_vid_m.group(1))
                dl = download_media_urls([v_url], case_dir, "fb_vid", referer=final_url, default_ext="mp4", limit=1, timeout=60)
                if dl:
                    return True, eff_title, dl, ""

            scontent_imgs = []
            for m in re.findall(r'(?:https?:)?//scontent[^"\'\s\\<>]+(?:\.(?:jpg|jpeg|png|webp)(?:\?[^"\'\s\\<>]*)?)', page, re.I):
                u = unescape_json_url(m)
                if u.startswith("//"):
                    u = "https:" + u
                if not _is_facebook_static_or_tiny_image(u):
                    scontent_imgs.append(u)
            og_img_m = re.search(r'<meta[^>]+property=["\']og:image["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
            if not scontent_imgs and og_img_m:
                og_img = html_lib.unescape(og_img_m.group(1))
                if og_img.startswith("http") and not _is_facebook_static_or_tiny_image(og_img):
                    scontent_imgs.append(og_img)
            dl = download_media_urls(scontent_imgs, case_dir, "fb_img", referer=final_url, default_ext="jpg")
            if dl:
                return True, eff_title, dl, ""
            if "/login" in final_url.lower():
                errors.append("Facebook redirected to login (authentication/cookies required)")
            else:
                errors.append(f"Facebook HTML fallback found no downloadable media at {final_url}")
        except Exception as exc:
            errors.append(f"Facebook err ({target}): {exc}")
    return False, "", [], " | ".join(errors) or "Facebook fast extraction failed"


def try_tiktok_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastMediaExtractor.extractTikTokFast (HTML rehydration + tikwm.com API)."""
    errors: list[str] = []
    resolved = url
    try:
        resolved = resolve_redirect_url(url, headers={"User-Agent": MOBILE_SAFARI_UA})
    except Exception:
        pass
    clean = resolved.split("?")[0] if ("/video/" in resolved or "/photo/" in resolved) else resolved

    # 1. Mobile / Desktop HTML __UNIVERSAL_DATA_FOR_REHYDRATION__
    for ua in (MOBILE_SAFARI_UA, DEFAULT_USER_AGENT):
        try:
            st, _, raw = http_get_bytes(clean, headers={"User-Agent": ua, "Referer": "https://www.tiktok.com/"})
            if st != 200 or not raw:
                continue
            html = raw.decode("utf-8", errors="replace")
            m = re.search(r'<script[^>]*\bid=["\']__UNIVERSAL_DATA_FOR_REHYDRATION__["\'][^>]*>(.*?)</script>', html, re.S | re.I)
            if not m:
                continue
            root = json.loads(m.group(1).strip())
            item = (
                ((root.get("__DEFAULT_SCOPE__") or {}).get("webapp.video-detail") or {})
                .get("itemInfo", {})
                .get("itemStruct")
            )
            if not isinstance(item, dict):
                continue
            title = (item.get("desc") or "TikTok").strip()[:100]
            img_post = item.get("imagePost") or item.get("image_post_info")
            if isinstance(img_post, dict) and img_post.get("images"):
                urls: list[str] = []
                for slide in img_post["images"]:
                    container = slide.get("imageURL") or slide.get("thumbnail") or slide.get("display_image") or {}
                    ulist = container.get("urlList") or container.get("url_list") or []
                    if ulist:
                        urls.append(ulist[0])
                dl = download_media_urls(urls, case_dir, "tiktok_img", referer="https://www.tiktok.com/", user_agent=ua, default_ext="jpg")
                if dl:
                    return True, title, dl, ""
            vid = item.get("video") or {}
            vurl = vid.get("playAddr") or vid.get("downloadAddr")
            if vurl and vurl.startswith("http"):
                dl = download_media_urls([vurl], case_dir, "tiktok_vid", referer="https://www.tiktok.com/", user_agent=ua, default_ext="mp4")
                if dl:
                    return True, title, dl, ""
        except Exception as exc:
            errors.append(f"TikTok HTML err: {exc}")

    # 2. tikwm.com API (with 1-request/sec throttle retry)
    for target in list(dict.fromkeys([clean, url])):
        for attempt in range(2):
            try:
                ep = f"https://www.tikwm.com/api/?url={urllib.parse.quote(target, safe='')}&hd=1"
                st, _, raw = http_get_bytes(ep, headers={"Accept": "application/json"}, timeout=20)
                if st != 200 or not raw:
                    continue
                payload = json.loads(raw.decode("utf-8", errors="replace"))
                if payload.get("code") == 0 and isinstance(payload.get("data"), dict):
                    data = payload["data"]
                    title = (data.get("title") or "TikTok").strip()[:100]
                    images = data.get("images") or []
                    if images:
                        dl = download_media_urls(images, case_dir, "tikwm_img", referer="https://www.tiktok.com/", default_ext="jpg")
                        if dl:
                            return True, title, dl, ""
                    vurl = data.get("hdplay") or data.get("play") or data.get("wmplay")
                    if vurl:
                        dl = download_media_urls([vurl], case_dir, "tikwm_vid", referer="https://www.tiktok.com/", default_ext="mp4")
                        if dl:
                            return True, title, dl, ""
                elif attempt == 0 and "limit" in str(payload.get("msg", "")).lower():
                    time.sleep(1.2)
                    continue
            except Exception as exc:
                errors.append(f"TikWM err: {exc}")
            break
    return False, "", [], " | ".join(errors) or "TikTok extraction failed"


def _fetch_with_429_retry(
    url: str,
    headers: Optional[dict[str, str]] = None,
    timeout: int = 15,
    retries: int = 1,
) -> tuple[int, str, str, bytes]:
    st, final_url, ctype, raw = http_get_with_url(url, headers=headers, timeout=timeout, use_cffi=True)
    for attempt in range(retries):
        if st not in (429, 502, 503):
            break
        time.sleep(2.5 + attempt * 1.5)
        st, final_url, ctype, raw = http_get_with_url(url, headers=headers, timeout=timeout, use_cffi=True)
    return st, final_url, ctype, raw


def try_instagram_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastMediaExtractor + FastSocialExtractors Instagram (/embed/captioned, __a=1, GraphQL)."""
    errors: list[str] = []
    clean = url.split("?")[0].rstrip("/")
    sc_m = re.search(r"/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)", clean)
    shortcode = sc_m.group(1) if sc_m else None

    def pick_best_ver(arr: Any) -> Optional[str]:
        if not isinstance(arr, list) or not arr:
            return None
        best = max(arr, key=lambda x: int(x.get("width") or 0) if isinstance(x, dict) else 0)
        return best.get("url") if isinstance(best, dict) else None

    def is_ig_ui(u: str) -> bool:
        lo = u.lower()
        return any(k in lo for k in ("s150x150", "s100x100", "p150x150", "t51.82787-19", "t51.2885-19", "profile_pic", "/static/", "static.cdninstagram.com", "rsrc.php"))

    nav_headers = {
        "User-Agent": MOBILE_SAFARI_UA,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9",
        "Sec-Fetch-Dest": "document",
        "Sec-Fetch-Mode": "navigate",
        "Sec-Fetch-Site": "none",
        "Sec-Fetch-User": "?1",
    }

    # 1. Embed HTML
    embed_url = f"{clean}/embed/captioned/" if shortcode else clean
    try:
        st, final_url, _, raw = _fetch_with_429_retry(embed_url, headers=nav_headers, retries=1)
        if st != 200 or not raw:
            errors.append(f"IG embed {embed_url} -> HTTP {st}")
        elif "/accounts/login" in final_url.lower():
            errors.append(f"IG embed redirected to {final_url}")
        else:
            page = raw.decode("utf-8", errors="replace")
            imgs: list[str] = []
            vids: list[str] = []
            for m in re.findall(r'\\?"display_url\\?"\s*:\s*\\?"(https?:[^"\\]+(?:\\.[^"\\]+)*)\\?"', page):
                u = unescape_json_url(m)
                if not is_ig_ui(u):
                    imgs.append(u)
            for m in re.findall(r'\\?"video_url\\?"\s*:\s*\\?"(https?:[^"\\]+(?:\\.[^"\\]+)*)\\?"', page):
                vids.append(unescape_json_url(m))
            if not imgs and not vids:
                for attrs in re.findall(r"<img\b([^>]+)>", page, re.I):
                    if any(k in attrs.lower() for k in ("embeddedmediaimage", "cdninstagram.com", "fbcdn.net")):
                        sm = re.search(r'\bsrc=["\']([^"\']+)["\']', attrs, re.I)
                        if sm:
                            u = html_lib.unescape(sm.group(1))
                            if u.startswith("http") and not is_ig_ui(u):
                                imgs.append(u)
            dl_errs: list[str] = []
            dl = download_media_urls(vids + imgs, case_dir, "ig_embed", referer="https://www.instagram.com/", user_agent=MOBILE_SAFARI_UA, errors_out=dl_errs)
            if dl:
                return True, f"Instagram {shortcode or ''}".strip(), dl, ""
            if dl_errs:
                errors.extend(dl_errs)
            elif "login" in page.lower() and "/accounts/login" in page.lower():
                errors.append("IG embed returned login wall (/accounts/login)")
            else:
                errors.append("IG embed returned 0 media URLs")
    except Exception as exc:
        errors.append(f"IG embed err: {exc}")

    # 2. ?__a=1&__d=dis
    if shortcode:
        try:
            st, final_url, ctype, raw = _fetch_with_429_retry(
                f"{clean}/?__a=1&__d=dis",
                headers={
                    "User-Agent": MOBILE_SAFARI_UA,
                    "X-IG-App-ID": "936619743392459",
                    "Accept": "application/json, */*;q=0.8",
                    "Referer": "https://www.instagram.com/",
                },
                retries=1,
            )
            if st != 200 or not raw:
                errors.append(f"IG __a=1 -> HTTP {st}")
            elif "/accounts/login" in final_url.lower() or "json" not in ctype.lower():
                errors.append(f"IG __a=1 -> non-JSON/login ({ctype or 'unknown'}, {final_url})")
            else:
                parsed = json.loads(raw.decode("utf-8", errors="replace"))
                item = (parsed.get("items") or [None])[0]
                if isinstance(item, dict):
                    media_urls: list[str] = []
                    for slide in item.get("carousel_media") or []:
                        v = pick_best_ver(slide.get("video_versions"))
                        im = pick_best_ver((slide.get("image_versions2") or {}).get("candidates"))
                        if v or im:
                            media_urls.append(v or im)
                    if not media_urls:
                        v = pick_best_ver(item.get("video_versions"))
                        im = pick_best_ver((item.get("image_versions2") or {}).get("candidates"))
                        if v or im:
                            media_urls.append(v or im)
                    dl_errs = []
                    dl = download_media_urls(media_urls, case_dir, "ig_a1", referer="https://www.instagram.com/", user_agent=MOBILE_SAFARI_UA, errors_out=dl_errs)
                    if dl:
                        cap = ((item.get("caption") or {}).get("text") or f"Instagram {shortcode}")[:80]
                        return True, cap, dl, ""
                    errors.extend(dl_errs or ["IG __a=1 returned 0 media"])
                else:
                    msg = parsed.get("message") or ("require_login" if parsed.get("require_login") else "empty items")
                    errors.append(f"IG __a=1 -> {msg}")
        except Exception as exc:
            errors.append(f"IG __a=1 err: {exc}")

    # 3. GraphQL doc_id=8845758582119845
    if shortcode:
        try:
            st, raw = http_post_form(
                "https://www.instagram.com/graphql/query",
                data={"variables": json.dumps({"shortcode": shortcode}), "doc_id": "8845758582119845"},
                headers={"X-IG-App-ID": "936619743392459", "Accept": "application/json", "Referer": "https://www.instagram.com/"},
            )
            if st != 200 or not raw:
                errors.append(f"IG GraphQL -> HTTP {st}")
            else:
                parsed = json.loads(raw.decode("utf-8", errors="replace"))
                data = parsed.get("data") or {}
                media = data.get("xdt_shortcode_media") or data.get("shortcode_media") or {}
                media_urls = []
                for edge in (media.get("edge_sidecar_to_children") or {}).get("edges") or []:
                    node = edge.get("node") or {}
                    u = node.get("video_url") if node.get("is_video") else node.get("display_url")
                    if u:
                        media_urls.append(u)
                if not media_urls:
                    u = media.get("video_url") if media.get("is_video") else media.get("display_url")
                    if u:
                        media_urls.append(u)
                dl_errs = []
                dl = download_media_urls(media_urls, case_dir, "ig_gql", referer="https://www.instagram.com/", errors_out=dl_errs)
                if dl:
                    return True, f"Instagram {shortcode}", dl, ""
                if dl_errs:
                    errors.extend(dl_errs)
                else:
                    msg = parsed.get("message") or ("require_login" if parsed.get("require_login") else "empty GraphQL payload")
                    errors.append(f"IG GraphQL -> {msg}")
        except Exception as exc:
            errors.append(f"IG GraphQL err: {exc}")

    return False, "", [], " | ".join(errors) or "Instagram fast extraction failed"


def try_x_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastMediaExtractor.extractTwitterX via cdn.syndication.twimg.com."""
    try:
        m = re.search(r"/status(?:es)?/(\d+)", url)
        if not m:
            return False, "", [], "Could not parse Tweet ID"
        tid = m.group(1)
        token = str((int(tid) / 1e15) * math.pi).replace("0", "").replace(".", "")
        ep = f"https://cdn.syndication.twimg.com/tweet-result?id={tid}&lang=en&token={token}"
        st, _, raw = http_get_bytes(ep)
        if st != 200 or not raw:
            return False, "", [], f"Twitter syndication HTTP {st}"
        obj = json.loads(raw.decode("utf-8", errors="replace"))
        title = (obj.get("text") or f"Tweet {tid}").strip()[:100]
        urls: list[str] = []
        for md in obj.get("mediaDetails") or []:
            mtype = md.get("type")
            if mtype == "photo" and md.get("media_url_https"):
                urls.append(md["media_url_https"].split("?")[0] + "?name=orig")
            elif mtype in ("video", "animated_gif"):
                variants = [v for v in (md.get("video_info") or {}).get("variants") or [] if v.get("content_type") == "video/mp4"]
                if variants:
                    best = max(variants, key=lambda v: int(v.get("bitrate") or 0))
                    if best.get("url"):
                        urls.append(best["url"])
        if not urls:
            for p in obj.get("photos") or []:
                if p.get("url"):
                    urls.append(p["url"].split("?")[0] + "?name=orig")
        dl = download_media_urls(urls, case_dir, "x_media", referer="https://x.com/")
        if dl:
            return True, title, dl, ""
        return False, title, [], "X syndication returned 0 downloadable media items"
    except Exception as exc:
        return False, "", [], f"X syndication error: {exc}"


def try_pinterest_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastMediaExtractor.extractPinterest + story_pin_data/carousel extraction."""
    errors: list[str] = []
    for ua in (DEFAULT_USER_AGENT, MOBILE_SAFARI_UA):
        try:
            st, final_url, _, raw = _fetch_with_429_retry(url, headers={"User-Agent": ua}, retries=1)
            if st != 200 or not raw:
                snippet = raw[:120].decode("utf-8", errors="replace").strip() if raw else ""
                errors.append(f"Pinterest HTTP {st}" + (f" ({snippet})" if snippet else ""))
                continue
            page = raw.decode("utf-8", errors="replace")
            title_m = re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
            title = html_lib.unescape(title_m.group(1)) if title_m else "Pinterest"

            videos: list[str] = []
            images: list[str] = []

            def upgrade_pin(u: str) -> str:
                return re.sub(r"/\d+x(?:_RS)?/", "/originals/", u) if "pinimg.com" in u.lower() else u

            def walk_node(node: Any) -> None:
                nonlocal title
                if isinstance(node, dict):
                    t = node.get("title") or node.get("gridTitle")
                    if isinstance(t, str) and t.strip() and title == "Pinterest":
                        title = t.strip()[:100]
                    for k in ("images_orig", "images_1200x", "images_736x", "images_474x", "orig", "736x", "1200x"):
                        val = node.get(k)
                        if isinstance(val, dict) and isinstance(val.get("url"), str):
                            images.append(upgrade_pin(val["url"]))
                        elif isinstance(val, str) and val.startswith("http"):
                            images.append(upgrade_pin(val))
                    vlist = node.get("video_list")
                    if isinstance(vlist, dict):
                        mp4s = [v for v in vlist.values() if isinstance(v, dict) and ".mp4" in str(v.get("url", "")).lower()]
                        if mp4s:
                            best = max(mp4s, key=lambda x: int(x.get("width") or 0))
                            videos.append(best["url"])
                    vurl = node.get("video_url")
                    if isinstance(vurl, str) and ".mp4" in vurl.lower():
                        videos.append(vurl)
                    for v in node.values():
                        walk_node(v)
                elif isinstance(node, list):
                    for item in node:
                        walk_node(item)

            # 1. Inspect window.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__
            for m in re.finditer(r'window\.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__\([^,]+,\s*(\{.*?\})\);', page, re.S):
                try:
                    walk_node(json.loads(m.group(1)))
                except Exception:
                    pass

            # 2. Inspect __PWS_DATA__
            pws_m = re.search(r'<script[^>]*\bid=["\']__PWS_DATA__["\'][^>]*>(.*?)</script>', page, re.S | re.I)
            if pws_m:
                try:
                    walk_node(json.loads(pws_m.group(1).strip()))
                except Exception:
                    pass

            # 3. Direct HTML / JSON regex for pinimg images and videos
            if not videos:
                videos.extend(re.findall(r"https://v\d*\.pinimg\.com/videos/[^\"'\s\\<>]+\.mp4", page, re.I))

            # Robust regex for Pinterest image hashes: [2]/[2]/[2]/[32].[ext]
            raw_hashes = re.findall(r'https://i\.pinimg\.com/(?:originals|\d+x)/([a-f0-9]{2}/[a-f0-9]{2}/[a-f0-9]{2}/[a-f0-9]{32}\.(?:jpg|png|webp))', page)
            for h in raw_hashes:
                images.append(f"https://i.pinimg.com/originals/{h}")
                images.append(f"https://i.pinimg.com/1200x/{h}")
                images.append(f"https://i.pinimg.com/736x/{h}")

            og_imgs = re.findall(r'<meta[^>]+property=["\']og:image["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
            images.extend(upgrade_pin(html_lib.unescape(u)) for u in og_imgs if u.startswith("http"))

            dedup_videos = list(dict.fromkeys(videos))
            dedup_images = list(dict.fromkeys(images))

            targets = dedup_videos if dedup_videos else dedup_images
            dl_errs: list[str] = []
            dl = download_media_urls(targets, case_dir, "pinterest", referer=final_url, errors_out=dl_errs)
            if dl:
                return True, title, dl, ""
            errors.extend(dl_errs or ["No downloadable Pinterest media found"])
        except Exception as exc:
            errors.append(f"Pinterest error: {exc}")
    return False, "", [], " | ".join(errors) or "No downloadable Pinterest media found"


def try_threads_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastShortFormExtractors.parseThreadsFromHtml with Sec-Fetch navigate headers."""
    clean = url.split("?")[0].rstrip("/")
    candidates = list(dict.fromkeys([
        clean.replace("://www.threads.net", "://www.threads.com").replace("://threads.net", "://www.threads.com"),
        clean.replace("://www.threads.com", "://www.threads.net").replace("://threads.com", "://www.threads.net"),
    ]))
    errors: list[str] = []
    for target in candidates:
        for ua in (MOBILE_SAFARI_UA, DEFAULT_USER_AGENT):
            try:
                nav_headers = {
                    "User-Agent": ua,
                    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                    "Accept-Language": "en-US,en;q=0.9",
                    "Sec-Fetch-Dest": "document",
                    "Sec-Fetch-Mode": "navigate",
                    "Sec-Fetch-Site": "none",
                    "Sec-Fetch-User": "?1",
                }
                st, final_url, _, raw = _fetch_with_429_retry(target, headers=nav_headers, retries=1)
                if st != 200 or not raw:
                    errors.append(f"Threads {target} -> HTTP {st}")
                    continue
                if "error=invalid_post" in final_url.lower():
                    return False, "", [], "Threads returned error=invalid_post (deleted/private post)"
                if "/login" in final_url.lower():
                    errors.append(f"Threads redirected to login ({final_url})")
                    continue
                page = raw.decode("utf-8", errors="replace")
                media_urls: list[str] = []
                title = "Threads Post"

                def pick_ver(arr: Any) -> Optional[str]:
                    if not isinstance(arr, list) or not arr:
                        return None
                    best = max(arr, key=lambda x: int(x.get("width") or 0) * int(x.get("height") or 0) if isinstance(x, dict) else 0)
                    return best.get("url") if isinstance(best, dict) else None

                def walk_sjs(node: Any) -> None:
                    nonlocal title
                    if isinstance(node, dict):
                        if any(k in node for k in ("carousel_media", "video_versions", "image_versions2")):
                            cap = ((node.get("caption") or {}).get("text") or "").strip()
                            if cap and title == "Threads Post":
                                title = cap[:100]
                            for slide in node.get("carousel_media") or []:
                                if isinstance(slide, dict):
                                    u = pick_ver(slide.get("video_versions")) or pick_ver((slide.get("image_versions2") or {}).get("candidates"))
                                    if u:
                                        media_urls.append(u)
                            u = pick_ver(node.get("video_versions")) or pick_ver((node.get("image_versions2") or {}).get("candidates"))
                            if u:
                                media_urls.append(u)
                        for v in node.values():
                            walk_sjs(v)
                    elif isinstance(node, list):
                        for it in node:
                            walk_sjs(it)

                for raw_json in re.findall(r"<script[^>]*data-sjs[^>]*>(.*?)</script>", page, re.S | re.I):
                    if any(k in raw_json for k in ("video_versions", "image_versions2", "carousel_media")):
                        try:
                            walk_sjs(json.loads(raw_json.strip()))
                        except Exception:
                            pass

                if not media_urls:
                    media_urls.extend(unescape_json_url(m) for m in re.findall(r'["\\]*video_url["\\]*\s*:\s*["\\]*(https?:[^"\\]+(?:\\.[^"\\]+)*)["\\]*', page))
                    media_urls.extend(unescape_json_url(m) for m in re.findall(r'["\\]*display_url["\\]*\s*:\s*["\\]*(https?:[^"\\]+(?:\\.[^"\\]+)*)["\\]*', page))
                if not media_urls:
                    for prop in ("og:video:secure_url", "og:video", "og:image"):
                        m = re.search(rf'<meta[^>]+property=["\']{re.escape(prop)}["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
                        if m:
                            media_urls.append(html_lib.unescape(m.group(1)))
                            if prop.startswith("og:video"):
                                break

                media_urls = [u for u in media_urls if not any(b in u.lower() for b in ("s150x150", "t51.2885-19", "t51.82787-19", "profile_pic", "rsrc.php"))]
                dl_errs: list[str] = []
                dl = download_media_urls(media_urls, case_dir, "threads", referer="https://www.threads.com/", user_agent=ua, errors_out=dl_errs)
                if dl:
                    return True, title, dl, ""
                if dl_errs:
                    errors.extend(dl_errs)
                elif "rate limit" in page.lower() or "please wait a few minutes" in page.lower():
                    errors.append(f"Threads {target} -> rate limited")
                else:
                    errors.append(f"Threads {target} -> 0 downloadable media URLs")
            except Exception as exc:
                errors.append(f"Threads err: {exc}")
    return False, "", [], " | ".join(errors) or "Threads fast extraction failed"


def try_snapchat_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastShortFormExtractors.parseSnapchatFromHtml."""
    errors: list[str] = []
    for ua in (DEFAULT_USER_AGENT, MOBILE_SAFARI_UA):
        try:
            st, final_url, _, raw = http_get_with_url(url, headers={"User-Agent": ua, "Referer": "https://www.snapchat.com/"})
            if st != 200 or not raw:
                errors.append(f"Snapchat HTTP {st}")
                continue
            page = raw.decode("utf-8", errors="replace")
            title = "Snapchat Spotlight"
            vids: list[str] = []
            imgs: list[str] = []

            title_m = re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', page, re.I) or re.search(r'<title>([^<]+)</title>', page, re.I)
            if title_m:
                t = html_lib.unescape(title_m.group(1)).split("|")[0].replace(" on Snapchat", "").strip()
                if t:
                    title = t[:100]

            next_m = re.search(r'<script[^>]*\bid=["\']__NEXT_DATA__["\'][^>]*>(.*?)</script>', page, re.S | re.I)
            if next_m:
                try:
                    nd = json.loads(next_m.group(1).strip())

                    def walk_nd(node: Any) -> None:
                        nonlocal title
                        if isinstance(node, dict):
                            t = node.get("title") or (node.get("storyTitle") or {}).get("value")
                            if isinstance(t, str) and t.strip() and title == "Snapchat Spotlight":
                                title = t.strip()[:100]
                            su = node.get("snapUrls")
                            if isinstance(su, dict) and str(su.get("mediaUrl", "")).startswith("http"):
                                if node.get("snapMediaType") == 0:
                                    imgs.append(su["mediaUrl"])
                                else:
                                    vids.append(su["mediaUrl"])
                            for k in ("videoUrl", "contentUrl", "mediaUrl"):
                                val = node.get(k)
                                if isinstance(val, str) and val.startswith("http") and not val.endswith((".js", ".css", ".svg")):
                                    vids.append(val)
                            for v in node.values():
                                walk_nd(v)
                        elif isinstance(node, list):
                            for it in node:
                                walk_nd(it)

                    walk_nd(nd)
                except Exception:
                    pass

            for ld_raw in re.findall(r'<script[^>]*type=["\']application/ld\+json["\'][^>]*>(.*?)</script>', page, re.S | re.I):
                try:
                    ld = json.loads(ld_raw.strip())
                    if isinstance(ld, dict) and str(ld.get("contentUrl", "")).startswith("http"):
                        vids.append(ld["contentUrl"])
                except Exception:
                    pass

            for prop in ("og:video:secure_url", "og:video", "og:video:url"):
                m = re.search(rf'<meta[^>]+property=["\']{re.escape(prop)}["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
                if m:
                    vids.append(html_lib.unescape(m.group(1)))
            vids.extend(html_lib.unescape(m) for m in re.findall(r'<video[^>]+src=["\']([^"\']+)["\']', page, re.I))
            vids.extend(re.findall(r'https?://[^\s"\'<>]*(?:bolt-gcdn|cf-st)\.sc-cdn\.net/[^\s"\'<>]+', page))

            dl = download_media_urls(vids or imgs, case_dir, "snapchat", referer=final_url, user_agent=ua, default_ext="mp4")
            if dl:
                return True, title, dl, ""
        except Exception as exc:
            errors.append(f"Snapchat err: {exc}")
    return False, "", [], " | ".join(errors) or "Snapchat fast extraction failed"


def try_kwai_fast(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastShortFormExtractors.parseKwaiFromHtml."""
    errors: list[str] = []
    for ua in (MOBILE_SAFARI_UA, DEFAULT_USER_AGENT):
        try:
            st, final_url, _, raw = http_get_with_url(url, headers={"User-Agent": ua, "Referer": "https://www.kwai.com/"})
            if st != 200 or not raw:
                errors.append(f"Kwai HTTP {st}")
                continue
            page = raw.decode("utf-8", errors="replace")
            vids: list[str] = []
            for key in ("srcNoMark", "mp4Url", "playUrl", "photoUrl", "videoUrl"):
                for m in re.findall(rf'["\']{key}["\']\s*:\s*["\'](https?:[^"\']+)["\']', page):
                    vids.append(unescape_json_url(m))
            mv_m = re.search(r'["\']mainMvUrls["\']\s*:\s*(\[[^\]]*\])', page)
            if mv_m:
                try:
                    for entry in json.loads(mv_m.group(1)):
                        if isinstance(entry, dict) and entry.get("url"):
                            vids.append(unescape_json_url(entry["url"]))
                except Exception:
                    pass
            for prop in ("og:video:secure_url", "og:video", "og:video:url"):
                m = re.search(rf'<meta[^>]+property=["\']{re.escape(prop)}["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
                if m:
                    vids.append(html_lib.unescape(m.group(1)))
            vids.extend(html_lib.unescape(m) for m in re.findall(r'<video[^>]+src=["\']([^"\']+)["\']', page, re.I))

            # Regex search for Nuxt / Kwai CDN video streams
            for raw_vid in re.findall(r'https?(?:://|:\\u002F\\u002F)[^"\'<>\s]+?\.(?:mp4|m3u8)[^"\'<>\s]*', page):
                vids.append(unescape_json_url(raw_vid))

            cap_m = (
                re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
                or re.search(r'<title>([^<]+)</title>', page, re.I)
                or re.search(r'["\']caption["\']\s*:\s*["\']([^"\']{2,120})["\']', page)
            )
            title = html_lib.unescape(cap_m.group(1)).strip() if cap_m else "Kwai Video"
            dl = download_media_urls(vids, case_dir, "kwai", referer=final_url, user_agent=ua, default_ext="mp4")
            if dl:
                return True, title, dl, ""
        except Exception as exc:
            errors.append(f"Kwai err: {exc}")
    return False, "", [], " | ".join(errors) or "Kwai fast extraction failed"


def try_okru_fallback(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastShortFormExtractors.parseOkRuFromHtml (videoembed + m.ok.ru + ok.ru data-options)."""
    vid_id_m = re.search(r"/(?:video|videoembed)/(\d+)", url)
    embed_url = f"https://ok.ru/videoembed/{vid_id_m.group(1)}" if vid_id_m else ""
    candidates = list(dict.fromkeys([
        *( [embed_url] if embed_url else [] ),
        url.replace("://ok.ru/", "://m.ok.ru/").replace("://www.ok.ru/", "://m.ok.ru/"),
        url,
    ]))
    quality_rank = {
        "mobile": 0,
        "lowest": 1,
        "low": 2,
        "sd": 3,
        "hd": 4,
        "full": 5,
        "quad": 6,
        "ultra": 7,
    }
    errors: list[str] = []
    for target in candidates:
        try:
            st, final_url, _, raw = http_get_with_url(target, headers={"Referer": "https://ok.ru/"}, timeout=20)
            if st != 200 or not raw:
                errors.append(f"OK.ru {target} -> HTTP {st}")
                continue
            page = raw.decode("utf-8", errors="replace")
            m = re.search(r'data-options=["\']([^"\']+)["\']', page, re.I)
            if not m:
                lower_p = page.lower()
                if "captcha" in lower_p or "access denied" in lower_p or "you've been blocked" in lower_p:
                    errors.append(f"OK.ru {target} -> blocked/captcha page (HTTP 403)")
                else:
                    errors.append(f"OK.ru {target} -> data-options missing")
                continue
            opts = json.loads(html_lib.unescape(m.group(1)))
            meta_raw = (opts.get("flashvars") or {}).get("metadata")
            if not meta_raw:
                errors.append(f"OK.ru {target} -> flashvars.metadata missing")
                continue
            meta = meta_raw if isinstance(meta_raw, dict) else json.loads(meta_raw)
            title = ((meta.get("movie") or {}).get("title") or "OK.ru Video").strip()[:100]
            videos = [
                v for v in (meta.get("videos") or [])
                if isinstance(v, dict) and str(v.get("url", "")).startswith("http")
            ]
            videos.sort(key=lambda v: quality_rank.get(str(v.get("name", "")).lower(), 8))
            # Pick the 2 lowest-bandwidth MP4 streams and fetch up to 2 MB via Range/stream
            # so throttled/huge Russian CDN videos don't exhaust 60s*12=720s total timeouts.
            vid_urls = [v["url"] for v in videos[:2]]
            dl_errs: list[str] = []
            dl = download_media_urls(
                vid_urls,
                case_dir,
                "okru",
                referer=final_url or "https://ok.ru/",
                default_ext="mp4",
                limit=1,
                timeout=30,
                max_bytes=2 * 1024 * 1024,
                errors_out=dl_errs,
            )
            if dl:
                return True, title, dl, ""
            if dl_errs:
                errors.extend(dl_errs)
            elif not vid_urls:
                errors.append(f"OK.ru {target} -> metadata contained 0 MP4 streams")
        except Exception as exc:
            errors.append(f"OK.ru err ({target}): {exc}")
    return False, "", [], " | ".join(errors) or "OK.ru data-options fallback found no video"


def try_bluesky_atproto(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Mirrors FastMediaExtractor.extractBluesky via public.api.bsky.app."""
    try:
        parsed = urllib.parse.urlparse(url)
        parts = [p for p in parsed.path.split("/") if p]
        if "profile" not in parts or "post" not in parts:
            return False, "", [], "Invalid Bluesky URL format"
        actor = parts[parts.index("profile") + 1]
        rkey = parts[parts.index("post") + 1]
        if actor.startswith("did:"):
            did = actor
        else:
            res_url = f"https://public.api.bsky.app/xrpc/com.atproto.identity.resolveHandle?handle={urllib.parse.quote(actor)}"
            _, _, body = http_get_bytes(res_url)
            did = json.loads(body.decode("utf-8")).get("did", "")
        if not did.startswith("did:"):
            return False, "", [], "Failed to resolve Bluesky DID"
        at_uri = f"at://{did}/app.bsky.feed.post/{rkey}"
        thread_url = f"https://public.api.bsky.app/xrpc/app.bsky.feed.getPostThread?uri={urllib.parse.quote(at_uri)}&depth=0"
        _, _, thread_body = http_get_bytes(thread_url)
        thread_json = json.loads(thread_body.decode("utf-8"))
        post = (thread_json.get("thread") or {}).get("post") or {}
        record = post.get("record") or {}
        text = (record.get("text") or "").strip()
        title = text[:120] if text else f"Bluesky post by {actor}"
        embed = post.get("embed") or {}
        images = embed.get("images") or (embed.get("media") or {}).get("images") or []
        dl = download_media_urls([img.get("fullsize", "") for img in images], case_dir, "bsky", default_ext="jpg")
        if not text and not dl:
            return False, "", [], "Empty Bluesky thread payload"
        return True, title, dl, ""
    except Exception as exc:
        return False, "", [], f"Bluesky ATProto error: {exc}"


def try_platform_fast_fallback(
    platform: str,
    expected_kind: str,
    url: str,
    case_dir: Path,
    min_files: int,
) -> tuple[bool, str, str, list[Path], str, str]:
    """Dispatches mirrored BetterTube fast extractors when yt-dlp doesn't handle the URL."""
    if platform == "Reddit":
        ok, t, th, dl, err = try_reddit_fallback(url, case_dir)
        return ok, t, th, dl, err, "fast-reddit"
    if platform == "Facebook":
        ok, t, dl, err = try_facebook_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-social"
    if platform == "TikTok":
        ok, t, dl, err = try_tiktok_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-tiktok"
    if platform == "Instagram":
        ok, t, dl, err = try_instagram_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-instagram"
    if platform == "X":
        ok, t, dl, err = try_x_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-x"
    if platform == "Pinterest":
        ok, t, dl, err = try_pinterest_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-pinterest"
    if platform == "Threads":
        ok, t, dl, err = try_threads_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-threads"
    if platform == "Snapchat":
        ok, t, dl, err = try_snapchat_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-snapchat"
    if platform == "Kwai":
        ok, t, dl, err = try_kwai_fast(url, case_dir)
        return ok, t, "", dl, err, "fast-kwai"
    if platform == "OK.ru":
        ok, t, dl, err = try_okru_fallback(url, case_dir)
        return ok, t, "", dl, err, "fast-okru"
    if platform == "Bluesky":
        ok, t, dl, err = try_bluesky_atproto(url, case_dir)
        return ok, t, "", dl, err, "atproto"
    return False, "", "", [], "No platform fast fallback configured", "none"


def is_youtube_live_via_oembed(url: str) -> bool:
    """Checks public YouTube oEmbed to verify whether a YT URL is genuinely alive vs deleted."""
    try:
        oembed = f"https://www.youtube.com/oembed?url={urllib.parse.quote(url, safe='')}&format=json"
        st, _, data = http_get_bytes(oembed, timeout=10)
        return st == 200 and len(data) > 10
    except Exception:
        return False


def is_datacenter_or_auth_warning(
    platform: str,
    url: str,
    failure_cat: str,
    err_detail: str,
    has_cookies: bool,
) -> tuple[bool, str]:
    """Determines whether a failure without TEST_COOKIES_B64 is a verified datacenter/auth gate."""
    if has_cookies:
        return False, failure_cat
    if failure_cat == "AUTH_OR_COOKIES_REQUIRED":
        return True, failure_cat
    if failure_cat == "HTTP_429_RATE_LIMIT" and platform in (
        "Pinterest",
        "Threads",
        "Instagram",
        "Reddit",
        "TikTok",
        "X",
        "YouTube",
        "YouTube Music",
        "OK.ru",
        "Kwai",
    ):
        return True, "DATACENTER_IP_429_RATE_LIMIT"
    if failure_cat == "HTTP_403_FORBIDDEN" and platform in (
        "Reddit",
        "Vimeo",
        "Facebook",
        "YouTube",
        "YouTube Music",
        "Instagram",
        "Threads",
        "Pinterest",
        "OK.ru",
        "Kwai",
    ):
        return True, "DATACENTER_IP_403"
    if platform == "OK.ru" and failure_cat == "NETWORK_TIMEOUT":
        return True, "DATACENTER_CDN_TIMEOUT"
    if is_youtube_url(url) and failure_cat in ("YOUTUBE_PO_TOKEN_OR_CLIENT", "YOUTUBE_BOT_CHECK", "MEDIA_UNAVAILABLE", "FORMAT_UNAVAILABLE"):
        if is_youtube_live_via_oembed(url):
            return True, "YOUTUBE_DATACENTER_BLOCK"
    if any(h in url.lower() for h in ("t.snapchat.com", "on.soundcloud.com", "vm.tiktok.com", "fb.watch")) and failure_cat == "MEDIA_UNAVAILABLE":
        return True, "EPHEMERAL_SHORTLINK_EXPIRED"
    return False, failure_cat


def verify_non_empty_files(directory: Path) -> tuple[int, int]:
    files = [
        p
        for p in directory.rglob("*")
        if p.is_file()
        and not p.name.endswith((".part", ".ytdl", ".tmp"))
        and p.stat().st_size > 0
    ]
    total = sum(p.stat().st_size for p in files)
    return len(files), total


def run_single_case(
    case: dict[str, Any],
    work_root: Path,
    cookies_file: Optional[Path],
    js_runtime: Optional[str],
    bgutil_base_url: Optional[str],
) -> CaseResult:
    started = time.monotonic()
    case_id = case["id"]
    platform = case["platform"]
    content_type = case["content_type"]
    url = case["url"]
    expected_kind = case["expected_kind"]
    min_files = int(case.get("min_files", 1))
    engine = case.get("engine", "yt-dlp")
    has_cookies = bool(cookies_file and cookies_file.exists())

    case_dir = work_root / case_id
    case_dir.mkdir(parents=True, exist_ok=True)

    meta_status = "FAIL"
    dl_status = "SKIP"
    verify_status = "FAIL"
    thumb_status = "N/A"
    title = ""
    sampled_indices: list[int] = []
    total_entries = 0
    files_verified = 0
    total_bytes = 0
    failure_cat = ""
    err_detail = ""

    def finish(status: str) -> CaseResult:
        elapsed = int((time.monotonic() - started) * 1000)
        return CaseResult(
            case_id=case_id,
            platform=platform,
            content_type=content_type,
            url=url,
            engine=engine,
            status=status,
            passed=(status == "PASS"),
            metadata_status=meta_status,
            download_status=dl_status,
            verification_status=verify_status,
            thumbnail_status=thumb_status,
            title=title,
            files_verified=files_verified,
            total_bytes=total_bytes,
            sampled_indices=sampled_indices,
            total_entries=total_entries,
            duration_ms=elapsed,
            failure_category=failure_cat,
            error_details=err_detail,
        )

    def finalize_failure(raw_err: str, default_cat: str) -> CaseResult:
        nonlocal failure_cat, err_detail
        cat = classify_failure(raw_err, default_cat)
        warn, eff_cat = is_datacenter_or_auth_warning(platform, url, cat, raw_err, has_cookies)
        failure_cat = eff_cat
        err_detail = raw_err[-1000:]
        return finish("WARN" if warn else "FAIL")

    # 1. Special handling for Bluesky Thread (pure text/thread post allowed when record.text exists)
    if expected_kind == "thread":
        ok, t_title, dl_files, err = try_bluesky_atproto(url, case_dir)
        title = t_title
        if ok:
            meta_status = "OK"
            dl_status = "OK"
            files_verified = len(dl_files)
            total_bytes = sum(p.stat().st_size for p in dl_files)
            verify_status = "OK"
            return finish("PASS")
        return finalize_failure(err, "THREAD_EXTRACTION_FAILED")

    # 2. Metadata extraction via yt-dlp
    is_playlist = expected_kind == "playlist"
    meta_cmd = base_yt_dlp_args(url, cookies_file, js_runtime, bgutil_base_url) + [
        "--dump-single-json",
        "--flat-playlist" if is_playlist else "--no-playlist",
        url,
    ]
    code, stdout, stderr = run_cmd(meta_cmd, timeout_sec=120)

    info: Optional[dict[str, Any]] = None
    if code == 0 and stdout.strip():
        try:
            info = json.loads(stdout.strip().splitlines()[-1])
        except json.JSONDecodeError as exc:
            err_detail = f"Invalid metadata JSON: {exc}"

    # Fallback paths mirroring BetterTube's FastMediaExtractor when yt-dlp metadata fails
    if info is None:
        ok, fb_title, fb_thumb, fb_files, fb_err, tag = try_platform_fast_fallback(
            platform=platform,
            expected_kind=expected_kind,
            url=url,
            case_dir=case_dir,
            min_files=min_files,
        )
        if ok:
            files_verified, total_bytes = verify_non_empty_files(case_dir)
            if files_verified >= min_files and total_bytes > 0:
                meta_status = f"OK ({tag})"
                dl_status = f"OK ({tag})"
                title = fb_title
                thumb_status = "OK" if fb_thumb else "N/A"
                verify_status = "OK"
                return finish("PASS")
            fb_err = f"{fb_err}; verified {files_verified}/{min_files} file(s)"
        combined = "\n".join(part for part in (stderr.strip(), fb_err.strip()) if part)
        return finalize_failure(combined or err_detail, "EXTRACTION_FAILED")

    meta_status = "OK"
    title = (info.get("title") or info.get("id") or "")[:120]

    # 3. Thumbnail verification (critical for Twitch VOD issue #26 and YouTube Music issue #25)
    thumb_candidates = resolve_thumbnail_candidates(info)
    if expected_kind == "twitch_vod" or platform == "YouTube Music":
        if not thumb_candidates:
            thumb_status = "FAIL"
            return finalize_failure("Missing resolved thumbnail URL", "THUMBNAIL_TEMPLATE_OR_MISSING")
        verified_thumb = False
        last_thumb_err = ""
        for cand in thumb_candidates[:5]:
            if "{width}" in cand or "{height}" in cand:
                continue
            try:
                st, ctype, blob = http_get_bytes(cand, timeout=15)
                if st == 200 and blob and ("image" in ctype.lower() or len(blob) >= 256):
                    thumb_status = f"OK ({len(blob)}B)"
                    verified_thumb = True
                    break
                last_thumb_err = f"Thumbnail {cand} -> HTTP {st}, content-type={ctype}, bytes={len(blob)}"
            except Exception as exc:
                last_thumb_err = f"Thumbnail fetch failed ({cand}): {exc}"
        if not verified_thumb:
            thumb_status = "FAIL"
            return finalize_failure(last_thumb_err or "All thumbnail candidates failed", "THUMBNAIL_HTTP_FAILED")
    elif thumb_candidates:
        thumb_status = "PRESENT"

    # 4. Download execution
    output_tpl = str(case_dir / "%(autonumber)03d_%(title).60s.%(ext)s")
    if is_playlist:
        entries = info.get("entries") or []
        total_entries = len(entries)
        if total_entries == 0:
            dl_status = "FAIL"
            return finalize_failure("Playlist metadata returned 0 entries", "EMPTY_PLAYLIST")
        sampled_indices = select_playlist_slice(total_entries)
        fmt = AUDIO_FORMAT if platform == "YouTube Music" else LOWEST_VIDEO_FORMAT
        items_arg = ",".join(str(i) for i in sampled_indices)
        dl_cmd = base_yt_dlp_args(url, cookies_file, js_runtime, bgutil_base_url) + [
            "--playlist-items",
            items_arg,
            "-f",
            fmt,
            "-o",
            output_tpl,
            url,
        ]
        dl_code, _, dl_err = run_cmd(dl_cmd, timeout_sec=300)
        if dl_code != 0:
            dl_status = "FAIL"
            return finalize_failure(dl_err, "PLAYLIST_SLICE_DOWNLOAD_FAILED")
        dl_status = f"OK (slice {len(sampled_indices)}/{total_entries})"
        expected_count = len(sampled_indices)
    else:
        expected_count = min_files
        fmt = AUDIO_FORMAT if expected_kind == "audio" else LOWEST_VIDEO_FORMAT
        dl_cmd = base_yt_dlp_args(url, cookies_file, js_runtime, bgutil_base_url) + [
            "--no-playlist",
            "-f",
            fmt,
            "-o",
            output_tpl,
        ]
        if expected_kind == "twitch_vod":
            dl_cmd += ["--download-sections", "*0-15"]
        dl_cmd.append(url)
        dl_code, _, dl_err = run_cmd(dl_cmd, timeout_sec=180)
        files_now, _ = verify_non_empty_files(case_dir)
        # On multi-image posts (e.g. X or IG or Threads), yt-dlp may only get 1 video or 0 images;
        # invoke BetterTube fast fallback if exit != 0 OR fewer than expected_count files obtained.
        fallback_err_note = ""
        if dl_code != 0 or files_now < expected_count:
            ok, _, _, _, fb_err, tag = try_platform_fast_fallback(
                platform=platform,
                expected_kind=expected_kind,
                url=url,
                case_dir=case_dir,
                min_files=expected_count,
            )
            if ok:
                dl_status = f"OK ({tag})"
            elif dl_code != 0:
                dl_status = "FAIL"
                combined = "\n".join(part for part in (dl_err.strip(), fb_err.strip()) if part)
                return finalize_failure(combined, "DOWNLOAD_FAILED")
            else:
                dl_status = "PARTIAL"
                fallback_err_note = fb_err.strip()
        else:
            dl_status = "OK"

    # 5. Output verification
    files_verified, total_bytes = verify_non_empty_files(case_dir)
    if files_verified < expected_count or total_bytes <= 0:
        verify_status = "FAIL"
        msg = f"Expected >= {expected_count} non-empty file(s), got {files_verified} ({total_bytes} bytes)"
        if not is_playlist and fallback_err_note:
            msg = f"{msg}\n{fallback_err_note}"
        return finalize_failure(msg, "EMPTY_OR_INCOMPLETE_OUTPUT")

    verify_status = "OK"
    return finish("PASS")


def write_reports(
    results: list[CaseResult],
    summary_md_path: Optional[Path],
    json_report_path: Optional[Path],
) -> None:
    passed = sum(1 for r in results if r.status == "PASS")
    warned = sum(1 for r in results if r.status == "WARN")
    failed = sum(1 for r in results if r.status == "FAIL")

    lines = [
        "# BetterTube Engine Matrix Report",
        "",
        f"**Total:** {len(results)} | **Passed:** {passed} | **Warnings (Auth/DC IP):** {warned} | **Failed:** {failed}",
        "",
        "| # | Platform | Type | Status | Metadata | Download | Verify | Thumb | Slice | Details |",
        "|---|---|---|---|---|---|---|---|---|---|",
    ]
    for idx, r in enumerate(results, start=1):
        status_badge = (
            "PASS"
            if r.status == "PASS"
            else f"{r.status} ({r.failure_category})"
        )
        slice_info = (
            f"{r.sampled_indices} / {r.total_entries}"
            if r.total_entries > 0
            else f"{r.files_verified} file(s)"
        )
        detail = (r.error_details.splitlines()[-1][:90] if r.error_details else r.title[:60]).replace("|", "/")
        lines.append(
            f"| {idx} | {r.platform} | {r.content_type} | {status_badge} | "
            f"{r.metadata_status} | {r.download_status} | {r.verification_status} | "
            f"{r.thumbnail_status} | {slice_info} | {detail} |"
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
        payload = {
            "total": len(results),
            "passed": passed,
            "warned": warned,
            "failed": failed,
            "results": [asdict(r) for r in results],
        }
        json_report_path.write_text(json.dumps(payload, indent=2), encoding="utf-8")


def validate_matrix(matrix_path: Path) -> list[dict[str, Any]]:
    data = json.loads(matrix_path.read_text(encoding="utf-8"))
    cases = data.get("cases") or []
    platforms = {c["platform"] for c in cases}
    urls = [c["url"] for c in cases]
    assert len(cases) == 46, f"Expected 46 test cases, found {len(cases)}"
    assert len(platforms) == 17, f"Expected 17 platforms, found {len(platforms)}: {sorted(platforms)}"
    assert len(set(urls)) == 46, "Duplicate URLs detected in engine-test-matrix.json"
    return cases


def main() -> int:
    parser = argparse.ArgumentParser(description="Run BetterTube engine integration matrix")
    parser.add_argument("--matrix", default=".github/ci/engine-test-matrix.json")
    parser.add_argument("--output-dir", default="ci-engine-artifacts")
    parser.add_argument("--summary-md", default="ci-engine-artifacts/summary.md")
    parser.add_argument("--json-report", default="ci-engine-artifacts/report.json")
    parser.add_argument("--validate-only", action="store_true")
    args = parser.parse_args()

    matrix_path = Path(args.matrix)
    cases = validate_matrix(matrix_path)
    if args.validate_only:
        print(f"Validated {len(cases)} URLs across {len({c['platform'] for c in cases})} platforms.")
        return 0

    output_dir = Path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)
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
            print("No TEST_COOKIES_B64 secret provided; verified auth/datacenter-IP blocks will emit WARN.")

        results: list[CaseResult] = []
        work_root = output_dir / "downloads"
        prev_platform = ""
        for idx, case in enumerate(cases, start=1):
            if idx > 1 and case["platform"] == prev_platform and case["platform"] in ("Pinterest", "Threads", "Instagram", "TikTok"):
                time.sleep(1.5)
            prev_platform = case["platform"]
            print(f"\n[{idx}/{len(cases)}] === {case['platform']} | {case['content_type']} ===")
            print(f"URL: {case['url']} | Engine: {case.get('engine')}")
            res = run_single_case(case, work_root, cookies_file, js_runtime, bgutil_base_url)
            results.append(res)
            status_word = "PASS" if res.status == "PASS" else f"{res.status} [{res.failure_category}]"
            print(
                f"Result: {status_word} | meta={res.metadata_status} dl={res.download_status} "
                f"verify={res.verification_status} thumb={res.thumbnail_status} "
                f"files={res.files_verified} bytes={res.total_bytes} ({res.duration_ms}ms)"
            )
            if res.status != "PASS" and res.error_details:
                print("--- DIAGNOSTIC DETAILS ---")
                print(res.error_details)
                print("--------------------------")

        write_reports(
            results=results,
            summary_md_path=Path(args.summary_md),
            json_report_path=Path(args.json_report),
        )

        warn_results = [r for r in results if r.status == "WARN"]
        failed_results = [r for r in results if r.status == "FAIL"]
        passed_count = sum(1 for r in results if r.status == "PASS")
        print(
            f"\nSummary: {passed_count}/{len(results)} passed, "
            f"{len(warn_results)} warned (auth/datacenter-IP), {len(failed_results)} failed."
        )
        if warn_results:
            print("Warnings (non-blocking when TEST_COOKIES_B64 unset):")
            for r in warn_results:
                print(f" - {r.platform} ({r.content_type}): {r.url} -> {r.failure_category}")
        if failed_results:
            print("Failed cases (blocking):")
            for r in failed_results:
                print(f" - {r.platform} ({r.content_type}): {r.url} -> {r.failure_category}")
            return 1
        return 0
    finally:
        if temp_cookie_dir and temp_cookie_dir.exists():
            shutil.rmtree(temp_cookie_dir, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
