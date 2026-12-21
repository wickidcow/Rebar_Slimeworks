# Testing Slimeworks alongside Slimefun Legacy

Use a disposable copy of the server and a new world. Back up all worlds, player profiles and plugin databases together. Disconnect production services, shops, remote storage and economy sync. Keep non-testers out with Multiverse access permissions. Rebar and Slimefun addons still load server-wide.

## Setup

1. Use Legacy with the [disabled-world multiblock fix](https://github.com/wickidcow/Slimefun-Legacy/commit/431de6ff18fc947c6e1cd3d4b99fae2be01a7de5). With the server stopped, set the first, unindented `enabled` in `plugins/Slimefun/world-settings/slimeworks.yml` to `false`. Keep all other settings. The file basename must match the actual world name exactly. Restart and copy the UUID from the line beginning `Slimefun world disabled: slimeworks`. A missing line means the exclusion still needs verification.
2. Use Paper 26.3, Rebar 0.47.0-26.3 and this branch. For gameplay, install Multiverse-Inventories alongside Multiverse-Core. Use `/mvinv group` to create a dedicated non-default group containing only `slimeworks`, with all shares. Verify that no other group includes it. Keep `share-handling.enable-bypass-permissions` false. Test with a fresh staff account. Never repurpose an existing world or group that contains player data.
3. Stop the server. In `plugins/Slimeworks/config.yml` add the following section, replacing the UUID. Gameplay defaults to on once coexistence is explicitly enabled for the named world and UUID. Older files with `gameplay: false` retain the read-only preview. Remove that line or change it to `true` to use the machines.

   ```yaml
   coexistence:
     enabled: true
     world: slimeworks
     world-uuid: '<full UUID from your own Legacy log>'
   ```

4. Restart fully. Expect the staging gameplay message and verify Legacy's exclusion again. Grant `slimeworks.coexistence.play` only to a tester in both the departure and test worlds. Enter from a different Multiverse world using a normal teleport with menus closed, crafting grid and cursor clear. Re-enter after reconnecting. Gameplay requires a fresh inventory group change. Do not use portals or vehicles.

## World settings

On first gameplay startup Slimeworks creates `plugins/Slimeworks/worlds/slimeworks/config.yml`. The directory uses the configured world name. Only the single world approved in the main config can run these stations. Creating other directories does not admit additional worlds.

```yaml
enabled: true
enhanced-crafting-table: true
compressor: true
electric-furnace: true
automatic-generators: true
ore-washer: true
ore-crusher: true
grind-stone: true
smeltery: true
pressure-chamber: true
juicer: true
armor-forge: true
magic-workbench: true
table-saw: true
panning-machine: true
ancient-altar: true
```

Set the first line to `enabled: false` to pause every station. The original four keys are required. New keys default to true when omitted, so older files work without rewriting them. Set individual keys to false to disable stations. Automatic operation requires both furnace and generator switches. Restart fully after editing. Inventory isolation and item registration stay in place when the stations are off. Keep Legacy disabled in this world.

## Automatic coal generator

1. Pick a clear area inside a single chunk. Use an ordinary dispenser with a coal block directly on top. Keep all redstone and third-party storage away from the test rig.
2. Run a horizontal line of **waxed copper blocks** from the coal block. End it with a blast furnace at the same height. Branches can feed up to four blast furnaces. Leave a one-block margin inside the chunk. Use at most 24 blocks in the network, including the source, cables and furnaces. Connect only one source per network. Keep each blast furnace's vanilla slots empty.
3. Load the dispenser with one coal and two sand or two cobblestone per furnace per batch. For two furnaces and two batches, use four coal and eight sand. Expect eight glass. Sand takes priority when both recipes have enough input.
4. In Survival, sneak and right-click the coal block with an empty main hand. Repeat to stop. Each furnace takes 10 SW-EU per batch and makes two items. All connected furnaces must be funded together. The dispenser receives the output. Opening its menu pauses work. Missing inputs or blocked output leave the batch unpaid.

The generator runs only while its tester is online, eligible and within 32 blocks. Re-arm it after a disconnect, world change, network change, chunk unload or restart. A transient in-memory schedule cannot resume or replay a batch. Energy is allocated within the single dispenser transaction. This implementation has no remote inventory writes, persistent charge, capacitors, cross-chunk routing or general power delivery to manual machines.

A maximum of 32 generators share one queue. Each network waits at least 20 ticks. The queue processes at most one network per tick and pauses when Paper reports an average tick time of 45 ms or higher. No chunk tickets or missed-tick catch-up are used. The redstone guard applies only while the generator is armed.

## Manual stations

Sneak and right-click the specified trigger in Survival. Use an empty hand unless the table specifies an item. Use plain, unlocked, unnamed dispensers with no open viewers. Build only one structure per trigger. Output chests, rainbow block recipes and the standalone guide stay off. Rebar item registration is server-wide. Gameplay checks use the configured world and a verified inventory group.

| Station | Build and trigger | Example |
| --- | --- | --- |
| Enhanced Crafting Table | Crafting table above dispenser | Stone, bowl, stone on top. Three stone in the middle. Bottom row empty. Expect one Gold Pan. |
| Compressor | Nether brick fence above upward-facing dispenser between opposite pistons | Eight coal make Carbon. |
| Ore Crusher | Same fence above upward-facing dispenser between iron bars | Coal ore makes two coal. |
| Grind Stone | Wooden fence above upward-facing dispenser | One amethyst block makes four shards. |
| Juicer | Glass above nether brick fence above upward-facing dispenser | One apple makes juice. |
| Smeltery | Nether brick fence above dispenser between nether bricks, fire underneath | Iron Dust makes an iron ingot. |
| Ore Washer | Wooden fence between a cauldron below and dispenser above | Two sand make Salt. |
| Pressure Chamber | Click a cauldron under glass and a downward-facing dispenser. Put pistons on opposite sides of the bottom two layers and smooth stone slabs beside the top. | Carbon Chunk makes Synthetic Diamond. |
| Armor Forge | Anvil above upward-facing dispenser | Cactus in a boots pattern makes Cactus Boots. |
| Magic Workbench | Crafting table between a bookshelf and dispenser, no dispenser below | Common Talisman recipe. |
| Table Saw | Stonecutter on an iron block between smooth stone slabs | Hold an oak log for eight planks. |
| Panning Machine | Wooden trapdoor above a cauldron | Hold gravel or soul sand. |
| Ancient Altar | Native altar with native pedestals at the four diagonals and two blocks away in each cardinal direction | Put one ingredient in each first slot and hold the catalyst. This operation spans multiple inventories. |
| Manual electric furnace | Blast furnace above dispenser | One coal plus two sand or cobblestone make two glass or stone. |

## Verification and rollback

Check production-world Legacy crafting, protected areas, both directions of travel, inventory and ender chest separation, dropped items, death, creative transitions, disconnects during travel, concurrent users, abrupt stops and MSPT under load. Reject deployment if any path shares items. Multiverse-Inventories owns persistence. Slimeworks checks the planned profile change, the world-change event and live group membership. These cannot prove a successful asynchronous save. Keep group names, plugin versions and settings stable while players are online. After any profile failure, stop testing and reconcile both profiles before reopening access.

Remove all test items and return testers to their original worlds before disabling gameplay. Stop the server, restore the complete pre-test snapshot if needed and restart. Never hot reload or open a world containing unregistered items with a different build.

## Development check, December 20, 2026

Local test environment used Paper 26.3 build 273, Rebar 0.47.0-26.3, Multiverse-Core 5.9.0, Multiverse-Inventories 5.3.7 and the two changed Legacy classes overlaid on a disposable 4.1.85 JAR. This compatibility check used a local build. The test world was the disposable server's primary world. The other group included its Nether.

A simulated player exercised the real Multiverse world-change share handler and Slimeworks event methods with server-backed dispensers. The inventory, armor, offhand and ender chest round trip passed. The test checked a Gold Pan, Carbon, consecutive glass batches, duplicate same-tick input, full output, no fuel, stone, a clean restart and refusal after adding a second world to the group. A reused synthetic player name picked up an existing named profile despite changing the test UUID. Confirmed separate group files, then repeated with a unique name. Do not treat a new UUID alone as an empty test profile.

Representative operations passed for all 14 manual stations. A two-furnace network processed repeated batches, stopped on a cable cut and preserved fuel and input when output was blocked. The harness armed 32 networks, checked rejection of a 33rd and simulated a redstone dispense. In 115 ticks the networks consumed 96 coal and 192 sand and produced 192 glass. Making the inventory group shared stopped further processing. After a clean restart, all 33 dispensers retained the expected counts at ticks 30 and 130.

The local harness runs separately from the 627 passing Java tests. Connected players, full event ordering, concurrent traffic, world recreation, abrupt crashes and AlbionMC performance still need verification.
