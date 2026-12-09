#!/usr/bin/env python3
"""Choose the exact reviewed installation pack, without downloading artwork.

A missing default candidate retains the approved core pack. An explicitly
requested missing candidate, or any invalid candidate, fails closed.
"""
import argparse
import hashlib
import os
import tempfile
from pathlib import Path
from zipfile import ZipFile

from stage_resource_pack import OWNER_SHA, stage as stage_core
from stage_ie2_pack import IE2_SHA, ADDON_SHA, EXPANSION_COUNTS, MAPPING, stage as stage_ie2
from verify_resource_pack import verify


def select_candidate(candidate, require_ie2=False):
    # Prefer the broader owner-provided artwork when it exists. Never replace
    # an explicitly requested path or hide an invalid/broken expanded input.
    if not require_ie2 and candidate.name == "SlimeworksResourcepack-IE2.zip":
        expanded = candidate.with_name("SlimeworksResourcepack-Addon-Expansion.zip")
        if os.path.lexists(expanded):
            return expanded
    return candidate


def expected_pack(candidate, require_ie2=False):
    candidate = select_candidate(candidate, require_ie2)
    # lexists also catches a broken symlink instead of treating it as absent.
    if os.path.lexists(candidate):
        digest = hashlib.sha256(candidate.read_bytes()).hexdigest() if candidate.is_file() else None
        if digest not in EXPANSION_COUNTS:
            raise ValueError("Invalid reviewed expansion input: " + str(candidate))
        return digest, EXPANSION_COUNTS[digest]
    if require_ie2:
        raise ValueError("Required reviewed IE2 ZIP missing: " + str(candidate))
    return OWNER_SHA, 565


def check(pack, candidate, require_ie2=False):
    expected, count = expected_pack(candidate, require_ie2)
    if hashlib.sha256(pack.read_bytes()).hexdigest() != expected:
        raise ValueError("Staged resource pack does not match selected input")
    with tempfile.TemporaryDirectory() as directory:
        mapping = Path(directory) / "mapping.csv"
        with ZipFile(pack) as archive:
            mapping.write_bytes(archive.read(MAPPING))
        stats, errors = verify(mapping, pack)
        if errors or stats["mapped_items"] != count or stats["item_definitions"] != count:
            raise ValueError("Selected pack failed mapping audit: " + "; ".join(errors[:5]))
    return count


def stage(source, candidate, output, require_ie2=False):
    candidate = select_candidate(candidate, require_ie2)
    if output.resolve() in (source.resolve(), candidate.resolve()):
        raise ValueError("Cannot overwrite source pack")
    output.parent.mkdir(parents=True, exist_ok=True)
    expected, _ = expected_pack(candidate, require_ie2)
    with tempfile.TemporaryDirectory(dir=output.parent) as directory:
        root = Path(directory)
        base = root / "base.zip"
        stage_core(source, base)
        if expected in EXPANSION_COUNTS:
            selected = root / "selected.zip"
            stage_ie2(base, candidate, selected)
        else:
            selected = base
        count = check(selected, candidate, require_ie2)
        selected.replace(output)
    return count


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--require-ie2", action="store_true")
    parser.add_argument("--check", action="store_true", help="Audit already-staged output")
    args = parser.parse_args()
    count = (check(args.output, args.candidate, args.require_ie2) if args.check else
             stage(args.source, args.candidate, args.output, args.require_ie2))
    print(f"PASS: selected installation pack ({count} mappings)")
    if count == 565:
        print("IE2 input absent; approved core-only pack retained.")
