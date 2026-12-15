# Powered machine architecture (planning stage)

Status: **internal pure-Java cycle planner, versioned work journal and constant-space tick budget implemented; no powered machine registered, connected to Rebar electricity or available in the guide.** This is not a completed electricity system.

The current pinned runtime is upstream **Rebar 0.47.0-26.3**. It exposes ElectricRebarBlock, SimpleElectricRebarBlock, ElectricityManager, and producer/consumer/connector node types. See [0.47 API tree](https://github.com/pylonmc/rebar/tree/0.47.0-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/electricity) and [public architecture documentation](https://pylonmc.github.io/documentation/internals/electricity/). No Pylon runtime, parallel global electricity network or guessed conversion between watts, per-tick supply and Slimeworks recipe energy is permitted.

## Implemented primitive

`PoweredCycle` is immutable, accepts positive step counts and energy per step, and bounds the total recipe cost to a signed long. A call proposes at most one step, with an exact energy debit. Output blockage and inadequate energy leave progress and debit unchanged. A completed cycle returns a zero-debit delivery-ready proposal when output is available. No Bukkit state, events, scheduler, registry, inventory or disk writes are involved. This policy pauses work when output is blocked even before the final step; historical parity and balancing are not yet established.

## Integration gates (planned, not implemented)

1. Verify the pinned Rebar API energy allocation semantics and lifecycle in native tests; decide and document units, rates and bounded network behavior before implementing the adapter.
2. Implement one mapped generator/storage/consumer path using actual owner assets and public observable gameplay. No inert machine items or guide placeholders.
3. Keep authoritative recipe identity, reserved ingredients, progress, schema and pending output in native versioned state. Reject malformed or unknown states without silently resetting, refunding or migrating. The pure cycle is not a persistence format.
4. Only advance after a matching energy debit is actually committed, on the owning server thread. Repeated plans are not unique tokens; callers must prevent replay or stale-plan adoption. Do not independently debit a second energy source.
5. Keep completed work pending until the existing inventory transaction path delivers exactly once. Recheck capacity and state immediately before credit. Do not reroll output or return reserved input after successful delivery. Document clean restart versus abrupt crash guarantees separately.
6. Admission and processing must be bounded; no world scans, forced chunk loads, unbounded backlog or elapsed-time catch-up bursts. Test unload, shutdown, backpressure, invalid state, hopper interaction, and real server profiling before claiming readiness.

## Verification

Five JUnit methods cover exact cost, one-step bound, blocked/starved progress, completed delivery retries, malformed state/overflow and exhaustive small-state transitions. All five JUnit methods passed in [run 47650000487](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47650000487) at `a3602f74`. Neither this primitive nor the tests certify Rebar electrical behavior or a playable machine.

## Pinned Rebar API characterization — December 6, 2026

Source inspection of [consumer nodes](https://github.com/pylonmc/rebar/blob/0.46.1-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/electricity/nodes/ElectricConsumerNode.kt), [producer nodes](https://github.com/pylonmc/rebar/blob/0.46.1-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/electricity/nodes/ElectricProducerNode.kt), and [network ticks](https://github.com/pylonmc/rebar/blob/0.46.1-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/electricity/ElectricNetwork.kt) establishes that demand/supply properties are watts, the producer callback receives a tick-interval-adjusted quantity, and consumer powered state is an allocation flag, not a consumable energy receipt. Allocation may be cached; a consumer callback is not a per-tick receipt. The default interval in the pinned Rebar config is five Minecraft ticks. Do not advance a machine merely because a previously observed flag is true.

A further source-level concern is that the acceptor receives a scaled offer but its return is subtracted from an unscaled surplus before producer debit scaling. Storage accounting must be characterized before selecting a unit conversion; do not compensate by inventing a second network. Failed nonzero consumer allocations also need separate multi-consumer conservation tests. The upstream graph has its own network-wide routing cost, which must be profiled rather than described as bounded by Slimeworks' local planner.

A new CI-only fixture, `ElectricityNativeChecks`, registers and removes two disposable producer/load pairs on the Paper main thread, manually ticks only their individual networks, asserts producer debits for funded, zero-supply, restored and disconnected consumer cases, and logs a bounded one-shot partial storage acceptance versus producer debit. A mismatch is explicitly reported as a storage integration blocker. The diagnostic does **not** assert storage conservation or certify that storage works. It intentionally leaves production untouched; exact-head CI and the numeric observation are recorded below. No deprecated global tick/clear API, global scheduler override, block placements, force-loads or new runtime dependency.

### Confirmed storage blocker and competing-load characterization

[Exact-head CI 47655150615](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47655150615) at `bd93f9a6` passed the consumer fixture, full native two-boot suite, build and staging. Its storage log is `interval=5 offered=5.0 accepted=1.0 producerDebit=0.25 conserved=false`. The bounded acceptor credited 1 unit while the producer was debited 0.25; storage is **blocked**, not verified. Do not register generators/storage/consumers as a production network until conservation is resolved. A green diagnostic does not remove this gate.

The pinned network source also subtracts partial allocations from producer surplus before knowing whether a consumer is fully funded. Add a separate native fixture with a 20 W source and 10 W / 15 W loads, including two consecutive ticks to characterize cached allocation, fully funded 25 W recovery and zero-supply transitions. Compare actual debit to the fully funded load's 10 W times the tick interval; log mismatches rather than enshrine the defect in an assertion. Exact-head results pending. No production adapter, custom energy conversion, parallel global network or platform upgrade is introduced. A safe adapter needs proven conservation for both cases (or a verified upstream fix), and a real per-step allocation/commit contract rather than a cached Boolean.

### Competing loads confirmed; mixed load/storage regression

[Exact-head CI 47660948009](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47660948009) at `7f651053` completed successfully, including the full native suite, pack integrity and both direct artifact uploads. Both the first and cached competing-load ticks logged `expected=2.5 producerDebit=5.0 conserved=false` (five Minecraft ticks; 20 W supply, 10 W funded load, 15 W rejected load). The producer loses twice the energy delivered to the funded load. Fully funded 25 W and zero-supply transitions passed. This is a second confirmed upstream integration blocker, distinct from the storage over-credit. Do not treat diagnostic success as conservation success.

The next CI-only fixture combines a 20 W producer, a funded 10 W consumer and a bounded partial storage acceptor on one disposable network. At the pinned default interval, a conserving implementation should offer 2.5 units to storage after funding the load, accept 1.0, and debit the producer 3.5 in total. The fixture records the residual and conservation independently; the new result is pending. No production machine or energy conversion is registered. Resolve these accounting issues in a verified upstream API before a playable electrical integration, and continue unrelated core gameplay without depending on this network meanwhile.

## Rebar 0.47 conservation gate and independent bounded work primitives — December 14, 2026

The upstream 0.47 source was rechecked against `ElectricNetwork.tick()`, `distributePowerToConsumers()` and `distributePowerToAcceptors()`. The competing-load allocation still debits producers for a consumer that remains unfunded, while an acceptor callback's interval-scaled accepted quantity is subtracted directly from an unscaled power surplus. The exact Rebar 0.47 native Paper log from the green [CI run 49441241390](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/49441241390) confirms:

- Partial storage: `interval=5 offered=5.0 accepted=1.0 producerDebit=0.25 conserved=false`.
- Competing consumers: both sampled ticks log `expected=2.5 producerDebit=5.0 conserved=false`.

These observations are blocking **playable electricity**, not a reason to mark a green build as a working generator or storage system. Do not add a Rebar consumer/producer adapter or use `ElectricConsumerNode.isPowered` as an energy debit receipt. Resolve or verify upstream conservation before activation.

Two original **pure-Java internal foundations** are provided, intentionally unused by production gameplay:

1. `PoweredWorkJournal` has schema version 1, a canonical UUID reservation, exact `slimeworks:` recipe ID, immutable progress/revision and strict phase invariants. It gives one-step `DEBIT_PENDING` and one-shot `CREDIT_PENDING` proposals. The future owning-thread adapter must persist the pending state **before** touching energy or inventories, obtain an authentic committed debit/credit receipt, then compare-and-swap the expected revision before adopting the confirmed state. Uncertain in-flight steps or delivery restored from a snapshot become `QUARANTINED`; unknown versions, malformed IDs, impossible progress, and ticket replays are rejected. A delivered work ID remains a tombstone, not a new item source. This does **not** persist data itself or guarantee crash-atomic delivery.
2. `PoweredTickBudget` admits at most the configured 1–4096 operations on a caller-supplied monotonically advancing tick. It uses constant space and keeps no machine map, backlog, elapsed-time catch-up or repeating task; stale ticks are rejected. The future adapter must choose an appropriate per-owner-thread budget; the class makes no Folia support claim.

Seven focused JUnit regression tests cover exact one-step energy receipts, stale/duplicate confirmation rejection, blocked output, starved work, uncertain crash/restart quarantine, strict schema and reservation admission, bounded exhaustive progress cases, per-tick work caps and time reversal. A lightweight independent Java 21 syntax/behavior check passed locally before staging, but actual Java 25 GitHub Actions and native Paper/Rebar compatibility remain the exact-head verification gate.

**Remaining integration requirements:** an authoritative versioned reservation of exact input/output stacks and PDC item identities, a real persistent compare-and-swap storage adapter tied to native block/chunk lifecycle, an upstream-conserving Rebar energy receipt API, and the already-tested `ExternalInventoryCommit` delivery path. On failure, never automatically recreate reserved inputs or blindly refund a possibly credited output. These two primitives alone are neither a working machine nor a guarantee of no dupes or zero MSPT.
