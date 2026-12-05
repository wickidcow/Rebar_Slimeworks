"""Synthetic tests for the offline auditor; CI separately checks the staged binary pack."""
import csv
import json
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from verify_resource_pack import verify


class PackAuditTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.mapping = Path(self.tmp.name) / "mapping.csv"
        self.zip = Path(self.tmp.name) / "pack.zip"
        self.row = {
            "source_id": "GOLD_PAN", "slimeworks_id": "slimeworks:gold_pan",
            "base_material": "minecraft:bowl",
            "item_definition": "assets/slimeworks/items/gold_pan.json",
            "model_resources": "slimeworks:item/tools/gold_pan",
            "custom_model_data": "2200053"
        }
        self.members = {
            "pack.mcmeta": json.dumps({"pack": {"pack_format": 75,
                "min_format": [75, 0], "max_format": [97, 1]}}),
            "CREDITS.md": "Attribution file; licensing separately reviewed",
            "assets/slimeworks/items/gold_pan.json": json.dumps({"model": {
                "type": "minecraft:model", "model": "slimeworks:item/tools/gold_pan"}}),
            "assets/slimeworks/models/item/tools/gold_pan.json": json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "slimeworks:item/tools/gold_pan"}}),
            "assets/slimeworks/textures/item/tools/gold_pan.png": b"PNG stub"
        }
        self.write()

    def write(self, rows=None, members=None):
        with self.mapping.open("w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=list(self.row))
            writer.writeheader()
            writer.writerows([self.row] if rows is None else rows)
        with ZipFile(self.zip, "w") as z:
            for path, content in (self.members if members is None else members).items():
                z.writestr(path, content)

    def test_valid_simple_pack(self):
        stats, errors = verify(self.mapping, self.zip)
        self.assertFalse(errors)
        self.assertEqual(1, stats["mapped_items"])
        self.assertEqual(1, stats["textures_checked"])

    def test_missing_texture_fails(self):
        members = dict(self.members)
        members.pop("assets/slimeworks/textures/item/tools/gold_pan.png")
        self.write(members=members)
        _, errors = verify(self.mapping, self.zip)
        self.assertTrue(any("missing texture" in e for e in errors))

    def test_missing_nested_model_fails(self):
        members = dict(self.members)
        members["assets/slimeworks/items/gold_pan.json"] = json.dumps({"model": {
            "type": "minecraft:condition", "property": "minecraft:using_item",
            "on_true": {"type": "minecraft:model", "model": "slimeworks:item/missing"},
            "on_false": {"type": "minecraft:model", "model": "slimeworks:item/tools/gold_pan"}}})
        self.write(members=members)
        _, errors = verify(self.mapping, self.zip)
        self.assertTrue(any("missing model" in e for e in errors))

    def test_mapping_model_list_must_match_conditional_definitions(self):
        row = dict(self.row)
        row["model_resources"] = "slimeworks:item/incorrect_model"
        self.write(rows=[row])
        _, errors = verify(self.mapping, self.zip)
        self.assertTrue(any("CSV model_resources differs" in e for e in errors))

    def test_duplicate_item_ids_fail(self):
        self.write(rows=[self.row, self.row])
        _, errors = verify(self.mapping, self.zip)
        self.assertTrue(any("Duplicate native ID" in e for e in errors))
        self.assertTrue(any("duplicate custom-model number" in e for e in errors))

    def test_older_pack_format_fails(self):
        members = dict(self.members)
        members["pack.mcmeta"] = json.dumps({"pack": {
            "min_format": [75, 0], "max_format": [88, 0]}})
        self.write(members=members)
        _, errors = verify(self.mapping, self.zip)
        self.assertTrue(any("outside declared" in e for e in errors))


if __name__ == "__main__":
    unittest.main()
