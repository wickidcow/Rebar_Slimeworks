# Connected recovery fixture

Run only in an isolated environment with no production data or connected external services. The controller starts seven Paper processes in sequence from one temporary copy. It kills its own child JVM six times and removes the copy after the run. The test plugin changes blocks, player data and inventories in that copy. It also triggers two strength-four explosions near the chunk boundary. Never install it on a server used by players.

## Prepare a disposable seed

Use Java 25, Python 3, Paper 26.3 build 273 as `paper.jar`, Rebar 0.47.0-26.3, Multiverse-Core 5.9.0, Multiverse-Inventories 5.3.7 and a Legacy build with world exclusion. Use a pre-initialized server with only these plugins and Slimeworks. Complete the [coexistence setup](../../docs/coexistence.md) with a flat primary world named `slimeworks`, an isolated group for that world and a separate default group containing `slimeworks_nether`. Use all inventory shares. Disable bypass, game mode sharing and apply-playerdata-on-join. Use the default listener priorities. Keep a clear area at least 12 blocks around x=15, y=108, z=8 in both worlds. The fixture also expects chunk (-1001, 0) to be unloaded. Leave Paper hopper move events enabled in `config/paper-world-defaults.yml` with the normal eight-tick transfer delay and no world overrides. Use view and simulation distances of 3, the default ten-second unload delay and no tickets keeping chunks (0, 0) or (1, 0) resident. Keep the test landing point at x=208, y=110, z=8 clear.

Use only loopback on an isolated machine. The test client speaks protocol 777 without authentication or compression. Set the disposable seed's server properties as follows.

```properties
server-ip=127.0.0.1
server-port=25887
white-list=true
network-compression-threshold=-1
online-mode=false
enforce-secure-profile=false
level-name=slimeworks
```

The sole whitelist entry is `SWLabPlayer` with offline UUID `1e47c8fa-bcf0-3ab7-be98-c7d99d00827b`. Start this player in `slimeworks_nether` with an empty hand, an empty eighth hotbar slot (index 7) and no diamonds or gold ingots in either profile. Prepare the profiles before enabling Slimeworks, then stop cleanly. The saved player location and MVI last world must agree. Keep this fixture separate from the normal server. Use a local seed with no symlinks or absolute world or plugin data paths.

## Run

Pass the seed directory, candidate Slimeworks JAR and Java compilation classpath, including the candidate classes, Rebar, Paper API and dependencies. Use absolute paths.

```sh
python3 -B scripts/coexistence/run.py "$SEED" "$CANDIDATE" "$CLASSPATH"
```

Bukkit prepares the menus, marker stacks and teleports. One headless protocol 777 client sends the generator interaction and number-key clicks. The runner checks these steps in order.

1. Charge to 40 SW-EU with four coal. A full dispenser must hold all eight sand and the same charge for 24 ticks. Remove the filler, save a partial batch, allow more work and kill the JVM.
2. On the next three boots check the saved material and energy balance, an empty player destination and a disarmed generator. Disconnect the cable. Open the dispenser and try one swap from slot 8 to hotbar index 7. Require cancellation, exact source contents and an empty destination and cursor before each crash. Save the player alone, the world alone, then both in successive trials. Look for three `SWAP BLOCKED` lines.

   The first two trials require `HOPPER PASS`. Ordinary heads must transfer and malformed charge markers must stay put in both directions. Check real pulls underneath the charged dispenser and pushes across the chunk boundary. Only on the world-save boot, the runner suppresses move events in the temporary copy. Confirm one control move event in the player-only trial and none in the world-only trial. Require `HOPPER RELOAD PASS` after the player moves away, both chunks unload and the player returns. The runner restores the temporary settings before the next boot.

   Before the world save and the full flush, the fixture triggers a Paper explosion at the dispenser. Require `BLAST PASS block` and `BLAST PASS entity`. Each check must observe the dispenser in the initial damage list, the adjacent glass block destroyed and the exact inventory still in place. `BLAST BOUNDS PASS` covers separate synthetic event lists, including an unloaded target.
3. Recheck the flushed checkpoint, reject a changed arrival receipt and stop abruptly after leaving the test world.
4. Verify the test profile and then the control profile. Kill Paper after a return trip from a saved control checkpoint.
5. Check both profiles and a round trip. Require `RECOVER PASS` and clean shutdown.

The runner requires a stale login veto during both travel recoveries. Repeat if it misses the timing window. The save-order tests check refusal before ownership changes. They cannot certify a successful portable handoff, arbitrary storage write timing, a power cut, concurrent users or server capacity.

## Two-client load and transfer test

For this separate mode, add `SWLabPeer` with offline UUID `ac53b321-a9f5-30cf-9f68-c560fbbfc429` after `SWLabPlayer` in the allowlist. Prepare both accounts in the control world as above. Keep both profiles free of glass. The flat lab needs open air at x=2–30, y=88–152, z=1–12. Use an otherwise empty area. The two-client fixture places blocks throughout that volume. The run reported in the coexistence notes used Paper's `hopper.disable-move-event: true` throughout this mode. The original one-client mode still requires the normal default of false.

```sh
python3 -B scripts/coexistence/run.py "$SEED" "$CANDIDATE" "$CLASSPATH" --duo --save both
python3 -B scripts/coexistence/run.py "$SEED" "$CANDIDATE" "$CLASSPATH" --duo --save both --world-first
python3 -B scripts/coexistence/run.py "$SEED" "$CANDIDATE" "$CLASSPATH" --duo --save player
python3 -B scripts/coexistence/run.py "$SEED" "$CANDIDATE" "$CLASSPATH" --duo --save world
```

Each command uses a fresh copy. Run one at a time and capture stdout. The joint runs request the two saves ten ticks apart, first in player then world order and then in reverse. The single saves omit the second call. Repeat each command with `--deposit` to move the stack in the opposite direction. Add `--capacitor` to either direction to test the depleted capacitor instead of the glass. Charged transfers must still be denied. A conservation assertion failure blocks rollout. Never use the fixture's forced saves or server kills on a real server.

1. Two clients join the control world and cross into the lab. Bukkit supplies per-player markers. The fixture uses the plugin's internal toggle with the connected players to arm 32 networks across x=15/16. Each has a generator, 19 cable blocks and four furnace endpoints. The second player tries to stop the first player's network. The fixture measures Paper tick durations for 480 ticks with 512 hoppers and idle networks, then 960 ticks with the same hoppers and active networks. It verifies fuel, input, output, scheduling fairness and the one-batch-per-tick ceiling, then flushes and terminates the process.
2. On three more boots both clients open a separate partially discharged generator. The first tries a number-key swap on the capacitor and the second tries the same on the glass. Require both denials, unchanged stock and distinct player markers. Save only players, only the world and then both, killing the child after each save. Recheck inventory on the following boot.
3. On the fifth boot the clients leave and return. The peer runs the remaining 30 SW-EU through the furnace. The fixture checkpoints eight glass in slot 1 and a depleted capacitor in slot 8. For a deposit, the fixture first puts the selected stack in the empty peer hotbar slot instead. The peer uses a real number-key packet. Require a successful swap with the selected stack in only one location. Before the menu opens, the server stores an independent intent in the fixture plugin directory. The controller never passes the operation UUID or digest back to the server. The selected save mode controls which owner is saved after this swap.
4. The sixth boot checks the server intent, both ownership stamps and both inventory images before claiming a decision. With player-only or joint persistence, require the new ownership. With world-only persistence, require the original ownership. Require exactly eight glass and the original empty capacitor. Save the world alone and kill the child again.
5. The seventh boot must find the same durable decision with inventory images already in agreement. Recheck the other machines and both profiles including armor, offhands and ender chests after another round trip.

## Isolated ordinary stock regression

This shorter path uses the same controller, two protocol clients, receipt comparison and dispenser adapter. Use a **different fresh seed** containing only Paper, its local dependencies, the lab server properties above with flat terrain, the two-client whitelist and the accepted lab EULA. No existing worlds, profiles or plugins. Use an empty plugins directory. Leave Paper's default hopper move events enabled in the seed. The classpath needs the Paper API and dependencies. The controller compiles the ownership, guard and journal classes directly from this checkout. The dash occupies the unused plugin argument.

```sh
for save in player world both; do
    python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save "$save"
    python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save "$save" --deposit
done
```

There are three boots and two abrupt stops per run. The first exercises an actual whole-stack move. The `HANDOFF slot` line must show matching click and change ticks. The fixture writes both after stamps only when Paper reports the exact hotbar change and both physical owners match. On the next scheduled callback it closes the menu, rechecks the images and starts the requested save. The 24-tick timeout only closes an unresponsive menu. The second boot checks the **raw split before reconciliation**, rejects a second viewer and verifies the resulting stock. It saves the world and stops abruptly again. Final verification requires the saved result without a second correction. The controller rejects an unexpected cut even when it happens to conserve the total.

On every recovery boot the test reserves the dispenser before reading the journal. A second connected player attempts a block break through Paper's player API. A dropper pushes from above, a hopper pushes from the next chunk and a hopper below tries to pull. The test invokes dispense on a nonempty source. In parallel a dropper must successfully send one dirt to an unrelated dispenser and its hopper must take it. Require `CUSTODY PASS` with nonzero denied searches in both directions and unchanged stock. The controller suppresses hopper move events only on the final verification boot of the temporary stock copy. The control hopper must still work and report zero move notifications on that boot.

Repeat the six commands with `--cancel-click` for the late cancellation control. A second listener cancels the client click after the initial checks, before vanilla swaps the items. Require `HANDOFF veto`, an unchanged checkpoint and `VETO PASS`. Both restarts must preserve the original owner without a correction. This control cannot be combined with interruption flags.

For a separate negative control add `--interrupt`. Suppress both confirmation stamps even though Paper reported the exchange. The next boot must print `QUARANTINE PASS`, refuse both opens and preserve the conflicting images without settlement. This is a two-boot test of refusal only. Never count a quarantine as a recovered transfer.

Exercise two separate failures after the server claims a correction. `--stop-after-claim` kills the child before changing the slot. `--stop-after-write` waits for the corrected in-memory count and denied player access, then kills the child before saving the world.

```sh
for save in player world; do
    for cut in --stop-after-claim --stop-after-write; do
        python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save "$save" "$cut"
        python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save "$save" "$cut" --deposit
    done
done
```

These three-boot controls must print `QUARANTINE PASS`. The previous claim prevents a second attempt even when both stamps describe a plausible split. The controller checks the stopped server's files after each cut. An interrupted swap must retain the original intent alone. A decided transfer must retain both matching records unchanged across the final restart.

The fixture uses forced checkpoints only for fault injection in the disposable copy. Journal I/O runs on a worker. Receipt comparison uses only in-memory data. This path does not load Slimeworks gameplay, Rebar, Legacy or Multiverse. It cannot qualify a machine, profile switch, charged capacitor or staff deployment.

### Full storage and competing dispenser writes

Use the same fresh stock seed. These tests need two whitelisted protocol clients. The fixture fills all 35 other player storage slots, the offhand, the ender chest and all eight other dispenser slots with stacks of 64. Only the receiving slot starts empty. Each restart checks the surrounding stacks, the transfer slots and the expected journal state.

```sh
for save in player world both; do
    for direction in withdraw deposit; do
        set -- "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --full --save "$save"
        if [ "$direction" = deposit ]; then set -- "$@" --deposit; fi
        python3 -B scripts/coexistence/run.py "$@"
        if [ "$save" != both ]; then
            python3 -B scripts/coexistence/run.py "$@" --interfere
        fi
    done
done
```

Require six ordinary `RECOVER PASS` results. Record the two counts on each restart. A successful correction must leave exactly eight glass with the owner selected by the restored player state. Check the [expected counts](../../docs/coexistence.md#full-storage-and-competing-writes).

The four `--interfere` controls deliberately change the dispenser after the worker commits its claim and before the server thread may act. For a stale copy the fixture adds an item tag without changing material or count. For an empty destination it inserts a tagged stack of gravel. Require `CONFLICT PASS metadata` or `CONFLICT PASS occupied` before the second abrupt stop, then `QUARANTINE PASS` with the competing stack intact. The test uses the stock seed only. Never use this injection on a real inventory or treat a refusal as restored stock.

### Item frames during recovery

The two-client stock test now checks player custody on every recovery boot before reading the journal. The fixture needs empty space at x=14–15, y=111, z=7–8 for two temporary walls and frames. Each client receives its own frame ID, selects hotbar slot 7 and sends one main-hand interaction. The observer starts with one stone in that slot. The peer uses its actual restored inventory.

Require `FRAME PASS` before each `CUSTODY PASS`. The peer must receive one cancellation, retain identical inventory bytes and leave the frame empty. The observer must put one stone in the other frame and have an empty inventory. A failed control invalidates the trial. The fixture removes the frames and their supports before the dispenser checks. On a verified settlement the peer must regain ender chest access.

Run the six ordinary `--full` commands above. To exercise the same probe with a competing writer, a second crash during correction, missing stamps and a late veto, run these separately on fresh temporary copies.

```sh
python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save player --interfere
python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save world --deposit --stop-after-write
python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save both --interrupt
python3 -B scripts/coexistence/run.py "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save player --deposit --cancel-click
```

The controller enables the client frame probe only on stock recovery boots. The full machine and profile harness does not inject frames into its worlds.

### Recover the slot without a startup hint

Only the exchange boot receives the requested save order, dispenser slot and direction. A recovery boot rejects those JVM properties. It checks the saved intent against the two eligible slot images at the reserved site. The controller checks the reported slot, direction, initial state and final owner after the child stops. Missing, duplicate or unexpected evidence fails the trial.

Exercise both slot indices with ordinary glass. The second set deliberately leaves every other slot empty. A world-only withdrawal or a player-only deposit then leaves no glass on either side on the first restart, so visible items cannot identify the slot.

```sh
for save in player world both; do
    for direction in withdraw deposit; do
        set -- "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --save "$save"
        if [ "$direction" = deposit ]; then set -- "$@" --deposit; fi
        python3 -B scripts/coexistence/run.py "$@" --stock-slot 1 --full
        python3 -B scripts/coexistence/run.py "$@" --stock-slot 8
    done
done
```

Expect `HANDOFF restored` on both restarts and one `RECOVER PASS` per ordinary trial. Compare the first and final counts with the [save-order table](../../docs/coexistence.md#full-storage-and-competing-writes). For negative controls, repeat the four item frame controls above with `--stock-slot 8 --full` and also test `--save player --deposit --stop-after-claim` with the same options.

Slot 8 here contains ordinary glass when occupied. The separate `--capacitor` mode still requires the full fixture and a real discharged capacitor. Do not use a stock result to qualify it.

### Death during a split save

The ordinary stock fixture now removes test invulnerability briefly and sets the connected peer's health to zero through Paper. Run only against the fresh disposable seed. The first challenge occurs ten ticks after the first save, before any second save. A second viewer must still be denied. Repeat the death challenge before the receipt is read on each recovery boot. Require one cancelled death, one health point, no item spawns during the call and byte-identical inventory contents. The guard must leave the observer and the released peer alone. A separate test listener cancels those control deaths after measuring them so the clients can finish the trial.

Run the following with full surrounding storage and the normal output slot. Each command makes its own copy.

```sh
for direction in withdraw deposit; do
    set -- "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --full
    if [ "$direction" = deposit ]; then set -- "$@" --deposit; fi
    for save in player world both; do
        python3 -B scripts/coexistence/run.py "$@" --save "$save"
    done
    python3 -B scripts/coexistence/run.py "$@" --save both --world-first
done
```

The controller checks the sequence of `HANDOFF saved` and `HANDOFF gap` messages after the first abrupt stop. Only the exchange boot receives the order. Save calls alone cannot prove what reached disk. Inspect the restored ownership on both subsequent boots. Every ordinary run must reach `RECOVER PASS`.

For the separate refusal and veto controls use the same fresh seed with the following arguments.

```sh
set -- "$FRESH_SEED" - "$CLASSPATH" --duo --stock-only --stock-slot 8
python3 -B scripts/coexistence/run.py "$@" --save player --interfere
python3 -B scripts/coexistence/run.py "$@" --save world --deposit --stop-after-write
python3 -B scripts/coexistence/run.py "$@" --save player --deposit --stop-after-claim
python3 -B scripts/coexistence/run.py "$@" --save both --world-first --interrupt
python3 -B scripts/coexistence/run.py "$@" --save player --deposit --cancel-click
```

The first four must stay quarantined. Only the last should release the peer after verifying the original ownership. Death injection is confined to stock tests. The full fixture checks viewer exclusion and inventory contents in the same gap without changing health.
