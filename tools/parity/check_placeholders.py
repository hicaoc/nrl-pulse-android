#!/usr/bin/env python3
import argparse
import re
import sys
from pathlib import Path

PATTERNS = (
    (re.compile(r"\b(?:TODO|FIXME)\b|NotImplementedError|UnsupportedOperationException\("), "placeholder or unsupported operation"),
    (re.compile(r"onClick\s*=\s*\{\s*\}"), "empty click handler"),
    (re.compile(r"\b(?:demo|fake)_(?:server|connection|login)\b", re.I), "hardcoded demo connection"),
)

def production_files(root):
    for base in ("app", "core", "feature", "platform"):
        directory = Path(root) / base
        if not directory.exists():
            continue
        for path in directory.rglob("*"):
            if path.suffix not in (".kt", ".java", ".xml"):
                continue
            if any(part in ("build", "test", "androidTest") for part in path.parts) or "/src/test/" in str(path) or "/src/androidTest/" in str(path):
                continue
            yield path

def scan(root):
    errors = []
    for path in production_files(root):
        text = path.read_text(encoding="utf-8", errors="replace")
        for line_number, line in enumerate(text.splitlines(), 1):
            for pattern, description in PATTERNS:
                if pattern.search(line):
                    errors.append(f"{path.relative_to(root)}:{line_number}: {description}")
    return errors

def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--android-root", default=".")
    args = parser.parse_args(argv)
    errors = scan(Path(args.android_root).resolve())
    print("\n".join(errors), file=sys.stderr)
    if errors:
        return 1
    print("No production placeholders or empty click handlers found.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
