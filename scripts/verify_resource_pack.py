#!/usr/bin/env python3
"""Static native-ID / resource-pack asset integrity validator.

Does not render in Minecraft, check copyright permissions, or publish assets.
No network calls or binary extraction. Python 3 standard library only.
"""
import argparse
import csv
import json
import re
import sys
from pathlib import Path
from zipfile import ZipFile

KEY = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")
REQUIRED = {"source_id", "slimeworks_id", "base_material",
            "item_definition", "model_resources", "custom_model_data"}
MC_26_3_PACK_FORMAT = (97, 1)


def asset_path(key, kind, suffix):
    if not KEY.fullmatch(key):
        raise ValueError(f"Invalid asset ID: {key!r}")
    namespace, path = key.split(":", 1)
    return f"assets/{namespace}/{kind}/{path}{suffix}"


def nested_models(value):
    if isinstance(value, dict):
        if value.get("type") == "minecraft:model":
            yield value.get("model")
        for child in value.values():
            yield from nested_models(child)
    elif isinstance(value, list):
        for child in value:
            yield from nested_models(child)


def verify(mapping, resource_pack, *, rainbow_shapes=False):
    errors = []
    stats = {"mapped_items": 0, "item_definitions": 0, "model_references": 0,
             "model_files": 0, "textures_checked": 0, "json_documents": 0}
    with Path(mapping).open(encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)
        if not REQUIRED.issubset(reader.fieldnames or []):
            raise ValueError("Mapping CSV is missing required columns")
        rows = list(reader)
    stats["mapped_items"] = len(rows)
    if not rows:
        errors.append("Mapping CSV is empty")

    with ZipFile(resource_pack) as archive:
        paths = archive.namelist()
        names = set(paths)
        if len(names) != len(paths):
            errors.append("ZIP contains duplicate paths")
        if any(x.startswith("/") or ".." in x.split("/") or "\\" in x for x in names):
            errors.append("Unsafe ZIP path")
        if (bad := archive.testzip()) is not None:
            errors.append(f"ZIP CRC failure: {bad}")
        if "pack.mcmeta" not in names:
            errors.append("Missing pack.mcmeta")
        else:
            manifest = json.loads(archive.read("pack.mcmeta"))
            pack = manifest.get("pack", {})
            try:
                lower, upper = tuple(pack["min_format"]), tuple(pack["max_format"])
            except (KeyError, TypeError):
                lower, upper = (0, 0), (0, 0)
                errors.append("pack.mcmeta lacks min_format/max_format")
            if not (lower <= MC_26_3_PACK_FORMAT <= upper):
                errors.append(f"MC 26.3 format 97.1 outside declared {lower}..{upper}")
        if "CREDITS.md" not in names:
            errors.append("Missing CREDITS.md attribution file")

        json_docs = {}
        for path in sorted(x for x in names if x.endswith(".json")):
            try:
                json_docs[path] = json.loads(archive.read(path))
            except (UnicodeError, ValueError) as exc:
                errors.append(f"Bad JSON {path}: {exc}")
        stats["json_documents"] = len(json_docs)

        ids, model_numbers, expected_defs = set(), set(), set()
        for row in rows:
            native = row["slimeworks_id"].strip()
            if not KEY.fullmatch(native) or not native.startswith("slimeworks:"):
                errors.append(f"Invalid Slimeworks native ID: {native!r}")
                continue
            if native in ids:
                errors.append(f"Duplicate native ID: {native}")
            ids.add(native)
            expected = asset_path(native, "items", ".json")
            expected_defs.add(expected)
            if row["item_definition"].strip() != expected:
                errors.append(f"{native}: wrong item_definition path")
            if expected not in names:
                errors.append(f"{native}: missing item definition {expected}")
            elif expected in json_docs:
                listed_models = {v.strip() for v in row["model_resources"].split(";") if v.strip()}
                actual_models = {v for v in nested_models(json_docs[expected]) if isinstance(v, str)}
                if listed_models and listed_models != actual_models:
                    errors.append(f"{native}: CSV model_resources differs from item definition models")
            base = row["base_material"].strip()
            if base and not KEY.fullmatch(base):
                errors.append(f"{native}: invalid vanilla base material")
            model_number = row["custom_model_data"].strip()
            if model_number:
                if not model_number.isdecimal():
                    errors.append(f"{native}: invalid custom-model number")
                if model_number in model_numbers:
                    errors.append(f"{native}: duplicate custom-model number")
                model_numbers.add(model_number)

        actual_defs = {p for p in names if p.startswith("assets/slimeworks/items/")
                       and p.endswith(".json")}
        extras = actual_defs - expected_defs
        if rainbow_shapes:
            # Render-only packet model IDs are not native inventory items.
            # Allow only the exact generated render set and verify every model
            # and item definition against the authoritative geometry generator.
            from generate_rainbow_shape_models import build_assets, ROOT, PREFIX
            generated = build_assets()
            render_defs = {path for path in generated
                           if path.startswith(f"{ROOT}/items/{PREFIX}/")}
            if len(render_defs) != 688 or extras != render_defs:
                errors.append("Unexpected or missing rainbow shape render-only definitions")
            for path, definition in generated.items():
                if json_docs.get(path) != definition:
                    errors.append(f"Rainbow shape asset missing or changed: {path}")
            native_defs = {path for path in generated if path.startswith(f"{ROOT}/items/")}
            native_defs -= render_defs
            if len(native_defs) != 8 or not native_defs <= expected_defs:
                errors.append("Missing native rainbow shape inventory mappings")
        elif extras:
            errors.append(f"{len(extras)} unlisted Slimeworks item definitions")
        stats["item_definitions"] = len(actual_defs)

        for path, doc in json_docs.items():
            if "/items/" in path:
                for key in nested_models(doc):
                    if not isinstance(key, str):
                        errors.append(f"{path}: invalid model reference")
                        continue
                    stats["model_references"] += 1
                    if key.startswith("slimeworks:"):
                        dest = asset_path(key, "models", ".json")
                        if dest not in names:
                            errors.append(f"{path}: missing model {dest}")
            if path.startswith("assets/slimeworks/models/"):
                stats["model_files"] += 1
                parent = doc.get("parent") if isinstance(doc, dict) else None
                if isinstance(parent, str) and parent.startswith("slimeworks:"):
                    dest = asset_path(parent, "models", ".json")
                    if dest not in names:
                        errors.append(f"{path}: missing parent {dest}")
                textures = doc.get("textures", {}) if isinstance(doc, dict) else {}
                if isinstance(textures, dict):
                    for key in textures.values():
                        if isinstance(key, str) and key.startswith("slimeworks:"):
                            dest = asset_path(key, "textures", ".png")
                            stats["textures_checked"] += 1
                            if dest not in names:
                                errors.append(f"{path}: missing texture {dest}")
    return stats, errors


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mapping_csv", type=Path)
    parser.add_argument("resource_pack_zip", type=Path)
    parser.add_argument("--rainbow-shapes", action="store_true",
                        help="Require the exact generated shape models and render-only definitions")
    args = parser.parse_args(argv)
    try:
        stats, errors = verify(args.mapping_csv, args.resource_pack_zip, rainbow_shapes=args.rainbow_shapes)
    except (OSError, ValueError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2
    for name, count in stats.items():
        print(f"{name}: {count}")
    if errors:
        for error in errors[:40]:
            print(f"FAIL: {error}", file=sys.stderr)
        print(f"ERRORS: {len(errors)}", file=sys.stderr)
        return 1
    print("PASS: static pack references (NOT client rendering or artwork permission)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
