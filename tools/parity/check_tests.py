#!/usr/bin/env python3
import argparse
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

def validate(root, require_all=True):
    root = Path(root)
    mapping = json.loads((root / "docs/parity/test-map.json").read_text(encoding="utf-8"))
    errors = []
    counts = {"verified": 0, "pending": 0, "in_progress": 0}
    evidence_cache = {}
    for source, file_entry in mapping["tests"].items():
        for method, entry in file_entry["methods"].items():
            status = entry["status"]
            counts[status] += 1
            if status != "verified":
                if require_all:
                    errors.append(f"unverified: {source}:{method}")
                continue
            for evidence in entry.get("evidence", []):
                path = root / evidence
                if not path.is_file():
                    errors.append(f"missing evidence: {source}:{method}: {evidence}")
                    continue
                if path.suffix == ".xml" and evidence not in evidence_cache:
                    try:
                        tree = ET.parse(path)
                        failures = sum(int(tree.getroot().get(key, "0")) for key in ("failures", "errors"))
                        tests = int(tree.getroot().get("tests", "0"))
                        evidence_cache[evidence] = (tests, failures)
                        if tests == 0 or failures:
                            errors.append(f"invalid evidence: {evidence}: tests={tests} failures={failures}")
                    except (ET.ParseError, ValueError) as error:
                        errors.append(f"invalid evidence XML: {evidence}: {error}")
    return counts, errors

def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--android-root", default=".")
    parser.add_argument("--allow-pending", action="store_true")
    args = parser.parse_args(argv)
    counts, errors = validate(args.android_root, not args.allow_pending)
    print(json.dumps({"counts": counts, "errors": len(errors)}, ensure_ascii=False))
    for error in errors[:100]:
        print(error, file=sys.stderr)
    if len(errors) > 100:
        print(f"... {len(errors) - 100} more", file=sys.stderr)
    return 1 if errors else 0

if __name__ == "__main__":
    raise SystemExit(main())
