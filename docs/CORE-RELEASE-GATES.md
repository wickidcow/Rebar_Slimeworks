# Slimeworks Core: completion and addon handoff gates

**Scope:** the independent `wickidcow/Rebar_Slimeworks` Core implementation on native Rebar. This checklist overrides any earlier proposal to start InfinityExpansion2, Supreme or FastMachines automatically after a first playable milestone. **Do not implement any addon until Core is finished and the owner chooses which addon is next.** The owner—not a prior task prompt or commit order—will make that selection.

## Progress classes

- **Implemented** means runnable in the draft branch with authentic `slimeworks:*` registration, recipes and mechanics.
- **Verified** means exact-source successful build/native Paper+Rebar checks; live multiplayer/client/protection checks must be reported separately.
- **Experimental** means opt-in/test-only. It does **not** count as finished.
- **Planned** means no runnable machine/content is registered. Models or static rosters do not count as gameplay.

## Owner-directed build order — infrastructure before items

Build and validate **Slimeworks' OWN independent electricity infrastructure first**, following Slimefun-style generator → energy cable → capacitor → powered machine gameplay, written as original code. Rebar remains the item/guide framework, **not our electricity provider**. Use integer SW-EU, bounded loaded topology and scheduler work, protected installation identities, durable energy debit/credit acknowledgments and crash reconciliation. Then finish Cargo, GPS and Android infrastructure and complete all real Core items, machines, generators, native recipes, models, guide content and gameplay testing. AC/DC-like adapters to other power types are FUTURE optional work, not part of initial Core. Do not start any addon until Core is genuinely qualified/published and the owner chooses.

## Core completion requirements

- [x] Original Slimeworks namespace and identity separation from Slimefun/Legacy. No automatic migration, aliases or player-world modifications.
- [x] One native Rebar guide with all 20 ordered Core categories and `/slimeworks open_guide` / `/sw open_guide` shortcuts; only implemented content is selectable.
- [x] A substantial native manual Core gameplay path: crafting/multiblocks, resource processing, output chests, tools, foods, talismans, equipment and 24 Rainbow block families. Current behavior and limitations are documented in `docs/PROGRESS.md`.
- [x] Existing Paper 26.3 / Rebar 0.47 CI uses direct installable JAR and standalone resource pack. CI-native inventories, restarts and synthetic events are **not** an actual client qualification.
- [ ] Complete and verify all intended Core mechanics in the **Energy and Electricity**, **Cargo Management**, **GPS Based Machines** and **Programmable Androids** categories. Slimeworks Energy and Electricity must be independent of Rebar power. Read-only transfer planners, work journals, UI placeholders and artwork do not satisfy this gate. An inactive Cargo intent journal, exact native-item evidence fingerprint, two-endpoint CAS model and bounded fsynced file-checkpoint reference now exist. The checkpoint persists **test-only intent evidence**, not authoritative Bukkit inventory changes; no playable Cargo transfer or independently verified receipt exists. The inactive Cargo planner currently refuses specialized-slot inventories, foreign-owned block PDC, vanilla locks and attached loot tables, and supplies read-only snapshot/endpoint revalidation for future transactions (lock/loot exact-head CI pending); no live Cargo throughput or durable receipt exists.
- [ ] Implement and verify the **independent Slimeworks electricity network** in real loaded worlds: generator fuel production, face-connected energy cables, capacitor storage/transfer, complete powered-machine demand, native owner tokens, exact integer SW-EU conservation, durable energy receipts and bounded heavy-server work. The planner, bounded topology reader and idle dispenser checks use synthetic balances. **No live energy node, consumer or machine receipt is registered yet.** Rebar 0.47 power accounting is historical research, **not a Slimeworks electricity dependency**. No AC/DC adapters before Core. See [electricity design](SLIMEWORKS-ELECTRICITY.md).
- [ ] Make machine/cargo item ownership crash-safe: durable prepared intent, authoritative revisions/CAS, exact before/after item evidence, permission/claim admission, chunk unload/reload and shutdown recovery, bounded processing and safe reconciliation of uncertain outcomes. No blind rollback/refund of a possibly credited output.
- [ ] Run genuine connected-player gameplay, Rebar guide navigation, item consumption, Soulbound death/respawn, hoppers and protection-plugin integration, including rapid and denied interactions.
- [ ] Verify supported client rendering and pack behavior, Bedrock/Geyser claims separately, and review every redistributed artwork license/attribution.
- [ ] Verify server compatibility for officially supported stable Paper/Rebar/Java versions and explicitly qualify Paper forks, Folia and 26.4 if support is claimed. Do not silently widen version requirements.
- [ ] Capture repeatable representative busy-server MSPT/TPS benchmarks, including many loaded machines, cargo/storage topology, item throughput and chunk churn; ensure no unbounded scans, forced loads, catch-up bursts or dupe pathways.
- [ ] Consolidate and review the final integration PR, classify each remaining risk, confirm **all exact-head release CI**, ensure fully reproducible and matching **two direct files only**: `Slimeworks-0.0.1.jar` and `SlimeworksResourcepack.zip` (version may be bumped after review).
- [ ] Publish Core when the above gates have actually passed. Then report Core completion and the addon candidates, and **wait for the owner's explicit selection** before any addon development.

## Work policy

Continue coherent, reviewable Core tasks on the existing integration PR; inspect the current GitHub head before every write, use optimistic commits without force pushes, and avoid cancelling expensive ongoing CI through overlapping edits. Respect live server data and original Slimefun Legacy as separate projects. The hourly Slimeworks development schedule is Core-only. **A successful planner or test-only prototype is progress, not a production-ready Cargo, electricity, GPS or Android system.**

Progress in this file should follow real GitHub evidence; it must never turn a pending, stale or synthetic test into a passed connected-player or production claim.

### Current staged hardware boundary (December 15, 2026)

The existing draft contains eight craftable but deliberately non-placeable energy hardware items. Their staged recipe pages do not satisfy the functional electricity or guide-completion gates. No additional inert hardware is authorized. The translation fix and pure tick journal at `fe520a4` passed the [Java 25 build and native smoke](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/49703749050) and [rainbow restart check](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/49703749045). The checkpoint baseline at `0e6497ac` also passed the [Java 25 build and smoke on retry](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/49711267839) and [rainbow restart check](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/49711267518). Those jobs predate the Paper idle tile reader.

### Experimental energy storage

The isolated [SW-EU checkpoint writer](SLIMEWORKS-ELECTRICITY.md#single-component-checkpoint) covers logical buffer accounting and interrupted transfers. It has no live registration. Keep physical electricity blocked until a trusted owner binds each installation to one epoch, coordinates fuel and machine receipts with recovery, rechecks chunk and claim ownership, and passes native restart, multiplayer and heavy-server tests. The reference writer performs blocking disk operations and must stay off server tick threads.

The [idle tile check](SLIMEWORKS-ELECTRICITY.md#paper-idle-tile-check) adds an experimental loaded-world reader and one required recheck after a logical reservation. Its test carriers use synthetic energy and an injected authorization policy. The [reservation invalidation protocol](SLIMEWORKS-ELECTRICITY.md#revoking-a-reservation-during-settlement) lets an owner veto publication during disk work. The [Paper lifecycle fixture](SLIMEWORKS-ELECTRICITY.md#reservation-lifecycle-events) routes synthetic unload, break and placement events through a temporary listener. The [shared reservation index](SLIMEWORKS-ELECTRICITY.md#shared-reservation-index) limits outstanding watches and routes overlapping boundaries. Concurrent component tests use synthetic readers and real checkpoint files. Neither fixture exercises a real unload during a write. Production event tracking, ownership through the final write, physical fuel and output accounting, busy or claimed machines and player-driven load tests remain unverified.
