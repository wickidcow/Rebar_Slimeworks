#!/usr/bin/env python3
"""Stage the exact owner-provided v0.0.2 pack, with hash verification.

The old, checked-in ZIP contains the same binary art. Reconstruct the new
owner ZIP from that pinned input until the binary source can be replaced.
No old compatibility overlay is silently included in the new output.
"""
import argparse
import hashlib
import json
import re
import shutil
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

PREVIOUS_SHA = '714fe751ee52284b31b2f3c40a8b80c70631a4fca713e353fa4487042b7ab918'
OWNER_SHA = '8c01bc299c50f69df6ca9ed814d7bbb180e25e41f6e6d2f97d725b7cbd5f892f'
README_OLD = '- Converted 125 broken core player-head branches to their actual item models. Unmapped player heads retain vanilla profile rendering.'
README_NEW = "- Converted 125 core player-head branches to their actual item models (124 flat icon routes and the intentionally 3D Necrotic Skull). Unmapped player heads retain vanilla profile rendering. The 26.1+ overlay now matches the base GUI sizing flag, consistent with the corrected Slimefun Legacy resource pack. All numeric and string identifiers are unchanged."


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def json_bytes(obj):
    return (json.dumps(obj, ensure_ascii=False, indent=2) + '\n').encode('utf-8')


def omit(name):
    return (name == 'SLIMEWORKS-ITEMSADDER-FIX.md' or
            name.startswith('assets/slimeworks/textures/trim_overlays/') or
            name.startswith('assets/slimeworks/models/item/compatibility/vanilla_trims/'))


def trim_reference(match):
    source = match.group(0)
    stem = source.rsplit('/', 1)[-1]
    stem, mineral = stem.removesuffix('_trim').rsplit('_', 1)
    if stem in {'elytra_cap', 'night_vision_goggles'}:
        piece = 'helmet'
    elif stem.endswith('_jetboots'):
        piece = 'boots'
    elif stem.endswith('_jetpack'):
        piece = 'chestplate'
    else:
        piece = stem.rsplit('_', 1)[-1]
    if piece not in {'boots', 'leggings', 'chestplate', 'helmet'}:
        raise ValueError(f'Unexpected trim source: {source}')
    return f'minecraft:trims/items/{piece}_trim_{mineral}'


def replacement(name, data):
    if name == 'README.md':
        text = data.decode('utf-8')
        if text.count(README_OLD) != 1:
            raise ValueError('Unexpected prior head-fix readme')
        return text.replace(README_OLD, README_NEW).encode()
    if name in ('assets/minecraft/atlases/blocks.json', 'assets/minecraft/atlases/items.json'):
        doc = json.loads(data)
        doc['sources'] = [item for item in doc['sources']
                          if not item.get('resource', '').startswith('slimeworks:trim_overlays/')]
        return json_bytes(doc)
    if name.startswith(('assets/minecraft/items/', 'assets/slimeworks/items/')) and name.endswith('.json'):
        return data.replace(b'slimeworks:item/compatibility/vanilla_trims/', b'minecraft:item/')
    if name.startswith('assets/slimeworks/models/item/') and name.endswith('.json') and b'slimeworks:trim_overlays/' in data:
        return re.sub(r'slimeworks:trim_overlays/[^"\n]+', trim_reference, data.decode()).encode()
    if name == 'slimeworks_26_1_plus/assets/minecraft/items/player_head.json':
        doc = json.loads(data)
        doc['oversized_in_gui'] = True
        return json_bytes(doc)
    if name == 'docs/validation-report.json':
        doc = json.loads(data)
        doc['scope'] = 'Historical pre-head-parity migration audit; see head_parity_followup for the updated runtime payload.'
        doc['head_parity_followup'] = {
            'passed': True,
            'scope': 'All player-head routing in base and 26.1+ overlay; current archive syntax and integrity; original migration audit retained above.',
            'stats': {'integer_boundary_checks': 750, 'matching_legacy_routes': 125,
                      'flat_item_models': 124, 'intentional_3d_skull_models': 1},
            'direct_item_definitions_checked': 125,
            'numeric_routes_per_version': 125,
            'string_routes_per_version': 125,
            'changed_runtime_files': ['slimeworks_26_1_plus/assets/minecraft/items/player_head.json'],
            'original_artwork_preserved': True,
            'runtime_payload_sha256': 'fb45b1737c864037396d563614124de139c8c7fc372f5135b8d33c675e6f5fb0',
            'runtime_payload_hash_method': 'SHA256 of concatenated sorted UTF-8 runtime entry name, NUL byte, and binary SHA256 of entry content, including assets/, slimeworks_26_1_plus/, pack.mcmeta and pack.png.',
            'limits': ['No Minecraft client or Rebar server executed.',
                       'Boundary checks use integer custom model data.',
                       'The intentionally 3D Necrotic Skull model is preserved.',
                       'The two shared atlas registrations remain unchanged; this is a head-only update.']
        }
        return json_bytes(doc)
    return data


def stage(source, target):
    source, target = Path(source), Path(target)
    if source.resolve() == target.resolve():
        raise ValueError('Source and output must differ')
    actual = digest(source)
    target.parent.mkdir(parents=True, exist_ok=True)
    temp = target.with_name(target.name + '.tmp')
    try:
        if actual == OWNER_SHA:
            shutil.copyfile(source, temp)
        elif actual == PREVIOUS_SHA:
            with ZipFile(source) as old, ZipFile(temp, 'w', compression=ZIP_DEFLATED, compresslevel=6) as out:
                names = sorted(x for x in old.namelist() if not omit(x) and x != 'pack.png') + ['pack.png']
                if len(names) != 2724:
                    raise ValueError(f'Unexpected v0.0.2 entry count: {len(names)}')
                for name in names:
                    timestamp = (2026,12,5,0,53,30) if name == 'pack.png' else (2026,12,5,0,0,0)
                    info = ZipInfo(name, timestamp)
                    info.create_system = 3
                    info.external_attr = 2175008768
                    out.writestr(info, replacement(name, old.read(name)), compress_type=ZIP_DEFLATED, compresslevel=6)
        else:
            raise ValueError(f'Unexpected resource-pack source SHA256: {actual}')
        if digest(temp) != OWNER_SHA:
            raise ValueError(f'Reconstructed ZIP does not match the owner upload: {digest(temp)}')
        with ZipFile(temp) as pack:
            if pack.testzip() is not None:
                raise ValueError('Corrupt staged ZIP')
        temp.replace(target)
        print(f'Staged exact owner SlimeworksRPv0.0.2.zip: {OWNER_SHA}')
    finally:
        temp.unlink(missing_ok=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('target', type=Path)
    args = parser.parse_args()
    stage(args.source, args.target)
