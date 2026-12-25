#!/usr/bin/env python3
"""Verify packaged third-party notices against the exact repository source bytes."""

import argparse
import re
import sys
import tomllib
from pathlib import Path
from zipfile import BadZipFile, ZipFile

ROOT = Path(__file__).resolve().parents[2]
CORE_SOURCE = ROOT / "app/src/main/assets/third-party/upcpocket-core"
ENTRIES = {
    **{f"assets/third-party/upcpocket-core/{name}": CORE_SOURCE / name
       for name in ("LICENSE", "NOTICE.md", "UPSTREAM-MIT-LICENSE")},
    **{f"assets/third-party/lody-android/{name}":
       ROOT / "app/src/main/assets/third-party/lody-android" / name
       for name in ("NOTICE.md", "LICENSE")},
    "assets/third-party/comma/NOTICE.md":
        ROOT / "core/designsystem/src/main/assets/third-party/comma/NOTICE.md",
    **{f"assets/third-party/kubai-icons/{name}":
       ROOT / "core/designsystem/src/main/assets/third-party/kubai-icons" / name
       for name in ("NOTICE.md", "LICENSE")},
    "assets/licenses/AGPL-3.0.txt": ROOT / "app/src/main/assets/licenses/AGPL-3.0.txt",
}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", nargs="+", type=Path, help="APK files to verify")
    args = parser.parse_args()
    try:
        with (ROOT / "gradle/libs.versions.toml").open("rb") as catalog:
            version = tomllib.load(catalog)["versions"]["upcpocket-core"]
        notice = (CORE_SOURCE / "NOTICE.md").read_text(encoding="utf-8")
        declaration = rf"UPCPocketCore .+, version {re.escape(version)}, licensed under AGPL-3\.0-only\."
        if not any(re.fullmatch(declaration, line) for line in notice.splitlines()):
            raise ValueError(f"Core notice must declare catalog version {version} and AGPL-3.0-only")
        for path in args.apk:
            with ZipFile(path) as apk:
                names = apk.namelist()
                for member, source in ENTRIES.items():
                    if names.count(member) != 1:
                        raise ValueError(f"{path}: expected exactly one APK entry for {member}")
                    if apk.read(member) != source.read_bytes():
                        raise ValueError(f"{path}: APK entry differs from source: {member}")
            print(f"{path}: verified {len(ENTRIES)} notice/license entries (Core {version})")
    except (OSError, BadZipFile, KeyError, ValueError, tomllib.TOMLDecodeError) as exc:
        print(f"Notice verification failed: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
