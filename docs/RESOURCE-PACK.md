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
