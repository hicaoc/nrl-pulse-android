#!/usr/bin/env python3
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT))
from tools.parity.generate_strings import resource_name
FILES = list((ROOT / "app/src/main/java/com/nrlptt/pttapp/ui").rglob("*.kt")) + list((ROOT / "feature").glob("*/src/main/**/*.kt"))


def main():
    mapping = json.loads((ROOT / "docs/parity/string-map.json").read_text(encoding="utf-8"))["strings"]
    overrides = json.loads((ROOT / "tools/parity/android-string-translations.json").read_text(encoding="utf-8"))
    literal = re.compile(r'"((?:[^"\\]|\\.)*)"')
    changed = []
    for path in FILES:
        source = path.read_text(encoding="utf-8")
        used = set()
        def replace(match):
            key = match.group(1)
            if not key.strip() or "$" in key:
                return match.group(0)
            chinese = bool(re.search(r"[\u3400-\u9fff]", key))
            direct_text = re.search(r'\bText\s*\(\s*$', source[max(0, match.start()-20):match.start()])
            if not chinese and not direct_text:
                return match.group(0)
            entry = mapping.get(key)
            if entry is None:
                translation = overrides.get(key, {})
                entry = {
                    "name": resource_name("android:" + key), "key": key,
                    "en": translation.get("en", key), "zh": translation.get("zh", key),
                    "en_missing": chinese and not translation.get("en"),
                    "zh_missing": False,
                    "allow_same": not chinese,
                }
                mapping[key] = entry
            used.add(entry["name"])
            return f'stringResource(R.string.{entry["name"]})'
        updated = literal.sub(replace, source)
        if updated == source:
            continue
        if "import androidx.compose.ui.res.stringResource" not in updated:
            updated = updated.replace("import androidx.compose.runtime.Composable", "import androidx.compose.runtime.Composable\nimport androidx.compose.ui.res.stringResource", 1)
        relative = path.relative_to(ROOT)
        namespace = "com.nrlptt.pttapp" if relative.parts[0] == "app" else "com.nrlptt.pttapp." + ".".join(relative.parts[:2])
        r_import = f"import {namespace}.R"
        if r_import not in updated:
            package_end = updated.index("\n", updated.index("package ")) + 1
            updated = updated[:package_end] + "\n" + r_import + updated[package_end:]
        path.write_text(updated, encoding="utf-8")
        changed.append(str(relative))
    (ROOT / "docs/parity/string-map.json").write_text(json.dumps({"strings": mapping}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    extras = {key: {"en": value["en"], "zh": value["zh"], "name": value["name"], "en_missing": value["en_missing"], "zh_missing": value["zh_missing"], "allow_same": value["allow_same"]}
              for key, value in mapping.items() if value["name"] == resource_name("android:" + key)}
    (ROOT / "tools/parity/android-string-translations.json").write_text(json.dumps(extras, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Migrated literals in {len(changed)} files; {len(extras)} Android-specific strings.")


if __name__ == "__main__":
    main()
