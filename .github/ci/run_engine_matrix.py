#!/usr/bin/env python3
"""BetterTube Engine Integration Matrix Runner.

Mirrors DownloadUtil and FastMediaExtractor runtime flags to exercise every URL in
`.github/ci/engine-test-matrix.json`, emits structured per-case logs and a Markdown summary,
and exits non-zero if any case fails.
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
import urllib.parse
import urllib.request
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any, Optional

DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/132.0.0.0 Safari/537.36"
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


def resolve_best_thumbnail(info: dict[str, Any]) -> str:
    direct = normalize_thumbnail_url(info.get("thumbnail"))
    if direct:
        return direct
    thumbs = info.get("thumbnails") or []
    best = None
    best_area = -1.0
    for thumb in thumbs:
        if not isinstance(thumb, dict) or not thumb.get("url"):
            continue
        w = float(thumb.get("width") or 0.0)
        h = float(thumb.get("height") or 0.0)
        area = w * h if (w > 0 and h > 0) else (w + h)
        if area >= best_area:
            best_area = area
            best = thumb["url"]
    return normalize_thumbnail_url(best)


def classify_failure(stderr: str, default_category: str = "DOWNLOAD_FAILED") -> str:
    lower = stderr.lower()
    if "po token" in lower or "gvs po token" in lower or "android_vr" in lower:
        return "YOUTUBE_PO_TOKEN_OR_CLIENT"
    if "no impersonate target" in lower or "impersonat" in lower:
        return "IMPERSONATION_UNAVAILABLE"
    if "403" in lower or "forbidden" in lower or "blocked" in lower:
        return "HTTP_403_FORBIDDEN"
    if "login" in lower or "sign in" in lower or "authentication is required" in lower or "cookies" in lower:
        return "AUTH_OR_COOKIES_REQUIRED"
    if "timed out" in lower or "timeout" in lower:
        return "NETWORK_TIMEOUT"
    if "requested format is not available" in lower:
        return "FORMAT_UNAVAILABLE"
    if "private" in lower or "unavailable" in lower or "removed" in lower or "404" in lower:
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


def is_youtube_url(url: str) -> bool:
    u = url.lower()
    return any(host in u for host in ("youtube.com", "youtu.be", "music.youtube.com"))


def is_twitch_vod(url: str) -> bool:
    return "twitch.tv/videos/" in url.lower()


def base_yt_dlp_args(url: str, cookies_file: Optional[Path], js_runtime: Optional[str]) -> list[str]:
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
    except subprocess.TimeoutExpired as exc:
        out = exc.stdout if isinstance(exc.stdout, str) else ""
        err = exc.stderr if isinstance(exc.stderr, str) else ""
        return 124, out, f"{err}\nTimed out after {timeout_sec}s".strip()


def http_get_bytes(url: str, headers: Optional[dict[str, str]] = None, timeout: int = 15) -> tuple[int, str, bytes]:
    req_headers = {"User-Agent": DEFAULT_USER_AGENT}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, headers=req_headers)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        status = getattr(resp, "status", 200)
        ctype = resp.headers.get("Content-Type", "")
        data = resp.read()
        return status, ctype, data


def resolve_redirect_url(url: str, timeout: int = 15) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": DEFAULT_USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.geturl()


def select_playlist_slice(total: int) -> list[int]:
    if total <= 0:
        return []
    count = max(1, math.ceil(total * 0.2))
    if count > total:
        count = total
    count = min(count, 8)
    population = list(range(1, total + 1))
    picked = random.sample(population, count)
    # Ensure non-sequential random order when total offers multiple choices
    if total >= 3 and count >= 2 and picked == list(range(1, count + 1)):
        picked = random.sample(population, count)
    return picked


def try_reddit_fallback(url: str, case_dir: Path) -> tuple[bool, str, str, list[Path], str]:
    """Mirrors FastMediaExtractor Reddit .json + shreddit HTML fallback when yt-dlp fails."""
    try:
        resolved = resolve_redirect_url(url)
        clean = resolved.split("?")[0].rstrip("/")
        json_url = f"{clean}.json?raw_json=1"
        status, _, raw = http_get_bytes(json_url, headers={"Accept": "application/json"})
        if status == 200 and raw:
            payload = json.loads(raw.decode("utf-8", errors="replace"))
            if isinstance(payload, list) and payload:
                children = payload[0].get("data", {}).get("children", [])
                if children:
                    post = children[0].get("data", {})
                    title = post.get("title") or "Reddit post"
                    media_urls: list[str] = []
                    reddit_video = (
                        (post.get("secure_media") or post.get("media") or {})
                        .get("reddit_video", {})
                        .get("fallback_url")
                    )
                    if reddit_video:
                        media_urls.append(reddit_video)
                    if post.get("is_gallery") and isinstance(post.get("media_metadata"), dict):
                        order = [
                            item.get("media_id")
                            for item in (post.get("gallery_data") or {}).get("items", [])
                            if item.get("media_id")
                        ] or list(post["media_metadata"].keys())
                        for mid in order:
                            meta = post["media_metadata"].get(mid) or {}
                            s = meta.get("s") or {}
                            u = s.get("u") or s.get("gif") or s.get("mp4")
                            if u:
                                media_urls.append(html_lib.unescape(u))
                    direct = post.get("url_overridden_by_dest") or post.get("url") or ""
                    if not media_urls and any(direct.lower().endswith(ext) for ext in (".jpg", ".jpeg", ".png", ".gif", ".webp", ".mp4")):
                        media_urls.append(direct)

                    downloaded: list[Path] = []
                    for idx, murl in enumerate(media_urls):
                        st, _, blob = http_get_bytes(murl)
                        if st == 200 and blob:
                            out = case_dir / f"reddit_{idx + 1}.bin"
                            out.write_bytes(blob)
                            downloaded.append(out)
                    if downloaded:
                        return True, title, resolve_best_thumbnail({"thumbnail": post.get("thumbnail")}), downloaded, ""
        # HTML fallback (shreddit-post / gallery-carousel / v.redd.it / i.redd.it)
        _, _, page_bytes = http_get_bytes(resolved)
        page_html = page_bytes.decode("utf-8", errors="replace")
        title_match = re.search(r'post-title="([^"]+)"', page_html) or re.search(r"<title>([^<]+)</title>", page_html)
        title = html_lib.unescape(title_match.group(1)) if title_match else "Reddit post"
        imgs = list(dict.fromkeys(re.findall(r"https://(?:i|preview)\.redd\.it/[^\s\"'<>]+", page_html)))
        imgs = [u for u in imgs if "avatar" not in u.lower() and "snoovatar" not in u.lower() and "award" not in u.lower()]
        downloaded = []
        for idx, murl in enumerate(imgs[:10]):
            st, _, blob = http_get_bytes(html_lib.unescape(murl))
            if st == 200 and blob:
                out = case_dir / f"reddit_html_{idx + 1}.jpg"
                out.write_bytes(blob)
                downloaded.append(out)
        if downloaded:
            return True, title, imgs[0], downloaded, ""
        return False, "", "", [], "Reddit JSON and HTML fallback found no downloadable media"
    except Exception as exc:
        return False, "", "", [], f"Reddit fallback error: {exc}"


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
        downloaded: list[Path] = []
        for idx, img in enumerate(images):
            full = img.get("fullsize")
            if full:
                st, _, blob = http_get_bytes(full)
                if st == 200 and blob:
                    out = case_dir / f"bsky_{idx + 1}.jpg"
                    out.write_bytes(blob)
                    downloaded.append(out)
        if not text and not downloaded:
            return False, "", [], "Empty Bluesky thread payload"
        return True, title, downloaded, ""
    except Exception as exc:
        return False, "", [], f"Bluesky ATProto error: {exc}"


def try_html_image_fallback(url: str, case_dir: Path) -> tuple[bool, str, list[Path], str]:
    """Extracts og:image / embedded media images for image/carousel social posts when yt-dlp only handles video."""
    try:
        resolved = resolve_redirect_url(url)
        _, _, raw = http_get_bytes(resolved)
        page = raw.decode("utf-8", errors="replace")
        title_m = re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
        title = html_lib.unescape(title_m.group(1)) if title_m else resolved
        imgs = re.findall(r'<meta[^>]+property=["\']og:image(?::url)?["\'][^>]+content=["\']([^"\']+)["\']', page, re.I)
        imgs = [html_lib.unescape(u) for u in dict.fromkeys(imgs) if u.startswith("http")]
        downloaded: list[Path] = []
        for idx, img_url in enumerate(imgs[:10]):
            st, ctype, blob = http_get_bytes(img_url)
            if st == 200 and blob and ("image" in ctype.lower() or len(blob) > 512):
                out = case_dir / f"og_img_{idx + 1}.jpg"
                out.write_bytes(blob)
                downloaded.append(out)
        if downloaded:
            return True, title, downloaded, ""
        return False, title, [], "No downloadable media/image extracted from page HTML"
    except Exception as exc:
        return False, "", [], f"HTML fallback error: {exc}"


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
) -> CaseResult:
    started = time.monotonic()
    case_id = case["id"]
    platform = case["platform"]
    content_type = case["content_type"]
    url = case["url"]
    expected_kind = case["expected_kind"]
    min_files = int(case.get("min_files", 1))
    engine = case.get("engine", "yt-dlp")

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

    def finish(passed: bool) -> CaseResult:
        elapsed = int((time.monotonic() - started) * 1000)
        return CaseResult(
            case_id=case_id,
            platform=platform,
            content_type=content_type,
            url=url,
            engine=engine,
            passed=passed,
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
            return finish(True)
        failure_cat = "THREAD_EXTRACTION_FAILED"
        err_detail = err
        return finish(False)

    # 2. Metadata extraction via yt-dlp
    is_playlist = expected_kind == "playlist"
    meta_cmd = base_yt_dlp_args(url, cookies_file, js_runtime) + [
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
        if platform == "Reddit":
            ok, fb_title, fb_thumb, fb_files, fb_err = try_reddit_fallback(url, case_dir)
            if ok:
                meta_status = "OK (fallback)"
                dl_status = "OK (fallback)"
                title = fb_title
                thumb_status = "OK" if fb_thumb else "N/A"
                files_verified, total_bytes = verify_non_empty_files(case_dir)
                if files_verified >= min_files and total_bytes > 0:
                    verify_status = "OK"
                    return finish(True)
            failure_cat = classify_failure(stderr + "\n" + fb_err, "EXTRACTION_FAILED")
            err_detail = (stderr or fb_err)[-800:]
            return finish(False)

        if platform == "Bluesky":
            ok, b_title, b_files, b_err = try_bluesky_atproto(url, case_dir)
            if ok and len(b_files) >= min_files:
                meta_status = "OK (atproto)"
                dl_status = "OK (atproto)"
                title = b_title
                files_verified, total_bytes = verify_non_empty_files(case_dir)
                verify_status = "OK"
                return finish(True)

        if expected_kind in ("image", "multi_image", "media_or_gallery"):
            ok, h_title, h_files, h_err = try_html_image_fallback(url, case_dir)
            if ok and len(h_files) >= min_files:
                meta_status = "OK (html)"
                dl_status = "OK (html)"
                title = h_title
                files_verified, total_bytes = verify_non_empty_files(case_dir)
                verify_status = "OK"
                return finish(True)

        failure_cat = classify_failure(stderr, "EXTRACTION_FAILED")
        err_detail = (stderr or stdout or err_detail)[-1000:]
        return finish(False)

    meta_status = "OK"
    title = (info.get("title") or info.get("id") or "")[:120]

    # 3. Thumbnail verification (critical for Twitch VOD issue #26 and YouTube Music issue #25)
    thumb_url = resolve_best_thumbnail(info)
    if expected_kind == "twitch_vod" or platform == "YouTube Music":
        if not thumb_url or "{width}" in thumb_url or "{height}" in thumb_url:
            thumb_status = "FAIL"
            failure_cat = "THUMBNAIL_TEMPLATE_OR_MISSING"
            err_detail = f"Invalid resolved thumbnail URL: {thumb_url!r}"
            return finish(False)
        try:
            st, ctype, blob = http_get_bytes(thumb_url, timeout=15)
            if st != 200 or not blob or ("image" not in ctype.lower() and len(blob) < 256):
                thumb_status = "FAIL"
                failure_cat = "THUMBNAIL_HTTP_FAILED"
                err_detail = f"Thumbnail HTTP {st}, content-type={ctype}, bytes={len(blob)}"
                return finish(False)
            thumb_status = f"OK ({len(blob)}B)"
        except Exception as exc:
            thumb_status = "FAIL"
            failure_cat = "THUMBNAIL_FETCH_TIMEOUT"
            err_detail = f"Thumbnail fetch failed ({thumb_url}): {exc}"
            return finish(False)
    elif thumb_url:
        thumb_status = "PRESENT"

    # 4. Download execution
    output_tpl = str(case_dir / "%(autonumber)03d_%(title).60s.%(ext)s")
    if is_playlist:
        entries = info.get("entries") or []
        total_entries = len(entries)
        if total_entries == 0:
            dl_status = "FAIL"
            failure_cat = "EMPTY_PLAYLIST"
            err_detail = "Playlist metadata returned 0 entries"
            return finish(False)
        sampled_indices = select_playlist_slice(total_entries)
        fmt = AUDIO_FORMAT if platform == "YouTube Music" else LOWEST_VIDEO_FORMAT
        items_arg = ",".join(str(i) for i in sampled_indices)
        dl_cmd = base_yt_dlp_args(url, cookies_file, js_runtime) + [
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
            failure_cat = classify_failure(dl_err, "PLAYLIST_SLICE_DOWNLOAD_FAILED")
            err_detail = dl_err[-1000:]
            return finish(False)
        dl_status = f"OK (slice {len(sampled_indices)}/{total_entries})"
        expected_count = len(sampled_indices)
    else:
        expected_count = min_files
        fmt = AUDIO_FORMAT if expected_kind == "audio" else LOWEST_VIDEO_FORMAT
        dl_cmd = base_yt_dlp_args(url, cookies_file, js_runtime) + [
            "--no-playlist",
            "-f",
            fmt,
            "-o",
            output_tpl,
        ]
        if expected_kind == "twitch_vod":
            # Verify real HLS native stream progress & payload with bounded 15s slice
            dl_cmd += ["--download-sections", "*0-15"]
        dl_cmd.append(url)
        dl_code, _, dl_err = run_cmd(dl_cmd, timeout_sec=180)
        if dl_code != 0:
            if platform == "Reddit":
                ok, _, _, _, fb_err = try_reddit_fallback(url, case_dir)
                if ok:
                    dl_status = "OK (fallback)"
                else:
                    dl_status = "FAIL"
                    failure_cat = classify_failure(dl_err + "\n" + fb_err)
                    err_detail = (dl_err or fb_err)[-1000:]
                    return finish(False)
            elif expected_kind in ("image", "multi_image", "media_or_gallery"):
                ok, _, _, h_err = try_html_image_fallback(url, case_dir)
                if ok:
                    dl_status = "OK (html)"
                else:
                    dl_status = "FAIL"
                    failure_cat = classify_failure(dl_err + "\n" + h_err)
                    err_detail = (dl_err or h_err)[-1000:]
                    return finish(False)
            else:
                dl_status = "FAIL"
                failure_cat = classify_failure(dl_err)
                err_detail = dl_err[-1000:]
                return finish(False)
        else:
            dl_status = "OK"

    # 5. Output verification
    files_verified, total_bytes = verify_non_empty_files(case_dir)
    if files_verified < expected_count or total_bytes <= 0:
        verify_status = "FAIL"
        failure_cat = "EMPTY_OR_INCOMPLETE_OUTPUT"
        err_detail = f"Expected >= {expected_count} non-empty file(s), got {files_verified} ({total_bytes} bytes)"
        return finish(False)

    verify_status = "OK"
    return finish(True)


def write_reports(
    results: list[CaseResult],
    summary_md_path: Optional[Path],
    json_report_path: Optional[Path],
) -> None:
    passed = sum(1 for r in results if r.passed)
    failed = len(results) - passed

    lines = [
        "# BetterTube Engine Matrix Report",
        "",
        f"**Total:** {len(results)} | **Passed:** {passed} | **Failed:** {failed}",
        "",
        "| # | Platform | Type | Status | Metadata | Download | Verify | Thumb | Slice | Details |",
        "|---|---|---|---|---|---|---|---|---|---|",
    ]
    for idx, r in enumerate(results, start=1):
        status_badge = "PASS" if r.passed else f"FAIL ({r.failure_category})"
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
    print(f"Detected JS runtime: {js_runtime or 'none'}")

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
            print("No TEST_COOKIES_B64 secret provided; running unauthenticated matrix check.")

        results: list[CaseResult] = []
        work_root = output_dir / "downloads"
        for idx, case in enumerate(cases, start=1):
            print(f"\n[{idx}/{len(cases)}] === {case['platform']} | {case['content_type']} ===")
            print(f"URL: {case['url']} | Engine: {case.get('engine')}")
            res = run_single_case(case, work_root, cookies_file, js_runtime)
            results.append(res)
            status_word = "PASS" if res.passed else f"FAIL [{res.failure_category}]"
            print(
                f"Result: {status_word} | meta={res.metadata_status} dl={res.download_status} "
                f"verify={res.verification_status} thumb={res.thumbnail_status} "
                f"files={res.files_verified} bytes={res.total_bytes} ({res.duration_ms}ms)"
            )
            if not res.passed and res.error_details:
                print("--- ERROR DETAILS ---")
                print(res.error_details)
                print("---------------------")

        write_reports(
            results=results,
            summary_md_path=Path(args.summary_md),
            json_report_path=Path(args.json_report),
        )

        failed_results = [r for r in results if not r.passed]
        print(f"\nSummary: {len(results) - len(failed_results)}/{len(results)} passed, {len(failed_results)} failed.")
        if failed_results:
            print("Failed cases:")
            for r in failed_results:
                print(f" - {r.platform} ({r.content_type}): {r.url} -> {r.failure_category}")
            return 1
        return 0
    finally:
        if temp_cookie_dir and temp_cookie_dir.exists():
            shutil.rmtree(temp_cookie_dir, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
