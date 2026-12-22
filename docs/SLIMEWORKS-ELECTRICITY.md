# Slimeworks Core electricity — independent system

**Owner decision, December 15, 2026:** Slimeworks will use its **own** electricity network. Rebar remains the required item, block and guide framework, but Rebar's `ElectricNetwork`, `ElectricityManager`, producer/consumer nodes and storage callbacks are **not** the power provider for Slimeworks Core. Prior Rebar 0.47 conservation investigations and the separately tested Rebar fork fix are historical engineering research, **not** dependencies or blockers for our own system. Slimeworks electricity must still pass its own accounting, persistence and heavy-server validation before activation.

The gameplay should resemble familiar **Slimefun Core** electricity: connect generators, energy cables, capacitors/buffers and powered machines; charge buffers and run machines only when enough energy is available. This is a new original implementation of that observable design, **not a copy of Slimefun's or Rebar's source code, identity tags, data stores or network state.**

## Units and system boundary

- Use exact **integer Slimeworks energy units (SW-EU)** per admitted server tick. Avoid floats, watts-versus-energy conversions, infinity, negative balances or rounding losses. Energy costs and generation amounts for real items will be balanced separately; no historical Slimefun/Rebar numbers are asserted as already implemented.
- `slimeworks:*` is authoritative for future item keys, installation UUIDs and persistence schemas. Rebar item registration does not confer permission to spend power. No Pylon or Slimefun runtime dependency, no hidden Rebar energy node, and no automatic migration of old server items/energy.
- **Possible future interoperable AC/DC-like adapters** are intentionally deferred. These may be typed, explicit energy converters with a documented exchange rate, efficiency and permission boundary; **there is no adapter, implicit conversion or second power type in Core now**. AC/DC is a future gameplay concept, not a physics claim about the initial network.

## First implemented foundation: `SlimeworksEnergyNetwork`

A pure, deterministic, read-only proposal for **one authenticated, already-loaded, six-face-connected component**. No world scan, Bukkit access, forced chunk load, Rebar electricity registration, inventory mutation or scheduler is performed. Its caller must eventually prove the input topology complete and give every placed node a fresh, stable installation UUID.

| Native role | Behavior in proposal |
|---|---|
| Generator | Offers **already produced, owned energy** from its stored buffer, limited by per-tick maximum output. Actual fuel consumption and energy production are NOT implemented here. |
| Energy cable | Face-connects adjacent tiles; no local energy storage or fuel. |
| Capacitor | Discharges at most its own stored energy and per-tick output rate to funded consumers. Otherwise, it can charge from **unused generator buffer energy**, bounded by free capacity and input rate. A capacitor that discharged this cycle cannot charge in the same cycle. |
| Powered consumer | Gets its full requested energy quantum **or zero**. A failed tentative reservation never reduces a producer or capacitor balance. The scheduler rotates equal-priority consumers by completed component transfers. Priority tiers remain ordered. |

**Conservation:** the sum of generator and capacitor balances before minus after must equal only the energy consumed by fully funded machines. Generator-to-capacitor transfers do not create or spend energy. A plan failing topology, size, operation budget or bounds returns **no proposed flows at all**. Every proposed flow and admission is an immutable **plan, not a debit receipt or permission to run a machine**.

**Explicit work limits:** one component has at most **256** nodes and at most **8,192** candidate source/consumer charging checks per proposal; each stored balance and rate is bounded. Results are deterministic given the full snapshot and tick. These values are initial conservative limits for test qualification, not promises of zero lag or adequate throughput for a heavily connected endgame server. A future adapter must handle larger player networks via bounded partitions or explicit backpressure, without silently partitioning physically continuous power or producing artificial energy across unloaded chunks.

## Bounded loaded-component discovery contract

`SlimeworksEnergyTopology` walks only six-face neighbors of an explicit seed, visiting each distinct position at most once. It admits at most 256 nodes and at most 1,537 probes (including the seed). The owner-thread reader must check chunk availability before touching blocks, report positively known empty positions separately from unknown/unloaded/denied positions, authenticate native installation IDs, and provide a monotonically changing revision across topology, ownership, availability and balance changes. An unknown boundary, mismatched coordinate, duplicate UUID, oversized component, failed read or changed revision returns no partial component. Complete observations are immutable and still require commit-time CAS.

Seven JUnit regressions cover face-only discovery, unique probes, unknown boundaries, copied IDs, wrong coordinates, revision changes, exact size limits, empty seeds and read failure. The [idle tile reader](#paper-idle-tile-check) exercises this contract on Paper. Production revision management and scheduling remain open.

## Before any live powered machine or generator

1. Implement protected native installation/placement/removal and **loaded-chunk-only topology management**. Maintain bounded component indexes keyed by world and installation identity; reject unknown or unloaded boundary neighbors. Same-type block replacement must never adopt a former tile's energy.
2. Give generators a fuel/renewable production transaction: exact consumed resource or observed production source, immutable proposed energy credit, durable journal and authenticated credit receipt. Buffer capacity, tick rate and fuel burn must not be inferred from a visual item.
3. Persist each generator/capacitor balance and a complete monotonic tick/owner revision. Verify immutable old/new snapshots and use a **durable compare-and-swap acknowledgment** before any physical debit/credit. Never apply the same tick twice, silently reset a negative balance or accept partial write success as exact.
4. Integrate `PoweredCycle`, `PoweredWorkJournal`, `PoweredIntakeOwnership` and machine output reservations using **Slimeworks-owned** energy receipts, not a cached `isPowered` flag or a read-only allocation. Output blockage, quit/unload, restart and unexpected exceptions must withhold ambiguous refunds and quarantine work for repair.
5. Enforce protection providers, hopper/break/piston/explosion safety and bounded owner-thread scheduling. No synchronous file fsync in a Paper tick and no catch-up burst when chunks reload.
6. Test with real connected players, Paper/relevant forks, native items, multiple competing machines, heavy networks, chunk churn, full/partial capacitor buffers, fuel depletion and owner-replacement races. Profile representative MSPT/TPS. Prove both energy and item conservation under simulated and abrupt crashes.

## Verification boundary

The initial independent planner has 12 JUnit regressions plus exhaustive small integer source/demand combinations covering multi-source conservation, rejected partial consumers, equal-priority fairness, capacitor charge/discharge, output rate limits, malformed topology, bounded operation budget and immutable replayable projections. The source itself compiled and those 12 tests passed a local Java 21 standalone check; **the repository's Java 25 CI is authoritative**. Three additional source-isolation tests ensure production Slimeworks never imports or registers Rebar electricity nodes and the old Rebar power diagnostic is not a required native smoke check.

**This is infrastructure progress, not live electricity.** Generator, cable, capacitor and powered-machine gameplay items are still gated pending installation identity, durable energy ownership, native world/energy lifecycle and load testing. After that foundation works, finish actual Core item recipes and GUI/guide/model behavior, and only after Core publication let the owner choose the next addon.

## Read-only loaded topology to allocation bridge

`SlimeworksEnergyPreflight` connects the independent six-face topology reader to the independent integer SW-EU allocator. A caller supplies a seed, owner-thread Reader and monotonic tick; it cannot forge `completeLoadedSnapshot=true` to bypass discovery. The bridge declines unknown/unloaded boundaries, duplicate or replaced installations, malformed or oversized components, and any revision change while planning. Refused results expose **no allocation candidate**. It never registers Rebar electricity or schedules a world scan.

A separate, bounded `revalidate` operation re-observes the entire component at a prospective commit boundary. It checks exact topology, positions, UUIDs, stored balances, rates and owner revision, catching changed contents even if a faulty reader failed to advance its revision. This costs up to an additional 1,537 probes **only when explicitly called**; it is not registered per tick. Eight pure JUnit scenarios cover stable planning, unknown boundaries, mid-plan revision changes, replacement UUIDs, changed buffers, chunk unavailability, invalid/oversized input, and repeat observation.

**Safety boundary:** `CURRENT` means the two observed read-only snapshots agree; it is **not** proof that a physical debit succeeded, cannot prevent a change after revalidation, and cannot authorize machine work. A future authoritative durable tick/installation compare-and-swap, explicit energy debit receipt and source-inventory receipt must still complete before live power is enabled. This change does not introduce gameplay nodes, fuel burn, power adapters or runtime tasks. New exact-head CI qualification is required.

## Independent conservation audit (new candidate)

`SlimeworksEnergyAudit` independently checks every proposed source→machine and generator→capacitor flow before `SlimeworksEnergyPreflight` releases a candidate. It validates the exact full owner/position set, authentic before/after balances, source buffer and per-tick output limits, capacitor input/capacity bounds, capacitor no-same-tick charge/discharge, unique full-demand consumer admissions, and whole-component integer SW-EU conservation. Fake, incomplete, overdrawn or duplicated receipts are refused with no candidate. This is a second arithmetic policy check, **not** a generator, a physical settlement, or a substitute for an authoritative durable CAS.

The audit is pure Java with bounded 256-node / 8,192-flow work and no Bukkit/Rebar electricity/tick or disk side effects. Eight JUnit regressions cover real multi-source and charging plans, stopped plans, manipulated after-state, redirected and partial charges, duplicate admissions, output overruns, capacitor feedback, owner replacement and forged preflight candidates. These are source-level tests; only exact-head CI verifies compilation and execution against this revision. World authentication, persistent owner revisions, actual debit receipts, native registered energy items, crash recovery and heavy-server performance remain open.

## Immutable SW-EU tick ownership and restart quarantine

`SlimeworksEnergyTickJournal` is an **inactive pure-Java model** tying a complete loaded network snapshot to a fresh component ownership epoch, an exact increasing tick, independent conservation audit, complete installation/balance set and monotonic journal revision.

It prepares an immutable `PENDING` ticket **only** if the live owner reader still confirms the full topology and all balances. A separate read-only acknowledgment projection refuses mismatched actual before/after amounts, the wrong epoch/tick/revision, or a nonadvancing topology revision. It updates node balances only in an immutable proposed next state. Pending work restored after a restart is **quarantined**, not retried, refunded or replayed; neither an unpowered load nor an unknown chunk can produce a debit ticket.

**Critical boundary:** these projections are not physical power transfers, proof of a durable write, or permission for a machine to execute. The `SettlementEvidence` record is caller-supplied and not trusted on its own. The experimental writer below owns only logical balances. Gameplay still requires an authenticated world owner, generator fuel transactions, loaded-chunk Paper adapters, machine receipts and representative MSPT testing. Do not call synchronous file fsync from a Paper/region tick.

Nine JUnit regression scenarios cover monotonic tick admission, stale-owner/loaded-boundary denial, immutable energy conservation, mismatched acknowledgments, charge-only transfers, and pending restart quarantine. The eight mapped, already-craftable electrical hardware items remain placement-disabled; do not register further dormant equipment until working installation exists.

## Single-component checkpoint

`SlimeworksEnergyStore` is an inactive reference writer for one component epoch in a trusted, existing directory. Run it only on a dedicated storage worker. It performs a forced write and directory sync for each transition. No plugin task calls it.

1. Provision once with `create` and a fresh authenticated epoch. A persistent lock marker prevents accidental recreation after a missing checkpoint. Use `reopen` with the expected epoch and an independently retained revision floor for existing components.
2. `reserve` compares the entire ready state, independently recomputes the deterministic allocation and verifies the current file under an exclusive writer lock. It stores the pending transfer before any balance change.
3. Return the reservation to the owning thread for one `revalidate` call. Supply the current component epoch and live reader. Missing owners, changed balances, changed membership, a different topology revision or an unknown boundary leave the transfer pending. A failed check cannot be retried even if the original blocks reappear.
4. Back on the storage worker, `settle` requires a successful recheck, the same ticket instance and a newer topology revision. It writes the source debits, buffer credits and consumer admissions together. The writer returns its ledger receipt only after forcing the staging file, atomically replacing the image and forcing the parent directory.
5. On reopen, recovery checks the bounded file against the allocation specified by its [format version](#equal-priority-rotation), including its SHA-256 digest. A pending transfer remains quarantined. A settled transfer restores the new balances and tick without reissuing a machine authorization. A leftover staging file, missing image, unexpected revision or invalid data requires review. Preserve all files. Never delete the marker to retry.

A fresh component and its first transfer use SWE v2. Starting with the next reservation, SWE v3 retains **up to eight transfers**, including the current one. The file contains the oldest retained starting state, up to seven earlier completed turns and the latest allocation in full. Each earlier turn stores its allocation policy, admission tick and resulting topology revision. The count and seven turns add at most 141 bytes. The 384 KiB file limit is unchanged.

The storage worker reconstructs the earlier allocations in memory using their original policies. Each settlement supplies the next starting balances and revisions. Replay performs no world edits, issues no payment permits and cannot clear quarantine. Subsequent writes slide the window using bounded saved states without replanning those turns. A pending turn takes a slot immediately, even before settlement.

This window records logical transfers. Machine delivery still requires separate evidence. The digest checks integrity. An external owner must authenticate the epoch, supply a trustworthy revision floor, prevent overlapping components and coordinate physical changes before advancing again. Filesystem locking, atomic replacement and directory sync must be supported. Changes to the allocation algorithm require a versioned reader or explicit migration.

The initial six disk tests exercise consecutive settlements, replay, exclusive ownership, capacitor charging, quarantine, corrupted or missing files, staging failure and a forged allocation with a valid checksum. Local Java 21 harness checks also halted a separate process immediately after each successful write. The pending case reopened quarantined with 10 SW-EU and the settled case reopened ready with 5 SW-EU. These synthetic tests do not simulate power loss or prove Paper performance.

## Generator fuel reservation

The inactive fuel path records a proposal to consume **one** item and add its entire yield to the same generator. A disposable Paper fixture exercises the inactive coal writer. Gameplay does not call it. There is no spendable generator credit or automatic recovery.

1. On the owning thread, `SlimeworksEnergyFuel.prepare` checks the fuel before and after bounded, loaded-only component discovery. The reader must authenticate the component epoch, installation and slot ownership, supply a monotonic slot revision, hash the exact one-item native image including metadata, and resolve a trusted server fuel rule and integer SW-EU yield. Missing authority, a busy slot or an unloaded boundary must fail closed. The test contract bounds slots to 0–8 and stack counts to 1–64. Actual inventory limits still need native validation.
2. The component must be ready, the tick newer than the last settlement and the full yield must fit. The plan keeps the original stack count, remainder and generator balances before and after the proposed credit. Invalidate the single-use submission on unload or ownership loss. A veto before the worker claims it prevents staging.
3. On the storage worker, `reserveFuel` compares the ready state and on-disk checkpoint under the existing writer lock. It exclusively creates and forces an SWF v2 intent of at most 512 bytes at the shared `.pending` path, syncs the directory, then forces a matching copy in the locked marker before handing the reservation to the owner. The intent binds the operation and proposal to the SHA-256 of the complete `.swe` image, including prior payment evidence. The checkpoint remains unchanged. An existing staging file always blocks replacement.
4. For a read-only observation the owner may revalidate once outside the disk monitor. A veto during the check, changed slot or component, or unavailable reader fails the check. Even success leaves the component blocked. This observation grants no right to perform a physical debit.

After interruption, preserve the lock marker, checkpoint and pending file together. Never delete, rename over the checkpoint or replay the intent. Ordinary reopen refuses either a pending file or a nonempty lock marker. For a bare intent, worker-only `inspectFuel` takes the exclusive lock, checks the expected epoch and independent revision floor, and reconstructs a read-only plan only if the checkpoint and complete intent agree. The digest detects corruption and cannot authenticate the owner. Ambiguous work stays quarantined until physical debit evidence and exactly-once credit reconciliation exist.

A local Java 25 process halted immediately after reserving one of four synthetic items. A fresh JVM refused ordinary reopen and inspected a proposed 10 to 20 SW-EU change with 10 still stored. Both files retained their original hashes. This covers process interruption after a forced write. Power loss, actual inventory persistence, native lifecycle and server performance remain untested for this path.

## Generator debit receipt

After the intent is forced, the admitting index can use `debitFuel` instead of the read-only recheck. Both consume the same one-shot gate. The index verifies the component and slot again, then gives the trusted slot owner a one-use permit scoped to this callback and thread. Revocation before the final claim prevents the edit. An unclaimed permit expires on return or exception, even if the callback reports success. The owner must check authority and compare the full expected input under exclusive ownership, remove exactly one item and verify the result without yielding. A matching acknowledgement must name the entire plan, advance the slot revision by one and retain the original per-unit digest for any remainder. The last item requires an explicit empty result. An exception, empty reply or inconsistent result leaves the proposal quarantined. Never retry or refund based on the current stack count.

`recordFuelDebit` runs on the original storage worker. Under the component lock it consumes the acknowledgement once, verifies the checkpoint and pending intent, then appends and forces an 80-byte SWD v1 trailer. The trailer records the new revision, remaining count, unit digest (32 zero-valued bytes for an empty slot) and SHA-256 of the complete SWF intent. The worker checks both files again before returning. A late unload cannot safely undo a completed debit, so the worker may preserve that evidence even after a veto. The watch stays blocked and the spendable balance stays unchanged.

After restart, `inspectFuelDebit` requires a complete matching trailer under the original epoch and revision floor. A bare intent cannot distinguish a missed debit from a lost acknowledgement. A partial, foreign or damaged record requires manual investigation. Keep all files together. Neither inspection path clears quarantine. The digest checks consistency only. Even a valid receipt establishes only what the owner reported, without proving that Paper saved the inventory.

A Java 25 process test halted separate synthetic owners after removing one of four items, immediately before and after recording the receipt. Fresh JVMs rejected normal reopen in both cases. Only the second had a readable debit receipt. Inspection preserved the files and both checkpoints held 10 SW-EU with 20 proposed. Native slot persistence, power loss and exactly-once credit remain unverified.

## Quarantined generator credit

The Paper reader requires independently supplied proof. Only tests currently supply it. After the worker verifies the forced debit, the original index can call `confirmFuelSave` on the owner thread. It spends one shared attempt and checks the full saved debit before and after bounded, loaded-only topology discovery. The owner must independently identify the persisted operation and compare the live slot under exclusive ownership, including its revision and an explicit empty result. Never infer persistence from an empty slot, an item count or the SWD trailer. A missing or inconsistent answer during this check, an exception or a revoked watch ends the attempt.

The original worker can call `recordFuelCredit` once after confirmation. It compares both files, appends and forces a 60-byte SWC v1 trailer and verifies the result. The trailer records the original generator balance, exact yield and resulting balance, plus SHA-256 of the entire intent and debit. An unload before the claim blocks the write. A late notification or failed write leaves the component quarantined. No tick-thread disk work, consumer funding or change to the spendable checkpoint occurs.

On restart use `inspectFuelCredit` with the trusted epoch and independent revision floor for a complete SWF + SWD + SWC file. It validates the chain under the component lock and returns the debit and credit together. The older debit-only reader rejects this longer file. Keep all evidence on any mismatch. Neither a receipt nor its digest authorizes payout, replay, clearance or refund.

Java 25 process checks halted synthetic owners after confirmation and again in a separate run after the credit write. Fresh JVMs recognized only the respective debit or credit stage, rejected ordinary reopen and preserved all file hashes. Both checkpoints still held 10 SW-EU. The isolated credit recorded 10 more for the same generator. Actual inventory persistence, power loss and exactly-once publication into a spendable buffer remain open.

## Revoking a reservation during settlement

The owner keeps the reservation through publication. Before relinquishing an installation or changing access, it must call `invalidate()`. This atomic operation never takes the writer lock or performs disk I/O. It can cancel an observation in progress, a verified reservation, or a transfer while the worker forces the staging file. A late successful observation cannot undo cancellation.

On the worker, `settle` runs `stageSettlement` followed by `commitSettlement`. Only the creating writer accepts the single-use staged handle. After forcing the file, the worker compares both bounded images with their expected bytes under the writer lock. Immediately before atomic replacement it competes with invalidation using a single compare-and-set.

- If invalidation returns true, publication cannot proceed. The original pending balances remain. If staging already started, preserve both files for review. Reopening refuses a leftover staging file.
- If invalidation returns false, the worker already claimed publication. This does **not** confirm a successful write. Keep the component unavailable until the durable result is known. Never replay, refund or infer machine work from a late invalidation.
- A receipt still requires successful atomic replacement and directory sync. Cooperative locking and a trusted directory remain mandatory. A file comparison cannot exclude a noncooperating writer after the comparison.

Disk regressions exercise cancellation during observation, before staging and after forcing a capacitor transfer, altered files, cross-writer handles, replay and concurrent publication. The tests supply owner notifications directly. No production world listener drives this protocol yet.

## Paper idle tile check

`SlimeworksEnergyTileReader` reads an immutable ledger snapshot on the owning thread. It checks world identity, region ownership and loaded chunks before fetching a block. For each indexed tile it also checks the supplied authorization policy, the exact server-issued installation UUID, an empty inventory snapshot and the absence of loot or extra persistent keys. An adjacent unindexed dispenser stops discovery, even if it might be an ordinary dispenser. This conservative rule applies only to the test carrier.

The existing native restart fixture uses two adjacent provisioned dispensers and synthetic generator and consumer balances. It checks permission withdrawal, stale generation, a distant unloaded chunk, occupied and foreign-owned tiles, same-position replacement and reuse of the saved installation after a fresh JVM boot. No generator is registered and no fuel is taken. Separate disk tests exercise the one-shot check across the storage worker handoff.

A passing observation cannot freeze the world. Before live use, the component owner must hold a reservation across the final write, invalidate it on unload or replacement and authenticate the epoch and revision independently of the stored image. The idle reader deliberately refuses claimed machines. Real fuel and machine receipts, claims integration and profiling under competing load remain open.

## Paper coal observation

The inactive `SlimeworksEnergyTileReader.coal` view lets one selected generator hold a single stack of plain vanilla coal in one server-selected slot. The other eight slots must be empty. Other nodes retain the idle checks above. The transfer scheduler never gets this view. A normal idle scan still refuses the occupied generator.

The view checks the loaded world and owning region, installation UUID, ledger role and supplied authorization. It refuses loot tables, locks, viewers, additional tile keys and custom item data. It normalizes a detached copy to one item, compares the complete serialized image with plain coal and hashes that image. Count and slot revision remain separate so that removing one item or replacing an identical stack with a newer revision invalidates a plan. The owner must supply a trustworthy revision that advances on every mutation and a fixed integer yield. Neither is derived from player data.

The disposable server fixture saves four coal alongside a second, empty installation. It checks a projected change from 10 to 20 SW-EU and a remainder of three while the actual inventory retains four. A second JVM checks the same installation, count and per-unit digest. The fixture also simulates withdrawal, foreign metadata, an extra occupied slot, permission loss and revision changes. Its yield, balances, slot revision and policy are test inputs. The fixture restores the test stack after each simulated edit and retires the carrier after verification.

This check is read-only in production code. It neither locks the inventory nor feeds a real mutation counter. Native hopper and player exclusion, claim plugins, integration with durable credit reconciliation, crash testing and profiling remain open. Never infer consumption from a smaller stack observed after restart.

## Paper coal debit

The inactive `coalOwner` adapter accepts a trusted yield and an installation-specific mutation counter. It reads the complete coal input again under the supplied authorization policy. The tile writer then checks the installation, block position, exact plain-coal image and count, empty neighboring slots, absence of foreign keys, locks, loot and viewers on a fresh snapshot. It claims the permit and advances the counter by compare-and-swap before changing the snapshot. The same tile update records the one-item decrement and operation marker. A fresh read must match the expected remainder and marker. A failed or uncertain update consumes the attempt. Never rewind the revision, repeat the debit or replace inventory from a prior snapshot.

This counter does not intercept player or hopper edits. Production must serialize every mutation under an exclusive owner, preserve generations across unloads and prove the world save independently. A successful update only acknowledges an in-memory edit.

## Saved coal debit observation

The inactive `savedCoal` view checks one loaded dispenser against a specific debit. The owner must provide a separate saved receipt, authorization and a current slot revision. The tile must carry only the installation UUID and `slimeworks:powered_fuel_debit_v1`. This 32-byte SHA-256 marker binds the operation and fuel plan to the generator position, world, ledger revisions and resulting slot revision. It cannot authorize a debit or prove a successful save on its own. The tile digest keeps its original SWF v1 input layout even when the worker writes SWF v2.

The reader requires the exact plain-coal remainder and eight other empty slots. A final-item debit requires a positively observed empty inventory and the original plain-coal digest. A missing chunk, extra stock, changed marker or unavailable proof leaves the source unknown. Ordinary idle discovery and empty-installation withdrawal still reject the marked dispenser.

The two-JVM Paper check exercises four-to-three and one-to-zero coal debits on disposable installations. A worker creates each checkpoint and forces the intent before handing the reservation to the owning thread. The installed writer must remove one coal, advance the slot revision once and refuse replay. The worker appends the debit for each. For the partial stack only, the fixture injects a simulated save acknowledgement after the forced debit. The owner must confirm the marked slot exactly once before the worker appends an isolated 10 SW-EU credit. The empty stack stops at the debit. The worker closes each store and inspects its receipt under a new lock. Only the worker waits for the server callback. The test retains its already loaded fixture chunk with a temporary plugin ticket across the asynchronous handoff and releases it before reporting success. This does not test live unload during a write. The separate permission, revision, extra-stock and changed-count refusal cases still simulate reservations.

The fixture provisions an independent ownership roster for both generators before the first intent. After a clean restart the worker recovers one pinned index for both generators and reads the original receipts again. Each trial runs on a separate server tick and must leave its generator blocked after comparison. The test compares the disk operation with a witness reconstructed from separate chunk metadata and fixed inputs. On the owner thread it checks both saved inventories and requires the exact receipt to match the topology and marked slot. The chunk metadata shares the world save with the tiles. It cannot establish crash ordering, exclusive access or a production save barrier. Both pending files remain quarantined and no energy becomes spendable.

## Fuel restart comparison

Keep the component’s `.lock`, `.swe` and `.pending` files together. **Never clear a lock file as a cleanup step.** The persistent lock file now also holds a copy of each new fuel operation. A nonempty marker blocks ordinary reopen even when the pending file is missing. No inspection repairs a file, resumes a debit or makes energy spendable.

For SWF v2, the worker forces each debit or credit trailer to the locked marker before appending it to the pending file. The complete copy occupies at most 652 bytes. The worker uses the same locked channel throughout. Each step adds one file force off the server thread. Before returning a receipt and on restart, the worker requires identical bytes in both files and verifies the canonical operation against the checkpoint. A crash between writes, a missing file or the loss of a whole trailer from one copy therefore requires review.

`inspectFuelEvidence` takes the expected epoch and independent minimum store revision. It can still read SWF v1 with an empty marker without rewriting either file. V1 cannot distinguish a missing whole trailer from an earlier complete stage. SWF v2 on its own cannot detect a coordinated rollback of both copies. Keep an independent backup and revision history. Older binaries lack the marker check and must never open a directory used by this writer.

A Java 25 process halted after recording a synthetic credit from 10 to 20 SW-EU. Fresh JVMs inspected the intact credit and refused inspection after removal of the entire credit trailer or the entire pending file. All three refused ordinary reopen and retained 10 SW-EU in the checkpoint. JUnit also checks original intent, debit, credit and tile marker bytes from `b34c5fb8`. These checks do not simulate power loss or prove a durable Paper inventory save.

On the owner thread, `matchesSavedFuel` refuses an intent without reading the world. For a debit or credit it compares the independently saved operation and current slot before and after bounded discovery of the original component. The check shares the index limit of four attempts per tick. On a fresh index the check yields to active watches. On a recovered index the supplied evidence must exactly match the mirrored receipt captured for that epoch during locked recovery. A debit cannot stand in for a credit or vice versa. The check observes unloads and inventory changes during comparison and releases only its temporary watch on return. Never use the worker result itself as the independent save proof.

A match cannot prove crash ordering or freshness after the observation. Every outcome leaves the pending file in quarantine. Never resume consumption, refund fuel, publish energy or clear the file from this check. JUnit pairs real files with synthetic owners. The Paper fixture uses real worker files and disposable saved tiles with injected authorization and revision counters.

### Finishing a saved coal debit after a crash

The generator can lose power between updating its tile and writing the debit receipt. After restart, keep the component locked. A trusted owner must supply the independently saved operation, the live slot generation and authorization. The storage worker opens the pinned roster with `SlimeworksEnergyPins.recover`. The owner thread can then call `prepareFuelRecovery` once per index tick within the shared budget. It checks the saved operation before and after loaded-only discovery, including the exact remainder, installation and marker. A restored full stack, a count alone or an unavailable proof cannot authorize another burn.

| Evidence on disk | Result with matching independent save proof |
|---|---|
| Identical SWF v2 intents in both files | Append the debit and isolated credit |
| Identical SWF v2 intents and SWD receipts | Append only the isolated credit |
| Credit already present or receipt already sealed | Leave the files untouched |
| Missing, conflicting, torn or legacy evidence | Keep the hold for review |

The storage worker calls `finishFuelRecovery` on the same pin authority. It checks the roster, revision, locked components and original receipt bytes again. An unload, shutdown or inventory change before its single claim cancels the request. A later notification cannot reverse an append. A failure requires a fresh inspection. Never remove either copy or retry an inventory edit. The checkpoint, pin and physical inventory stay unchanged. The separate seal, posting, transfer and furnace checks still apply. A second crash between the two file forces can leave conflicting copies that require review.

The disposable Paper script saves four coal before forking its worlds. In one branch the harness flushes the world after the physical edit, retains the independent fixture identity as acknowledgement and kills the process before the debit trailer. The new process must retain three coal and recover exactly ten isolated units. In the other branch it kills the process after the debit trailer without confirming a save. Three or four coal may have reached disk. Recovery must leave the restored stack untouched and add zero units. The flush command runs only in this disposable test. Production still needs an independent, nonblocking save acknowledgement and persistent slot generations.

### Pinning generator receipts for offline review

The inactive storage worker has an explicit `SlimeworksEnergyPins.sealFuel` operation. Stop all writers, close the stores and back up the checkpoint and authority directories together. Supply the expected authority, checkpoint directory and independently retained debit or credit receipts for every mirrored operation. Never reconstruct these expectations from the files being checked. The caller must establish their provenance. This operation cannot confirm that a world save reached disk.

Under the authority and component locks the worker checks each prior floor, matches both copies and decodes each receipt against its checkpoint. Missing, extra, duplicate or mismatched observations, an intent alone, unmirrored staging or an identity-only SWR v1 roster prevent publication. It uses the same forced roster and pin replacement as a floor advance. An interrupted replacement still requires offline review.

The first explicit seal writes SWR v3. It preserves SWR v2 ownership and floors and adds a 32-byte SHA-256 digest of the exact fuel record to each row. All zeroes mean no receipt pinned for that owner. The limit is 32 rows of 120 bytes plus an eight-byte header (3,848 bytes). Earlier readers cannot open v3. Adding another receipt requires the previous ones to match. A sealed debit cannot become a credit through this operation. No seal can be removed or ordinary floor advance performed on a sealed set.

Pinned recovery refuses the whole set if a sealed receipt changes or disappears, including truncating both copies to an earlier valid stage. Preserve all files and keep scheduling disabled. Unsealed owners retain the previous quarantine behavior. Low-level inspection alone has no trusted roster. Restoring both the authority and the checkpoints together can still hide a rollback. No check releases a hold, refunds an item or makes the credit spendable.

A local Java 25 test halted after sealing a synthetic credit. A fresh process matched the receipt and retained the hold. After both fuel files were replaced by the earlier valid debit, low-level inspection decoded the debit and pinned recovery refused it. The six files kept their hashes during each recovery attempt. The disposable Paper fixture seals one credit and one debit before shutdown and requires both seals on restart.

### Completing an interrupted fuel seal

Before calling `sealFuel`, stop writers and back up the world, checkpoints and authority together. Keep the original `owners.swr` bytes, trusted predecessor pin and complete independent debit or credit receipt set outside the working directories. After an interruption preserve the interrupted files separately. Normal startup still refuses staged files.

Only an offline storage worker may call `SlimeworksEnergyPins.finishInterruptedSeal`. The worker requires the original active pin and a complete 32-byte pending pin. Before the roster rename the installed roster must match the predecessor and `next.swr` must match the pending pin. After that rename the installed roster must match the pending pin and `next.swr` must be absent. If activation completed, use a fresh locked review instead.

Under the authority and component locks the worker checks the checkpoint set, both copies of every receipt and the independent observations. It verifies the backed-up roster against the predecessor pin and repeats the original seal calculation in memory. The proposed rows must match exactly, including all earlier postings, reservations and revision floors. At least one new receipt is required. The worker forces the complete staged evidence and finishes only the remaining renames. Missing or inconsistent evidence requires offline investigation. Never reconstruct a backup from the staged files or repeat a physical debit. All holds remain in place.

A local Java 25 process test with 32 synthetic owners halted an instrumented writer before pin creation, after 13 bytes, after the full write before force, after directory force and after roster rename. The first two remained blocked. The other three completed in fresh processes and rejected replay, including a second halt during recovery after roster rename. All 65 component files retained their hashes in each case. These checks cover process interruption on local storage. Power loss, physical inventory saves and live operation remain unqualified.

### Reviewing sealed generator balances

With writers stopped, a storage worker can call `SlimeworksEnergyPins.reviewFuel` with the expected pin, checkpoint directory and complete set of independently retained receipts. This reuses the sealing checks under the same locks for at most 32 components of 256 nodes each. Every receipt must already match its SWR v3 through v6 seal. A stale pin, missing owner, unsealed receipt or rollback of both copies fails the whole review.

Each immutable result identifies the component epoch, roster digest, operation, generator, fuel tick and completed transfer count. The projection starts from the bound checkpoint on every call. A debit adds zero. A credit adds its exact isolated units to its generator alone. Other balances and consumer rotation stay unchanged. The result cannot authorize a payment, refund or restart. There is no file update or hold release.

For a saved-slot comparison, call `recoverReviewedFuel` on the storage worker with the same three inputs. It captures the checkpoint states, validated receipts and balance rows under one set of authority and component locks. It then builds a quarantined index for every owner, including those without receipts. A posting can change the roster digest and frozen balance while leaving the credit bytes identical. Never join a separate balance review to a recovered index by receipt equality.

After handoff, `reviewSavedFuel` returns the captured row only for the exact receipt stage and a matching saved slot and topology. It shares the four attempts per tick with other index work. A missing proof, changed revision or unload during comparison gives no row. Fresh indexes and ordinary recovery cannot supply rows. No owner callback runs under the storage locks. Keep writers stopped through review. The digest identifies the snapshot at capture time and cannot prove later disk freshness.

The active test pair starts at zero and projects 10 SW-EU from one coal before the first smelt. The empty stack projects 10 with no posting. The fixture must still reject an earlier receipt stage and keep both owners quarantined. The simulated acknowledgement does not demonstrate an independent world save.

### Posting a sealed credit while quarantined

`SlimeworksEnergyPins.postCredit` is an explicit offline storage-worker operation. Stop all writers and back up both directories together. Supply the expected authority pin, the checkpoint directory, the complete independently confirmed receipt set and one fuel operation UUID. The worker takes the authority and component locks, checks ownership and both copies of each sealed receipt, and requires exactly one matching credit. A debit alone, a stale pin, another unsealed operation or an already posted balance stops the write.

The worker records the generator’s absolute after-balance in the authority roster. The receipt digest binds that balance to the exact checkpoint, generator, operation, tick and debit. SWR v4 adds one signed eight-byte integer per v3 row, with at most 32 rows of 128 bytes plus the eight-byte header (4,104 bytes). Zero means unposted because a valid credit always increases a nonnegative balance. Adding another seal preserves all earlier postings. Older readers reject v4.

The same forced roster and pin replacement used for sealing publishes the change. If an acknowledgement is lost, use a fresh locked review and compare the operation and `postedBalance` against independent evidence. Recovery and review reject any positive posting inconsistent with the sealed credit. Never add the isolated units to the posted balance again. An interrupted replacement, missing receipt or mismatched pin requires offline investigation. A coordinated rollback of both directories can still hide a posting.

This records a frozen balance only. The original checkpoint, transfer turn, mirrored fuel files and restart holds stay intact. No scheduler can draw from this balance. A local Java 25 test halted a synthetic writer after posting. A fresh JVM read 20 SW-EU, rejected a second posting and left the six file hashes unchanged. The disposable Paper restart check uses a simulated save acknowledgement for the partial stack. A production save barrier, atomic handoff to the spendable ledger and recovery from physical inventory crashes are still required.

### Reserving a transfer against a posted credit

This offline step records one pending transfer per posted component. Stop writers and back up the world, authority and checkpoints together. Retain the trusted pin and complete independent receipts. Start with a fresh `recoverReviewedFuel` snapshot. On the owner thread, `preparePostedTransfer(ownerTick, transferTick, credit, owner)` shares the four-attempt budget and checks the loaded footprint, saved debit and exact credit. The durable transfer tick must follow the fuel tick even after restart. Keep the index attached to lifecycle notices. Fuel changes, conflicting admission, block changes, chunk or world unload and shutdown can cancel the request until the worker claims it.

A lifecycle veto on a recovered component also blocks requests that have yet to be issued. A later read-only review can still confirm the saved debit when the same tiles return. That match cannot restore permission to reserve energy, seal an order or request a furnace payment. Close the stale index and recover under the storage locks again. A generator notice during a saved comparison reaches both the temporary reader and its recovery hold.

The storage worker calls `reservePostedTransfer` once. Under the authority and component locks it checks the captured pin, every seal and the unique operation. It replaces the generator balance in a temporary copy with the absolute posting and runs the SWE v2 allocation policy at the existing consumer turn. The generator must contribute. The worker claims the request immediately before staging the forced roster and pin replacement. A later notice cannot undo that claim. All components remain quarantined. After any refusal or uncertain acknowledgement, recover and review again. Never retry a fuel debit.

SWR v5 adds an eight-byte transfer tick and a 32-byte pending state digest to each v4 row (168 bytes per owner, 5,384 bytes total at 32 owners). Unreserved rows use tick -1 and a zero digest. Older readers reject v5. Recovery reconstructs the allocation from the sealed checkpoint and credit, then verifies the balances, movements, admissions and consumption against the digest. Preserve the v2 allocation policy for replay. `FuelReview.reservation()` exposes the immutable intent or returns null. The posted balance is the input to that reservation. Neither amount is spendable. No machine output, physical buffer update, checkpoint advance or turn change occurs.

The Paper fixture places a separate, face-adjacent consumer beside the four-coal generator. The owner checks that a full dispenser blocks the request and retains every stack. After clearing that test inventory, the worker reserves five of the frozen 10 SW-EU at logical tick 11. The owner saves the resulting roster digest and installation identities in chunk metadata. The generator retains three coal.

At the second site, two recovered indexes observe the same posting through the production lifecycle listener. One issues a request before Paper unloads the chunk. The other waits. After reload the worker must reject the issued request, the waiting index must still match the saved credit and it must refuse a new request. The pin must be unchanged (`SLIMEWORKS_NATIVE_POSTED_UNLOAD_PASS`). Only then does a fresh recovery reserve the five units. The worker waits for the chunk without holding storage locks. This covers an unload before the worker claim. An unload during publication still needs testing.

On restart the fixture compares the world digest to the active pin. It requires a successful saved-credit review before rejecting a second request at logical tick 12. It checks the original tick, exact generator and consumer, one five-unit movement, one full admission, projected generator balance of 5, empty consumer and zero completed transfers. The other generator has only a debit and no allocation. The log markers are `SLIMEWORKS_NATIVE_ENERGY_RESERVATION_STAGED` and `SLIMEWORKS_NATIVE_ENERGY_RESERVATION_RESTART_PASS`. The save acknowledgement, policy, demand and slot revisions are fixture inputs. This exercises the idle installation check and a clean save. It does not qualify a machine inventory transaction, automatic settlement, claims, hoppers or power loss.

Normal recovery blocks an interrupted reservation. Posting completion cannot finish a reservation. A local Java 25 synthetic writer halted after publication with 32 owners. A second JVM recovered a 5 SW-EU reservation against 10 posted units, refused another reservation and left all 68 file hashes unchanged. This does not test a physical world save or power loss.

### Paying an electric furnace from saved coal

The first internal machine path uses one provisioned generator and one adjacent electric furnace. Slimeworks owns the integer balances. The test rule yields 10 SW-EU per plain coal and charges 5 for a single glass or stone smelt. These values are provisional. Only the disposable native checks enroll a pair for automatic recovery. There is no placement item or live configuration switch.

A storage worker recovers a reviewed snapshot of the sealed credit and SWR v5 allocation. On the owner thread, `stageFurnace` seals the exact input to the operation, recipe, component epoch and both installation IDs. It grants no payment. Save the order first. The staging index cannot request a debit. The fixture closes Paper cleanly and recovers the sealed input in a new JVM. With a fresh index, `prepareFurnace` checks the saved fuel, both installations and their loaded boundaries. It requires a single full admission to this machine and an exact five-unit transfer from this generator. An isolated, unmodified sand or cobblestone in the center slot must be the only item. The result replaces that item in place. Busy, locked, loot-bearing, shared or unrecognized inventories are refused. Keep the lifecycle listener attached until the owner finishes.

The worker calls `debitFurnace(request, proofs)` once. It locks the authority and checkpoints, verifies both fuel receipts, recomputes the allocation and compares the old pin before publishing the debit. SWR v6 adds one byte per row, for at most 5,416 bytes. Code 0 means no debit, 1 means glass and 2 means stone. Prior readers reject v6. A payment is issued only after the roster and pin are forced and read back. The posted amount is historical. For a charged row, `projectedBalances` shows the remaining balance after the debit. No second machine can spend that reservation.

Only the original index can use that payment for `deliverFurnace`. It checks the loaded component, saved generator, permission callback and single input again. A permit allows one tile update with the output and an operation, recipe and pin marker. A matching fresh read confirms the in-memory exchange. The server can still stop before the edited chunk is saved. A lost acknowledgement, failed update or unload never authorizes a retry.

Use `reviewFurnace` with a fresh reviewed index and the original saved owner. It checks the actual tile against the charged record. The result is observational and cannot issue a permit.

| Evidence | Meaning | Unresolved SW-EU |
|---|---|---:|
| `OUTPUT_PRESENT` | The result, receipt and saved generator agree with this pin | 0 |
| `INPUT_PRESENT` | An exact sealed order remains without a delivery marker | 5 |
| `UNKNOWN` | The check could not confirm either state, including changed pins or unavailable tiles | 5 |

Preserve the proof, authority and checkpoint directories and the world for review. A replacement input could look identical to the original. Never recreate an output, refund coal or reissue energy from these observations. A later roster change can make an older delivery marker inconclusive. Interrupted v6 publication blocks ordinary recovery. No older reservation or posting completion may finish it.

### Completing an interrupted furnace debit

Before staging the debit, the worker creates `<operation UUID>.sfp` in a trusted, existing directory outside the authority and checkpoint trees. Keep this location fixed for the lifetime of the ledger. The SFP v1 file contains a four-byte version tag, the 16-byte operation UUID, one recipe byte and the exact reservation roster (5,437 bytes maximum including the header). The worker forces the file and directory, reads it back and rechecks the active pin and roster under lock. Failure stops publication. The file is never overwritten or automatically removed. Even an orphaned proof without a staged payment blocks a second charge for that operation in the same directory. Preserve it for offline review.

For a complete staged SWR v6 payment, stop writers and back up the world and all three storage locations together. Keep both installations under exclusive control throughout review. After loading the saved world, the owner can call `SlimeworksEnergyTileReader.savedOrder` with the independent reservation digest, expected credit, furnace identity, slot revision source and saved debit supplier. It checks both supported recipes and requires exactly one matching seal and canonical input. It verifies the saved generator debit and loaded topology and checks the seal and generation again. Missing evidence, ambiguous orders and unavailable chunks yield no order. Never generate a new seal during recovery.

Pass only the immutable order and storage inputs to `finishSavedFurnace` on the worker. The complete credit must match the independently supplied receipts even if the operation UUID agrees. The order supplies the original reservation digest and recipe for the existing publication checks. It grants no authority over the inventory.

The internal worker method `finishRecordedFurnace` loads the bounded proof by operation UUID. Supply the original reservation pin independently, along with the complete fuel receipts, operation and authorized recipe. The proof header must match that order and the roster must match the pin. The underlying `finishInterruptedFurnace` also supports separately retained reservation bytes for older backups. Never derive the expected order or pin from a proposed payment or treat the proof as permission to deliver output.

Under the authority and component locks the worker verifies the mirrored fuel records, replays the allocations and checks the generator and furnace can recover as a pair. It applies the ordinary one-row payment rule to the retained roster in memory. Every entry must match the candidate. Before the roster rename it also verifies the original on disk. After the rename it checks the replacement against the staged pin. Only then can it finish publication. A torn pin, changed reservation tick, missing seal, busy lock or competing winner prevents completion.

If the worker stopped after writing `next.swr` but before creating `next.pin`, only `finishRecordedFurnace` can complete that payment. The original roster and active pin must still match the independent reservation. Under lock the worker verifies the receipts and proof, derives the expected paid digest from the original rows and recipe, then checks the entire staged roster against it before and after forcing it. Only then may it create the missing pin and publish normally. A proof alone cannot start a charge. Never remove a torn or conflicting pin to force this path.

The return value is a roster pin. Completion grants no delivery permit, edits no inventory and never repeats the debit. A fresh locked review and the separate physical order checks below still apply. This method is internal and has no production startup hook.

### Automatic recovery of a paid order and closed fuel batches

The earlier unsealed crash trial could establish only that sand was present. Old unsealed inputs and ambiguous charges stay on hold. Never attach a new seal to a paid row. The runner requires a locked review of the current pin and all independent fuel receipts on the worker. The owner rechecks the exact two installations, permissions, loaded faces, generation, original debit and canonical stacks. A pending seal plus its matching paid row authorizes just the original exchange. The result replaces the input and the delivery receipt replaces the seal in one furnace snapshot. A delivered job with its original receipt is already complete.

The generator starts at zero and the two adjacent carriers must share a chunk. Slimeworks checks these conditions before sealing an order, preparing payment and writing the charge. An older v6 row outside these limits remains readable for review and cannot start a new payment. Only this pair owns the remaining SW-EU. The v6 projection is historical and stays permanently fenced. The first glass or stone occupies slot 4. The fixture may enqueue up to 63 more matching plain items in slot 3 before the second smelt. Thereafter the queue and output counts are fixed by the last furnace receipt. No refilling or extraction during this closed batch.

Each extra burn saves the decremented coal and cumulative burn count together on the generator. A smelt saves its input decrement, output increment and cumulative completion count together on the furnace. Each continuation rederives the balance from ten units per coal less five per completed job, including the first payment once. Only an empty buffer with queued work and an audited full admission permits another burn. A saved burn without its next smelt leaves ten units to use first. Missing, modified or mismatched evidence stops the runner. Never roll back an uncertain write.

### Scheduling independent furnace pairs

The inactive runner accepts up to four disjoint generator and furnace pairs per plugin. Enrollment reserves each operation, component epoch, installation UUID and address until disable. No carrier may occupy a neighbor's observed face. Pairs may share empty space on their boundaries. Each pair retains its own paid order, physical stacks, receipts and remaining SW-EU. The runner never pools their balances.

Interrupted payment recovery uses the same queue during a controlled restart. Enroll both carriers first. The owner checks the chunk and installs a watch before reading the saved order. It rejects a revoked capture, a second submission for the same credit or an order from a different pair. The worker receives the immutable order and storage evidence with a single-use atomic flag. The capture callback, tiles and lifecycle watch stay on the owner thread.

A change to either inventory, an observed block or chunk, or loss of the world revokes the watch. Revocation, shutdown, timeout or submission failure cancels an unclaimed repair. If the worker claimed it first, the disk operation may finish. The owner ignores a late pin and never refunds the debit. Even an accepted pin only confirms storage. The physical batch needs a new watch, a fresh storage review and current installation and inventory checks. No startup hook enables this automatically.

One lifecycle listener watches all queued pairs from admission. Every five ticks the shared timer can submit one asynchronous roster review or repair and visit one ready pair in round-robin order. Missed ticks do not create extra turns. Each batch has at most 96 visits, including its terminal observation.

Reviews and repairs share two worker slots. If one stalls, the scheduler can skip past pairs waiting on the same credit, pin directory or checkpoint directory and submit the oldest independent review. The owner compares normalized paths without touching disk. Workers still check real paths, locks and receipts. Only the owner can apply a result to the exact request that submitted it.

A revoked watch or a review still pending 600 ticks after its first pulse queues a blocked result, even if the worker just finished. This deadline includes time waiting for a slot. The timer stops when no owner work remains. An abandoned storage job retains its slot until it finishes. A retry needs a fresh watch and a new read, even for identical evidence. The owner discards late results on a subsequent pulse. Two stuck workers can prevent further submissions, but cannot create an unbounded backlog. Idle and blocked pairs retain their protection and payment fences. Shutdown revokes all watches.

The Paper script stages two pairs 128 blocks apart in separate chunks, with independent checkpoint directories, pin files and chunk witnesses. Both must finish before each phase advances. At each interrupted payment the fixture injects an unload notice before dispatch, expects a blocked result and checks that ordinary recovery still refuses the staged files. A fresh capture must recover the exact paid pin. The later real unload tests admission after repair. Neither test unloads the chunk during a disk write. The script forks the stopped world after sealing both orders and tests two JVM stops.

- After charging and delivering, flush the disposable world and stop. Each furnace must reopen with exactly one glass and five units remaining.
- After charging but before delivery, stop without flushing the exchange. Each furnace must reopen with sealed sand, refuse a foreign stack, recover its first glass once and smelt seven more under hopper contention. Check each store again after restart. On the replay boot, a synthetic unload for each chunk must veto both the dispatched and the waiting request before a fresh review.

The pre-delivery fixture saves each reservation digest in chunk metadata. It tests that unsealed sand, a stale generator revision and a genuinely unloaded pair cannot supply a recovery order. Both loaded pairs must recover their recipe from the sealed tile (`SLIMEWORKS_NATIVE_SAVED_ORDER_PASS`). The fixture chooses glass when it creates the orders and supplies synthetic permissions and slot revisions. The script keeps copies of the two unpaid pins and the first unpaid roster outside the plugin solely to construct the fault. After the forced JVM stop the script reconstructs the two interrupted file layouts from the actual paid bytes. The first site has a complete staged roster without a pending pin. The script keeps a checksum of the first paid pin to verify its reconstruction. The second site has already replaced the roster and still has a pending pin. The script moves all fault-injection copies into place before restarting. Ordinary reads must fail, then explicit completion with each saved chunk digest and worker-written proof must reproduce the original paid digests (`SLIMEWORKS_NATIVE_FURNACE_PIN_PASS FIRST` and `SECOND`). Both proof file hashes must survive batch recovery and replay unchanged. JUnit also covers the intermediate case with both staging files present. The stop itself occurs after both publications, so power loss during a filesystem write remains untested.

The pre-delivery restart also exercises a real unload. The fixture puts hoppers around the second enrolled pair, drops only its ticket and asks Paper to unload the chunk. It waits up to 200 ticks for a matching unload event and an absent chunk. A request prepared while loaded must now fail admission. The first furnace must recover its paid glass while the second remains absent. An unexpected load event fails the check.

The fixture then requests the existing second chunk asynchronously with generation disabled. It compares the installation and fuel evidence and every furnace slot, checks protected and control hoppers, then resumes through the original guard with a fresh reader. The smoke script requires one `SLIMEWORKS_NATIVE_FURNACE_UNLOAD_PASS` and two complete eight-glass batches.

Only the native fixture retains chunk tickets. Initial save evidence, authorization and external slot generation are fixture inputs. Process termination cannot qualify power loss, independent world restores, live protection hooks or high-load TPS.

### Protecting an enrolled furnace pair

Only the native fixture enrolls an independently described generator and its adjacent furnace. The owner checks both physical installation IDs in their already loaded chunk before starting any storage work. One guard protects just those addresses for the plugin lifetime, including blocked and idle intervals. Another enrollment cannot displace the pair. The guard has no authority to generate fuel credit, deliver an item or retire a machine.

Paper hopper lookup excludes both targets, including a redirected dispenser. This also works with `hopper.disable-move-event` enabled. The move handler covers other insertion and extraction paths. Normal inventory events use the inventory type and location without opening containers or decoding tile contents. Player opens, clicks, drags, creative block picks, redstone, break and replacement attempts are denied for the enrolled pair. An orphaned energy receipt also blocks manual crafting, including a receipt of unknown type.

Enrollment outlives chunk availability. Before each start, the runner checks that the world exists and the calling thread owns the loaded chunk shared by the two carriers. A failed check returns false before creating a timer, observing any blocks or submitting a roster read. No completion callback follows a rejected start.

The runner attaches its observation watch before the storage worker starts. An unload or unexpected uncancelled mutation can veto that handoff. A later review cannot displace the generator watch, and a callback from an earlier visit cannot become valid on another tick. Ending the run leaves the guard installed. External plugins that write directly without firing events must still participate in slot generation tracking.

The disposable Paper test runs real extraction hoppers below both carriers, an insertion hopper above the generator, and an unprotected control. It requires attempted searches in all three directions, no exposed target, unchanged control item count after transfer, and exact final furnace inventory. The idle phase runs with move events disabled. The batch phase uses normal settings. Another test sends an unload notice only to the enrolled listener before the storage callback, then requires a fresh successful recovery.

A separate local Paper 26.3 test used two connected protocol clients during a batch. Two use packets, two break packets, twenty server-side inventory opens and twenty server-side break attempts were denied. An ordinary dispenser still opened and broke normally. The batch reached eight glass with no remaining coal or SW-EU. This isolated test ran without Rebar or a claims plugin. Live startup before enrollment, plugin shutdown with outstanding work, malicious or silent writes, and production-scale hopper costs remain release gates.

An isolated Paper 26.3 timing check repeatedly reviewed one loaded, paid pair with no players. After 40 warm-up ticks, 200 one-review ticks took 0.896 ms at the median, 1.601 ms at p95 and 8.207 ms at the maximum. This measures the review callback including fixture reflection, excluding disk work. Four reviews together had reached 16.888 ms in an earlier run. Use a shared index, keep reviews out of any recurring tick loop and profile under real load before activation.

### Completing an interrupted transfer reservation

Only an offline storage worker may call `SlimeworksEnergyPins.finishInterruptedReservation`. Stop all writers and back up the world, checkpoints and authority together. Before requesting the original reservation, retain its **posted** predecessor pin, complete independent receipts, fuel operation UUID and logical transfer tick outside the working directories. Never infer them from staged files. A saved world, a matching fuel tick or the current server tick cannot substitute for the transfer tick.

The worker accepts only a complete `next.pin` with the original `active.pin` still in place. Before the roster rename, both the original roster and staged `next.swr` must match their pins. After that rename, the installed roster must match the pending pin and the staged roster must be absent. With every owner locked, the worker replays the sealed allocations, checks the unique operation and exact transfer tick, then removes only that reservation in memory. The resulting v4 or v5 roster must reproduce the trusted predecessor digest, including the generator posting and all other reservations.

Completion forces the staged evidence and finishes only the remaining renames. A missing or partial pin, stale evidence or conflicting file leaves the update blocked. Preserve the files for offline review. If activation already succeeded, use a fresh locked review. Never repeat the physical debit or deliver an output based on a recovered intent. The reservation stays quarantined.

A local Java 25 process test used 32 synthetic owners. An instrumented writer halted before pin creation, after 15 pin bytes, after all pin bytes before forcing, after directory force and after roster rename. The first two cases stayed blocked. The other three recovered the same reservation and rejected replay, including a second halt during recovery after roster rename. All 65 component files retained their hashes. This tests process interruption on local storage. It does not establish power-loss durability or physical world-save ordering.

### Completing an interrupted generator posting

Normal startup, review and writes still refuse a staged pin. Only an offline storage worker may call `SlimeworksEnergyPins.finishInterruptedPost`. Stop all writers and back up the authority, checkpoints and world together first. Retain the original pin independently **before** posting, along with the complete verified receipt set and target operation UUID. Never reconstruct those inputs from the interrupted files.

Completion requires a complete 32-byte `next.pin` and an `active.pin` matching the independently retained predecessor. Two interruption points are supported.

- **Before the roster rename**, `owners.swr` must still match the predecessor and `next.swr` must match the pending pin. The worker verifies both before atomically replacing the roster.
- **After the roster rename**, `next.swr` must be absent and `owners.swr` must match the pending pin. Only the pin rename remains.

Under the authority and component locks the worker checks every owner, checkpoint, seal and mirrored receipt. Clearing just the target balance in memory and hashing the resulting v3, v4 or v5 encoding must reproduce the exact predecessor digest, including every other posting and reservation. A rehashed but incorrect balance fails the independent credit check.

The worker forces the staged files and directory, rechecks the evidence, forces the directory after each remaining rename and reads back the installed pair. Missing or partial pins, conflicting rosters and unexpected staging files block completion. Preserve the files for offline review. Never retry the physical debit. No checkpoint, fuel file, physical slot or scheduling permission changes.

A local Java 25 test with 32 synthetic owners halted the writer immediately after writing the pending pin bytes and before forcing them. A fresh JVM completed both renames and halted. A third verified 20 SW-EU frozen, refused replay and retained quarantine. All 65 component files kept their hashes and both installed files matched the staged hashes.

A Java 25 process test halted an instrumented writer immediately after the roster rename. A second JVM completed the posting and halted. A third found 20 SW-EU frozen, refused replay and retained quarantine. The roster, checkpoint and both fuel copies kept their hashes. This used a synthetic owner and local storage. Power loss and physical world-save ordering remain unverified.

## Fuel reservation lifecycle

The inactive owner index now admits a fuel proposal through `prepareFuel`. Fuel and transfer requests share the limit of four scheduling attempts per tick and 32 outstanding watches per index. Before reading the live slot or probing neighbors, the index watches the component, its installations and face boundaries. A competing reservation for the same component revokes the earlier proposal and refuses the new one.

When storage jobs finish together, pass the current owner tick to `recheckFuel` or `debitFuel`. These callbacks share the four attempts with scheduling, saved-debit confirmation and restart checks. An old tick or exhausted budget stops the callback before any slot read, topology probe or permit claim. The original watch remains active, so a later unload still vetoes the operation. A false return alone cannot distinguish budget exhaustion from a failed physical edit. Never issue a replacement intent or refund on that basis.

The six-generator JUnit fixture stages real pending files over two logical ticks and presents all six to one index on a third tick. Four mixed checks and debits proceed. Of the two deferred generators, one debits exactly once on a later tick and the other loses its watch authority on unload. These synthetic owner checks measure admission counts only. They do not establish server tick time or live hopper safety.

Unload and block notices cover the same footprint as a transfer. For a fuel-only proposal, inventory opens, inbound or outbound hopper events and dispensing target the selected generator. An uncancelled notification vetoes the proposal even if the slot looks identical again. The listener never moves an item or cancels the underlying event. It cannot detect silent edits by another plugin or replace an authoritative slot revision.

Only `cancelFuel` that wins before the storage worker claims the submission can release a prepared watch. After a claim, even an I/O failure leaves the component blocked. Only the admitting index can recheck a staged proposal, once. A successful recheck does not authorize consumption or credit. Closing the index discards in-memory watches and leaves all disk evidence in place. Preserve any `.pending` file for reconciliation.

The two-boot Paper fixture delivers synthetic transfer, dispense and chunk unload events to a temporary listener on the saved coal fixture. JUnit separately exercises the worker handoff, conflicting transfers and failed staging with real files. See the separate [enrolled furnace checks](#protecting-an-enrolled-furnace-pair) for real hopper and player trials. The [saved coal crash checks](#finishing-a-saved-coal-debit-after-a-crash) cover the first physical edit under controlled save conditions.

## Reservation lifecycle events

Each watch computes its boundary once from the immutable component state. The index covers up to 256 nodes and all six faces of each node, including empty positions. A new neighbor can change the component, and an unloaded neighboring chunk can hide one. Chunk coordinates use signed shifts so block -1 belongs to chunk -1. Neither event lookup nor revocation reads a tile or waits for disk.

The inactive `SlimeworksEnergyLifecycle` adapter observes world and chunk unloads, block breaks and placements. It skips cancelled events and denied placements. It checks at most 16 replacement states per multi-placement. Larger lists conservatively invalidate every indexed reservation in that world. A matching notification records `REVOKED` if it stops publication or `PUBLICATION_CLAIMED` if the worker already won. In both cases keep the component unavailable for reconciliation. `NONE` only means no matching notification was recorded.

For an uncancelled block explosion, the listener checks the source even when it is missing from the damage list. For both block and entity explosions, it checks up to 64 listed positions against the indexed nodes and their six faces. A longer list revokes the whole event world's watches without walking the list. A null or foreign-world entry also revokes that world's watches. This can interrupt an unrelated transfer in the same world. The listener does not edit drops, cancel damage or make a destroyed tile recoverable.

For uncancelled piston events, the listener checks the base, the head and both ends of each listed move. It computes destinations from coordinates without fetching a neighbor. This includes off-axis slime attachments and moves across chunk boundaries. Paper 26.3 reports motion for sticky pulls but can report facing on an empty retraction. In that case the listener checks both axial neighbors. A listed broken block also gets a conservative destination check. Either can revoke nearby work unnecessarily. More than 16 entries, a non-axial direction or a malformed entry revokes all watches in the event world. The extension limit also applies before a length-only event can construct its block list.

- A disposable Paper 26.3 build 273 redstone test used this listener and synthetic generator watches at Y=140. East-facing pistons at X=14 pushed stone from X=15 to 16 at Z=1, extended an empty head at Z=6 and moved slime with a side stone at Z=11 and 12. Both extension and retraction revoked watches at (17,1), (16,6) and (17,12) in X,Z coordinates. The control at (23,1) stayed valid. This isolated test used no live power, players or claims. The regular Paper fixture dispatches synthetic piston events, including cancelled events. JUnit checks that a destination-only hit after a durable reservation blocks settlement and leaves the reopened ledger quarantined.
- The blast regression hits an empty face at position 64 in the list after settlement staging. The ledger retains the pending reservation byte for byte, the staging file remains for review and normal reopen is refused. The Paper fixture delivers synthetic block and entity events, including a fuel source absent from the list. Real destruction, drop accounting and protection plugin ordering remain unverified.
- JUnit uses real checkpoint files to check negative chunk boundaries, world unload after staging, changes on all six faces, unrelated events, late notifications and balances after reopen.
- The two-boot Paper fixture temporarily registers one shared listener and cycles synthetic reservations through the same index on real idle tiles. It delivers synthetic events directly to that listener, including a secondary placement before worker dispatch and an oversized list. It never broadcasts a fake unload. These checks do not unload a chunk during disk work or involve a connected player.

## Shared reservation index

`SlimeworksEnergyIndex` routes block, chunk and world events to the affected reservations on its creating thread. The test limit is 32 watches shared by queued observations and active reservations, each with at most 256 nodes. Event handlers look up only the matching bucket. A face shared by two otherwise separate networks belongs to both watches. A changed block in that gap revokes both transfers. No handler loads chunks, reads inventory contents or waits for the worker.

### Inventory events during a transfer

The inactive Paper listener checks both dispenser endpoints of an uncancelled inventory move, the opened dispenser and the source of a dispense event. Each lookup uses the world UUID and exact block coordinates of an indexed member. At most 32 × 256 positions are indexed. Empty neighboring faces remain relevant for block changes only. A move between two components can revoke both. No handler scans the network or inspects item contents.

An inventory notice revokes queued discovery, an active transfer or a saved-slot comparison even if the original stack reappears. For a posted request, the notice can cancel the worker before its atomic claim. After claim the allocation stays quarantined. A notice never refunds energy, releases a hold or cancels the underlying event. Dormant recovery holds alone require no inventory lookups. A separate active component on the same index still receives notices.

The disposable Paper fixture sends synthetic move events in both directions between a consumer and an external inventory, plus a consumer dispense event. Cancelled moves must leave the reservation intact. These checks cannot prove real hopper ordering, player exclusion, silent plugin edits or durable inventory ownership. Live machinery remains disabled.

### Reserve capacity before a pending write

1. For direct scheduling on the owner thread, pass the trusted monotonic tick and a matching proposal to `schedule`. The test limit is four attempts per tick per index, including conflicts and full-capacity refusals. Skipped ticks earn no extra attempts. A ticket from another tick or a clock rollback is refused before boundary construction.
2. Direct scheduling installs a watch before dispatch. A duplicate component epoch, reused installation UUID, occupied position or direct face connection revokes conflicting watches and rejects the new proposal. An independent proposal at capacity is refused without eviction. Neither refusal sends a new ticket to disk.
3. On the storage worker, call `reserveScheduled` once with that watch. Revocation before the worker claims it leaves the ready image intact. While the worker holds the claim, cancellation vetoes settlement and retains the slot until the worker finishes. A veto racing disk I/O can still leave a pending image. Preserve it for reconciliation. A failed or duplicate call gives no authority to retry or run a machine.
4. Only after worker success, call `recheck` on the original index with the authenticated epoch and fresh world reader. Only a successful observation can proceed to settlement. Deliver the worker's durable receipt, live epoch supplier and original generation reader to `complete`. It must identify the exact indexed reservation and pass the [final owner check](#final-owner-check). Replaying an older receipt cannot detach a successor.
5. Use `cancel` on the owner thread to release a reservation only when the worker demonstrably skipped storage. For uncertain outcomes call `fence` and keep the watch until shutdown. Publication already claimed by the settlement worker blocks cancellation. A late lifecycle notice blocks ordinary completion even with a receipt. Closing the index revokes outstanding watches and refuses further work.

The lower-level `reserve` and `admit` fixtures still exercise observation after persistence. Rejection there can leave a pending checkpoint. The index alone bounds admission. The test scheduler below also limits discovery and completion work.

Production registration remains disabled. Continuous revision tracking from discovery through publication, explicit invalidation for non-event changes, and live coverage for piston, explosion, inventory, protection and shutdown paths remain open. Validate real unload and reload during competing transfers and profile index churn before enabling machinery.

## Bounded component scheduling

`SlimeworksEnergyScheduler` is an inactive owner-thread coordinator for the logical ledger. Supply a dedicated event index created on the same owner thread, a trusted ready snapshot, the corresponding worker-owned store, a live epoch check, a loaded-world reader and the next authorized topology revision. The caller owns worker startup, polling the shutdown results and store shutdown. Use a nonblocking executor with explicit rejection. A silently dropped task can strand a watch until shutdown.

- At most 32 components can be waiting, running or held for reconciliation in one scheduler. Admission reserves the epoch, installation IDs and positions. A direct face connection to an existing component requires fresh topology discovery. Duplicate offers cannot move an accepted request forward.
- Each strictly newer tick takes up to four completed writes and starts up to four waiting components in arrival order. Collect completed writes before dispatching more work so a fast response cannot consume two turns for the same component. A failed or unloaded observation spends a turn. No catch-up occurs after a tick gap. Resubmit at the tail with current evidence for another turn. With a full queue the last accepted request gets a turn within eight scheduler ticks.
- Each start performs at most two bounded discoveries. Each returned write, whether a reservation or a settlement, needs at most one further discovery within the same four-completion budget. A delayed writer does not hold up other returned results. Single-use tasks publish their outcome through a concurrent queue with at most one outstanding result per active reservation. The worker never calls the reader. No owner operation waits on a store lock.

### Lifecycle events while waiting and discovering

A successful scheduler offer indexes the ready state before the first live callback. Block changes on a node or any of its six faces, boundary chunk unloads and world unloads invalidate the matching watches. Reloading identical tiles cannot clear a notice. A revoked request spends its normal FIFO turn and returns `DEFERRED` without dispatch. If an event arrives inside a probe, that callback may finish but subsequent probes stop accessing the live reader.

The scheduler promotes the same watch in place only for its original state object, index and tick-matched ticket. No event bucket is detached during promotion. A failed observation releases only its own queued watch. After promotion the existing reservation and publication rules apply. Indexing the footprint now costs work at offer time, so the caller must bound submissions as well as tick work.

The Java tests simulate a shared face change, a negative boundary chunk unload, a final epoch callback and a 32-component backlog. The Paper fixture delivers a synthetic chunk unload directly to the listener before promotion and checks a fresh watch. This leaves actual unload during a transfer, events before admission, missing event sources and trustworthy monotonic revisions to qualify.

### Final owner check

A worker can settle the logical ledger while a claim changes or a dispenser receives an item without an event. Keep the reader bound to the original immutable ledger snapshot until the owner acknowledges the receipt. The owner must still supply current authorization, chunk availability and a monotonic generation. Do not advance the live generation to the proposed revision before this check.

The index claims a single completion attempt, checks the live epoch, discovers the component again and checks the epoch a second time. The reservation watch remains attached through the last callback. Every installation, node and revision must match the reserved inputs. Discovery uses the same loaded-only probe limit. Recursive completion is refused. A missing owner, changed tiles or a lifecycle notice prevents release. A failed observation cannot be retried by restoring the original tiles.

A rejected settlement receipt still proves a ledger write. Keep the receipt and footprint for reconciliation. Never grant output, refund energy or submit the old request again. The final observation cannot detect every temporary change without continuous event and generation tracking.

On December 17, 2026, an isolated Java 25 test on Paper 26.3 build 273 used four pairs of marked dispensers and synthetic balances. After the worker finished writing and before the owner collected the receipts, the fixture denied one authorization, placed one stone directly in another dispenser and unloaded a third chunk. Those three results were `FENCED`. Only the unchanged pair returned `SETTLED`. All four receipts matched disk and the unloaded chunk stayed unloaded during collection.

After a normal restart the tile reader refused access before the fixture loaded the saved chunks. Once loaded, all eight installation UUIDs, the four remaining generator balances of 5 SW-EU each and the single stone matched. The four checkpoint hashes stayed unchanged. This temporary harness ran the energy classes without Rebar or a claim plugin. It did not test unloading during file replacement, restoring the in-memory fences, player access or real power delivery.

### Reading scheduler results

- `DEFERRED` releases the keys when no write was dispatched or the reservation task proved it never entered the store. An unload before worker entry can therefore be retried through fresh discovery.
- `SETTLED` returns the matching logical receipt after the index accepts the final owner check. Keep the original admission tick even if the worker returned later. A receipt alone cannot produce an item.
- `FENCED` retains ownership keys after an uncertain write, failed live recheck, rejected settlement or late notice. A late durable receipt is evidence for review only. Reconcile against the checkpoint before restoring service. There is no automatic refund, retry or fence reset. Keep previously returned results separately. Closing revokes watches and preserves outstanding outcomes for collection. A new scheduler cannot prove an old owner is gone.

JUnit drives real files and worker threads with synthetic readers. The bounds cover accepted component turns, not total caller submission cost or measured MSPT. Live scheduling still needs authenticated lifecycle and revision management, native shutdown wiring and durable ownership reconciliation, physical receipts, player tests and load profiling.

### Fuel admission after a fenced transfer

A transfer can leave a durable pending checkpoint when a boundary chunk unloads before revalidation. The scheduler keeps that component in the shared index as well as its own queue accounting. Otherwise a generator could submit a fuel plan through the index using a stale ready snapshot while the scheduler still reports `FENCED`.

The original watch continues to count toward the 32-watch limit. New fuel submissions that match the epoch, reuse an installation, occupy a node or connect directly to its face are refused before any live slot or topology read. A separate component can still share an empty boundary. Late cancellation cannot release a fenced watch. If a fuel probe triggers shutdown, cleanup skips watches already removed by the index.

### Checking component ownership before publication

Before creating a roster or advancing its revision floors, the storage worker checks the proposed components in a temporary index using the same rules as restart. Two components cannot share an installation UUID, occupy the same block or connect directly across a block face. They may border the same empty block. The check uses only the supplied snapshots, up to 32 components of 256 nodes each. It runs before initial directory creation and does not read chunks or change live watches.

Earlier writers could publish a roster that passed individual checkpoint checks but failed when recovery tried to hold both components. Sealing fuel receipts now also checks the complete set of locked checkpoints, including owners without a receipt. If the set conflicts, keep the existing pin, roster, receipts and checkpoints together for offline review. Do not drop an owner or retry against an empty index.

Java 25 disk tests cover all three conflicts, a conflicting older SWR v2 roster during both floor advancement and fuel sealing, and two valid components sharing an empty boundary through restart. They do not establish that the snapshots match a live world.

### Rebuilding quarantine after restart

The inactive `SlimeworksEnergyIndex.recoverQuarantined` factory rebuilds holds before a scheduler accepts work. A storage worker needs a dedicated, quiescent checkpoint directory and a separately pinned ownership roster. Keep other writers stopped through handoff. A directory listing alone cannot detect an epoch whose files all disappeared.

Before work, `SlimeworksEnergyRoster.create` takes independent owner snapshots and creates a new file outside the checkpoint directory. The caller chooses a fresh path for each generation. The writer forces the file and parent directory and checks the bytes again before returning a SHA-256 digest. Preserve any interrupted file for review. The previous generation stays untouched.

New SWR v2 rosters have an eight-byte header and up to 32 sorted, 88-byte records (2,824 bytes total). Each records the epoch, minimum store revision and two SHA-256 digests. The first binds installation UUIDs, worlds, positions, roles, limits, demand and priority. Moving a generator or replacing an installation invalidates recovery.

At the recorded revision, the second digest also requires matching balances, topology revision, last settled tick and any pending transfer. The storage worker hashes the pending tick, resulting balances, consumption, ordered movements and payments. A pending transfer retains its identity when quarantined at restart. Advancing a different owner cannot silently replace an unchanged owner's transfer.

During locked recovery, an SWR v2 pin must match a retained starting state, pending allocation or the current state. A pinned reservation includes the tick and payees. Two different payments can leave identical final balances. The worker aborts the entire recovery on a conflict or missing history, including a shorter SWE v1/v2 image that cannot reach the pin. Preserve all files and keep scheduling disabled. Never replace the pin with a guess from the checkpoint.

Advance the trusted floor before another reservation would discard the pinned state. For example, from initial revision 0 the eighth settlement reaches revision 16 and still covers revision 0. The ninth reservation at revision 17 begins its window at revision 2. An older file imported mid-epoch can cover fewer turns. Pin updates still require independent, durable observations. A matching digest cannot establish physical delivery or the stage of a separate fuel receipt. All recovered components remain blocked.

A Java 25 process check halted synthetic writers at the eighth reservation and after the eighth settlement. With the first reservation pinned, fresh JVMs retained the matching pending hold and rejected both pending and settled histories with a conflicting first tick. All nine file hashes across the three test directories and shared authority were unchanged. This tests process interruption on local storage, with no Paper world or power-loss simulation.

SWR v1 rosters retain their original 56-byte rows and check only identity and minimum revision. Opening them leaves the bytes untouched. Only explicit creation or a successful advance from independently trusted observations writes v2. Earlier readers cannot open v2. Back up the complete authority and checkpoint directories together before advancing. Opening an older SWE checkpoint does not rewrite it. Readers limited to SWE v1/v2 cannot read v3.

A Java 25 test halted a synthetic writer after provisioning 10 SW-EU. A new JVM kept that generator quarantined. A valid 20 SW-EU checkpoint with the same installation and revision failed recovery. Restoring the original test image restored the hold. Each recovery attempt left all five files unchanged. A separate Java 25 run halted with a pinned pending transfer. Fresh JVMs kept the pending image and a matching synthetic settlement blocked, rejected a settlement for another tick and preserved all five file hashes on each read. These tests exercise process interruption on local storage. Power loss and saved-world recovery still need separate tests.

For a bounded on-disk pin, the inactive `SlimeworksEnergyPins` worker uses a private trusted directory separate from checkpoints. Explicit provisioning requires a new directory and independent owner snapshots. Never recreate missing authority from checkpoints. The directory holds a permanent `owners.lock`, an `owners.swr` roster and its 32-byte SHA-256 digest in `active.pin`. Recovery reads the expected digest from disk under the same nonblocking lock used for updates and holds that lock through index construction.

An advance compares the expected path and digest under lock, checks every epoch and installation fingerprint, rejects lower revision floors and requires at least one higher floor. The caller must supply trusted, durable observations. No owners may be added, retired or moved by this operation.

For an advance, stop the writers and close their stores. Supply the dedicated checkpoint directory and independent observations for **all** owners, including unchanged ones. While holding the authority lock, the worker locks up to 32 components in epoch order, checks the old roster against each checkpoint and compares each current state with the proposed observation. A pending transfer and its quarantined restart form count as the same intent. A newer revision with matching balances cannot replace a conflicting or missing pinned transfer. SWR v1 can only prove the original identity and revision requirements.

A busy or missing owner, unexpected entry, staged file or nonempty fuel witness blocks the entire advance before staging. Preserve the evidence. Read-only quarantine can still inspect unresolved fuel records. A successful advance keeps all component locks through publication and readback. It does not reconcile fuel, release holds or prove physical delivery.

The worker forces fresh `next.swr` and `next.pin` files, then atomically replaces the roster followed by the pin, forcing the directory between replacements and again before readback. This mode replaces the prior pair in place and keeps no history. Back up the trusted directory and checkpoint set together while stopped.

An interrupted pair replacement can leave staging files or a mismatched digest. Either condition blocks recovery and further advances. Preserve the files for offline review. A failed write or force gives no receipt. Use storage with reliable file locking, atomic replacement and directory sync. Rolling back both trusted files together defeats this check. Live startup still needs authenticated ownership, coordination with durable physical receipts and an exclusive handoff after the pin lock is released.

A local Java 25 probe advanced a synthetic component to revision 2, halted the writer and recovered in a new JVM without passing a digest. The original owner remained blocked and all five files retained their hashes. A separate process holding the marker lock prevented access. JUnit also simulates interrupted replacements and competing writers. These checks do not measure power-loss durability or saved-world behavior.

A local Java 25 process test used two eight-transfer histories with identical final state and different first ticks. With the first reservation pinned, the conflicting advance failed and all seven files kept their hashes. The matching advance moved the floor from 1 to 16. After an abrupt process exit, another JVM recovered the hold with 12 SW-EU. A separate synthetic test advanced 32 components of 256 nodes each after eight rounds and recovered every hold. Neither test measures server tick time.

The worker locks up to 32 existing markers, verifies the canonical checkpoints against their epochs and revision floors, and checks the directory while holding all locks. Each epoch requires a regular `.lock` and `.swe` file and may have a regular `.pending` file. Unknown entries, busy owners, missing or invalid checkpoints, rollback, conflicting footprints and empty or oversized inventories abort recovery. Keep scheduling disabled on failure. Never fall back to an empty index.

Every listed component consumes a watch, including a ready checkpoint whose last acknowledgement may have been lost. The marker and staging contents remain untouched. Missing or damaged fuel evidence cannot authorize another debit. After safe handoff to the designated owner thread, the index refuses overlapping fuel and transfer requests by epoch, installation, occupied block and direct face connection. Independent components may share an empty boundary. Recovery issues no permits, replays no transactions and releases no holds.

While holding the checkpoint locks, the worker compares each nonempty fuel witness with its pending file and validates the receipt chain against the checkpoint. It reads at most 653 pending bytes and 652 witness bytes per component. Missing, torn, contradictory or unmirrored records leave the component blocked without a usable receipt. Historical SWF v1 records remain available through the separate inspection API.

The owner can compare a recovered debit or credit against the saved slot even with all 32 watches occupied. The permanent hold routes conflicting admissions and lifecycle notices to the temporary comparison. A nested comparison of the same epoch fails. Successful comparisons never release the hold. The receipt describes a startup snapshot and cannot establish later disk freshness. Keep the files under exclusive ownership throughout handoff and review.

A local Java 25 test created the roster before provisioning two components, then halted the writer after a pending transfer and a fuel intent. A separate process received the pinned digest, refused four overlapping proposals before any reader calls and admitted a separate owner. All six files retained their original hashes. The test used synthetic readers. Saved-world reconciliation and physical receipts remain required before releasing any hold.

### Completing an interrupted revision floor advance

Before an advance, stop writers and save the original roster bytes, its trusted pin and independently confirmed target states for every owner outside the working directories. Include unchanged owners. If publication stops, preserve the interrupted directories separately. Normal startup still refuses staged files.

A storage worker can call `SlimeworksEnergyPins.finishInterruptedAdvance` with that pin, the checkpoint directory, the original target states and the backed-up roster bytes. It requires the old active pin and a complete pending pin. Before the first rename the installed roster must match the backup and the staged roster must match the target. Between renames the installed roster must match the target and there must be no staged roster. After activation use ordinary locked recovery.

The worker reconstructs the SWR v2 target and checks the retained history of every checkpoint against the original floors under lock. Two histories that end at the same balance can still disagree about an earlier transfer. Missing history, sealed fuel, an open writer or any conflicting evidence prevents completion. The operation only finishes the remaining renames. Every component stays quarantined and no transfer runs again.

A local Java 25 test stopped an instrumented writer with 32 synthetic components before pending pin creation, after 13 bytes, after the complete write before force, after directory force and after the roster rename. Fresh processes refused the first two cases and completed the last three once, including another interruption during recovery. All 64 checkpoint and lock files kept their hashes. These tests cover process termination on local storage. Physical inventory saves and power loss remain unverified.

### Equal-priority rotation

At ticks 12, 18 and 24, taking the tick modulo three always selects the same first consumer. With three equal-priority consumers and power for just one per turn, that can leave the other two waiting indefinitely.

SWE v2 and v3 use the same rotation for new transfers. For each priority tier the scheduler and checkpoint writer independently rotate the stable installation order by the number of completed transfers in the component epoch. Each reservation and settlement pair advances the store revision twice, so integer division by two recovers this count after restart. The admission tick still governs replay protection. Skipped ticks, deferred discovery and pending reservations cannot advance the rotation. Every settled transfer counts, including capacitor charging. Standalone previews without a component retain tick ordering and confer no authority.

The regression uses a 20 SW-EU generator with a six-unit output limit and three consumers requesting five each. After initial creation and three store reopens, the paid order is A, B, C, A. Each turn includes a failed discovery first. This verifies rotation with stable peers and sufficient supply for one payment per turn. It does not guarantee equal energy shares under changing loads, scarce supply or higher-priority work.

Version 1 files replay with their original tick ordering. Opening a file leaves its bytes unchanged. Pending transfers stay quarantined. A fresh reservation after a v1 settlement includes that historical turn in v3. The first new turn after an older settlement uses the existing completed count and can repeat the previous payee. Tests use initial, pending and settled images from `87e9ce6d`. Older readers cannot open version 2. Keep a consistent backup of the test world and ledger before upgrading. Never roll back the ledger alone or reset the revision floor.

### Collecting shutdown results

Call `close()` on the owner thread before stopping the executor. Admission stops immediately. Closing revokes indexed work and claims jobs that have not started, so a delayed executor cannot replay them. It does not wait on the storage monitor or close caller-owned stores.

1. Retain any results from the last `tick`, including when a callback closes the scheduler. After the tick returns, call `drain()` on that owner. Each poll returns up to four more results. Schedule another poll while `remaining` is positive, even when the current list is empty. Never spin or wait on a server tick.
2. Queued components and initial jobs that never attempted storage return `DEFERRED`. Any attempted reservation or settlement job returns `FENCED`, including a cancelled settlement with a durable pending image. A late receipt stays attached for review. The drain never authorizes output, refunds or a new transfer.
3. When remaining reaches zero, finish shutting down the executor and release store locks on the storage worker. To check a late receipt, call `SlimeworksEnergyStore.verifySettlement` off-thread with the trusted directory, expected epoch and independent revision floor. It reopens and validates the checkpoint under exclusive ownership, then compares the final state and the receipt’s SHA-256 digest of the full retained history. A matching final balance alone is insufficient. Preserve mismatches and uncertain writes for review.
4. The drain exists only in memory. A stalled worker, timeout or process crash requires separate recovery from durable checkpoints. A pending checkpoint reopens quarantined. No automatic replay or clearance is implemented.

These are inactive logical ledger checks with synthetic readers. Native plugin disable, executor termination, durable handoff of unresolved owners and physical fuel or output reconciliation still require qualification.

### Coexistence dispenser ownership

In the isolated preview, the dispenser owns the charged head. Station shutdown, cable removal and server restart do not transfer ownership. The guard checks the configured world UUID and the presence of the charge marker even if the marker cannot be decoded. It runs independently of the generator queue and item switches. It adds no scheduled work, file operations or network traversal. Click collection, drag and player break checks inspect at most nine dispenser slots per event.

A player save and a chunk save can describe two copies of the same capacitor, or neither. The [save-order regression](coexistence.md#charged-capacitor-save-order-check) exercises refusal before transfer. Do not infer authority from a saved lore value or reconcile an older ambiguous transfer by editing the player's inventory. Portability still needs a durable ownership protocol and independent recovery evidence.

A Paper explosion can drop the contents without a player break. In the configured preview world, the listener examines only blocks in the damage list and checks chunk residency before reading a block type. It skips loot generation. The provisional per-event budget allows 4,096 entries and 64 dispenser inspections of up to nine slots each. The event remains cancelled if review fails. After a complete review the listener removes charged dispensers before Paper calculates drops and leaves other blocks eligible for damage. This does not bound the number of explosions per tick or protect against a later plugin rewriting the list.

Paper can suppress `InventoryMoveItemEvent`. The preview also intercepts [hopper searches](coexistence.md#hopper-lookup-and-chunk-reload) before a slot is chosen. A candidate in the configured world must be loaded. For an ordinary dispenser this costs at most nine slot reads, plus up to five in the sending block hopper for a push into an unmarked dispenser. The listener excludes the whole inventory on finding a marked head. It skips loot tables to avoid generating contents, keeps no block references between searches and never writes stock. The number of searches per tick still depends on hopper density.

### Independent save ownership in the coexistence lab

The [two-client handoff](coexistence.md#ordinary-stock-handoff) starts after the generator stops. The test covers one empty-to-occupied number-key swap. Charge remains ineligible. No conversion, network credit or delivery refund occurs.

1. With exclusive access, bind the operation UUID, world and coordinates, slots, player, arrival identity, direction, exact serialized stack and surrounding inventory images. The comparison limits the stack to 32 KiB and each context image to 256 KiB. The server stores the expected digest independently of the player and chunk saves. The tile holds a copy of the serialized stack as evidence. It is never available as a second inventory item.
2. Store distinct before stamps with both owners. Only after observing the exact vanilla exchange may the fixture mark the after images. An item change without its corresponding stamp blocks reconciliation. Missing or mismatched evidence cannot authorize a movement.
3. Compare the restored player, including the untouched inventory, armor, offhand and ender chest, and the loaded dispenser against the independent commitment. When both local images and stamps agree with the same phase, perform no write. When the confirmed phases differ, the saved player determines the outcome. Recheck both owners immediately before changing only the dispenser slot and tile stamp. Never reconstruct a stack from an expected count, rewrite a player inventory or replay a fuel credit.
4. Require matching phases on subsequent inspection. Unexpected items, an unavailable owner, a mismatched operation or a changed context require isolation. An empty slot is meaningful only after a positive read of the correct owner.

This protocol assumes the isolated harness controls all access until review. The digest detects disagreement with the original server record. It cannot authenticate arbitrary external changes or prove that a player has never spent a stack. The adapter and forced saves exist only in the disposable test harness. Live admission still needs a way to locate and guard every pending handoff before access, profile validation, claims and bounded online recovery without forced saves.

### Single-use server receipt

[CoexistenceTransferJournal](../src/main/java/com/wickidcow/slimeworks/CoexistenceTransferJournal.java) handles one operation in a dedicated directory. The test listener holds both owners while a worker writes and forces an 85-byte `transfer.intent` before allowing the click. It contains the format version, operation UUID, direction, commitment and checksum. It contains no inventory or redeemable energy. On restart the fixture reads that record directly, without a controller-supplied operation or digest.

A worker verifies the original bytes and exclusively creates and forces `transfer.claim`. This 118-byte record includes the original intent, the selected player phase and a checksum. Under a nonblocking file lock it compares the original intent again, appends the decision and forces the file. The worker reads both copies back. Only the first successful claimant can attempt a dispenser change, and only after another server-thread comparison of both owners. The player inventory stays untouched. All storage work addresses two fixed paths. There is no periodic scan or storage wait on the server thread.

A missing intent, torn write, busy lock, conflicting copy or unexpected physical state blocks settlement. After a claim, only the selected, already aligned phase can pass. A stop before the dispenser save can therefore leave stock unavailable for manual review. Never delete a claim to force another attempt. A checksum cannot detect coordinated rollback of the entire directory and both owners. The [crash results](coexistence.md#server-receipt-restart-tests) cover JVM stops with the filesystem intact.

### Dispenser custody during transfer recovery

The [single-site guard](../src/main/java/com/wickidcow/slimeworks/CoexistenceTransferGuard.java) reserves the dispenser by world UUID and block coordinates, including when it is empty or fully discharged. Only the two-client fixture registers it. On a recovery boot the fixture knows the lab site in advance and registers the guard before reading either receipt. The guard holds no inventory, world or chunk references.

Hopper lookups check the search address and any redirected candidate. The guard blocks moves through the reserved site, ejection from it, and insertion by an adjacent dropper facing it. The facing check reads only a loaded origin. Break, placement and entity changes at the site are denied. Explosion handlers filter the supplied target list in the reserved world and cancel lists above 4,096 entries. These checks perform no storage reads or periodic scans.

The fixture separately restricts the peer and the two viewers. Making the slot correct in memory no longer releases the peer. The fixture requires a decision read back on another boot and a matching physical result. A rolled-back dispenser after a correction stays quarantined, even when the two stamps would have allowed a first correction. The reservation lasts through fixture shutdown. Live use would require durable discovery before access, coordination with machine work, protection against other inventory writers and a safe release protocol for subsequent trades.

### Confirming a dispenser swap on the click tick

The [two-client adapter](../scripts/coexistence/duo/Handoff.java) previously waited until a fixed menu timeout to check for a transfer. A save during that delay could capture changed stock with old stamps. The adapter now arms a single `CoexistenceTransfer.PendingSwap` only from the original paired checkpoint for a number-key hotbar swap. It discards the attempt if another listener cancels the click.

Paper's `PlayerInventorySlotChangeEvent` provides the hotbar contents before and after the change. The first comparison consumes the attempt, even if it fails. It checks the click tick, player, slot, both event stacks, live hotbar, live dispenser, both original stamps and the complete context commitment. Only an exact exchange can write the two confirmation stamps. Menu closure and the lab's forced save happen separately. Neither can issue missing stamps. The timeout no longer authorizes a transfer.

The observation exists only in memory. A crash before confirmation, an intervening edit or a missing notification cannot grant an item on restart. The original journal checks still apply independently. The stamps are separate writes and a tick match does not prove durable storage. See [the connected results](coexistence.md#confirming-real-clicks-and-rejecting-late-cancellations).

### Authority for one dispenser correction

Only the [transfer journal](../src/main/java/com/wickidcow/slimeworks/CoexistenceTransferJournal.java) returned to the successful claimant of a split carries permission to attempt that particular slot correction. The permission exists in memory. The original journal, a decision for an already aligned pair and every journal reopened from disk carry none. The 85-byte intent and 118-byte decision formats are unchanged.

On the owning thread, `consumeCorrection` spends the permission before comparing the fresh operation, direction, commitment, stamps and both slots. A wrong thread, missing view, changed context or different split consumes the attempt without authorizing a write. Restoring old bytes cannot revive the attempt. The [fixture](../scripts/coexistence/duo/Handoff.java) also checks for viewers and verifies that any returning escrow fits and serializes back to the exact saved bytes. It compares the pair again immediately before changing the dispenser slot. The player inventory is never a recovery target.

This narrows the gap between a worker decision and its use. A conflict still needs review under continued custody. Restart can admit an aligned pair but cannot repeat the correction. This assumes the server thread controls physical writes and the adapter maintains exclusive custody. It adds no scheduled storage scan, chunk request or forced gameplay save. See [the stock controls](coexistence.md#full-storage-and-competing-writes) for the tested interleavings.

### Player custody during a split save

A dispenser lock alone cannot prevent spending stock that reappeared in the player's hotbar. Paper handles using an item on an entity separately from using it on a block. The [player listener](../src/main/java/com/wickidcow/slimeworks/CoexistenceTransferGuard.java) now denies entity use, armor stand manipulation and consumption alongside drops, pickups, hand swaps, block interactions and cross-world travel. The menu checks use the same pending-player predicate.

The [lab adapter](../scripts/coexistence/duo/Handoff.java) reserves the peer by UUID with the dispenser before the recovery login. It keeps that reservation through the first correction. Only a later boot validating the aligned pair against a previous durable decision releases the player. The dispenser remains reserved for the rest of the test. These checks run on events without polling storage or retaining a player session in the guard.

The [connected frame test](coexistence.md#item-frame-use-before-reconciliation) covers a specific path for spending a stale copy. It does not certify other plugins' inventory writes, player death, arbitrary entity behavior or live deployment. Enrollment remains confined to the disposable fixture.

### Identifying a transfer after restart

The [journal](../src/main/java/com/wickidcow/slimeworks/CoexistenceTransferJournal.java) already stores the operation, direction and a commitment covering the player, world, block, both slot indices, arrival marker, escrow and surrounding inventories. The lab previously supplied the direction and slot again on restart. It now reads the direction from the intent and tests exactly two candidates, output slot 1 and hardware slot 8, on the owning thread. Only the matching candidate can identify the route. Both views must be present with the required indices, operation and direction. This keeps the original receipt format.

The [adapter](../scripts/coexistence/duo/Handoff.java) still reserves a known player and site before login. It checks the loaded dispenser and player availability before constructing the candidates. It never searches chunks or disk for matching items. A missing or ambiguous match leaves both reservations in place before any claim. Identifying the slot confers no credit. The stamps, actual slots, durable decision and one-use correction checks still govern settlement.

The [controller](../scripts/coexistence/run.py) supplies the save order only for fault injection on the exchange boot. It compares the recovery evidence after each child exits. See [the connected route trials](coexistence.md#recovering-the-transfer-slot-from-the-receipt) for coverage and limitations.

### Death drops while a transfer is pending

A player can die with an unreviewed copy of a stack. Paper can spawn the drops without a player drop action. In the [two-client lab](../scripts/coexistence/README.md#death-during-a-split-save), the [custody listener](../src/main/java/com/wickidcow/slimeworks/CoexistenceTransferGuard.java) cancels an uncancelled player death at LOWEST priority only for the pending UUID. It caps the revive health at one point, leaves earlier cancellations alone and never edits the drop list, inventory or saved profile. The same reservation covers the gap between saves and the period before journal review. Only an aligned pair validated against a prior claim releases the player.

This guard has no live registration. A prolonged reservation could keep a player alive indefinitely. A live design needs isolation outside ordinary gameplay, including protection against other death handlers and a way to review unresolved claims. The delayed save calls and forced deaths belong only to disposable tests. No new game tick scan or forced gameplay save is involved.
