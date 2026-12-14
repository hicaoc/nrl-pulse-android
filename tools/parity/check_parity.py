#!/usr/bin/env python3
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

TASK_PATTERN = re.compile(r"^M(0[0-9]|1[0-7])$")
TEST_PATTERN = re.compile(r"\bfunc\s+(test[A-Za-z0-9_]+)\s*\(")
VALID_STATUSES = {"pending", "in_progress", "verified"}
SOURCE_PREFIXES = (
    "PTTApp-SwiftUI/",
    "Shared/",
    "Packages/PTTInfra/Sources/",
    "Packages/PTTCodec/Sources/",
    "Packages/PTTInfra/Tests/",
    "Packages/PTTCodec/Tests/",
    "PTTWatch/",
    "PTTWidget/",
    "server/ptt-push-service/",
    "fastlane/metadata/",
    "fastlane/screenshots/",
    "privacy.html",
)
SOURCE_SUFFIXES = {
    ".swift", ".c", ".cc", ".cpp", ".cxx", ".h", ".hpp", ".m", ".mm",
    ".go", ".json", ".plist", ".entitlements", ".xcstrings", ".png", ".jpg",
    ".jpeg", ".html", ".txt", ".md", ".modulemap", ".mod", ".sum",
}


def discover_reference_files(ios_root):
    output = subprocess.check_output(
        ["git", "-C", str(ios_root), "ls-files"], text=True
    )
    return sorted(
        path for path in output.splitlines()
        if path.startswith(SOURCE_PREFIXES) and Path(path).suffix in SOURCE_SUFFIXES
    )


def discover_reference_tests(ios_root):
    root = Path(ios_root)
    result = {}
    for path in discover_reference_files(root):
        if "/Tests/" not in path or not path.endswith(".swift"):
            continue
        text = (root / path).read_text(encoding="utf-8")
        methods = TEST_PATTERN.findall(text)
        if methods:
            result[path] = methods
    return result


def _entry_errors(path, entry, android_root, kind):
    errors = []
    if not isinstance(entry, dict):
        return [f"invalid {kind} entry: {path}"]
    task = entry.get("task", "")
    if not TASK_PATTERN.match(task):
        errors.append(f"invalid task: {path}: {task!r}")
    if kind == "source" and not entry.get("module"):
        errors.append(f"missing target module: {path}")
    status = entry.get("status")
    if status not in VALID_STATUSES:
        errors.append(f"invalid status: {path}: {status!r}")
    if status == "verified":
        android_files = entry.get("android") or []
        evidence = entry.get("evidence") or []
        if not android_files:
            errors.append(f"missing Android file: {path}")
        if not evidence:
            errors.append(f"missing verification evidence: {path}")
        for relative in android_files:
            if not (Path(android_root) / relative).is_file():
                errors.append(f"missing Android file: {path}: {relative}")
        for relative in evidence:
            if not (Path(android_root) / relative).is_file():
                errors.append(f"missing verification evidence: {path}: {relative}")
    return errors


def check_source_inventory(reference_files, mapping, android_root):
    sources = mapping.get("sources", {})
    reference = set(reference_files)
    mapped = set(sources)
    errors = [f"unmapped source: {path}" for path in sorted(reference - mapped)]
    errors += [f"stale source mapping: {path}" for path in sorted(mapped - reference)]
    for path in sorted(reference & mapped):
        errors.extend(_entry_errors(path, sources[path], android_root, "source"))
    return errors


def check_test_inventory(reference_tests, mapping, android_root):
    tests = mapping.get("tests", {})
    errors = []
    for path in sorted(set(reference_tests) - set(tests)):
        errors.append(f"unmapped test file: {path}")
    for path in sorted(set(tests) - set(reference_tests)):
        errors.append(f"stale test mapping: {path}")
    for path, methods in reference_tests.items():
        if path not in tests:
            continue
        file_entry = tests[path]
        if not TASK_PATTERN.match(file_entry.get("task", "")):
            errors.append(f"invalid task: {path}: {file_entry.get('task')!r}")
        mapped_methods = file_entry.get("methods", {})
        expected = set(methods)
        actual = set(mapped_methods)
        errors.extend(f"unmapped test: {path}:{name}" for name in sorted(expected - actual))
        errors.extend(f"stale test mapping: {path}:{name}" for name in sorted(actual - expected))
        for name in sorted(expected & actual):
            entry = mapped_methods[name]
            qualified_name = f"{path}:{name}"
            if not entry.get("target"):
                errors.append(f"missing Android test target: {qualified_name}")
            if not entry.get("test"):
                errors.append(f"missing Android test name: {qualified_name}")
            errors.extend(_entry_errors(
                qualified_name,
                {"task": file_entry.get("task"), **entry},
                android_root,
                "test",
            ))
    return errors


def validate_all(ios_root, android_root, source_map_path, test_map_path):
    source_map = json.loads(Path(source_map_path).read_text(encoding="utf-8"))
    test_map = json.loads(Path(test_map_path).read_text(encoding="utf-8"))
    errors = check_source_inventory(
        discover_reference_files(ios_root), source_map, android_root
    )
    errors += check_test_inventory(
        discover_reference_tests(ios_root), test_map, android_root
    )
    return errors


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ios-root", default="/Users/caocheng/Documents/PTTApp-ios")
    parser.add_argument("--android-root", default=".")
    parser.add_argument("--source-map", default="docs/parity/source-map.json")
    parser.add_argument("--test-map", default="docs/parity/test-map.json")
    args = parser.parse_args(argv)
    errors = validate_all(
        args.ios_root, args.android_root, args.source_map, args.test_map
    )
    for error in errors:
        print(error, file=sys.stderr)
    if errors:
        print(f"Parity inventory failed with {len(errors)} error(s).", file=sys.stderr)
        return 1
    print("Parity inventory covers every reference source and test method.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
