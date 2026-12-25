#!/usr/bin/env python3
"""Download pinned MIT konsheng/Sensitive-lexicon vocabularies, normalize, deduplicate,
filter campus false positives, and emit gzipped dictionaries for services/lost-found.
"""

from __future__ import annotations

import gzip
import pathlib
import unicodedata
import urllib.parse
import urllib.request

COMMIT_SHA = "68a595fb24d31bd9f882c081b4252443a69ac57b"
RAW_BASE = f"https://raw.githubusercontent.com/konsheng/Sensitive-lexicon/{COMMIT_SHA}/"

BLOCK_FILES = [
    "Vocabulary/暴恐词库.txt",
    "Vocabulary/涉枪涉爆.txt",
    "Vocabulary/色情词库.txt",
    "Vocabulary/色情类型.txt",
    "Vocabulary/反动词库.txt",
    "Vocabulary/政治类型.txt",
    "Vocabulary/贪腐词库.txt",
    "Vocabulary/补充词库.txt",
    "Vocabulary/非法网址.txt",
]

REVIEW_FILES = [
    "Vocabulary/广告类型.txt",
    "Vocabulary/微信输入法/微信输入法内置词库26.11.7.txt",
]

# Explicit contact / campus terms that must never trigger a block or review on their own.
SAFE_EXCLUSIONS_RAW = [
    "qq", "vx", "wx", "wechat", "weixin", "qq号", "微信号", "微信", "电话", "手机", "手机号",
    "校园卡", "一卡通", "学生证", "身份证", "银行卡", "饭卡", "水卡", "门禁卡",
    "图书馆", "宿舍", "公寓", "教学楼", "南教", "北教", "东教", "西教", "讲堂", "食堂",
    "唐岛湾", "古镇口", "惟实楼", "卓越楼", "中国石油大学", "石油大学", "华东", "石大",
    "失物招领", "寻物", "招领", "服务台", "门卫", "宿管", "快递", "外卖", "操场",
    "钥匙", "雨伞", "水杯", "耳机", "充电宝", "钱包", "书本", "电脑", "平板",
    "加我", "联系", "联系我", "请联系", "联系本人", "微信联系", "电话联系", "私信",
    "今天", "昨天", "上午", "下午", "晚上", "中午", "明天", "拾获", "遗失", "捡到", "丢失",
    "免费", "代领", "归还", "找回", "谢谢", "感谢",
]

CAMPUS_SAFE_CORPUS = [
    "捡到唐岛湾南教 101 校园卡一张，已交至服务台",
    "古镇口惟实楼 C2 丢失黑色蓝牙耳机充电仓，请联系微信 abc_1234",
    "图书馆二楼自习室拾获保温杯一个，请到一楼门卫室领取",
    "食堂门口捡到学生证和门禁卡，失主请加 QQ 123456789 认领",
    "昨天下午在操场丢失一把钥匙串，挂有小熊挂件，有拾到者电话 13800001111",
    "今天上午在教学楼丢失白色雨伞，联系 vx: test_user2026",
    "遗失中国石油大学华东校园卡，卡套透明，麻烦联系我归还谢谢",
    "西门外卖柜旁捡到蓝色书包，内有高等数学教材与水杯，暂放宿管阿姨处",
    "东环宿舍楼下捡到一卡通，已放置快递站前台",
    "丢失身份证与银行卡夹子，急需使用，拾到者请联系本人重谢",
    "北教三楼遗失平板电脑保护套，黑色磁吸款",
    "在卓越楼大厅捡到黑色充电宝，线是白色的，请在失物招领处核对领取",
    "寻物启事：12 月 24 日晚上丢失银色手链",
    "失物招领：捡到一串三把钥匙，上面有红色标签",
    "今天中午在餐厅二楼忘拿灰色外套，麻烦联系我",
    "图书馆西侧座位区捡到眼镜一副，已交给前台老师保管",
    "古镇口公寓 6 号楼大厅捡到蓝牙耳机左耳",
    "唐岛湾风雨操场丢失篮球一个，有字迹标记",
    "昨天晚上在南教阶梯教室落下一本英语词典和笔记本",
    "在西教走廊捡到 U 盘一个，暂存学院办公室",
    "遗失黑框近视眼镜，地点在二食堂门口，微信号 upc_student01",
    "捡到白色帆布袋，里面有饭卡、水卡和雨伞",
    "今天上午 10 点在综合楼电梯口拾获棕色钱包",
    "寻物：黑色运动水杯，贴有贴纸，遗失地点体育馆",
    "招领：在停车场旁捡到电动车钥匙一把，暂放东门门卫",
    "昨天在实验室忘记拿电源适配器，类型是 Type-C 65W",
    "图书馆四楼靠窗捡到身份证一张，已交由保卫处联系",
    "丢失黑色钱包，内有少量现金和校园卡，联系方式 13900002222",
    "在学生活动中心门口捡到紫色保温杯，请失主联系领取",
    "古镇口食堂一楼捡到红色卡包，里面是学生卡",
    "唐岛湾北教 204 捡到蓝色中性笔袋，已放讲台抽屉",
    "丢了一把自行车锁钥匙，大概在 10 号楼车棚附近",
]


def normalize_text(raw: str) -> str:
    """Exact port of Go services/lost-found/internal/moderation.NormalizeText."""
    out: list[str] = []
    for ch in raw:
        code = ord(ch)
        if 0xFF01 <= code <= 0xFF5E:
            ch = chr(code - 0xFEE0)
            code = ord(ch)
        if code == 0x3000:
            continue
        cat = unicodedata.category(ch)
        if ch.isspace() or cat in ("Zs", "Zl", "Zp", "Cf") or cat.startswith(("P", "S")):
            continue
        if "A" <= ch <= "Z":
            ch = chr(code + 32)
        else:
            ch = ch.lower()
        out.append(ch)
    return "".join(out)


def is_ascii_only(s: str) -> bool:
    return all(ord(c) < 128 for c in s)


def fetch_lines(rel_path: str) -> list[str]:
    url = RAW_BASE + urllib.parse.quote(rel_path)
    raw = urllib.request.urlopen(url, timeout=30).read().decode("utf-8", errors="replace")
    return [ln.strip() for ln in raw.splitlines() if ln.strip()]


def main() -> None:
    root = pathlib.Path(__file__).resolve().parents[1]
    out_dir = root / "internal" / "moderation" / "lexicon"
    out_dir.mkdir(parents=True, exist_ok=True)

    safe_norm = {normalize_text(w) for w in SAFE_EXCLUSIONS_RAW}
    safe_norm.discard("")
    corpus_norm = [normalize_text(s) for s in CAMPUS_SAFE_CORPUS]

    def process_group(files: list[str], min_ascii_len: int, exclude: set[str]) -> tuple[set[str], list[str]]:
        words: set[str] = set()
        dropped_corpus: list[str] = []
        for f in files:
            for raw in fetch_lines(f):
                norm = normalize_text(raw)
                if not norm or len(norm) < 2:
                    continue
                if is_ascii_only(norm) and len(norm) <= min_ascii_len:
                    continue
                if norm in safe_norm or norm in exclude:
                    continue
                # Auto-drop terms that falsely match normal campus lost-and-found sentences.
                if any(norm in sent for sent in corpus_norm):
                    dropped_corpus.append(norm)
                    continue
                words.add(norm)
        return words, sorted(set(dropped_corpus))

    block_words, block_dropped = process_group(BLOCK_FILES, min_ascii_len=2, exclude=set())
    review_words, review_dropped = process_group(REVIEW_FILES, min_ascii_len=3, exclude=block_words)

    def write_gz(path: pathlib.Path, items: set[str]) -> int:
        payload = ("\n".join(sorted(items)) + "\n").encode("utf-8")
        with path.open("wb") as raw_f:
            with gzip.GzipFile(filename="", mode="wb", fileobj=raw_f, mtime=0, compresslevel=9) as gz:
                gz.write(payload)
        return path.stat().st_size

    block_gz = write_gz(out_dir / "block.txt.gz", block_words)
    review_gz = write_gz(out_dir / "review.txt.gz", review_words)

    print(f"BLOCK_COUNT={len(block_words)} BLOCK_GZ_BYTES={block_gz} DROPPED_CORPUS={len(block_dropped)}")
    if block_dropped:
        print("  BLOCK_DROPPED_SAMPLE:", block_dropped[:20])
    print(f"REVIEW_COUNT={len(review_words)} REVIEW_GZ_BYTES={review_gz} DROPPED_CORPUS={len(review_dropped)}")
    if review_dropped:
        print("  REVIEW_DROPPED_SAMPLE:", review_dropped[:20])


if __name__ == "__main__":
    main()
