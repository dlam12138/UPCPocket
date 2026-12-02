#!/usr/bin/env python3
"""Read-only official faculty roster builder & privacy validator for :feature:directory.

Fetches ONLY public faculty list pages from *.upc.edu.cn, extracts strictly whitelisted
directory metadata (facultyId, name, department, title, pinyin, initials, officialProfileUrl),
enforces zero-personal-contact-info guards, and writes:
  - feature/directory/src/main/assets/faculty/index.json
  - feature/directory/src/main/assets/faculty/<collegeId>.json

Usage:
  python tools/faculty/build_faculty_assets.py
  python tools/faculty/build_faculty_assets.py --verify-only
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import re
import ssl
import sys
import urllib.parse
import urllib.request
import zlib
from pathlib import Path
from typing import Any

from bs4 import BeautifulSoup
from pypinyin import Style, lazy_pinyin

ROOT = Path(__file__).resolve().parents[2]
ASSETS_DIR = ROOT / "feature" / "directory" / "src" / "main" / "assets" / "faculty"
REPORT_PATH = ROOT / ".local" / "faculty-audit.json"

DATA_VERSION = "2026.12.02"
SOURCE_NOTE = (
    "仅收录各学院公开师资名录与官方主页链接，不收录个人通讯方式；信息以学院官网为准"
)

ALLOWED_INDEX_KEYS = {
    "schemaVersion",
    "dataVersion",
    "checkedOn",
    "sourceNote",
    "totalCount",
    "colleges",
}
ALLOWED_COLLEGE_INDEX_KEYS = {
    "collegeId",
    "collegeName",
    "shortName",
    "directoryUnitId",
    "officialRosterUrl",
    "shardFile",
    "count",
    "coverageStatus",
}
ALLOWED_SHARD_KEYS = {"collegeId", "checkedOn", "rosterSourceUrl", "faculty"}
ALLOWED_FACULTY_KEYS = {
    "facultyId",
    "name",
    "department",
    "title",
    "pinyin",
    "initials",
    "officialProfileUrl",
}

MOBILE_RE = re.compile(r"(?<!\d)1[3-9]\d{9}(?!\d)")
EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
LANDLINE_RE = re.compile(r"(?<!\d)0\d{2,3}[- ]?\d{7,8}(?!\d)")
FORBIDDEN_WORDS_RE = re.compile(r"(?:手机|移动电话|办公电话|(?<![A-Za-z])QQ(?![A-Za-z])|微信号|微信|E-?mail|电子邮箱)", re.I)

SSL_CTX = ssl.create_default_context()
USER_AGENT = "Mozilla/5.0 (compatible; UPCPocketDirectoryBot/1.0; +https://github.com/dlam12138/UPCPocket)"


def fetch_text(url: str, timeout: int = 20) -> tuple[str, str]:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, context=SSL_CTX, timeout=timeout) as resp:
        data = resp.read()
        final_url = resp.geturl()
    for enc in ("utf-8", "gb18030", "latin-1"):
        try:
            return data.decode(enc), final_url
        except UnicodeDecodeError:
            continue
    return data.decode("utf-8", errors="replace"), final_url


def is_valid_upc_https_url(url: str | None) -> bool:
    if not url or not isinstance(url, str):
        return False
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https":
        return False
    if parsed.username or parsed.password:
        return False
    host = (parsed.hostname or "").lower()
    return host == "upc.edu.cn" or host.endswith(".upc.edu.cn")


def normalize_upc_https_url(raw_url: str | None, base_url: str) -> str | None:
    if not raw_url:
        return None
    raw = raw_url.strip()
    if not raw or raw.startswith("javascript:") or raw.startswith("mailto:") or raw == "#":
        return None
    joined = urllib.parse.urljoin(base_url, raw)
    parsed = urllib.parse.urlparse(joined)
    if parsed.scheme not in ("http", "https"):
        return None
    host = (parsed.hostname or "").lower()
    if not (host == "upc.edu.cn" or host.endswith(".upc.edu.cn")):
        return None
    # WebPlus pages under *.upc.edu.cn share the valid TLS cert on https://
    upgraded = parsed._replace(scheme="https").geturl()
    return upgraded if is_valid_upc_https_url(upgraded) else None


def clean_text(text: str | None) -> str:
    if not text:
        return ""
    text = text.replace("\xa0", " ").replace("\u3000", " ").replace("\u200b", "")
    return re.sub(r"\s+", " ", text).strip()


def clean_person_name(raw: str) -> str:
    s = clean_text(raw)
    # Remove spaces between CJK characters (e.g., "金 鑫" -> "金鑫")
    s = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "", s)
    # Remove trailing annotations like "（中文简介）" "（72）" "(68)" "（特任教授）"
    s = re.sub(r"[（(][^）)]*(?:简介|教授|副教授|讲师|研究员|\d+)[^）)]*[）)]", "", s)
    s = re.sub(r"[（(]\d+[）)]", "", s)
    # Drop stray suffixes/digits
    s = re.sub(r"^\d+[.、\s]+", "", s)
    s = s.strip(" ：:、，,·|")
    return s


def looks_like_name(name: str) -> bool:
    if not name or len(name) < 2 or len(name) > 20:
        return False
    bad_keywords = (
        "教授",
        "副教授",
        "讲师",
        "研究员",
        "名录",
        "师资",
        "学院",
        "大学",
        "中心",
        "委员会",
        "实验室",
        "团队",
        "简介",
        "第一页",
        "下一页",
        "上一页",
        "最后页",
        "返回",
        "教研室",
        "博士后",
        "实验人员",
        "专任教师",
        "按拼音",
        "按职称",
        "办公室",
        "研究领域",
        "研究方向",
    )
    if any(k in name for k in bad_keywords):
        return False
    if re.search(r"[@\d：:]", name):
        return False
    # Must contain CJK characters or standard Latin name characters
    return bool(re.search(r"[\u4e00-\u9fff·•]|^[A-Za-z][A-Za-z .'-]{1,19}$", name))


def normalize_title(raw: str | None) -> str | None:
    if not raw:
        return None
    s = clean_text(raw)
    if not s or s in ("无", "-", "--", "暂无", "其他"):
        return None
    # Strip trailing parenthetical counts like "教授（共35人）"
    s = re.sub(r"[（(]\s*(?:共)?\d+\s*人\s*[）)]", "", s).strip()
    # Normalize "正高"/"副高"/"中级" if explicit or keep readable rank
    return s or None


def make_pinyin(name: str) -> tuple[str, str]:
    cjk_only = re.sub(r"[^\u4e00-\u9fff]", "", name)
    if cjk_only:
        syllables = lazy_pinyin(cjk_only, style=Style.NORMAL)
        full = "".join(re.sub(r"[^a-zA-Z]", "", py).lower() for py in syllables)
        initials = "".join(py[0].lower() for py in syllables if py and py[0].isalpha())
        if full:
            return full, initials
    ascii_letters = re.sub(r"[^a-zA-Z\s]", "", name).lower().strip()
    words = [w for w in ascii_letters.split() if w]
    full = "".join(words) or "unknown"
    initials = "".join(w[0] for w in words) or full[0]
    return full, initials


def deterministic_faculty_id(college_id: str, name: str, department: str | None, profile_url: str | None) -> str:
    payload = f"{college_id}|{name}|{department or ''}|{profile_url or ''}"
    digest = hashlib.sha1(payload.encode("utf-8")).hexdigest()[:10]
    return f"{college_id}-{digest}"


def normalize_entry(
    college_id: str,
    name: str,
    department: str | None = None,
    title: str | None = None,
    profile_url: str | None = None,
) -> dict[str, Any] | None:
    cleaned_name = clean_person_name(name)
    if not looks_like_name(cleaned_name):
        return None
    cleaned_dept = clean_text(department) if department else None
    if cleaned_dept:
        cleaned_dept = re.sub(r"[（(]\s*(?:共)?\d+\s*人\s*[）)]", "", cleaned_dept)
        cleaned_dept = re.sub(r"^[【\[]|[】\]]$", "", cleaned_dept)
        cleaned_dept = re.sub(r"[·•]\s*\d+\s*人$", "", cleaned_dept).strip()
    cleaned_title = normalize_title(title)
    safe_url = profile_url if is_valid_upc_https_url(profile_url) else None
    py_full, py_init = make_pinyin(cleaned_name)
    item: dict[str, Any] = {
        "facultyId": deterministic_faculty_id(college_id, cleaned_name, cleaned_dept, safe_url),
        "name": cleaned_name,
        "pinyin": py_full,
        "initials": py_init,
    }
    if cleaned_dept:
        item["department"] = cleaned_dept
    if cleaned_title:
        item["title"] = cleaned_title
    if safe_url:
        item["officialProfileUrl"] = safe_url
    return item


def pick_best_cell_link(td: Any, person_name: str, base_url: str) -> str | None:
    anchors = td.find_all("a", href=True)
    if not anchors:
        return None
    target = clean_person_name(person_name)
    for a in anchors:
        a_txt = clean_person_name(a.get_text())
        if a_txt and (a_txt == target or target in a_txt or a_txt in target):
            u = normalize_upc_https_url(a["href"], base_url)
            if u:
                return u
    for a in anchors:
        if clean_text(a.get_text()):
            u = normalize_upc_https_url(a["href"], base_url)
            if u:
                return u
    return None


def parse_jsonbox_js(college_id: str, js_url: str) -> list[dict[str, Any]]:
    raw_js, final_url = fetch_text(js_url)
    # Extract array literal after '=' and parse forgiving JS single-quoted object keys/values
    start = raw_js.find("[")
    end = raw_js.rfind("]")
    if start == -1 or end == -1:
        raise ValueError(f"Could not locate jsonBox array in {js_url}")
    array_src = raw_js[start : end + 1]
    # Remove JS line/block comments and trailing commas
    array_src = re.sub(r"//[^\n]*", "", array_src)
    # Extract object blocks `{ ... }`
    items: list[dict[str, Any]] = []
    for block in re.findall(r"\{([^{}]*)\}", array_src, re.S):
        fields: dict[str, str] = {}
        for m in re.finditer(r"""(?:['"]?(\w+)['"]?)\s*:\s*(?:'([^']*)'|"([^"]*)")""", block, re.S):
            key = m.group(1)
            val = m.group(2) if m.group(2) is not None else (m.group(3) or "")
            fields[key] = clean_text(val)
        name = fields.get("name", "")
        dep = fields.get("dep") or None
        prof = fields.get("professor") or None
        tutor = fields.get("tutor") or None
        title = prof
        if prof and tutor and prof != tutor:
            # Keep concise title without noisy redundancy
            title = f"{prof} · {tutor}" if len(tutor) <= 18 else prof
        url = normalize_upc_https_url(fields.get("add"), final_url)
        entry = normalize_entry(college_id, name, dep, title, url)
        if entry:
            items.append(entry)
    return items


def parse_inline_parenthetical_table(college_id: str, url: str, container_selector: str) -> list[dict[str, Any]]:
    """Parses geori / cce tables where cells look like `姓名（教授）` grouped under dept banner rows."""
    html, final_url = fetch_text(url)
    soup = BeautifulSoup(html, "lxml")
    container = soup.select_one(container_selector)
    if not container:
        raise ValueError(f"Missing container {container_selector} at {url}")
    items: list[dict[str, Any]] = []
    current_dept: str | None = None
    for table in container.find_all("table"):
        for tr in table.find_all("tr"):
            tds = tr.find_all(["td", "th"])
            if not tds:
                continue
            row_txt = clean_text(" ".join(td.get_text() for td in tds))
            if not row_txt:
                continue
            # Dept header row usually spans columns or contains 【...】 / ·XX人
            if len(tds) == 1 or (tds[0].get("colspan") and int(str(tds[0].get("colspan", "1"))) >= 2):
                if any(k in row_txt for k in ("系", "研究所", "中心", "团队", "教研室", "实验室")):
                    current_dept = re.sub(r"[·•]\s*\d+\s*人", "", row_txt).strip("【】[] ")
                continue
            for td in tds:
                txt = clean_text(td.get_text())
                if not txt:
                    continue
                m = re.match(r"^(.+?)[（(]([^）)]+)[）)]$", txt)
                if m:
                    raw_name, raw_title = m.group(1), m.group(2)
                else:
                    raw_name, raw_title = txt, None
                link = pick_best_cell_link(td, raw_name, final_url)
                entry = normalize_entry(college_id, raw_name, current_dept, raw_title, link)
                if entry:
                    items.append(entry)
    return items


def parse_cmee_or_auto_or_szjyb(
    college_id: str, url: str, container_selector: str, extra_urls: list[str] | None = None
) -> list[dict[str, Any]]:
    """Parses tables grouped by department headers and rank labels (cmee, computer, auto, szjyb)."""
    items: list[dict[str, Any]] = []
    urls = [url] + (extra_urls or [])
    rank_keywords = (
        "教授",
        "副教授",
        "特任教授",
        "特任副教授",
        "特任研究员",
        "研究员",
        "副研究员",
        "助理研究员",
        "讲师",
        "助理教授",
        "高工",
        "高级工程师",
        "工程师",
        "正高级实验师",
        "高级实验师",
        "实验师",
        "实验人员",
        "实验员",
        "专任教师",
        "正高",
        "副高",
        "中级",
        "其他",
        "硕士生导师",
        "博士生导师",
    )

    for page_url in urls:
        html, final_url = fetch_text(page_url)
        soup = BeautifulSoup(html, "lxml")
        container = soup.select_one(container_selector) or soup.select_one(".wp_articlecontent")
        if not container:
            raise ValueError(f"Missing container {container_selector} at {page_url}")

        # Walk element paragraphs / tables inside container in order
        current_dept: str | None = None
        current_title: str | None = None

        for tr in container.find_all("tr"):
            tds = tr.find_all(["td", "th"])
            if not tds:
                continue
            cell_texts = [clean_text(td.get_text()) for td in tds]
            non_empty = [t for t in cell_texts if t]
            if not non_empty:
                continue

            # Banner row spanning columns
            first_colspan = int(str(tds[0].get("colspan") or "1"))
            if len(tds) == 1 or first_colspan >= 3:
                banner = non_empty[0]
                ps = [clean_text(p.get_text()) for p in tds[0].find_all("p")]
                head = next((p for p in ps if p and any(k in p for k in ("系", "中心", "教研室", "研究所", "团队", "学院", "机关", "实验室")) and "专任教师" not in p), None)
                if head:
                    current_dept = head
                    current_title = None
                    continue
                if any(k in banner for k in ("系", "中心", "教研室", "研究所", "团队", "学院", "机关", "实验室")):
                    current_dept = banner.split("专任教师")[0].strip()
                    current_title = None
                    continue
                if any(banner.startswith(r) for r in rank_keywords) and len(banner) <= 18:
                    current_title = normalize_title(banner)
                    continue

            # Normal data row; check if first td is a rank label
            start_idx = 0
            first_txt = cell_texts[0]
            if first_txt and not tds[0].find("a") and (
                first_txt in rank_keywords or any(first_txt.startswith(r) and len(first_txt) <= 12 for r in rank_keywords)
            ):
                current_title = normalize_title(first_txt)
                start_idx = 1

            for td in tds[start_idx:]:
                txt = clean_text(td.get_text())
                if not txt:
                    continue
                # Some cells have multiple <a> or comma-separated names? Mostly 1 name per cell
                anchors = [a for a in td.find_all("a", href=True) if clean_text(a.get_text())]
                if len(anchors) > 1:
                    for a in anchors:
                        raw_name = clean_text(a.get_text())
                        link = normalize_upc_https_url(a["href"], final_url)
                        entry = normalize_entry(college_id, raw_name, current_dept, current_title, link)
                        if entry:
                            items.append(entry)
                else:
                    raw_name = txt
                    row_title = current_title
                    m = re.match(r"^(.+?)[（(]([^）)]+)[）)]$", raw_name)
                    if m and any(r in m.group(2) for r in ("教授", "讲师", "研究员", "实验师", "工程师")):
                        raw_name, row_title = m.group(1), m.group(2)
                    link = pick_best_cell_link(td, raw_name, final_url)
                    entry = normalize_entry(college_id, raw_name, current_dept, row_title, link)
                    if entry:
                        items.append(entry)
    return items


def parse_mse_titles(college_id: str, url: str) -> list[dict[str, Any]]:
    """Parses mse table grouped by rank headings (教授/副教授/讲师/实验师) without explicit dept."""
    return parse_cmee_or_auto_or_szjyb(college_id, url, ".wp_articlecontent")


def parse_sci_departments(college_id: str) -> list[dict[str, Any]]:
    """Parses sci's official sub-department pages, extracting only name, dept, title, profile URL."""
    depts = [
        ("基础数学系", "https://sci.upc.edu.cn/6764/list.htm"),
        ("计算数学系", "https://sci.upc.edu.cn/6765/list.htm"),
        ("应用数学系", "https://sci.upc.edu.cn/6766/list.htm"),
        ("数据科学与统计系", "https://sci.upc.edu.cn/sjkxytjx/list.htm"),
        ("基础物理系", "https://sci.upc.edu.cn/6767/list.htm"),
        ("应用物理系", "https://sci.upc.edu.cn/yywlx/list.htm"),
        ("光电科学与工程系", "https://sci.upc.edu.cn/6768/list.htm"),
        ("物理实验中心", "https://sci.upc.edu.cn/6770/list.htm"),
        ("物理探测与成像技术研究所", "https://sci.upc.edu.cn/wltcycxjsyjs/list.htm"),
        ("理论物理与计算物理研究所", "https://sci.upc.edu.cn/llwlyjswlyjs/list.htm"),
    ]
    items: list[dict[str, Any]] = []
    for dept_name, dept_url in depts:
        html, final_url = fetch_text(dept_url)
        soup = BeautifulSoup(html, "lxml")
        container = soup.select_one("#wp_content_w41_0") or soup.select_one(".wp_articlecontent")
        if not container:
            continue
        for td in container.find_all("td"):
            txt = clean_text(td.get_text(" ", strip=True))
            if "职称" not in txt and not td.find("a", href=True):
                continue
            anchors = [a for a in td.find_all("a", href=True) if clean_text(a.get_text())]
            if not anchors:
                continue
            # First anchor usually has teacher's name (or "王健（中文简介）")
            first_a = anchors[0]
            raw_name = clean_text(first_a.get_text())
            # Skip non-person links if td has no teacher markers and doesn't look like person name
            if "性别" not in txt and "职称" not in txt and "职务" not in txt:
                continue
            title_match = re.search(r"职称[：:]\s*([^\s电话邮箱邮]+)", txt)
            title = title_match.group(1) if title_match else None
            # Prefer sci.upc.edu.cn or wzqlogin2.upc.edu.cn profile link
            profile_url = normalize_upc_https_url(first_a["href"], final_url)
            entry = normalize_entry(college_id, raw_name, dept_name, title, profile_url)
            if entry:
                items.append(entry)
    return items


def parse_sem_cards(college_id: str, url: str) -> list[dict[str, Any]]:
    """Parses sem faculty list cards (name, title, official bio PDF on sem.upc.edu.cn)."""
    html, final_url = fetch_text(url)
    soup = BeautifulSoup(html, "lxml")
    container = soup.select_one("#wp_news_w6")
    if not container:
        raise ValueError(f"Missing #wp_news_w6 at {url}")
    items: list[dict[str, Any]] = []
    for li in container.find_all("li"):
        title_el = li.select_one(".news_title a")
        if not title_el:
            continue
        raw_name = clean_text(title_el.get_text())
        rank_el = li.select_one(".fbt")
        raw_title = clean_text(rank_el.get_text()) if rank_el else None
        # Keep concise rank before comma if too long
        if raw_title:
            raw_title = re.sub(r"[，,、]\s*(?:博士生导师|硕士生导师).*", lambda m: f" · {m.group(0).lstrip('，,、 ')}", raw_title)
        profile_url = normalize_upc_https_url(title_el.get("href"), final_url)
        entry = normalize_entry(college_id, raw_name, None, raw_title, profile_url)
        if entry:
            items.append(entry)
    return items


def parse_cj_ranks(college_id: str) -> list[dict[str, Any]]:
    """Parses cj paginated rank pages (教授/副教授/讲师)."""
    sources = [
        ("教授", "https://cj.upc.edu.cn/19265/list{page}.htm"),
        ("副教授", "https://cj.upc.edu.cn/19266/list{page}.htm"),
        ("讲师", "https://cj.upc.edu.cn/19267/list{page}.htm"),
        ("实验师/博士后", "https://cj.upc.edu.cn/syswbh/list{page}.htm"),
    ]
    items: list[dict[str, Any]] = []
    for rank_label, template in sources:
        first_url = template.format(page="")
        html, final_url = fetch_text(first_url)
        soup = BeautifulSoup(html, "lxml")
        # Determine page count from `.all_pages`
        pages_el = soup.select_one(".all_pages")
        max_pages = int(pages_el.get_text().strip()) if pages_el and pages_el.get_text().strip().isdigit() else 1
        for p in range(1, max_pages + 1):
            if p > 1:
                html, final_url = fetch_text(template.format(page=str(p)))
                soup = BeautifulSoup(html, "lxml")
            box = soup.select_one(".col_news_list")
            if not box:
                continue
            for a in box.find_all("a", href=True):
                raw_name = clean_text(a.get_text())
                if not raw_name or any(k in raw_name for k in ("第一页", "上一页", "下一页", "尾页")):
                    continue
                row_title = rank_label
                m = re.match(r"^(.+?)[（(]([^）)]+)[）)]$", raw_name)
                if m:
                    raw_name, row_title = m.group(1), m.group(2)
                profile_url = normalize_upc_https_url(a["href"], final_url)
                entry = normalize_entry(college_id, raw_name, None, row_title, profile_url)
                if entry:
                    items.append(entry)
    return items


def parse_shl_list(college_id: str) -> list[dict[str, Any]]:
    """Parses shl department faculty panels strictly taking only name, dept, title, profile URL."""
    url = "https://shl.upc.edu.cn/1546/list.htm"
    html, final_url = fetch_text(url)
    soup = BeautifulSoup(html, "lxml")
    items: list[dict[str, Any]] = []
    for panel in soup.select("#teacherDataSource .teacher-major-source"):
        dept_name = clean_text(panel.get("data-major") or "")
        for name_box in panel.select(".teacher-source-name"):
            a = name_box.find("a", href=True)
            if not a:
                continue
            raw_name = clean_text(a.get_text())
            card = name_box.parent
            card_txt = clean_text(card.get_text(" ", strip=True)) if card else ""
            title_m = re.search(r"职称[：:]\s*([^\s职务办公电子邮箱通讯]+)", card_txt)
            title = title_m.group(1) if title_m else None
            profile_url = normalize_upc_https_url(a["href"], final_url)
            entry = normalize_entry(college_id, raw_name, dept_name or None, title, profile_url)
            if entry:
                items.append(entry)
    return items


def parse_sfs_list(college_id: str) -> list[dict[str, Any]]:
    """Parses sfs department paginated lists (Article_Title anchors)."""
    depts = [
        ("通用英语系", "https://sfs.upc.edu.cn/dxyyyx/list{page}.htm"),
        ("学术英语系", "https://sfs.upc.edu.cn/dxyyex/list{page}.htm"),
        ("英语语言文学系", "https://sfs.upc.edu.cn/yyyywxx/list{page}.htm"),
        ("俄语语言文学系", "https://sfs.upc.edu.cn/eyyywxx/list{page}.htm"),
        ("研究生外语教学部", "https://sfs.upc.edu.cn/yjswyjxb/list{page}.htm"),
    ]
    items: list[dict[str, Any]] = []
    for dept_name, template in depts:
        html, final_url = fetch_text(template.format(page=""))
        soup = BeautifulSoup(html, "lxml")
        pages_el = soup.select_one(".all_pages")
        max_pages = int(pages_el.get_text().strip()) if pages_el and pages_el.get_text().strip().isdigit() else 1
        for p in range(1, max_pages + 1):
            if p > 1:
                html, final_url = fetch_text(template.format(page=str(p)))
                soup = BeautifulSoup(html, "lxml")
            for a in soup.select(".Article_Title a[href]"):
                raw_name = clean_text(a.get_text())
                profile_url = normalize_upc_https_url(a["href"], final_url)
                entry = normalize_entry(college_id, raw_name, dept_name, None, profile_url)
                if entry:
                    items.append(entry)
    return items


def deduplicate_faculty(college_id: str, entries: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Deduplicate identical persons within same college while merging richer metadata."""
    by_key: dict[tuple[str, str], dict[str, Any]] = {}
    for entry in entries:
        key = (entry["name"], entry.get("department") or "")
        if key not in by_key:
            # Also check if same name & same profile url already recorded under blank dept
            by_key[key] = entry
        else:
            existing = by_key[key]
            if not existing.get("title") and entry.get("title"):
                existing["title"] = entry["title"]
            if not existing.get("officialProfileUrl") and entry.get("officialProfileUrl"):
                existing["officialProfileUrl"] = entry["officialProfileUrl"]
            existing["facultyId"] = deterministic_faculty_id(
                college_id,
                existing["name"],
                existing.get("department"),
                existing.get("officialProfileUrl"),
            )

    # Deduplicate when identical name + officialProfileUrl appears twice
    deduped: list[dict[str, Any]] = []
    seen_ids: set[str] = set()
    for entry in by_key.values():
        fid = entry["facultyId"]
        if fid in seen_ids:
            continue
        seen_ids.add(fid)
        deduped.append(entry)

    # Disambiguate rare duplicate facultyId collisions
    id_counts: dict[str, int] = {}
    for entry in deduped:
        fid = entry["facultyId"]
        if fid in id_counts:
            id_counts[fid] += 1
            entry["facultyId"] = f"{fid}-{id_counts[fid]}"
        else:
            id_counts[fid] = 1
    deduped.sort(key=lambda x: (x["pinyin"], x["name"], x.get("department") or ""))
    return deduped


COLLEGE_SPECS: list[dict[str, Any]] = [
    {
        "collegeId": "geori",
        "collegeName": "地球科学与技术学院",
        "shortName": "地学院",
        "directoryUnitId": "geosciences",
        "officialRosterUrl": "https://geori.upc.edu.cn/10927/list.htm",
        "parser": lambda: parse_inline_parenthetical_table("geori", "https://geori.upc.edu.cn/10927/list.htm", "#wp_content_w6_0"),
    },
    {
        "collegeId": "pe",
        "collegeName": "石油工程学院",
        "shortName": "石工学院",
        "directoryUnitId": "petroleum",
        "officialRosterUrl": "https://pe.upc.edu.cn/jsml_20276/list.htm",
        "parser": lambda: parse_jsonbox_js("pe", "https://pe.upc.edu.cn/_upload/tpl/07/a3/1955/template1955/js/json.js"),
    },
    {
        "collegeId": "cce",
        "collegeName": "化学化工学院",
        "shortName": "化工学院",
        "directoryUnitId": "chemistry",
        "officialRosterUrl": "https://cce.upc.edu.cn/2568/list.htm",
        "parser": lambda: parse_inline_parenthetical_table("cce", "https://cce.upc.edu.cn/2568/list.htm", "#wp_content_w6_0"),
    },
    {
        "collegeId": "cmee",
        "collegeName": "机电工程学院",
        "shortName": "机电学院",
        "directoryUnitId": "mechanical",
        "officialRosterUrl": "https://cmee.upc.edu.cn/21238/list.htm",
        "parser": lambda: parse_cmee_or_auto_or_szjyb("cmee", "https://cmee.upc.edu.cn/21238/list.htm", "#wp_content_w6_0"),
    },
    {
        "collegeId": "cj",
        "collegeName": "储运与建筑工程学院",
        "shortName": "储建学院",
        "directoryUnitId": "pipeline-civil",
        "officialRosterUrl": "https://cj.upc.edu.cn/szdw/list.htm",
        "parser": lambda: parse_cj_ranks("cj"),
    },
    {
        "collegeId": "mse",
        "collegeName": "材料科学与工程学院",
        "shortName": "材料学院",
        "directoryUnitId": "materials",
        "officialRosterUrl": "https://mse.upc.edu.cn/17618/list.htm",
        "parser": lambda: parse_mse_titles("mse", "https://mse.upc.edu.cn/17618/list.htm"),
    },
    {
        "collegeId": "ne",
        "collegeName": "石大山能新能源学院",
        "shortName": "新能源学院",
        "directoryUnitId": "new-energy",
        "officialRosterUrl": "https://ne.upc.edu.cn/szdw/list.htm",
        "parser": lambda: parse_jsonbox_js("ne", "https://ne.upc.edu.cn/_upload/tpl/07/fa/2042/template2042/js/json.js"),
    },
    {
        "collegeId": "ocean",
        "collegeName": "海洋与空间信息学院",
        "shortName": "海空学院",
        "directoryUnitId": "ocean-space",
        "officialRosterUrl": "https://ocean.upc.edu.cn/",
        "parser": None,
    },
    {
        "collegeId": "auto",
        "collegeName": "控制科学与工程学院",
        "shortName": "控制学院",
        "directoryUnitId": "control",
        "officialRosterUrl": "https://auto.upc.edu.cn/17245/list.htm",
        "parser": lambda: parse_cmee_or_auto_or_szjyb(
            "auto",
            "https://auto.upc.edu.cn/17246/list.htm",
            "#wp_content_w6_0",
            extra_urls=[
                "https://auto.upc.edu.cn/17247/list.htm",
                "https://auto.upc.edu.cn/17248/list.htm",
                "https://auto.upc.edu.cn/17249/list.htm",
            ],
        ),
    },
    {
        "collegeId": "computer",
        "collegeName": "青岛软件学院、计算机科学与技术学院",
        "shortName": "计院/软院",
        "directoryUnitId": "computing",
        "officialRosterUrl": "https://computer.upc.edu.cn/jsml/list.psp",
        "parser": lambda: parse_cmee_or_auto_or_szjyb("computer", "https://computer.upc.edu.cn/jsml/list.psp", "#wp_content_w14_0"),
    },
    {
        "collegeId": "sci",
        "collegeName": "理学院",
        "shortName": "理学院",
        "directoryUnitId": "science",
        "officialRosterUrl": "https://sci.upc.edu.cn/6762/list.htm",
        "parser": lambda: parse_sci_departments("sci"),
    },
    {
        "collegeId": "sem",
        "collegeName": "经济管理学院",
        "shortName": "经管学院",
        "directoryUnitId": "economics",
        "officialRosterUrl": "https://sem.upc.edu.cn/jsml/list.htm",
        "parser": lambda: parse_sem_cards("sem", "https://sem.upc.edu.cn/jsml/list.htm"),
    },
    {
        "collegeId": "sfs",
        "collegeName": "外国语学院",
        "shortName": "外院",
        "directoryUnitId": "foreign-languages",
        "officialRosterUrl": "https://sfs.upc.edu.cn/1546/list.htm",
        "parser": lambda: parse_sfs_list("sfs"),
    },
    {
        "collegeId": "shl",
        "collegeName": "文法学院",
        "shortName": "文法学院",
        "directoryUnitId": "humanities-law",
        "officialRosterUrl": "https://shl.upc.edu.cn/1546/list.htm",
        "parser": lambda: parse_shl_list("shl"),
    },
    {
        "collegeId": "szjyb",
        "collegeName": "马克思主义学院",
        "shortName": "马院",
        "directoryUnitId": "marxism",
        "officialRosterUrl": "https://szjyb.upc.edu.cn/jsdw/list.htm",
        "parser": lambda: parse_cmee_or_auto_or_szjyb("szjyb", "https://szjyb.upc.edu.cn/jsdw/list.htm", "#wp_content_w6_0"),
    },
    {
        "collegeId": "energy",
        "collegeName": "光华能源学院",
        "shortName": "光华学院",
        "directoryUnitId": "guanghua-energy",
        "officialRosterUrl": "https://energy.upc.edu.cn/22934/list.htm",
        "parser": None,
    },
    {
        "collegeId": "huicui",
        "collegeName": "荟萃学院",
        "shortName": "荟萃学院",
        "directoryUnitId": "huicui",
        "officialRosterUrl": "https://huicui.upc.edu.cn/xyds/list.htm",
        "parser": None,
    },
    {
        "collegeId": "cie",
        "collegeName": "国际教育学院",
        "shortName": "国际教育学院",
        "directoryUnitId": "international-education",
        "officialRosterUrl": "https://cie.upc.edu.cn/",
        "parser": None,
    },
]


def validate_faculty_assets(assets_dir: Path) -> list[str]:
    errors: list[str] = []
    index_path = assets_dir / "index.json"
    if not index_path.exists():
        return [f"Missing {index_path}"]

    raw_index = index_path.read_text(encoding="utf-8")
    index_data = json.loads(raw_index)
    extra_keys = set(index_data.keys()) - ALLOWED_INDEX_KEYS
    if extra_keys:
        errors.append(f"Unexpected index keys: {sorted(extra_keys)}")

    total_declared = index_data.get("totalCount", -1)
    total_actual = 0
    raw_compressed_bytes = 0

    def check_forbidden_text(label: str, text: str, check_landline: bool = True) -> None:
        if MOBILE_RE.search(text):
            errors.append(f"{label}: contains mobile phone pattern")
        if EMAIL_RE.search(text):
            errors.append(f"{label}: contains email pattern")
        if check_landline and LANDLINE_RE.search(text):
            errors.append(f"{label}: contains landline pattern")
        if FORBIDDEN_WORDS_RE.search(text):
            errors.append(f"{label}: contains forbidden contact label")

    check_forbidden_text("index.json", raw_index)
    raw_compressed_bytes += len(zlib.compress(raw_index.encode("utf-8"), level=9))

    for col in index_data.get("colleges", []):
        c_extra = set(col.keys()) - ALLOWED_COLLEGE_INDEX_KEYS
        if c_extra:
            errors.append(f"College {col.get('collegeId')} extra keys: {sorted(c_extra)}")
        if not is_valid_upc_https_url(col.get("officialRosterUrl")):
            errors.append(f"College {col.get('collegeId')} invalid officialRosterUrl: {col.get('officialRosterUrl')}")
        status = col.get("coverageStatus")
        if status == "link_only":
            if col.get("count", -1) != 0 or col.get("shardFile") is not None:
                errors.append(f"link_only college {col.get('collegeId')} must have count=0 and no shardFile")
            continue
        if status != "indexed":
            errors.append(f"College {col.get('collegeId')} unknown coverageStatus={status}")
            continue
        shard_rel = col.get("shardFile")
        shard_path = assets_dir / str(shard_rel)
        if not shard_rel or not shard_path.exists():
            errors.append(f"College {col.get('collegeId')} missing shardFile {shard_rel}")
            continue

        raw_shard = shard_path.read_text(encoding="utf-8")
        # Skip raw landline check on full JSON because 10-hex facultyId can start with '0'; check text fields below.
        check_forbidden_text(shard_rel, raw_shard, check_landline=False)
        raw_compressed_bytes += len(zlib.compress(raw_shard.encode("utf-8"), level=9))

        shard = json.loads(raw_shard)
        s_extra = set(shard.keys()) - ALLOWED_SHARD_KEYS
        if s_extra:
            errors.append(f"Shard {shard_rel} extra keys: {sorted(s_extra)}")
        if not is_valid_upc_https_url(shard.get("rosterSourceUrl")):
            errors.append(f"Shard {shard_rel} invalid rosterSourceUrl")
        faculty = shard.get("faculty", [])
        if len(faculty) != col.get("count"):
            errors.append(f"Shard {shard_rel} count mismatch: index={col.get('count')}, actual={len(faculty)}")
        total_actual += len(faculty)
        seen_ids: set[str] = set()
        for item in faculty:
            f_extra = set(item.keys()) - ALLOWED_FACULTY_KEYS
            if f_extra:
                errors.append(f"Faculty {item.get('facultyId')} in {shard_rel} extra keys: {sorted(f_extra)}")
            for field_name in ("name", "department", "title", "pinyin", "initials"):
                fval = item.get(field_name)
                if fval:
                    check_forbidden_text(f"{shard_rel}:{item.get('facultyId')}:{field_name}", str(fval), check_landline=True)
            fid = item.get("facultyId")
            if not fid or fid in seen_ids:
                errors.append(f"Duplicate/empty facultyId {fid} in {shard_rel}")
            seen_ids.add(str(fid))
            if not item.get("name") or not item.get("pinyin") or not item.get("initials"):
                errors.append(f"Missing required field in {shard_rel}: {item}")
            purl = item.get("officialProfileUrl")
            if purl is not None and not is_valid_upc_https_url(purl):
                errors.append(f"Invalid officialProfileUrl {purl} in {shard_rel}")

    if total_actual != total_declared:
        errors.append(f"totalCount mismatch: declared={total_declared}, actual={total_actual}")
    if raw_compressed_bytes > 512 * 1024:
        errors.append(f"Compressed size exceeds 512 KiB limit: {raw_compressed_bytes} bytes")
    return errors


def build_all() -> None:
    checked_on = dt.date.today().isoformat()
    ASSETS_DIR.mkdir(parents=True, exist_ok=True)
    # Remove stale json shards so deleted link_only transitions don't linger
    for old_json in ASSETS_DIR.glob("*.json"):
        old_json.unlink()

    college_index_entries: list[dict[str, Any]] = []
    audit_rows: list[dict[str, Any]] = []
    total_count = 0

    for spec in COLLEGE_SPECS:
        cid = spec["collegeId"]
        parser_fn = spec["parser"]
        if parser_fn is None:
            college_index_entries.append(
                {
                    "collegeId": cid,
                    "collegeName": spec["collegeName"],
                    "shortName": spec["shortName"],
                    "directoryUnitId": spec["directoryUnitId"],
                    "officialRosterUrl": spec["officialRosterUrl"],
                    "count": 0,
                    "coverageStatus": "link_only",
                }
            )
            audit_rows.append({"collegeId": cid, "status": "link_only", "count": 0})
            continue

        try:
            raw_items = parser_fn()
            faculty_list = deduplicate_faculty(cid, raw_items)
            if not faculty_list:
                raise ValueError("Extracted 0 faculty records")
            shard_file = f"{cid}.json"
            shard_payload = {
                "collegeId": cid,
                "checkedOn": checked_on,
                "rosterSourceUrl": spec["officialRosterUrl"],
                "faculty": faculty_list,
            }
            (ASSETS_DIR / shard_file).write_text(
                json.dumps(shard_payload, ensure_ascii=False, separators=(",", ":")),
                encoding="utf-8",
            )
            college_index_entries.append(
                {
                    "collegeId": cid,
                    "collegeName": spec["collegeName"],
                    "shortName": spec["shortName"],
                    "directoryUnitId": spec["directoryUnitId"],
                    "officialRosterUrl": spec["officialRosterUrl"],
                    "shardFile": shard_file,
                    "count": len(faculty_list),
                    "coverageStatus": "indexed",
                }
            )
            total_count += len(faculty_list)
            audit_rows.append({"collegeId": cid, "status": "indexed", "count": len(faculty_list)})
            print(f"[OK] {cid:10s} ({spec['collegeName']}): {len(faculty_list)} faculty")
        except Exception as exc:
            print(f"[WARN] {cid} fallback to link_only due to: {exc}")
            college_index_entries.append(
                {
                    "collegeId": cid,
                    "collegeName": spec["collegeName"],
                    "shortName": spec["shortName"],
                    "directoryUnitId": spec["directoryUnitId"],
                    "officialRosterUrl": spec["officialRosterUrl"],
                    "count": 0,
                    "coverageStatus": "link_only",
                }
            )
            audit_rows.append({"collegeId": cid, "status": f"fallback_link_only: {exc}", "count": 0})

    index_payload = {
        "schemaVersion": 1,
        "dataVersion": DATA_VERSION,
        "checkedOn": checked_on,
        "sourceNote": SOURCE_NOTE,
        "totalCount": total_count,
        "colleges": college_index_entries,
    }
    (ASSETS_DIR / "index.json").write_text(
        json.dumps(index_payload, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )

    REPORT_PATH.parent.mkdir(parents=True, exist_ok=True)
    REPORT_PATH.write_text(
        json.dumps({"checkedOn": checked_on, "totalCount": total_count, "colleges": audit_rows}, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )


def main() -> int:
    parser = argparse.ArgumentParser(description="Build & validate faculty directory assets.")
    parser.add_argument("--verify-only", action="store_true", help="Only validate existing assets JSON.")
    args = parser.parse_args()

    if not args.verify_only:
        build_all()

    errors = validate_faculty_assets(ASSETS_DIR)
    total_raw = sum(p.stat().st_size for p in ASSETS_DIR.glob("*.json"))
    total_zlib = sum(len(zlib.compress(p.read_bytes(), level=9)) for p in ASSETS_DIR.glob("*.json"))
    print(f"Assets total raw={total_raw} bytes, zlib={total_zlib} bytes (limit 524288)")
    if errors:
        print("VALIDATION ERRORS:", file=sys.stderr)
        for err in errors:
            print("  -", err, file=sys.stderr)
        return 1
    print("Faculty assets validation PASSED (0 errors).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
