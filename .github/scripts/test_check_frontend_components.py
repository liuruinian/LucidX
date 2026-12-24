"""SQL resource component registrations must resolve to real Vue pages."""

from pathlib import Path
import tempfile
import unittest

from check_frontend_components import check_frontend_components


class FrontendComponentCheckTest(unittest.TestCase):
    def test_current_seed_components_resolve(self):
        root = Path(__file__).resolve().parents[2]
        self.assertEqual([], check_frontend_components(root))

    def test_missing_component_is_reported_with_source(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            seed = root / "lucidx-deploy/sql/seed/R__demo.sql"
            seed.parent.mkdir(parents=True)
            seed.write_text("insert into lx_sys_resource(component) values ('system/missing/index');", encoding="utf-8")
            (root / "lucidx-fe/src/views/system").mkdir(parents=True)

            problems = check_frontend_components(root)

            self.assertEqual(1, len(problems))
            self.assertIn("system/missing/index", problems[0])
            self.assertIn("R__demo.sql", problems[0])

    def test_index_and_flat_vue_components_are_supported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            seed = root / "lucidx-deploy/sql/seed/R__demo.sql"
            seed.parent.mkdir(parents=True)
            seed.write_text(
                "insert into lx_sys_resource(component) values ('system/flat'),('system/nested/index');",
                encoding="utf-8",
            )
            views = root / "lucidx-fe/src/views/system"
            (views / "nested").mkdir(parents=True)
            (views / "flat.vue").write_text("<template />", encoding="utf-8")
            (views / "nested/index.vue").write_text("<template />", encoding="utf-8")

            self.assertEqual([], check_frontend_components(root))


if __name__ == "__main__":
    unittest.main()
