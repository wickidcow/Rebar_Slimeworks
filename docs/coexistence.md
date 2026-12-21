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
```

Set the first line to `enabled: false` to pause all three stations or turn off just one using its own line. Keep all four keys. Restart fully after editing. The plugin reads this file once and preserves existing edits. Inventory isolation, registered item identities and placement protections remain active when stations are off. The separate Legacy world switch must stay off.

## Machines

In Survival, sneak and right-click the top block with an empty main hand. Use plain, unlocked and unnamed dispensers with no viewers. All inputs and outputs stay in the same dispenser. No external output chests or automatic cycles run.

| Station | Build | Test |
| --- | --- | --- |
| Enhanced Crafting Table | Crafting table above dispenser | Stone, bowl, stone on top. Three stone in the middle. Bottom row empty. Expect one Gold Pan. Also supports Carbon Chunk with eight Compressed Carbon around flint. |
| Compressor | Nether brick fence above upward-facing dispenser with pistons on opposite sides | Eight coal yield one Carbon. Four Carbon yield one Compressed Carbon. Also supports four charcoal to coal and eight coal blocks to nine Carbon. |
| Batch electric furnace | Blast furnace above dispenser | Put one coal and two sand or two cobblestone in the dispenser. One click allocates 10 SW-EU and spends 5 per smelt for two glass or two stone. Sand takes priority. |

The blast furnace identifies the station. Keep its own vanilla inventory empty. No charge survives the click. The two-node SW-EU calculation and single inventory commit do not exercise placed energy networks, wires, capacitors or automatic furnace recovery. Four Rebar item types register globally. The guide and other unrestricted gameplay listeners stay off.

## Verification and rollback

Check production-world Legacy crafting, protected areas, both directions of travel, inventory and ender chest separation, dropped items, death, creative transitions, disconnects during travel, concurrent users, abrupt stops and MSPT under load. Reject deployment if any path shares items. Multiverse-Inventories owns persistence. Slimeworks checks the planned profile change, the world-change event and live group membership. These cannot prove a successful asynchronous save. Keep group names, plugin versions and settings stable while players are online. After any profile failure, stop testing and reconcile both profiles before reopening access.

Remove all test items and return testers to their original worlds before disabling gameplay. Stop the server, restore the complete pre-test snapshot if needed and restart. Never hot reload or open a world containing unregistered items with a different build.

## Development check, December 20, 2026

Local test environment used Paper 26.3 build 273, Rebar 0.47.0-26.3, Multiverse-Core 5.9.0, Multiverse-Inventories 5.3.7 and the two changed Legacy classes overlaid on a disposable 4.1.85 JAR. This was a local compatibility check, not a release build. The test world was the disposable server's primary world. The other group included its Nether.

A simulated player exercised the real Multiverse world-change share handler and Slimeworks event methods with server-backed dispensers. The inventory, armor, offhand and ender chest round trip passed. The test checked a Gold Pan, Carbon, consecutive glass batches, duplicate same-tick input, full output, no fuel, stone, a clean restart and refusal after adding a second world to the group. A reused synthetic player name picked up an existing named profile despite changing the test UUID. Confirmed separate group files, then repeated with a unique name. Do not treat a new UUID alone as an empty test profile.

No connected player, full event ordering, concurrent traffic, world recreation, crash or load benchmark was exercised. The local harness is separate from the 619 Java unit tests.
