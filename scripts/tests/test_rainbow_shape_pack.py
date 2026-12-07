"""Integration tests against the pinned owner pack, not a fake fixture ZIP."""
import csv
import hashlib
import io
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build_rainbow_shape_pack import build, MAPPING, REPORT
from stage_resource_pack import stage, OWNER_SHA
from verify_resource_pack import verify

ROOT = Path(__file__).resolve().parents[2]


class RainbowShapePackTests(unittest.TestCase):
    def test_full_extension_preserves_owner_assets_and_mappings(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            base = work / "base.zip"
            stage(ROOT / "release-assets/SlimeworksResourcepack.zip", base)
            target = work / "preview.zip"
            stats = build(base, target)
            self.assertEqual(stats["mapped_items"], 573)
            self.assertEqual(stats["item_definitions"], 1261)
            self.assertEqual(hashlib.sha256(base.read_bytes()).hexdigest(), OWNER_SHA)
            with ZipFile(base) as original, ZipFile(target) as expanded:
                self.assertEqual(len(expanded.namelist()), len(original.namelist()) + 1386)
                self.assertNotIn("assets/minecraft/items/air.json", original.namelist())
                self.assertIn("assets/minecraft/items/air.json", expanded.namelist())
                self.assertIsNone(expanded.testzip())
                self.assertIn(REPORT, expanded.namelist())
                for name in original.namelist():
                    if name != MAPPING:
                        self.assertEqual(expanded.read(name), original.read(name), name)
                old_csv = original.read(MAPPING)
                new_csv = expanded.read(MAPPING)
                self.assertTrue(new_csv.startswith(old_csv))
                rows = list(csv.DictReader(io.StringIO(new_csv.decode("utf-8-sig"))))
                self.assertEqual([r["custom_model_data"] for r in rows[-8:]],
                                 [str(i) for i in range(2200566, 2200574)])
                self.assertTrue(all(not row["legacy_materials"] for row in rows[-8:]))
                mapping = work / "mapping.csv"
                mapping.write_bytes(new_csv)
                self.assertFalse(verify(mapping, target, rainbow_shapes=True)[1])
                self.assertTrue(verify(mapping, target)[1],
                                "Render-only definitions must not bypass default strict audit")
                # Corrupt one exact generated asset, without changing the inventory mapping.
                damaged = work / "damaged.zip"
                with ZipFile(damaged, "w") as changed:
                    for name in expanded.namelist():
                        data = expanded.read(name)
                        if name == "assets/slimeworks/items/prototype/rainbow_shapes/slab/white/bottom.json":
                            data = b'{"model":{"type":"minecraft:model","model":"minecraft:block/stone"}}'
                        changed.writestr(name, data)
                errors = verify(mapping, damaged, rainbow_shapes=True)[1]
                self.assertTrue(any("Rainbow shape asset missing or changed" in e for e in errors))
                damaged_dispatch = work / "damaged-dispatch.zip"
                with ZipFile(damaged_dispatch, "w") as changed:
                    for name in expanded.namelist():
                        data = expanded.read(name)
                        if name == "assets/minecraft/items/air.json":
                            data = b'{"model":{"type":"minecraft:empty"}}'
                        changed.writestr(name, data)
                errors = verify(mapping, damaged_dispatch, rainbow_shapes=True)[1]
                self.assertTrue(any("Rainbow shape asset missing or changed: assets/minecraft/items/air.json" in e
                                    for e in errors))
            repeat = work / "repeat.zip"
            build(base, repeat)
            self.assertEqual(target.read_bytes(), repeat.read_bytes())
            with self.assertRaises(ValueError):
                build(base, target)

    def test_unapproved_base_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory) / "bad.zip"
            base.write_bytes(b"not the approved base")
            target = base.with_name("preview.zip")
            with self.assertRaises(ValueError):
                build(base, target)
            self.assertFalse(target.exists())
