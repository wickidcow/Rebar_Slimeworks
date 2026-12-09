# Authoritative Slimeworks resource pack mapping

## Current owner-approved output — December 6, 2026

**SlimeworksRPv0.0.2.zip** supersedes all prior output archives. SHA-256: `8c01bc299c50f69df6ca9ed814d7bbb180e25e41f6e6d2f97d725b7cbd5f892f`. All 2,724 entries pass ZIP CRC; all 2,100 JSON documents parse; the internal mapping has 565 rows. The previous checked-in binary is retained solely as the pinned reconstruction input until the exact new archive is committed directly. The staging script reproduces the owner ZIP byte-for-byte; both workflows check its hash and audit the full mapping. The head GUI sizing update is retained, but the earlier additional armor-trim compatibility assets are absent in the owner upload. No prototype rainbow shape assets are included. Actual client behavior remains unverified. The sections below describe historical inputs and do not authorize their use as the current build output.

Owner-provided sources for this milestone:
- Slimeworks-Item-ID-Mapping(1).csv (565 entries; source_id, slimeworks_id, custom_model_data, base_material, appearance, equipment_asset, item_definition, model_resources, legacy_materials).
- Original SlimeworksRPv0.0.1.zip (2,724 ZIP entries, initial credits and resource model definitions).
- **Current staged build pack:** `release-assets/SlimeworksResourcepack.zip` (3,836 entries; repaired trim textures and compatibility assets; contains the 565-row mapping CSV, credits and `pack.png`). SHA-256: `714fe751ee52284b31b2f3c40a8b80c70631a4fca713e353fa4487042b7ab918`.

Confirmed native identifiers used in the first Java implementation (copied as data from owner mapping, not from old implementation code):

| Item | Native ID | Vanilla base | Model |
| --- | --- | --- | --- |
| Enhanced Crafting Table (multiblock GUIDE/STATION identity, not standalone placed item) | slimeworks:enhanced_crafting_table | minecraft:crafting_table | slimeworks:enhanced_crafting_table |
| Gold Pan | slimeworks:gold_pan | minecraft:bowl | slimeworks:gold_pan |
| Sifted Ore | slimeworks:sifted_ore | minecraft:gunpowder | slimeworks:sifted_ore |

Use Paper's minecraft:item_model data component for item rendering. Rebar uses PDC keys for actual native item identity. A model alone is **not** an authenticated Slimeworks item.

The owner-provided repaired binary ZIP is now staged in `release-assets/` and includes the full CSV as `docs/Slimeworks-Item-ID-Mapping.csv`. The artifact has not been Minecraft-client tested. The pack identifies multiple third-party art creators; credit alone does not establish redistribution permission or GPL compatibility. Do not relicense third-party artwork as GPL-3.0 without verification.

The resource-pack ZIP's pack.mcmeta lists pack_format 75, min [75,0], max [97,1], with a 26.1+ overlay. Its embedded static validation report states no live Minecraft client test. This is not gameplay verification.
## 26.3 static pack audit (2026-12-04)

The first-run baseline used the original owner-uploaded files:

```sh
python3 scripts/verify_resource_pack.py "Slimeworks-Item-ID-Mapping(1).csv" SlimeworksRPv0.0.1.zip
```

Actual owner upload checked in the kickoff environment:

- **565** unique mapped IDs, **565** corresponding item definition files, **2,724** pack ZIP entries.
- All 2,100 JSON documents parse; all 1,363+ native item model references, 1,382 model JSONs and 1,925 model texture references resolve (the verifier includes conditional/trim and Minecraft override branches).
- No orphaned Slimeworks item definitions, missing Slimeworks models, missing texture references, duplicate custom-model numbers, or invalid ZIP CRC.
- Minecraft Java **26.3 resource-pack version is 97.1** (official Mojang release notes: https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3). The owner's `min_format: [75,0]` / `max_format: [97,1]` includes 26.3.
- The pack contains credits identifying several creators; **no redistribution license clearance** has been established for all imported artwork. Keep asset licensing separate from the project's source-code GPL.
- Offline integrity **does not validate actual rendered models, player HUD, server pack delivery, armor trim appearance, or client crashes**.

CI runs five synthetic-fixture tests for the validator; CI cannot validate the original full ZIP until the owner-provided binary and CSV are supplied to that environment intentionally.

## Checked-in repaired pack used by every build

The active branch stores the exact owner-provided repaired ZIP at `release-assets/SlimeworksResourcepack.zip`, separate from the plugin JAR. Gradle stages `build/libs/SlimeworksResourcepack.zip` without recompressing it; the CI and release workflows extract its embedded mapping CSV and run `scripts/verify_resource_pack.py` on the full staged binary. These are offline structural checks, not an ItemsAdder regeneration, Minecraft client visual check, or artwork license clearance.

## Corrected resource pack for 26.3 (owner confirmation)

The owner's corrected `SlimeworksRP-fixed.zip` (03:07 UTC on Dec 5, 2026) supersedes the initial 2,724-entry pack for future Slimeworks delivery. Use the versioned release-facing name `SlimeworksResourcepack.zip` for the fixed file. SHA256: `714fe751ee52284b31b2f3c40a8b80c70631a4fca713e353fa4487042b7ab918`.

- 3,836 ZIP entries; 2,364 valid JSON documents; ZIP CRC passes; pack.png preserved.
- 803 custom armor-trim models and references corrected; 847 trim PNGs added; 28 vanilla compatibility item declarations and 264 vanilla compatibility models added.
- This is the **owner-corrected resource pack**, confirmed working on the user's AlbionMC testing setup. It is different from the initial ZIP (SHA256 `cf7cca575a3159fb16d76a4be56824f9da7cfa39e65be54fcbfb4a7736addba1`). **Never attach the old ZIP** to future GitHub Releases.
- The public GitHub Release workflow requires an approved `release-assets/SlimeworksResourcepack.zip` alongside the direct `Slimeworks-<version>.jar`; the binary isn't staged in the public source repo and should not be distributed there until third-party licensing is cleared. The local release script accepts the corrected ZIP without committing it.
