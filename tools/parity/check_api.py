#!/usr/bin/env python3
import argparse
import re
import sys
from pathlib import Path

ANDROID_ENUM = re.compile(r'^\s*[A-Z_]+\("(/[^"]+)"', re.M)
IOS_CALL = re.compile(r'makeURL\(\s*"(/[^"]+)"')
IOS_ABSOLUTE = re.compile(r'https://[^/"]+(/(?:platform|user|group|device|server)/[^"]*)')

def endpoints(ios_root, android_root):
    ios_file = Path(ios_root) / "Packages/PTTInfra/Sources/PTTInfra/Services/PttApiService.swift"
    android_file = Path(android_root) / "core/network/src/main/kotlin/com/nrlptt/pttapp/network/api/ApiError.kt"
    ios_text = ios_file.read_text(encoding="utf-8")
    return set(IOS_CALL.findall(ios_text)) | set(IOS_ABSOLUTE.findall(ios_text)), set(ANDROID_ENUM.findall(android_file.read_text(encoding="utf-8")))

def compare(ios, android):
    return [f"missing Android API: {path}" for path in sorted(ios - android)] + [f"additional Android API needs reference mapping: {path}" for path in sorted(android - ios)]

def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--ios-root", default="/Users/caocheng/Documents/PTTApp-ios")
    parser.add_argument("--android-root", default=".")
    args = parser.parse_args(argv)
    ios, android = endpoints(args.ios_root, args.android_root)
    errors = compare(ios, android)
    print("\n".join(errors), file=sys.stderr)
    if errors:
        return 1
    print(f"API endpoint contract covers {len(android)} paths.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
