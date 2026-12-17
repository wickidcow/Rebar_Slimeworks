# Cargo transactions — Core recovery protocol (not active)

**Current state, December 15, 2026:** an explicitly bounded, read-only `CargoTransferPlanner`, a read-only `CargoTransferFingerprint`, and a pure `CargoIntentJournal` protocol exist in draft PR #2. **There is no registered Cargo machine, transport network, scheduler, automatic item movement, persistent Cargo ownership store, or production transaction adapter.** The fact that a native fixture manually invokes the existing `ExternalInventoryCommit` on disposable test inventories is not live Cargo functionality.

## Immutable plan evidence

`CargoTransferPlanner.prepare` checks already-loaded ordinary storage containers, rejecting inappropriate slot-specialized inventories, native Output Chest ownership, any foreign tile PDC, powered-machine claims, locks, pending loot tables, unsupported chest halves, stale snapshots and unavailable/off-thread access. `revalidateBefore` reconstructs the exact source and destination proposal; `endpointsRemainAdmitted` checks endpoint eligibility without reading item slots and can be used between debit and credit. Neither is a durable lock or authorization by a real protection-plugin provider. Vanilla containers have no installation identity, so a replacement of the same material at the same coordinates can go undetected.

`CargoTransferFingerprint.capture` refuses stale plans or off-main-thread access, then hashes the world/coordinate/material endpoint stamps, capacity limits, exact item count/slot, and **all four full before/after inventory snapshots** using Paper `ItemStack.serializeAsBytes()`, including native PDC/data components. It revalidates after serialization to reject synchronous callback mutation. It has a **16 KiB maximum serialized item size, 512 KiB aggregate item-evidence limit, and at most 54 slots per snapshot**; oversized or inaccessible items return no digest rather than being accepted. This is one-shot inactive evidence generation, **not** a per-tick Cargo routine, item origin proof, signed hash, or permission grant.

## Bounded journal and crash stop

`CargoIntentJournal` is pure Java with no Bukkit, chunks, I/O, timers, or active caller. A state binds a canonical transaction UUID, two distinct installed owner UUIDs and coordinates in one world, a 32-byte plan fingerprint, a quantity of 1–64 and a strict reachable revision. Its binary form has schema v1, fixed fields, a **512-byte total cap** and SHA-256 checksum. The checksum detects accidental corruption but is not authentication; saved bytes alone are never an item or energy receipt.

| State | Revision | Intended next action |
|---|---:|---|
| `PREPARED` | 0 | No inventory write; explicitly persist first, then obtain CAS for beginning work. |
| `IN_FLIGHT` | 1 | Must be durably written before the **first** debit; block parallel transfers. |
| `QUARANTINED` | 1 | Uncertain debit/credit or restart; **stop and audit**, no automatic refund/retry. |
| `DELIVERED` | 2 | Terminal tombstone only after a true independent source-and-destination receipt and committed CAS. |
| `ABORTED` | 1 | Terminal cancellation only while prepared and **before** any write attempt. |

`readStopped` validates checksum, schema, full expected owner identities, reachable revision, and phase. It returns an in-memory quarantined view of saved `IN_FLIGHT` data without overwriting the original record. A mismatched owner, bad hash, unsupported schema/phase, truncation or invalid revision is an **error requiring evidence preservation**, not permission to restart fresh work.

`settle` is a **pure projection** from an explicitly supplied observation. Reusing a retained `IN_FLIGHT` value projects the same result twice. It **cannot** implement exactly-once delivery, issue a real transaction receipt, or prove disk durability by itself.

## Requirements before any live Cargo

1. Fresh native owner installation identities for both actual tiles; no adoption of ordinary/foreign-owned containers. Integrate owner-aware planning without weakening the existing exclusion checks.
2. A fully qualified durable record store that safely commits the exact initial plan evidence and atomically compares the entire prior journal revision. A bounded, file-backed single-writer checkpoint/CAS **reference adapter is now test-only**; it is not integrated with live ownership or inventories. The owning main/region thread must never block on unbounded synchronous disk I/O; design bounded persistence acknowledgements and backpressure.
3. A durable `IN_FLIGHT` acknowledgement **before** any inventory debit or credit, with collision prevention, real claim/provider checks, and exact after-write snapshots. Use the shared `ExternalInventoryCommit` only after safety adapters can prove ownership at every phase.
4. Authenticated independent actual debit-and-credit receipts and durable tombstones; do not treat caller-supplied boolean fields or an old in-memory ticket as storage authority.
5. Restart, chunk unload/reload, abort, blocked output, hopper, fire/explosion, permission, full inventory, mixed plugin, same-material replacement and sudden-kill tests. Ambiguous result means quarantine; never blindly return an input that may have produced an output.
6. Small, measurable per-owner-thread tick budgets; no chunk tickets, cargo graph scans, elapsed-time catch-up bursts, or item fingerprinting in an unbounded scheduled loop. Include representative busy-server MSPT/throughput profiling.

The still-broken upstream Rebar 0.47 storage and competing-consumer energy conservation is a separate release gate. Do not infer a working energy network from green Cargo unit tests. GPS, programmable Androids, real-client behavior and artwork qualification also remain unfinished. **Core completion precedes any addon development; the owner chooses the next addon.**

## Inactive atomic admission reference model

`CargoIntentLedger` is a bounded in-memory reference for a future durable store, not that store itself. One synchronized admission reserves both endpoint positions and both installation UUIDs irrespective of source/destination role. Full immutable state equality gates every transition; conflicting attempts leave both claims unchanged. Abort and modeled delivery release both claims but retain the transaction tombstone. Quarantine retains both claims and offers no recovery or retry. At the configured capacity (1–1024 records, including tombstones), the model refuses new work; it does not evict evidence or silently reuse IDs. No server thread calls it. The durable adapter must provide an equivalent atomic collision/CAS boundary, authenticated receipts, restart reconstruction, and a separately reviewed bounded tombstone retention policy. In-memory synchronization does not imply disk durability, distributed locking or a safe live transfer.

## Inactive file-backed checkpoint and crash preservation — December 15, 2026

`CargoIntentCheckpointStore` adds an **actual, test-only filesystem persistence reference** behind the existing bounded `CargoIntentLedger`; it is **not constructed by the live Slimeworks plugin**. It is more than an in-memory snapshot, but less than a gameplay-ready Cargo transaction engine.

On a dedicated non-server thread in a trusted local data directory, one successful reference-model transition makes a private ledger copy, encodes all retained records and terminal tombstones, writes a new uniquely-created `.staging` file, calls `FileChannel.force(true)`, atomically moves the staged file over the prior checkpoint, forces the containing directory, and **only then** installs the new in-memory ledger. A non-atomic rename fallback is forbidden. Each snapshot has a fixed version, recorded capacity, exact source/destination UUIDs and coordinates, individually checked `CargoIntentJournal` records, an outer SHA-256 corruption checksum and a **1 MiB file cap**. Record count is bounded to 1–1024; no tombstone eviction or periodic background compaction is allowed.

A persistent `.lock` file with an OS file lock excludes a second cooperating writer; it is never deleted automatically. A leftover `.staging` file, unsupported fsync/atomic move, I/O error, changed capacity, checksum failure, malformed schema, duplicate record or conflicting recovered ownership **blocks startup or further mutations** without erasing the original evidence. A write failure is permanently uncertain for that store instance: do not retry based on an old in-memory state.

On restart, a saved `IN_FLIGHT` journal is presented in memory as `QUARANTINED` while **the original, raw pending bytes remain on disk**. This requires manual review and stops **all** new writes through the adapter, even for unrelated endpoints. A previously committed `QUARANTINED` record retains both endpoint claims; committed `ABORTED` and `DELIVERED` tombstones survive restart but release their claims. Exact before/after states are compared, not just revision counters. A stale/invalid CAS result never rewrites the checkpoint.

**This is not cross-inventory crash atomicity.** Filesystem `force` and atomic replacement have filesystem/OS limits and do not sync Bukkit inventories, chunks, or Rebar electricity. The model still accepts caller-supplied observations; no independently authenticated physical debit/credit receipt exists. No live item escrow, installation provisioning, high-throughput persistence queue, Folia safe-region handoff or real player claim-plugin authorization has been implemented. The adapter's fsync path is blocking and must **never** be called on a live Paper/region tick thread. The existing Core release gates remain open; Core-only development continues, and addon selection belongs to the user after completion.
