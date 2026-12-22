# Testing Slimeworks alongside Slimefun Legacy

**AlbionMC hold, December 21, 2026.** A completed output withdrawal can still duplicate or lose items if only one side of the transfer persists. See the [two-client results](#two-client-save-order-and-load-tests). Do not grant access on a production server.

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
4. In Survival, sneak and right-click the coal block with an empty main hand. Repeat to stop. Each endpoint costs 10 SW-EU per batch. All units must be funded together. Opening the dispenser pauses processing. Missing inputs or blocked output leave the batch unpaid. Collect output from the same dispenser only after the capacitor is empty. Outputs that match another recipe can be processed again on later cycles, so supply only the energy you intend to spend.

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

Set `capacitors: true` in the world config. Put **one** native capacitor in the bottom-right slot of the generator dispenser. Leave only plain coal in the other slots and arm a connected furnace network to charge. Each cycle consumes one coal for 10 SW-EU until full. Load only the coal you intend to spend. Leave space for ingredients and output. To discharge, use a single viewer to add ingredients to empty slots. Stored energy is spent first, then coal covers the balance. A full capacitor never consumes extra coal for charging. A compressor can treat coal as an ingredient, so use a furnace for dedicated charging.

Small, Medium, Big, Large, Carbonado-Edged and Energized capacitors hold 40, 80, 160, 320, 640 and 1,280 SW-EU respectively in this preview. The lore shows the stored charge. **Leave charged capacitors installed.** Process enough inputs to spend the remaining charge. When empty, the capacitor returns to its original identity. Stop the generator before removing it. Do not place it as a head. Fuel, capacitor state, ingredients and results share a single dispenser update. The network never writes another chunk's inventory.

While a charged or malformed capacitor remains inside, players cannot withdraw any stack from that dispenser. A sole viewer can still deposit ingredients. With multiple viewers the top inventory is read-only. Only the player who armed a running generator can stop it with the toggle. Do not overfill a charged dispenser. If production blocks and there is no room to supply the remaining inputs, stop and preserve the test data for review.

A disconnected cable does not make transfers safe. In the configured world, the dispenser guard stays on after restart, disarming or switching off stations, including read-only coexistence mode. It refuses charged head swaps, drags, hopper move events, dispensing and player breaks of dispensers holding charge. A malformed charge marker also blocks movement. Paper hopper searches exclude the entire ordinary dispenser while it holds a charged or marked head, even when move events are disabled. This also stops hoppers from inserting ingredients or extracting unrelated products. A hopper holding such a head cannot feed an ordinary dispenser in this world. Block and entity explosions skip dispensers holding charge. In this preview world an oversized damage list (over 4,096 blocks or 64 dispenser entries), a foreign world target or an unloaded target cancels the entire block damage event, even if no charged item has been found. Keep hoppers and redstone away from the workshop. If charge cannot be spent, leave the dispenser intact for review. Never clear the marker or grant a replacement to resolve an ambiguous save.

The generator runs only while its tester is online, eligible and within 32 blocks. Re-arm after a disconnect, world change, network change, chunk unload or restart. No elapsed cycles are replayed.

A maximum of 32 generators share one queue. Each network waits at least 20 ticks. The queue processes at most one network per tick and pauses when Paper reports an average tick time of 45 ms or higher. No chunk tickets or missed-tick catch-up are used. Dispensing is blocked while the generator is armed and while the dispenser contains a charge marker.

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

## Two-client save-order and load tests

December 21, 2026. **This preview is blocked for AlbionMC.** A player and a dispenser belong to different saves. After a legitimate withdrawal, a crash can leave either two owners or no owner of the same output. Do not try to fix this by clearing inventories, issuing automatic refunds or running repeated full-server saves.

The [two-client fixture](../scripts/coexistence/README.md#two-client-load-and-transfer-test) used two headless protocol 777 clients on a disposable Paper 26.3 build 273 server, Java 25, Multiverse-Core 5.9.0 and Multiverse-Inventories 5.3.7. This local build used Rebar 0.47.0-26.3 with preloaded dependencies and its coroutine dependency resolved to the JVM artifact. Legacy 4.1.86 had the two world-exclusion classes from `431de6f` overlaid for the test. These are test binaries. The world was flat, view and simulation distances were three, hopper move events were disabled, and the JVM used three reported processors and a 1,500 MiB heap. The disposable Slimeworks JAR had SHA-256 `c035551923b701edd6226e23f1ce1e3946d64cb3c3acedd4d310e1ce019fb48d`.

### Inventory evidence

On `6415de5` two testers opened the same generator after disarming it. One tried to move the charged capacitor and the other withdrew two glass. Saving only the players restored two glass to the peer and two to the dispenser. Saving only the world restored zero glass to both. The new guard blocks withdrawals while charge remains, including ordinary products. The controller verified both denied clicks, both profiles, the unchanged capacitor with 30 SW-EU and the same six sand and two glass through player-only, world-only and full saves. It also rejected a second tester's attempt to toggle the first tester's active generator.

The positive transfer control used the remaining 30 SW-EU to convert the last six sand. The peer pressed hotbar key 8 and took the entire eight-glass output. The server saved the pre-transfer checkpoint before permitting that click. The table shows the results after forcibly terminating the process following each selected post-transfer save. The independent-save checks started from copies of the loaded test checkpoint and ran the withdrawal and verification phases separately.

| Persisted after withdrawal | Peer glass | Dispenser glass | Total expected | Result |
| --- | ---: | ---: | ---: | --- |
| Player and world | 8 | 0 | 8 | Conserved |
| Player only | 8 | 8 | 8 | Duplicated |
| World only | 0 | 0 | 8 | Lost |

The new guard contains the charged-stock failure only. It provides no durable transaction across independent saves. The next gate is an ownership record that can distinguish the last persisted states on both sides, prevent access to an ambiguous transfer and reconcile once without speculative writes. Test deposits as well as withdrawals. Keep the independent-save assertions enabled.

### Tick measurements

Each run used 512 block hoppers under empty dispensers and the same two connected players. The fixture measured 480 idle-network ticks and 960 active ticks per run with Paper tick-end events. It armed networks through the internal toggle using the two actual players. The furnace inventory checks and number-key transfers used server-backed inventories. Each network occupied 24 blocks across a chunk boundary, with 19 cable blocks, one generator and four endpoints.

| Run | Networks | TPS | Median ms | p95 ms | p99 ms | Max ms | Ticks over 50 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | Idle | 20.00 | 2.22 | 6.43 | 63.40 | 164.82 | 6 of 480 |
| 1 | 32 active | 20.01 | 2.60 | 7.84 | 63.20 | 139.25 | 14 of 960 |
| 2 | Idle | 19.12 | 2.56 | 36.75 | 277.83 | 661.29 | 22 of 480 |
| 2 | 32 active | 19.87 | 2.49 | 7.97 | 98.55 | 451.31 | 19 of 960 |

Each active window counted 491,520 hopper searches and 941 network batches. Each network ran 29 or 30 times. The totals were 3,764 coal and 7,528 sand for 7,528 glass. The routing proposal runs at activation. Each cycle still compares the loaded topology with that same immutable layout and checks live fuel, charge and inventory before committing.

These are short stress samples. The second idle window overlapped another local test process. Tick spikes occurred with and without active networks. No production TPS guarantee follows from these samples. Repeat on dedicated staging hardware with a longer soak, typical plugins, claims, real storage traffic and more players before qualifying a staff trial.

### Ordinary stock handoff

December 21, 2026. **AlbionMC testing remains blocked.** The [ordinary stock regression](../scripts/coexistence/README.md#isolated-ordinary-stock-regression) reproduced the two independent-save failures with real number-key packets. The new [ownership check](SLIMEWORKS-ELECTRICITY.md#independent-save-ownership-in-the-coexistence-lab) resolved confirmed transfers in an isolated lab. The live preview still lacks this custody mechanism.

The initial ordinary stock matrix used Java 25, Paper 26.3 build 273 and two simultaneous protocol 777 loopback clients. Each of the twelve runs began with a fresh flat world and fresh players. Six completed swaps used three boots each. Six interrupted swaps used two boots each. Together these exercised 30 boots and 18 forced JVM stops.

The table counts physical glass in the peer hotbar and dispenser. The independent controller commitment, the two ownership stamps and the exact stack bytes determined the decision. The requested save mode was an assertion only. The peer's inventory was never rewritten during recovery. The second player could not open the reserved dispenser and the peer could not open the ender chest while awaiting review.

| Completed swap | Saved | Raw peer / dispenser | After second restart | Dispenser action on first restart |
| --- | --- | --- | --- | --- |
| Withdraw | Player | 8 / 8 | 8 / 0 | Remove stale copy |
| Withdraw | World | 0 / 0 | 0 / 8 | Restore escrow to original slot |
| Withdraw | Both | 8 / 0 | 8 / 0 | None |
| Deposit | Player | 0 / 0 | 0 / 8 | Place escrow in destination |
| Deposit | World | 8 / 8 | 8 / 0 | Remove stale copy |
| Deposit | Both | 0 / 8 | 0 / 8 | None |

All six completed swaps retained exactly eight glass after another world save, ten ticks and a forced stop. No second correction was required. World-only persistence kept the player's original ownership. It did not complete the requested move.

The six interruption controls stopped after the vanilla exchange but before the fixture wrote either confirmation. Both viewers were denied access to the dispenser on restart and the conflicting images stayed untouched. This included both coordinated saves with an apparently correct count. Duplicate or missing stock in these controls remains **unresolved**. Quarantine protects evidence and cannot count as a successful transfer.

The reduced tests used the repository source directly. The full two-client harness compiled, including the new depleted-capacitor and deposit options. This workspace lacked a prepared isolated Multiverse and Legacy seed, so the candidate still needs the full runs with both inventory groups, real generator output, empty capacitors and charged-stock denials. That first fixture assumed a single controlled transfer and a surviving controller. Live custody before login, hostile or external inventory edits, claim plugins, independent power loss and sustained representative MSPT/TPS remain open.

### Server receipt restart tests

December 21, 2026. The [single-use server receipt](SLIMEWORKS-ELECTRICITY.md#single-use-server-receipt) replaces the controller-provided operation and commitment. The controller now checks the stopped server's receipt files without supplying them to the next JVM. The test still reserves just one named peer, one dispenser and one whole-stack exchange in a fresh world.

We ran [the ordinary stock commands](../scripts/coexistence/README.md#isolated-ordinary-stock-regression) with two simultaneous protocol 777 clients, Temurin 25.0.5.1 and Paper 26.3 build 273. Each direction used `--duo --stock-only` with `--save player`, `--save world` and `--save both`. The 16 runs used 42 boots and 26 forced JVM stops.

| Stop point | Trials | Evidence after restart |
| --- | ---: | --- |
| Confirmed withdrawal or deposit, then a second stop after saving the dispenser | 6 | All six raw and final pairs matched the table above. The first review claimed the decision. The next found the same decision and eight glass total without another correction. |
| After vanilla moved the items, before confirmation stamps | 6 | Both viewers were denied dispenser access. The intent remained unchanged and no claim appeared, even for joint saves. |
| After claiming the correction, before changing the dispenser | 4 | Both independent saves in both directions remained quarantined. The saved files matched and neither conflicting image changed. |

A stop after claiming a withdrawal left 8 / 8 with only the player saved and 0 / 0 with only the world saved. Deposits showed the inverse. These four cases establish refusal to replay a claim. **They do not resolve the missing or duplicate stock.** No player profile was restored by the adapter. The world and player saves in these trials inject faults only.

The full seven-boot harness now checks the dispenser after a further world-only save and abrupt stop before the profile round trip. It compiled but did not run here because the isolated Multiverse and Legacy seed was unavailable. The ordinary stock result does not qualify generator output, real depleted capacitors, profile transitions, claim protection, sustained load or live custody. Keep AlbionMC testing on hold.

### Custody before receipt review

December 21, 2026. We repeated the [two-client stock tests](../scripts/coexistence/README.md#isolated-ordinary-stock-regression) with the [dispenser guard](SLIMEWORKS-ELECTRICITY.md#dispenser-custody-during-transfer-recovery) and added a stop after the correction but before a world save. Java 25.0.5.1 and Paper 26.3 build 273 ran two protocol 777 clients in each fresh loopback copy. The 20 trials required 54 boots and 34 forced JVM stops.

| Last action before the tested stop | Save modes in each direction | Runs | Result |
| --- | --- | ---: | --- |
| Confirmed swap, correction if needed, then world save | Player, world, both | 6 | Eight glass total on the final boot, no second correction |
| Swap without confirmation stamps | Player, world, both | 6 | Quarantined without a claim |
| Claim before correction | Player, world | 4 | Split unchanged, no second claim |
| Correction visible in memory, world still unsaved | Player, world | 4 | Old split returned and was quarantined without replay |

On all 34 recovery boots, the second connected player's Paper API break attempt failed. All 17 occupied dispensers rejected ejection. A dropper above the site retained its dirt. The guard denied 816 hopper pull searches and 816 cross-chunk push searches before opening the journal. The test checked the actual contents at both ends. A separate unreserved dropper, dispenser and hopper transferred dirt on every boot. Its hopper produced one move event on each of the 14 reconciliation boots and zero on all 20 final boots with move notifications suppressed. The swaps used client packets. The fixture initiated the break and dispense attempts through the server API.

The last four trials show why an in-memory correction cannot release the peer. Player-only withdrawal returned 8 / 8 after the second stop, and world-only withdrawal returned 0 / 0. Deposits reversed those counts. Access stayed blocked and the conflicting counts remain unresolved. The fixture did not grant a replacement or edit the saved player inventory. None of the fourteen refusals qualifies as a successful transfer.

This trial used one known dispenser, a dedicated peer and no running machine. The reduced run does not exercise generator output, capacitors, live pre-login discovery, real claim plugins, explosions, Multiverse profiles or sustained load. The full harness compiled but the isolated Multiverse and Legacy seed was unavailable. Staff testing remains on hold.

### Confirming real clicks and rejecting late cancellations

December 21, 2026. The [two-client stock fixture](../scripts/coexistence/README.md#isolated-ordinary-stock-regression) now checks the exact Paper slot notification [during the click tick](SLIMEWORKS-ELECTRICITY.md#confirming-a-dispenser-swap-on-the-click-tick). We ran 26 trials on disposable Paper 26.3 build 273 with Java 25.0.5.1 and two connected protocol 777 clients. Each direction covered player-only, world-only and joint saves. Stops during correction used only the two independent save modes.

| Trial | Runs | Observed outcome |
| --- | ---: | --- |
| Ordinary number-key exchange | 6 | Eight glass total after the second restart. Player-only and joint saves completed the exchange. World-only saves retained the original ownership. |
| A later listener cancelled the click | 6 | No swap notification. Both restarts saw the original player and dispenser images. No correction occurred. |
| Suppress both confirmation stamps | 6 | The exchange occurred but the journal stayed unclaimed. Both viewers were denied access. |
| Stop after claiming or after writing without a world save | 8 | The previous split stayed quarantined without a second correction. |

For all 20 exchanges, Paper reported the exact hotbar change in the click tick. The lab checked both owners and initiated the requested save one tick later. Fourteen exchanges wrote confirmation stamps and six deliberately omitted them. The six cancelled clicks were separate negative controls. These cancellations were imposed by the test listener, not a claims plugin.

The 72 boots included 46 forced stops. The custody checks on the 46 recovery boots denied 1,104 hopper searches in each direction, 46 break attempts and 23 ejections. The independent control moved stock on every recovery boot. Only the six ordinary trials demonstrate successful reconciliation. Quarantine still leaves the conflicting counts unresolved. No transfer was inferred from the notification after restart.

The full harness compiled but lacked an isolated Multiverse and Legacy seed. These results cover ordinary stock in the lab. The candidate still needs actual generator output and capacitor tests, both profile directions, claims, repeated live transfers and sustained load evidence before staff testing.

### Full storage and competing writes

December 21, 2026. Ran the [full storage matrix](../scripts/coexistence/README.md#full-storage-and-competing-dispenser-writes) on disposable Paper 26.3 build 273 with Java 25.0.5.1 and two connected protocol 777 clients. The peer used a real number-key exchange with one empty receiving slot. All other storage slots in the dispenser and player inventory, the offhand and ender chest were full. The observer and peer remained connected until each forced stop.

The six ordinary trials below confirmed the slot change in the click tick. The selected save began one tick later. Each pair shows **player / dispenser** glass counts before review after the first abrupt stop and on a separate boot after the second stop. The restored player state selected the outcome. Only the dispenser was eligible for correction.

| Exchange | Saved after click | First restart | Decision | Second restart |
| --- | --- | --- | --- | --- |
| Withdraw | Player | 8 / 8 | Clear stale copy | 8 / 0 |
| Withdraw | World | 0 / 0 | Return escrow | 0 / 8 |
| Withdraw | Both | 8 / 0 | Already committed | 8 / 0 |
| Deposit | Player | 0 / 0 | Return escrow | 0 / 8 |
| Deposit | World | 8 / 8 | Clear stale copy | 8 / 0 |
| Deposit | Both | 0 / 8 | Already committed | 0 / 8 |

Four more trials repeated the independent cuts with a competing write after the durable decision. In both 8 / 8 cases, the fixture tagged the dispenser glass without changing its count. In both 0 / 0 cases, it filled the empty slot with tagged gravel. Each comparison refused the write. After saving the competing change and killing the JVM, both viewers remained blocked and the exact competing stack survived. The claims stayed unchanged. These **four conflicts remain unresolved** and require review. No stock was issued to the player.

Across these ten trials there were 30 boots and 20 abrupt stops. On the 20 recovery boots the reserved site denied 480 hopper searches in each direction, 20 break attempts and 20 ejections. The unrelated control moved stock each time, including all ten boots with hopper move events disabled. The harness checked the surrounding inventory contents on restart. It verified both journal records on the stopped copy.

Five separate regression trials checked earlier failure paths. With full surrounding storage a world-only withdrawal stopped after the correction but before saving it, and a world-only deposit stopped immediately after claiming. Both denied a second correction on restart. A player-only deposit interrupted before confirmation remained quarantined. A cancelled joint-save withdrawal kept the glass in the dispenser. With otherwise empty storage, a player-only deposit recovered the eight glass into the dispenser and passed another restart.

This covers ordinary stock in one reserved dispenser with an exclusive claim. The competing writes were controlled injections. They do not establish protection against arbitrary plugins or a power failure. The stock runs omit Rebar gameplay, full discharge, capacitor transfers, Multiverse profile transitions, real claims plugins and representative sustained load. The isolated full-stack seed was unavailable. Staff testing stays blocked.

### Item frame use before reconciliation

December 21, 2026. With the custody code from `876b37a8` and a new connected-client probe, a player-only withdrawal restored eight glass to the peer. Before the fixture read the transfer journal, the peer put one of those glass into an item frame. The other client successfully inserted its control stone. The test stopped at the failed custody assertion. A block interaction veto and a locked dispenser did not prevent the separate entity action.

After adding [player custody](SLIMEWORKS-ELECTRICITY.md#player-custody-during-a-split-save), the [stock matrix](../scripts/coexistence/README.md#item-frames-during-recovery) ran on disposable Paper 26.3 build 273 with Java 25.0.5.1 and two concurrent protocol 777 clients. On each recovery boot the clients selected hotbar slot 7 and interacted with separate real frames before journal review. The test checked the peer's serialized inventory before and after the attempt.

| Trial | Runs | Result after restart |
| --- | ---: | --- |
| Withdraw and deposit with all other storage full, saving player, world or both | 6 | The first and second restart counts matched the [full storage table](#full-storage-and-competing-writes). Each final pair owned eight glass total. |
| Competing tagged glass after the withdrawal claim | 1 | Quarantined with both copies isolated |
| Abrupt stop after clearing a stale deposit but before saving the chunk | 1 | Restored split quarantined without a second correction |
| Withdrawal without confirmation stamps | 1 | Unclaimed and quarantined |
| Late veto of a deposit | 1 | Peer kept all eight glass |

These ten trials used 29 boots and 19 forced stops. The guard denied all 19 peer interactions, including 13 with eight glass and six with an empty slot. Every peer frame stayed empty, every peer inventory matched its original bytes and every observer moved one stone into the control frame. The six ordinary trials and the veto restored ender chest access after validation on the final boot. The three quarantines remain unresolved. The hopper controls also passed with 456 denied searches in each direction.

This demonstrates item frame protection in the stock fixture. It does not exercise real claim plugins, arbitrary entity interactions, death, powered-machine output, capacitor transfers, cross-world profile isolation or sustained server load.

### Recovering the transfer slot from the receipt

December 21, 2026. Ran the [two-client route tests](../scripts/coexistence/README.md#recover-the-slot-without-a-startup-hint) on disposable Paper 26.3 build 273, Java 25.0.5.1 and two protocol 777 clients. Previously the runner supplied the direction and slot again after restart and the fixture used the requested save order to check the cut before recovery. The recovery JVM now rejects those properties. The controller checks the reported state and owner after shutdown. The server uses the original [receipt and physical images](SLIMEWORKS-ELECTRICITY.md#identifying-a-transfer-after-restart).

We ran six ordinary exchanges with the other storage slots full and glass in slot 1, then the same six with otherwise empty storage and glass in slot 8. Both sets produced these counts, shown as **peer / dispenser**.

| Saved after click | Withdrawal, first → second restart | Deposit, first → second restart |
| --- | --- | --- |
| Player only | 8 / 8 → 8 / 0 | 0 / 0 → 0 / 8 |
| World only | 0 / 0 → 0 / 8 | 8 / 8 → 8 / 0 |
| Both | 8 / 0 → 8 / 0 | 0 / 8 → 0 / 8 |

All 12 ordinary trials ended with exactly eight glass. In the two empty slot 8 splits the dispenser had no visible items anywhere on the first restart. Recovery returned escrow to slot 8 without changing the peer inventory. Five further trials used slot 8 with full surrounding storage. A cancelled deposit preserved the original owner. Missing confirmation, a competing write, a crash after claiming and a crash after correcting before the world save each left the transfer quarantined.

The 17 trials covered 50 boots and 33 forced stops. All 33 recovery boots identified the expected direction and slot, denied the peer's item frame interaction and let the observer place one stone. The guard denied 792 hopper searches in each direction. These results cover ordinary glass only. The reserved peer, hotbar and dispenser remain fixed in advance. Discovery of arbitrary sites, real capacitor transfers, machine operation, claims, cross-world profiles and sustained load remain unqualified.

### Death during independent saves and recovery

December 22, 2026. On [864e33b](https://github.com/wickidcow/Rebar_Slimeworks/commit/864e33b45758d112cfefba24ab3d76309f33dde6), a player-only withdrawal left the second player holding eight glass on the first restart. Before reading the receipt, the disposable test removed invulnerability and set that player's health to zero. Paper spawned an item entity containing all eight glass. The existing player drop guard missed it.

We repeated the [stock tests](../scripts/coexistence/README.md#death-during-a-split-save) with the [death guard](SLIMEWORKS-ELECTRICITY.md#death-drops-while-a-transfer-is-pending) on Paper 26.3 build 273 and Java 25.0.5.1. Two loopback protocol 777 clients connected on each boot. The peer exchanged eight glass using a number key with the other storage slots full. The observer tried to open the dispenser ten ticks after the first save. The fixture then triggered a Paper death for the peer, before the second save if requested. The controller killed its own JVM ten ticks later. It repeated the death challenge before receipt review on each restart.

The table shows **peer / dispenser** counts before review on the first restart, followed by the counts on a new boot after saving the dispenser world and killing the process again. The paired saves ran ten ticks apart in both orders.

| Saved after click | Withdrawal | Deposit |
| --- | --- | --- |
| Player only | 8 / 8 → 8 / 0 | 0 / 0 → 0 / 8 |
| World only | 0 / 0 → 0 / 8 | 8 / 8 → 8 / 0 |
| Player then world | 8 / 0 → 8 / 0 | 0 / 8 → 0 / 8 |
| World then player | 8 / 0 → 8 / 0 | 0 / 8 → 0 / 8 |

All eight allowed exchanges ended with eight glass. Recovery corrected only the dispenser in the four independent saves. Both paired orders already agreed on ownership. The controller verified the save sequence from the stopped exchange log and checked the decisions independently of the recovery process.

Five controls used ordinary glass in slot 8 with otherwise empty storage. A vetoed deposit kept the glass with the peer. A competing dispenser edit, a stop immediately after claiming, a stop after correction before saving the world and a missing confirmation all remained quarantined. Those four cases still require review.

Across the 13 trials, 38 boots and 25 abrupt stops, the guard cancelled all 38 pending death attempts with one health point remaining, no observed item spawn during the call and byte-identical player inventory contents. It left 25 observer attempts and nine post-release peer attempts uncancelled. The test listener then cancelled the control deaths to keep both clients connected. All 25 recovery boots passed the frame and hopper checks, including 600 denied hopper searches in each direction.

This is a server-triggered death in a disposable stock test. It leaves other death handlers, combat equipment effects, arbitrary profile writers and prolonged isolation untested. The fixed reservation must stay out of live gameplay. A prepared isolated Multiverse and Legacy seed was unavailable. The original full-discharge and capacitor trials, cross-world isolation, claim plugins and sustained load measurements remain open.
