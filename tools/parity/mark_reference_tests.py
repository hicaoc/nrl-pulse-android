#!/usr/bin/env python3
import argparse
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference-file", required=True)
    parser.add_argument("--method", action="append", default=[])
    parser.add_argument("--android", action="append", required=True)
    parser.add_argument("--evidence", action="append", required=True)
    parser.add_argument("--test-map", default="docs/parity/test-map.json")
    args = parser.parse_args()
    path = Path(args.test_map)
    document = json.loads(path.read_text(encoding="utf-8"))
    matches = [key for key in document["tests"] if Path(key).name == args.reference_file]
    if len(matches) != 1:
        raise ValueError(f"Expected one reference file named {args.reference_file}, found {matches}")
    key = matches[0]
    file_entry = document["tests"][key]
    methods = args.method or list(file_entry["methods"])
    missing = [name for name in methods if name not in file_entry["methods"]]
    if missing:
        raise ValueError(f"Unknown reference methods: {missing}")
    for name in methods:
        entry = file_entry["methods"][name]
        entry.update({
            "status": "verified",
            "android": args.android,
            "evidence": args.evidence,
        })
    path.write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Verified {len(methods)} method(s) in {key}.")


if __name__ == "__main__":
    main()
