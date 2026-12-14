import tempfile
import unittest
from pathlib import Path

from tools.parity.check_api import compare
from tools.parity.check_placeholders import scan


class ReleaseGateToolsTest(unittest.TestCase):
    def test_api_comparison_reports_both_directions(self):
        self.assertEqual(["missing Android API: /a", "additional Android API needs reference mapping: /c"], compare({"/a", "/b"}, {"/b", "/c"}))

    def test_placeholder_scan_ignores_tests_and_build(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "app/src/main/java/Test.kt"
            source.parent.mkdir(parents=True)
            source.write_text('val x = TODO("later")\n')
            test = root / "app/src/test/java/Test.kt"
            test.parent.mkdir(parents=True)
            test.write_text('val x = TODO("allowed in fixture")\n')
            errors = scan(root)
            self.assertEqual(1, len(errors))
            self.assertIn("placeholder", errors[0])


if __name__ == "__main__":
    unittest.main()
