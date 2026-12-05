# Authoritative Slimeworks resource pack mapping

Owner-provided sources for this milestone:
- Slimeworks-Item-ID-Mapping(1).csv (565 entries; source_id, slimeworks_id, custom_model_data, base_material, appearance, equipment_asset, item_definition, model_resources, legacy_materials).
- SlimeworksRPv0.0.1.zip (2,724 ZIP entries, includes credits and resource model definitions).

Confirmed native identifiers used in the first Java implementation (copied as data from owner mapping, not from old implementation code):

| Item | Native ID | Vanilla base | Model |
| --- | --- | --- | --- |
| Enhanced Crafting Table (multiblock GUIDE/STATION identity, not standalone placed item) | slimeworks:enhanced_crafting_table | minecraft:crafting_table | slimeworks:enhanced_crafting_table |
| Gold Pan | slimeworks:gold_pan | minecraft:bowl | slimeworks:gold_pan |
| Sifted Ore | slimeworks:sifted_ore | minecraft:gunpowder | slimeworks:sifted_ore |

Use Paper's minecraft:item_model data component for item rendering. Rebar uses PDC keys for actual native item identity. A model alone is **not** an authenticated Slimeworks item.

The full binary pack and CSV were uploaded in the kickoff conversation, not to this Git repository. They are not silently reconstructed and will not be declared present in a GitHub release until actually staged as files and attribution reviewed. The supplied pack identifies many third-party asset creators but listing credits alone does not prove redistribution permission or GPL compatibility. Do not relicense artwork as GPL-3.0 without verification.

The resource-pack ZIP's pack.mcmeta lists pack_format 75, min [75,0], max [97,1], with a 26.1+ overlay. Its embedded static validation report states no live Minecraft client test. This is not gameplay verification.
## 26.3 static pack audit (2026-12-04)

Run against the owner's original files when accessible (they are **not** bundled in the Git repository):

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
