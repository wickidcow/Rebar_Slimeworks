# Powered machine architecture (planning stage)

Status: **internal pure-Java cycle planner implemented; no powered machine registered or available in the guide.** This is not a completed electricity system.

The pinned upstream Rebar tag 0.46.1-26.3 contains ElectricRebarBlock, SimpleElectricRebarBlock, ElectricityManager, and producer/consumer/connector node types. See [pinned API tree](https://github.com/pylonmc/rebar/tree/0.46.1-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/electricity) and [public architecture documentation](https://pylonmc.github.io/documentation/internals/electricity/). Investigate these APIs before selecting a network adapter; do not add Pylon or invent a parallel global network merely to start a machine. No assumptions about conversion between Rebar power units and Slimeworks recipe energy are encoded in the planner.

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

Five JUnit methods cover exact cost, one-step bound, blocked/starved progress, completed delivery retries, malformed state/overflow and exhaustive small-state transitions. These are proposed unit tests until exact-head CI succeeds. Neither this primitive nor the tests certify Rebar electrical behavior or a playable machine.
