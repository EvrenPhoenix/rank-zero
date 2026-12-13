#!/usr/bin/env python3
"""Print where an APK's bytes go, for docs/android-optimisation/PLAN.md.

Usage: python3 scripts/apk-breakdown.py path/to/app.apk

Shows the file size, the download size estimate (zip entries as stored), a per-area breakdown
(dex, resources, assets, native libs, ...), the dex method and class counts (read from the dex
headers, so no SDK tools are needed) and whether a baseline profile is packaged.
"""
import os
import struct
import sys
import zipfile
from collections import defaultdict


def area(name: str) -> str:
    if name.endswith(".dex"):
        return "dex (code)"
    if name == "resources.arsc":
        return "resources.arsc"
    if name.startswith("res/"):
        return "res/ (layouts, drawables, ...)"
    if name.startswith("assets/dexopt/"):
        return "baseline profile"
    if name.startswith("assets/"):
        return "assets/"
    if name.startswith("lib/"):
        return "lib/ (native)"
    if name.startswith("META-INF/"):
        return "META-INF/"
    if name.startswith("kotlin/") or name.endswith(".kotlin_builtins"):
        return "kotlin metadata"
    return "other"


def main(path: str) -> None:
    stored = defaultdict(int)
    raw = defaultdict(int)
    methods = classes = 0
    with zipfile.ZipFile(path) as z:
        for info in z.infolist():
            a = area(info.filename)
            stored[a] += info.compress_size
            raw[a] += info.file_size
            if info.filename.endswith(".dex"):
                head = z.read(info.filename)[:0x70]
                methods += struct.unpack_from("<I", head, 0x58)[0]
                classes += struct.unpack_from("<I", head, 0x60)[0]
        profile = any(n.startswith("assets/dexopt/baseline.prof") for n in z.namelist())
    total_file = os.path.getsize(path)
    print(f"APK file: {total_file / 1024:.0f} KB")
    print(f"{'area':32} {'stored KB':>10} {'raw KB':>10}")
    for a in sorted(stored, key=lambda k: -stored[k]):
        print(f"{a:32} {stored[a] / 1024:10.0f} {raw[a] / 1024:10.0f}")
    print(f"dex: {methods} method refs, {classes} classes")
    print(f"baseline profile packaged: {'yes' if profile else 'no'}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
