# Slimeworks implementation and verification status

New, independent Rebar addon. No deleted Rebar Slimefun implementation, old PRs, or prior test claims were imported. Original initial `LICENSE` and `README.md` are retained on `main`. PR #1 is a parallel foundation proposal; PR #2 is an unmerged gameplay candidate. These must be reconciled before merging either foundation and cannot be combined without resolving duplicate guide structures.

## Implemented in draft PR #2 (not yet a release)

- [x] Native Rebar plugin registration and `slimeworks:*` PDC item identity.
- [x] Rebar Guide > Slimeworks > **Core / Addons > Slimeworks Core > 20 ordered categories** per current project specification. Only Core is selectable until addons have implemented gameplay. Back in top-row slot 2 and Search in slot 8 remain native Rebar navigation. Updated topology tests; new head CI pending.
- [x] Enhanced Crafting Table: 2-block multiblock recognition, one shaped Gold Pan recipe, server-owned dispenser inventory transaction planning, output preflight, single-thread commit and best-effort rollback if the inventory API throws.
- [x] Follow-up AlbionMC usability report: when ingredients remain stacked, an authentic pre-existing Gold Pan in **one otherwise empty recipe slot** can merge another crafted result without manual extraction. Full output stacks, spoofed items, wrong-slot outputs and multiple existing result stacks fail closed. One click consumes one recipe set. Automated Java + native real-dispenser regression tests passed on `217b2c82` ([CI 47473021838](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47473021838)).
- [x] Native Gold Pan and Sifted Ore item registration and gravel processing event path.
- [x] Separate multiblock and shaped-recipe presentation in guide.
- [x] Shared recipe-view layout extended to a nine-slot (3×3) possible-output panel, with primary result centered and gray placeholders for unused outputs. Processing arrow moved one cell left; linked multiblock station icon at bottom row immediately left of instructions in bottom-right. Java and native regression tests cover all five recipe styles and nine result slots (exact-head CI pending).
- [x] Direct `Slimeworks-0.0.1.jar` build, GPL copyright notices, Java 25 CI tests and clean Paper 26.3 + Rebar 0.46.1-26.3 startup smoke test.
- [x] Pure Java tests for shaped matching, zero-ingredient recipe rejection, stacked recipes, full/blocked output, compatible stacking, corrupted inventory slots, invalid output amounts and no mutation of input snapshot.
- [x] Shaped recipe specification supports exact positive **per-slot ingredient amounts**. The planner rejects an insufficient quantity without mutating any item and distinguishes it from invalid item identity; no additional gameplay recipes are registered until implemented and verified. JUnit tests cover quantity-specific consumption and no-partial-operation behavior; verified on [CI 47466173433](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47466173433) (commit `274301f0`).
- [x] Pure drop-roll mapping with exact Gold Pan 40/35/20/5 percent boundaries and deterministic 100-roll tests (does not claim measured live RNG distribution).

- [x] Empty or incomplete dispenser diagnostics are null-safe and report the first missing ingredient even when a legitimate output is present; synthetic event regressions added, CI pending.

## Verified

- [x] Java 25 compilation and initial JUnit tests passed on PR #2 commit `e633c54`: GitHub Actions run [47460057967](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47460057967).
- [x] Initial plugin started and stopped cleanly on Paper 26.3 build 273 with Rebar 0.46.1-26.3 on the same run. This verifies **server startup only**, NOT a client or actual gameplay.

## Still required before labeling gameplay verified

- [x] Planner and Gold Pan tests, packaging and startup passed on commit `5cb1bd89` ([47460981151](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47460981151)).
- [x] Isolated native Paper/Rebar harness passed for real dispenser + dropper blocks, Gold Pan PDC output, stacks, repeated calls, modified metadata and blocked slots on commit `9d6eafcf` ([run 47462225053](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47462225053)). No player event or hopper scheduling asserted.
- [x] Static resource-pack integrity checker and synthetic fixture tests passed at commit `467e8147` ([run 47462746974](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47462746974)). Owner-provided CSV/ZIP also passed full offline integrity checks separately; no in-client rendering is claimed.
- [x] Native two-boot fixture passed: authentic Gold Pan identity, quantity and dispenser structure persisted through a clean Paper server restart (commit `37c83842`, [run 47463255609](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47463255609)). Forced chunk unload remains separately unverified.
- [x] Synthetic PlayerInteractEvent fixture (proxy Player, NOT a connected client) exercised denied interaction, no permission, offhand/left-click, valid craft, repeated click, cosmetic lookalikes, and a real Bukkit BlockBreakEvent cancellation listener on [CI 47465436728](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47465436728).
- [x] Registered Rebar guide topology probe passed: one root entry, Core/Addons selection, exact 20 category order, only two first-milestone native item schemas, zero functional addon placeholders on [CI 47465712012](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47465712012).
- [ ] Gold Pan held-item interaction denial, successful real gravel removal, exactly one documented reward entity, and rejection of a repeated click on the consumed block (new synthetic-player native regression; exact-head CI pending). This does not verify connected clients or empirical drop odds.
- [ ] Minecraft client can navigate all pages, return/back to correct page and read 3x3 recipe.
- [x] A **real vanilla hopper** transferred one crafted Slimeworks Gold Pan into a chest in a **temporarily force-loaded disposable CI chunk**; exactly one PDC-authenticated output survived with no loss/dupe on [CI 47466439134](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47466439134), commit `1ff99024`. The test removed its forced chunk flag; the production plugin never force-loads chunks.
- [ ] Real player-driven dispenser crafting, rapid interactions, hoppers and concurrent inventory access (beyond the synthetic test-only Player proxy and native server transaction harness).
- [ ] Cancellation by claim/protection plugins; denied Gold Pan gravel breaks do not drop items.
- [x] Authentic item PDC, stack amount and multiblock structure survived a **clean full Paper restart**, verified in [CI 47463255609](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47463255609).
- [ ] Standalone unload/reload of a chunk while the server remains running; previous forced synchronous unload returned false, so it was replaced by full restart testing.
- [ ] Resource-pack Gold Pan and Sifted Ore textures/model render correctly on a Minecraft 26.3 client.
- [ ] Third-party resource pack art rights cleared for distribution.
- [ ] Exactly two release assets (JAR directly and ZIP separately) on a **future** GitHub Release.
- [ ] PR #1 / PR #2 guide and build scaffolding integrated without duplicate root pages.

## New metal-processing milestone — source implemented, CI pending

- [x] Native 9-metal catalog using the owner's exact corrected-resource-pack IDs: Iron, Gold, Copper, Tin, Silver, Aluminum, Lead, Zinc, Magnesium Dust. Their 8 custom Ingot outputs are registered; Iron Dust yields vanilla Iron Ingot. Gold Dust yields native 4-Carat Gold. No fake model-only item identities.
- [x] Event-only **Ore Washer**: Cauldron below wooden Fence below Dispenser. Click Fence; one authentic Sifted Ore becomes one uniformly selected native Metal Dust. Native Output Chests route results after capacity preflight.
- [x] Event-only **Smeltery**: Nether Brick Fence above Dispenser, 2 opposite Nether Bricks, Fire below Dispenser. Click Fence; one authentic native dust becomes its matching ingot. No alloy recipe is claimed complete.
- [x] Shared 9-slot one-input processor validates both inventories and capacity first, commits synchronously, and attempts rollback on Bukkit API write failures. No repeating server scans/tick jobs or forced chunk loading.
- [x] Slimeworks Guide adds Ore Washer and Smeltery under Basic Machines, and Dusts / Ingots subcategories under Resources. All metal pages use the same green-framed recipe renderer and nine-slot output view.
- [x] JUnit resource-ID and roll-boundary checks, plus a CI-only Paper/Rebar test for all nine dust and ingot outputs, fake items, full inventories, machine structure, and Output Chest routing.
- [x] **Exact-head CI validated:** [run 47478427446](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47478427446) PASSED on `c94ec38e` with Java 25/JUnit, full corrected pack + 565 mapping rows, native Paper 26.3/Rebar 0.46.1-26.3 washer (all 9 dusts), Smeltery (all 9 ingots), Output Chest capacity/identity, guide, real dispenser/hopper and 2 successful server starts with PDC persistence. The prior run 47477913078 failed on an outdated startup-log assertion; that and a synthetic-player inventory proxy were fixed before the passing run.
- [ ] Real player and claim-plugin interaction, smeltery fire depletion parity, alloys, stone chunks and other washer recipes (e.g. sand → salt), and actual server TPS profiling.
- [ ] Canonical 5-Lead-Ingot survival recipe for Output Chest; native Lead Ingot is now supported, but shape and full acquisition loop must be validated before registering this recipe.

## Planned next core work

- Output Chest: native `slimeworks:output_chest` item registered; placed Chest PDC marker, four-side loaded-neighbor lookup and capacity-preflight routing integrated. Native placement/transfer/drop and two-boot regression tests pending. Canonical survival recipe still gated by its exact shaped recipe and test verification; native Lead Ingot production is now implemented as part of Smeltery. Ordinary Chests remain unaffected.
- Extend Ore Washer to authentic Stone Chunk, Sand → Salt and Pulverized Ore → Pure Ore Cluster recipes after the nine-metal dust chain is verified.
- Remaining Slimefun Legacy core before Infinity Expansion 2, Supreme, Fast Machines.

No performance claims beyond click-only bounded work (9 slots, no server-wide tick scans). Do not claim anti-duplication is impossible without more real-world testing.

## Metal machine interaction permissions

- [x] Register `slimeworks.washer.use` and `slimeworks.smeltery.use` with default true (consistent with the existing manual crafting and Gold Pan permissions). Previously the listeners checked undeclared nodes; ordinary non-operators could be denied access even though direct machine tests passed.
- [x] Add native synthetic PlayerInteractEvent coverage for both metal machines: registered default permissions, denied block use, denied held-item use, explicit missing permission, offhand, left click, authorized exact one-input conversion and repeated click after exhaustion.
- [x] Integrated permission fixture included in passing [CI 47484558024](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47484558024) at `f8fc8597`. Actual connected non-operator and third-party claim/permission plugin testing still required. No platform or asset changes.

## Foundation integration — December 5, 2026

- [x] Compared `main` and the draft gameplay branch against their common ancestor. The sole change on `main` since divergence was the landing-page README from PR #3. Integrated it as a two-parent merge on the gameplay branch, retaining the entire landing page and the technical README sections, with no force-push or gameplay changes.
- [x] PR #2 mergeability confirmed clean; exact integrated head `f8fc8597` passed [CI 47484558024](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47484558024), including Java 25 unit tests, packaging, staged pack mapping and real Paper/Rebar transaction harness. This predates the guide hierarchy change below.
- [ ] PR #1 remains a separate proposal with overlapping plugin entry point, guide, build and descriptor; review its unique documentation before retiring or integrating it. No PR #1 files or code were discarded in this merge.

## Guide hierarchy — December 5, 2026

- [x] Reinstated the Core / Addons selection layer to match the current explicit project specification; the earlier direct-to-Core layout is superseded. The existing native `slimeworks:core` page, all category keys/order, item identities and recipes are retained. New selection page: `slimeworks:core_addons`.
- [x] Native topology regression now asserts exactly one Slimeworks root entry, the selection page title/key, exactly one selectable Core entry (no unimplemented addons), the Core page title/key, all twenty ordered categories, and the existing working-item/recipe checks.
- [x] Guide hierarchy exact-head CI passed on `89b17d9d` ([run 47489268399](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47489268399)).
- [ ] Actual connected-player Back/Search navigation and client rendering. No gameplay, asset or platform version change.

## Smeltery bounded lookup — December 5, 2026

- [x] Cache private dust/ingot templates once per Smeltery listener rather than cloning all nine input templates for every occupied dispenser slot. Material prefilter precedes full metadata equality; only the selected output is cloned for the transaction. Preserve deterministic slot-order selection and strict native identity checks.
- [x] Guard horizontal Nether Brick support reads with loaded-chunk checks (no implicit neighbor block material access for unloaded chunks). Existing loaded-cross-chunk test structures remain valid. No region-thread compatibility claim.
- [x] Add native mixed-slot regression: fake dust and unrelated items untouched, select first authentic dust, merge repeated output, switch metals, refuse exhausted input. Exact-head CI passed on `45a0cb63` ([run 47494694018](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47494694018)); standalone unload and real-server profiling remain unverified.
- [ ] Output Chest ingredient quantities are documented by public gameplay guides, but exact empty-slot placement was not confirmed from the available text-only recipe reference. Keep the survival recipe gated until the visual grid is established.

## Ore Washer unbiased capacity — December 5, 2026

- [x] Preflight capacity for all nine possible dust outputs before drawing the outcome. Previously selective free stack space could bias successful washes toward a chosen metal by repeatedly retrying blocked rolls. A blocked or missing-input attempt does not consume input or draw RNG; a valid attempt draws once. Capacity uses a bounded shared snapshot and accounts for the input slot freed by consuming the final ore. Native Output Chest routing obeys the same rule.
- [x] Cache private washer input/output templates; retain strict metadata equality and one-result insertion. Deterministic Smeltery still uses the same transaction path with a single possible output.
- [x] Native regression covers selective capacity in the dispenser and marked Output Chest, unchanged inventory and zero draws on rejection, and one draw after sufficient room is available. Exact-head CI passed on [run 47499833675](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47499833675) at `985d2ca0`. This is a deliberate fairness/backpressure rule, not a claim of exact historical full-inventory behavior.

## Ore Washer: Salt — December 5, 2026

- [x] Independently implemented 2 vanilla Sand → 1 native `slimeworks:salt`, matching the observable recipe in the public Slimefun changelog (RC16) and Ore Washer wiki. Owner CSV row SALT specifies minecraft:sugar and assets/slimeworks/items/salt.json. No external implementation copied.
- [x] Quantity-aware bounded transaction consumes across dispenser slots before capacity preflight, with no partial consumption. Ore has explicit priority over Salt; no fallback on a blocked ore recipe. Salt does not draw RNG. Ordinary Sand only; modified items and red sand are not accepted.
- [x] Linked Salt guide entry under Miscellaneous Items and the Ore Washer, with quantities, deterministic odds and no energy/time cost. Corrected stale item lore.
- [x] Added native tests for insufficient and split-stack inputs, counterfeit Sand, local/external output backpressure, native Salt identity, exact output and no dust roll. Exact-head CI passed on [run 47504814988](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47504814988) at `8e622896`. Connected players and licensing remain unverified.

## Smeltery: first alloy — December 5, 2026

- [x] Implemented native `slimeworks:solder_ingot` (owner CSV SOLDER_INGOT, base minecraft:iron_ingot, model assets/slimeworks/items/solder_ingot.json). Public gameplay references: https://beyondhorizonsmc.com/wiki/items/solder_ingot and https://slimefun.page/item/78-solder-ingot. One Lead Dust + one Tin Dust + one Lead Ingot gives one Solder Ingot; original code only.
- [x] Extended the existing bounded transaction to reserve multiple requirements against one cloned input snapshot, preventing partial consumption and double-counting. All distinct ingredients and output capacity must pass before writes. A complete alloy takes priority; if ingredients are incomplete, ordinary dust processing remains available. Complete blocked alloy never falls back.
- [x] Alloys guide subsection and linked Smeltery recipe include exact inputs, shapeless placement, deterministic output, manual processing and no electricity. Existing IDs and category order remain unchanged.
- [x] Native regression added for mixed slots, two repeated crafts, overlapping requirements, fake Lead Ingot, local and external full capacity, and exact external output. Exact-head CI passed on [run 47510399108](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47510399108) at `8ba5e579`; Java 25, staged pack validation, native Paper/Rebar dispenser and restart harness all passed. No platform or asset version change.
- [ ] Confirm original Output Chest shaped grid before registering its survival recipe; no invented shape added.

## Smeltery: Bronze — December 5, 2026

- [x] Native `slimeworks:bronze_ingot`, owner CSV row 80 (BRONZE_INGOT, minecraft:brick, assets/slimeworks/items/bronze_ingot.json). One Copper Dust + one Tin Dust + one authentic native Copper Ingot yields one Bronze Ingot. Observable recipe: https://github.com/Slimefun/Slimefun4/wiki/Bronze-Ingot and https://slimefun.page/item/71-bronze-ingot. No source implementation imported.
- [x] Reusable ordered alloy list: Solder before Bronze, either before ordinary dusts. Missing recipes may fall through; any complete blocked recipe stops processing. Work remains bounded to two alloy attempts and at most nine dispenser slots per ingredient.
- [x] Guide links Bronze from Resources > Alloys and the Smeltery. Native regression cases added for repeated crafts, shared Tin priority, model-only counterfeit Copper Ingot and external output backpressure, plus native registry and guide checks.
- [x] Exact-head Bronze CI passed on [run 47515249452](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47515249452) at `870bc405`; connected-client interaction, TPS and licensing still unverified. No platform or pack version change.

## Smeltery: Brass — December 5, 2026

- [x] Owner CSV row 83: BRASS_INGOT, slimeworks:brass_ingot, minecraft:gold_ingot, assets/slimeworks/items/brass_ingot.json. Observable recipe: https://beyondhorizonsmc.com/wiki/items/brass_ingot (one Copper Dust + one Zinc Dust + one Copper Ingot → one Brass Ingot). Original implementation only.
- [x] Registered native Brass and linked both guide pages; bounded processing uses existing transaction path, with Solder > Bronze > Brass > single dusts. Complete blocked recipes stop without fallback.
- [x] Added native checks for repeated crafting, competing Copper inputs, counterfeit Zinc, external backpressure and exact output, registry and guide topology.
- [x] Exact-head Brass CI passed on [run 47519868007](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47519868007) at `97c23954`. No connected-client, TPS, artwork license or release verification claimed; no platform or pack changes.

## Smeltery: Duralumin — December 5, 2026

- [x] Owner mapping row 81: DURALUMIN_INGOT, slimeworks:duralumin_ingot, minecraft:iron_ingot, assets/slimeworks/items/duralumin_ingot.json. One Aluminum Dust + one Copper Dust + one native Aluminum Ingot yields one Duralumin Ingot. Observable recipe reference: https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Duralumin-Ingot (gameplay facts only).
- [x] Registered the native item, English localization and both guide links. Ordered recipes remain Solder, Bronze, Brass, Duralumin, then ordinary dusts; complete blocked recipes never fall through. No timers, chunk tickets or changed identities.
- [x] Added native regression checks for exact input consumption, repeated stacking, competing Brass, counterfeit Aluminum Ingot, local and external backpressure and exact routed output, plus native registry and guide checks.
- [x] Exact-head Duralumin CI passed on [run 47522313865](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47522313865) at `74203e00`. No release or player/TPS verification claimed.

## Smeltery: Billon — December 5, 2026

- [x] Mapping row 82: BILLON_INGOT, slimeworks:billon_ingot, minecraft:iron_ingot, assets/slimeworks/items/billon_ingot.json. Observable recipe: https://github.com/Slimefun/Slimefun4/wiki/Billon-Ingot (one Silver Dust + one Copper Dust + one native Silver Ingot → one Billon Ingot). Original implementation only.
- [x] Registered native Billon, localization and both guide links. Bounded recipe order Solder, Bronze, Brass, Duralumin, Billon, then ordinary dusts; blocked complete recipes stop without fallback.
- [x] Native tests added for exact consumption, repeated stacking, competing Duralumin, counterfeit Silver Ingot, local and external backpressure, exact routed output and guide registration.
- [x] Exact-head Billon CI passed on [run 47525933217](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47525933217) at `34ebf863`; unit tests, staged pack validation, packaging and native Paper/Rebar transactions passed. No live player or TPS verification claimed. No platform or asset version change.

## Smeltery: Aluminum Brass — December 5, 2026

- [x] Available owner mapping CSV (Slimeworks-Item-ID-Mapping.csv), index 84: ALUMINUM_BRASS_INGOT, slimeworks:aluminum_brass_ingot, minecraft:gold_ingot, assets/slimeworks/items/aluminum_brass_ingot.json. Observable recipe: https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Aluminum-Brass-Ingot (one Aluminum Dust + one Brass Ingot + one Aluminum Ingot yields one Aluminum Brass Ingot). Original implementation only.
- [x] Native registration, localization and both guide links. Six bounded alloy candidates; complete blocked recipes never fall back. Existing priority is retained; Aluminum Brass follows Billon.
- [x] Native regression checks added for exact consumption, repeated stacking, competing Duralumin, model-only Brass, local and external backpressure, exact routed output, registry and recipe page.
- [x] Exact-head Aluminum Brass CI passed on [run 47530931506](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47530931506) at `11b28e68`. No client/TPS or artwork rights verification claimed. No platform or asset changes.

## Smeltery guide scalability and ingredient labels — December 5, 2026

- [x] Reuse the Resources > Ingots and Alloys catalogs as clickable links from the Smeltery multiblock page, rather than allocating a fixed slot per alloy. All existing recipe and category keys remain unchanged. Each recipe retains its link to the station.
- [x] Preserve ingredient template names, localization and models in recipe previews instead of renaming them to vanilla base materials; show quantity in lore. Correct ordinary ingot recipe names (only Gold Dust produces 4-Carat Gold) and describe processing time, energy, odds and alloy precedence.
- [x] Native regression checks added for both exact shared catalog targets, all nine ingot and six alloy return links, and a named synthetic ingredient preview with quantity preservation.
- [x] Exact-head guide CI passed on [run 47536490789](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47536490789) at `c2deb564`; Java 25, staged pack, packaging and native Paper/Rebar transaction checks passed. Connected-client navigation/rendering remains pending.

## Smeltery: Aluminum Bronze — December 5, 2026

- [x] Available owner mapping CSV index 85: ALUMINUM_BRONZE_INGOT, slimeworks:aluminum_bronze_ingot, minecraft:gold_ingot, assets/slimeworks/items/aluminum_bronze_ingot.json. Observable recipe: https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Aluminum-Bronze-Ingot (one Aluminum Dust + one Bronze Ingot + one Aluminum Ingot yields one Aluminum Bronze Ingot). Original Slimeworks implementation only.
- [x] Native item registration, localization, shared guide catalog and recipe link. Seven ordered alloy candidates; Aluminum Brass retains precedence. Complete blocked recipes never fall back.
- [x] Native regression source covers repeated stacking, exact consumption, counterfeit Bronze, competing alloys, local and external output capacity, registry and guide page.
- [x] Exact-head Aluminum Bronze CI passed on [run 47542231533](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47542231533) at `936709d6`: Java 25, staged resource-pack mapping, packaging and native Paper/Rebar transaction checks passed.
- [ ] Connected-client testing, TPS profiling and artwork rights verification. No platform or pack version change.

## Smeltery: Corinthian Bronze — December 5, 2026

- [x] Available owner mapping CSV (Slimeworks-Item-ID-Mapping.csv) index 86: CORINTHIAN_BRONZE_INGOT, slimeworks:corinthian_bronze_ingot, minecraft:gold_ingot, assets/slimeworks/items/corinthian_bronze_ingot.json. Observable recipe: https://github.com/Slimefun/Slimefun4/wiki/Corinthian-Bronze-Ingot (one Silver Dust + one Gold Dust + one Copper Dust + one Bronze Ingot yields one Corinthian Bronze Ingot). Original implementation only.
- [x] Native registration, localization and guide links through the shared catalog; eight bounded alloy candidates, preserving existing priority. Complete blocked recipes do not fall back.
- [x] Native regression source covers four distinct requirements, repeated stacking, counterfeit Bronze, competing Billon, blocked local and external inventories, exact routed output, mapped material, registry identity and guide topology.
- [x] Exact-head Corinthian Bronze CI passed on [run 47548301045](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47548301045) at `13c41efd`: Java 25 tests, pack validation, packaging and native Paper/Rebar transaction checks passed.
- [ ] Connected-player testing, TPS profiling and artwork rights verification. No platform or pack change.

## Smeltery: bounded alloy preflight — December 5, 2026

- [x] Read a single nine-slot inventory view for incomplete alloy candidates; reserve integer quantities without modifying or cloning item stacks. Material prefilter precedes full identity comparison. First complete candidate still uses the existing fresh-snapshot transaction and output capacity checks. Missing selected inputs fail closed as CHANGED instead of attempting another recipe against stale data.
- [x] Shared quantity reservation between preflight and consumption; no double counting overlapping requirements. Native regression source covers split quantities, overlapping identities, counterfeit models and unchanged stacks. Existing all-alloy/blocked-output tests remain in place.
- [x] Exact-head CI passed on [run 47554417109](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47554417109) at `4b09e430`. Representative TPS profiling remains unverified; no measured performance improvement claimed.

## Compressor and Carbon — December 5, 2026

- [x] New independently implemented manual multiblock: upward-facing Dispenser, Nether Brick Fence above, two opposite ordinary Pistons. No timer, forced chunk loads or global scans. Neighbor materials read only in loaded chunks. Default survival permission and protection-aware interaction handling.
- [x] Owner mapping rows 112 and 115: slimeworks:carbon and slimeworks:compressed_carbon, both minecraft:player_head. Four observable recipes: 8 Coal Blocks → 9 Carbon; 4 Charcoal → 1 Coal; 8 Coal → 1 Carbon; 4 Carbon → 1 Compressed Carbon. Sources: https://slimefun-4.fandom.com/wiki/Compressor and https://slimefun.furryrefuge.com/item/COMPRESSOR and https://github.com/Slimefun/Slimefun4/wiki/Compressor. Gameplay facts only, no copied implementation.
- [x] Single bounded inventory preflight with cached requirements; first complete recipe follows documented catalog order. No fallback after a selected recipe fails. Strict item identity and quantity reservations, including native Output Chest routing.
- [x] Shared guide catalog with exact ingredient/result quantities and station links. Fixed five newer alloy localization entries accidentally declared at YAML root; native YAML key regression for all registered item names.
- [x] Native tests added for split stacks, exact amounts, repeated processing, fake Carbon, malformed structures, both orientations, priority, output backpressure, and synthetic permission/interaction.
- [x] Exact-head Compressor/Carbon CI passed on [run 47556895854](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47556895854) at `65d48f60`. Live player tests, TPS and asset rights not verified. Output Chest shaped survival recipe remains gated pending exact grid evidence.

## Steel and Steel Plate — December 5, 2026

- [x] Owner mapping rows 79 and 114: slimeworks:steel_ingot (minecraft:iron_ingot) and slimeworks:steel_plate (minecraft:paper). Native registration, item model and English localization.
- [x] Steel: one native Iron Dust + one native Carbon + one plain Iron Ingot in the Smeltery. Steel Plate: eight native Steel Ingots in the Compressor. Observable references: https://github.com/Slimefun/Slimefun4/wiki/Steel-Ingot and https://slimefun.furryrefuge.com/item/COMPRESSOR. Original code only.
- [x] Existing recipe priority and guide order preserved; Steel and Steel Plate appended to their shared machine/resource catalogs. Existing bounded preflight and transactional output path reused. No timers, scans, new dependencies or asset ZIP changes.
- [x] Native regression source covers exact split-stack quantities, repeated stacking, counterfeit Carbon/Steel, wrong native and vanilla ingredients, full local/external destinations, registry, guide and English localization. Startup smoke script explicitly requires the Compressor regression marker.
- [x] Exact-head Steel and Steel Plate CI passed on [run 47559348190](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47559348190) at `08c398bb`. Real-client and TPS tests outstanding.

## Carbon Chunk, Pressure Chamber and Carbonado — December 5, 2026

- [x] Owner asset mapping: CARBON_CHUNK row 116, SYNTHETIC_DIAMOND row 89, RAW_CARBONADO row 90, CARBONADO row 93; exact existing slimeworks IDs and models, with diamond base for Synthetic Diamond and player_head for the other three.
- [x] Generalized the original Enhanced Crafting Table into an ordered shaped recipe catalog with authentic native ingredient matching. Carbon Chunk uses eight native Compressed Carbon surrounding plain Flint. Gold Pan keeps its existing shape, repeated-output behavior and missing-slot diagnostic.
- [x] Original Pressure Chamber: three aligned horizontal layers on E/W or N/S. Top Smooth Stone Slab / down-facing Dispenser / Smooth Stone Slab; middle Piston / Glass / Piston; bottom Piston / Cauldron / Piston. Click bottom Cauldron, no timers or forced neighbor chunk loads. Default survival permission.
- [x] Pressure Chamber: Carbon Chunk → Synthetic Diamond, Raw Carbonado → Carbonado. Smeltery: Synthetic Diamond + Carbon Chunk + Glass Pane → Raw Carbonado. Strict native identity, exact quantities, no fallback after a complete blocked recipe. Existing transaction and Output Chest support reused.
- [x] Native guide pages, shared crystal navigation, English names and integrated CI regression checks. Covers full nine-cell shaped grids, repeated external crafts, counterfeit ingredients, malformed structures, both axes, permissions, full outputs and final Carbonado.
- [x] Observable recipe sources: https://slimefun.furryrefuge.com/item/CARBON_CHUNK , https://slimefun.furryrefuge.com/item/PRESSURE_CHAMBER , https://github.com/Slimefun/Slimefun4/wiki/Synthetic-Diamond , https://github.com/Slimefun/Slimefun4/wiki/Carbonado . Gameplay facts only; no imported implementation.
- [x] Exact-head CI passed on [run 47560342196](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47560342196) at `e4cf3d11`: Java 25 unit tests, pack mapping, packaging, native Paper/Rebar dispenser transactions and both direct artifacts passed. Connected players, TPS and artwork rights remain unverified. Output Chest survival shape still gated pending empty-slot positions.

## Damascus Steel — December 5, 2026

- [x] Owner mapping index 78: DAMASCUS_STEEL_INGOT, slimeworks:damascus_steel_ingot, minecraft:iron_ingot, assets/slimeworks/items/damascus_steel_ingot.json. Available CSV lacks the (1) suffix; exact entry verified. Gameplay references: https://github.com/Slimefun/Slimefun4/wiki/Damascus-Steel-Ingot and https://beyondhorizonsmc.com/wiki/items/damascus_steel_ingot . Original implementation only.
- [x] Smeltery combines one native Steel Ingot, one native Iron Dust, one native Carbon and one plain Iron Ingot into one native Damascus Steel. Try Damascus before basic Steel because the latter's ingredients are a strict subset. Earlier alloy priority unchanged; complete blocked Damascus never falls back. No additional ticks, chunk tickets or dependencies.
- [x] Shared guide catalog, station link, localization and native registry checks. Native regression source covers repeated exact consumption, model-only Steel, precedence and full local/external inventories, including an external inventory with room only for Steel.
- [ ] Initial Damascus CI [47560669539](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47560669539) compiled and passed unit/pack checks but failed native Steel regression: old expectation assumed retained Steel could not become Damascus. Corrected the fixture to test collected Steel and deliberate next-click promotion. Exact-head CI still pending; no release or platform change.

## Advanced alloys and complete gold refining — December 5, 2026

- [x] Owner mapping rows 76–77, 143–152 and 331: native Hardened Metal, Reinforced Alloy, Reinforced Plate and ten higher-purity Gold Ingots. Original gold_4k identity retained.
- [x] Hardened Metal (Damascus Steel + Duralumin + Compressed Carbon + Aluminum Bronze); Reinforced Alloy (Damascus Steel + Hardened Metal + Corinthian Bronze + Solder + Billon + 24-carat Gold); eight Reinforced Alloy Ingots compress into one Reinforced Plate. One result per recipe, following base gameplay documentation, not fork-specific yields.
- [x] Gold Dust plus preceding purity adds two carats, from 4 through 24. Ten cached refinement candidates follow all complete alloy/crystal recipes and precede individual dust processing. No vanilla gold substitution or upgrade beyond 24.
- [x] Retain Damascus-before-Steel priority; local Steel must be collected to repeatedly craft ordinary Steel (external Output Chest prevents unintentional reuse). Added regression for both outcomes and updated documentation.
- [x] Guide/localization entries and native regression source: all ten refinement steps, exact conservation, lower-purity and fake Gold, blocked output, advanced alloys and split-stack plate compression.
- [x] Observable gameplay references: https://github.com/Slimefun/Slimefun4/wiki/Damascus-Steel-Ingot , https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Hardened-Metal , https://github.com/Slimefun/Slimefun4/wiki/Reinforced-Alloy-Ingot , https://github.com/Slimefun/Slimefun4/wiki/Gold-Ingot , https://slimefun.furryrefuge.com/item/COMPRESSOR . Original implementation only.
- [x] Exact-head advanced alloy CI passed on [run 47561080124](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47561080124) at `01d29430` (including corrected Damascus precedence fixture, all ten gold upgrades and native transactions). Connected clients, TPS, asset licensing and Output Chest crafting shape remain unverified.

## Ore Crusher and ore refinement — December 5, 2026

- [x] Owner asset mapping rows 210–213 and 111: crushed_ore, pulverized_ore, pure_ore_cluster (GUNPOWDER), tiny_uranium (PLAYER_HEAD), sulfate (GLOWSTONE_DUST).
- [x] Native Ore Crusher: Nether Brick Fence above upward Dispenser, opposite Iron Bars on either horizontal axis; existing Smeltery and Compressor retain priority in ambiguous structures. No ticking, chunk loading, global scans or new dependencies. Default survival permission and denied-event guards.
- [x] 44 documented recipes: normal/deepslate ore pairs, three raw metals, Nether ore/gilded blackstone, aggregates, carbon recycling, all 11 gold purities, sulfate and ore refinement. Observable recipe source: https://slimefun.furryrefuge.com/item/ORE_CRUSHER ; structure corroborated by https://slimefun-4.fandom.com/wiki/Ore_Crusher . Modern guide values used where older community tables conflict (coal and diamond ore yield vanilla Coal/Diamond). Original code only.
- [x] Shared immutable recipe catalog drives guide and listener. Runtime indexes candidates by material; first qualifying slot material follows catalog order, with quantity reservation and full output preflight. Bounded nine-slot work, no measured TPS claim.
- [x] Sifted Ore -> Crushed Ore -> Pulverized Ore (crusher), Pulverized Ore -> Pure Ore Cluster (washer), Pure Ore Cluster -> Tiny Pile of Uranium (crusher). Preserved existing nine-dust odds and Salt priority; Stone Chunk and later uranium processing remain separate milestones.
- [x] Native checks exercise all catalog recipes against exact input/output quantities, wrong structures, both axes, counterfeit items, local/external capacity, the complete ore refinement loop and permission events; guide checks and smoke marker included.
- [x] Exact-head Ore Crusher CI passed on [run 47562454163](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47562454163) at `2f564790` (all 44 recipes, native ore refinement and previous regression suite). Live-player, TPS and asset rights remain unverified.

## Grind Stone and aggregate recycling — December 5, 2026

- [x] Native mapped resources: Stone Chunk (row 154, slimeworks:stone_chunk, PLAYER_HEAD), Wheat Flour (row 113, slimeworks:wheat_flour, SUGAR). Existing pack definitions and English localization; no asset ZIP change.
- [x] Original Grind Stone: wooden Fence directly above upward-facing Dispenser. Twenty documented single-output recipes for aggregates, bone meal, blaze powder, prismarine, quartz, amethyst, dirt, carbon and flour. Use the modern guide quantities (four Blaze Powder per rod, four Sand per Sandstone); older community tables differ. Sources: https://github.com/Slimefun/Slimefun4/wiki/Grind-Stone and https://slimefun.furryrefuge.com/item/GRIND_STONE . No imported implementation.
- [x] Immutable guide/runtime recipe catalog; cached unique input-material lookup; full identity, split-stack quantity preflight and output backpressure. Default survival permission, denied-event guard and bounded click-only processing. No new ticking, tasks, chunk loading or dependencies.
- [x] Compressor now turns four native Stone Chunks or eight plain Flint into one Cobblestone. Source: https://slimefun.furryrefuge.com/item/COMPRESSOR . Preserve existing recipe priority. Stone Chunk is obtainable from dirt; do not alter the existing nine equal Ore Washer dust probabilities until its additional Stone Chunk behavior is confirmed.
- [x] All twenty recipe regression cases, replay/collection semantics, malformed structures, fake ingredients, split-stack inputs, full local/external inventories, Stone Chunk compression, permission checks and guide links. Existing tests retained.
- [x] Exact-head Grind Stone CI passed on [run 47562964596](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47562964596) at `b3d1da0f`: Java 25, packaging, pack validation and native Paper/Rebar transaction checks passed. Real client/server profiling and artwork rights remain unverified. Output Chest survival crafting still gated.


## Shared machine output capacity — December 5, 2026

- [x] The shared shapeless processor and native Output Chest now use the same bounded insertion rules. Preserve whole-stack merge preference, then an empty slot, then combine compatible partial stacks when no individual slot has room. Capacity checks validate the entire inventory, including malformed and metadata-mismatched stacks, before applying changes to private snapshots. No changed recipe odds, identities, dependencies, scheduled work or asset files.
- [x] Native Grind Stone regression source covers four-output Blaze Powder with insufficient combined room, two partial stacks with exact capacity, counterfeit powder, a newly freed input slot, external routing and blocked replay. Source and destination must remain unchanged when capacity is insufficient. Random-output preflight continues to require room for every outcome before rolling.
- [x] Exact-head shared capacity CI passed on [run 47566473167](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47566473167) at `b40aa745`: Java 25, pack checks, packaging, native Paper/Rebar transactions and both staged installation assets passed. Connected clients, claim integrations, representative TPS, cross-inventory crash atomicity and artwork rights remain unverified. Output Chest survival shape remains gated: published ingredient totals are confirmed, but exact empty slot positions are not yet established.

## Output Chest placement protection — December 5, 2026

- [x] Protect a marked native Output Chest from subsequent vanilla Chest placement that would join it into an unsupported double chest. Inspect only the proposed partner derived from the placed chest's facing and LEFT/RIGHT block state, and only in a loaded chunk. Native double placement remains denied; ordinary double chests and non-joining adjacent ordinary chests remain allowed. No inventory writes for rejected placement, no new tasks or chunk tickets.
- [x] Native synthetic BlockPlaceEvent regression source covers both halves and four facings, ordinary double placement, native marker preservation, native double placement rejection, and independent single chest placement.
- [x] Exact-head CI passed on [run 47571328078](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47571328078) at `d19324fc`. Actual client placement/cancellation rollback, other plugins modifying chest shape, existing double chest recovery and explosions remain unverified. Survival recipe shape remains gated: https://slimefun.furryrefuge.com/item/OUTPUT_CHEST confirms ingredients but the text does not locate empty cells.

## Remaining core alloys, Silicon and synthetic gems — December 5, 2026

- [x] Owner asset mapping: 155 Silicon (FIREWORK_STAR); 94 Ferrosilicon, 91 Nickel and 92 Cobalt (IRON_INGOT); 186 Gilded Iron (GOLD_INGOT); 216 Redstone Alloy (BRICK); 88 Synthetic Sapphire (PLAYER_HEAD); 187 Synthetic Emerald (EMERALD). All existing mapped IDs preserved, native registration and English names.
- [x] Eight original Smeltery recipes from documented gameplay: Quartz Block -> Silicon; Iron Dust + Iron Ingot + Silicon -> Ferrosilicon; Iron Dust + Copper Dust + Nickel -> Cobalt; Iron Dust + Copper Dust + Iron Ingot -> Nickel; 24-carat Gold + Iron Dust -> Gilded Iron; Redstone + Redstone Block + Ferrosilicon + Hardened Metal -> Redstone Alloy; Aluminum Dust + Aluminum Ingot + Glass + Glass Pane + Lapis Lazuli -> Synthetic Sapphire; Aluminum Dust + Aluminum Ingot + Glass Pane + Synthetic Sapphire -> Synthetic Emerald. One of each ingredient, one output.
- [x] Shared immutable supplemental recipe catalog drives both guide and gameplay; existing priority preserved, Cobalt before Nickel in competing cases; supplemental recipes precede gold refinement and single dusts. All 17 standard metal alloys now have native recipes. No extra tasks or dependencies, no pack rewrite.
- [x] Shared alloy/material/crystal guide links, 1–5 input preview layouts and native localization. Gem use in vanilla villager trading, enchantment, etc. is not claimed; this milestone covers acquisition and native identity only.
- [x] Native regression source covers all eight recipes, authentic quantities, repeated output, Silicon/Ferrosilicon/Redstone and Nickel/Cobalt chains, counterfeit input, full local/external inventories and shared guide links.
- [x] Gameplay references: https://slimefun.furryrefuge.com/item/SYNTHETIC_SAPPHIRE , https://slimefun.furryrefuge.com/item/SYNTHETIC_EMERALD , https://slimefun.furryrefuge.com/item/REDSTONE_ALLOY , https://slimefun.furryrefuge.com/item/NICKEL_INGOT , https://slimefun.furryrefuge.com/item/GILDED_IRON , https://github.com/Slimefun/Slimefun4/wiki/Cobalt-Ingot , https://beyondhorizonsmc.com/wiki/items/ferrosilicon , https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Silicon . Gameplay facts only; no imported implementation.
- [x] Exact-head CI passed on [run 47572749058](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47572749058) at `a44b68e8`. Live player behavior, TPS, client model render and asset rights still require verification.

## Technical components — circuit boards, Magnet and Power Crystal — December 5, 2026

- [x] Existing owner mapping rows 50–51 (basic_circuit_board ACTIVATOR_RAIL, advanced_circuit_board POWERED_RAIL), 118 (power_crystal PLAYER_HEAD), 255 (magnet PLAYER_HEAD). Native registration, English names and existing models; no resource-pack rewrite.
- [x] Basic Circuit Board: event-driven player-credited Iron Golem death; one native board on a successful 75% default roll, adjustable at startup via drops.basic-circuit-board-percent in config.yml (0–100). No rolls for other mobs or uncredited deaths, no player/world scans or background tasks.
- [x] Exact full nine-cell Enhanced Crafting Table patterns from observable published guide: Advanced Circuit Board = Lapis Blocks / Redstone Block, native Basic Board, Redstone Block / Lapis Blocks. Power Crystal = Redstone, Sapphire, Redstone / Sapphire, Diamond, Sapphire / Redstone, Sapphire, Redstone. All one item per slot, one native output. Strict native input authentication and existing atomic-preflight/rollback path; no new inventories or dependencies.
- [x] Magnet: native Nickel Ingot + Aluminum Dust + Iron Dust + Cobalt Ingot in Smeltery. Shared supplemental recipe catalog drives guide and runtime. Existing alloy/dust priorities preserved.
- [x] Technical Components category and links from actual station catalogs. Shared immutable technical shaped recipe catalog keeps exact grid and item template aligned with guide.
- [x] Native regression source exercises exact grids, wrong positions, forged same-material inputs, full-grid blocked local output, external capacity, repeated crafting and deterministic 0–99 drop boundary checks. Actual connected-player mob death attribution is not yet live-verified.
- [x] Observable sources: https://slimefun.net/wiki/Circuit-Boards/ , https://slimefun.furryrefuge.com/item/ADVANCED_CIRCUIT_BOARD , https://slimefun.furryrefuge.com/item/POWER_CRYSTAL , https://slimefun.furryrefuge.com/item/MAGNET . Original code only.
- [x] Exact-head technical components CI passed on [run 47574296893](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47574296893) at `c738e823`. Output Chest exact shaped grid remains unverified; don't infer empty slots from textual ingredient sequences. Battery, copper wire and electromagnet grid positions also need visual confirmation before implementation. Connected-player tests, TPS and artwork rights remain outstanding.

## External inventory commit failure handling — December 5, 2026

- [x] Enhanced Crafting Table and shared shapeless machines use one original synchronous external commit helper. Verify the debit before crediting the Output Chest and verify the resulting credit. If the destination setter throws, confirm restoration of its original contents before refunding the source. Unconfirmed output rollback withholds input refund and logs explicit operator reconciliation instructions instead of risking a second credit. Input-only failures never write the destination. Bounded work on two inventories; no schedules or chunk loads.
- [x] Nine native fault-injection scenarios cover before/after-write exceptions, silent write failures, successful and rejected rollback, exact source/destination quantities and no double credit. CI smoke requires the new marker. Existing real-block, hopper and restart tests retained. Exact-head CI passed on [run 47574698685](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47574698685) at `0d1c9f33`; injected tests use test-only proxies rather than real plugin interference.
- [ ] Crash recovery and uncertain rollback are not durable or automatic. Withheld refunds can cause a loss if the destination write cannot be verified; operators must inspect and reconcile both inventories. No loss-free atomicity, connected-client, claim integration or measured TPS claim.

## Photovoltaic Cell — December 5, 2026

- [x] Owner mapping available as Slimeworks-Item-ID-Mapping.csv (without requested (1) suffix), index 156 SOLAR_PANEL, native slimeworks:solar_panel, minecraft:daylight_detector, assets/slimeworks/items/solar_panel.json. Registered as a crafting component, not a placeable vanilla block or power producer. No pack rewrite.
- [x] Original Enhanced Crafting Table recipe: three Glass across top, three authentic native Silicon across middle, three authentic native Ferrosilicon across bottom; yields one Photovoltaic Cell. Observable full-grid source: https://slimefun.furryrefuge.com/item/SOLAR_PANEL . All inputs already obtainable in survival. Existing strict identity and output backpressure; no new ticking, dependencies or energy implementation.
- [x] Technical Components category and shared Enhanced Crafting Table catalog show the same recipe page; explicit manual processing guidance. Native fixture independently asserts exact grid and mapped identity, rejects counterfeit Ferrosilicon, and exercises local, blocked, replay and Output Chest cases for all three technical recipes.
- [x] Exact-head Photovoltaic Cell CI passed on [run 47577013866](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47577013866) at `eec34d41`. Client rendering remains pending. Solar generators and energy networks remain unimplemented. Output Chest survival grid remains gated; no guessed positions. No production release.

## Table Saw — December 5, 2026

- [x] Original click-driven multiblock: Iron Block below Stonecutter and two opposite Smooth Stone Slabs at Stonecutter height. Verify horizontal supports only in loaded chunks. Plain held supported item in main hand; respect permission and both interaction denial flags. Unsupported materials or ordinary Stonecutters retain vanilla behavior.
- [x] Shared recipe catalog includes logs, stripped logs, wood, stripped wood and nether stem/hyphae variants -> 8 matching planks; one plank -> 4 sticks, including bamboo planks. Enumerate known families and include Poplar only if the target Material registry exposes it. No bamboo block duplication beyond documented recipes. Observable gameplay references: https://slimefun.furryrefuge.com/item/TABLE_SAW and https://cluelesscraft.com/slimefun/basic-machines/ .
- [x] Deliberate performance/conservation decision: put the result directly into player storage rather than spawning entities when no adjacent native Output Chest exists. Full destinations block without debit. Existing external commit helper extended to read/write storage slots only, never armor, offhand or cursor; verify debit/credit and rollback, with operator reconciliation if uncertainty remains. No timers, scans, chunk loads or new dependencies.
- [x] Shared per-family guide pages, native regression source over every supported recipe, both orientations, stale held item, counterfeit materials, full player storage, partial stack capacity and external chest routing. Test storage proxy delegates to a real Paper Inventory, but is not a connected client. Permission defaults checked.
- [x] Original Table Saw integration verified on subsequent full-suite run [47577904979](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47577904979) at `e2c37658`; the immediate run was cancelled by its successor. Live player/protection integration, TPS, artwork rights and actual cancellation rollback tests remain pending. Output Chest and partial-grid electrical recipes remain gated until exact empty positions can be established; no guessed recipes. No platform change or pack rewrite.

## Local inventory commit verification — December 5, 2026

- [x] Enhanced Crafting Table and shared shapeless manual machines now verify their combined local input/output write against the planned snapshot. Reuse the Table Saw's verified single-inventory commit path while preserving its storage-only protection for player equipment/offhand. A silently ignored or partial write cannot report CRAFTED. On failure, verify the original snapshot, restore only if necessary and verify again. Unconfirmed rollback logs explicit reconciliation instructions. No changes to recipes, assets, dependencies or scheduling.
- [x] Eight additional native fault-injection cases cover success, exception before write, silent no-op, exception after write, partial write, successful rollback that throws, ignored rollback and partial write with rejected rollback. Assert exact inventory contents, return status, bounded write count and snapshot independence. Native smoke now requires SLIMEWORKS_LOCAL_COMMIT_PASS in addition to existing external and real-block checks.
- [x] Exact-head local-commit CI passed on [run 47577904979](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47577904979) at `e2c37658`. Fault-injection uses isolated test proxies, not connected clients or interference from real third-party plugins. An unconfirmed local rollback may leave a partial or applied craft; manual reconciliation is necessary, not a guarantee of no losses. No durable crash transaction or TPS certification. Output Chest/Copper Wire/Battery/Electromagnet exact empty cells are still not established by textual ingredient lists; defer rather than guess.

## Owner directive: modern material families and variants — December 5, 2026

- [x] Replace fixed Table Saw wood-family enumeration with a lazy immutable catalog discovered from available full-block *_PLANKS materials and matching log/wood/stem/hyphae variants, including stripped forms. No per-click registry scans. Future normally named families are automatically included on a compatible server/API. Tests independently compare against actual Minecraft PLANKS and LOGS tags; explicitly require the full Poplar family on Paper 26.3. Leaf colors share the same Poplar wood, not separate log families. Reference: https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3 .
- [x] Bamboo Block and Stripped Bamboo Block yield four Bamboo Planks (double the vanilla two, rather than eight). Full Bamboo Mosaic yields four Sticks, matching its one-plank equivalent; slabs, stairs, doors, saplings and roots do not inherit full-block yields. Reference: https://minecraft.wiki/w/Block_of_Bamboo . These are intentional owner-requested extensions, not historical parity claims.
- [x] Ore Crusher: add raw iron/copper/gold storage blocks, one block -> nine corresponding native dusts, and full-block stone variants, preserving 8:1 sand/red-sand ratios. 76 total recipes, with a separate stone variant guide group. All original ore/deepslate, refined gold and ore-refinement entries preserved.
- [x] Grind Stone: add equivalent full-block stone, tuff, polished/brick/cracked/chiseled variants, sandstone and red sandstone variants, quartz variants, smooth/polished basalt and dark prismarine. 59 total recipes. Existing yields retained; dark prismarine -> eight shards (its constituent shard count). Shared explicit stone family lists, separate variant guide groups. No automatic conversion of partial geometry, infested/ore-bearing blocks or unrelated materials.
- [x] Native regression source covers every catalog entry, registry tag coverage, Poplar and bamboo yields, exact storage-block and color-preserving variants, excluded partial geometry, shared guide links and existing transaction checks.
- [x] Exact-head modern material coverage CI passed on [run 47578485465](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47578485465) at `33740d04`. Verified against Minecraft's PLANKS/LOGS tags, explicitly Poplar and bamboo, all 76 Crusher and 59 Grinder recipes. Player integration, live TPS, client rendering and artwork rights remain unverified. Nonstandard new block semantics still require review.

## Automated Panning Machine — December 5, 2026

- [x] Native manual multiblock: any actual Minecraft wooden trapdoor (Tag.WOODEN_TRAPDOORS) directly above empty/water cauldron; reject metal trapdoors and lava/powder-snow cauldrons. No species list, timers, animation, forced chunk loads or new dependencies. Plain held Gravel or Soul Sand; one main-hand click, permission default true, respect interaction denial.
- [x] Gravel: Flint 40%, Sifted Ore 35%, Clay Ball 20%, Iron Nugget 5%. Soul Sand: Quartz 50%, Gold Nugget 25%, Nether Wart 10%, Blaze Powder 8%, Glowstone Dust 5%, Ghast Tear 2%. Original immutable weighted catalog, guide derives probabilities directly. Gameplay references: https://github.com/Slimefun/Slimefun4/wiki/Automated-Panning-Machine , https://github.com/Slimefun/Slimefun4/wiki/Gold-Pan , https://github.com/Slimefun/Slimefun4/wiki/Nether-Gold-Pan . Soul Soil is not a documented equivalent; no invented reward recipe.
- [x] Reuse one storage-only held-material transaction for Table Saw and Panning. Require capacity for EVERY random result before drawing a roll, including capacity freed by spending the last input. Preflight shared destination snapshot, verify source/held slot, destination and structure, draw once, recheck before debit/credit. No entity spam: native Output Chest adjacent to cauldron or player storage. Full chest blocks; no fallback, no reroll. Verified rollback helper retained.
- [x] Native regression source covers every wooden trapdoor, every roll 0–99 for both inputs, exact quantities, counterfeit input, stale hand, selective output capacity, no RNG on rejection, local/external routing, ordinary Table Saw regression and actual guide links. Storage test proxy, not a connected player.
- [x] Exact-head Panning Machine CI passed on [run 47579069655](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47579069655) at `c277b69a`. Live client/protection testing, TPS and asset rights pending. No new resource-pack item, production release or platform change. Nether Gold Pan tool and additional recipes remain planned.

## Core Magical and Ender Lump progression — December 5, 2026

- [x] Owner mapping available as Slimeworks-Item-ID-Mapping.csv (without (1) suffix), indices 29–34, magic_lump_1..3 and ender_lump_1..3, GOLD_NUGGET, corresponding assets/slimeworks/items definitions. Six native items with authoritative Rebar PDC/schema version; no new pack assets or legacy migration.
- [x] Grind Stone: one plain Nether Wart -> two Magical Lump I; one plain Eye of Ender -> two Ender Lump I; one native tier II/III -> four of the preceding tier. Existing 59 recipes retained (65 total). Cached material buckets allow four authentic native inputs with the same base GOLD_NUGGET; selection preserves material-slot order, then catalog order. No scans outside the nine-slot inventory or new scheduled work.
- [x] Enhanced Crafting Table: four same-family preceding-tier lumps in top-left 2x2 square yield one next-tier lump. Exact historical documented placement from https://github-wiki-see.page/m/Br1andiam0nd/Slimefun-Server-Guide/wiki/Magical-Lumps-tier-1-though-3 and https://github-wiki-see.page/m/Br1andiam0nd/Slimefun-server-Guide/wiki/Ender-Lumps-tier-1-through-3 ; quantities/recycling corroborated by https://slimefun.fandom.com/wiki/Grind_Stone and https://slimefun.fandom.com/wiki/Lumps . Original implementation, no Magic addon dependency.
- [x] Six actual acquisition pages under Magical Items; upgrades also linked from Enhanced Crafting Table and recycling from Grind Stone. Native tests cover exact grids, wrong positions/family and model-only counterfeits, repeated crafting, no net resource gain on recycle, external backpressure and guide catalog links.
- [x] Exact-head lump CI passed on [run 47579303659](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47579303659) at `3da54e44`; historical guide documents the grid, but modern connected-client behavior and pack rendering remain unverified. No production release; broader magic gameplay, electricity, TPS profiling, claims and artwork rights remain outstanding. No Output Chest recipe inferred from incomplete reference.

## Nether Gold Pan — December 5, 2026

- [x] Owner mapping index 53 NETHER_GOLD_PAN, slimeworks:nether_gold_pan, BOWL, assets/slimeworks/items/nether_gold_pan.json. Native versioned identity and existing model; no pack rewrite. Enhanced Crafting Table top two rows: Nether Brick / native Gold Pan / Nether Brick; three Nether Brick items; bottom empty. Sources: https://wiki.ccnetmc.com/en/Slimefun/Tools/NetherGoldPan and https://slimefun.furryrefuge.com/item/NETHER_GOLD_PAN .
- [x] Main-hand use on Soul Sand consumes the block and drops one random result; shares the Panning Machine weighted table (Quartz 50%, Gold Nugget 25%, Nether Wart 10%, Blaze Powder 8%, Glowstone Dust 5%, Ghast Tear 2%). Official observable baseline: https://github.com/Slimefun/Slimefun4/wiki/Nether-Gold-Pan . Soul Soil appears in one server guide but not the official tool documentation; deliberately defer it. Normal Gold Pan remains Gravel-only, using the shared catalog.
- [x] Both tools require exact native template and current held stack, rechecking after synchronous block-break permission callback. Reject same-block reentry while active, no retained state beyond the call stack; one roll after checks. No timers, world scans or new dependencies. Existing shared tools permission retained. Ground entities are not guaranteed delivery under third-party spawn cancellation or crash; no automatic refund or claim compatibility certification.
- [x] Tools and Enhanced Crafting Table share the shaped guide page and reward odds. Native tests authored for exact grid, counterfeit/incorrect inputs, repeated and routed crafting, blocked output, six deterministic reward branches, wrong/stale hand, cancelled permission event, replay and rejected other blocks. Existing Gold Pan fixture uses a mutable held-tool proxy.
- [x] Exact-head Nether Gold Pan CI passed on [run 47582963921](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47582963921) at `a51f0b87`. Actual player/claim-plugin tests, TPS, asset rights and renderer verification pending.

## Armor Forge and first five armor families — December 5, 2026

- [x] Native Armor Forge: undamaged Anvil directly above upward-facing Dispenser, any anvil direction. Right-click the Anvil; separate default-true permission; preserve ordinary anvils and reject damaged anvils / wrong dispenser orientation. Observable construction: https://github.com/Slimefun/Slimefun4/wiki/Armor-Forge and https://wiki.ccnetmc.com/Slimefun/BasicMachines/ArmorForge .
- [x] 20 mapped native armor pieces: Damascus Steel (iron base), Reinforced Alloy (iron), Cactus (green leather), Gilded Iron (gold), 12-Carat Gold (gold); owner mapping rows 64–75, 201–204, 217–220. Existing item IDs, PDC schema and pack models retained. Use ordinary armor patterns with authentic corresponding ingots or cactus: helmet 5, chestplate 8, leggings 7, boots 4.
- [x] Modern documented core stats from https://github.com/Slimefun/Slimefun4/wiki/Armor : Damascus Protection V/Unbreaking V; Reinforced Protection IX/Unbreaking IX; Cactus Thorns III/Unbreaking VI (green dye); Gilded Protection VIII/Unbreaking VI; 12-Carat Gold Unbreaking X. Use actual vanilla enchantments on the mapped base armor, not recurring potion tasks. No new equipment-rendering assets, no imported implementation. Worn visual appearance, trims, repair, live equipping and combat behavior still need client testing.
- [x] Reuse Enhanced Crafting Table's shaped transaction engine with a separate Armor Forge catalog; cache native ingredient candidates by material. Existing stations cannot craft each other's recipes. Preserve output routing and verified commit/rollback. Unstackable results in otherwise empty cells must be collected between local crafts, or use native Output Chest.
- [x] Guide shares set pages from Basic Machines and Armor; native regression source covers 20 exact recipes, native models/enchantments, wrong positions/metadata, station separation, wrong structure, repeat collection, blocked full local/external inventories and guide links.
- [x] Exact-head Armor Forge CI passed on [run 47584884457](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47584884457) at `65147ca5`. Connected player equip, armor rendering, TPS, protection integration and pack rights still outstanding.

## Owner progression: craftable Output Chest, electrical components and Chainmail — December 5, 2026

- [x] Resolved the long-standing exact-grid evidence gate by consulting the public original Slimefun4 recipe registrations (ingredient positions and output quantities only, corroborated by published guides). Reference: https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java ; https://slimefun-guide.com/basic-machines/enhanced-crafting-table/ ; https://slimefun.page/item/6-output-chest ; https://slimefun.page/item/50-battery ; https://slimefun.page/item/306-copper-wire ; https://slimefun.page/item/120-chain . No old implementation copied or imported; use original Slimeworks transaction engine and recipe catalog.
- [x] Output Chest exact grid: Lead / Hopper / Lead; Lead / Chest / Lead; empty / Lead / empty. Existing native ID/model, placement marker, single-chest guard, routing and restart behavior unchanged. Survival acquisition now available.
- [x] Five electrical components: Battery (redstone above two rows of Zinc, Sulfate, Copper); Copper Wire (three native Copper across middle, yields eight); Electromagnet (Nickel, Magnet, Cobalt across top, Battery in center); Motor (six Wire across top/bottom, Electromagnet center); Heating Coil (eight Wire around Motor). All except Wire yield one, using original public base recipe quantities rather than fork-specific multipliers. These are crafting components, not yet a functioning electricity network.
- [x] Native Chain: three Steel Ingots in anti-diagonal, yields eight native Chain items. Chainmail helmet, chestplate, leggings, boots in Armor Forge, ordinary chainmail behavior without enchantments. Deliberately retain owner-mapped chain_* IDs and corresponding models rather than producing unmarked vanilla armor. All 24 armor recipes share the existing engine.
- [x] New native IDs and mapped base materials from owner CSV: battery (59, player_head), chain (128, string), electro_magnet / electric_motor / heating_coil / copper_wire (304–307, player_head / player_head / player_head / string); chain_helmet through chain_boots (188–191, chainmail bases).
- [x] Shared new recipe catalogs, real recipe links from Output Chest usage, Technical Components and Miscellaneous; English names and unchanged pack. Native fixture covers independent exact grid placement, quantities, forged native inputs, two-stage stacking or blocked full-grid local crafts, full external output, survival-crafted Output Chest marking and end-to-end electrical chain. No new background work or dependencies.
- [x] Exact-head Output Chest/electrical/Chainmail CI passed on [run 47585879342](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47585879342) at `021d482f`. Connected-client behavior, claim integrations, live TPS, armor appearance and artwork rights still need verification.

## Magic Workbench and first magical crafting components — December 5, 2026

- [x] Original horizontal Bookshelf / Crafting Table / Dispenser at equal height; any cardinal orientation. Right-click central Crafting Table, default survival permission, honor denial flags. Vertical Enhanced Crafting Table takes priority; ambiguous multiple horizontal pairs cannot select an inventory. Inspect only loaded neighbor blocks, no background tasks or animation. Documented structure: https://github.com/Slimefun/Slimefun4/wiki/Magic-Workbench and https://slimefun-guide.com/basic-machines/magic-workbench/ .
- [x] Three mapped items and exact shaped recipes: Magical Book Cover (row 48, PAPER; Enhanced Crafting Table: four native Magical Lump II around plain Book); Common Talisman (row 163, EMERALD; Magic Workbench: Magical Lump II / Gold 8K / Magical Lump II; empty / Emerald / empty; Magical Lump II / Gold 8K / Magical Lump II); Necrotic Skull (row 258, PLAYER_HEAD; Magic Workbench: four native Magical Lump III at corners around plain Wither Skeleton Skull). One result each. Public gameplay descriptions: https://github.com/Slimefun/Slimefun4/wiki/Magical-Items ; exact grid facts confirmed from original public recipe registration data, no implementation imported.
- [x] Reuse same native ingredient index, pure shaped planner, verified local/external commit path and existing Output Chest. Disjoint machine catalogs. Guide links from Basic Machines, Magical Items and Enhanced Crafting Table utility recipes; existing model assets unchanged.
- [x] Native regression source covers independent grids, exact native identity, all four orientations, ambiguous structure, wrong station, model-only input, ordinary Bookshelf vs Chiseled Bookshelf, stacked repeated processing, external blocked output, native output and guide links. No new dependencies, scheduled tasks or resource pack rewrite.
- [x] Exact-head Magic Workbench CI passed on [run 47588369257](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47588369257) at `48a05ea2`. Flask of Knowledge, filled-flask conversion and Magical Glass deferred until the XP debit and item conversion can be validated together: owner mapping lacks a separate filled-flask model. Common Talisman and Necrotic Skull are components, not claimed working special-effect talismans or spawner repair. Connected-client/protection tests, live TPS and artwork rights still pending. No production release.

## Cooling Unit — December 5, 2026

- [x] Owner mapping row 333 COOLING_UNIT: slimeworks:cooling_unit, PLAYER_HEAD, assets/slimeworks/items/cooling_unit.json. Native template, localization and registration; existing pack unchanged.
- [x] Original Enhanced Crafting Table catalog entry: three plain Ice across top and bottom; authentic native Aluminum Ingot, Electric Motor, Aluminum Ingot across middle. One native Cooling Unit per complete grid. Observable complete nine-cell recipe: https://slimefun.furryrefuge.com/item/COOLING_UNIT . A crafting component only, not a powered cooling machine or placeable functional block.
- [x] Technical Components and station catalog share the actual shaped recipe. Existing exact native identity, snapshot transaction and external capacity logic reused, no new tasks, chunk work or dependencies. Eleven available technical components; nine shaped entries in the technical station catalog.
- [x] Native fixture source independently verifies grid and yield, counterfeit aluminum, missing/swapped cells, blocked local and external outputs, repeated routed processing and actual Battery → Electromagnet → Motor → Cooling Unit progression. Reject packed and blue ice without debit. Existing heating branch retained and independently spends a different motor.
- [ ] Exact-head CI pending. Connected player/claim integration, client render, TPS and asset rights pending. Energy/freezer functionality remains planned. No production release or platform change.
