#!/usr/bin/env python3
"""
StreamPulse — 24h Cloud Online-Only M3U / M3U_Plus Sync Robot.

Pure Python 3 standard library (zero external dependencies).
Reads source playlist URLs and GitHub Gist credentials strictly from environment
variables (GitHub Actions Secrets), tests channels concurrently, keeps ONLY online
streams, optionally keeps failover backups in order, and updates a permanent
secret GitHub Gist raw .m3u8 URL.
"""

from __future__ import annotations

import concurrent.futures
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from typing import Iterable

USER_AGENT = "StreamPulse-CloudBot/1.0 (+https://github.com)"
ATTR_RE = re.compile(r'([a-zA-Z0-9_-]+)="([^"]*)"')
MASK_QUERY_RE = re.compile(
    r"([?&](?:username|password|user|pass|token|auth|api_key)=)[^&\s]+",
    re.IGNORECASE,
)


@dataclass(frozen=True)
class ChannelEntry:
    name: str
    url: str
    category: str = "Geral"
    tvg_id: str = ""
    logo_url: str = ""
    country: str = ""
    is_live: bool = True


@dataclass(frozen=True)
class ProbeResult:
    entry: ChannelEntry
    online: bool
    encrypted: bool
    http_code: int
    latency_ms: int
    resolved_url: str


def mask_url(url: str) -> str:
    return MASK_QUERY_RE.sub(r"\1***", url)


def split_urls(raw: str) -> list[str]:
    parts = re.split(r"[\r\n,;]+", raw or "")
    urls: list[str] = []
    for p in parts:
        cleaned = p.strip()
        if cleaned.lower().startswith(("http://", "https://")):
            urls.append(cleaned)
    return urls


def detect_is_live(url: str, category: str) -> bool:
    path = urllib.parse.urlsplit(url).path.lower()
    cat = category.lower()
    if "/movie/" in path or path.endswith((".mp4", ".mkv", ".avi", ".mov")):
        return False
    if "/series/" in path or "série" in cat or "serie" in cat:
        return False
    if "filme" in cat or "vod" in cat or "movie" in cat:
        return False
    return True


def parse_m3u(text: str, default_category: str = "Geral") -> list[ChannelEntry]:
    entries: list[ChannelEntry] = []
    pending_name = ""
    pending_cat = default_category
    pending_id = ""
    pending_logo = ""
    pending_country = ""

    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if line.upper().startswith("#EXTINF"):
            attrs = {k.lower(): v.strip() for k, v in ATTR_RE.findall(line)}
            pending_id = attrs.get("tvg-id", "")[:120]
            pending_logo = attrs.get("tvg-logo", "")[:600]
            pending_cat = (attrs.get("group-title", "") or default_category).strip()[:60]
            pending_country = attrs.get("tvg-country", "").upper()[:16]
            comma_idx = line.rfind(",")
            pending_name = (
                line[comma_idx + 1 :].strip() if comma_idx >= 0 else attrs.get("tvg-name", "")
            )[:120]
            continue
        if line.startswith("#"):
            continue
        if line.lower().startswith(("http://", "https://")):
            name = pending_name or urllib.parse.urlsplit(line).path.rsplit("/", 1)[-1] or "Canal"
            cat = pending_cat or default_category
            entries.append(
                ChannelEntry(
                    name=name[:120],
                    url=line[:1500],
                    category=cat,
                    tvg_id=pending_id,
                    logo_url=pending_logo,
                    country=pending_country,
                    is_live=detect_is_live(line, cat),
                )
            )
            pending_name = ""
            pending_cat = default_category
            pending_id = ""
            pending_logo = ""
            pending_country = ""
    return entries


def fetch_text(url: str, timeout: int = 25, max_bytes: int = 25 * 1024 * 1024) -> str:
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": "application/vnd.apple.mpegurl, text/plain, */*",
        },
        method="GET",
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        data = resp.read(max_bytes)
    return data.decode("utf-8", errors="replace")


def probe_entry(entry: ChannelEntry, timeout: int, skip_encrypted: bool) -> ProbeResult:
    start = time.monotonic()
    req = urllib.request.Request(
        entry.url,
        headers={
            "User-Agent": USER_AGENT,
            "Range": "bytes=0-8192",
        },
        method="GET",
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            code = getattr(resp, "status", 200)
            content_type = (resp.headers.get("Content-Type") or "").lower()
            sample_bytes = resp.read(8192)
            resolved_url = resp.geturl() or entry.url
            latency_ms = int((time.monotonic() - start) * 1000)

            sample_text = sample_bytes.decode("utf-8", errors="ignore")
            is_hls = "#extm3u" in sample_text.lower()
            is_ts = (
                "mp2t" in content_type
                or "mpegts" in content_type
                or (len(sample_bytes) > 0 and sample_bytes[0] == 0x47)
            )
            looks_like_media = (
                is_hls
                or is_ts
                or "mpegurl" in content_type
                or "video/" in content_type
                or "octet-stream" in content_type
            )
            is_html = "<html" in sample_text.lower() or "<!doctype html" in sample_text.lower()
            encrypted = (
                is_hls
                and "#ext-x-key" in sample_text.lower()
                and "method=none" not in sample_text.lower()
            )
            online = (200 <= code < 300) and (looks_like_media or (len(sample_bytes) > 0 and not is_html))
            if skip_encrypted and encrypted:
                online = False
            return ProbeResult(
                entry=entry,
                online=online,
                encrypted=encrypted,
                http_code=code,
                latency_ms=latency_ms,
                resolved_url=resolved_url,
            )
    except urllib.error.HTTPError as err:
        return ProbeResult(
            entry=entry,
            online=False,
            encrypted=False,
            http_code=err.code,
            latency_ms=int((time.monotonic() - start) * 1000),
            resolved_url=entry.url,
        )
    except Exception:
        return ProbeResult(
            entry=entry,
            online=False,
            encrypted=False,
            http_code=0,
            latency_ms=int((time.monotonic() - start) * 1000),
            resolved_url=entry.url,
        )


def build_m3u8(results: Iterable[ProbeResult], title: str) -> str:
    sorted_items = sorted(
        results,
        key=lambda r: (r.entry.category.lower(), r.entry.name.lower(), r.latency_ms),
    )
    groups: dict[str, list[ProbeResult]] = {}
    for res in sorted_items:
        groups.setdefault(res.entry.category or "Geral", []).append(res)

    safe_title = title.replace('"', "'").strip() or "StreamPulse 24h Online"
    lines = [f'#EXTM3U x-source-name="{safe_title}"']
    for cat in sorted(groups.keys(), key=lambda c: c.lower()):
        items = groups[cat]
        lines.append("")
        lines.append(f"# === {cat} ({len(items)}) ===")
        for res in items:
            e = res.entry
            attrs: list[str] = []
            if e.tvg_id:
                attrs.append(f'tvg-id="{e.tvg_id.replace(chr(34), "")}"')
            if e.logo_url:
                attrs.append(f'tvg-logo="{e.logo_url.replace(chr(34), "")}"')
            if e.country:
                attrs.append(f'tvg-country="{e.country.replace(chr(34), "")}"')
            attrs.append(f'group-title="{cat.replace(chr(34), "")}"')
            attr_str = (" " + " ".join(attrs)) if attrs else ""
            lines.append(f"#EXTINF:-1{attr_str},{e.name}")
            lines.append(e.url)
    return "\n".join(lines) + "\n"


def update_github_gist(
    token: str,
    gist_id: str,
    filename: str,
    content: str,
    online_count: int,
) -> str:
    url = f"https://api.github.com/gists/{gist_id}"
    payload = json.dumps(
        {
            "description": f"StreamPulse 24h Online Sync — {online_count} canais online",
            "files": {filename: {"content": content}},
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=payload,
        method="PATCH",
        headers={
            "Accept": "application/vnd.github+json",
            "Authorization": f"Bearer {token}",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": USER_AGENT,
            "Content-Type": "application/json; charset=utf-8",
        },
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        data = json.loads(resp.read().decode("utf-8", errors="replace"))
    owner = (data.get("owner") or {}).get("login", "")
    if owner and gist_id:
        return f"https://gist.githubusercontent.com/{owner}/{gist_id}/raw/{filename}"
    return ((data.get("files") or {}).get(filename) or {}).get("raw_url", "")


def main() -> int:
    gist_token = os.environ.get("GIST_TOKEN", "").strip()
    gist_id = os.environ.get("GIST_ID", "").strip()
    gist_filename = os.environ.get("GIST_FILENAME", "SRC-LFDM.m3u8").strip() or "SRC-LFDM.m3u8"
    playlist_urls = split_urls(os.environ.get("PLAYLIST_URLS", ""))
    public_urls = split_urls(os.environ.get("PUBLIC_M3U_URLS", ""))

    live_only = os.environ.get("LIVE_ONLY", "true").strip().lower() != "false"
    skip_encrypted = os.environ.get("SKIP_ENCRYPTED", "true").strip().lower() != "false"
    max_probe = max(1, min(5000, int(os.environ.get("MAX_PROBE", "800"))))
    max_channels = max(1, min(5000, int(os.environ.get("MAX_CHANNELS", "1500"))))
    max_workers = max(1, min(32, int(os.environ.get("MAX_WORKERS", "16"))))
    timeout_sec = max(3, min(20, int(os.environ.get("PROBE_TIMEOUT_SEC", "8"))))
    source_title = os.environ.get("SOURCE_TITLE", "StreamPulse 24h Online").strip()
    dry_run = os.environ.get("DRY_RUN", "false").strip().lower() == "true"

    all_source_urls = playlist_urls + public_urls
    if not all_source_urls:
        print("ERRO: Defina o secret PLAYLIST_URLS (ou PUBLIC_M3U_URLS) com ao menos 1 URL M3U/M3U_Plus.")
        return 1

    if not dry_run and (not gist_token or not gist_id):
        print("ERRO: Defina os secrets GIST_TOKEN e GIST_ID para atualizar o Gist automaticamente.")
        return 1

    print(f"Carregando {len(all_source_urls)} lista(s) fonte...")
    collected: list[ChannelEntry] = []
    for idx, src_url in enumerate(all_source_urls, start=1):
        try:
            body = fetch_text(src_url)
            parsed = parse_m3u(body)
            print(f"  [{idx}/{len(all_source_urls)}] {mask_url(src_url)} -> {len(parsed)} itens lidos")
            collected.extend(parsed)
        except Exception as exc:
            print(f"  [{idx}/{len(all_source_urls)}] FALHA ao baixar {mask_url(src_url)}: {type(exc).__name__}")

    if not collected:
        print("AVISO: Nenhum item lido nesta execução. Gist mantido intacto por segurança.")
        return 0

    if live_only:
        collected = [c for c in collected if c.is_live]

    # Deduplicate exact URLs before probing
    seen_urls: set[str] = set()
    unique_entries: list[ChannelEntry] = []
    for c in collected:
        if c.url not in seen_urls:
            seen_urls.add(c.url)
            unique_entries.append(c)

    targets = unique_entries[:max_probe]
    print(f"Testando {len(targets)} canais únicos com {max_workers} workers (timeout {timeout_sec}s)...")

    online_results: list[ProbeResult] = []
    checked = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=max_workers) as pool:
        futures = [pool.submit(probe_entry, entry, timeout_sec, skip_encrypted) for entry in targets]
        for fut in concurrent.futures.as_completed(futures):
            checked += 1
            res = fut.result()
            if res.online:
                online_results.append(res)
            if checked % 100 == 0 or checked == len(targets):
                print(f"  Progresso: {checked}/{len(targets)} testados • {len(online_results)} online")

    if not online_results:
        print("AVISO: 0 canais responderam online nesta rodada. Gist mantido intacto por segurança.")
        return 0

    # Keep the fastest stream per URL (already unique) and cap at MAX_CHANNELS
    online_results.sort(key=lambda r: r.latency_ms)
    final_results = online_results[:max_channels]
    m3u_output = build_m3u8(final_results, source_title)

    print(f"Resultado final: {len(final_results)} canal(is) online pronto(s) para {gist_filename}.")
    if dry_run:
        print("DRY_RUN=true — Gist não foi atualizado.")
        return 0

    try:
        raw_url = update_github_gist(gist_token, gist_id, gist_filename, m3u_output, len(final_results))
        print(f"Gist atualizado com sucesso! URL permanente: {raw_url}")
        return 0
    except urllib.error.HTTPError as err:
        print(f"ERRO ao atualizar Gist: HTTP {err.code}")
        return 1
    except Exception as exc:
        print(f"ERRO ao atualizar Gist: {type(exc).__name__}: {exc}")
        return 1


if __name__ == "__main__":
    sys.exit(main())
