"""Cheap, dependency-free structural guard for Paper's plugin descriptor.

Paper reads this YAML before Slimeworks can load. A permission mistakenly
outdented to the root used to pass compilation, then wasted both native
boot workflows. This preflight runs before Gradle and Paper downloads.
"""
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[2]
DESCRIPTOR = ROOT / "src/main/resources/paper-plugin.yml"
CONFIG = ROOT / "src/main/resources/config.yml"

# Only declared Paper descriptor root fields may appear at column zero.
ROOT_KEYS = {
    "name", "main", "version", "description", "api-version",
    "authors", "website", "dependencies", "permissions",
}
DEFAULT_ALLOWED = {
    "angel", "firefighter", "waterbreather", "lavawalker",
    "warrior", "knight", "traveller",
}
EXPERIMENTAL = {
    "anvil", "magician", "wise", "miner",
    "hunter", "farmer", "caveman", "whirlwind", "wizard",
}


class PaperPluginDescriptorTests(unittest.TestCase):
    def test_plugin_permissions_remain_nested_and_unique(self):
        section = None
        current = None
        roots = set()
        permissions = {}
        for line_no, raw in enumerate(DESCRIPTOR.read_text(encoding="utf-8").splitlines(), 1):
            if not raw.strip() or raw.lstrip().startswith("#"):
                continue
            self.assertNotIn("\t", raw, f"Tab in descriptor at line {line_no}")
            line = raw.rstrip()
            indent = len(line) - len(line.lstrip(" "))
            if indent == 0:
                match = re.fullmatch(r"([a-z][a-z-]*):(?:\s*.*)?", line)
                self.assertIsNotNone(match, f"Invalid root mapping at line {line_no}: {line}")
                key = match.group(1)
                self.assertIn(key, ROOT_KEYS, f"Unexpected root key at line {line_no}: {key}")
                self.assertNotIn(key, roots, f"Duplicate root key: {key}")
                roots.add(key)
                section = key
                current = None
            elif section == "permissions":
                if indent == 2:
                    match = re.fullmatch(r"  (slimeworks\.[a-z0-9_.-]+):\s*", line)
                    self.assertIsNotNone(match, f"Invalid permission at line {line_no}: {line}")
                    current = match.group(1)
                    self.assertNotIn(current, permissions, f"Duplicate permission: {current}")
                    permissions[current] = {}
                elif indent == 4:
                    self.assertIsNotNone(current, f"Orphan permission setting at line {line_no}")
                    match = re.fullmatch(r"    (default|description):\s*(.*?)\s*", line)
                    self.assertIsNotNone(match, f"Unexpected permission setting at line {line_no}: {line}")
                    field, value = match.groups()
                    self.assertNotIn(field, permissions[current], f"Duplicate {field} for {current}")
                    self.assertTrue(value, f"Empty {field} for {current}")
                    permissions[current][field] = value
                else:
                    self.fail(f"Unexpected permission indentation at line {line_no}: {line}")

        self.assertTrue({"name", "main", "version", "dependencies", "permissions"} <= roots)
        for family in DEFAULT_ALLOWED | EXPERIMENTAL:
            name = f"slimeworks.talismans.{family}.use"
            self.assertIn(name, permissions, f"Missing talisman permission: {name}")
            expected = "false" if family in EXPERIMENTAL else "true"
            self.assertEqual(permissions[name].get("default"), expected,
                             f"Incorrect default permission for {name}")

    def test_unverified_talismans_remain_disabled_on_fresh_servers(self):
        text = CONFIG.read_text(encoding="utf-8")
        for module in (
            "anvil-talismans", "magician-wise-talismans",
            "miner-talismans", "remaining-talismans",
        ):
            self.assertRegex(text, rf"(?m)^{re.escape(module)}:\n  enabled: false\s*(?:\n|$)")


if __name__ == "__main__":
    unittest.main()
