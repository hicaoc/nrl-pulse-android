import json
import tempfile
import unittest
from pathlib import Path

from tools.parity.check_strings import audit_resources, hardcoded_compose
from tools.parity.generate_strings import android_format


class StringChecksTest(unittest.TestCase):
    def test_missing_duplicate_and_untranslated_resources_fail(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            default = root / "values/strings.xml"
            translated = root / "values-zh-rCN/strings.xml"
            default.parent.mkdir()
            default.write_text('<resources><string name="hello">Hello</string><string name="hello">Hello</string></resources>')
            translated.parent.mkdir()
            translated.write_text('<resources><string name="hello">你好</string></resources>')
            mapping = {"strings": {"你好": {"name": "hello", "en": "你好", "zh": "你好", "en_missing": False, "zh_missing": False}, "额外": {"name": "extra", "en": "Extra", "zh": "额外", "en_missing": False, "zh_missing": False}}}
            errors = audit_resources(default, translated, root / "map.json", mapping)
            self.assertTrue(any("duplicate" in error for error in errors))
            self.assertTrue(any("untranslated" in error for error in errors))
            self.assertTrue(any("missing" in error for error in errors))

    def test_valid_resources_and_compose_pass(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            default = root / "strings.xml"
            translated = root / "strings-zh.xml"
            default.write_text('<resources><string name="hello">Hello</string></resources>')
            translated.write_text('<resources><string name="hello">你好</string></resources>')
            mapping = {"strings": {"你好": {"name": "hello", "en": "Hello", "zh": "你好", "en_missing": False, "zh_missing": False}}}
            self.assertEqual([], audit_resources(default, translated, root / "map.json", mapping))
            compose = root / "Screen.kt"
            compose.write_text('Text(stringResource(R.string.hello)); Text("Hardcoded"); SettingsRow("中文")')
            errors = hardcoded_compose([compose])
            self.assertEqual(2, len(errors))

    def test_escaped_format_arguments_fail(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            default = root / "strings.xml"
            translated = root / "strings-zh.xml"
            default.write_text('<resources><string name="hello">Hello %%1$s</string></resources>')
            translated.write_text('<resources><string name="hello">你好 %%1$s</string></resources>')
            mapping = {"strings": {"你好": {"name": "hello", "en": "Hello", "zh": "你好", "en_missing": False, "zh_missing": False}}}
            errors = audit_resources(default, translated, root / "map.json", mapping)
            self.assertEqual(2, len([error for error in errors if "escaped format" in error]))

    def test_ios_format_arguments_become_positional_android_arguments(self):
        self.assertEqual("%1$s %2$d %3$.1f", android_format("%@ %lld %.1f"))
        self.assertEqual("%1$s", android_format("%1$@"))
        self.assertEqual("100%%", android_format("100%%"))


if __name__ == "__main__":
    unittest.main()
