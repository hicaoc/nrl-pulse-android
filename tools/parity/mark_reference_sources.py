#!/usr/bin/env python3
import argparse
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference-prefix", required=True)
    parser.add_argument("--target-prefix", required=True)
    parser.add_argument("--evidence", action="append", required=True)
    parser.add_argument("--source-map", default="docs/parity/source-map.json")
    args = parser.parse_args()
    path = Path(args.source_map)
    document = json.loads(path.read_text(encoding="utf-8"))
    matches = [key for key in document["sources"] if key.startswith(args.reference_prefix)]
    if not matches:
        raise ValueError(f"No sources match {args.reference_prefix}")
    for key in matches:
        suffix = key[len(args.reference_prefix):].lstrip("/")
        target = args.target_prefix + ("/" + suffix if suffix else "")
        document["sources"][key].update({
            "status": "verified",
            "android": [target],
            "evidence": args.evidence,
        })
    path.write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Verified {len(matches)} source file(s) under {args.reference_prefix}.")


if __name__ == "__main__":
    main()
