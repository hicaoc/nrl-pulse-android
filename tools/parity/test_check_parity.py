import json
import tempfile
import unittest
from pathlib import Path

from tools.parity import check_parity


class SourceInventoryTest(unittest.TestCase):
    def test_missing_reference_file_is_an_error(self):
        errors = check_parity.check_source_inventory(
            ["PTTApp-SwiftUI/PTTApp.swift"], {"sources": {}}, Path(".")
        )
        self.assertTrue(any("unmapped source" in error for error in errors))

    def test_verified_file_must_have_existing_android_file(self):
        mapping = {
            "sources": {
                "PTTApp-SwiftUI/PTTApp.swift": {
                    "task": "M03",
                    "module": "feature/shell",
                    "status": "verified",
                    "android": ["missing.kt"],
                    "evidence": ["report.xml"],
                }
            }
        }
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "report.xml").write_text("ok")
            errors = check_parity.check_source_inventory(
                ["PTTApp-SwiftUI/PTTApp.swift"], mapping, root
            )
        self.assertTrue(any("missing Android file" in error for error in errors))

    def test_verified_file_requires_existing_evidence(self):
        mapping = {
            "sources": {
                "PTTApp-SwiftUI/PTTApp.swift": {
                    "task": "M03",
                    "module": "feature/shell",
                    "status": "verified",
                    "android": ["Shell.kt"],
                    "evidence": [],
                }
            }
        }
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "Shell.kt").write_text("class Shell")
            errors = check_parity.check_source_inventory(
                ["PTTApp-SwiftUI/PTTApp.swift"], mapping, root
            )
        self.assertTrue(any("missing verification evidence" in error for error in errors))

    def test_pending_and_verified_entries_can_pass(self):
        mapping = {
            "sources": {
                "A.swift": {
                    "task": "M01", "module": "core/codec", "status": "pending",
                    "android": [], "evidence": [],
                },
                "B.swift": {
                    "task": "M02", "module": "core/audio", "status": "verified",
                    "android": ["Audio.kt"], "evidence": ["report.xml"],
                },
            }
        }
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "Audio.kt").write_text("class Audio")
            (root / "report.xml").write_text("ok")
            errors = check_parity.check_source_inventory(["A.swift", "B.swift"], mapping, root)
        self.assertEqual([], errors)


class TestInventoryTest(unittest.TestCase):
    def test_missing_xctest_method_is_an_error(self):
        reference = {"Tests/ExampleTests.swift": ["testOne", "testTwo"]}
        mapping = {
            "tests": {
                "Tests/ExampleTests.swift": {
                    "task": "M01",
                    "methods": {
                        "testOne": {
                            "target": "core/codec/src/test/ExampleTest.kt",
                            "test": "testOne", "status": "pending",
                            "android": [], "evidence": [],
                        }
                    },
                }
            }
        }
        errors = check_parity.check_test_inventory(reference, mapping, Path("."))
        self.assertTrue(any("unmapped test" in error and "testTwo" in error for error in errors))

    def test_verified_test_requires_android_test_and_evidence(self):
        reference = {"Tests/ExampleTests.swift": ["testOne"]}
        method = {
            "target": "ExampleTest.kt", "test": "testOne", "status": "verified",
            "android": ["ExampleTest.kt"], "evidence": [],
        }
        mapping = {"tests": {"Tests/ExampleTests.swift": {"task": "M01", "methods": {"testOne": method}}}}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "ExampleTest.kt").write_text("class ExampleTest")
            errors = check_parity.check_test_inventory(reference, mapping, root)
        self.assertTrue(any("missing verification evidence" in error for error in errors))

    def test_valid_test_inventory_passes(self):
        reference = {"Tests/ExampleTests.swift": ["testOne"]}
        method = {
            "target": "ExampleTest.kt", "test": "testOne", "status": "verified",
            "android": ["ExampleTest.kt"], "evidence": ["report.xml"],
        }
        mapping = {"tests": {"Tests/ExampleTests.swift": {"task": "M01", "methods": {"testOne": method}}}}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "ExampleTest.kt").write_text("class ExampleTest")
            (root / "report.xml").write_text("ok")
            errors = check_parity.check_test_inventory(reference, mapping, root)
        self.assertEqual([], errors)


if __name__ == "__main__":
    unittest.main()
