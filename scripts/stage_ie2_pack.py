#!/usr/bin/env python3
"""Stage the exact reviewed, owner-source IE2 artwork extension.

This validates the exact local IE2 extension before normal or Rainbow preview
staging. It does not enable InfinityExpansion2 gameplay or skip digest checks.
"""
from pathlib import Path
import argparse
import csv
import hashlib
import io
import json
import shutil
from zipfile import ZipFile

BASE_SHA = "8c01bc299c50f69df6ca9ed814d7bbb180e25e41f6e6d2f97d725b7cbd5f892f"
IE2_SHA = "1e24de8194bb3f4c06678e08fa1c415dbcb65c6b24f716910c3490beb5645be7"
ADDON_SHA = "beb721d5b8072c9bdf69a67ec1b33cdf26183ca437c2c4f6b23583bba0b317ec"
EXPANSION_COUNTS = {IE2_SHA: 690, ADDON_SHA: 2515}
ADDON_REPORT = "docs/legacy-addon-import-report.json"
MAPPING = "docs/Slimeworks-Item-ID-Mapping.csv"
REPORT = "docs/Slimeworks-IE2-Import.json"
ATLAS_FILES = ("assets/minecraft/atlases/blocks.json", "assets/minecraft/atlases/items.json")

def verify_hash(path, expected):
    if not path.is_file():
        raise ValueError("Required local resource pack missing: " + str(path))
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError("Unexpected resource pack SHA-256: " + str(path))

def stage(base, candidate, output):
    verify_hash(base, BASE_SHA)
    candidate_sha = hashlib.sha256(candidate.read_bytes()).hexdigest()
    if candidate_sha not in EXPANSION_COUNTS:
        raise ValueError("Unexpected reviewed expansion SHA-256: " + str(candidate))
    expected_count = EXPANSION_COUNTS[candidate_sha]
    if output.resolve() in (base.resolve(), candidate.resolve()):
        raise ValueError("Output must not overwrite the verified input")
    with ZipFile(base) as core, ZipFile(candidate) as expanded:
        old = set(core.namelist())
        new = set(expanded.namelist())
        if len(new) != len(expanded.namelist()) or expanded.testzip() is not None:
            raise ValueError("Invalid expanded ZIP")
        if not old.issubset(new):
            raise ValueError("Original core resources missing")
        for name in old - {MAPPING, *ATLAS_FILES}:
            if core.read(name) != expanded.read(name):
                raise ValueError("Original core resource changed: " + name)
        if not expanded.read(MAPPING).startswith(core.read(MAPPING)):
            raise ValueError("Original core mappings changed")
        for name in ATLAS_FILES:
            before = json.loads(core.read(name))["sources"]
            after = json.loads(expanded.read(name))["sources"]
            if after[:len(before)] != before:
                raise ValueError("Original atlas registrations changed")
        rows = list(csv.DictReader(io.StringIO(expanded.read(MAPPING).decode("utf-8-sig"))))
        ids = {row["slimeworks_id"] for row in rows}
        if len(rows) != expected_count or len(ids) != expected_count:
            raise ValueError("Unexpected expanded mapping count")
        for row in rows[565:690]:
            if not row["slimeworks_id"].startswith("slimeworks:ie_"):
                raise ValueError("Unexpected IE2 model namespace")
            if row["item_definition"] not in new:
                raise ValueError("Missing IE2 item definition")
        if candidate_sha == IE2_SHA and len(new - old) != 486:
            raise ValueError("Unexpected IE2 extension asset count")
        if candidate_sha == ADDON_SHA:
            addon = json.loads(expanded.read(ADDON_REPORT))
            if (len(new) != 11195 or addon["base_sha256"] != IE2_SHA or
                    addon["base_mappings"] != 690 or addon["added_mappings"] != 1825 or
                    addon["total_mappings"] != expected_count):
                raise ValueError("Unexpected legacy artwork expansion scope")
            for row in rows[690:]:
                if not row["slimeworks_id"].startswith("slimeworks:") or row["item_definition"] not in new:
                    raise ValueError("Missing or foreign expansion model")
        report = json.loads(expanded.read(REPORT))
        if report["gameplay_registered"] or report["mapped_ie2_ids"] != 125:
            raise ValueError("Unexpected IE2 asset scope")
    output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(candidate, output)
    verify_hash(output, candidate_sha)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("base", "candidate", "output"):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    stage(args.base, args.candidate, args.output)
    print("Staged verified Slimeworks artwork expansion")
