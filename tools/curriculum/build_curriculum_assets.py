#!/usr/bin/env python3
"""Offline curriculum v2 PDF parser & verifier for :feature:curriculum.

Extracts full course catalogs, shared course dictionary, cohort general-elective
snapshots, full prose sections (excluding topology diagram images), exact page anchors,
and exact Decimal credit verification into:
  - feature/curriculum/src/main/assets/curriculum/index.json
  - feature/curriculum/src/main/assets/curriculum/course_catalog.json
  - feature/curriculum/src/main/assets/curriculum/<cohort>/<collegeId>.json
  - feature/curriculum/src/main/assets/curriculum/details/<cohort>/<collegeId>.json
  - feature/curriculum/src/main/assets/curriculum/general_electives/<cohort>.json
  - .local/curriculum-audit.md

Usage:
  python tools/curriculum/build_curriculum_assets.py
  python tools/curriculum/build_curriculum_assets.py --verify-only
  python tools/curriculum/build_curriculum_assets.py --add-2023 <original.pdf>
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import html
import json
import re
import shutil
import sys
import zlib
from collections import Counter, defaultdict, deque
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Any

import fitz

ROOT = Path(__file__).resolve().parents[2]
PDF_DIR = ROOT / ".local" / "curriculum-pdfs"
ASSETS_DIR = ROOT / "feature" / "curriculum" / "src" / "main" / "assets" / "curriculum"
AUDIT_PATH = ROOT / ".local" / "curriculum-audit.md"

DATA_VERSION = "2026.12.05.v3"
OFFICIAL_2023_SOURCE = "2023_official"
LEGACY_2023_SOURCE = "2023_contributed"
OFFICIAL_2023_SHA256 = "abc9517af365b6fda56836a9be4531d056fe94699cd3af72f7ea8dc6d720f9cd"
OFFICIAL_2023_PAGES = 754
OFFICIAL_2023_PROGRAMS = 69
OFFICIAL_2023_CHECKED_ON = "2026-12-10"
OFFICIAL_2023_URL = "https://geori.upc.edu.cn/_upload/article/files/a8/88/d8e146c74a7b9439163b389101bc/3503096a-78b6-444e-870c-8c7d310f4195.pdf"
OFFICIAL_2023_NAME_FIXES = {
    # The official PDF text layer renders the plus sign as "1".
    "石油工程（油气1 人工智能实验班）": "石油工程（油气+ 人工智能实验班）",
}
# Totals confirmed against both official editions; see the 2023 import design notes.
ELECTIVE_TOTALS_2023 = {
    ("ocean", "电子信息工程"): "30",
    ("computer", "软件工程"): "32.5",
}
ELECTIVE_TOTAL_NOTE_2023 = "据两份官网版的选修说明核对"
ELECTIVE_NOTE_PENDING = "选修说明与方向要求待核对。"
DIRECTION_NOTE_PENDING_2023 = "部分选修课程的方向归属待核对，详见原文。"
DISCLAIMER = "以教务处最新公开文本及本人教务系统执行计划为准"
GE_SNAPSHOT_NOTICE = "本目录为培养方案配套发布的通识选修参考目录（发布快照），实际每学期开课情况及学分认定以教务系统为准"

COLLEGE_META: dict[str, str] = {
    "geori": "地球科学与技术学院",
    "pe": "石油工程学院",
    "cce": "化学化工学院",
    "cmee": "机电工程学院",
    "cj": "储运与建筑工程学院",
    "mse": "材料科学与工程学院",
    "ne": "石大山能新能源学院",
    "ocean": "海洋与空间信息学院",
    "auto": "控制科学与工程学院",
    "computer": "青岛软件学院、计算机科学与技术学院",
    "sci": "理学院",
    "sem": "经济管理学院",
    "sfs": "外国语学院",
    "shl": "文法学院",
    "marxism": "马克思主义学院",
}

BOOKLET_SPECS_2026: list[dict[str, str]] = [
    {"sourceId": "2026_geori", "collegeId": "geori", "title": "2026级地球科学与技术学院本科培养方案（含本研）"},
    {"sourceId": "2026_pe", "collegeId": "pe", "title": "2026级石油工程学院本科培养方案"},
    {"sourceId": "2026_cce", "collegeId": "cce", "title": "2026级化学化工学院本科培养方案"},
    {"sourceId": "2026_cmee", "collegeId": "cmee", "title": "2026级机电工程学院本科培养方案（含普通班与本研班）"},
    {"sourceId": "2026_cj", "collegeId": "cj", "title": "2026级储运与建筑工程学院培养方案"},
    {"sourceId": "2026_mse", "collegeId": "mse", "title": "2026级材料科学与工程学院本科培养方案"},
    {"sourceId": "2026_ne", "collegeId": "ne", "title": "2026级石大山能新能源学院培养方案（含本研）"},
    {"sourceId": "2026_ocean", "collegeId": "ocean", "title": "2026级海洋与空间信息学院本科培养方案"},
    {"sourceId": "2026_auto", "collegeId": "auto", "title": "2026级控制科学与工程学院本科培养方案"},
    {"sourceId": "2026_computer", "collegeId": "computer", "title": "2026级青岛软件学院、计算机科学与技术学院本科培养方案"},
    {"sourceId": "2026_sci", "collegeId": "sci", "title": "2026级理学院本科培养方案"},
    {"sourceId": "2026_sem", "collegeId": "sem", "title": "2026级经济管理学院本科培养方案"},
    {"sourceId": "2026_sfs", "collegeId": "sfs", "title": "2026级外国语学院本科培养方案"},
    {"sourceId": "2026_shl", "collegeId": "shl", "title": "2026级文法学院本科培养方案"},
]

COURSE_CODE_RE = re.compile(r"(?<![A-Za-z0-9])([A-Z]{2,5}\d{5,11})(?![A-Za-z0-9])")
PAGE_TABLE_CACHE: dict[tuple[str, int], list[tuple[tuple[float, float, float, float], list[list[str | None]]]]] = {}


def cached_page_tables(doc: fitz.Document, pno: int) -> list[tuple[tuple[float, float, float, float], list[list[str | None]]]]:
    key = (str(doc.name) or str(id(doc)), pno)
    if key in PAGE_TABLE_CACHE:
        return PAGE_TABLE_CACHE[key]
    pg = doc[pno - 1]
    txt_compact = (pg.get_text() or "").replace(" ", "")
    if (
        not any(k in txt_compact for k in ("课程编码", "课程类别", "毕业总学分", "培养方向", "总学分", "第二课堂", "选修说明"))
        and not ("分类" in txt_compact and "学分" in txt_compact)
        and not COURSE_CODE_RE.search(txt_compact)
    ):
        PAGE_TABLE_CACHE[key] = []
        return []
    if len(pg.get_drawings()) < 2:
        PAGE_TABLE_CACHE[key] = []
        return []
    res = [(tb.bbox, tb.extract()) for tb in pg.find_tables().tables]
    PAGE_TABLE_CACHE[key] = res
    return res


def clean_text(text: str | None) -> str:
    if not text:
        return ""
    s = (
        text.replace("\xa0", " ")
        .replace("\u3000", " ")
        .replace("\u2002", " ")
        .replace("\u2003", " ")
        .replace("\u2009", " ")
        .replace("\u200b", "")
        .replace("\ufeff", "")
        .replace("\xad", "")
        .replace("\x07", " ")
    )
    # Fix malformed numeric/named HTML entities from PDF text layers (e.g. `& #160；`, `&quot;`)
    s = re.sub(r"&\s*#\s*(\d+)\s*[;；]", lambda m: chr(int(m.group(1))), s)
    s = re.sub(r"&\s*#x\s*([0-9a-fA-F]+)\s*[;；]", lambda m: chr(int(m.group(1), 16)), s)
    s = re.sub(
        r"&\s*(amp|quot|lt|gt|nbsp|apos)\s*[;；]",
        lambda m: html.unescape(f"&{m.group(1).lower()};"),
        s,
        flags=re.I,
    )
    s = s.replace("\xa0", " ")
    return re.sub(r"\s+", " ", s).strip()


def dec_str(d: Decimal | None) -> str | None:
    if d is None:
        return None
    normalized = d.normalize()
    text = format(normalized, "f")
    if "." in text:
        text = text.rstrip("0").rstrip(".")
    return text or "0"


def parse_credit_number(raw: str | None) -> Decimal | None:
    if not raw:
        return None
    s = clean_text(str(raw))
    if not s:
        return None
    m = re.match(r"^(?:[≥>]\s*)?(\d+(?:\.\d+)?)\s*(?:学分|[（(]|$)", s)
    if not m:
        return None
    try:
        return Decimal(m.group(1))
    except InvalidOperation:
        return None


def parse_hours_or_weeks(raw: str | None) -> tuple[str | None, str | None]:
    """Returns `(numeric_hours_str, weeks_text)` cleanly from cells like `32`, `16周`, `3 周`, `516+30周`."""
    if not raw:
        return None, None
    s = clean_text(str(raw))
    if not s or s in ("-", "--", "/"):
        return None, None
    s = re.sub(r"\s*周", "周", s)
    if "周" in s:
        if "+" in s:
            return s, s
        num_m = re.match(r"^(\d+(?:\.\d+)?周)$", s)
        if num_m:
            return None, num_m.group(1)
        return None, s
    m = re.match(r"^(\d+(?:\.\d+)?)$", s)
    if m:
        return dec_str(Decimal(m.group(1))), None
    return s, None


def parse_semesters(raw: str | None) -> list[str]:
    """Parses `1`, `4,5`, `1，2，3`, `1-8`, `S1`, `S1-S3`, `9`, `10` into ordered semester list."""
    if not raw:
        return []
    s = clean_text(str(raw)).upper().replace("，", ",").replace("、", ",").replace(" ", "")
    s = s.replace("—", "-").replace("~", "-")
    result: list[str] = []
    for part in s.split(","):
        if not part:
            continue
        m_range = re.match(r"^(\d+)-(\d+)$", part)
        if m_range:
            a, b = int(m_range.group(1)), int(m_range.group(2))
            if 1 <= a <= b <= 12:
                for x in range(a, b + 1):
                    val = str(x)
                    if val not in result:
                        result.append(val)
                continue
        m_srange = re.match(r"^S(\d+)-S(\d+)$", part)
        if m_srange:
            a, b = int(m_srange.group(1)), int(m_srange.group(2))
            if 1 <= a <= b <= 6:
                for x in range(a, b + 1):
                    val = f"S{x}"
                    if val not in result:
                        result.append(val)
                continue
        if re.match(r"^(?:[1-9]|10|11|12|S[1-4])$", part):
            if part not in result:
                result.append(part)
    return result


INLINE_ASCII_COURSE_TAGS = {
    "python", "java", "c", "c++", "c#", "linux", "matlab", "cad", "autocad", "bim", "ai",
    "gis", "plc", "dsp", "fpga", "eda", "hse", "vba", "web", "sql", "r", "ug", "catia",
    "solidworks", "ansys", "asp", "flacs", "excel", "spss", "verilog", "vhdl", "office",
    "html", "css", "php", "ios", "android",
}


def _is_zh_trailing_tag(inner: str) -> bool:
    t = clean_text(inner).replace(" ", "")
    if not t:
        return False
    tl = t.lower()
    if tl in INLINE_ASCII_COURSE_TAGS:
        return True
    if re.fullmatch(r"\d+(?:-\d+)?", t):
        return True
    if re.fullmatch(r"[A-Za-z](?:\+\+|#)?", t):
        return True
    if re.fullmatch(r"[ⅠⅡⅢⅣⅤⅥIⅰⅱⅲⅳⅴⅵV]{1,4}", t):
        return True
    return False


def split_zh_en_name(raw_name: str) -> tuple[str, str | None]:
    """Splits combined Chinese + English course name cells accurately."""
    s = clean_text(raw_name)
    if not s:
        return "", None
    # Replace PDF font replacement '?' artifacts between ASCII words or trailing CJK
    s = re.sub(r"(?<=[A-Za-z0-9])\?+(?=[A-Za-z0-9])", " ", s)
    s = re.sub(r"\?+$", "", s).strip()
    s = re.sub(r"\s+", " ", s).strip()
    # Collapse spurious spaces inside parentheses: "（ 2-1）" / "（2- 2）" -> "（2-1）" / "（2-2）"
    s = re.sub(r"([（(])\s+", r"\1", s)
    s = re.sub(r"\s+([）)])", r"\1", s)
    s = re.sub(r"(\d)\s*-\s*(\d)", r"\1-\2", s)

    cjk_matches = list(re.finditer(r"[\u4e00-\u9fff]", s))
    if not cjk_matches:
        en_only = re.sub(r"\s+", " ", s).strip()
        words = en_only.split()
        if len(words) >= 4 and len(words) % 2 == 0 and words[: len(words) // 2] == words[len(words) // 2 :]:
            en_only = " ".join(words[: len(words) // 2])
        return en_only, None

    last_cjk_end = cjk_matches[-1].end()
    pos = last_cjk_end
    # Advance past punctuation belonging to the Chinese name (e.g. closing paren "）" of "（双语）", "”", "」", "》")
    while pos < len(s) and s[pos] in ("）", ")", "”", "\"", "」", "』", "》", "】", "：", ":"):
        if s[pos] == "）" and s[:pos].count("（") <= s[:pos].count("）"):
            break
        if s[pos] == ")" and s[:pos].count("(") <= s[:pos].count(")"):
            break
        pos += 1
    # Advance past Chinese-side inline tags like "（4-1）", "（Python）", "（A）", "(C)"
    while pos < len(s):
        m_tag = re.match(r"^\s*([（(]([^（）()]{1,20})[）)])", s[pos:])
        if m_tag and _is_zh_trailing_tag(m_tag.group(2)):
            pos += m_tag.end()
        else:
            break

    zh_raw = s[:pos].rstrip(" ：:")
    en_raw = s[pos:].strip(" ：:·")
    zh = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", zh_raw).strip()

    if en_raw and re.search(r"[A-Za-z]{2,}", en_raw):
        words = re.findall(r"[A-Za-z]+", en_raw)
        stripped_en = en_raw.strip("()（） ").lower()
        if stripped_en not in INLINE_ASCII_COURSE_TAGS and (
            len(words) >= 2 or (len(words) == 1 and len(words[0]) >= 4)
        ):
            en_clean = re.sub(r"\s+", " ", en_raw).strip()
            return zh, en_clean

    zh_full = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", s).strip()
    return zh_full, None


def is_valid_upc_https_url(url: str | None) -> bool:
    if not url:
        return False
    from urllib.parse import urlparse

    p = urlparse(url)
    host = (p.hostname or "").lower()
    return p.scheme == "https" and not p.username and not p.password and (host == "upc.edu.cn" or host.endswith(".upc.edu.cn"))


def parse_toc_lines(doc: fitz.Document, max_toc_pages: int = 8) -> list[tuple[str, int]]:
    """Extracts indented TOC `(title, printed_page)` pairs from printed 目录 pages."""
    entries: list[tuple[str, int]] = []
    started = False
    for pno in range(min(max_toc_pages, doc.page_count)):
        raw_text = doc[pno].get_text()
        page_entries: list[tuple[str, int]] = []
        for line in raw_text.splitlines():
            line_clean = clean_text(line)
            if not line_clean or line_clean in ("目 录", "目录"):
                continue
            m = re.match(r"^(.+?)\s*[·.…\t ]{2,}\s*(\d+)\s*$", line_clean)
            if m:
                title = clean_text(m.group(1)).strip("·.… ")
                pg = int(m.group(2))
                if title and not title.startswith("使用说明") and not title.startswith("关于修订"):
                    page_entries.append((title, pg))
        if page_entries:
            started = True
            entries.extend(page_entries)
        elif started:
            break
    return entries


def detect_offset(doc: fitz.Document, entries: list[tuple[str, int]]) -> int:
    candidates: list[int] = []
    for title, printed_pg in entries[:30]:
        short = re.sub(r"[（(].*", "", title).strip()
        if len(short) < 2:
            continue
        for off in range(-2, 12):
            idx = printed_pg + off - 1
            if 0 <= idx < doc.page_count:
                lines = [clean_text(l) for l in doc[idx].get_text().splitlines()[:12] if clean_text(l)]
                if any(l.replace(" ", "") == title.replace(" ", "") for l in lines):
                    candidates.append(off)
                    break
    if candidates:
        return max(set(candidates), key=candidates.count)
    return 0


def locate_major_start_page(doc: fitz.Document, approx_1based: int, title: str) -> int:
    """Strictly locates the exact physical PDF start page for a major without falling into 大类 intro pages."""
    compact_title = re.sub(r"\s+", "", title)
    short_title = re.sub(r"[（(].*$", "", compact_title).strip()
    is_category = title.endswith("类") and "本研" not in title
    is_benyan = "本研" in title
    lo = max(1, approx_1based - 3)
    hi = min(doc.page_count, approx_1based + 6)

    def page_score(pg: int) -> int:
        raw_lines = [clean_text(l) for l in doc[pg - 1].get_text().splitlines() if clean_text(l)]
        if not raw_lines:
            return -100
        top_text = " ".join(raw_lines[:15])
        if "····" in top_text or "目 录" in top_text:
            return -100
        # Never confuse an adjacent 专业大类简介 page with a concrete major start page
        if not is_category and not is_benyan and ("专业大类简介" in top_text or "学科大类概况" in top_text or "大类培养" in top_text[:120]):
            return -50
        # Never mistake the end of the previous major (e.g. 八、辅修 / 七、拓扑图) for the next major start page
        top3_compact = "".join(raw_lines[:3]).replace(" ", "")
        if any(k in top3_compact for k in ("八、辅修", "七、课程体系拓扑图", "续表")) and not any(
            l.replace(" ", "") == compact_title for l in raw_lines[:6]
        ):
            return -60

        score = 0
        for idx, line in enumerate(raw_lines[:10]):
            lc = line.replace(" ", "")
            if lc == compact_title:
                score += 100 - idx
                break
            if compact_title in lc and len(lc) <= len(compact_title) + 12 and "： " not in line:
                score += 75 - idx
                break
            if short_title and lc == short_title:
                score += 65 - idx
                break
        if "专业代码" in top_text:
            score += 30
        if "一、培养目标" in top_text.replace(" ", "") or "一、专业简介" in top_text.replace(" ", "") or (
            is_benyan and "一、学科大类概况" in top_text.replace(" ", "")
        ):
            score += 20
        return score

    best_pg = max(range(lo, hi + 1), key=page_score)
    if page_score(best_pg) <= 0:
        # Fallback widen slightly forward when offset drifts by a blank page
        for pg in range(max(1, approx_1based), min(doc.page_count, approx_1based + 10) + 1):
            if page_score(pg) > 40:
                return pg
    return best_pg


def infer_major_metadata(span_text: str, title: str, force_benyan: bool) -> dict[str, Any]:
    norm = clean_text(span_text[:2500])
    code_m = re.search(r"专业代码[：:]\s*([0-9A-Za-z]+)", norm)
    years_m = re.search(r"学制[：:]\s*(\d+\s*年)", norm)
    if not years_m:
        benyan_yr = re.search(r"本硕(?:学习)?年限一般为\s*(\d+)\s*年.*?本硕博(?:学习)?年限一般为\s*(\d+)\s*年", norm)
        years_str = f"本硕{benyan_yr.group(1)}年 / 本硕博{benyan_yr.group(2)}年" if benyan_yr else None
    else:
        years_str = years_m.group(1).replace(" ", "")

    degree_m = re.search(r"(?:授予学位(?:类型)?|学位)[：:]\s*([^\s）)；;，,]+学士(?:专业)?学位)", norm)
    if not degree_m:
        degree_m = re.search(r"授予\s*([^\s。；;，,]+学士(?:专业)?学位)", norm)

    if force_benyan or "本研" in title or "本硕" in norm:
        prog_type = "本研一体"
    elif "双学士学位" in title:
        prog_type = "双学士学位"
    elif any(k in title for k in ("实验班", "卓越", "产业学院", "创新班", "拔尖")):
        prog_type = "特色实验班"
    else:
        prog_type = "普通本科"

    return {
        "majorCode": code_m.group(1) if code_m else None,
        "studyYears": years_str,
        "degreeType": degree_m.group(1) if degree_m else None,
        "programType": prog_type,
    }


def normalize_module_label(label: str) -> str:
    s = clean_text(label).replace(" ", "")
    if "通识必修" in s or s == "通识教育必修课程":
        return "通识必修课程"
    if "通识选修" in s or s == "通识教育选修课程":
        return "通识选修课程"
    if "大类基础" in s or "学科大类" in s or "专业大类基础" in s:
        return "大类基础课程"
    if "学科基础" in s:
        return "学科基础课程"
    if "专业基础" in s and "专业必修" not in s and "大类" not in s:
        return "专业基础课程"
    if "专业必修" in s or "专业核心" in s:
        return "专业必修课程"
    if "专业选修" in s or "专业方向" in s:
        return "专业选修课程"
    if "科研训练" in s:
        return "科研训练"
    if "跨学科" in s or "自主发展" in s:
        return "跨学科课程"
    if "第二课堂" in s:
        return "第二课堂"
    if "毕业总学分" in s or "毕业最低学分" in s or "总学分" in s:
        return "毕业总学分"
    if "集中性实践" in s or "集中实践" in s:
        return "集中性实践教学环节"
    if "实践教学" in s:
        return "实践教学（含课内实验）"
    return clean_text(label)


ADDITIVE_MODULE_NAMES = (
    "通识必修课程",
    "通识选修课程",
    "大类基础课程",
    "学科基础课程",
    "专业基础课程",
    "专业必修课程",
    "专业选修课程",
    "科研训练",
    "跨学科课程",
)


def _clean_cjk_spaces(text: str) -> str:
    s = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", clean_text(text))
    return re.sub(r"\s+(?=【)", "", s)


def _parse_benyan_summary(pno: int, tb: list[list[str | None]]) -> dict[str, Any] | None:
    if len(tb) < 3:
        return None
    r0_compact = "".join(clean_text(c).replace(" ", "") for c in tb[0] if c)
    r1_compact = "".join(clean_text(c).replace(" ", "") for c in tb[1] if c)
    if not (("必修" in r0_compact or "培养方向" in r0_compact) and "总学分" in r0_compact and "本科" in r1_compact and "硕士" in r1_compact):
        return None
    benke_cols = [i for i, c in enumerate(tb[1]) if c and clean_text(c) == "本科"]
    if len(benke_cols) < 3:
        return None
    req_col, elec_col, tot_col = benke_cols[0], benke_cols[1], benke_cols[2]
    track_rules: list[str] = []
    directions: list[dict[str, Any]] = []
    parsed_rows: list[tuple[str, Decimal | None, Decimal | None, Decimal | None]] = []
    for row in tb[2:]:
        cells = [clean_text(c) for c in row]
        if not any(cells):
            continue
        direction = _clean_cjk_spaces(cells[0] if req_col > 0 else "") or "本研一体化"
        req_d = parse_credit_number(cells[req_col] if req_col < len(cells) else None)
        elec_d = parse_credit_number(cells[elec_col] if elec_col < len(cells) else None)
        tot_d = parse_credit_number(cells[tot_col] if tot_col < len(cells) else None)
        ms_d = parse_credit_number(cells[tot_col + 1] if tot_col + 1 < len(cells) else None)
        phd_d = parse_credit_number(cells[tot_col + 2] if tot_col + 2 < len(cells) else None)
        parsed_rows.append((direction, req_d, elec_d, tot_d))
        ms_str = f"硕士累计 {dec_str(ms_d)} 学分" if ms_d is not None else ""
        phd_str = f"、博士累计 {dec_str(phd_d)} 学分" if phd_d is not None else ""
        rule = (
            f"{direction}：本科阶段必修 {dec_str(req_d) or '待核对'} + 选修 {dec_str(elec_d) or '待核对'} = 总学分 {dec_str(tot_d) or '待核对'}"
            + (f"（{ms_str}{phd_str}）" if ms_str or phd_str else "")
        )
        track_rules.append(rule)
        directions.append({"code": direction, "name": direction, "note": rule})
    if not parsed_rows:
        return None
    unique_vals = {(r, e, t) for _, r, e, t in parsed_rows}
    _, req0, elec0, tot0 = parsed_rows[0]
    multi_diff = len(unique_vals) > 1
    return {
        "kind": "benyan",
        "summaryPdfPage": pno,
        "graduationMinCredits": dec_str(tot0) if not multi_diff else None,
        "additiveModules": [
            {"name": "本科阶段必修课程", "minCredits": dec_str(req0) if not multi_diff else None},
            {"name": "本科阶段选修课程", "minCredits": dec_str(elec0) if not multi_diff else None},
        ],
        "nonAdditiveStats": [],
        "secondClassroom": None,
        "trackRules": track_rules,
        "directions": directions,
        "multiDirectionMismatch": multi_diff,
    }


def parse_summary_from_tables(
    page_tables: list[tuple[int, list[list[str | None]]]],
    page_text_map: dict[int, str],
) -> dict[str, Any] | None:
    """Parses credit summary table strictly within `[start_pdf_page, end_pdf_page]`."""
    for idx_t, (pno, tb) in enumerate(page_tables):
        if not tb:
            continue
        r0_compact = "".join(clean_text(c).replace(" ", "") for c in tb[0] if c)
        r1_compact = "".join(clean_text(c).replace(" ", "") for c in tb[1] if c) if len(tb) > 1 else ""

        # Check Benyan summary table first (including cross-page split between header row and 本科/硕士 subheader)
        if ("必修" in r0_compact or "培养方向" in r0_compact) and "总学分" in r0_compact:
            candidate_tb = tb
            if ("本科" not in r1_compact or "硕士" not in r1_compact) and idx_t + 1 < len(page_tables):
                npno, ntb = page_tables[idx_t + 1]
                if npno <= pno + 1 and ntb:
                    nr0 = "".join(clean_text(c).replace(" ", "") for c in ntb[0] if c)
                    if "本科" in nr0 and "硕士" in nr0:
                        candidate_tb = [tb[0]] + list(ntb)
            benyan_res = _parse_benyan_summary(pno, candidate_tb)
            if benyan_res is not None:
                return benyan_res

        if len(tb) < 2:
            continue

        # Check 2021-2023 summary table (`分类 | 学分 | 学时 | 备注` with `必修` / `选修` / `毕业要求`)
        if "分类" in r0_compact and "学分" in r0_compact and "学时" in r0_compact and "课程编码" not in r0_compact:
            cred_col = next((i for i, c in enumerate(tb[0]) if c and "学分" in clean_text(c).replace(" ", "")), None)
            if cred_col is not None:
                cur_kind = ""
                req_parts: list[str] = []
                req_sum = Decimal("0")
                elec_sum = Decimal("0")
                has_req = False
                has_elec = False
                grad_total_legacy: Decimal | None = None
                sc_credits_legacy: Decimal | None = None
                sc_rule_legacy: str | None = None
                for row in tb[1:]:
                    cells = [clean_text(c) for c in row]
                    if not any(cells):
                        continue
                    head0 = cells[0].replace(" ", "") if cells else ""
                    if "毕业要求" in head0 or any("需修满" in c for c in cells):
                        req_blob = " ".join(c for c in cells if c)
                        gm = re.search(r"(?:需|须|应)\s*修满[^\n。；]{0,24}?(\d+(?:\.\d+)?)\s*学分", req_blob)
                        if gm:
                            grad_total_legacy = Decimal(gm.group(1))
                        am = re.search(r"自主发展计划[^\n。；]{0,16}?(\d+(?:\.\d+)?)\s*学分", req_blob)
                        if not am:
                            am = re.search(r"第二课堂[^\n。；]{0,16}?(\d+(?:\.\d+)?)\s*学分", req_blob)
                        if am:
                            sc_credits_legacy = Decimal(am.group(1))
                            sc_rule_legacy = f"需取得自主发展计划（第二课堂）{dec_str(sc_credits_legacy)} 学分（不计入毕业总学分）"
                        continue
                    if "必修" in head0:
                        cur_kind = "required"
                    elif "选修" in head0:
                        cur_kind = "elective"
                    sub_lbl = cells[1].replace(" ", "") if len(cells) > 1 else ""
                    val_dec = parse_credit_number(cells[cred_col] if cred_col < len(cells) else None)
                    if cur_kind == "required" and val_dec is not None:
                        has_req = True
                        req_sum += val_dec
                        if sub_lbl and val_dec > 0:
                            req_parts.append(f"{sub_lbl} {dec_str(val_dec)}")
                    elif cur_kind == "elective" and val_dec is not None:
                        has_elec = True
                        elec_sum += val_dec
                if grad_total_legacy is None:
                    gm2 = re.search(r"(?:需|须|应)\s*修满[^\n。；]{0,24}?(\d+(?:\.\d+)?)\s*学分", clean_text(page_text_map.get(pno, "")))
                    if gm2:
                        grad_total_legacy = Decimal(gm2.group(1))
                if has_req or has_elec:
                    legacy_mods: list[dict[str, Any]] = []
                    if has_req:
                        mod_req: dict[str, Any] = {"name": "必修课程", "minCredits": dec_str(req_sum)}
                        if req_parts:
                            mod_req["note"] = "含" + "、".join(req_parts)
                        legacy_mods.append(mod_req)
                    if has_elec:
                        legacy_mods.append({"name": "选修课程", "minCredits": dec_str(elec_sum)})
                    return {
                        "kind": "legacy_2020",
                        "summaryPdfPage": pno,
                        "graduationMinCredits": dec_str(grad_total_legacy),
                        "additiveModules": legacy_mods,
                        "nonAdditiveStats": [],
                        "secondClassroom": (
                            {
                                "minCredits": dec_str(sc_credits_legacy),
                                "includedInTotal": False,
                                "ruleText": sc_rule_legacy or "需按学校自主发展计划/第二课堂要求取得学分（不计入毕业总学分）",
                            }
                            if sc_credits_legacy is not None or sc_rule_legacy is not None
                            else None
                        ),
                        "trackRules": [],
                        "directions": [],
                    }

        # Standard undergraduate table (allow len(tb) >= 2 so split tables like 通识教育 + 专业教育 merge cleanly)
        if not ("学分" in r0_compact and ("课程" in r0_compact or "类别" in r0_compact) and "课程编码" not in r0_compact):
            continue
        credit_col = None
        for idx, cell in enumerate(tb[0]):
            if cell and "学分" in clean_text(cell).replace(" ", "") and "修读" not in clean_text(cell):
                credit_col = idx
                break
        if credit_col is None:
            continue

        row_pairs: list[tuple[list[str], int]] = [([clean_text(c) for c in r], credit_col) for r in tb[1:]]
        def _has_real_grad_row(pairs: list[tuple[list[str], int]]) -> bool:
            for r, _ in pairs:
                rs = "".join(r).replace(" ", "")
                if ("毕业总学分" in rs or "毕业最低学分" in rs) and "不计入毕业总学分" not in rs:
                    return True
            return False

        has_grad_row = _has_real_grad_row(row_pairs)
        if not has_grad_row and idx_t + 1 < len(page_tables):
            npno, ntb = page_tables[idx_t + 1]
            if npno <= pno + 1 and ntb and any(
                k in clean_text(c).replace(" ", "")
                for r in ntb[:8]
                for c in r
                if c
                for k in ("毕业总学分", "毕业最低学分", "第二课堂", "实践教学", "专业必修", "大类基础")
            ):
                nt_r0_compact = "".join(clean_text(c).replace(" ", "") for c in ntb[0] if c)
                is_nt_header = ("课程类别" in nt_r0_compact or ("类别" in nt_r0_compact and "学分" in nt_r0_compact)) and "毕业总学分" not in nt_r0_compact
                nt_col = credit_col
                if is_nt_header:
                    for idx, cell in enumerate(ntb[0]):
                        if cell and "学分" in clean_text(cell).replace(" ", "") and "修读" not in clean_text(cell):
                            nt_col = idx
                            break
                start_nt = 1 if is_nt_header else 0
                for r in ntb[start_nt:]:
                    row_pairs.append(([clean_text(c) for c in r], nt_col))

        if len(row_pairs) < 4 and not _has_real_grad_row(row_pairs):
            continue

        additive_modules: list[dict[str, Any]] = []
        non_additive_stats: list[dict[str, Any]] = []
        second_classroom: dict[str, Any] | None = None
        grad_total: Decimal | None = None
        page_txt = page_text_map.get(pno, "")
        cur_parent: tuple[int, str] | None = None
        parent_sub_rows: dict[str, list[tuple[str, Decimal | None]]] = defaultdict(list)
        direction_sub_rows: dict[str, list[tuple[str, Decimal | None]]] = defaultdict(list)

        for cells, eff_col in row_pairs:
            if not any(cells):
                continue
            head_blob = "".join(cells[:eff_col]).replace(" ", "")
            if "学期" in head_blob:
                break

            row_blob = "".join(cells).replace(" ", "")
            if "不计入毕业总学分" in row_blob and "第二课堂" not in row_blob:
                # Non-additive rows such as 创新训练计划 (学术讲座 / 学科竞赛...)
                lbl_candidates = [c for c in cells[:eff_col] if c]
                lbl_name = _clean_cjk_spaces(lbl_candidates[-1]) if lbl_candidates else ""
                val_raw = cells[eff_col] if eff_col < len(cells) else ""
                if not val_raw:
                    for off in (1, 2, -1):
                        j = eff_col + off
                        if 0 <= j < len(cells) and cells[j] and "%" not in cells[j] and "％" not in cells[j]:
                            val_raw = cells[j]
                            break
                val_d = parse_credit_number(val_raw)
                if lbl_name and val_d is not None:
                    non_additive_stats.append(
                        {
                            "name": lbl_name,
                            "credits": dec_str(val_d),
                            "includedInTotal": False,
                            "note": "不计入毕业总学分",
                        }
                    )
                continue

            # Resolve credit value (also check eff_col+2 / nearby cols for cross-page column-count shifts)
            raw_val = cells[eff_col] if eff_col < len(cells) else ""
            if not raw_val:
                for off in (1, 2, -1):
                    j = eff_col + off
                    if 0 <= j < len(cells) and cells[j] and "%" not in cells[j] and "％" not in cells[j]:
                        if parse_credit_number(cells[j]) is not None or "第二课堂" in head_blob:
                            raw_val = cells[j]
                            break
            val_dec = parse_credit_number(raw_val)

            # Check if any prefix cell identifies a primary summary label
            matched_idx: int | None = None
            matched_label: str | None = None
            for ci in range(min(eff_col, len(cells))):
                if not cells[ci]:
                    continue
                norm_c = normalize_module_label(cells[ci])
                if norm_c in ADDITIVE_MODULE_NAMES or norm_c in (
                    "毕业总学分",
                    "第二课堂",
                    "实践教学（含课内实验）",
                    "集中性实践教学环节",
                ):
                    matched_idx = ci
                    matched_label = norm_c
                    break

            if matched_label in ("毕业总学分", "第二课堂", "实践教学（含课内实验）", "集中性实践教学环节"):
                cur_parent = None
                if matched_label == "毕业总学分":
                    grad_total = val_dec
                    continue
                if matched_label == "第二课堂":
                    sc_val = val_dec
                    rule_txt = raw_val if raw_val else None
                    if sc_val is None:
                        prose_m = re.search(r"第二课堂[^\n。；]*?(?:要求的|取得)\s*(\d+(?:\.\d+)?)\s*学分", clean_text(page_txt))
                        if prose_m:
                            sc_val = Decimal(prose_m.group(1))
                            rule_txt = f"需取得第二课堂 {dec_str(sc_val)} 学分（不计入毕业总学分）"
                    second_classroom = {
                        "minCredits": dec_str(sc_val),
                        "includedInTotal": False,
                        "ruleText": rule_txt or "不计入毕业总学分，按学校《第二课堂成绩单》实施细则审核",
                    }
                    continue
                if val_dec is not None:
                    non_additive_stats.append(
                        {
                            "name": matched_label,
                            "credits": dec_str(val_dec),
                            "includedInTotal": False,
                            "note": "重叠统计口径，不计入毕业总学分加和",
                        }
                    )
                continue

            if matched_label in ADDITIVE_MODULE_NAMES and matched_idx is not None:
                sub_parts = [_clean_cjk_spaces(c) for c in cells[matched_idx + 1 : eff_col] if c]
                if sub_parts:
                    cur_parent = (matched_idx, matched_label)
                    sub_lbl = sub_parts[-1]
                    if "方向" in sub_lbl:
                        direction_sub_rows[matched_label].append((sub_lbl, val_dec))
                    else:
                        parent_sub_rows[matched_label].append((sub_lbl, val_dec))
                    continue
                cur_parent = None
                tail_non_empty = [c for c in cells[eff_col:] if c and c not in ("0%", "0.0%", "0％", "0.0％", "/", "-")]
                if val_dec is None and not raw_val and not tail_non_empty:
                    continue
                additive_modules.append({"name": matched_label, "minCredits": dec_str(val_dec)})
                continue

            # Continuation sub-row under cur_parent (e.g. 数力拔尖班 学科方向基础课程 / 数学方向)
            if cur_parent is not None:
                p_idx, p_name = cur_parent
                if all(not cells[i] for i in range(min(p_idx + 1, len(cells)))):
                    sub_parts = [_clean_cjk_spaces(c) for c in cells[p_idx + 1 : eff_col] if c]
                    if sub_parts:
                        sub_lbl = sub_parts[-1]
                        if "方向" in sub_lbl:
                            direction_sub_rows[p_name].append((sub_lbl, val_dec))
                        else:
                            parent_sub_rows[p_name].append((sub_lbl, val_dec))
                        continue
                cur_parent = None

        # Materialize parent_sub_rows & direction_sub_rows into additive_modules + directions + trackRules
        existing_mod_names = {m["name"] for m in additive_modules}
        for p_name, items in parent_sub_rows.items():
            if p_name in existing_mod_names:
                continue
            vals = [v for _, v in items if v is not None]
            summed = sum(vals, Decimal("0")) if len(vals) == len(items) and vals else None
            note_txt = "含" + "、".join(f"{sl} {dec_str(v)}" for sl, v in items if v is not None) if items else None
            mod_entry: dict[str, Any] = {"name": p_name, "minCredits": dec_str(summed)}
            if note_txt:
                mod_entry["note"] = note_txt
            additive_modules.append(mod_entry)
            existing_mod_names.add(p_name)

        std_directions: list[dict[str, Any]] = []
        std_track_rules: list[str] = []
        multi_dir_mismatch = False
        if direction_sub_rows:
            dir_names_ordered: list[str] = []
            for items in direction_sub_rows.values():
                for sl, _ in items:
                    if sl not in dir_names_ordered:
                        dir_names_ordered.append(sl)
            for p_name, items in direction_sub_rows.items():
                if p_name in existing_mod_names:
                    continue
                vals = [v for _, v in items if v is not None]
                all_eq = len(vals) == len(items) and len(set(vals)) == 1
                if not all_eq:
                    multi_dir_mismatch = True
                note_txt = " · ".join(f"{sl} {dec_str(v) or '待核对'} 学分" for sl, v in items)
                additive_modules.append(
                    {
                        "name": p_name,
                        "minCredits": dec_str(vals[0]) if all_eq and vals else None,
                        "note": note_txt,
                    }
                )
                existing_mod_names.add(p_name)
            for d_name in dir_names_ordered:
                parts = []
                for p_name, items in direction_sub_rows.items():
                    for sl, v in items:
                        if sl == d_name and v is not None:
                            parts.append(f"{p_name} {dec_str(v)}")
                rule_txt = f"{d_name}：{'、'.join(parts)}" if parts else d_name
                std_directions.append({"code": d_name, "name": d_name, "note": rule_txt})
                std_track_rules.append(rule_txt)

        if additive_modules or grad_total is not None:
            if second_classroom is None:
                prose_m = re.search(r"第二课堂[^\n。；]*?(?:要求的|取得)\s*(\d+(?:\.\d+)?)\s*学分", clean_text(page_txt))
                sc_val = Decimal(prose_m.group(1)) if prose_m else None
                second_classroom = {
                    "minCredits": dec_str(sc_val),
                    "includedInTotal": False,
                    "ruleText": (
                        f"需取得第二课堂 {dec_str(sc_val)} 学分（不计入毕业总学分）"
                        if sc_val is not None
                        else "不计入毕业总学分，详见《第二课堂成绩单》实施细则"
                    ),
                }
            return {
                "kind": "standard",
                "summaryPdfPage": pno,
                "graduationMinCredits": dec_str(grad_total),
                "additiveModules": additive_modules,
                "nonAdditiveStats": non_additive_stats,
                "secondClassroom": second_classroom,
                "trackRules": std_track_rules,
                "directions": std_directions,
                "multiDirectionMismatch": multi_dir_mismatch,
            }
    return None


NON_DIRECTION_LABELS = {
    "公共课程",
    "公共课",
    "公共平台课程",
    "通识教育课程",
    "通识教育",
    "通识课程",
    "学科基础课程",
    "学科基础",
    "专业基础类",
    "数理基础类",
    "大类基础课程",
    "大类平台课程",
    "专业课程",
    "专业课",
    "专业选修",
    "专业选修课程",
    "专业选修课",
    "专业必修",
    "专业必修课程",
    "本科课程",
    "研究生课程",
    "不分方向",
    "（不分方向）",
    "(不分方向)",
    "跨方向类",
    "跨学科课程",
    "主方向",
}


def _norm_dir_key(text: str) -> str:
    s = _clean_cjk_spaces(text)
    s = re.sub(r"【[^】]*】", "", s)
    s = re.sub(r"[（()）\s]+", "", s)
    s = re.sub(r"(?:跨学科|方向|类)$", "", s)
    return s


def _resolve_direction_code(raw_dir: str, directions_map: dict[str, dict[str, Any]]) -> str | None:
    """Maps raw 培养方向 text to a real direction in `directions_map`, or None for non-direction placeholders."""
    cleaned = _clean_cjk_spaces(raw_dir)
    if not cleaned or cleaned in NON_DIRECTION_LABELS:
        return None
    if len(directions_map) < 2:
        return None
    if cleaned in directions_map:
        return cleaned
    target_key = _norm_dir_key(cleaned)
    if not target_key:
        return None
    exact_matches = [k for k in directions_map if _norm_dir_key(k) == target_key]
    if len(exact_matches) == 1:
        return exact_matches[0]
    # Handle truncated PDF cell like `信息与通信工程方` or `处理方向`
    stripped_partial = re.sub(r"方$", "", target_key)
    if len(stripped_partial) >= 2:
        partial_matches = [
            k
            for k in directions_map
            if (len(stripped_partial) >= 4 and (_norm_dir_key(k).startswith(stripped_partial) or stripped_partial.startswith(_norm_dir_key(k))))
            or _norm_dir_key(k).endswith(stripped_partial)
        ]
        if len(partial_matches) == 1:
            return partial_matches[0]
    return None if len(stripped_partial) < 4 else cleaned


def classify_category(
    cat_text: str,
    mod_text: str,
    scope: str,
    section_kind: str | None = None,
    dir_col_val: str = "",
    code: str = "",
) -> str:
    if scope == "minor":
        return "minor"
    s = (cat_text + mod_text).replace(" ", "")
    dc = dir_col_val.replace(" ", "")
    if "通识选修" in s or "通识教育选修" in s:
        return "general_elective"
    if "通识" in s or "思政" in s or "基础素养" in s:
        return "general_required"
    if "大类基础" in s or "学科基础" in s or "自然科学基础" in s or "大类平台" in s or "公共平台" in s:
        return "foundation"
    if "专业必修" in s or "专业核心" in s:
        return "major_required"
    if "专业选修" in s:
        return "major_elective"
    if "跨学科" in s or "自主发展" in s or dc == "跨学科课程":
        return "interdisciplinary"
    if "科研训练" in s:
        return "research_training"
    if "集中性实践" in s or "实践环节" in s:
        return "practice"
    # Sub-classifications inside Benyan tables where 课程类别 says 专业课/专业课程/公共课
    if "专业选修" in dc:
        return "major_elective"
    if any(k in dc for k in ("学科基础", "专业基础", "数理基础", "大类", "公共平台")):
        return "foundation"
    if "公共" in s or "公共" in dc:
        return "major_elective" if section_kind == "elective" else "general_required"
    if "专业" in s or "专业" in dc or "方向" in s or "其它环节" in s or section_kind in ("required", "elective"):
        if section_kind == "elective":
            return "major_elective"
        if section_kind == "required":
            return "major_required"
        if len(code) >= 8 and code[7] == "2":
            return "major_elective"
        return "major_required"
    return "other"


def merged_elective_rule(row: list[str | None]) -> str | None:
    """Read a 2023 elective note occupying a single cell across the table."""
    if not row or any(clean_text(cell) for cell in row[1:]):
        return None
    lines = [text for line in (row[0] or "").splitlines() if (text := clean_text(line))]
    if not lines or not lines[0].startswith("选修说明"):
        return None
    lines[0] = lines[0].removeprefix("选修说明").lstrip("：: ")
    return "\n".join(filter(None, lines))


def extract_directions_from_rule(rule_text: str) -> list[dict[str, Any]]:
    """Extracts A–D direction code mappings cleanly from 修读说明 text."""
    found: list[dict[str, Any]] = []
    seen: set[str] = set()

    def add_dir(code: str, raw_name: str) -> None:
        name = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", clean_text(raw_name)).strip("、，,：: ")
        if code not in seen and len(name) >= 2 and name not in ("组", "类", "组为主", "为主"):
            seen.add(code)
            found.append({"code": code, "name": name})

    # Pattern 0: `【A】为声乐主修`
    for m in re.finditer(r"【([A-D])】\s*为\s*([^\s，。；;（(]{2,16})", rule_text):
        add_dir(m.group(1), m.group(2))
    # Pattern 1: `拟在“建筑设计及相关理论”方向拓展的学生以选修A 组为主`
    for m in re.finditer(r"拟在[“\"]([^”\"]{2,22})[”\"]\s*方向[^，。；;]{0,20}?([A-D])\s*(?:组|方向)", rule_text):
        add_dir(m.group(2), m.group(1))
    # Pattern 2: `A 组（油气地质方向）` / `B（新能源方向）`
    for m in re.finditer(r"(?<![A-Za-z])([A-D])\s*(?:组|方向)?\s*[（(]([^）)]{2,24})[）)]", rule_text):
        add_dir(m.group(1), m.group(2))
    # The 2023 guide spells out the direction names before each list of courses.
    for m in re.finditer(r"(?m)^([A-D])\s*([\u4e00-\u9fff]{2,20}方向)\s*[:：]", rule_text):
        add_dir(m.group(1), m.group(2))
    # Pattern 3: `从A 石油工业软件开发、B 工业互联网软件开发、C 智能软件开发、D 可靠性软件开发`
    if not found:
        for m in re.finditer(r"(?<![A-Za-z])([A-D])\s*([\u4e00-\u9fff]{2,14}(?:方向|开发)?)(?=[、，,。；;或\s]|$)", rule_text):
            add_dir(m.group(1), m.group(2))
    # Pattern 4: `A 方向...：...`
    if not found:
        for m in re.finditer(r"(?<![A-Za-z])([A-D])\s*方向[（(:：]?\s*([^）)：:，,。；;\n]{2,20})", rule_text):
            add_dir(m.group(1), m.group(2))
    return found


def apply_official_2023_directions(
    groups: list[dict[str, Any]], elective_sections: list[dict[str, Any]],
) -> tuple[dict[str, dict[str, Any]], bool]:
    # The table column also contains foundation series and common electives.
    # Only named directions and codes corroborated by the plan's rules are filters.
    rule_names: dict[str, set[str]] = defaultdict(set)
    referenced_codes: set[str] = set()
    for section in elective_sections:
        for rule in section["paragraphs"]:
            compact = re.sub(r"\s+", "", rule)
            for match in re.finditer(
                r"拟(?:在|选择)([\u4e00-\u9fff]{2,24}?)(?:方向(?:发展|就业|拓展|强化)|"
                r"(?:方面|领域)(?:发展|拓展|扩展))的学生[^。；;]{0,20}?"
                r"(?:选修|修满)(?:专业方向)?[“\"]?([A-D])(?:[”\"])?(?:组|方向)", compact,
            ):
                rule_names[match[2]].add(match[1])
            for match in re.finditer(
                r"(?:^|[、\n])([A-D])\s*[:：]?\s*([\u4e00-\u9fff]{2,24}方向)(?=\s*[:：、，。；]|中)",
                rule,
            ):
                rule_names[match[1]].add(match[2])
            for match in re.finditer(
                r"([A-D](?:[、，,][A-D])+)(?:[一二两三四个专业]{0,6}方向|"
                r"[一二两三四]{0,1}组中选择一组作为主修方向|为跨学科方向)",
                compact,
            ):
                referenced_codes.update(re.findall(r"[A-D]", match[1]))
            for match in re.finditer(r"([A-D])组为[^；。]{2,24}?方向", compact):
                referenced_codes.add(match[1])

    labels: list[tuple[dict[str, Any], str, str | None, str]] = []
    table_names: dict[str, set[str]] = defaultdict(set)
    for group in groups:
        for course in group["courses"]:
            label = course.pop("_directionLabel", "")
            if not label or label in NON_DIRECTION_LABELS:
                continue
            match = re.fullmatch(r"([A-D])(?:[.:：．、]?([\u4e00-\u9fff][^、，。；]*)?)?", label)
            code, name = (match[1], match[2] or "") if match else (None, label)
            is_common_group = name.endswith(("系列", "公共组", "公共选修", "公共选修课", "公共选修课程", "公选课", "公选课程"))
            is_named_module = name.endswith(("类", "模块")) and code not in rule_names and code not in referenced_codes
            if group["scope"] != "major" or group["category"] == "foundation" or is_common_group or is_named_module:
                code, name = None, ""
            if code and name:
                table_names[code].add(name)
            labels.append((course, label, code, name))

    if len(table_names) < 2:
        table_names = {
            code: names for code, names in table_names.items()
            if code in rule_names or code in referenced_codes or any(name.endswith("方向") for name in names)
        }

    directions: dict[str, dict[str, Any]] = {}
    pending = False
    for course, label, code, name in labels:
        match_code = None
        if code:
            choices = table_names.get(code) or rule_names.get(code, set())
            if len(choices) == 1 and (
                not name or name in choices or any(_norm_dir_key(name) == _norm_dir_key(choice) for choice in choices)
            ):
                match_code = code
                name = next(iter(choices))
            elif code in referenced_codes or choices:
                pending = True
                course["needsReview"] = True
        elif name.endswith("方向"):
            key = _norm_dir_key(name)
            matching = [
                rule_code for rule_code, names in rule_names.items()
                if len(names) == 1 and any(len(_norm_dir_key(item)) >= 4 and key.endswith(_norm_dir_key(item)) for item in names)
            ]
            # Use the table's own full label when prose does not provide a unique alias.
            match_code = matching[0] if len(matching) == 1 and matching[0] not in table_names else name

        note = course.get("note")
        if match_code:
            existing = directions.get(match_code)
            if existing and existing["name"] != name:
                # Distinct full labels can share a generic prose suffix.
                match_code = name
            directions[match_code] = {"code": match_code, "name": name}
            course["directionCodes"] = [match_code]
            label = f"方向：{match_code}"
        course["note"] = " · ".join(filter(None, (note, label)))
    return directions, pending


def extract_core_course_names(doc: fitz.Document, start_pg: int, end_pg: int) -> set[str]:
    """Extracts normalized core course names from `主干学科、专业核心课程` section."""
    names: set[str] = set()
    for pno in range(start_pg, min(end_pg + 1, start_pg + 7)):
        txt = doc[pno - 1].get_text()
        m = re.search(r"专业核心课程[：:]\s*(.+?)(?:\n[三四五六]、|\n（[一二三]）|\n特色课程|$)", txt, re.S)
        if m:
            raw = clean_text(m.group(1))
            for part in re.split(r"[、，,；;。]", raw):
                cleaned = re.sub(r"[（(].*?[）)]", "", part).strip()
                cleaned = re.sub(r"\s+", "", cleaned)
                if 2 <= len(cleaned) <= 24:
                    names.add(cleaned)
    return names


def extract_prose_sections(
    doc: fitz.Document,
    start_pg: int,
    end_pg: int,
    course_table_bboxes: dict[int, list[tuple[float, float, float, float]]],
    directions_from_tables: list[dict[str, Any]],
) -> tuple[list[dict[str, Any]], list[str]]:
    """Extracts clean narrative text sections & core rules outside course table bounding boxes."""
    # Skip graduation-requirement matrix tables (`毕业要求 | 指标点 | 课程`) in prose extraction
    for pno in range(start_pg, min(end_pg + 1, start_pg + 8)):
        pg = doc[pno - 1]
        txt_compact = (pg.get_text() or "").replace(" ", "")
        if "指标点" in txt_compact and "毕业要求" in txt_compact and "课程体系拓扑图" not in txt_compact:
            for tb in pg.find_tables().tables:
                rows = tb.extract()
                if rows and any(clean_text(c) == "指标点" for c in rows[0] if c):
                    course_table_bboxes.setdefault(pno, []).append(tb.bbox)

    lines_with_page: list[tuple[int, str]] = []
    for pno in range(start_pg, end_pg + 1):
        pg = doc[pno - 1]
        rects = [fitz.Rect(b) for b in course_table_bboxes.get(pno, [])]
        # Skip page header/footer margin lines
        for blk in pg.get_text("blocks"):
            x0, y0, x1, y1, txt, *_ = blk
            if y0 < 52 or y1 > pg.rect.height - 42:
                continue
            blk_rect = fitz.Rect(x0, y0, x1, y1)
            # Exclude blocks significantly overlapping extracted course tables
            if any(blk_rect.intersects(r) and (blk_rect & r).get_area() > 0.3 * max(1.0, blk_rect.get_area()) for r in rects):
                continue
            for raw_line in txt.splitlines():
                lc = clean_text(raw_line)
                if not lc or lc in ("续表",):
                    continue
                if re.match(r"^·\s*\d+\s*·$", lc):
                    continue
                lines_with_page.append((pno, lc))

    sections: list[dict[str, Any]] = []
    cur: dict[str, Any] | None = None

    def classify_section(title: str) -> str:
        t = title.replace(" ", "")
        if "培养目标" in t or "简介" in t or "概况" in t or "定位" in t:
            return "objectives"
        if "毕业要求" in t:
            return "graduation_requirements"
        if "主干学科" in t or "核心课程" in t:
            return "core_courses"
        if "特色课程" in t:
            return "featured_courses"
        if "第二课堂" in t:
            return "second_classroom"
        if "辅修" in t:
            return "minor_rules"
        if "拓扑图" in t:
            return "topology_ref"
        if any(k in t for k in ("修读", "学分", "年限", "学制", "分流", "综合素质")):
            return "study_rules"
        return "other"

    def flush_cur() -> None:
        if cur and (cur["paragraphs"] or cur["bullets"] or cur["sectionType"] == "topology_ref"):
            # Merge overly fragmented lines into readable paragraphs
            sections.append(cur)

    for pno, line in lines_with_page:
        # Stop before six/curriculum table section if line is just `六、课程设置` header without prose,
        # while still capturing `七、课程体系拓扑图` & `八、辅修` & any prose rules!
        h_m = re.match(r"^([一二三四五六七八九十]+)\s*、\s*(.+)$", line)
        if h_m and len(line) <= 36:
            heading_title = f"{h_m.group(1)}、{clean_text(h_m.group(2))}"
            sec_type = classify_section(heading_title)
            if "课程设置" in heading_title and "辅修" not in heading_title:
                flush_cur()
                cur = None
                continue
            flush_cur()
            cur = {
                "id": f"sec-{len(sections) + 1}",
                "sectionType": sec_type,
                "title": heading_title,
                "pdfPage": pno,
                "paragraphs": [],
                "bullets": [],
            }
            if sec_type == "topology_ref":
                cur["paragraphs"].append("课程体系拓扑图图片未随包离线存储，点击「核对原文」可跳转到官方 PDF 原页查看完整拓扑结构。")
            continue

        if cur is None:
            continue
        if cur["sectionType"] == "topology_ref":
            # Topology diagram page only contains scattered diagram node fragments — skip noisy diagram labels!
            continue

        # Graduation matrix header lines skipped cleanly
        if line in ("毕业要求", "指标点", "课程"):
            continue
        if re.match(r"^(?:\d+(?:\.\d+)?[.\s、]|（[一二三四五六七八九十\d]+）)", line):
            cur["bullets"].append(line)
        else:
            if cur["bullets"] and not cur["bullets"][-1].endswith(("。", "；", "：", "）", ")")) and len(cur["bullets"][-1]) < 90:
                cur["bullets"][-1] = cur["bullets"][-1] + line
            elif cur["paragraphs"] and not cur["paragraphs"][-1].endswith(("。", "；", "：", "）", ")")) and len(cur["paragraphs"][-1]) < 140:
                cur["paragraphs"][-1] = cur["paragraphs"][-1] + line
            else:
                cur["paragraphs"].append(line)

    flush_cur()
    # Keep prose compact: cap massive bullet repetition and deduplicate
    for sec in sections:
        if len(sec["paragraphs"]) > 20:
            sec["paragraphs"] = sec["paragraphs"][:20]
        if len(sec["bullets"]) > 45:
            sec["bullets"] = sec["bullets"][:45]
    return sections, []


def parse_courses_for_major(
    doc: fitz.Document,
    major_id: str,
    start_pg: int,
    end_pg: int,
    summary_data: dict[str, Any] | None,
    core_names: set[str],
    catalog_entries: dict[str, list[tuple[str, str | None]]],
    elective_sections: list[dict[str, Any]] | None = None,
) -> tuple[list[dict[str, Any]], list[dict[str, Any]], list[dict[str, Any]], dict[int, list[tuple[float, float, float, float]]], bool]:
    """Parses all major/minor/postgrad course groups & offerings using PyMuPDF `find_tables()`."""
    course_bboxes: dict[int, list[tuple[float, float, float, float]]] = {}
    groups_map: dict[tuple[str, str, str], dict[str, Any]] = {}
    directions_map: dict[str, dict[str, Any]] = {}
    conflicts: list[dict[str, Any]] = []

    if summary_data and summary_data.get("directions"):
        for d in summary_data["directions"]:
            directions_map[d["code"]] = dict(d)

    cur_scope = "major"
    cur_cat = ""
    cur_mod = ""
    cur_dir_col_val = ""
    minor_heading_seen = False
    minor_pool_rule: str | None = None
    minor_req_credits: str | None = None
    seq_counter = 0

    active_col_map: dict[str, int] | None = None
    active_ncols: int | None = None
    active_section_kind: str | None = None
    last_offering: dict[str, Any] | None = None
    last_offering_raw_name: str = ""
    last_offering_code: str | None = None

    def get_group(scope: str, title: str, category: str) -> dict[str, Any]:
        key = (scope, title, category)
        if key not in groups_map:
            groups_map[key] = {
                "groupId": f"grp-{len(groups_map) + 1}",
                "title": title,
                "scope": scope,
                "category": category,
                "catalogMode": "shared_general_electives" if category == "general_elective" else "enumerated",
                "pdfPage": start_pg,
                "courses": [],
            }
        return groups_map[key]

    summary_mod_credits: dict[str, str | None] = {}
    # Legacy tables aggregate all required or elective courses across the plan.
    if summary_data and summary_data.get("kind") != "legacy_2020":
        for mod in summary_data.get("additiveModules", []):
            summary_mod_credits[mod["name"]] = mod.get("minCredits")

    for pno in range(start_pg, end_pg + 1):
        pg = doc[pno - 1]
        pg_txt = pg.get_text() or ""
        if cur_scope == "minor" and minor_req_credits is None:
            rule_m = re.search(r"(?:修满|总学分为)[^\n。]{0,18}?(\d+(?:\.\d+)?)\s*学分", clean_text(pg_txt))
            if rule_m:
                minor_req_credits = dec_str(Decimal(rule_m.group(1)))
                minor_pool_rule = f"辅修专业学分要求：{minor_req_credits} 学分"
        if elective_sections is None:
            for extra_rule_m in re.finditer(r"其他修读说明[：:]\s*(.+?)(?:\n续表|\n七、|\n八、|$)", pg_txt, re.S):
                for d_obj in extract_directions_from_rule(clean_text(extra_rule_m.group(1))):
                    directions_map.setdefault(d_obj["code"], d_obj)

        # Track section headings with vertical y-positions so multi-table pages and cross-page
        # continuations receive exact required/elective/minor section context.
        page_events: list[tuple[float, str, str]] = []
        pg_dict = pg.get_text("dict")
        for block in pg_dict.get("blocks", []):
            if block.get("type") != 0:
                continue
            for line in block.get("lines", []):
                y0 = float(line["bbox"][1])
                raw_line = clean_text("".join(sp.get("text", "") for sp in line.get("spans", [])))
                compact_line = raw_line.replace(" ", "")
                if not compact_line:
                    continue
                if re.match(r"^(?:八|九)、辅修学士学位", compact_line):
                    page_events.append((y0, "minor_heading", ""))
                elif re.match(r"^[五六七八九十]+、", compact_line):
                    page_events.append((y0, "major_section", compact_line))
                elif re.match(r"^[（(][一二三四五六七八九十]+[）)]", compact_line) and "学分" not in compact_line:
                    if "必修" in compact_line:
                        page_events.append((y0, "section_kind", "required"))
                    elif "选修" in compact_line:
                        page_events.append((y0, "section_kind", "elective"))
                    else:
                        page_events.append((y0, "section_kind", ""))
        page_events.sort(key=lambda item: item[0])
        ev_idx = 0

        for bbox, rows in sorted(cached_page_tables(doc, pno), key=lambda item: item[0][1]):
            while ev_idx < len(page_events) and page_events[ev_idx][0] <= bbox[1] + 5.0:
                _, ev_type, ev_val = page_events[ev_idx]
                ev_idx += 1
                if ev_type == "minor_heading":
                    cur_scope = "minor"
                    minor_heading_seen = True
                    cur_cat = ""
                    cur_mod = ""
                    cur_dir_col_val = ""
                    active_col_map = None
                    active_ncols = None
                    active_section_kind = None
                    last_offering = None
                    last_offering_raw_name = ""
                    last_offering_code = None
                    if minor_req_credits is None:
                        rule_m = re.search(r"(?:修满|总学分为)[^\n。]{0,18}?(\d+(?:\.\d+)?)\s*学分", clean_text(pg_txt))
                        if rule_m:
                            minor_req_credits = dec_str(Decimal(rule_m.group(1)))
                            minor_pool_rule = f"辅修专业学分要求：{minor_req_credits} 学分"
                elif ev_type == "major_section":
                    active_col_map = None
                    active_ncols = None
                    active_section_kind = None
                    last_offering = None
                    last_offering_raw_name = ""
                    last_offering_code = None
                elif ev_type == "section_kind":
                    active_section_kind = ev_val or None
                    last_offering = None
                    last_offering_raw_name = ""
                    last_offering_code = None

            if not rows:
                continue
            r0_cells = [clean_text(c) for c in rows[0]]
            r1_cells = [clean_text(c) for c in rows[1]] if len(rows) > 1 else []
            r0_str = "".join(r0_cells).replace(" ", "")
            is_header = "课程编码" in r0_str and "课程名称" in r0_str and "学分" in r0_str

            if is_header:
                if len(rows) < 2:
                    continue
                col_map: dict[str, int] = {}
                for ci, cell in enumerate(r0_cells):
                    cc = cell.replace(" ", "")
                    if "课程类别" in cc or "分类" in cc:
                        col_map["cat"] = ci
                    elif "课程模块" in cc or "模块" in cc:
                        col_map["mod"] = ci
                    elif "培养方向" in cc or (elective_sections is not None and cc == "专业方向"):
                        col_map["dir_col"] = ci
                    elif "课程编码" in cc:
                        col_map["code"] = ci
                    elif "课程名称" in cc:
                        col_map["name"] = ci
                    elif cc == "学分":
                        col_map["credits"] = ci
                    elif "课内学时" in cc or "总学时" in cc:
                        col_map["hours_start"] = ci
                    elif "课外学时" in cc:
                        col_map["extra"] = ci
                    elif "课程属性" in cc:
                        col_map["attr"] = ci
                    elif "学期" in cc:
                        col_map["sem"] = ci
                    elif "阶段" in cc:
                        col_map["stage"] = ci
                    elif "备注" in cc:
                        col_map["note"] = ci

                data_start = 1
                if any(h in "".join(r1_cells) for h in ("合计", "讲授", "理论", "实验", "上机", "实践")):
                    data_start = 2
                    for ci, cell in enumerate(r1_cells):
                        cc = cell.replace(" ", "")
                        if cc == "合计":
                            col_map["h_total"] = ci
                        elif cc in ("讲授", "理论"):
                            col_map["h_lec"] = ci
                        elif cc == "实验":
                            col_map["h_lab"] = ci
                        elif cc == "上机":
                            col_map["h_comp"] = ci
                        elif cc == "实践":
                            col_map["h_prac"] = ci
                elif "hours_start" in col_map:
                    col_map["h_total"] = col_map["hours_start"]

                if "code" not in col_map or "name" not in col_map or "credits" not in col_map:
                    continue

                active_col_map = dict(col_map)
                active_ncols = len(rows[0])
                cur_dir_col_val = ""
                last_offering = None
                last_offering_raw_name = ""
                last_offering_code = None
                if minor_heading_seen and "attr" in col_map:
                    cur_scope = "minor"
            else:
                if active_col_map is None or active_ncols is None or len(rows[0]) != active_ncols:
                    continue
                if any(k in r0_str for k in ("课程编码", "课程类别", "课程名称", "课程模块", "毕业总学分", "指标点", "毕业要求", "总学分", "先修课程", "培养目标")):
                    continue
                has_course_content = any(
                    COURSE_CODE_RE.search(clean_text(c))
                    for r in rows
                    for c in r
                ) or any(
                    active_col_map["credits"] < len(r) and parse_credit_number(clean_text(r[active_col_map["credits"]])) is not None
                    for r in rows
                )
                if not has_course_content:
                    continue
                col_map = active_col_map
                data_start = 0

            course_bboxes.setdefault(pno, []).append(bbox)

            for row in rows[data_start:]:
                if elective_sections is not None and merged_elective_rule(row) is not None:
                    last_offering = None
                    continue
                cells = [clean_text(c) for c in row]
                if not any(cells):
                    continue
                row_compact = "".join(cells).replace(" ", "")
                if "课程编码" in row_compact and "课程名称" in row_compact:
                    last_offering = None
                    continue

                code_cell = cells[col_map["code"]] if col_map["code"] < len(cells) else ""
                name_cell = cells[col_map["name"]] if col_map["name"] < len(cells) else ""
                cred_cell = cells[col_map["credits"]] if col_map["credits"] < len(cells) else ""
                sem_cell = cells[col_map["sem"]] if "sem" in col_map and col_map["sem"] < len(cells) else ""
                stage_cell = cells[col_map["stage"]] if "stage" in col_map and col_map["stage"] < len(cells) else ""
                note_cell = cells[col_map["note"]] if "note" in col_map and col_map["note"] < len(cells) else ""
                attr_cell = cells[col_map["attr"]] if "attr" in col_map and col_map["attr"] < len(cells) else ""

                code_compact = code_cell.replace(" ", "")
                if code_compact in ("合计", "小计", "总计"):
                    last_offering = None
                    continue

                code_m = COURSE_CODE_RE.search(code_cell)
                cred_dec = parse_credit_number(cred_cell)
                tot_h_raw = cells[col_map["h_total"]] if "h_total" in col_map and col_map["h_total"] < len(cells) else None
                tot_h_probe, wk_probe = parse_hours_or_weeks(tot_h_raw)
                sems_probe = parse_semesters(sem_cell)
                stage_probe = stage_cell.strip().upper() if stage_cell else ""
                has_cjk_name = any("\u4e00" <= ch <= "\u9fff" for ch in name_cell)

                is_rule_row = code_cell.startswith("修读说明") or (
                    cur_mod
                    and ("通识选修" in cur_mod or "第二课堂" in cur_mod or "跨学科" in cur_mod)
                    and not code_m
                    and cred_dec is None
                )
                is_codeless_course = (
                    not is_rule_row
                    and code_m is None
                    and not code_compact
                    and has_cjk_name
                    and cred_dec is not None
                    and (bool(sems_probe) or stage_probe in ("B", "M", "D") or tot_h_probe is not None or wk_probe is not None)
                )

                # Ignore wrapped partial row fragments (e.g., broken row spanning page break) without clobbering context
                if not is_rule_row and code_m is None and not is_codeless_course:
                    if (
                        last_offering is not None
                        and not code_compact
                        and cred_dec is None
                        and "dir_col" in col_map
                        and col_map["dir_col"] < len(cells)
                        and cells[col_map["dir_col"]]
                    ):
                        val_dir_cont = _clean_cjk_spaces(cells[col_map["dir_col"]]).replace(" ", "")
                        if val_dir_cont and val_dir_cont not in ("合计", "小计", "总计"):
                            combined_dir = f"{cur_dir_col_val}{val_dir_cont}" if cur_dir_col_val and cur_dir_col_val not in val_dir_cont else val_dir_cont
                            cur_dir_col_val = combined_dir
                            if elective_sections is not None:
                                last_offering["_directionLabel"] = combined_dir
                            else:
                                new_dir = _resolve_direction_code(cur_dir_col_val, directions_map)
                                if new_dir:
                                    old_note = last_offering.get("note", "")
                                    kept_parts = [p for p in old_note.split(" · ") if p and not p.startswith("方向：")]
                                    kept_parts.append(f"方向：{new_dir}")
                                    last_offering["note"] = " · ".join(kept_parts)
                    if (
                        last_offering is not None
                        and not code_compact
                        and cred_dec is None
                        and name_cell
                        and name_cell.replace(" ", "") not in ("小计", "合计", "总计", "课程名称")
                    ):
                        combined_raw = f"{last_offering_raw_name} {name_cell}".strip()
                        new_zh, new_en = split_zh_en_name(combined_raw)
                        if new_zh:
                            last_offering_raw_name = combined_raw
                            last_offering["_rawZh"] = new_zh
                            last_offering["_rawEn"] = new_en
                            if last_offering_code and catalog_entries.get(last_offering_code):
                                catalog_entries[last_offering_code][-1] = (new_zh, new_en)
                    continue

                # Update carried category/module/direction only on meaningful course or rule rows
                if "cat" in col_map and col_map["cat"] < len(cells) and cells[col_map["cat"]]:
                    val_cat = _clean_cjk_spaces(cells[col_map["cat"]]).replace(" ", "")
                    if val_cat not in ("合计", "小计", "总计"):
                        cur_cat = val_cat
                if "mod" in col_map and col_map["mod"] < len(cells) and cells[col_map["mod"]]:
                    val_mod = _clean_cjk_spaces(cells[col_map["mod"]]).replace(" ", "")
                    if val_mod not in ("合计", "小计", "总计"):
                        cur_mod = val_mod
                if "dir_col" in col_map and col_map["dir_col"] < len(cells):
                    val_dir = _clean_cjk_spaces(cells[col_map["dir_col"]]).replace(" ", "")
                    explicit_empty = elective_sections is not None and row[col_map["dir_col"]] == ""
                    if explicit_empty or val_dir and val_dir not in ("合计", "小计", "总计", "方向", "向"):
                        cur_dir_col_val = val_dir

                # Check if row is a 修读说明 / rule row inside course table
                if is_rule_row:
                    last_offering = None
                    rule_txt = clean_text(f"{code_cell} {name_cell}").lstrip("修读说明 ")
                    if not rule_txt:
                        continue
                    cat_type = classify_category(cur_cat, cur_mod, cur_scope, section_kind=active_section_kind, dir_col_val=cur_dir_col_val)
                    grp_title = cur_mod or cur_cat or "其他修读说明"
                    grp = get_group("major" if cur_scope != "minor" else "minor", grp_title, cat_type)
                    grp["selectionRule"] = rule_txt
                    grp["pdfPage"] = pno
                    if cat_type == "general_elective" and not cred_cell:
                        m_ge = re.search(r"至少修读\s*(\d+(?:\.\d+)?)\s*学分", rule_txt)
                        if m_ge:
                            grp["minCredits"] = dec_str(Decimal(m_ge.group(1)))
                    elif cat_type == "minor" and not cred_cell:
                        m_minor = re.search(r"(?:总学分为|修满[^\n。]{0,12}?)\s*(\d+(?:\.\d+)?)\s*学分", rule_txt)
                        if m_minor:
                            minor_req_credits = dec_str(Decimal(m_minor.group(1)))
                            grp["minCredits"] = minor_req_credits
                            grp["selectionRule"] = rule_txt
                    elif parse_credit_number(cred_cell) is not None:
                        grp["minCredits"] = dec_str(parse_credit_number(cred_cell))
                    if elective_sections is None:
                        for d_obj in extract_directions_from_rule(rule_txt):
                            directions_map.setdefault(d_obj["code"], d_obj)
                    if cat_type == "major_elective":
                        m_min = re.search(
                            r"(?:专业选修(?:课程)?(?:要求)?(?:至少|不少于|需)?(?:修读|修满|取得)|(?:^|[）)1.、\s])(?:至少|不少于)(?:修读|修满|取得))\s*(\d+(?:\.\d+)?)\s*学分\s*(?:专业选修)?",
                            rule_txt,
                        )
                        if m_min and ("专业选修" in rule_txt or "本专业选修" in rule_txt):
                            prefix_snippet = rule_txt[max(0, m_min.start() - 18) : m_min.start()]
                            if not any(k in prefix_snippet for k in ("方向", "组", "前沿", "其中")):
                                detail_min = dec_str(Decimal(m_min.group(1)))
                                grp["minCredits"] = detail_min
                                sum_val = summary_mod_credits.get("专业选修课程")
                                if sum_val and detail_min and Decimal(sum_val) != Decimal(detail_min):
                                    conflicts.append(
                                        {
                                            "moduleName": "专业选修课程",
                                            "summaryValue": sum_val,
                                            "summaryPdfPage": summary_data.get("summaryPdfPage") if summary_data else start_pg,
                                            "detailValue": detail_min,
                                            "detailPdfPage": pno,
                                            "description": f"学分汇总表列为 {sum_val} 学分，而课程表修读说明要求至少修读 {detail_min} 学分（保留两处原文待核对）",
                                        }
                                    )
                    continue

                code = code_m.group(1) if code_m else None
                extra_code_note = clean_text(code_cell.replace(code, "")) .strip(" ：:()（）") if code else ""
                zh_name, en_name = split_zh_en_name(name_cell)
                if not zh_name:
                    continue

                seq_counter += 1
                if code:
                    catalog_entries[code].append((zh_name, en_name))

                stage_val = stage_probe if stage_probe in ("B", "M", "D") else None

                eff_scope = cur_scope
                if stage_val in ("M", "D"):
                    eff_scope = "postgrad"

                cat_type = classify_category(
                    cur_cat,
                    cur_mod,
                    eff_scope,
                    section_kind=active_section_kind,
                    dir_col_val=cur_dir_col_val,
                    code=code or "",
                )
                if eff_scope == "postgrad":
                    sub_lbl = (cur_mod or cur_cat or "贯通").replace("课程", "")
                    grp_title = f"本研硕博阶段（{sub_lbl}）"
                elif eff_scope == "minor":
                    grp_title = "辅修学士学位课程"
                else:
                    if not cur_mod and (cur_cat in ("专业课", "专业课程", "专业公共课程") or cur_cat.endswith("方向")):
                        if cat_type == "major_elective":
                            grp_title = "专业选修课程"
                        elif cat_type == "major_required":
                            grp_title = "专业必修课程"
                        elif cat_type == "general_required":
                            grp_title = "公共必修课程"
                        elif cat_type == "general_elective":
                            grp_title = "公共选修课程"
                        else:
                            grp_title = cur_cat or "主修课程"
                    elif not cur_mod and cur_cat in ("公共课", "公共课程"):
                        grp_title = "公共选修课程" if cat_type == "general_elective" else "公共必修课程"
                    else:
                        grp_title = cur_mod or cur_cat or "主修课程"

                grp = get_group(eff_scope, grp_title, cat_type)
                if eff_scope == "minor" and minor_req_credits and "minCredits" not in grp:
                    grp["minCredits"] = minor_req_credits
                if eff_scope == "minor" and minor_pool_rule and "selectionRule" not in grp:
                    grp["selectionRule"] = minor_pool_rule
                if eff_scope == "major" and "minCredits" not in grp:
                    for mod_key, mod_val in summary_mod_credits.items():
                        if mod_key.replace("课程", "") in grp_title.replace("课程", "") and mod_val is not None:
                            grp["minCredits"] = mod_val
                            break

                tot_h, wk_tot = tot_h_probe, wk_probe
                lec_h, _ = parse_hours_or_weeks(cells[col_map["h_lec"]] if "h_lec" in col_map and col_map["h_lec"] < len(cells) else None)
                lab_h, _ = parse_hours_or_weeks(cells[col_map["h_lab"]] if "h_lab" in col_map and col_map["h_lab"] < len(cells) else None)
                comp_h, _ = parse_hours_or_weeks(cells[col_map["h_comp"]] if "h_comp" in col_map and col_map["h_comp"] < len(cells) else None)
                prac_h, wk_prac = parse_hours_or_weeks(cells[col_map["h_prac"]] if "h_prac" in col_map and col_map["h_prac"] < len(cells) else None)
                ext_h, _ = parse_hours_or_weeks(cells[col_map["extra"]] if "extra" in col_map and col_map["extra"] < len(cells) else None)

                weeks_text = wk_tot or wk_prac
                is_practice = bool(weeks_text) or cat_type == "practice" or any(
                    k in zh_name for k in ("实习", "毕业设计", "毕业论文", "课程设计", "实训", "军事技能", "社会实践")
                )

                norm_zh_no_paren = re.sub(r"[（(].*?[）)]", "", zh_name).replace(" ", "")
                is_core = norm_zh_no_paren in core_names

                is_required = True
                if attr_cell:
                    is_required = "选" not in attr_cell
                elif elective_sections is not None and cat_type == "foundation" and active_section_kind == "elective":
                    is_required = False
                elif cat_type in ("general_elective", "major_elective", "interdisciplinary"):
                    is_required = False
                elif cat_type in ("general_required", "foundation", "major_required"):
                    is_required = True
                elif active_section_kind == "elective":
                    is_required = False
                elif active_section_kind == "required":
                    is_required = True
                elif code and len(code) >= 8 and code[7] == "2":
                    # UPC course coding convention index 7 (8th char): 1=必修, 2=选修
                    is_required = False

                dir_codes: list[str] = []
                resolved_dir = None
                if elective_sections is None:
                    if note_cell:
                        for dm in re.finditer(r"(?<![A-Za-z])([A-D])(?![A-Za-z])", note_cell):
                            if dm.group(1) not in dir_codes:
                                dir_codes.append(dm.group(1))
                    resolved_dir = _resolve_direction_code(cur_dir_col_val, directions_map)
                    if not resolved_dir and cur_cat.endswith("方向"):
                        resolved_dir = _resolve_direction_code(cur_cat, directions_map)

                notes_parts: list[str] = []
                if extra_code_note:
                    notes_parts.append(f"编码格附注：{extra_code_note}")
                if note_cell and note_cell not in dir_codes:
                    notes_parts.append(note_cell)
                if resolved_dir:
                    notes_parts.append(f"方向：{resolved_dir}")

                offering: dict[str, Any] = {
                    "offeringId": f"c{seq_counter}",
                    "_rawZh": zh_name,
                    "_rawEn": en_name,
                    "pdfPage": pno,
                }
                if code is not None:
                    offering["courseCode"] = code
                if sems_probe:
                    offering["semesters"] = sems_probe
                if not is_required:
                    offering["required"] = False
                if is_practice:
                    offering["isPractice"] = True
                if is_core:
                    offering["isCore"] = True
                if dir_codes:
                    offering["directionCodes"] = dir_codes
                if elective_sections is not None and cur_dir_col_val:
                    offering["_directionLabel"] = cur_dir_col_val
                if extra_code_note or (cred_dec is None):
                    offering["needsReview"] = True
                if cred_dec is not None:
                    offering["credits"] = dec_str(cred_dec)
                if tot_h is not None:
                    offering["totalHours"] = tot_h
                if lec_h is not None and lec_h != "0":
                    offering["lectureHours"] = lec_h
                if lab_h is not None and lab_h != "0":
                    offering["labHours"] = lab_h
                if comp_h is not None and comp_h != "0":
                    offering["computerHours"] = comp_h
                if prac_h is not None and prac_h != "0":
                    offering["practiceHours"] = prac_h
                if ext_h is not None and ext_h != "0":
                    offering["extraHours"] = ext_h
                if weeks_text is not None:
                    offering["weeksText"] = weeks_text
                if sem_cell and sem_cell != ",".join(sems_probe):
                    offering["semesterRaw"] = sem_cell
                if stage_val:
                    offering["stage"] = stage_val
                if notes_parts:
                    offering["note"] = " · ".join(notes_parts)

                grp["courses"].append(offering)
                last_offering = offering
                last_offering_raw_name = name_cell
                last_offering_code = code

    # Ensure 通识选修课程 group always exists for regular undergraduate majors even if listed in summary without explicit table row
    has_ge_group = any(g["category"] == "general_elective" for g in groups_map.values())
    if not has_ge_group and summary_mod_credits.get("通识选修课程"):
        ge_grp = get_group("major", "通识选修课程", "general_elective")
        ge_grp["minCredits"] = summary_mod_credits["通识选修课程"]
        ge_grp["selectionRule"] = "请点击展开本年级公开通识选修参考目录；非艺术类学生需含不少于 2 学分艺术类课程。"

    for g in groups_map.values():
        if g["scope"] == "minor":
            if minor_req_credits and "minCredits" not in g:
                g["minCredits"] = minor_req_credits
            if minor_pool_rule and "selectionRule" not in g:
                g["selectionRule"] = minor_pool_rule
    groups = list(groups_map.values())
    direction_pending = False
    if elective_sections is not None:
        directions_map, direction_pending = apply_official_2023_directions(groups, elective_sections)
    directions = sorted(directions_map.values(), key=lambda x: x["code"])
    return groups, directions, conflicts, course_bboxes, direction_pending


def parse_general_electives_pdf(
    pdf_path: Path,
    page_range: range,
    cohort: str,
    source_id: str,
    source_title: str,
    official_url: str | None,
    checked_on: str,
) -> dict[str, Any]:
    """Extracts a cohort's general-elective tables from its source edition."""
    doc = fitz.open(str(pdf_path))
    if cohort in ("2021", "2022", "2023"):
        modules_order = [
            ("人文艺术与哲学素养", "mod-1"),
            ("社会科学与创新创业", "mod-2"),
            ("国际交流与全球视野", "mod-3"),
            ("科学素养与工程技术", "mod-4"),
            ("身心健康与职业发展", "mod-5"),
            ("其他通识选修课程", "mod-other"),
        ]
    else:
        modules_order = [
            ("哲学与现代社会文明", "mod-1"),
            ("人文艺术与文化传承", "mod-2"),
            ("全球视野与思维表达", "mod-3"),
            ("科学精神与工程素养", "mod-4"),
            ("绿色发展与生态文明", "mod-5"),
            ("其他通识选修课程", "mod-other"),
        ]
    modules_map: dict[str, list[dict[str, Any]]] = {name: [] for name, _ in modules_order}
    current_mod = modules_order[0][0]
    seen_codes: set[tuple[str, str]] = set()

    for pno in page_range:
        if pno < 1 or pno > doc.page_count:
            continue
        pg = doc[pno - 1]
        if cohort == "2023":
            lines = (
                (line["bbox"][1], "".join(span["text"] for span in line["spans"]))
                for block in pg.get_text("dict")["blocks"]
                for line in block.get("lines", [])
            )
        else:
            lines = ((-1, line) for line in pg.get_text().splitlines())
        headings = deque(sorted(
            ((y, name) for y, line in lines for name, _ in modules_order[:-1]
             if re.match(rf"^[一二三四五六七八九十]+、\s*{name}", clean_text(line))),
            key=lambda heading: heading[0],
        ))

        tables = pg.find_tables().tables
        if cohort == "2023":
            tables = sorted(tables, key=lambda table: table.bbox[1])
        for tb in tables:
            while headings and headings[0][0] < tb.bbox[1]:
                _, current_mod = headings.popleft()
            for row in tb.extract():
                cells = [clean_text(c) for c in row]
                if not cells or not COURSE_CODE_RE.search(cells[0]):
                    continue
                code = COURSE_CODE_RE.search(cells[0]).group(1)
                cname = clean_text(cells[1]) if len(cells) > 1 else ""
                cname = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", cname)
                if not cname:
                    continue
                cred = dec_str(parse_credit_number(cells[2] if len(cells) > 2 else None))
                tot_h, wk = parse_hours_or_weeks(cells[3] if len(cells) > 3 else None)
                sem = clean_text(cells[8]) if len(cells) > 8 else ""
                note_cells = [clean_text(cells[i]) for i in range(9, len(cells)) if clean_text(cells[i])]
                note = note_cells[0] if note_cells else ""
                jwc_note = note_cells[1] if len(note_cells) > 1 else ""

                # Resolve module accurately using `【24 级及以后：...】` tag if present in jwc_note
                assigned_mod = current_mod
                for mod_name, _ in modules_order[:-1]:
                    if mod_name in jwc_note:
                        assigned_mod = mod_name
                        break
                key = (assigned_mod if cohort == "2023" else "", code)
                if key in seen_codes:
                    continue
                seen_codes.add(key)
                is_core20 = "核心课程 2.0" in note or "核心课程2.0" in note or "核心2.0" in jwc_note or "核心课程" in note
                entry: dict[str, Any] = {
                    "courseCode": code,
                    "courseName": cname,
                    "pdfPage": pno,
                }
                if is_core20:
                    entry["isCore20"] = True
                if cred is not None:
                    entry["credits"] = cred
                if tot_h is not None:
                    entry["totalHours"] = tot_h
                elif wk is not None:
                    entry["weeksText"] = wk
                if sem:
                    entry["semesterRaw"] = sem
                public_note = " · ".join(note_cells) if cohort == "2023" else note
                if public_note:
                    entry["note"] = public_note
                modules_map[assigned_mod].append(entry)
        if headings:
            _, current_mod = headings[-1]

    doc.close()
    modules_list = [
        {"moduleId": mid, "moduleName": mname, "courses": modules_map[mname]}
        for mname, mid in modules_order
        if modules_map[mname] or (cohort == "2023" and mid != "mod-other")
    ]
    return {
        "schemaVersion": 2,
        "cohort": cohort,
        "sourceId": source_id,
        "sourceTitle": source_title,
        "officialUrl": official_url,
        "checkedOn": checked_on,
        "snapshotNotice": GE_SNAPSHOT_NOTICE,
        "modules": modules_list,
    }


def make_major_id(cohort: str, college_id: str, major_name: str, seq: int) -> str:
    h = hashlib.sha1(f"{cohort}|{college_id}|{major_name}|{seq}".encode("utf-8")).hexdigest()[:8]
    return f"{cohort}-{college_id}-{h}"


def verify_major_conservation(
    parsed: dict[str, Any] | None,
    course_groups: list[dict[str, Any]],
    conflicts: list[dict[str, Any]],
) -> tuple[str, str | None]:
    if conflicts:
        return "needs_review", conflicts[0]["description"]
    if parsed is None:
        return "needs_review", "未在对应页区间识别到标准学分汇总表，请打开官方 PDF 核对原文"
    if parsed.get("multiDirectionMismatch"):
        return "needs_review", "本研一体方案包含多个不同学分标准的方向，请查看各方向规则或打开官方 PDF"
    grad_raw = parsed.get("graduationMinCredits")
    if not grad_raw:
        return "needs_review", "培养方案未给出单一毕业最低总学分或暂缺，需人工核对"
    grad_dec = Decimal(grad_raw)
    modules = parsed.get("additiveModules", [])
    if not modules:
        return "needs_review", "未提取到加和课程模块明细"
    mod_vals: list[Decimal] = []
    for mod in modules:
        v = mod.get("minCredits")
        if v is None:
            return "needs_review", f"模块「{mod.get('name')}」缺少明确学分数值，需人工核对"
        mod_vals.append(Decimal(v))
    mod_sum = sum(mod_vals, Decimal("0"))
    if mod_sum != grad_dec:
        return (
            "needs_review",
            f"模块加和 {dec_str(mod_sum)} 学分与表列毕业总学分 {dec_str(grad_dec)} 学分不一致，保留原文待核对",
        )
    return "verified", None


def apply_elective_rule_credit(
    parsed: dict[str, Any] | None,
    sections: list[dict[str, Any]] | None,
) -> None:
    """Fold a prose elective requirement into the additive modules when it closes the gap."""
    if not parsed or not sections:
        return
    grad_raw = parsed.get("graduationMinCredits")
    if not grad_raw:
        return
    modules = parsed.get("additiveModules") or []
    if any(
        "选修" in str(m.get("name", ""))
        and (parse_credit_number(m.get("minCredits")) or Decimal(0)) > 0
        for m in modules
    ):
        return
    values = [parse_credit_number(m.get("minCredits")) for m in modules]
    if not values or any(v is None for v in values):
        return
    rule_text = "\n".join(
        "\n".join(s.get("paragraphs", []))
        for s in sections
        if s.get("sectionType") == "study_rules"
    )
    match = re.search(r"选修课程要求修满\s*(\d+(?:\.\d+)?)\s*学分", rule_text)
    if not match:
        return
    rule_credits = Decimal(match.group(1))
    if sum(values, Decimal("0")) + rule_credits != Decimal(grad_raw):
        return
    modules.append({
        "name": "选修课程",
        "minCredits": dec_str(rule_credits),
        "note": "按选修说明要求",
    })


def parse_major_complete(
    doc: fitz.Document,
    cohort: str,
    college_id: str,
    major_name: str,
    start_pdf_page: int,
    end_pdf_page: int,
    printed_page: int | None,
    source_id: str,
    seq: int,
    catalog_entries: dict[str, list[tuple[str, str | None]]],
    force_benyan: bool = False,
) -> tuple[dict[str, Any], dict[str, Any]]:
    span_end = min(doc.page_count, max(start_pdf_page, end_pdf_page))
    span_text = "\n".join(doc[p - 1].get_text() for p in range(start_pdf_page, min(span_end + 1, start_pdf_page + 4)))
    meta = infer_major_metadata(span_text, major_name, force_benyan)

    # Extract tables strictly inside `[start_pdf_page, span_end]` (fixes v1 cross-major bleed!)
    summary_page_tables: list[tuple[int, list[list[str | None]]]] = []
    page_text_map: dict[int, str] = {}
    for pno in range(start_pdf_page, min(span_end + 1, start_pdf_page + 12)):
        pg = doc[pno - 1]
        txt = pg.get_text() or ""
        page_text_map[pno] = txt
        txt_compact = txt.replace(" ", "")
        if not any(k in txt_compact for k in ("课程类别", "毕业总学分", "培养方向", "总学分", "第二课堂")) and not ("分类" in txt_compact and "学分" in txt_compact):
            continue
        for _bbox, rows in cached_page_tables(doc, pno):
            summary_page_tables.append((pno, rows))

    summary_parsed = parse_summary_from_tables(summary_page_tables, page_text_map)
    if cohort == "2023" and summary_parsed and summary_parsed["kind"] == "legacy_2020":
        elective_total = ELECTIVE_TOTALS_2023.get((college_id, major_name))
        if elective_total is not None:
            modules = summary_parsed["additiveModules"]
            elective = next((module for module in modules if module["name"] == "选修课程"), None)
            if elective is None:
                elective = {"name": "选修课程"}
                modules.append(elective)
            elective["minCredits"] = elective_total
            elective["note"] = ELECTIVE_TOTAL_NOTE_2023
    major_id = make_major_id(cohort, college_id, major_name, seq)
    core_names = extract_core_course_names(doc, start_pdf_page, span_end)

    elective_sections = None
    if source_id == OFFICIAL_2023_SOURCE:
        elective_sections = []
        for pno in range(start_pdf_page, span_end + 1):
            for _, rows in cached_page_tables(doc, pno):
                for row in rows:
                    rule = merged_elective_rule(row)
                    if rule:
                        elective_sections.append({
                            "id": f"elective-rule-{len(elective_sections) + 1}",
                            "sectionType": "study_rules",
                            "title": "选修说明",
                            "pdfPage": pno,
                            "paragraphs": [rule],
                        })

    apply_elective_rule_credit(summary_parsed, elective_sections)

    course_groups, directions, conflicts, course_bboxes, direction_pending = parse_courses_for_major(
        doc=doc,
        major_id=major_id,
        start_pg=start_pdf_page,
        end_pg=span_end,
        summary_data=summary_parsed,
        core_names=core_names,
        catalog_entries=catalog_entries,
        elective_sections=elective_sections,
    )
    prose_sections, _ = extract_prose_sections(doc, start_pdf_page, span_end, course_bboxes, directions)
    prose_sections.extend(elective_sections or [])

    notes: list[str] = []
    if meta["programType"] == "本研一体":
        notes.append("本研一体方案仅将本科阶段学分计入本科毕业口径，硕/博阶段课程与要求单列展示")
    elective_rules_pending = elective_sections == [] and (
        any(g["scope"] == "major" and g["category"] in ("major_elective", "general_elective") for g in course_groups)
        or any(
            "选修" in m["name"] and (parse_credit_number(m.get("minCredits")) or Decimal(0)) > 0
            for m in (summary_parsed or {}).get("additiveModules", [])
        )
    )

    status, ver_note = verify_major_conservation(summary_parsed, course_groups, conflicts)

    # Count major enumerated courses across groups (scope == "major")
    major_course_count = sum(len(g["courses"]) for g in course_groups if g["scope"] == "major")
    all_course_count = sum(len(g["courses"]) for g in course_groups)
    if all_course_count == 0 and not prose_sections:
        detail_status = "summary_only"
    elif all_course_count == 0 or conflicts or ver_note or elective_rules_pending or direction_pending:
        detail_status = "partial"
    else:
        detail_status = "complete"

    detail_ref = f"details/{cohort}/{college_id}.json"

    summary_obj: dict[str, Any] = {
        "majorId": major_id,
        "majorName": major_name,
        "programType": meta["programType"],
        "verificationStatus": status,
        "additiveModules": summary_parsed["additiveModules"] if summary_parsed else [],
        "nonAdditiveStats": summary_parsed["nonAdditiveStats"] if summary_parsed else [],
        "trackRules": summary_parsed["trackRules"] if summary_parsed else [],
        "sourceId": source_id,
        "pdfPage": start_pdf_page,
        "startPdfPage": start_pdf_page,
        "endPdfPage": span_end,
        "detailRef": detail_ref,
        "detailStatus": detail_status,
        "courseCount": major_course_count,
        "notes": notes,
    }
    if meta["majorCode"]:
        summary_obj["majorCode"] = meta["majorCode"]
    if meta["degreeType"]:
        summary_obj["degreeType"] = meta["degreeType"]
    if meta["studyYears"]:
        summary_obj["studyYears"] = meta["studyYears"]
    if summary_parsed and summary_parsed.get("graduationMinCredits") is not None:
        summary_obj["graduationMinCredits"] = summary_parsed["graduationMinCredits"]
    if summary_parsed and summary_parsed.get("secondClassroom") is not None:
        summary_obj["secondClassroom"] = summary_parsed["secondClassroom"]
    if ver_note:
        summary_obj["verificationNote"] = ver_note
    if printed_page is not None:
        summary_obj["printedPage"] = printed_page

    detail_notes = notes.copy()
    if elective_rules_pending:
        detail_notes.append(ELECTIVE_NOTE_PENDING)
    if direction_pending:
        detail_notes.append(DIRECTION_NOTE_PENDING_2023)
    detail_obj: dict[str, Any] = {
        "majorId": major_id,
        "sourceId": source_id,
        "startPdfPage": start_pdf_page,
        "endPdfPage": span_end,
        "detailStatus": detail_status,
        "detailNotes": detail_notes,
        "sections": prose_sections,
        "directions": directions,
        "courseGroups": course_groups,
        "conflicts": conflicts,
    }
    return summary_obj, detail_obj


def parse_handbook_pdf(
    cohort: str,
    source_id: str,
    catalog_entries: dict[str, list[tuple[str, str | None]]],
    existing_seq: dict[str, int] | None = None,
) -> tuple[dict[str, list[dict[str, Any]]], dict[str, list[dict[str, Any]]]]:
    pdf_path = PDF_DIR / f"{source_id}.pdf"
    if not pdf_path.exists():
        return {}, {}
    doc = fitz.open(str(pdf_path))
    toc_entries = parse_toc_lines(doc, max_toc_pages=8)
    offset = detect_offset(doc, toc_entries)

    college_name_to_id = {v: k for k, v in COLLEGE_META.items()}
    college_name_to_id["经济与管理学院"] = "sem"
    college_name_to_id["新能源学院"] = "ne"
    college_name_to_id["化学工程学院"] = "cce"

    current_cid: str | None = None
    items_with_pages: list[tuple[str, str, int, int]] = []
    # Also record exact start pages of college sections & 大类 headers so previous major ends cleanly!
    all_boundaries: list[int] = []

    for title, printed_pg in toc_entries:
        if "一览表" in title or "细则" in title or "通识教育选修课程" in title or "本科专业设置" in title or "自主发展计划" in title:
            continue
        if title in college_name_to_id:
            current_cid = college_name_to_id[title]
            all_boundaries.append(printed_pg + offset)
            continue
        if current_cid is None:
            continue
        pdf_pg = locate_major_start_page(doc, printed_pg + offset, title)
        items_with_pages.append((current_cid, title, printed_pg, pdf_pg))
        all_boundaries.append(pdf_pg)

    all_boundaries_sorted = sorted(set(all_boundaries))

    by_col_summary: dict[str, list[dict[str, Any]]] = {}
    by_col_detail: dict[str, list[dict[str, Any]]] = {}

    for idx, (cid, title, printed_pg, start_pg) in enumerate(items_with_pages):
        # Skip 大类简介 banners unless they actually contain a credit summary table
        next_boundary = next((b for b in all_boundaries_sorted if b > start_pg), doc.page_count + 1)
        end_pg = min(doc.page_count, max(start_pg, next_boundary - 1))

        if (title.endswith("类") or "类（" in title) and "实验班" not in title and "本研" not in title and "拔尖" not in title:
            has_credit_table = any(
                any(k in (doc[p - 1].get_text() or "").replace(" ", "") for k in ("毕业总学分", "课程类别", "毕业要求", "分类"))
                for p in range(start_pg, min(end_pg, start_pg + 4) + 1)
            )
            if not has_credit_table:
                continue

        summaries = by_col_summary.setdefault(cid, [])
        details = by_col_detail.setdefault(cid, [])
        base_seq = existing_seq.get(cid, 0) if existing_seq else 0
        s_obj, d_obj = parse_major_complete(
            doc=doc,
            cohort=cohort,
            college_id=cid,
            major_name=title,
            start_pdf_page=start_pg,
            end_pdf_page=end_pg,
            printed_page=printed_pg,
            source_id=source_id,
            seq=base_seq + len(summaries) + 1,
            catalog_entries=catalog_entries,
        )
        summaries.append(s_obj)
        details.append(d_obj)

    PAGE_TABLE_CACHE.clear()
    doc.close()
    print(f"[{source_id}] Parsed {len(by_col_summary)} colleges.")
    return by_col_summary, by_col_detail


# Reviewed source identity → exact title, college and previously published ID.
# The ID is deliberately independent of current college and output ordering.
BENYAN_PROGRAMS: dict[tuple[str, int], tuple[str, str, str]] = {
    ('2024_benyan', 3): ('油气地学类（未来）本研一体班', 'geori', '2024-geori-997f6ce3'),
    ('2024_benyan', 18): ('地学拔尖基地班本研一体班', 'geori', '2024-geori-8ca1b785'),
    ('2024_benyan', 28): ('石油工程类（未来）本研一体班', 'pe', '2024-pe-4018abbe'),
    ('2024_benyan', 47): ('化学化工类本研一体班', 'cce', '2024-cce-01e0df59'),
    ('2024_benyan', 62): ('机械工程类本研一体班', 'cmee', '2024-cmee-31ba0533'),
    ('2024_benyan', 73): ('能源储运类本研一体班', 'cj', '2024-cj-b67eae61'),
    ('2024_benyan', 93): ('材料科学类本研一体班', 'mse', '2024-mse-985990bc'),
    ('2024_benyan', 106): ('能源动力类本研一体班', 'ne', '2024-ne-d8b10e80'),
    ('2024_benyan', 124): ('海洋信息类本研一体班', 'ocean', '2024-ocean-a95268ad'),
    ('2024_benyan', 136): ('仪器控制类本研一体班', 'auto', '2024-auto-5c38202c'),
    ('2024_benyan', 147): ('人工智能类本研一体班', 'computer', '2024-auto-de457ba7'),
    ('2024_benyan', 159): ('经管实验班本研一体班', 'sem', '2024-pe-93f4a8b5'),
    ('2025_benyan', 2): ('油气地学类（未来）本研一体班', 'geori', '2025-geori-3abe9452'),
    ('2025_benyan', 17): ('地球物理学拔尖基地班本研一体班', 'geori', '2025-geori-bba96680'),
    ('2025_benyan', 28): ('地质学拔尖基地班本研一体班', 'geori', '2025-geori-837c2d0a'),
    ('2025_benyan', 37): ('碳中和拔尖班本研一体班', 'pe', '2025-ne-4e353ac3'),
    ('2025_benyan', 50): ('石油工程类（未来）本研一体班', 'pe', '2025-pe-cfb0a896'),
    ('2025_benyan', 67): ('能源化工拔尖班本研一体班', 'cce', '2025-cce-097b7cc3'),
    ('2025_benyan', 81): ('智能化工类本研一体班', 'cce', '2025-cce-378386c5'),
    ('2025_benyan', 97): ('机械工程类本研一体班', 'cmee', '2025-cmee-ecef8c8b'),
    ('2025_benyan', 108): ('能源储运类本研一体班', 'cj', '2025-cj-19ac25fe'),
    ('2025_benyan', 126): ('材料科学类本研一体班', 'mse', '2025-mse-a818ffad'),
    ('2025_benyan', 140): ('碳中和未来班本研一体化', 'ne', '2025-ne-8b23b5e1'),
    ('2025_benyan', 159): ('海洋信息类本研一体班', 'ocean', '2025-ocean-b454d5fa'),
    ('2025_benyan', 171): ('仪器控制类本研一体班', 'auto', '2025-auto-94a0aaa6'),
    ('2025_benyan', 182): ('人工智能类本研一体班', 'computer', '2025-auto-85b5306a'),
    ('2025_benyan', 194): ('经济管理实验班本研一体班', 'sem', '2025-sem-76f537a4'),
}


def parse_benyan_pdf(
    cohort: str,
    source_id: str,
    catalog_entries: dict[str, list[tuple[str, str | None]]],
) -> tuple[dict[str, list[dict[str, Any]]], dict[str, list[dict[str, Any]]]]:
    pdf_path = PDF_DIR / f"{source_id}.pdf"
    if not pdf_path.exists():
        return {}, {}
    doc = fitz.open(str(pdf_path))
    toc_entries = parse_toc_lines(doc, max_toc_pages=4)
    offset = detect_offset(doc, toc_entries)
    spans: list[tuple[str, int, int]] = []
    for title, printed_pg in toc_entries:
        if "一览表" in title or "细则" in title or "通识教育选修" in title:
            continue
        pdf_pg = locate_major_start_page(doc, printed_pg + offset, title)
        spans.append((title, printed_pg, pdf_pg))

    by_col_summary: dict[str, list[dict[str, Any]]] = {}
    by_col_detail: dict[str, list[dict[str, Any]]] = {}
    seen: set[tuple[str, int]] = set()
    for idx, (title, printed_pg, start_pg) in enumerate(spans):
        next_pg = spans[idx + 1][2] - 1 if idx + 1 < len(spans) else doc.page_count
        clean_title = re.sub(r"培养方案$", "", title).strip()
        key = (source_id, start_pg)
        reviewed = BENYAN_PROGRAMS.get(key)
        if reviewed is None or reviewed[0] != clean_title or key in seen:
            raise ValueError(f"Unreviewed or duplicate benyan program: {key}, {clean_title}")
        seen.add(key)
        _, cid, published_id = reviewed
        summaries = by_col_summary.setdefault(cid, [])
        details = by_col_detail.setdefault(cid, [])
        s_obj, d_obj = parse_major_complete(
            doc=doc,
            cohort=cohort,
            college_id=cid,
            major_name=clean_title,
            start_pdf_page=start_pg,
            end_pdf_page=max(start_pg, next_pg),
            printed_page=printed_pg,
            source_id=source_id,
            seq=100 + len(summaries) + 1,
            catalog_entries=catalog_entries,
            force_benyan=True,
        )
        s_obj["majorId"] = published_id
        d_obj["majorId"] = published_id
        summaries.append(s_obj)
        details.append(d_obj)
    expected = {key for key in BENYAN_PROGRAMS if key[0] == source_id}
    if seen != expected:
        raise ValueError(f"Missing reviewed benyan programs: {sorted(expected - seen)}")
    PAGE_TABLE_CACHE.clear()
    doc.close()
    print(f"[{source_id}] Parsed {len(by_col_summary)} colleges.")
    return by_col_summary, by_col_detail


def compact_detail_shard(detail_obj: dict[str, Any]) -> dict[str, Any]:
    """Converts internal detail dictionaries into `@SerialName`-matched ultra-compact JSON."""
    out_majors: list[dict[str, Any]] = []
    for m in detail_obj.get("majors", []):
        out_secs: list[dict[str, Any]] = []
        for s in m.get("sections", []):
            sd: dict[str, Any] = {
                "i": s["id"],
                "t": s["sectionType"],
                "ti": s["title"],
                "pg": s["pdfPage"],
            }
            if s.get("paragraphs"):
                sd["p"] = s["paragraphs"]
            if s.get("bullets"):
                sd["b"] = s["bullets"]
            out_secs.append(sd)

        out_dirs: list[dict[str, Any]] = []
        for d in m.get("directions", []):
            dd: dict[str, Any] = {"c": d["code"], "n": d["name"]}
            if d.get("note"):
                dd["no"] = d["note"]
            out_dirs.append(dd)

        out_groups: list[dict[str, Any]] = []
        for g in m.get("courseGroups", []):
            out_courses: list[dict[str, Any]] = []
            for o in g.get("courses", []):
                od: dict[str, Any] = {"i": o["offeringId"]}
                if o.get("courseCode") is not None:
                    od["c"] = o["courseCode"]
                if o.get("nameOverride"):
                    od["no"] = o["nameOverride"]
                if o.get("englishNameOverride"):
                    od["eo"] = o["englishNameOverride"]
                if o.get("credits") is not None:
                    od["cr"] = o["credits"]
                if o.get("totalHours") is not None:
                    od["th"] = o["totalHours"]
                if o.get("lectureHours") is not None:
                    od["lh"] = o["lectureHours"]
                if o.get("labHours") is not None:
                    od["bh"] = o["labHours"]
                if o.get("computerHours") is not None:
                    od["ch"] = o["computerHours"]
                if o.get("practiceHours") is not None:
                    od["ph"] = o["practiceHours"]
                if o.get("extraHours") is not None:
                    od["eh"] = o["extraHours"]
                if o.get("weeksText"):
                    od["w"] = o["weeksText"]
                if o.get("semesterRaw"):
                    od["sr"] = o["semesterRaw"]
                if o.get("semesters"):
                    od["s"] = o["semesters"]
                if o.get("required") is False:
                    od["r"] = False
                if o.get("isPractice"):
                    od["p"] = True
                if o.get("isCore"):
                    od["co"] = True
                if o.get("stage"):
                    od["st"] = o["stage"]
                if o.get("directionCodes"):
                    od["d"] = o["directionCodes"]
                if o.get("note"):
                    od["n"] = o["note"]
                od["pg"] = o["pdfPage"]
                if o.get("needsReview"):
                    od["nr"] = True
                out_courses.append(od)

            gd: dict[str, Any] = {
                "i": g["groupId"],
                "ti": g["title"],
                "sc": g["scope"],
                "cat": g["category"],
                "pg": g["pdfPage"],
                "c": out_courses,
            }
            if g.get("minCredits") is not None:
                gd["mc"] = g["minCredits"]
            if g.get("selectionRule"):
                gd["sr"] = g["selectionRule"]
            if g.get("catalogMode") and g["catalogMode"] != "enumerated":
                gd["cm"] = g["catalogMode"]
            out_groups.append(gd)

        out_conflicts: list[dict[str, Any]] = []
        for cf in m.get("conflicts", []):
            out_conflicts.append(
                {
                    "mn": cf["moduleName"],
                    "sv": cf["summaryValue"],
                    "sp": cf["summaryPdfPage"],
                    "dv": cf["detailValue"],
                    "dp": cf["detailPdfPage"],
                    "ds": cf["description"],
                }
            )

        md: dict[str, Any] = {
            "id": m["majorId"],
            "si": m["sourceId"],
            "sp": m["startPdfPage"],
            "ep": m["endPdfPage"],
            "ds": m["detailStatus"],
        }
        if m.get("detailNotes"):
            md["dn"] = m["detailNotes"]
        if out_secs:
            md["sec"] = out_secs
        if out_dirs:
            md["dir"] = out_dirs
        if out_groups:
            md["cg"] = out_groups
        if out_conflicts:
            md["cf"] = out_conflicts
        out_majors.append(md)

    return {
        "schemaVersion": detail_obj.get("schemaVersion", 2),
        "cohort": detail_obj["cohort"],
        "collegeId": detail_obj["collegeId"],
        "majors": out_majors,
    }


def parse_2026_booklet(
    spec: dict[str, str],
    catalog_entries: dict[str, list[tuple[str, str | None]]],
) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    source_id = spec["sourceId"]
    cid = spec["collegeId"]
    pdf_path = PDF_DIR / f"{source_id}.pdf"
    doc = fitz.open(str(pdf_path))

    outline = doc.get_toc()
    candidates: list[tuple[str, int | None, int]] = []
    if len(outline) >= 3:
        for _lvl, title, pdf_pg in outline:
            t = clean_text(title)
            if t in ("扉页", "目录", "目 录", "使用说明") or "通识教育选修" in t:
                continue
            # Trust official outline bookmark (only nudge forward by +1 if outline lands on trailing minor page)
            pg = max(1, min(doc.page_count, pdf_pg))
            first_lines = " ".join(doc[pg - 1].get_text().splitlines()[:4])
            if "八、 辅修" in first_lines or "八、辅修" in first_lines:
                if pg + 1 <= doc.page_count and t.split("（")[0] in doc[pg].get_text()[:300]:
                    pg = pg + 1
            candidates.append((t, None, pg))
    else:
        toc_entries = parse_toc_lines(doc, max_toc_pages=5)
        offset = detect_offset(doc, toc_entries)
        for t, printed_pg in toc_entries:
            if "通识教育选修" in t:
                continue
            exact_pg = locate_major_start_page(doc, printed_pg + offset, t)
            candidates.append((t, printed_pg, exact_pg))

    # Build monotonic start pages using boundaries
    summaries: list[dict[str, Any]] = []
    details: list[dict[str, Any]] = []
    all_starts = sorted({c[2] for c in candidates})

    for idx, (title, printed_pg, start_pg) in enumerate(candidates):
        next_pg = next((s - 1 for s in all_starts if s > start_pg), doc.page_count)
        if title.endswith("类") and "本研" not in title:
            has_credit_table = any(
                any(k in (doc[p - 1].get_text() or "").replace(" ", "") for k in ("毕业总学分", "课程类别", "培养方向"))
                for p in range(start_pg, min(next_pg, start_pg + 4) + 1)
            )
            if not has_credit_table:
                continue

        s_obj, d_obj = parse_major_complete(
            doc=doc,
            cohort="2026",
            college_id=cid,
            major_name=title,
            start_pdf_page=start_pg,
            end_pdf_page=max(start_pg, next_pg),
            printed_page=printed_pg,
            source_id=source_id,
            seq=len(summaries) + 1,
            catalog_entries=catalog_entries,
        )
        summaries.append(s_obj)
        details.append(d_obj)

    PAGE_TABLE_CACHE.clear()
    doc.close()
    print(f"[2026/{cid}] Parsed {len(summaries)} majors.")
    return summaries, details


def finalize_shared_course_catalog(
    raw_entries: dict[str, list[tuple[str, str | None]]],
    detail_shards: list[dict[str, Any]],
    existing: dict[str, list[str]] | None = None,
) -> dict[str, list[str]]:
    """Deduplicate course names while preserving previously published dictionary entries."""
    canonical: dict[str, tuple[str, str | None]] = {
        code: (pair[0], pair[1] if len(pair) > 1 else None)
        for code, pair in (existing or {}).items()
    }
    for code, pairs in sorted(raw_entries.items()):
        # Pick most common (zhName, enName) prioritizing entries that include an English name
        counts = Counter(pairs)
        best_pair = max(counts.items(), key=lambda kv: (bool(kv[0][1]), kv[1], len(kv[0][0])))[0]
        canonical.setdefault(code, best_pair)

    for shard in detail_shards:
        for major in shard["majors"]:
            for grp in major["courseGroups"]:
                for off in grp["courses"]:
                    raw_zh = off.pop("_rawZh", None)
                    raw_en = off.pop("_rawEn", None)
                    code = off.get("courseCode")
                    if code and code in canonical:
                        canon_zh, canon_en = canonical[code]
                        if raw_zh and raw_zh != canon_zh:
                            off["nameOverride"] = raw_zh
                        if raw_en and (canon_en is not None or existing is not None) and raw_en != canon_en:
                            off["englishNameOverride"] = raw_en
                    elif raw_zh:
                        off["nameOverride"] = raw_zh
                        if raw_en:
                            off["englishNameOverride"] = raw_en

    out: dict[str, list[str]] = {}
    for code, (zh, en) in sorted(canonical.items()):
        out[code] = [zh, en] if en else [zh]
    return out


def parse_2026_special_extras(
    existing_by_college: dict[str, set[str]],
    existing_seq: dict[str, int],
    catalog_entries: dict[str, list[tuple[str, str | None]]],
) -> tuple[dict[str, list[dict[str, Any]]], dict[str, list[dict[str, Any]]]]:
    """Extracts any 2026 special-class programs (e.g. 拔尖班) not already in individual college booklets."""
    pdf_path = PDF_DIR / "2026_special.pdf"
    if not pdf_path.exists():
        return {}, {}
    doc = fitz.open(str(pdf_path))
    outline = doc.get_toc()
    college_name_to_id = {v: k for k, v in COLLEGE_META.items()}
    college_name_to_id["经济与管理学院"] = "sem"
    college_name_to_id["新能源学院"] = "ne"
    current_cid: str | None = None
    spans: list[tuple[str, str, int]] = []
    for lvl, title, pg in outline:
        t = clean_text(title)
        if t in college_name_to_id:
            current_cid = college_name_to_id[t]
            continue
        if lvl >= 2 and current_cid is not None:
            spans.append((current_cid, t, max(1, min(doc.page_count, pg))))

    all_starts = sorted({s[2] for s in spans})
    by_col_summary: dict[str, list[dict[str, Any]]] = {}
    by_col_detail: dict[str, list[dict[str, Any]]] = {}
    for cid, title, start_pg in spans:
        norm = re.sub(r"\s+", "", title)
        seen = existing_by_college.get(cid, set())
        if norm in seen or any(norm in s or s in norm for s in seen):
            continue
        if title.endswith("类") and "本研" not in title and "实验" not in title and "拔尖" not in title:
            continue
        next_pg = next((s - 1 for s in all_starts if s > start_pg), doc.page_count)
        summaries = by_col_summary.setdefault(cid, [])
        details = by_col_detail.setdefault(cid, [])
        seq = existing_seq.get(cid, 0) + len(summaries) + 1
        s_obj, d_obj = parse_major_complete(
            doc=doc,
            cohort="2026",
            college_id=cid,
            major_name=title,
            start_pdf_page=start_pg,
            end_pdf_page=max(start_pg, next_pg),
            printed_page=None,
            source_id="2026_special",
            seq=seq,
            catalog_entries=catalog_entries,
        )
        summaries.append(s_obj)
        details.append(d_obj)
    PAGE_TABLE_CACHE.clear()
    doc.close()
    print(f"[2026_special] Supplemented {sum(len(v) for v in by_col_summary.values())} extra majors.")
    return by_col_summary, by_col_detail


def _collect_expected_major_ids(assets_dir: Path) -> dict[tuple[str, str, str], str]:
    idx_file = assets_dir / "index.json"
    if not idx_file.exists():
        return {}
    idx = json.loads(idx_file.read_text(encoding="utf-8"))
    out: dict[tuple[str, str, str], str] = {}
    for cohort_obj in idx.get("cohorts", []):
        cohort = cohort_obj["cohort"]
        for col in cohort_obj.get("colleges", []):
            shard_path = assets_dir / col["shardFile"]
            if not shard_path.exists():
                continue
            shard = json.loads(shard_path.read_text(encoding="utf-8"))
            for m in shard.get("majors", []):
                sid = m["sourceId"]
                if sid in (OFFICIAL_2023_SOURCE, LEGACY_2023_SOURCE):
                    sid = "2023"
                key = (cohort, sid, m["majorName"])
                if key in out:
                    raise ValueError(f"Duplicate source identity: {key}")
                out[key] = m["majorId"]
    return out


def _validate_build_inputs() -> dict[str, Any]:
    manifest_path = PDF_DIR / "manifest.json"
    if not manifest_path.exists():
        raise FileNotFoundError(f"Missing manifest.json at {manifest_path}")
    index_path = ASSETS_DIR / "index.json"
    if index_path.exists():
        index = json.loads(index_path.read_text(encoding="utf-8"))
        official_pdf = PDF_DIR / f"{OFFICIAL_2023_SOURCE}.pdf"
        if any(src["sourceId"] in (OFFICIAL_2023_SOURCE, LEGACY_2023_SOURCE) for src in index["sources"]) and not official_pdf.exists():
            raise FileNotFoundError(
                f"Rebuilding all cohorts requires {official_pdf}. "
                "Use --add-2023 <original.pdf> to update only the official 2023 edition."
            )
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    required_sids = ["2025_all", "2024_all_1", "2024_all_2"]
    for sid in required_sids:
        if sid not in manifest:
            raise ValueError(f"manifest.json missing required sourceId '{sid}'")
    for sid in list(manifest.keys()):
        if sid in required_sids or sid in ("2026_ge", "2026_special", "2025_benyan", "2024_benyan") or sid.startswith("2026_"):
            pdf_file = PDF_DIR / f"{sid}.pdf"
            if not pdf_file.exists():
                raise FileNotFoundError(f"Missing PDF file for manifest source '{sid}': {pdf_file}")
    return manifest


def build_all() -> None:
    manifest = _validate_build_inputs()
    expected_major_ids = _collect_expected_major_ids(ASSETS_DIR)
    checked_on = dt.date.today().isoformat()

    cohorts_dirs = ("2026", "2025", "2024")
    staging_dir = ASSETS_DIR.parent / f".{ASSETS_DIR.name}.staging"
    backup_dir = ASSETS_DIR.parent / f".{ASSETS_DIR.name}.backup"
    if staging_dir.exists():
        shutil.rmtree(staging_dir)
    for c in cohorts_dirs:
        (staging_dir / c).mkdir(parents=True, exist_ok=True)
        (staging_dir / f"details/{c}").mkdir(parents=True, exist_ok=True)
    (staging_dir / "general_electives").mkdir(parents=True, exist_ok=True)

    sources_list: list[dict[str, Any]] = []

    def add_source(sid: str, cohort: str, title: str) -> None:
        m = manifest[sid]
        sources_list.append(
            {
                "sourceId": sid,
                "cohort": cohort,
                "title": title,
                "officialUrl": m["officialUrl"],
                "sourcePageUrl": m.get("sourcePageUrl"),
                "pdfSha256": m["sha256"],
                "pageCount": m["pages"],
                "checkedOn": checked_on,
            }
        )

    catalog_entries: dict[str, list[tuple[str, str | None]]] = defaultdict(list)
    all_detail_shards: list[tuple[Path, dict[str, Any]]] = []
    cohorts_out: list[dict[str, Any]] = []

    def write_cohort_shards(
        cohort: str,
        s_map: dict[str, list[dict[str, Any]]],
        d_map: dict[str, list[dict[str, Any]]],
    ) -> list[dict[str, Any]]:
        col_list: list[dict[str, Any]] = []
        for cid, cname in COLLEGE_META.items():
            majors = s_map.get(cid, [])
            if not majors:
                continue
            shard_rel = f"{cohort}/{cid}.json"
            (staging_dir / shard_rel).write_text(
                json.dumps({"cohort": cohort, "collegeId": cid, "collegeName": cname, "majors": majors}, ensure_ascii=False, separators=(",", ":")),
                encoding="utf-8",
            )
            detail_obj = {"schemaVersion": 2, "cohort": cohort, "collegeId": cid, "majors": d_map.get(cid, [])}
            all_detail_shards.append((staging_dir / f"details/{cohort}/{cid}.json", detail_obj))
            v_cnt = sum(1 for m in majors if m["verificationStatus"] == "verified")
            col_list.append(
                {
                    "collegeId": cid,
                    "collegeName": cname,
                    "shardFile": shard_rel,
                    "majorCount": len(majors),
                    "verifiedCount": v_cnt,
                    "needsReviewCount": len(majors) - v_cnt,
                }
            )
        return col_list

    # 1. 2026 cohort (individual college booklets + optional special extras)
    if "2026_ge" in manifest:
        add_source("2026_ge", "2026", "中国石油大学（华东）2026级培养方案通识教育选修课程")
    s2026: dict[str, list[dict[str, Any]]] = {}
    d2026: dict[str, list[dict[str, Any]]] = {}
    existing_2026_names: dict[str, set[str]] = defaultdict(set)
    existing_2026_seq: dict[str, int] = defaultdict(int)
    for spec in BOOKLET_SPECS_2026:
        sid = spec["sourceId"]
        cid = spec["collegeId"]
        if sid not in manifest:
            continue
        add_source(sid, "2026", spec["title"])
        majors, dets = parse_2026_booklet(spec, catalog_entries)
        if majors:
            s2026[cid] = majors
            d2026[cid] = dets
            existing_2026_seq[cid] = len(majors)
            for m in majors:
                existing_2026_names[cid].add(re.sub(r"\s+", "", m["majorName"]))
    if "2026_special" in manifest:
        sx, dx = parse_2026_special_extras(existing_2026_names, existing_2026_seq, catalog_entries)
        if any(sx.values()):
            add_source("2026_special", "2026", "中国石油大学（华东）2026级本科培养方案（特色班）")
            for cid, extra in sx.items():
                s2026.setdefault(cid, []).extend(extra)
            for cid, extra in dx.items():
                d2026.setdefault(cid, []).extend(extra)
    cohort_2026_colleges = write_cohort_shards("2026", s2026, d2026)
    cohorts_out.append(
        {
            "cohort": "2026",
            "label": "2026 级",
            "coverageType": "partial_colleges",
            "coverageNote": f"已收录 {len(cohort_2026_colleges)} 个学院已公开且文本层可核验的 2026 级培养方案分册；荟萃学院因 PDF 字体映射异常仅保留官网入口。",
            "externalLinks": [
                {
                    "collegeId": "huicui",
                    "collegeName": "荟萃学院（2026级理科实验班）",
                    "officialUrl": "https://huicui.upc.edu.cn/2026/1029/c3847a504715/page.htm",
                    "note": "官方分册 PDF 存在自定义字体映射异常，暂无法机器核对正文，请点击打开官网原件",
                }
            ],
            "colleges": cohort_2026_colleges,
        }
    )

    # 2. 2025 cohort
    add_source("2025_all", "2025", "中国石油大学（华东）2025级普通本科培养方案汇编")
    s2025, d2025 = parse_handbook_pdf("2025", "2025_all", catalog_entries)
    if "2025_benyan" in manifest:
        add_source("2025_benyan", "2025", "中国石油大学（华东）2025级本研一体班培养方案汇编")
        sb2025, db2025 = parse_benyan_pdf("2025", "2025_benyan", catalog_entries)
        for cid, extra in sb2025.items():
            s2025.setdefault(cid, []).extend(extra)
        for cid, extra in db2025.items():
            d2025.setdefault(cid, []).extend(extra)
    cohort_2025_colleges = write_cohort_shards("2025", s2025, d2025)
    cohorts_out.append(
        {
            "cohort": "2025",
            "label": "2025 级",
            "coverageType": "university_handbook",
            "coverageNote": "收录教务处 2025 级普通本科培养方案汇编及 2025 级本研一体班汇编全校各学院专业（含具体课程明细、正文说明与通识选修参考目录）。",
            "colleges": cohort_2025_colleges,
        }
    )

    # 3. 2024 cohort (上册 + 下册 + 本研一体班)
    s2024: dict[str, list[dict[str, Any]]] = {}
    d2024: dict[str, list[dict[str, Any]]] = {}
    seq2024: dict[str, int] = defaultdict(int)
    for sid, title in (
        ("2024_all_1", "中国石油大学（华东）2024级本科培养方案（上册）"),
        ("2024_all_2", "中国石油大学（华东）2024级本科培养方案（下册）"),
    ):
        if sid in manifest:
            add_source(sid, "2024", title)
            sa, da = parse_handbook_pdf("2024", sid, catalog_entries, seq2024)
            for cid, items in sa.items():
                s2024.setdefault(cid, []).extend(items)
                seq2024[cid] += len(items)
            for cid, items in da.items():
                d2024.setdefault(cid, []).extend(items)
    if "2024_benyan" in manifest:
        add_source("2024_benyan", "2024", "中国石油大学（华东）2024级本研一体班培养方案汇编")
        sb24, db24 = parse_benyan_pdf("2024", "2024_benyan", catalog_entries)
        for cid, extra in sb24.items():
            s2024.setdefault(cid, []).extend(extra)
        for cid, extra in db24.items():
            d2024.setdefault(cid, []).extend(extra)
    if s2024:
        cohort_2024_colleges = write_cohort_shards("2024", s2024, d2024)
        cohorts_out.append(
            {
                "cohort": "2024",
                "label": "2024 级",
                "coverageType": "university_handbook",
                "coverageNote": "收录 2024 级普通本科培养方案汇编（上、下册）及 2024 级本研一体班培养方案汇编。",
                "colleges": cohort_2024_colleges,
            }
        )

    # Finalize shared course catalog + write compact detail shards into staging_dir
    shared_courses = finalize_shared_course_catalog(catalog_entries, [obj for _, obj in all_detail_shards])
    (staging_dir / "course_catalog.json").write_text(
        json.dumps({"schemaVersion": 2, "courses": shared_courses}, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )
    for out_path, detail_obj in all_detail_shards:
        compact_obj = compact_detail_shard(detail_obj)
        out_path.write_text(json.dumps(compact_obj, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    # General elective snapshots across 2024-2026 cohorts
    ge_files: dict[str, str] = {}
    ge_specs = [
        ("2026", "2026_ge", range(1, manifest["2026_ge"]["pages"] + 1), "2026级本科培养方案通识教育选修课程"),
        ("2025", "2025_all", range(17, 50), "2025级本科培养方案通识教育选修课程（汇编第11-43页）"),
        ("2024", "2024_all_1", range(15, 32), "2024级本科培养方案通识教育选修课程"),
    ]
    ge_reports: dict[str, dict[str, Any]] = {}
    for cohort, sid, prange, gtitle in ge_specs:
        pdf_file = PDF_DIR / f"{sid}.pdf"
        if sid not in manifest or not pdf_file.exists():
            continue
        ge_obj = parse_general_electives_pdf(
            pdf_path=pdf_file,
            page_range=prange,
            cohort=cohort,
            source_id=sid,
            source_title=gtitle,
            official_url=manifest[sid]["officialUrl"],
            checked_on=checked_on,
        )
        (staging_dir / f"general_electives/{cohort}.json").write_text(
            json.dumps(ge_obj, ensure_ascii=False, separators=(",", ":")),
            encoding="utf-8",
        )
        ge_files[cohort] = f"general_electives/{cohort}.json"
        ge_reports[cohort] = ge_obj

    index_payload = {
        "schemaVersion": 2,
        "dataVersion": DATA_VERSION,
        "checkedOn": checked_on,
        "disclaimer": DISCLAIMER,
        "courseCatalogFile": "course_catalog.json",
        "generalElectiveFiles": ge_files,
        "sources": sources_list,
        "cohorts": cohorts_out,
    }
    (staging_dir / "index.json").write_text(
        json.dumps(index_payload, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )

    official_pdf = PDF_DIR / f"{OFFICIAL_2023_SOURCE}.pdf"
    if official_pdf.exists():
        index_payload = add_official_2023(staging_dir, official_pdf)
        shared_courses = json.loads((staging_dir / "course_catalog.json").read_text(encoding="utf-8"))["courses"]
        ge_reports["2023"] = json.loads((staging_dir / "general_electives/2023.json").read_text(encoding="utf-8"))

    staging_errors = validate_curriculum_assets(
        staging_dir,
        check_pdfs=True,
        expected_major_ids=expected_major_ids or None,
    )
    if staging_errors:
        preview = "\n".join(f"  - {e}" for e in staging_errors[:30])
        raise RuntimeError(f"Staging validation failed with {len(staging_errors)} error(s):\n{preview}")

    publish_assets(staging_dir, backup_dir)

    write_audit_report(index_payload, shared_courses, ge_reports, ASSETS_DIR)


def add_official_2023(assets_dir: Path, pdf_file: Path) -> dict[str, Any]:
    """Import the official 754-page edition without rewriting other cohorts."""
    if hashlib.sha256(pdf_file.read_bytes()).hexdigest() != OFFICIAL_2023_SHA256:
        raise ValueError("2023 source does not match the official 754-page edition")

    college_ids = {name: cid for cid, name in COLLEGE_META.items()}
    toc: list[tuple[str, str, int]] = []
    raw_courses: dict[str, list[tuple[str, str | None]]] = defaultdict(list)
    summaries: dict[str, list[dict[str, Any]]] = defaultdict(list)
    details: dict[str, list[dict[str, Any]]] = defaultdict(list)

    # The official edition numbers pages continuously; its preface ends at printed
    # page 22, so the first major starts on physical page 29 (printed page 23).
    page_offset = 6
    last_major_end = 744  # The appendix divider starts on physical page 745.

    existing_seq: dict[tuple[str, str], int] = {}
    seq_sources = [assets_dir]
    if assets_dir != ASSETS_DIR:
        # Full rebuilds start from an empty staging dir; keep IDs stable against
        # the currently published shards.
        seq_sources.append(ASSETS_DIR)
    for cid in COLLEGE_META:
        for seq_source in seq_sources:
            shard_path = seq_source / f"2023/{cid}.json"
            if not shard_path.exists():
                continue
            shard = json.loads(shard_path.read_text(encoding="utf-8"))
            for fallback_seq, major in enumerate(shard.get("majors", []), 1):
                name = major["majorName"]
                major_id = major.get("majorId", "")
                seq = fallback_seq
                for candidate in range(1, 65):
                    if make_major_id("2023", cid, name, candidate) == major_id:
                        seq = candidate
                        break
                existing_seq[(cid, name)] = seq
            break

    with fitz.open(str(pdf_file)) as doc:
        if doc.page_count != OFFICIAL_2023_PAGES:
            raise ValueError("Unexpected 2023 source page count")
        college_id = None
        stop = False
        for pno in range(2, 5):
            if stop:
                break
            for line in doc[pno].get_text().splitlines():
                line = clean_text(line)
                match = re.match(r"^(.+?)\s*[·.…\t ]{2,}\s*(\d+)\s*$", line)
                if not match:
                    continue
                title = clean_text(match[1]).strip("·.… ")
                if title == "自主发展计划":
                    stop = True
                    break
                if title in college_ids:
                    college_id = college_ids[title]
                    continue
                if college_id:
                    title = OFFICIAL_2023_NAME_FIXES.get(title, title)
                    toc.append((college_id, title, int(match[2])))

        if len(toc) != OFFICIAL_2023_PROGRAMS or len({cid for cid, _, _ in toc}) != 14:
            raise ValueError("2023 table of contents coverage differs from the official edition")

        for i, (cid, title, printed_page) in enumerate(toc):
            start = printed_page + page_offset
            top_lines = doc[start - 1].get_text().splitlines()[:8]
            if not any(re.fullmatch(rf"\s*·\s*{printed_page}\s*·\s*", line) for line in top_lines):
                raise ValueError(f"2023 table of contents page marker mismatch for {title}")
            if i + 1 == len(toc):
                end = last_major_end
            else:
                next_cid, _, next_printed = toc[i + 1]
                end = next_printed + page_offset - 1 - (2 if next_cid != cid else 0)
            if not start <= end <= doc.page_count:
                raise ValueError(f"Invalid 2023 source span for {title}: {start}–{end}")
            seq = existing_seq.get((cid, title), len(summaries[cid]) + 1)
            major, detail = parse_major_complete(
                doc, "2023", cid, title, start, end, printed_page,
                OFFICIAL_2023_SOURCE, seq, raw_courses,
            )
            summaries[cid].append(major)
            details[cid].append(detail)

    index_path = assets_dir / "index.json"
    index = json.loads(index_path.read_text(encoding="utf-8"))
    course_catalog_path = assets_dir / index["courseCatalogFile"]
    catalog_payload = json.loads(course_catalog_path.read_text(encoding="utf-8"))
    college_entries = []
    new_files = {}
    detail_shards = []
    for cid, majors in summaries.items():
        name = COLLEGE_META[cid]
        shard_path = f"2023/{cid}.json"
        verified = sum(m["verificationStatus"] == "verified" for m in majors)
        new_files[shard_path] = {"cohort": "2023", "collegeId": cid, "collegeName": name, "majors": majors}
        detail_obj = {"schemaVersion": 2, "cohort": "2023", "collegeId": cid, "majors": details[cid]}
        detail_shards.append((f"details/2023/{cid}.json", detail_obj))
        college_entries.append({
            "collegeId": cid, "collegeName": name, "shardFile": shard_path,
            "majorCount": len(majors), "verifiedCount": verified, "needsReviewCount": len(majors) - verified,
        })
    catalog_payload["courses"] = finalize_shared_course_catalog(
        raw_courses, [obj for _, obj in detail_shards], existing=catalog_payload["courses"],
    )
    new_files.update({path: compact_detail_shard(obj) for path, obj in detail_shards})
    new_files[index["courseCatalogFile"]] = catalog_payload
    electives = parse_general_electives_pdf(
        pdf_file, range(18, 27), "2023", OFFICIAL_2023_SOURCE,
        "官网 754 页版，第 18–26 页", OFFICIAL_2023_URL, OFFICIAL_2023_CHECKED_ON,
    )
    if [len(module["courses"]) for module in electives["modules"]] != [60, 56, 35, 127, 32]:
        raise ValueError("2023 general-elective coverage differs from the official edition")
    new_files["general_electives/2023.json"] = electives
    index["generalElectiveFiles"]["2023"] = "general_electives/2023.json"

    index["dataVersion"] = "2026.12.10.v5"
    index["checkedOn"] = max(index["checkedOn"], OFFICIAL_2023_CHECKED_ON)
    index["sources"] = [
        s for s in index["sources"]
        if s["sourceId"] not in (OFFICIAL_2023_SOURCE, LEGACY_2023_SOURCE)
    ]
    index["sources"].append({
        "sourceId": OFFICIAL_2023_SOURCE,
        "cohort": "2023",
        "title": "中国石油大学（华东）2023 本科培养方案",
        "sourceEdition": "官网公开的 754 页版，已记录文件指纹。",
        "officialUrl": OFFICIAL_2023_URL,
        "pdfSha256": OFFICIAL_2023_SHA256,
        "pageCount": OFFICIAL_2023_PAGES,
        "checkedOn": OFFICIAL_2023_CHECKED_ON,
    })
    index["cohorts"] = [c for c in index["cohorts"] if c["cohort"] != "2023"]
    index["cohorts"].append({
        "cohort": "2023",
        "label": "2023 级",
        "coverageType": "official_handbook",
        "coverageNote": "按官网 754 页版收录 14 个学院的 69 个方案条目和 310 门通识选修课程。本研一体班单独汇编暂未收录。",
        "externalLinks": [{
            "collegeId": "source",
            "collegeName": "官网 2023 本科培养方案（754 页版）",
            "officialUrl": OFFICIAL_2023_URL,
            "note": "本页数据按该版本整理，页码与官网 PDF 一致。",
        }],
        "colleges": college_entries,
    })
    new_files["index.json"] = index
    for rel_path, payload in new_files.items():
        path = assets_dir / rel_path
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return index


def publish_assets(staging_dir: Path, backup_dir: Path) -> None:
    if backup_dir.exists():
        shutil.rmtree(backup_dir)
    if ASSETS_DIR.exists():
        ASSETS_DIR.rename(backup_dir)
    try:
        staging_dir.rename(ASSETS_DIR)
    except Exception:
        if backup_dir.exists() and not ASSETS_DIR.exists():
            backup_dir.rename(ASSETS_DIR)
        raise
    if backup_dir.exists():
        shutil.rmtree(backup_dir)


def write_audit_report(
    index_payload: dict[str, Any],
    shared_courses: dict[str, list[str]],
    ge_reports: dict[str, dict[str, Any]],
    assets_dir: Path = ASSETS_DIR,
) -> None:
    lines = [
        "# 培养方案 v2 全量课程解析与校验报告",
        "",
        f"- Data Version: {index_payload['dataVersion']}",
        f"- Shared Course Catalog: {len(shared_courses)} unique course codes",
    ]
    for cohort_k, ge_obj in ge_reports.items():
        lines.append(
            f"- {cohort_k} General Electives: {sum(len(m['courses']) for m in ge_obj['modules'])} courses across {len(ge_obj['modules'])} modules"
        )
    lines.append("")

    total_offerings = 0
    for cohort_entry in index_payload["cohorts"]:
        c_label = cohort_entry["label"]
        maj_cnt = sum(c["majorCount"] for c in cohort_entry["colleges"])
        ver_cnt = sum(c.get("verifiedCount", 0) for c in cohort_entry["colleges"])
        rev_cnt = sum(c.get("needsReviewCount", 0) for c in cohort_entry["colleges"])
        status_counter: Counter[str] = Counter()
        for col in cohort_entry["colleges"]:
            shard = json.loads((assets_dir / col["shardFile"]).read_text(encoding="utf-8"))
            det = json.loads((assets_dir / f"details/{cohort_entry['cohort']}/{col['collegeId']}.json").read_text(encoding="utf-8"))
            for m in shard["majors"]:
                status_counter[m.get("detailStatus", "unknown")] += 1
            for dm in det["majors"]:
                for grp in dm.get("cg", dm.get("courseGroups", [])):
                    total_offerings += len(grp.get("c", grp.get("courses", [])))
        lines.append(
            f"## {c_label}: {maj_cnt} 专业 (verified={ver_cnt}, needs_review={rev_cnt}; complete={status_counter['complete']}, partial={status_counter['partial']}, summary_only={status_counter['summary_only']})"
        )
        lines.append("")
        for col in cohort_entry["colleges"]:
            shard = json.loads((assets_dir / col["shardFile"]).read_text(encoding="utf-8"))
            needs = [m for m in shard["majors"] if m["verificationStatus"] != "verified" or m.get("detailStatus") == "summary_only"]
            if needs:
                lines.append(f"### {col['collegeName']} ({col['collegeId']})")
                for m in needs:
                    lines.append(
                        f"- `{m['majorName']}` (p.{m['startPdfPage']}..{m['endPdfPage']}, status={m['verificationStatus']}/{m['detailStatus']}, courses={m['courseCount']}): {m.get('verificationNote')}"
                    )
                lines.append("")
    lines.append(f"- Total extracted course offering rows: {total_offerings}")
    AUDIT_PATH.parent.mkdir(parents=True, exist_ok=True)
    AUDIT_PATH.write_text("\n".join(lines), encoding="utf-8")


def _has_glued_english_or_entity(name: str) -> str | None:
    if re.search(r"&\s*(?:#\d+|nbsp|amp|quot|lt|gt)\s*[;；]?", name, re.I):
        return f"unescaped HTML entity in '{name}'"
    if re.search(r"\?\s*[A-Za-z]", name):
        return f"broken '?' entity artifact in '{name}'"
    _, split_en = split_zh_en_name(name)
    if split_en is not None:
        return f"glued English title ('{split_en}') inside '{name}'"
    return None


def validate_curriculum_assets(
    assets_dir: Path,
    check_pdfs: bool = True,
    expected_major_ids: dict[tuple[str, str, str], str] | None = None,
    official_pdf: Path | None = None,
) -> list[str]:
    errors: list[str] = []
    idx = json.loads((assets_dir / "index.json").read_text(encoding="utf-8"))
    if idx.get("schemaVersion") != 2:
        errors.append(f"Expected schemaVersion=2, got {idx.get('schemaVersion')}")
    source_map = {s["sourceId"]: s for s in idx.get("sources", [])}
    for sid, src in source_map.items():
        if sid == OFFICIAL_2023_SOURCE:
            if (not is_valid_upc_https_url(src.get("officialUrl"))
                    or not src.get("sourceEdition")
                    or src.get("pdfSha256") != OFFICIAL_2023_SHA256
                    or src.get("pageCount") != OFFICIAL_2023_PAGES):
                errors.append(f"Source {sid} invalid official edition metadata")
        elif not is_valid_upc_https_url(src.get("officialUrl")):
            if not (src.get("officialUrl") is None and src.get("sourceEdition")):
                errors.append(f"Source {sid} invalid officialUrl")
        if src.get("sourcePageUrl") and not is_valid_upc_https_url(src.get("sourcePageUrl")):
            errors.append(f"Source {sid} invalid sourcePageUrl")

    cat = json.loads((assets_dir / idx["courseCatalogFile"]).read_text(encoding="utf-8"))
    catalog_courses = cat.get("courses", {})
    for code, pair in catalog_courses.items():
        zh_name = pair[0] if pair else ""
        bad_reason = _has_glued_english_or_entity(zh_name)
        if bad_reason:
            errors.append(f"Catalog {code}: {bad_reason}")

    ge_files = idx.get("generalElectiveFiles", {})
    for cohort_k, ge_rel in ge_files.items():
        ge_data = json.loads((assets_dir / ge_rel).read_text(encoding="utf-8"))
        if not is_valid_upc_https_url(ge_data.get("officialUrl")):
            errors.append(f"GE {cohort_k} invalid officialUrl")
        if cohort_k == "2023" and ge_data.get("sourceId") != OFFICIAL_2023_SOURCE:
            errors.append("Invalid 2023 general-elective source")

    seen_ids: set[str] = set()
    actual_major_ids: dict[tuple[str, str, str], str] = {}
    seen_benyan: set[tuple[str, int]] = set()
    detail_cache: dict[str, dict[str, Any]] = {}
    pdf_docs: dict[str, fitz.Document] = {}
    try:
        for cohort_obj in idx.get("cohorts", []):
            cohort = cohort_obj["cohort"]
            for ext in cohort_obj.get("externalLinks", []):
                if not is_valid_upc_https_url(ext.get("officialUrl")):
                    errors.append(f"Invalid externalLink url for {ext.get('collegeId')}")
            for col in cohort_obj.get("colleges", []):
                cid = col["collegeId"]
                shard = json.loads((assets_dir / col["shardFile"]).read_text(encoding="utf-8"))
                majors = shard.get("majors", [])
                if len(majors) != col.get("majorCount"):
                    errors.append(f"{col['shardFile']} count mismatch")
                for m in majors:
                    mid = m["majorId"]
                    sid = m["sourceId"]
                    if sid in (OFFICIAL_2023_SOURCE, LEGACY_2023_SOURCE):
                        sid = "2023"
                    identity = (cohort, sid, m["majorName"])
                    if identity in actual_major_ids:
                        errors.append(f"Duplicate source identity {identity}")
                    actual_major_ids[identity] = mid
                    benyan_key = (m["sourceId"], m["pdfPage"])
                    if m["sourceId"] in ("2024_benyan", "2025_benyan"):
                        if benyan_key in seen_benyan:
                            errors.append(f"Duplicate benyan source page {benyan_key}")
                        seen_benyan.add(benyan_key)
                    reviewed = BENYAN_PROGRAMS.get(benyan_key)
                    if m["sourceId"] in ("2024_benyan", "2025_benyan") and (
                        reviewed is None or reviewed != (m["majorName"], cid, mid)
                    ):
                        errors.append(f"Unreviewed benyan assignment {identity} in {cid}: {mid}")
                    if mid in seen_ids:
                        errors.append(f"Duplicate majorId {mid}")
                    seen_ids.add(mid)
                    src = source_map.get(m["sourceId"])
                    if not src or not (1 <= m["pdfPage"] <= src["pageCount"]):
                        errors.append(f"Major {mid} invalid page/source")
                    mods = m.get("additiveModules", [])
                    # Known PDF-level omission: 2026 理学院 物理类 (pages 40-42) has no summary table in the official PDF
                    if not mods and not (cohort == "2026" and m["sourceId"] == "2026_sci" and "物理" in m["majorName"]):
                        errors.append(f"Major {mid} ({m['majorName']}) missing additiveModules")
                    is_combined_benyan = any(
                        mod.get("name", "") in ("本科阶段必修课程", "本科阶段选修课程")
                        for mod in mods
                    )
                    dref = m.get("detailRef")
                    if not dref or not (assets_dir / dref).exists():
                        errors.append(f"Major {mid} missing detailRef {dref}")
                    else:
                        if dref not in detail_cache:
                            detail_cache[dref] = {
                                dm.get("id", dm.get("majorId")): dm
                                for dm in json.loads((assets_dir / dref).read_text(encoding="utf-8"))["majors"]
                            }
                        dm = detail_cache[dref].get(mid)
                        if not dm:
                            errors.append(f"Major {mid} missing inside {dref}")
                        else:
                            extracted_codes: set[str] = set()
                            detail_dir_keys = {d.get("c", d.get("code", "")) for d in dm.get("dir", dm.get("directions", []))}
                            for grp in dm.get("cg", dm.get("courseGroups", [])):
                                g_cat = grp.get("cat", grp.get("category"))
                                g_scope = grp.get("sc", grp.get("scope"))
                                g_title = grp.get("ti", grp.get("title", ""))
                                if is_combined_benyan and g_scope == "major" and g_cat == "other":
                                    errors.append(f"Benyan major {mid} has category='other' in group '{g_title}'")
                                for off in grp.get("c", grp.get("courses", [])):
                                    code = off.get("c", off.get("courseCode"))
                                    if code:
                                        extracted_codes.add(code)
                                    name_ov = off.get("no", off.get("nameOverride"))
                                    pno = off.get("pg", off.get("pdfPage", 0))
                                    if code and code not in catalog_courses and not name_ov:
                                        errors.append(f"Orphan courseCode {code} in {mid}")
                                    if name_ov:
                                        bad_ov = _has_glued_english_or_entity(name_ov)
                                        if bad_ov:
                                            errors.append(f"Major {mid} nameOverride: {bad_ov}")
                                    if "专业必修" in g_title and off.get("r", off.get("required")) is False:
                                        errors.append(f"Major {mid} required=False inside group '{g_title}' ({code})")
                                    if m["sourceId"] == OFFICIAL_2023_SOURCE:
                                        dir_codes = set(off.get("d", off.get("directionCodes", [])))
                                        if not dir_codes <= detail_dir_keys:
                                            errors.append(f"Major {mid} has unresolved direction codes for course {code}")
                                    note = off.get("n", off.get("note")) or ""
                                    for part in re.split(r"\s*·\s*", note):
                                        if part.startswith("方向：") or part.startswith("方向:"):
                                            dir_lbl = re.split(r"[:：]", part, maxsplit=1)[1].strip()
                                            if not dir_lbl or dir_lbl in NON_DIRECTION_LABELS or dir_lbl in ("方向", "向", "方"):
                                                errors.append(f"Major {mid} invalid direction note '方向：{dir_lbl}'")
                                            elif detail_dir_keys and dir_lbl not in detail_dir_keys:
                                                errors.append(f"Major {mid} unresolved direction note '方向：{dir_lbl}' (not in {sorted(detail_dir_keys)})")
                                    if not (1 <= pno <= src["pageCount"]):
                                        errors.append(f"Invalid offering pdfPage {pno} in {mid}")
                            if check_pdfs:
                                sid = m["sourceId"]
                                pdf_file = (
                                    official_pdf if sid == OFFICIAL_2023_SOURCE and official_pdf
                                    else PDF_DIR / f"{sid}.pdf"
                                )
                                if pdf_file.exists():
                                    if sid not in pdf_docs:
                                        pdf_docs[sid] = fitz.open(str(pdf_file))
                                    doc = pdf_docs[sid]
                                    pdf_codes: set[str] = set()
                                    asset_elective_rules = {
                                        (s["pg"], clean_text(" ".join(s.get("p", [])))) for s in dm.get("sec", [])
                                        if s.get("t") == "study_rules" and s.get("ti") == "选修说明"
                                    }
                                    for pno in range(m["startPdfPage"], m["endPdfPage"] + 1):
                                        for _, tb_rows in cached_page_tables(doc, pno):
                                            for row in tb_rows:
                                                rule = merged_elective_rule(row) if sid == OFFICIAL_2023_SOURCE else None
                                                if rule is not None:
                                                    if rule and (pno, clean_text(rule)) not in asset_elective_rules:
                                                        errors.append(f"Major {mid} missing elective rule on PDF page {pno}")
                                                    continue
                                                for cell in row:
                                                    cm = COURSE_CODE_RE.search(clean_text(cell))
                                                    if cm:
                                                        pdf_codes.add(cm.group(1))
                                    missing_codes = sorted(pdf_codes - extracted_codes)
                                    if missing_codes:
                                        errors.append(
                                            f"Major {mid} ({m['majorName']}) missing {len(missing_codes)} PDF table code(s): {missing_codes[:5]}"
                                        )
                    if m.get("verificationStatus") == "verified":
                        tot = m.get("graduationMinCredits")
                        if tot is None or not mods or any(x.get("minCredits") is None for x in mods):
                            errors.append(f"Verified major {mid} missing credit value")
                        elif sum((Decimal(x["minCredits"]) for x in mods), Decimal("0")) != Decimal(tot):
                            errors.append(f"Verified major {mid} conservation mismatch")

        expected_benyan = {key for key in BENYAN_PROGRAMS if key[0] in source_map}
        actual_benyan = seen_benyan
        if expected_benyan != actual_benyan:
            errors.append(f"Benyan identity coverage mismatch: missing {sorted(expected_benyan - actual_benyan)}, extra {sorted(actual_benyan - expected_benyan)}")
        if expected_major_ids:
            for key, old_mid in expected_major_ids.items():
                new_mid = actual_major_ids.get(key)
                if new_mid != old_mid:
                    errors.append(f"majorId stability mismatch for {key}: expected {old_mid}, got {new_mid}")
    finally:
        for doc in pdf_docs.values():
            doc.close()

    pdf_files = list(assets_dir.rglob("*.pdf"))
    if pdf_files:
        errors.append(f"Found {len(pdf_files)} forbidden PDF files inside assets_dir")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description="Build & verify curriculum v2 assets.")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--verify-only", action="store_true")
    mode.add_argument("--add-2023", metavar="PDF", type=Path, help="import the official 754-page 2023 edition")
    parser.add_argument("--skip-pdf-check", action="store_true")
    args = parser.parse_args()
    if args.add_2023:
        staging_dir = ASSETS_DIR.with_name(".curriculum-2023.staging")
        backup_dir = ASSETS_DIR.with_name(".curriculum-2023.backup")
        if staging_dir.exists() or backup_dir.exists():
            raise FileExistsError("An earlier 2023 asset import still has a staging or backup directory")
        try:
            shutil.copytree(ASSETS_DIR, staging_dir)
            add_official_2023(staging_dir, args.add_2023)
            errors = validate_curriculum_assets(
                staging_dir, check_pdfs=not args.skip_pdf_check, official_pdf=args.add_2023,
                expected_major_ids=_collect_expected_major_ids(ASSETS_DIR),
            )
            if not errors:
                publish_assets(staging_dir, backup_dir)
        finally:
            if staging_dir.exists():
                shutil.rmtree(staging_dir)
    else:
        if not args.verify_only:
            build_all()
        errors = validate_curriculum_assets(ASSETS_DIR, check_pdfs=not args.skip_pdf_check)
    all_json = list(ASSETS_DIR.rglob("*.json"))
    raw_bytes = sum(p.stat().st_size for p in all_json)
    zlib_bytes = sum(len(zlib.compress(p.read_bytes(), level=9)) for p in all_json)
    print(f"Curriculum v2 assets: {len(all_json)} files, raw={raw_bytes} B, zlib={zlib_bytes} B")
    if errors:
        print("VALIDATION ERRORS:", file=sys.stderr)
        for e in errors[:50]:
            print("  -", e, file=sys.stderr)
        if len(errors) > 50:
            print(f"  ... ({len(errors) - 50} more errors)", file=sys.stderr)
        return 1
    print("Curriculum v2 assets validation PASSED (0 errors).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
