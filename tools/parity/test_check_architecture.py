import tempfile
import unittest
from pathlib import Path

from tools.parity import check_architecture


class ArchitectureTest(unittest.TestCase):
    def test_dependency_cycle_is_rejected(self):
        graph = {":app": [":core:a"], ":core:a": [":core:b"], ":core:b": [":core:a"]}
        cycles = check_architecture.find_cycles(graph)
        self.assertTrue(any(set(cycle) == {":core:a", ":core:b"} for cycle in cycles))

    def test_acyclic_graph_passes(self):
        graph = {":app": [":feature:nrl"], ":feature:nrl": [":core:model"], ":core:model": []}
        self.assertEqual([], check_architecture.find_cycles(graph))

    def test_pure_module_rejects_android_import(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "core/model/src/main/kotlin/Model.kt"
            source.parent.mkdir(parents=True)
            source.write_text("import android.content.Context\n")
            errors = check_architecture.check_pure_sources(root, ["core/model"])
        self.assertTrue(any("Android dependency" in error for error in errors))

    def test_pure_module_allows_kotlin(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "core/model/src/main/kotlin/Model.kt"
            source.parent.mkdir(parents=True)
            source.write_text("data class Model(val id: String)\n")
            errors = check_architecture.check_pure_sources(root, ["core/model"])
        self.assertEqual([], errors)


if __name__ == "__main__":
    unittest.main()
