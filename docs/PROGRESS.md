# Slimeworks implementation and verification status

New, independent Rebar addon. No deleted Rebar Slimefun implementation, old PRs, or prior test claims were imported. Original initial `LICENSE` and `README.md` are retained on `main`. PR #1 is a parallel foundation proposal; PR #2 is an unmerged gameplay candidate. These must be reconciled before merging either foundation and cannot be combined without resolving duplicate guide structures.

## Implemented in draft PR #2 (not yet a release)

- [x] Native Rebar plugin registration and `slimeworks:*` PDC item identity.
- [x] Rebar Guide > Slimeworks > Core / Addons > Slimeworks Core > the exact 20 core category pages in order.
- [x] Enhanced Crafting Table: 2-block multiblock recognition, one shaped Gold Pan recipe, server-owned dispenser inventory transaction planning, output preflight, single-thread commit and best-effort rollback if the inventory API throws.
- [x] Native Gold Pan and Sifted Ore item registration and gravel processing event path.
- [x] Separate multiblock and shaped-recipe presentation in guide.
- [x] Direct `Slimeworks-0.0.1.jar` build, GPL copyright notices, Java 25 CI tests and clean Paper 26.3 + Rebar 0.46.1-26.3 startup smoke test.
- [x] Pure Java tests for shaped matching, zero-ingredient recipe rejection, stacked recipes, full/blocked output, compatible stacking, corrupted inventory slots, invalid output amounts and no mutation of input snapshot.
- [x] Shaped recipe specification supports exact positive **per-slot ingredient amounts**. The planner rejects an insufficient quantity without mutating any item and distinguishes it from invalid item identity; no additional gameplay recipes are registered until implemented and verified. JUnit tests cover quantity-specific consumption and no-partial-operation behavior; exact-head CI pending.
- [x] Pure drop-roll mapping with exact Gold Pan 40/35/20/5 percent boundaries and deterministic 100-roll tests (does not claim measured live RNG distribution).

## Verified

- [x] Java 25 compilation and initial JUnit tests passed on PR #2 commit `e633c54`: GitHub Actions run [47460057967](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47460057967).
- [x] Initial plugin started and stopped cleanly on Paper 26.3 build 273 with Rebar 0.46.1-26.3 on the same run. This verifies **server startup only**, NOT a client or actual gameplay.

## Still required before labeling gameplay verified

- [x] Planner and Gold Pan tests, packaging and startup passed on commit `5cb1bd89` ([47460981151](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47460981151)).
- [x] Isolated native Paper/Rebar harness passed for real dispenser + dropper blocks, Gold Pan PDC output, stacks, repeated calls, modified metadata and blocked slots on commit `9d6eafcf` ([run 47462225053](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47462225053)). No player event or hopper scheduling asserted.
- [x] Static resource-pack integrity checker and synthetic fixture tests passed at commit `467e8147` ([run 47462746974](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47462746974)). Owner-provided CSV/ZIP also passed full offline integrity checks separately; no in-client rendering is claimed.
- [x] Native two-boot fixture passed: authentic Gold Pan identity, quantity and dispenser structure persisted through a clean Paper server restart (commit `37c83842`, [run 47463255609](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47463255609)). Forced chunk unload remains separately unverified.
- [ ] Synthetic PlayerInteractEvent test fixture (proxy player, NOT a real client) covers denied interaction, missing permission, offhand, left-click, allowed craft, repeated click, cosmetic lookalike, and a real Bukkit BlockBreakEvent cancellation listener. Await exact-head CI.
- [ ] Registered Rebar guide topology native probe for one root entry, Core/Addons selection, requested 20-category order, only two first-milestone native item schemas, no planned addon content. Await exact-head CI.
- [ ] Minecraft client can navigate all pages, return/back to correct page and read 3x3 recipe.
- [ ] One native Paper-server hopper extraction test: craft a genuine Slimeworks Gold Pan, let a vanilla hopper move it into a chest in a **temporarily force-loaded CI chunk**, and assert exactly one matching PDC-authenticated item exists across all three containers. Await exact-head CI; no chunk loading is added to the production plugin.
- [ ] Real player-driven dispenser crafting, rapid interactions, hoppers and concurrent inventory access (beyond the synthetic test-only Player proxy and native server transaction harness).
- [ ] Cancellation by claim/protection plugins; denied Gold Pan gravel breaks do not drop items.
- [ ] Machine persistence/restart and chunk unload/reload.
- [ ] Resource-pack Gold Pan and Sifted Ore textures/model render correctly on a Minecraft 26.3 client.
- [ ] Third-party resource pack art rights cleared for distribution.
- [ ] Exactly two release assets (JAR directly and ZIP separately) on a **future** GitHub Release.
- [ ] PR #1 / PR #2 guide and build scaffolding integrated without duplicate root pages.

## Planned next core work

- Output Chest following proof of safe dispenser crafting.
- Ore Washer and its authentic Sifted Ore processing.
- Remaining Slimefun Legacy core before Infinity Expansion 2, Supreme, Fast Machines.

No performance claims beyond click-only bounded work (9 slots, no server-wide tick scans). Do not claim anti-duplication is impossible without more real-world testing.
