"""Test the pinned owner resource pack staging contract."""
import hashlib
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from stage_resource_pack import stage, OWNER_SHA

ROOT = Path(__file__).resolve().parents[2]


class StageResourcePackTests(unittest.TestCase):
    def test_repository_input_reproduces_owner_upload(self):
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "SlimeworksResourcepack.zip"
            stage(ROOT / "release-assets/SlimeworksResourcepack.zip", target)
            self.assertEqual(hashlib.sha256(target.read_bytes()).hexdigest(), OWNER_SHA)
            with ZipFile(target) as archive:
                self.assertEqual(len(archive.namelist()), 2724)
                self.assertIsNone(archive.testzip())
                self.assertIn("docs/Slimeworks-Item-ID-Mapping.csv", archive.namelist())
            direct = target.with_name("direct.zip")
            stage(target, direct)
            self.assertEqual(target.read_bytes(), direct.read_bytes())

    def test_unknown_input_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "bad.zip"
            source.write_bytes(b"not the approved pack")
            target = source.with_name("output.zip")
            with self.assertRaises(ValueError):
                stage(source, target)
            self.assertFalse(target.exists())
