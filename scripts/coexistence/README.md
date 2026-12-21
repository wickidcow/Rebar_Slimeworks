# Connected recovery fixture

Run only in an isolated environment with no production data or connected external services. The controller starts four Paper processes in sequence from one temporary copy. It kills its own child JVM three times and removes the copy after the run. The test plugin changes blocks, player data and inventories in that copy. Never install it on a server used by players.

## Prepare a disposable seed

Use Java 25, Python 3, Paper 26.3 build 273 as `paper.jar`, Rebar 0.47.0-26.3, Multiverse-Core 5.9.0, Multiverse-Inventories 5.3.7 and a Legacy build with world exclusion. Use a pre-initialized server with only these plugins and Slimeworks. Complete the [coexistence setup](../../docs/coexistence.md) with a flat primary world named `slimeworks`, an isolated group for that world and a separate default group containing `slimeworks_nether`. Use all inventory shares. Disable bypass, game mode sharing and apply-playerdata-on-join. Use the default listener priorities. Keep the chunk border at x=15/16 near z=8, y=109 clear in both worlds.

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

The sole whitelist entry is `SWLabPlayer` with offline UUID `1e47c8fa-bcf0-3ab7-be98-c7d99d00827b`. Start this player in `slimeworks_nether` with an empty hand, an empty hotbar slot 7 and no diamonds or gold ingots in either profile. Prepare the profiles before enabling Slimeworks, then stop cleanly. The saved player location and MVI last world must agree. Keep this fixture separate from the normal server. Use a local seed with no symlinks or absolute world or plugin data paths.

## Run

Pass the seed directory, candidate Slimeworks JAR and Java compilation classpath, including the candidate classes, Rebar, Paper API and dependencies. Use absolute paths.

```sh
python3 -B scripts/coexistence/run.py "$SEED" "$CANDIDATE" "$CLASSPATH"
```

The test injects distinct markers into storage, armor, offhand and ender chest using Bukkit. A real loopback client sends the generator click. Bukkit teleports exercise the normal Multiverse event path. Check for the following evidence.

1. The generator converts four coal into 40 SW-EU, spends some, saves and runs another cycle before process termination.
2. The new process checks material and energy conservation, rejects a changed arrival receipt and verifies that the generator stays disarmed. It stops abruptly after leaving the test world.
3. The next login verifies the test profile and then the control profile. The controller kills Paper after a return trip from a saved control checkpoint.
4. The last login checks both profiles and a round trip, logs `RECOVER PASS` and shuts down cleanly.

Check logs for the stale login transfer warnings in both directions. The runner refuses to count a pass if the newer Multiverse world marker was never observed during either recovery. Repeat the run if the stop missed that timing window. This test cannot certify a different server stack, hard power loss, all asynchronous write timings, inventory transfers to players during a save, or concurrent production traffic.
