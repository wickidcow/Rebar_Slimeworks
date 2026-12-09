#!/usr/bin/env python3
"""Generate prototype Slimeworks shape models, not a production resource pack.

Uses the same collision-state manifest checked against the real Paper server.
No texture files are copied; all textures are references to vanilla concrete.
The output directory must be empty. Do not point at the approved release pack.
"""
import argparse
import csv
import json
from pathlib import Path

MANIFEST = Path(__file__).resolve().parents[1] / "src/nativeTest/resources/rainbow-shape-states.csv"
COLORS = (
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
    "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
)
SEASONS = {"": "white", "_xmas": "white", "_valentine": "pink", "_halloween": "orange"}
DIRECTIONS = ("north", "east", "south", "west")
SHAPES = ("straight", "inner_left", "inner_right", "outer_left", "outer_right")
ROOT = "assets/slimeworks"
PREFIX = "prototype/rainbow_shapes"
AIR_DISPATCH = "assets/minecraft/items/air.json"
FACES = {
    "west": (-1, 0, 0), "east": (1, 0, 0), "down": (0, -1, 0),
    "up": (0, 1, 0), "north": (0, 0, -1), "south": (0, 0, 1),
}


def states():
    with MANIFEST.open(encoding="utf-8", newline="") as source:
        rows = list(csv.DictReader(source))
    expected = {("slab", h, "none", "none") for h in ("bottom", "top", "double")}
    expected |= {("stairs", h, d, s) for h in ("bottom", "top")
                 for d in DIRECTIONS for s in SHAPES}
    result = {}
    for row in rows:
        state = tuple(row[k] for k in ("kind", "half", "facing", "shape"))
        mask = int(row["mask_hex"], 16)
        if state not in expected or state in result or not 1 <= mask <= 255:
            raise ValueError(f"Invalid collision-state manifest row: {row}")
        result[state] = mask
    if set(result) != expected:
        raise ValueError("Incomplete collision-state manifest")
    return result


def cells(mask):
    return {(x, y, z) for y in range(2) for z in range(2) for x in range(2)
            if mask & (1 << (x + 2*z + 4*y))}


def elements(mask):
    occupied = cells(mask)
    result = []
    for x, y, z in sorted(occupied):
        x0, y0, z0 = 8*x, 8*y, 8*z
        x1, y1, z1 = x0+8, y0+8, z0+8
        # Vanilla face-space UV projections. Avoid internal faces between
        # neighboring octants; every external face spans its actual half texture.
        uv = {
            "down": [x0, 16-z1, x1, 16-z0], "up": [x0, z0, x1, z1],
            "north": [16-x1, 16-y1, 16-x0, 16-y0],
            "south": [x0, 16-y1, x1, 16-y0],
            "west": [z0, 16-y1, z1, 16-y0],
            "east": [16-z1, 16-y1, 16-z0, 16-y0],
        }
        faces = {face: {"texture": "#all", "uv": uv[face]}
                 for face, (dx, dy, dz) in FACES.items()
                 if (x+dx, y+dy, z+dz) not in occupied}
        if faces:
            result.append({"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces})
    return result


def model_name(color, state):
    kind, half, facing, shape = state
    suffix = half if kind == "slab" else f"{half}/{facing}/{shape}"
    return f"{PREFIX}/{kind}/{color}/{suffix}"


def item_definition(model):
    return {"model": {"type": "minecraft:model", "model": f"slimeworks:{model}"}}


def build_assets():
    assets = {}
    state_masks = states()
    for state, mask in state_masks.items():
        geometry = elements(mask)
        for color in COLORS:
            name = model_name(color, state)
            assets[f"{ROOT}/models/{name}.json"] = {
                "parent": "minecraft:block/block",
                "textures": {"all": f"minecraft:block/{color}_concrete", "particle": "#all"},
                "display": {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0],
                                      "scale": [1, 1, 1]}},
                "elements": geometry,
            }
            assets[f"{ROOT}/items/{name}.json"] = item_definition(name)
    # Planned inventory item-model IDs. Runtime registration is intentionally
    # gated until the placed-block renderer and placement semantics are proven.
    for season, color in SEASONS.items():
        for kind, state in (("slab", ("slab", "bottom", "none", "none")),
                            ("stairs", ("stairs", "bottom", "east", "straight"))):
            name = f"rainbow_{kind}{season}"
            assets[f"{ROOT}/items/{name}.json"] = item_definition(model_name(color, state))
    # Keep the packet carrier's vanilla air item model. Only exact shape
    # selectors are rendered by this standalone preview; other Rebar
    # overlays remain empty. Never overwrite an existing pack's dispatcher.
    cases = []
    for state in state_masks:
        for color in COLORS:
            name = model_name(color, state)
            cases.append({"when": f"slimeworks:{name}", "model": item_definition(name)["model"]})
    assets[AIR_DISPATCH] = {"model": {
        "type": "minecraft:select", "property": "minecraft:custom_model_data",
        "index": 0, "cases": cases, "fallback": {"type": "minecraft:empty"},
    }}
    return assets


def write_assets(output):
    if output.exists() and (not output.is_dir() or any(output.iterdir())):
        raise ValueError("Prototype output must be a new or empty directory")
    output.mkdir(parents=True, exist_ok=True)
    assets = build_assets()
    for name, data in sorted(assets.items()):
        target = output / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(data, sort_keys=True, separators=(",", ":")) + "\n",
                          encoding="utf-8")
    return len(assets)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(f"Generated {write_assets(args.output)} prototype assets; no production pack was changed")
