"""Offline prototype checks; real Paper verifies the manifest's collision masks."""
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from generate_rainbow_shape_models import (
    COLORS, FACES, ROOT, SEASONS, build_assets, cells, elements, model_name, states, write_assets,
)


class RainbowShapeModelsTests(unittest.TestCase):
    def test_all_collision_states_and_volume(self):
        manifest = states()
        self.assertEqual(len(manifest), 43)
        for (kind, half, facing, shape), mask in manifest.items():
            count = 8 if half == "double" else 4 if kind == "slab" else (
                6 if shape == "straight" else 7 if shape.startswith("inner") else 5)
            self.assertEqual(len(cells(mask)), count, (kind, half, facing, shape))
            model = elements(mask)
            covered = {tuple(value//8 for value in e["from"]) for e in model}
            self.assertEqual(covered, cells(mask))
            for e in model:
                x, y, z = (value//8 for value in e["from"])
                self.assertEqual(e["to"], [8*(x+1), 8*(y+1), 8*(z+1)])
                expected = {name for name, (dx, dy, dz) in FACES.items()
                            if (x+dx, y+dy, z+dz) not in covered}
                self.assertEqual(set(e["faces"]), expected)
                for face in e["faces"].values():
                    self.assertEqual(face["texture"], "#all")
                    self.assertTrue(all(0 <= v <= 16 for v in face["uv"]))

    def test_complete_model_references(self):
        assets = build_assets()
        self.assertEqual(len(assets), 43*16*2+8)
        for state in states():
            for color in COLORS:
                name = model_name(color, state)
                model = assets[f"{ROOT}/models/{name}.json"]
                self.assertEqual(model["textures"]["all"], f"minecraft:block/{color}_concrete")
        for path, definition in assets.items():
            self.assertTrue(path.startswith(ROOT + "/"))
            if "/items/" in path:
                model = definition["model"]["model"].removeprefix("slimeworks:")
                self.assertIn(f"{ROOT}/models/{model}.json", assets)
        for suffix, color in SEASONS.items():
            for kind in ("slab", "stairs"):
                name = f"{ROOT}/items/rainbow_{kind}{suffix}.json"
                self.assertIn(f"/{kind}/{color}/", assets[name]["model"]["model"])

    def test_output_never_overwrites_existing_pack(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            existing = root / "pack.mcmeta"
            existing.write_text("owner pack")
            with self.assertRaises(ValueError):
                write_assets(root)
            self.assertEqual(existing.read_text(), "owner pack")
            out = root / "prototype"
            count = write_assets(out)
            self.assertEqual(len(list(out.rglob("*.json"))), count)
            for path, expected in build_assets().items():
                self.assertEqual(json.loads((out/path).read_text()), expected)


if __name__ == "__main__":
    unittest.main()
