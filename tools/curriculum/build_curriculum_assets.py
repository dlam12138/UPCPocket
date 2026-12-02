#!/usr/bin/env python3
"""Offline curriculum PDF parser & exact-Decimal credit verifier for :feature:curriculum.

Reads downloaded official UPC PDFs from .local/curriculum-pdfs/ (never committed to Git),
extracts major-level credit summaries + PDF page anchors, checks exact Decimal conservation,
and generates:
  - feature/curriculum/src/main/assets/curriculum/index.json
  - feature/curriculum/src/main/assets/curriculum/<cohort>/<collegeId>.json
  - .local/curriculum-audit.md

Usage:
  python tools/curriculum/build_curriculum_assets.py
  python tools/curriculum/build_curriculum_assets.py --verify-only
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import re
import sys
import zlib
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Any

import fitz
import pdfplumber

ROOT = Path(__file__).resolve().parents[2]
PDF_DIR = ROOT / ".local" / "curriculum-pdfs"
ASSETS_DIR = ROOT / "feature" / "curriculum" / "src" / "main" / "assets" / "curriculum"
AUDIT_PATH = ROOT / ".local" / "curriculum-audit.md"

DATA_VERSION = "2026.12.02"
DISCLAIMER = "以教务处最新公开文本及本人教务系统执行计划为准"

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
    {"sourceId": "2026_ne", "collegeId": "ne", "title": "2026级石大山能新能源学院培养方案（含本研）"},
    {"sourceId": "2026_auto", "collegeId": "auto", "title": "2026级控制科学与工程学院本科培养方案"},
    {"sourceId": "2026_computer", "collegeId": "computer", "title": "2026级青岛软件学院、计算机科学与技术学院本科培养方案"},
    {"sourceId": "2026_sfs", "collegeId": "sfs", "title": "2026级外国语学院本科培养方案"},
    {"sourceId": "2026_shl", "collegeId": "shl", "title": "2026级文法学院本科培养方案"},
]


def clean_text(text: str | None) -> str:
    if not text:
        return ""
    s = text.replace("\xa0", " ").replace("\u3000", " ").replace("\u200b", "").replace("\u2003", " ")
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
    # Reject lines that look like weeks/hours without standalone leading credit or parenthesized "5（不计入..." handled by caller
    m = re.match(r"^(\d+(?:\.\d+)?)\s*(?:学分|[（(]|$)", s)
    if not m:
        # Handle cases like "166 / 170" or range "160-165" -> return None so caller marks needs_review instead of guessing
        return None
    try:
        return Decimal(m.group(1))
    except InvalidOperation:
        return None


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
            # Stop only after we have collected real TOC lines and then hit a non-TOC page
            break
    return entries


def detect_offset(doc: fitz.Document, entries: list[tuple[str, int]]) -> int:
    """Determines `pdf_page_1based - printed_page` dynamically by matching anchor titles."""
    # Find first entry whose title appears cleanly as main heading on page `pg + offset`
    candidates: list[int] = []
    for title, printed_pg in entries[:25]:
        short = re.sub(r"[（(].*", "", title).strip()
        if len(short) < 2:
            continue
        for off in range(-2, 12):
            idx = printed_pg + off - 1
            if 0 <= idx < doc.page_count:
                lines = [clean_text(l) for l in doc[idx].get_text().splitlines() if clean_text(l)]
                if any(short in l and "····" not in l and "..." not in l for l in lines[:8]):
                    candidates.append(off)
                    break
    if not candidates:
        return 0
    return max(set(candidates), key=candidates.count)


def refine_pdf_page(doc: fitz.Document, approx_1based: int, title: str, college_name: str | None = None) -> int:
    """Finds exact 1-based physical PDF page near approx_1based where `title` header appears."""
    short = re.sub(r"[（(].*$", "", title).strip()
    lo = max(1, approx_1based - 3)
    hi = min(doc.page_count, approx_1based + 3)
    for pg in range(lo, hi + 1):
        lines = [clean_text(l) for l in doc[pg - 1].get_text().splitlines()[:10] if clean_text(l)]
        joined_top = " ".join(lines)
        if title in joined_top and "····" not in joined_top:
            return pg
    for pg in range(lo, hi + 1):
        lines = [clean_text(l) for l in doc[pg - 1].get_text().splitlines()[:10] if clean_text(l)]
        joined_top = " ".join(lines)
        if short and any(l.startswith(short) for l in lines) and "····" not in joined_top:
            return pg
    return max(1, min(doc.page_count, approx_1based))


def infer_major_metadata(pages_text: str, title: str, is_benyan: bool) -> dict[str, Any]:
    norm = clean_text(pages_text[:2500])
    code_m = re.search(r"专业代码[：:]\s*([0-9A-Za-z]+)", norm)
    years_m = re.search(r"学制[：:]\s*(\d+\s*年)", norm)
    if not years_m:
        benyan_yr = re.search(r"本硕(?:学习)?年限一般为\s*(\d+)\s*年.*?本硕博(?:学习)?年限一般为\s*(\d+)\s*年", norm)
        if benyan_yr:
            years_str = f"本硕{benyan_yr.group(1)}年 / 本硕博{benyan_yr.group(2)}年"
        else:
            years_str = None
    else:
        years_str = years_m.group(1).replace(" ", "")

    degree_m = re.search(r"(?:授予学位(?:类型)?|学位)[：:]\s*([^\s）)；;，,]+学士学位)", norm)
    if is_benyan or "本研" in title or "本硕" in norm:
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


def parse_standard_summary_from_tables(
    tables: list[list[list[str | None]]],
    page_text: str,
    next_tables: list[list[list[str | None]]] | None = None,
) -> dict[str, Any] | None:
    """Attempts to parse standard `课程类别 / 学分` table on a major's pages (supporting split across page boundary)."""
    for tb in tables:
        if len(tb) < 5:
            continue
        header_compact = "".join(clean_text(c).replace(" ", "") for c in tb[0] if c)
        if not ("学分" in header_compact and ("课程" in header_compact or "类别" in header_compact)):
            continue
        # Locate the "学分" column index in row 0
        credit_col = None
        for idx, cell in enumerate(tb[0]):
            if cell and "学分" in clean_text(cell).replace(" ", "") and "修读" not in clean_text(cell):
                credit_col = idx
                break
        if credit_col is None:
            continue

        # Pair each row with its effective credit column (allows next-page split tables with shifted merged columns)
        row_pairs: list[tuple[list[str], int]] = [([clean_text(c) for c in r], credit_col) for r in tb[1:]]
        has_grad_row = any("毕业总学分" in "".join(r).replace(" ", "") or "毕业最低学分" in "".join(r).replace(" ", "") for r, _ in row_pairs)
        if not has_grad_row and next_tables:
            nt0 = next_tables[0]
            if nt0 and any("毕业总学分" in clean_text(c).replace(" ", "") or "第二课堂" in clean_text(c).replace(" ", "") or "实践教学" in clean_text(c).replace(" ", "") for r in nt0[:6] for c in r if c):
                nt_col = credit_col
                for idx, cell in enumerate(nt0[0]):
                    if cell and "学分" in clean_text(cell).replace(" ", "") and "修读" not in clean_text(cell):
                        nt_col = idx
                        break
                start_nt = 1 if nt0[0] and "课程类别" in "".join(clean_text(c).replace(" ", "") for c in nt0[0] if c) else 0
                for r in nt0[start_nt:]:
                    row_pairs.append(([clean_text(c) for c in r], nt_col))

        additive_modules: list[dict[str, Any]] = []
        non_additive_stats: list[dict[str, Any]] = []
        second_classroom: dict[str, Any] | None = None
        grad_total: Decimal | None = None

        for cells, eff_col in row_pairs:
            if not any(cells):
                continue
            # Row label comes from columns strictly before eff_col
            label_parts = [c for c in cells[:eff_col] if c]
            if not label_parts:
                continue
            raw_label = label_parts[-1]
            label = normalize_module_label(raw_label)
            if label in ("通识教育课", "专业基础课", "自主发展") and len(label_parts) >= 2:
                label = normalize_module_label(label_parts[-1])

            raw_val = cells[eff_col] if eff_col < len(cells) else ""
            # Also check adjacent merged cells around eff_col if raw_val empty
            if not raw_val:
                for off in (1, -1):
                    j = eff_col + off
                    if 0 <= j < len(cells) and cells[j] and "%" not in cells[j] and "％" not in cells[j]:
                        raw_val = cells[j]
                        break

            # Stop if subtable "学期修读学分建议" begins
            if "学期" in "".join(label_parts):
                break

            val_dec = parse_credit_number(raw_val)

            if label == "毕业总学分":
                grad_total = val_dec
                continue
            if label == "第二课堂":
                # Capture rule from cell text or fallback to page prose
                rule_txt = raw_val if raw_val else None
                sc_val = val_dec
                if sc_val is None:
                    prose_m = re.search(r"第二课堂[^\n。；]*?(?:要求的|取得)\s*(\d+(?:\.\d+)?)\s*学分", clean_text(page_text))
                    if prose_m:
                        sc_val = Decimal(prose_m.group(1))
                        rule_txt = f"需取得第二课堂 {dec_str(sc_val)} 学分（不计入毕业总学分）"
                second_classroom = {
                    "minCredits": dec_str(sc_val),
                    "includedInTotal": False,
                    "ruleText": rule_txt or "不计入毕业总学分，按学校《第二课堂成绩单》实施细则审核",
                }
                continue
            if label in ("实践教学（含课内实验）", "集中性实践教学环节"):
                if val_dec is not None:
                    non_additive_stats.append(
                        {
                            "name": label,
                            "credits": dec_str(val_dec),
                            "includedInTotal": False,
                            "note": "重叠统计口径，不计入毕业总学分加和",
                        }
                    )
                continue
            if label in (
                "通识必修课程",
                "通识选修课程",
                "大类基础课程",
                "学科基础课程",
                "专业基础课程",
                "专业必修课程",
                "专业选修课程",
                "跨学科课程",
            ):
                # If the official table left this optional module cell completely blank (and no percentage), omit unused zero row
                tail_non_empty = [c for c in cells[eff_col:] if c]
                if val_dec is None and not raw_val and not tail_non_empty:
                    continue
                additive_modules.append(
                    {
                        "name": label,
                        "minCredits": dec_str(val_dec),
                    }
                )

        if additive_modules or grad_total is not None:
            # Fill secondClassroom from prose if row wasn't present in table
            if second_classroom is None:
                prose_m = re.search(r"第二课堂[^\n。；]*?(?:要求的|取得)\s*(\d+(?:\.\d+)?)\s*学分", clean_text(page_text))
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
                "graduationMinCredits": dec_str(grad_total),
                "additiveModules": additive_modules,
                "nonAdditiveStats": non_additive_stats,
                "secondClassroom": second_classroom,
                "trackRules": [],
            }
    return None


def parse_benyan_summary_from_tables(tables: list[list[list[str | None]]], page_text: str) -> dict[str, Any] | None:
    """Parses `培养方向 | 必修(本科,硕士,博士) | 选修(...) | 总学分(...)` integrated plan tables."""
    for tb in tables:
        if len(tb) < 3:
            continue
        r0 = "".join(clean_text(c) for c in tb[0])
        r1 = "".join(clean_text(c) for c in tb[1])
        if ("必修" in r0 or "培养方向" in r0) and "总学分" in r0 and "本科" in r1 and "硕士" in r1:
            # Find indices of 本科 under 必修, 选修, 总学分 (expected 3 occurrences of 本科)
            benke_cols = [i for i, c in enumerate(tb[1]) if c and clean_text(c) == "本科"]
            if len(benke_cols) < 3:
                continue
            req_col, elec_col, tot_col = benke_cols[0], benke_cols[1], benke_cols[2]
            track_rules: list[str] = []
            parsed_rows: list[tuple[str, Decimal | None, Decimal | None, Decimal | None]] = []
            for row in tb[2:]:
                cells = [clean_text(c) for c in row]
                if not any(cells):
                    continue
                direction = (cells[0] if req_col > 0 else "") or "本研一体化"
                req_d = parse_credit_number(cells[req_col] if req_col < len(cells) else None)
                elec_d = parse_credit_number(cells[elec_col] if elec_col < len(cells) else None)
                tot_d = parse_credit_number(cells[tot_col] if tot_col < len(cells) else None)
                ms_d = parse_credit_number(cells[tot_col + 1] if tot_col + 1 < len(cells) else None)
                phd_d = parse_credit_number(cells[tot_col + 2] if tot_col + 2 < len(cells) else None)
                parsed_rows.append((direction, req_d, elec_d, tot_d))
                ms_str = f"硕士阶段累计 {dec_str(ms_d)} 学分" if ms_d is not None else ""
                phd_str = f"、博士阶段累计 {dec_str(phd_d)} 学分" if phd_d is not None else ""
                track_rules.append(
                    f"{direction}：本科阶段必修 {dec_str(req_d) or '待核对'} + 选修 {dec_str(elec_d) or '待核对'} = 总学分 {dec_str(tot_d) or '待核对'}"
                    + (f"（{ms_str}{phd_str}）" if ms_str or phd_str else "")
                )
            if not parsed_rows:
                continue
            # Use first/identical undergraduate values; if directions differ in credits, mark needs_review
            unique_vals = {(r, e, t) for _, r, e, t in parsed_rows}
            _, req0, elec0, tot0 = parsed_rows[0]
            multi_diff = len(unique_vals) > 1
            return {
                "kind": "benyan",
                "graduationMinCredits": dec_str(tot0) if not multi_diff else None,
                "additiveModules": [
                    {"name": "本科阶段必修课程", "minCredits": dec_str(req0) if not multi_diff else None},
                    {"name": "本科阶段选修课程", "minCredits": dec_str(elec0) if not multi_diff else None},
                ],
                "nonAdditiveStats": [],
                "secondClassroom": None,
                "trackRules": track_rules,
                "multiDirectionMismatch": multi_diff,
            }
    return None


def verify_major_conservation(parsed: dict[str, Any] | None, notes: list[str]) -> tuple[str, str | None]:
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


def make_major_id(cohort: str, college_id: str, major_name: str, seq: int) -> str:
    h = hashlib.sha1(f"{cohort}|{college_id}|{major_name}|{seq}".encode("utf-8")).hexdigest()[:8]
    return f"{cohort}-{college_id}-{h}"


def parse_major_span(
    doc: fitz.Document,
    plumber_pdf: Any,
    cohort: str,
    college_id: str,
    college_name: str,
    major_name: str,
    start_pdf_page: int,
    end_pdf_page: int,
    printed_page: int | None,
    source_id: str,
    seq: int,
    force_benyan: bool = False,
) -> dict[str, Any]:
    span_end = min(doc.page_count, max(start_pdf_page, end_pdf_page))
    span_text = "\n".join(doc[p - 1].get_text() for p in range(start_pdf_page, min(span_end + 1, start_pdf_page + 5)))

    meta = infer_major_metadata(span_text, major_name, force_benyan)

    parsed: dict[str, Any] | None = None
    notes: list[str] = []
    # Fast C-level text prefilter via PyMuPDF before invoking pdfplumber table extraction
    for pno in range(start_pdf_page, min(doc.page_count, start_pdf_page + 12) + 1):
        txt_fast = (doc[pno - 1].get_text() or "").replace(" ", "")
        if not any(k in txt_fast for k in ("课程类别", "毕业总学分", "培养方向", "总学分")):
            continue
        page = plumber_pdf.pages[pno - 1]
        txt = page.extract_text() or txt_fast
        tables = page.extract_tables() or []
        next_tables = (
            plumber_pdf.pages[pno].extract_tables() or []
            if pno < doc.page_count and any(k in (doc[pno].get_text() or "") for k in ("毕业总学分", "第二课堂", "实践教学"))
            else None
        )
        if meta["programType"] == "本研一体" or ("硕士" in txt and "博士" in txt and "总学分" in txt):
            parsed = parse_benyan_summary_from_tables(tables, txt)
        if parsed is None:
            parsed = parse_standard_summary_from_tables(tables, txt, next_tables=next_tables)
        if parsed is not None:
            break

    if meta["programType"] == "本研一体":
        notes.append("本研一体方案仅将本科阶段学分计入本科毕业口径，硕/博阶段要求单列展示")

    status, ver_note = verify_major_conservation(parsed, notes)

    entry: dict[str, Any] = {
        "majorId": make_major_id(cohort, college_id, major_name, seq),
        "majorName": major_name,
        "programType": meta["programType"],
        "verificationStatus": status,
        "additiveModules": parsed["additiveModules"] if parsed else [],
        "nonAdditiveStats": parsed["nonAdditiveStats"] if parsed else [],
        "trackRules": parsed["trackRules"] if parsed else [],
        "sourceId": source_id,
        "pdfPage": start_pdf_page,
        "notes": notes,
    }
    if meta["majorCode"]:
        entry["majorCode"] = meta["majorCode"]
    if meta["degreeType"]:
        entry["degreeType"] = meta["degreeType"]
    if meta["studyYears"]:
        entry["studyYears"] = meta["studyYears"]
    if parsed and parsed.get("graduationMinCredits") is not None:
        entry["graduationMinCredits"] = parsed["graduationMinCredits"]
    if parsed and parsed.get("secondClassroom") is not None:
        entry["secondClassroom"] = parsed["secondClassroom"]
    if ver_note:
        entry["verificationNote"] = ver_note
    if printed_page is not None:
        entry["printedPage"] = printed_page
    return entry


def parse_2025_all() -> dict[str, list[dict[str, Any]]]:
    """Parses all college & major spans from `2025_all.pdf`."""
    pdf_path = PDF_DIR / "2025_all.pdf"
    doc = fitz.open(str(pdf_path))
    toc_entries = parse_toc_lines(doc, max_toc_pages=8)
    offset = detect_offset(doc, toc_entries)

    # Map TOC entries into college buckets
    college_name_to_id = {v: k for k, v in COLLEGE_META.items()}
    college_name_to_id["经济与管理学院"] = "sem"
    college_name_to_id["新能源学院"] = "ne"

    current_cid: str | None = None
    items_with_pages: list[tuple[str, str, int, int]] = []  # (cid, title, printed_pg, pdf_pg)

    for title, printed_pg in toc_entries:
        if "一览表" in title or "细则" in title or "通识教育选修课程" in title:
            continue
        if title in college_name_to_id:
            current_cid = college_name_to_id[title]
            continue
        if current_cid is None:
            continue
        pdf_pg = refine_pdf_page(doc, printed_pg + offset, title)
        items_with_pages.append((current_cid, title, printed_pg, pdf_pg))

    by_college: dict[str, list[dict[str, Any]]] = {}
    with pdfplumber.open(str(pdf_path)) as plumber_pdf:
        for idx, (cid, title, printed_pg, start_pg) in enumerate(items_with_pages):
            next_pg = items_with_pages[idx + 1][3] - 1 if idx + 1 < len(items_with_pages) else 825
            if title.endswith("类") and "实验班" not in title and "本研" not in title:
                has_credit_table = any(
                    any(k in (doc[p - 1].get_text() or "") for k in ("毕业总学分", "课程类别"))
                    for p in range(start_pg, min(next_pg, start_pg + 4) + 1)
                    if 1 <= p <= doc.page_count
                )
                if not has_credit_table:
                    continue

            majors_for_c = by_college.setdefault(cid, [])
            major_obj = parse_major_span(
                doc=doc,
                plumber_pdf=plumber_pdf,
                cohort="2025",
                college_id=cid,
                college_name=COLLEGE_META[cid],
                major_name=title,
                start_pdf_page=start_pg,
                end_pdf_page=max(start_pg, next_pg),
                printed_page=printed_pg,
                source_id="2025_all",
                seq=len(majors_for_c) + 1,
            )
            majors_for_c.append(major_obj)
    doc.close()
    return by_college


def infer_college_from_benyan_title(title: str, page_text: str) -> str:
    txt = title + " " + page_text[:600]
    mapping = [
        (("地学", "地球科学", "地球物理", "地质学", "资源勘查"), "geori"),
        (("石油工程", "海洋油气", "碳储", "能源工程（未来"), "pe"),
        (("化工", "化学工程", "环境科学", "生物工程", "应用化学"), "cce"),
        (("机械", "机电", "安全工程", "车辆", "智能制造"), "cmee"),
        (("储运", "建筑", "土木", "工程力学"), "cj"),
        (("材料",), "mse"),
        (("新能源", "储能", "过程装备", "电气", "动力", "碳中和"), "ne"),
        (("海洋", "测绘", "遥感", "空间"), "ocean"),
        (("控制", "自动化", "测控", "智能", "机器人"), "auto"),
        (("计算机", "软件", "人工智能"), "computer"),
        (("数学", "物理", "光电", "理科实验班", "荟萃"), "sci"),
        (("经济", "管理", "金融", "会计"), "sem"),
    ]
    for keys, cid in mapping:
        if any(k in txt for k in keys):
            return cid
    return "geori"


def parse_2025_benyan() -> dict[str, list[dict[str, Any]]]:
    """Parses `2025_benyan.pdf` (本研一体班) and merges into corresponding 2025 college shards."""
    pdf_path = PDF_DIR / "2025_benyan.pdf"
    if not pdf_path.exists():
        return {}
    doc = fitz.open(str(pdf_path))
    toc_entries = parse_toc_lines(doc, max_toc_pages=3)
    offset = detect_offset(doc, toc_entries)
    spans: list[tuple[str, int, int]] = []
    for title, printed_pg in toc_entries:
        pdf_pg = refine_pdf_page(doc, printed_pg + offset, title)
        spans.append((title, printed_pg, pdf_pg))

    by_college: dict[str, list[dict[str, Any]]] = {}
    with pdfplumber.open(str(pdf_path)) as plumber_pdf:
        for idx, (title, printed_pg, start_pg) in enumerate(spans):
            next_pg = spans[idx + 1][2] - 1 if idx + 1 < len(spans) else doc.page_count
            page_txt = doc[start_pg - 1].get_text() if 1 <= start_pg <= doc.page_count else ""
            cid = infer_college_from_benyan_title(title, page_txt)
            clean_title = re.sub(r"培养方案$", "", title).strip()
            majors_for_c = by_college.setdefault(cid, [])
            major_obj = parse_major_span(
                doc=doc,
                plumber_pdf=plumber_pdf,
                cohort="2025",
                college_id=cid,
                college_name=COLLEGE_META[cid],
                major_name=clean_title,
                start_pdf_page=start_pg,
                end_pdf_page=max(start_pg, next_pg),
                printed_page=printed_pg,
                source_id="2025_benyan",
                seq=100 + len(majors_for_c) + 1,
                force_benyan=True,
            )
            majors_for_c.append(major_obj)
    doc.close()
    return by_college


def parse_2026_booklet(spec: dict[str, str]) -> list[dict[str, Any]]:
    source_id = spec["sourceId"]
    cid = spec["collegeId"]
    pdf_path = PDF_DIR / f"{source_id}.pdf"
    doc = fitz.open(str(pdf_path))

    # Use PDF outline if available and rich, else printed 目录
    outline = doc.get_toc()
    candidates: list[tuple[str, int | None, int]] = []  # (title, printed_pg, pdf_pg)
    if len(outline) >= 3:
        for _lvl, title, pdf_pg in outline:
            t = clean_text(title)
            if t in ("扉页", "目录", "目 录", "使用说明") or "通识教育选修" in t:
                continue
            candidates.append((t, None, pdf_pg))
    else:
        toc_entries = parse_toc_lines(doc, max_toc_pages=5)
        offset = detect_offset(doc, toc_entries)
        for t, printed_pg in toc_entries:
            if "通识教育选修" in t:
                continue
            pdf_pg = refine_pdf_page(doc, printed_pg + offset, t)
            candidates.append((t, printed_pg, pdf_pg))

    # Build spans and skip pure 大类 intro pages without summary credit table
    majors: list[dict[str, Any]] = []
    with pdfplumber.open(str(pdf_path)) as plumber_pdf:
        for idx, (title, printed_pg, start_pg) in enumerate(candidates):
            next_pg = candidates[idx + 1][2] - 1 if idx + 1 < len(candidates) else doc.page_count
            if title.endswith("类") and "本研" not in title:
                has_credit_table = any(
                    any(k in (doc[p - 1].get_text() or "") for k in ("毕业总学分", "课程类别", "培养方向"))
                    for p in range(start_pg, min(next_pg, start_pg + 4) + 1)
                    if 1 <= p <= doc.page_count
                )
                if not has_credit_table:
                    continue

            major_obj = parse_major_span(
                doc=doc,
                plumber_pdf=plumber_pdf,
                cohort="2026",
                college_id=cid,
                college_name=COLLEGE_META[cid],
                major_name=title,
                start_pdf_page=start_pg,
                end_pdf_page=max(start_pg, next_pg),
                printed_page=printed_pg,
                source_id=source_id,
                seq=len(majors) + 1,
            )
            majors.append(major_obj)
    doc.close()
    return majors


def build_all() -> None:
    manifest_path = PDF_DIR / "manifest.json"
    if not manifest_path.exists():
        raise FileNotFoundError(f"Missing {manifest_path}; download official PDFs into {PDF_DIR} first.")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    checked_on = dt.date.today().isoformat()

    # Clear previous generated json
    if ASSETS_DIR.exists():
        for p in ASSETS_DIR.rglob("*.json"):
            p.unlink()
    (ASSETS_DIR / "2025").mkdir(parents=True, exist_ok=True)
    (ASSETS_DIR / "2026").mkdir(parents=True, exist_ok=True)

    sources_list: list[dict[str, Any]] = []

    def add_source(sid: str, cohort: str, title: str) -> None:
        m = manifest[sid]
        sources_list.append(
            {
                "sourceId": sid,
                "cohort": cohort,
                "title": title,
                "officialUrl": m["officialUrl"],
                "sourcePageUrl": m["sourcePageUrl"],
                "pdfSha256": m["sha256"],
                "pageCount": m["pages"],
                "checkedOn": checked_on,
            }
        )

    add_source("2025_all", "2025", "中国石油大学（华东）2025级普通本科培养方案汇编")
    if "2025_benyan" in manifest:
        add_source("2025_benyan", "2025", "中国石油大学（华东）2025级本研一体班培养方案汇编")

    # 1. Build 2025 shards
    m2025 = parse_2025_all()
    b2025 = parse_2025_benyan()
    for cid, extra in b2025.items():
        m2025.setdefault(cid, []).extend(extra)

    cohort_2025_colleges: list[dict[str, Any]] = []
    for cid, college_name in COLLEGE_META.items():
        majors = m2025.get(cid, [])
        if not majors:
            continue
        shard_rel = f"2025/{cid}.json"
        (ASSETS_DIR / shard_rel).write_text(
            json.dumps(
                {"cohort": "2025", "collegeId": cid, "collegeName": college_name, "majors": majors},
                ensure_ascii=False,
                separators=(",", ":"),
            ),
            encoding="utf-8",
        )
        v_cnt = sum(1 for m in majors if m["verificationStatus"] == "verified")
        r_cnt = len(majors) - v_cnt
        cohort_2025_colleges.append(
            {
                "collegeId": cid,
                "collegeName": college_name,
                "shardFile": shard_rel,
                "majorCount": len(majors),
                "verifiedCount": v_cnt,
                "needsReviewCount": r_cnt,
            }
        )
        print(f"[2025] {cid:10s}: {len(majors):2d} majors (verified={v_cnt}, needs_review={r_cnt})")

    # 2. Build 2026 shards
    cohort_2026_colleges: list[dict[str, Any]] = []
    for spec in BOOKLET_SPECS_2026:
        sid = spec["sourceId"]
        cid = spec["collegeId"]
        if sid not in manifest:
            continue
        add_source(sid, "2026", spec["title"])
        majors = parse_2026_booklet(spec)
        if not majors:
            continue
        shard_rel = f"2026/{cid}.json"
        (ASSETS_DIR / shard_rel).write_text(
            json.dumps(
                {"cohort": "2026", "collegeId": cid, "collegeName": COLLEGE_META[cid], "majors": majors},
                ensure_ascii=False,
                separators=(",", ":"),
            ),
            encoding="utf-8",
        )
        v_cnt = sum(1 for m in majors if m["verificationStatus"] == "verified")
        r_cnt = len(majors) - v_cnt
        cohort_2026_colleges.append(
            {
                "collegeId": cid,
                "collegeName": COLLEGE_META[cid],
                "shardFile": shard_rel,
                "majorCount": len(majors),
                "verifiedCount": v_cnt,
                "needsReviewCount": r_cnt,
            }
        )
        print(f"[2026] {cid:10s}: {len(majors):2d} majors (verified={v_cnt}, needs_review={r_cnt})")

    index_payload = {
        "schemaVersion": 1,
        "dataVersion": DATA_VERSION,
        "checkedOn": checked_on,
        "disclaimer": DISCLAIMER,
        "sources": sources_list,
        "cohorts": [
            {
                "cohort": "2026",
                "label": "2026 级",
                "coverageType": "partial_colleges",
                "coverageNote": f"已收录 {len(cohort_2026_colleges)} 个学院已公开且文本层可核验的 2026 级培养方案分册；未公开或扫描版学院暂不收录。",
                "colleges": cohort_2026_colleges,
            },
            {
                "cohort": "2025",
                "label": "2025 级",
                "coverageType": "university_handbook",
                "coverageNote": "收录教务处 2025 级普通本科培养方案汇编及 2025 级本研一体班汇编全校各学院专业。",
                "colleges": cohort_2025_colleges,
            },
        ],
    }
    (ASSETS_DIR / "index.json").write_text(
        json.dumps(index_payload, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )

    write_audit_report(index_payload)


def write_audit_report(index_payload: dict[str, Any]) -> None:
    lines = ["# 培养方案解析与 Decimal 核验报告", "", f"- Checked On: {index_payload['checkedOn']}", ""]
    for cohort_entry in index_payload["cohorts"]:
        c_label = cohort_entry["label"]
        total_m = sum(c["majorCount"] for c in cohort_entry["colleges"])
        total_v = sum(c.get("verifiedCount", 0) for c in cohort_entry["colleges"])
        total_r = sum(c.get("needsReviewCount", 0) for c in cohort_entry["colleges"])
        lines.append(f"## {c_label}（共 {total_m} 个专业/方向：verified={total_v}, needs_review={total_r}）")
        lines.append("")
        for col in cohort_entry["colleges"]:
            shard = json.loads((ASSETS_DIR / col["shardFile"]).read_text(encoding="utf-8"))
            needs = [m for m in shard["majors"] if m["verificationStatus"] != "verified"]
            if needs:
                lines.append(f"### {col['collegeName']} ({col['collegeId']}) — needs_review={len(needs)}/{col['majorCount']}")
                for m in needs:
                    lines.append(
                        f"- `{m['majorName']}` (pdfPage={m['pdfPage']}): {m.get('verificationNote')} | modules={m.get('additiveModules')} | total={m.get('graduationMinCredits')}"
                    )
                lines.append("")
    AUDIT_PATH.parent.mkdir(parents=True, exist_ok=True)
    AUDIT_PATH.write_text("\n".join(lines), encoding="utf-8")


def validate_curriculum_assets(assets_dir: Path) -> list[str]:
    errors: list[str] = []
    idx_path = assets_dir / "index.json"
    if not idx_path.exists():
        return [f"Missing {idx_path}"]
    idx = json.loads(idx_path.read_text(encoding="utf-8"))
    source_map = {s["sourceId"]: s for s in idx.get("sources", [])}
    for sid, src in source_map.items():
        if not is_valid_upc_https_url(src.get("officialUrl")):
            errors.append(f"Source {sid} invalid officialUrl: {src.get('officialUrl')}")
        if src.get("sourcePageUrl") and not is_valid_upc_https_url(src.get("sourcePageUrl")):
            errors.append(f"Source {sid} invalid sourcePageUrl: {src.get('sourcePageUrl')}")

    seen_major_ids: set[str] = set()
    for cohort_obj in idx.get("cohorts", []):
        for col in cohort_obj.get("colleges", []):
            shard_path = assets_dir / col["shardFile"]
            if not shard_path.exists():
                errors.append(f"Missing shard {col['shardFile']}")
                continue
            shard = json.loads(shard_path.read_text(encoding="utf-8"))
            majors = shard.get("majors", [])
            if len(majors) != col.get("majorCount"):
                errors.append(f"{col['shardFile']} count mismatch")
            for m in majors:
                mid = m.get("majorId")
                if not mid or mid in seen_major_ids:
                    errors.append(f"Duplicate/missing majorId {mid}")
                seen_major_ids.add(str(mid))
                sid = m.get("sourceId")
                src = source_map.get(sid)
                if not src:
                    errors.append(f"Major {mid} unknown sourceId {sid}")
                else:
                    p = m.get("pdfPage", 0)
                    if not isinstance(p, int) or p < 1 or p > src["pageCount"]:
                        errors.append(f"Major {mid} invalid pdfPage={p} (max {src['pageCount']})")
                # Verify BigDecimal-exact conservation on every `verified` major
                if m.get("verificationStatus") == "verified":
                    tot = m.get("graduationMinCredits")
                    mods = m.get("additiveModules", [])
                    if tot is None or not mods or any(x.get("minCredits") is None for x in mods):
                        errors.append(f"Verified major {mid} missing total or module credit")
                    else:
                        s = sum((Decimal(x["minCredits"]) for x in mods), Decimal("0"))
                        if s != Decimal(tot):
                            errors.append(f"Verified major {mid} Decimal mismatch: sum={s} != {tot}")
                for na in m.get("nonAdditiveStats", []):
                    if na.get("includedInTotal") is not False:
                        errors.append(f"Major {mid} nonAdditiveStat includedInTotal != false")
                sc = m.get("secondClassroom")
                if sc is not None and sc.get("includedInTotal") is not False:
                    errors.append(f"Major {mid} secondClassroom includedInTotal != false")

    total_zlib = sum(len(zlib.compress(p.read_bytes(), level=9)) for p in assets_dir.rglob("*.json"))
    if total_zlib > 1024 * 1024:
        errors.append(f"Compressed size {total_zlib} exceeds 1 MiB limit")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description="Build and validate curriculum assets.")
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()

    if not args.verify_only:
        build_all()

    errors = validate_curriculum_assets(ASSETS_DIR)
    all_json = list(ASSETS_DIR.rglob("*.json"))
    raw_bytes = sum(p.stat().st_size for p in all_json)
    zlib_bytes = sum(len(zlib.compress(p.read_bytes(), level=9)) for p in all_json)
    print(f"Curriculum assets: {len(all_json)} files, raw={raw_bytes} bytes, zlib={zlib_bytes} bytes (limit 1048576)")
    if errors:
        print("VALIDATION ERRORS:", file=sys.stderr)
        for e in errors:
            print("  -", e, file=sys.stderr)
        return 1
    print("Curriculum assets validation PASSED (0 errors).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
