#!/usr/bin/env python3
import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def resource_values(path):
    root = ET.parse(path).getroot()
    values = [child for child in root if child.tag in {"string", "plurals"}]
    names = [child.attrib.get("name", "") for child in values]
    duplicates = sorted({name for name in names if names.count(name) > 1})
    result = {}
    for child in values:
        if child.tag == "string":
            result[child.attrib["name"]] = child.text or ""
    return result, duplicates


def strip_comments(source):
    source = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return re.sub(r"//[^\n]*", "", source)


def hardcoded_text(value):
    if value.startswith("${") and "}" not in value or "${if" in value:
        return False
    static = re.sub(r"\$\{[^}]*\}", "", value)
    static = re.sub(r"\$\w+", "", static)
    if re.search(r"[\u3400-\u9fff]", static):
        return True
    words = re.findall(r"[A-Za-z]+", static)
    technical = {"TG", "TS", "CH", "ID", "OIDC", "WPM", "Hz", "MHz", "NRL", "DMR", "FMO", "PCM"}
    return any(word not in technical for word in words)


def hardcoded_compose(files):
    errors = []
    for path in files:
        source = strip_comments(path.read_text(encoding="utf-8"))
        for match in re.finditer(r'\bText\s*\(\s*"((?:[^"\\]|\\.)*)"', source):
            value = match.group(1)
            if value.strip() and hardcoded_text(value):
                errors.append(f"{path}: hardcoded Text: {value}")
        for match in re.finditer(r'"([^"\n]*[\u3400-\u9fff][^"\n]*)"', source):
            errors.append(f"{path}: hardcoded Chinese text: {match.group(1)}")
    return errors


def audit_resources(default, translated, map_path, document=None):
    errors = []
    try:
        english, duplicate_en = resource_values(default)
        chinese, duplicate_zh = resource_values(translated)
    except (OSError, ET.ParseError) as error:
        return [str(error)]
    errors.extend(f"duplicate English resource: {name}" for name in duplicate_en)
    errors.extend(f"duplicate Chinese resource: {name}" for name in duplicate_zh)
    for language, values in (("English", english), ("Chinese", chinese)):
        errors.extend(f"escaped format argument in {language} resource {name}" for name, value in values.items() if re.search(r"%%[1-9]", value))
    document = document if document is not None else json.loads(map_path.read_text(encoding="utf-8"))
    for key, entry in document["strings"].items():
        name = entry["name"]
        if name not in english:
            errors.append(f"missing English resource {name}: {key}")
        if name not in chinese:
            errors.append(f"missing Chinese resource {name}: {key}")
        if entry.get("en_missing") or entry.get("zh_missing"):
            errors.append(f"untranslated reference key: {key}")
        elif english.get(name) == chinese.get(name) and not entry.get("allow_same", False):
            errors.append(f"untranslated resource {name}: {key}")
        if name in english and not english[name] and entry.get("en"):
            errors.append(f"empty English resource: {name}")
        if name in chinese and not chinese[name] and entry.get("zh"):
            errors.append(f"empty Chinese resource: {name}")
    return errors


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--android-root", default=".")
    parser.add_argument("--string-map", default="docs/parity/string-map.json")
    args = parser.parse_args()
    root = Path(args.android_root)
    mapping = root / args.string_map if not Path(args.string_map).is_absolute() else Path(args.string_map)
    default = root / "app/src/main/res/values/strings.xml"
    translated = root / "app/src/main/res/values-zh-rCN/strings.xml"
    errors = audit_resources(default, translated, mapping)
    compose = list((root / "app/src/main/java/com/nrlptt/pttapp/ui").rglob("*.kt"))
    compose += list((root / "feature").glob("*/src/main/**/*.kt"))
    errors.extend(hardcoded_compose(compose))
    if errors:
        print("\n".join(errors))
        print(f"String checks failed with {len(errors)} error(s).")
        return 1
    print("String resources and Compose localization checks passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
