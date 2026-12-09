#!/usr/bin/env python3
"""Build a separate, non-release rainbow shape validation pack.

The source is either exact owner-approved v0.0.2 or its reviewed IE2 extension.
No existing runtime member is replaced. The only existing member changed is
the native mapping CSV. The selected standard pack remains unchanged.
"""
import argparse
import csv
import hashlib
import io
import json
import tempfile
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

from generate_rainbow_shape_models import ROOT, build_assets, SEASONS
from stage_resource_pack import OWNER_SHA
from stage_ie2_pack import EXPANSION_COUNTS
from verify_resource_pack import verify

MAPPING = "docs/Slimeworks-Item-ID-Mapping.csv"
REPORT = "docs/rainbow-shape-extension.json"
BASE_ROWS = 565
BASE_COUNTS = {OWNER_SHA: BASE_ROWS, **EXPANSION_COUNTS}
FIRST_MODEL_NUMBER = 2200566


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def json_bytes(value):
    return (json.dumps(value, sort_keys=True, separators=(",", ":")) + "\n").encode("utf-8")


def write_entry(archive, name, data):
    # Fixed ZIP metadata makes repeated validation builds reproducible
    # with the same Python/zlib version.
    info = ZipInfo(name, (2026, 12, 6, 0, 0, 0))
    info.create_system = 3
    info.external_attr = 0o100644 << 16
    archive.writestr(info, data, compress_type=ZIP_DEFLATED, compresslevel=6)


def extend_mapping(original, assets, base_rows=BASE_ROWS):
    reader = csv.DictReader(io.StringIO(original.decode("utf-8-sig"), newline=""))
    fields = reader.fieldnames
    rows = list(reader)
    expected_fields = {
        "source_id", "slimeworks_id", "custom_model_data", "base_material",
        "appearance", "equipment_asset", "item_definition", "model_resources",
        "legacy_materials",
    }
    if fields is None or set(fields) != expected_fields or len(rows) != base_rows:
        raise ValueError("Unexpected owner mapping schema or count")
    ids = {row["slimeworks_id"] for row in rows}
    source_ids = {row["source_id"] for row in rows}
    numbers = {row["custom_model_data"] for row in rows}
    new_rows = []
    for season in SEASONS:
        for kind in ("slab", "stairs"):
            name = f"rainbow_{kind}{season}"
            path = f"{ROOT}/items/{name}.json"
            row = {
                "source_id": name.upper(),
                "slimeworks_id": f"slimeworks:{name}",
                "custom_model_data": str(FIRST_MODEL_NUMBER + len(new_rows)),
                "base_material": f"minecraft:stone_{kind}",
                "appearance": "custom",
                "equipment_asset": "",
                "item_definition": path,
                "model_resources": assets[path]["model"]["model"],
                # New Slimeworks-exclusive IDs are not legacy conversion routes.
                "legacy_materials": "",
            }
            if (row["source_id"] in source_ids or row["slimeworks_id"] in ids or
                    row["custom_model_data"] in numbers):
                raise ValueError(f"Rainbow shape ID reservation conflicts: {name}")
            ids.add(row["slimeworks_id"])
            source_ids.add(row["source_id"])
            numbers.add(row["custom_model_data"])
            new_rows.append(row)
    # Preserve the original CSV bytes and append only the new rows.
    buf = io.StringIO(newline="")
    writer = csv.DictWriter(buf, fieldnames=fields, lineterminator="\n")
    writer.writerows(new_rows)
    return original + (b"" if original.endswith(b"\n") else b"\n") + buf.getvalue().encode("utf-8"), new_rows


def build(source, target):
    source, target = Path(source), Path(target)
    if source.resolve() == target.resolve() or target.exists():
        raise ValueError("Refusing to overwrite an existing pack")
    source_sha = digest(source)
    base_rows = BASE_COUNTS.get(source_sha)
    if base_rows is None:
        raise ValueError("Source is not an exact reviewed Slimeworks installation pack")
    assets = build_assets()
    if len(assets) != 1385:
        raise ValueError("Unexpected generated shape asset count")
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as directory:
        temporary = Path(directory) / "candidate.zip"
        mapping_path = Path(directory) / "mapping.csv"
        with ZipFile(source) as base:
            names = base.namelist()
            if len(names) != len(set(names)) or base.testzip() is not None:
                raise ValueError("Invalid source ZIP")
            if set(names) & (set(assets) | {REPORT}):
                raise ValueError("Shape asset would overwrite an existing entry")
            original = base.read(MAPPING)
            mapping_path.write_bytes(original)
            _, errors = verify(mapping_path, source)
            if errors:
                raise ValueError("Approved pack failed static audit: " + "; ".join(errors[:5]))
            updated, rows = extend_mapping(original, assets, base_rows)
            with ZipFile(temporary, "w") as out:
                for name in names:
                    write_entry(out, name, updated if name == MAPPING else base.read(name))
                for name, data in sorted(assets.items()):
                    write_entry(out, name, json_bytes(data))
                write_entry(out, REPORT, json_bytes({
                    "scope": "Development-only shape extension; existing migration audit is historical",
                    "owner_base_sha256": OWNER_SHA,
                    "base_native_mappings": base_rows,
                    **({"source_pack_sha256": source_sha} if source_sha != OWNER_SHA else {}),
                    "added_native_items": [row["slimeworks_id"] for row in rows],
                    "reserved_model_numbers": [row["custom_model_data"] for row in rows],
                    "model_number_note": "Reserved metadata only; native item_model selects these models",
                    "render_only_definitions": 688,
                    "added_models": 688,
                    "air_dispatch": "Standalone exact-match selector; empty fallback; not merged with other packs",
                    "client_rendering_verified": False,
                    "production_enabled": False,
                }))
            with ZipFile(temporary) as result:
                for name in names:
                    if name != MAPPING and result.read(name) != base.read(name):
                        raise ValueError(f"Existing entry changed: {name}")
        mapping_path.write_bytes(updated)
        stats, errors = verify(mapping_path, temporary, rainbow_shapes=True)
        if errors:
            raise ValueError("Shape extension failed static audit: " + "; ".join(errors[:5]))
        if stats["mapped_items"] != base_rows + 8 or stats["item_definitions"] != base_rows + 8 + 688:
            raise ValueError("Incorrect extended inventory/render definition counts")
        temporary.replace(target)
    if digest(source) != source_sha:
        raise ValueError("Selected source changed during extension")
    return stats


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("target", type=Path)
    args = parser.parse_args()
    print(json.dumps(build(args.source, args.target), sort_keys=True))
