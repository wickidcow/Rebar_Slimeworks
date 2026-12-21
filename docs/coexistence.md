# Testing Slimeworks alongside Slimefun Legacy

Use a disposable copy of the server and a new world. Back up all worlds, player profiles and plugin databases together. Disconnect production services, shops, remote storage and economy sync. Keep non-testers out with Multiverse access permissions. Rebar and Slimefun addons still load server-wide.

## Setup

**Before upgrading**, return testers to their normal worlds on the previous build and take a coordinated backup. Have testers enter through Multiverse after the upgrade. A player already in the test world at upgrade time may have no arrival record and will be unable to leave through the normal check. Keep spawn and respawn destinations outside the test world. Keep Multiverse-Inventories 5.3.7 listener priorities at their defaults, with `performance.apply-playerdata-on-join` and `share-handling.enable-gamemode-share-handling` both false. Do not use a join plugin that redirects players across this boundary.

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
capacitors: true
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

Set the first line to `enabled: false` to pause every station. The original four keys are required. New keys default to true when omitted, so older files work without rewriting them. Set individual keys to false to disable stations. Automatic operation requires the generator switch and the relevant station switch. Restart fully after editing. Inventory isolation and item registration stay in place when the stations are off. Keep Legacy disabled in this world.

## Individual items

Edit `plugins/Slimeworks/worlds/slimeworks/items.yml` with the server stopped. Slimeworks generates the file from all registered Slimeworks items on first startup. For example, these settings keep Apple Juice available and block Golden Apple Juice.

```yaml
apple_juice: true
golden_apple_juice: false
```

Use the exact lower-case ID without the namespace. Missing items default to enabled, including new items on upgrades. Existing files are preserved. Add new IDs manually or rename the old file while stopped, restart to generate the current list, then restore your overrides while stopped before admitting testers. Unknown keys and non-boolean settings stop startup. Keep a backup of both files.

Disabled items remain registered and can be moved into storage. The checks cover station input and output, placement, interaction, consumption, dispensing, crafting, mining and direct attacks. Remove disabled items from machine inventories to resume processing. Random recipes pause if any possible output is disabled. This only affects the selected coexistence world. It does not remove existing items, strip equipped armor or control third-party plugins, commands or external storage.

## Automatic coal generator

1. Use an ordinary dispenser with a coal block directly on top. Keep it isolated from redstone, hoppers and third-party storage.
2. Run a horizontal line of **waxed copper blocks** from the coal block. End it with one of the blocks below at the same height. Branches can feed up to four units of the same type. Keep the entire network within 24 blocks total, including the single source, cables and machines. The wiring can cross chunk boundaries. All traversed chunks and checked neighbors must already be loaded. Keep endpoint inventories empty.
3. Load the generator dispenser with the ingredients and one coal per endpoint per batch. A furnace needs two sand or two cobblestone. For two furnaces and two batches, use four coal and eight sand. Expect eight glass. Sand takes priority when both recipes have enough input.
4. In Survival, sneak and right-click the coal block with an empty main hand. Repeat to stop. Each endpoint costs 10 SW-EU per batch. All units must be funded together. Opening the dispenser pauses processing. Missing inputs or blocked output leave the batch unpaid. Collect output from the same dispenser. Outputs that match another recipe can be processed again on later cycles, so supply only the energy you intend to spend.

| Endpoint | Powered machine | Inputs |
|---|---|---|
| Blast furnace | Electric furnace | Sand or cobblestone |
| Furnace | Smeltery | Dusts, alloys and gold refining |
| Piston | Compressor | Compressor ingredients, with extra coal for fuel if needed |
| Sticky piston | Pressure chamber | Carbon Chunk or Raw Carbonado |
| Anvil | Ore crusher | Ore crusher recipes |
| Grindstone | Grinder | Grind Stone recipes |
| Stonecutter | Table saw | Table Saw recipes |
| Empty cauldron | Ore washer | Sifted Ore, two sand or Pulverized Ore |
| Composter | Panning machine | Gravel or soul sand |
| Smoker | Juicer | Juice ingredients |

A random batch rolls once for all matching endpoints after checking space for every possible outcome. For example, two panning units consume two gravel and produce two of the same rolled result. Each machine uses its corresponding station switch and permission.

### Discharge before removing a capacitor

Set `capacitors: true` in the world config. Put **one** native capacitor in the bottom-right slot of the generator dispenser. Leave only plain coal in the other slots and arm a connected furnace network to charge. Each cycle consumes one coal for 10 SW-EU until full. To discharge, replace spare fuel with ingredients. Stored energy is spent first, then coal covers the balance. A full capacitor never consumes extra coal for charging. A compressor can treat coal as an ingredient, so use a furnace for dedicated charging.

Small, Medium, Big, Large, Carbonado-Edged and Energized capacitors hold 40, 80, 160, 320, 640 and 1,280 SW-EU respectively in this preview. The lore shows the stored charge. **Leave charged capacitors installed.** Remove spare coal and process enough inputs to spend the remaining charge. When empty, the capacitor returns to its original identity. Stop the generator before removing it. Do not place it as a head. Fuel, capacitor state, ingredients and results share a single dispenser update. The network never writes another chunk's inventory.

A disconnected cable does not make transfers safe. In the configured world, the dispenser guard stays on after restart, disarming or switching off stations, including read-only coexistence mode. It refuses charged head swaps, drags, hopper move events, dispensing and player breaks of dispensers holding charge. A malformed charge marker also blocks movement. Paper hopper searches exclude the entire ordinary dispenser while it holds a charged or marked head, even when move events are disabled. This also stops hoppers from inserting ingredients or extracting unrelated products. A hopper holding such a head cannot feed an ordinary dispenser in this world. Block and entity explosions skip dispensers holding charge. In this preview world an oversized damage list (over 4,096 blocks or 64 dispenser entries), a foreign world target or an unloaded target cancels the entire block damage event, even if no charged item has been found. Keep hoppers and redstone away from the workshop. If charge cannot be spent, leave the dispenser intact for review. Never clear the marker or grant a replacement to resolve an ambiguous save.

The generator runs only while its tester is online, eligible and within 32 blocks. Re-arm after a disconnect, world change, network change, chunk unload or restart. No elapsed cycles are replayed.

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

Cross-chunk tests used a simulated player and endpoints across the x=15/16 boundary. Representative recipes passed for all ten powered types, including solder, random panning and washing. Disabling Golden Apple Juice preserved the apple and fuel. A Small Capacitor charged to 40, spent 10, retained 30 through a clean restart and produced six glass from the remaining charge. Its empty identity matched the original. A simulated remote chunk unload stopped processing.

## Connected recovery check, December 20, 2026

The [reproducible test](../scripts/coexistence/README.md) uses one headless Java Edition protocol 777 client on loopback and the local stack described above. The client sends sneak, use-on-block and inventory click packets. A separate test plugin prepares the dispenser and markers, teleports the player through Bukkit and inspects the results. The controller terminates its disposable JVM without shutdown hooks after an unsaved powered cycle, after each of three denied transfers with different saves, immediately after exit and immediately after entry. The test plugin is outside the production JAR.

Before the login fix, an interrupted exit left Multiverse's last world ahead of the player save. On reconnect, the normal login correction wrote the test items over the control inventory. Both groups then contained the same marker items. This was reproduced only in disposable test data. Updating Slimeworks cannot reconstruct a previously overwritten profile.

A validated arrival now records the tester UUID, test world UUID and group on the player. It grants no gameplay session after reconnect. It allows exit when the original world and group still match. Real world changes clear the old record. During login only, the guard cancels a stale Multiverse switch across the test boundary when the saved player state matches the restored side. An actual world change ends the login check. No extra profile is restored by Slimeworks. This uses existing Bukkit events without a tick task, database query or disk flush. The forced save in the fixture is for fault injection only.

In the original four-boot test on `c5e5a2b`, both login corrections were intercepted. Both profiles retained distinct storage, helmet, offhand and ender chest markers. A changed group record blocked exit. The furnace network crossed the x=15/16 chunk boundary. Four coal charged a small capacitor to 40 SW-EU. The saved dispenser held four sand, four glass and 20 SW-EU. A further cycle ran before the kill. Restart restored the saved contents together, with no automatic replay. Unsaved progress can roll back. Machines still require a fresh verified entry and manual activation.

If the receipt is missing or the group changed, restrict test-world access and compare the player's saved world, both inventory groups and the coordinated backup offline. Do not edit the receipt, clear inventories, or grant replacement items based on the machine's last observed progress. Keep the original profiles for investigation.

The 631 Java tests run separately. This check does not cover actual power failure during a disk write, non-atomic saves when a player moves items between containers, concurrent players, other spawn plugins, all machine recipes or AlbionMC performance. A login check cannot prove every asynchronous profile write succeeded.

### Charged capacitor save-order check

December 20, 2026, Paper 26.3 build 273, Java 25, Rebar 0.47.0-26.3, Multiverse-Core 5.9.0 and Multiverse-Inventories 5.3.7. The [previous save-order trials](https://github.com/wickidcow/Rebar_Slimeworks/blob/85d6ced2faff2ad59a5569ad0ee8bf5eca9bb5e5/docs/CORE-RELEASE-GATES.md#coexistence-save-order-trials) found both duplication and loss. The new client assertion failed on `c5e5a2b` because Paper accepted the swap.

With the guard, four coal charged the capacitor to 40 SW-EU. Seven full stone stacks blocked output without consuming any of the eight sand or charge for 24 ticks. After clearing space the saved checkpoint contained six sand, two glass and 30 SW-EU. An unsaved cycle reached four glass and 20 SW-EU before termination. Restart restored the checkpoint. A separate hopper pulled an ordinary player head and left a head with a malformed charge marker in the dispenser.

The test plugin opened the dispenser and the connected client pressed a number key. Each attempt was cancelled before saving. Both the destination slot and cursor stayed empty. Each subsequent login showed six sand, two glass and the original 30 SW-EU on the tile, a total of 40 including the two smelts.

| Save before termination | Swap | Paper average tick time at save |
| --- | --- | ---: |
| Player alone | Blocked | 6.0 ms |
| World alone | Blocked | 16.4 ms |
| Player and world flush | Blocked | 16.6 ms |

These are three single-client samples including startup. They cannot establish a busy-server TPS bound. Movement by another plugin, suppressed hopper events, explosions, empty-capacitor transfers and existing split saves remain unqualified. The guard neither repairs earlier saves nor establishes durable portable ownership.

The seven boots and six process kills completed with both stale login corrections intercepted and distinct profile markers after the final round trip. The local Java 25 suite passed 631 tests. Python passed 23 tests and skipped two requiring optional pack inputs. These checks cover this preview branch separately from the Core integration CI.

### Charged dispenser explosion check

December 20, 2026. On [79ca32d](https://github.com/wickidcow/Rebar_Slimeworks/commit/79ca32db94dc1a4255361dac121ef3b34c1d547e), a block explosion destroyed the charged dispenser after the cable was removed and the client swap was denied. The player break guard never handled that damage path.

The updated [connected fixture](../scripts/coexistence/README.md) triggered two real Paper explosions with Bukkit on the same disposable stack. The headless client performed the generator and inventory clicks. A low-priority observer confirmed the charged dispenser appeared in each initial damage list. Both explosions destroyed the adjacent glass control across the chunk boundary and preserved the exact dispenser stacks. The block explosion preceded a world-only save and the entity explosion preceded a full flush. Both restarts recovered six sand, two glass and 30 SW-EU, accounting for all eight inputs and 40 SW-EU. Paper's average tick times at those saves were 17.4 and 16.8 ms. These readings include startup and do not measure the cost of a blast in isolation.

Separate synthetic events checked that 4,096 entries could be filtered, while 4,097 entries, 65 dispenser entries or an unloaded target cancelled the operation without partial filtering. Chunk (-1001, 0) stayed unloaded. The synthetic lists reused positions. Qualify dense real explosions, simultaneous chunk unloads, protection plugins and sustained server load separately.

All seven boots and six forced JVM stops completed, including the blocked output, hopper and both cross-world login checks. The Java 25 suite passed 631 tests. Python passed 23 with two optional pack-input tests skipped. The preview branch has no automatic push workflow.

### Hopper lookup and chunk reload

December 21, 2026. With Paper's `hopper.disable-move-event` enabled, the previous [8462e7c](https://github.com/wickidcow/Rebar_Slimeworks/commit/8462e7c0a4b7fb3df09133f3bae5e20276b5cfe1) fixture failed its hopper isolation check. The move listener alone could no longer keep a malformed charge marker in the dispenser.

The [connected fixture](../scripts/coexistence/README.md) used Java 25, Paper 26.3 build 273, Rebar 0.47.0-26.3, Multiverse-Core 5.9.0 and Multiverse-Inventories 5.3.7 on loopback. A block hopper below the charged dispenser tried to pull stock while another pushed stone from x=16 into x=15. In separate controls an ordinary head transferred and malformed markers stayed in place in both directions.

| Trial | Ordinary move callbacks | Denied pull searches | Denied push searches |
| --- | ---: | ---: | ---: |
| Player save, normal events, 40 ticks | 1 | 40 | 40 |
| World save, move events suppressed, 40 ticks | 0 | 40 | 40 |
| Same world trial, 40 ticks after return | No control repeated | 36 | 36 |

The fixture moved the connected player away and confirmed both chunks were absent after 300 ticks. On return, fresh inventory reads showed the exact dispenser contents, an empty lower hopper and only the original stone in the sending hopper. This exercises a normal unload before the world-only save. It does not simulate a crash during a chunk write.

Seven boots and six forced stops passed with one headless protocol 777 client. The blocked output preserved eight sand and 40 SW-EU. After a kill at four glass and 20 SW-EU, restart recovered the saved six sand, two glass and 30 SW-EU. All three swaps were denied. The block and entity explosion checks passed. Both stale login transfers were vetoed and the gold and diamond profiles remained distinct. Paper reported 6.2, 3.8 and 15.7 ms average tick time at the player-only, world-only and flush checkpoints. These samples include startup and different trial lengths. They cannot establish a sustained TPS bound or isolate listener cost.

The local Java 25 suite passed 631 tests. Python passed 23 with two optional pack tests skipped. The disposable test used loopback port 25988 instead of 25887 and a local test JAR with SHA-256 `682f0eec8eee3ad01dc0403a9ec3884dae1d7973a63049c40070c6f542df61b7`. No preview CI run or release qualification is implied. Qualify independent chunk saves, loot containers, minecarts, plugin replacements of search results, concurrent players, claims and dense hopper loads separately.
