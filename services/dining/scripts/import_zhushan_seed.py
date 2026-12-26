#!/usr/bin/env python3
"""Offline seed extractor for Zhushan Canteen 2F/3F from PR #93 HTML prototype.

Reads the embedded `const FLOORS = {...};` JSON and base64 JPEG data URIs from
`handoff/2026-12-25-zhushan-dining-apple-ui/zhushan-dining-guide-apple.html`,
strictly strips prototype mock scores/review counts, strips JPEG metadata
segments (APP1-APP15 / COM), and writes `<out>/seed.json` + `<out>/photos/`.

Uses Python standard library only.
"""

from __future__ import annotations

import argparse
import base64
import json
import pathlib
import re
import sys
from typing import Any

JPEG_SOI = b"\xff\xd8"
JPEG_EOI = b"\xff\xd9"
DATA_URI_PREFIX = "data:image/jpeg;base64,"
ALLOWED_CATS = {"SELF", "RICE", "NOODLE", "DRINK", "HALAL", "CLOSED", "EMPTY"}
ALLOWED_STATUSES = {"OPEN", "CLOSED", "EMPTY"}
ALLOWED_SPANS = {"normal", "mid", "tall"}


def strip_jpeg_metadata(data: bytes, source_label: str) -> bytes:
    """Remove APP1-APP15 and COM metadata segments from a baseline/progressive JPEG."""
    if len(data) < 4 or data[:2] != JPEG_SOI:
        raise ValueError(f"{source_label}: missing JPEG SOI marker")
    if data[-2:] != JPEG_EOI:
        raise ValueError(f"{source_label}: missing JPEG EOI marker")

    out = bytearray(JPEG_SOI)
    i = 2
    n = len(data)
    saw_sos = False

    while i < n:
        if data[i] != 0xFF:
            raise ValueError(f"{source_label}: expected marker prefix 0xFF at offset {i}")
        # Skip fill bytes (0xFF padding).
        while i < n and data[i] == 0xFF:
            i += 1
        if i >= n:
            raise ValueError(f"{source_label}: truncated JPEG marker")
        marker = data[i]
        i += 1

        # EOI (0xD9) or TEM (0x01) or RST0-RST7 (0xD0-0xD7) have no length field.
        if marker == 0xD9:
            out.extend((0xFF, marker))
            break
        if marker == 0x01 or 0xD0 <= marker <= 0xD7:
            out.extend((0xFF, marker))
            continue

        if i + 2 > n:
            raise ValueError(f"{source_label}: truncated segment length for marker 0xFF{marker:02X}")
        seg_len = int.from_bytes(data[i : i + 2], "big")
        if seg_len < 2 or i + seg_len > n:
            raise ValueError(f"{source_label}: invalid segment length {seg_len} for marker 0xFF{marker:02X}")

        seg_end = i + seg_len
        # SOS (0xDA): keep header and copy remaining entropy-coded scan data verbatim.
        if marker == 0xDA:
            out.extend((0xFF, marker))
            out.extend(data[i:])
            saw_sos = True
            break

        # Strip APP1-APP15 (0xE1-0xEF, includes EXIF/XMP/IPTC/ICC) and COM (0xFE).
        if (0xE1 <= marker <= 0xEF) or marker == 0xFE:
            i = seg_end
            continue

        out.extend((0xFF, marker))
        out.extend(data[i:seg_end])
        i = seg_end

    if not saw_sos:
        raise ValueError(f"{source_label}: JPEG contains no Start Of Scan (SOS) marker")
    if out[-2:] != JPEG_EOI:
        raise ValueError(f"{source_label}: output JPEG missing EOI marker")
    return bytes(out)


def extract_floors_json(html_text: str) -> dict[str, Any]:
    match = re.search(r"const FLOORS = (\{.*?\});\s*\n", html_text, re.DOTALL)
    if not match:
        raise ValueError("could not locate `const FLOORS = {...};` in HTML")
    parsed = json.loads(match.group(1))
    if not isinstance(parsed, dict):
        raise ValueError("FLOORS payload is not a JSON object")
    return parsed


def normalize_stall(
    raw: dict[str, Any],
    *,
    floor_id: str,
    section_id: str,
    group_index: int,
    is_top: bool,
    sort_order: int,
    photos_dir: pathlib.Path,
) -> tuple[dict[str, Any], int]:
    raw_id = str(raw.get("id", "")).strip()
    if not raw_id:
        raise ValueError(f"stall missing id on floor {floor_id}")
    stall_id = f"zhushan-{raw_id}"

    cat = str(raw.get("cat", "")).strip().upper()
    if cat not in ALLOWED_CATS:
        raise ValueError(f"{stall_id}: unexpected category {cat!r}")

    status = str(raw.get("status", "")).strip().upper()
    if status not in ALLOWED_STATUSES:
        raise ValueError(f"{stall_id}: unexpected status {status!r}")

    span = str(raw.get("span") or "normal").strip().lower()
    if span not in ALLOWED_SPANS:
        raise ValueError(f"{stall_id}: unexpected span {span!r}")

    img_uri = str(raw.get("img", "")).strip()
    if not img_uri.startswith(DATA_URI_PREFIX):
        raise ValueError(f"{stall_id}: missing JPEG data URI prefix")
    raw_jpeg = base64.b64decode(img_uri[len(DATA_URI_PREFIX) :], validate=True)
    clean_jpeg = strip_jpeg_metadata(raw_jpeg, stall_id)
    photo_rel = f"photos/{stall_id}.jpg"
    photo_path = photos_dir / f"{stall_id}.jpg"
    photo_path.write_bytes(clean_jpeg)

    dishes: list[dict[str, Any]] = []
    for idx, d in enumerate(raw.get("dishes") or [], start=1):
        name = str(d.get("name", "")).strip()
        if not name:
            continue
        dishes.append(
            {
                "name": name,
                "priceText": str(d.get("price", "")).strip(),
                "note": str(d.get("note", "")).strip(),
                "sortOrder": idx,
            }
        )

    # Deliberately omit `score` and `reviews` from prototype mock data.
    stall = {
        "id": stall_id,
        "floorId": floor_id,
        "sectionId": section_id,
        "groupIndex": group_index,
        "isTop": is_top,
        "code": str(raw.get("code", "")).strip(),
        "shortName": str(raw.get("short", "")).strip(),
        "fullName": str(raw.get("name", "")).strip(),
        "zone": str(raw.get("zone", "")).strip(),
        "category": cat,
        "status": status,
        "spanHint": span,
        "refPrice": int(raw.get("price") or 0),
        "subtitle": str(raw.get("sub") or "").strip(),
        "summary": str(raw.get("quote") or "").strip(),
        "coverPhotoFile": photo_rel,
        "sortOrder": sort_order,
        "dishes": dishes,
    }
    return stall, len(dishes)


def build_seed(html_path: pathlib.Path, out_dir: pathlib.Path) -> dict[str, int]:
    html_text = html_path.read_text(encoding="utf-8")
    floors_raw = extract_floors_json(html_text)

    photos_dir = out_dir / "photos"
    photos_dir.mkdir(parents=True, exist_ok=True)

    campuses = [
        {"id": "TANGDAOWAN", "name": "唐岛湾校区", "sortOrder": 1, "enabled": True},
        {"id": "GUZHENKOU", "name": "古镇口校区", "sortOrder": 2, "enabled": True},
    ]
    canteens = [
        {
            "id": "zhushan",
            "campusId": "TANGDAOWAN",
            "name": "珠山餐厅",
            "subtitle": "唐岛湾校区 · 2F / 3F",
            "sortOrder": 1,
            "enabled": True,
        }
    ]

    floor_order = [("2F", 1), ("3F", 2)]
    floors: list[dict[str, Any]] = []
    stalls: list[dict[str, Any]] = []
    total_dishes = 0
    total_photos = 0

    for code, sort_ord in floor_order:
        if code not in floors_raw:
            raise ValueError(f"missing floor {code} in FLOORS")
        fv = floors_raw[code]
        floor_id = f"zhushan-{code.lower()}"
        top_type = str(fv.get("topType", "")).strip().lower()
        if top_type not in {"self", "row4"}:
            raise ValueError(f"{floor_id}: unexpected topType {top_type!r}")

        layout_sections: list[dict[str, Any]] = []
        stall_sort = 1

        for raw_top in fv.get("topStalls") or []:
            stall, dish_count = normalize_stall(
                raw_top,
                floor_id=floor_id,
                section_id=f"{code.lower()}-top",
                group_index=0,
                is_top=True,
                sort_order=stall_sort,
                photos_dir=photos_dir,
            )
            stalls.append(stall)
            total_dishes += dish_count
            total_photos += 1
            stall_sort += 1

        for sec in fv.get("sections") or []:
            sec_id = str(sec.get("id", "")).strip()
            layout_groups: list[dict[str, Any]] = []
            for gi, grp in enumerate(sec.get("groups") or []):
                divider = grp.get("divider")
                layout_groups.append(
                    {
                        "index": gi,
                        "divider": str(divider).strip() if divider else None,
                    }
                )
                for raw_stall in grp.get("stalls") or []:
                    stall, dish_count = normalize_stall(
                        raw_stall,
                        floor_id=floor_id,
                        section_id=sec_id,
                        group_index=gi,
                        is_top=False,
                        sort_order=stall_sort,
                        photos_dir=photos_dir,
                    )
                    stalls.append(stall)
                    total_dishes += dish_count
                    total_photos += 1
                    stall_sort += 1

            layout_sections.append(
                {
                    "id": sec_id,
                    "label": str(sec.get("label", "")).strip(),
                    "en": str(sec.get("en", "")).strip(),
                    "halal": bool(sec.get("halal", False)),
                    "groups": layout_groups,
                }
            )

        floors.append(
            {
                "id": floor_id,
                "canteenId": "zhushan",
                "code": code,
                "title": str(fv.get("title", "")).strip(),
                "subtitle": str(fv.get("subtitle", "")).strip(),
                "topType": top_type,
                "layout": {"sections": layout_sections},
                "sortOrder": sort_ord,
                "enabled": True,
            }
        )

    seed = {
        "schemaVersion": 1,
        "source": "handoff/2026-12-25-zhushan-dining-apple-ui/zhushan-dining-guide-apple.html",
        "campuses": campuses,
        "canteens": canteens,
        "floors": floors,
        "stalls": stalls,
    }

    # Final safeguard: confirm mock keys never leaked into any stall object.
    for st in stalls:
        if "score" in st or "reviews" in st:
            raise ValueError(f"{st['id']}: mock rating field leaked into seed output")

    seed_path = out_dir / "seed.json"
    seed_path.write_text(json.dumps(seed, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    return {
        "campuses": len(campuses),
        "canteens": len(canteens),
        "floors": len(floors),
        "stalls": len(stalls),
        "dishes": total_dishes,
        "photos": total_photos,
    }


def main() -> int:
    default_html = (
        pathlib.Path(__file__).resolve().parents[3]
        / "handoff"
        / "2026-12-25-zhushan-dining-apple-ui"
        / "zhushan-dining-guide-apple.html"
    )
    parser = argparse.ArgumentParser(description="Extract Zhushan dining seed bundle from PR #93 HTML")
    parser.add_argument("--html", type=pathlib.Path, default=default_html, help="Path to PR #93 HTML file")
    parser.add_argument("--out", type=pathlib.Path, required=True, help="Output directory for seed.json and photos/")
    args = parser.parse_args()

    if not args.html.is_file():
        print(f"error: HTML file not found: {args.html}", file=sys.stderr)
        return 1

    counts = build_seed(args.html, args.out)
    print(
        "seed extracted:",
        f"campuses={counts['campuses']}",
        f"canteens={counts['canteens']}",
        f"floors={counts['floors']}",
        f"stalls={counts['stalls']}",
        f"dishes={counts['dishes']}",
        f"photos={counts['photos']}",
    )
    if counts["stalls"] != 40 or counts["dishes"] != 57 or counts["photos"] != 40:
        print("error: extracted counts do not match expected PR #93 totals (40 stalls, 57 dishes, 40 photos)", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
