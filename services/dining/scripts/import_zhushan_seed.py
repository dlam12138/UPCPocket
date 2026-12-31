#!/usr/bin/env python3
"""Offline seed extractor for Guzhenkou Zhushan & Lingshanwan 1F-3F from PR #96 HTML prototypes.

Reads embedded `const FLOORS = {...};` JSON and base64 JPEG data URIs from:
- `handoff/2026-12-31-guzhenkou-dining-blindbox/zhushan-dining-guide-v9.html`
- `handoff/2026-12-31-guzhenkou-dining-blindbox/lingshanwan-dining-guide-v9.html`

Strictly strips prototype mock scores/review counts, strips JPEG metadata
segments (APP1-APP15 / COM), preserves existing Zhushan 2F/3F stall and floor IDs
for production review/favorite compatibility, and writes `<out>/seed.json` + `<out>/photos/`.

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
ALLOWED_CATS = {"SELF", "RICE", "NOODLE", "DRINK", "SNACK", "MALATANG", "HALAL", "CLOSED", "EMPTY", "OTHER"}
ALLOWED_STATUSES = {"OPEN", "CLOSED", "EMPTY"}
ALLOWED_SPANS = {"normal", "mid", "tall"}
ALLOWED_TOP_TYPES = {"self", "row4", "row5", "none"}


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
        while i < n and data[i] == 0xFF:
            i += 1
        if i >= n:
            raise ValueError(f"{source_label}: truncated JPEG marker")
        marker = data[i]
        i += 1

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
    canteen_id: str,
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
    stall_id = f"{canteen_id}-{raw_id}"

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
    (photos_dir / f"{stall_id}.jpg").write_bytes(clean_jpeg)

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


def extract_canteen(
    *,
    canteen_id: str,
    html_path: pathlib.Path,
    photos_dir: pathlib.Path,
    floor_codes: list[str],
    has_mid_door: bool,
    no_elevator: bool,
) -> tuple[list[dict[str, Any]], list[dict[str, Any]], int, int]:
    html_text = html_path.read_text(encoding="utf-8")
    floors_raw = extract_floors_json(html_text)

    floors: list[dict[str, Any]] = []
    stalls: list[dict[str, Any]] = []
    total_dishes = 0
    total_photos = 0

    for sort_ord, code in enumerate(floor_codes, start=1):
        if code not in floors_raw:
            raise ValueError(f"{canteen_id}: missing floor {code} in {html_path.name}")
        fv = floors_raw[code]
        floor_id = f"{canteen_id}-{code.lower()}"
        top_type = str(fv.get("topType", "")).strip().lower()
        if top_type not in ALLOWED_TOP_TYPES:
            raise ValueError(f"{floor_id}: unexpected topType {top_type!r}")

        layout_sections: list[dict[str, Any]] = []
        stall_sort = 1

        for raw_top in fv.get("topStalls") or []:
            stall, dish_count = normalize_stall(
                raw_top,
                canteen_id=canteen_id,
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

        hall_stalls_raw = fv.get("hallStalls") or []
        hall_section_id = f"{code.lower()}-hall" if hall_stalls_raw else ""
        for raw_hall in hall_stalls_raw:
            stall, dish_count = normalize_stall(
                raw_hall,
                canteen_id=canteen_id,
                floor_id=floor_id,
                section_id=hall_section_id,
                group_index=0,
                is_top=False,
                sort_order=stall_sort,
                photos_dir=photos_dir,
            )
            stalls.append(stall)
            total_dishes += dish_count
            total_photos += 1
            stall_sort += 1

        for si, sec in enumerate(fv.get("sections") or []):
            raw_sec_id = str(sec.get("id") or "").strip()
            sec_id = raw_sec_id or (f"{code.lower()}-main" if si == 0 else f"{code.lower()}-sec-{si}")
            layout_groups: list[dict[str, Any]] = []
            for gi, grp in enumerate(sec.get("groups") or []):
                divider = grp.get("divider")
                divider_str = str(divider).strip() if divider else None
                layout_groups.append(
                    {
                        "index": gi,
                        "divider": divider_str if divider_str else None,
                    }
                )
                for raw_stall in grp.get("stalls") or []:
                    stall, dish_count = normalize_stall(
                        raw_stall,
                        canteen_id=canteen_id,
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
                "canteenId": canteen_id,
                "code": code,
                "title": str(fv.get("title", "")).strip(),
                "subtitle": str(fv.get("subtitle", "")).strip(),
                "topType": top_type,
                "layout": {
                    "sections": layout_sections,
                    "hallSectionId": hall_section_id,
                    "hasMidDoor": has_mid_door,
                    "noElevator": no_elevator,
                },
                "sortOrder": sort_ord,
                "enabled": True,
            }
        )

    return floors, stalls, total_dishes, total_photos


def build_seed(
    zhushan_html: pathlib.Path,
    lingshanwan_html: pathlib.Path | None,
    out_dir: pathlib.Path,
) -> dict[str, int]:
    photos_dir = out_dir / "photos"
    photos_dir.mkdir(parents=True, exist_ok=True)

    campuses = [
        {"id": "GUZHENKOU", "name": "古镇口校区", "sortOrder": 1, "enabled": True},
        {"id": "TANGDAOWAN", "name": "唐岛湾校区", "sortOrder": 2, "enabled": True},
    ]
    canteens = [
        {
            "id": "zhushan",
            "campusId": "GUZHENKOU",
            "name": "珠山餐厅",
            "subtitle": "古镇口校区 · 1F / 2F / 3F",
            "sortOrder": 1,
            "enabled": True,
        }
    ]

    floors, stalls, total_dishes, total_photos = extract_canteen(
        canteen_id="zhushan",
        html_path=zhushan_html,
        photos_dir=photos_dir,
        floor_codes=["1F", "2F", "3F"],
        has_mid_door=False,
        no_elevator=False,
    )

    if lingshanwan_html is not None:
        canteens.append(
            {
                "id": "lingshanwan",
                "campusId": "GUZHENKOU",
                "name": "灵山湾餐厅",
                "subtitle": "古镇口校区 · 1F / 2F / 3F",
                "sortOrder": 2,
                "enabled": True,
            }
        )
        lsw_floors, lsw_stalls, lsw_dishes, lsw_photos = extract_canteen(
            canteen_id="lingshanwan",
            html_path=lingshanwan_html,
            photos_dir=photos_dir,
            floor_codes=["1F", "2F", "3F"],
            has_mid_door=True,
            no_elevator=True,
        )
        floors.extend(lsw_floors)
        stalls.extend(lsw_stalls)
        total_dishes += lsw_dishes
        total_photos += lsw_photos

    # Final safeguard: confirm mock keys never leaked and IDs are unique.
    seen_ids: set[str] = set()
    for st in stalls:
        if st["id"] in seen_ids:
            raise ValueError(f"duplicate stall id: {st['id']}")
        seen_ids.add(st["id"])
        if "score" in st or "reviews" in st:
            raise ValueError(f"{st['id']}: mock rating field leaked into seed output")

    sources = ["handoff/2026-12-31-guzhenkou-dining-blindbox/zhushan-dining-guide-v9.html"]
    if lingshanwan_html is not None:
        sources.append("handoff/2026-12-31-guzhenkou-dining-blindbox/lingshanwan-dining-guide-v9.html")

    seed = {
        "schemaVersion": 2,
        "source": ", ".join(sources),
        "campuses": campuses,
        "canteens": canteens,
        "floors": floors,
        "stalls": stalls,
    }

    (out_dir / "seed.json").write_text(
        json.dumps(seed, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    return {
        "campuses": len(campuses),
        "canteens": len(canteens),
        "floors": len(floors),
        "stalls": len(stalls),
        "dishes": total_dishes,
        "photos": total_photos,
    }


def main() -> int:
    handoff_dir = (
        pathlib.Path(__file__).resolve().parents[3]
        / "handoff"
        / "2026-12-31-guzhenkou-dining-blindbox"
    )
    default_zhushan = handoff_dir / "zhushan-dining-guide-v9.html"
    default_lingshanwan = handoff_dir / "lingshanwan-dining-guide-v9.html"

    parser = argparse.ArgumentParser(description="Extract Guzhenkou dining seed bundle from PR #96 HTML prototypes")
    parser.add_argument(
        "--zhushan-html",
        "--html",
        dest="zhushan_html",
        type=pathlib.Path,
        default=default_zhushan,
        help="Path to Zhushan PR #96 HTML file",
    )
    parser.add_argument(
        "--lingshanwan-html",
        type=pathlib.Path,
        default=default_lingshanwan,
        help="Path to Lingshanwan PR #96 HTML file",
    )
    parser.add_argument(
        "--no-lingshanwan",
        action="store_true",
        help="Extract Zhushan only",
    )
    parser.add_argument("--out", type=pathlib.Path, required=True, help="Output directory for seed.json and photos/")
    args = parser.parse_args()

    if not args.zhushan_html.is_file():
        print(f"error: Zhushan HTML file not found: {args.zhushan_html}", file=sys.stderr)
        return 1
    lsw_path = None if args.no_lingshanwan else args.lingshanwan_html
    if lsw_path is not None and not lsw_path.is_file():
        print(f"error: Lingshanwan HTML file not found: {lsw_path}", file=sys.stderr)
        return 1

    counts = build_seed(args.zhushan_html, lsw_path, args.out)
    print(
        "seed extracted:",
        f"campuses={counts['campuses']}",
        f"canteens={counts['canteens']}",
        f"floors={counts['floors']}",
        f"stalls={counts['stalls']}",
        f"dishes={counts['dishes']}",
        f"photos={counts['photos']}",
    )
    if counts["stalls"] <= 0 or counts["photos"] != counts["stalls"]:
        print("error: extracted photo count does not match stall count", file=sys.stderr)
        return 2
    if lsw_path is not None and (
        counts["canteens"] != 2 or counts["floors"] != 6 or counts["stalls"] != 100 or counts["photos"] != 100
    ):
        print(
            "error: extracted counts do not match expected PR #96 dual-canteen totals "
            "(2 canteens, 6 floors, 100 stalls, 100 photos)",
            file=sys.stderr,
        )
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
