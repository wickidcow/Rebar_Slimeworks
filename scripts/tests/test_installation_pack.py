"""Regression for default selection, explicit failure and combined profiles."""
import hashlib
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from stage_installation_pack import check, stage
from stage_ie2_pack import IE2_SHA
from stage_resource_pack import OWNER_SHA
from build_rainbow_shape_pack import build, MAPPING
from verify_resource_pack import verify

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / "release-assets/SlimeworksResourcepack.zip"
IE2 = ROOT / "release-assets/SlimeworksResourcepack-IE2.zip"


class InstallationPackTests(unittest.TestCase):
    def test_default_and_required_missing(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            missing = root / "absent.zip"
            output = root / "output.zip"
            self.assertEqual(stage(CORE, missing, output), 565)
            self.assertEqual(hashlib.sha256(output.read_bytes()).hexdigest(), OWNER_SHA)
            self.assertEqual(check(output, missing), 565)
            with self.assertRaises(ValueError):
                stage(CORE, missing, output, True)
            self.assertEqual(hashlib.sha256(output.read_bytes()).hexdigest(), OWNER_SHA)
            missing.write_bytes(b"unreviewed")
            with self.assertRaises(ValueError):
                stage(CORE, missing, output)
            self.assertEqual(hashlib.sha256(output.read_bytes()).hexdigest(), OWNER_SHA)

    @unittest.skipUnless(IE2.is_file(), "Exact reviewed IE2 input is not committed")
    def test_reviewed_ie2_selection_and_combined_preview(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            output = root / "output.zip"
            self.assertEqual(stage(CORE, IE2, output), 690)
            self.assertEqual(hashlib.sha256(output.read_bytes()).hexdigest(), IE2_SHA)
            preview = root / "combined.zip"
            result = build(output, preview)
            self.assertEqual(result["mapped_items"], 698)
            self.assertEqual(result["item_definitions"], 1386)
            with ZipFile(output) as base, ZipFile(preview) as expanded:
                self.assertIsNone(expanded.testzip())
                self.assertEqual(len(expanded.namelist()), len(base.namelist()) + 1386)
                for name in base.namelist():
                    if name != MAPPING:
                        self.assertEqual(base.read(name), expanded.read(name), name)
                self.assertTrue(expanded.read(MAPPING).startswith(base.read(MAPPING)))
                mapping = root / "mapping.csv"
                mapping.write_bytes(expanded.read(MAPPING))
            self.assertFalse(verify(mapping, preview, rainbow_shapes=True)[1])
