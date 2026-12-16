# Slimeworks Core: completion and addon handoff gates

**Scope:** the independent `wickidcow/Rebar_Slimeworks` Core implementation on native Rebar. This checklist overrides any earlier proposal to start InfinityExpansion2, Supreme or FastMachines automatically after a first playable milestone. **Do not implement any addon until Core is finished and the owner chooses which addon is next.** The owner—not a prior task prompt or commit order—will make that selection.

## Progress classes

- **Implemented** means runnable in the draft branch with authentic `slimeworks:*` registration, recipes and mechanics.
- **Verified** means exact-source successful build/native Paper+Rebar checks; live multiplayer/client/protection checks must be reported separately.
- **Experimental** means opt-in/test-only. It does **not** count as finished.
- **Planned** means no runnable machine/content is registered. Models or static rosters do not count as gameplay.

## Owner-directed build order — infrastructure before items

Build and validate the **shared Core dependencies first**: energy network accounting and receipt safety on the supported Rebar runtime; durable machine and Cargo ownership/intent/recovery; bounded transfer, GPS and Android execution infrastructure; native resource-pack/key and guide contracts; and anti-dupe/protection/lifecycle performance gates. Then complete the actual Core item, generator, machine, cargo, GPS and Android mechanics and their authentic recipes. Finish connected-player, load, restart and release validation last. Do not activate dependent items before their foundations pass, invent a second electricity network, or begin any addon without the owner's explicit choice after Core publication.

## Core completion requirements

- [x] Original Slimeworks namespace and identity separation from Slimefun/Legacy. No automatic migration, aliases or player-world modifications.
- [x] One native Rebar guide with all 20 ordered Core categories and `/slimeworks open_guide` / `/sw open_guide` shortcuts; only implemented content is selectable.
- [x] A substantial native manual Core gameplay path: crafting/multiblocks, resource processing, output chests, tools, foods, talismans, equipment and 24 Rainbow block families. Current behavior and limitations are documented in `docs/PROGRESS.md`.
- [x] Existing Paper 26.3 / Rebar 0.47 CI uses direct installable JAR and standalone resource pack. CI-native inventories, restarts and synthetic events are **not** an actual client qualification.
- [ ] Complete and verify all intended Core mechanics in the **Energy and Electricity**, **Cargo Management**, **GPS Based Machines** and **Programmable Androids** categories. Read-only transfer planners, work journals, UI placeholders and artwork do not satisfy this gate. An inactive Cargo intent journal, exact native-item evidence fingerprint, two-endpoint CAS model and bounded fsynced file-checkpoint reference now exist. The checkpoint persists **test-only intent evidence**, not authoritative Bukkit inventory changes; no playable Cargo transfer or independently verified receipt exists. The inactive Cargo planner currently refuses specialized-slot inventories, foreign-owned block PDC, vanilla locks and attached loot tables, and supplies read-only snapshot/endpoint revalidation for future transactions (lock/loot exact-head CI pending); no live Cargo throughput or durable receipt exists.
- [ ] Verify producer, consumer, storage, and mixed-load energy conservation in the actual supported upstream Rebar runtime. An inactive seven-case numeric prerequisite is now provided; a recorded gate does NOT demonstrate conservation or authorize power. Rebar 0.47 native probes documented under `docs/POWERED-MACHINES.md` show mismatches; do not enable power on a cached `isPowered` flag or invent a second electricity network.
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
