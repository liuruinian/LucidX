"""Keep the offline configuration catalog aligned with Nacos templates."""

import re
import unittest

from check_build_policy import DEFAULT_ROOT


class ConfigCatalogTest(unittest.TestCase):
    def test_catalog_contains_every_nacos_environment_variable(self):
        config_directory = DEFAULT_ROOT / "lucidx-deploy/nacos/config"
        placeholders = set()
        for path in config_directory.glob("*.yaml"):
            placeholders.update(re.findall(r"\$\{([A-Z][A-Z0-9_]*)(?::[^}]*)?\}", path.read_text(encoding="utf-8")))

        catalog = DEFAULT_ROOT / (
            "lucidx-tooling/lucidx-config-toolkit/src/main/java/com/lucidx/toolkit/ConfigCatalog.java"
        )
        declarations = re.findall(
            r'(?:variable|required|secret|productionSecret|productionRequired|masterKey)\("([A-Z][A-Z0-9_]*)"',
            catalog.read_text(encoding="utf-8"),
        )

        self.assertEqual(len(declarations), len(set(declarations)), "catalog contains duplicate variables")
        self.assertFalse(
            placeholders - set(declarations),
            f"Nacos variables missing from catalog: {sorted(placeholders - set(declarations))}",
        )


if __name__ == "__main__":
    unittest.main()
