#!/usr/bin/env python3
import argparse
import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path


def android_format(value):
    index = 0
    pattern = re.compile(r"%(?:(\d+)\$)?([-+0-9]*(?:\.\d+)?)?(@|lld|llu|ld|lu|d|u|f|s|x|X)")
    def replace(match):
        nonlocal index
        index += 1
        position = match.group(1) or str(index)
        flags = match.group(2) or ""
        source_specifier = match.group(3)
        specifier = "s" if source_specifier in {"@", "s"} else ("x" if source_specifier in {"x", "X"} else ("d" if source_specifier in {"lld", "llu", "ld", "lu", "d", "u"} else "f"))
        return f"%{position}${flags}{specifier}"
    return pattern.sub(replace, value).replace("'", "\\'")


def resource_name(key):
    return "s_" + hashlib.sha256(key.encode("utf-8")).hexdigest()[:16]


def unit(entry, language):
    return entry.get("localizations", {}).get(language, {}).get("stringUnit", {}).get("value")


def write_resources(path, entries, language):
    path.parent.mkdir(parents=True, exist_ok=True)
    root = ET.Element("resources")
    app_name = ET.SubElement(root, "string", name="app_name")
    app_name.text = "NRL" if language == "en" else "NRL 互联"
    for entry in entries:
        element = ET.SubElement(root, "string", name=entry["name"])
        formatted = android_format(entry[language])
        formatted = re.sub(r'(?<!%)%(?!%)', '%%', formatted)
        element.text = re.sub(r'\\(?![nrt\\\'\"])', r'\\\\', formatted)
    ET.indent(root, space="    ")
    ET.ElementTree(root).write(path, encoding="utf-8", xml_declaration=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--ios-root", default="/Users/caocheng/Documents/PTTApp-ios")
    parser.add_argument("--android-root", default=".")
    args = parser.parse_args()
    ios = Path(args.ios_root)
    android = Path(args.android_root)
    source = json.loads((ios / "PTTApp-SwiftUI/Resources/Localizable.xcstrings").read_text(encoding="utf-8"))
    overrides_path = android / "tools/parity/string-translations.json"
    overrides = json.loads(overrides_path.read_text(encoding="utf-8")) if overrides_path.exists() else {}
    entries = []
    mapping = {}
    for key in sorted(source["strings"]):
        original = source["strings"][key]
        override = overrides.get(key, {})
        has_chinese = bool(re.search(r"[\u3400-\u9fff]", key))
        en = override.get("en") or unit(original, "en") or key
        zh = override.get("zh-Hans") or override.get("zh") or unit(original, "zh-Hans") or key
        en_missing = has_chinese and not unit(original, "en") and not override.get("en")
        zh_missing = False
        entry = {
            "name": resource_name(key), "key": key, "en": en, "zh": zh,
            "en_missing": en_missing, "zh_missing": zh_missing,
            "allow_same": not re.search(r"[\u3400-\u9fff]", en + zh) and android_format(en) == android_format(zh),
        }
        mapping[key] = entry
        entries.append(entry)
    extras_path = android / "tools/parity/android-string-translations.json"
    extras = json.loads(extras_path.read_text(encoding="utf-8")) if extras_path.exists() else {}
    for key, value in extras.items():
        if key not in mapping:
            entry = {"key": key, **value}
            mapping[key] = entry
            entries.append(entry)
    (android / "docs/parity").mkdir(parents=True, exist_ok=True)
    (android / "docs/parity/string-map.json").write_text(json.dumps({"strings": mapping}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    write_resources(android / "app/src/main/res/values/strings.xml", entries, "en")
    write_resources(android / "app/src/main/res/values-zh-rCN/strings.xml", entries, "zh")
    for module in (android / "feature").iterdir():
        sources = list((module / "src/main").rglob("*.kt")) if (module / "src/main").exists() else []
        used = set()
        for source_file in sources:
            used.update(re.findall(r"R\.string\.(s_[a-f0-9]+)", source_file.read_text(encoding="utf-8")))
        if used:
            module_entries = [entry for entry in entries if entry["name"] in used]
            write_resources(module / "src/main/res/values/strings.xml", module_entries, "en")
            write_resources(module / "src/main/res/values-zh-rCN/strings.xml", module_entries, "zh")
    missing = sum(entry["en_missing"] or entry["zh_missing"] for entry in entries)
    print(f"Generated {len(entries)} reference strings; {missing} need translation overrides.")


if __name__ == "__main__":
    main()
