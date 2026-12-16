# Slimeworks native energy hardware — staged crafting

Eight **authentic Rebar-native Slimeworks items** now have Enhanced Crafting
Table recipes under **Energy and Electricity**. Their identifiers and
`minecraft:player_head` carriers match the owner-supplied Slimeworks
resource-pack mapping:

- `slimeworks:energy_regulator` (one)
- `slimeworks:energy_connector` (eight)
- `slimeworks:small_capacitor`
- `slimeworks:medium_capacitor`
- `slimeworks:big_capacitor`
- `slimeworks:large_capacitor`
- `slimeworks:carbonado_edged_capacitor`
- `slimeworks:energized_capacitor`

## Important safety boundary

**Craftable does not mean placeable or working.** Placement of authentic
hardware is cancelled so it cannot silently turn into an ordinary player head
and lose its native identity. These items hold no SW-EU and no installation
UUID. There is no power transfer, fuel consumption, startup migration,
network scheduler or Rebar electricity adapter. The deny-only guard must be
replaced with verified owner/permission/PDC placement and durable energy
receipts before power is enabled. Existing inventories are not modified.

Recipe fingerprints use native component identity, not ITEM_MODEL alone;
the normal server-owned Enhanced Crafting Table and Output Chest transaction
path handles blocked outputs, stack quantities, and no-duplicate repeat clicks.
The eight exact 3×3 grids and the complete capacitor upgrade chain are
checked inside the existing Paper/Rebar Core component native smoke fixture,
with no new CI workflow.

The recipe patterns follow observable classic Slimefun gameplay (not source
code) and use Silver/Damascus/Motor for the Regulator;
Carbon/Copper Wire/Redstone Block for eight Connectors; and the progressive
Duralumin → Billon → Steel → Reinforced Alloy → Carbonado capacitor tiers.
The Energized Capacitor adds two vanilla Nether Stars. Historic J capacity
values are not assumed to equal our independent SW-EU balance system.

References:
- https://slimefun.page/item/338-energy-regulator
- https://beyondhorizonsmc.com/wiki/items/energy_connector
- https://beyondhorizonsmc.com/wiki/items/small_capacitor
- https://beyondhorizonsmc.com/wiki/items/medium_capacitor
- https://beyondhorizonsmc.com/wiki/items/big_capacitor
- https://beyondhorizonsmc.com/wiki/items/large_capacitor
- https://beyondhorizonsmc.com/wiki/items/carbonado_edged_capacitor
- https://beyondhorizonsmc.com/wiki/items/energized_capacitor
