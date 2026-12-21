"""The drift gate must check pristine generation and deployed ownership independently."""

import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import check_generated_artifacts as codegen


class CodegenGateTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        for name in ("Owned.java", "Extension.java", "V11__fixture.sql"):
            (self.root / name).write_text("original\n", encoding="utf-8")

    def test_reports_changed_and_missing_golden_files(self):
        golden = codegen.fingerprints(self.root)
        codegen.compare(golden, codegen.fingerprints(self.root))

        (self.root / "Owned.java").write_text("drift\n", encoding="utf-8")
        (self.root / "Extension.java").unlink()
        (self.root / "extra").write_text("extra", encoding="utf-8")

        with self.assertRaisesRegex(ValueError, "Extension.java.*Owned.java.*extra"):
            codegen.compare(golden, codegen.fingerprints(self.root))

    def test_ownership_exercise_rejects_silent_overwrite(self):
        def overwrite(*args, **kwargs):
            (self.root / "Extension.java").write_text("lost", encoding="utf-8")

        with self.assertRaisesRegex(ValueError, "Extension.java"):
            codegen.prove_preservation(self.root, ["Extension.java", "V11__fixture.sql"], overwrite)

    def test_ownership_exercise_detects_preservation_without_changing_golden(self):
        expected = codegen.fingerprints(self.root)
        codegen.prove_preservation(self.root, ["Extension.java", "V11__fixture.sql"], lambda: None)

        codegen.compare(expected, codegen.fingerprints(self.root))

    def test_rejects_an_incomplete_generated_tree(self):
        with self.assertRaises(ValueError):
            codegen.assert_installed(self.root, {"missing": "expected"})

    def test_scaffold_integration_is_limited_to_a_disposable_copy(self):
        with self.assertRaisesRegex(ValueError, "临时"):
            codegen.register_scaffold(codegen.ROOT)

    def test_scaffold_copy_includes_an_already_installed_frontend(self):
        entry = "lucidx-fe/src/views/system/asset/index.vue"
        source = self.root / entry
        source.parent.mkdir(parents=True)
        source.write_text("generated", encoding="utf-8")
        checkout = self.root / "checkout"

        with patch.object(codegen, "ROOT", self.root), patch.object(
            codegen.subprocess, "check_output", return_value=entry.encode()
        ), patch.object(codegen, "invoke", side_effect=RuntimeError("stop after copy")):
            with self.assertRaisesRegex(RuntimeError, "stop after copy"):
                codegen.verify_standalone(checkout)

        self.assertTrue((checkout / entry).is_file())

    def test_rejects_unsafe_golden_paths(self):
        for name in ("../x", "C:/outside", "/tmp/file", "test\\example"):
            with self.assertRaisesRegex(ValueError, "路径"):
                codegen.assert_installed(self.root, {name: "value"})


if __name__ == "__main__":
    unittest.main()
