#!/usr/bin/env python3
"""Generate a visual HTML + Markdown screenshot gallery and GitHub Step Summary."""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import html
import json
import os
from pathlib import Path
import struct


def png_dimensions(path: Path) -> tuple[int, int] | None:
    try:
        data = path.read_bytes()[:24]
        if len(data) >= 24 and data[:8] == b"\x89PNG\r\n\x1a\n":
            w, h = struct.unpack(">II", data[16:24])
            return w, h
    except OSError:
        pass
    return None


def collect_pngs(root: Path) -> list[dict]:
    items = []
    for png in sorted(root.rglob("*.png")):
        rel = png.relative_to(root).as_posix()
        dims = png_dimensions(png)
        items.append({
            "rel": rel,
            "name": png.stem,
            "section": png.parent.relative_to(root).as_posix() or "root",
            "bytes": png.stat().st_size,
            "width": dims[0] if dims else 0,
            "height": dims[1] if dims else 0,
        })
    return items


def collect_summaries(root: Path) -> dict:
    summaries = {}
    for name in ("tour.json", "functional.json", "audit-summary.json"):
        for match in sorted(root.rglob(name)):
            try:
                summaries[match.relative_to(root).as_posix()] = json.loads(match.read_text(encoding="utf-8"))
            except Exception:  # noqa: BLE001
                pass
    return summaries


def build_gallery(root: Path, title: str, platform: str) -> tuple[str, str]:
    pngs = collect_pngs(root)
    summaries = collect_summaries(root)
    now = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%SZ")

    md_lines = [
        f"# {title}",
        "",
        f"- **Platform:** `{platform}`",
        f"- **Generated (UTC):** `{now}`",
        f"- **Total screenshots captured:** **{len(pngs)}**",
        "",
    ]

    for rel_json, payload in summaries.items():
        if isinstance(payload, dict):
            passed = payload.get("passed")
            failed = payload.get("failed")
            if passed is not None or failed is not None:
                md_lines.append(f"- `{rel_json}`: passed=`{passed}`, failed=`{failed}`")
            elif "checks" in payload and isinstance(payload["checks"], list):
                ok = sum(1 for c in payload["checks"] if c.get("status") == "passed")
                md_lines.append(f"- `{rel_json}`: interactive checks **{ok}/{len(payload['checks'])}** passed")
    md_lines.extend(["", "| # | Section | Screenshot | Resolution | Size |", "|---:|---|---|---|---:|"])
    for idx, item in enumerate(pngs, 1):
        res = f"{item['width']}x{item['height']}" if item["width"] else "unknown"
        kb = f"{item['bytes'] / 1024:.1f} KiB"
        md_lines.append(f"| {idx} | `{item['section']}` | [`{item['rel']}`]({item['rel']}) | {res} | {kb} |")
    md_lines.append("")
    md_text = "\n".join(md_lines)

    cards = []
    for idx, item in enumerate(pngs, 1):
        res = f"{item['width']}x{item['height']}" if item["width"] else "unknown"
        kb = f"{item['bytes'] / 1024:.1f} KiB"
        rel_esc = html.escape(item["rel"])
        cards.append(
            f'<figure class="card">'
            f'<a href="{rel_esc}" target="_blank"><img loading="lazy" src="{rel_esc}" alt="{rel_esc}"></a>'
            f'<figcaption><strong>#{idx} {html.escape(item["name"])}</strong><br>'
            f'<span>{html.escape(item["section"])} · {res} · {kb}</span></figcaption>'
            f"</figure>"
        )

    html_text = f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{html.escape(title)}</title>
<style>
  body {{ font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; margin: 24px; background: #0f1115; color: #eef2f7; }}
  h1 {{ margin: 0 0 8px; }}
  .meta {{ color: #9aa4b2; margin-bottom: 24px; }}
  .grid {{ display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 18px; }}
  .card {{ background: #181c24; border: 1px solid #2a3140; border-radius: 12px; padding: 10px; margin: 0; }}
  .card img {{ width: 100%; height: auto; border-radius: 8px; display: block; background: #000; }}
  figcaption {{ margin-top: 8px; font-size: 12px; color: #b7c2d0; word-break: break-word; }}
  figcaption strong {{ color: #fff; font-size: 13px; }}
</style>
</head>
<body>
<h1>{html.escape(title)}</h1>
<div class="meta">Platform: <strong>{html.escape(platform)}</strong> · Screenshots: <strong>{len(pngs)}</strong> · Generated: {html.escape(now)}</div>
<div class="grid">
{''.join(cards)}
</div>
</body>
</html>
"""
    return md_text, html_text


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--title", required=True)
    parser.add_argument("--platform", required=True)
    parser.add_argument("--step-summary", action="store_true")
    args = parser.parse_args(argv)

    root = args.root.resolve()
    root.mkdir(parents=True, exist_ok=True)
    md_text, html_text = build_gallery(root, args.title, args.platform)
    (root / "GALLERY.md").write_text(md_text, encoding="utf-8")
    (root / "gallery.html").write_text(html_text, encoding="utf-8")
    if args.step_summary and os.environ.get("GITHUB_STEP_SUMMARY"):
        with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as fh:
            fh.write("\n" + md_text + "\n")
    print(f"Generated visual gallery in {root} ({len(collect_pngs(root))} PNGs)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
