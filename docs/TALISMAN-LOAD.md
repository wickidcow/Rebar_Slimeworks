# Experimental talismans: performance and safety gate

This document describes a focused, conservative hot-path audit on the native
Paper 26.3 + Rebar 0.46.1 Slimeworks candidate. It is not a claim that
Folia, all protection plugins, or production player workloads have passed.

## Server-load design

* Miner, Wise and Magician are separately opt-in and their permissions default
  to false. Their listener now rejects an unpermitted player **before**
  expensive native drop/orb/enchantment offer snapshots or inventory reads.
* Always-installed Angel, Traveller and shared Firefighter/Water Breather/
  Lava Walker/Warrior/Knight listeners now reject denied permissions before
  storage, Ender Chest or potion-status reads. Post-callback permission,
  research and debit verification remain in effect.
* On an eligible player, native event snapshots are still captured **before**
  research callbacks and are checked again after those callbacks, the
  probability roll and before the only permitted event-proposal mutation.
  A permission revocation cannot become an awarded bonus.
* The consolidated Hunter/Farmer/Caveman/Whirlwind/Wizard listener still uses
  one bounded shared admission gate with exact Rebar item identity, current
  inventory/offhand/Tier II Ender Chest possession, per-family permission and
  research, reentrant-callback protection and a weak-key replay map capped
  at 4,096 retained keys. With that cap saturated, new effects fail closed.
* Nothing added here schedules ticking tasks, scans worlds or online-player
  collections, loads chunks, spawns substitute drops/projectiles, or performs
  an independent equipment or XP award.

## Native regression gates

The installed native handler fixtures dispatch 256 **denied** events per
family for Miner, Wise and Magician with a genuine talisman present. They
assert zero player-inventory reads; Wise additionally asserts zero total-XP
balance reads; Magician additionally asserts zero enchantment-level reads.
The Angel, Traveller and all five environmental/combat family fixtures
also dispatch 256 denied events each with authentic items present, requiring
zero storage and Ender Chest reads. Traveller and environmental additionally
require zero potion-status reads. Positive-path tests still run.
Existing positive fixtures still exercise the exact native craft, eligible
probability boundaries, mutation conservation, stale-plan denial, callback
revocation, reentry and replay.

These are synthetic player fixtures against a real Paper/Rebar server, not
connected human clients. They demonstrate ordering and native proposals,
not complete vanilla engine delivery under competing protection plugins.

## Production-readiness gates still outstanding

1. Test on a disposable copy with connected players and the actual intended
   claim/loot/enchantment plugins; assert cancellation and late-listener
   changes never grant an extra effect. Especially verify Fortune IV/V's
   committed output and Whirlwind damage/collision behavior.
2. Sample Spark timings under *comparable* login/player count, mob farms,
   ore mining, XP farms, hopper activity and view/simulation settings with
   modules disabled and then explicitly opted-in. Record TPS, MSPT
   percentiles, handler CPU, allocations, player count and sample duration.
   No synthetic benchmark can certify a zero TPS cost.
3. Test peak event bursts, retaining many event instances, and full restarts;
   watch GC pressure and bounded replay saturation. A full replay cache
   safely denies new effects rather than evicting live keys.
4. Verify claimed Folia and other Paper forks independently, because these
   handlers currently require Bukkit's primary-thread admission.
5. Keep experimental families disabled by default until the above gates
   pass; no server-wide automated migration or live-world toggling.
