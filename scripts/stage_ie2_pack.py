#!/usr/bin/env python3
"""Stage the exact reviewed, owner-source IE2 artwork extension.

This optional local distribution does not enable InfinityExpansion2 gameplay,
change the original standard build, or bypass the Rainbow preview digest gate.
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
    verify_hash(candidate, IE2_SHA)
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
        if len(rows) != 690 or len(ids) != 690:
            raise ValueError("Expected 565 original and 125 IE2 model mappings")
        for row in rows[565:]:
            if not row["slimeworks_id"].startswith("slimeworks:ie_"):
                raise ValueError("Unexpected IE2 model namespace")
            if row["item_definition"] not in new:
                raise ValueError("Missing IE2 item definition")
        if len(new - old) != 486:
            raise ValueError("Unexpected IE2 extension asset count")
        report = json.loads(expanded.read(REPORT))
        if report["gameplay_registered"] or report["mapped_ie2_ids"] != 125:
            raise ValueError("Unexpected IE2 asset scope")
    output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(candidate, output)
    verify_hash(output, IE2_SHA)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("base", "candidate", "output"):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    stage(args.base, args.candidate, args.output)
    print("Staged verified IE2 artwork extension (690 model mappings)")
