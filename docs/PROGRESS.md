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
- [x] Exact-head Cooling Unit CI passed on [run 47588702771](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47588702771) at `c031535d`. Connected player/claim integration, client render, TPS and asset rights pending. Energy/freezer functionality remains planned.

## Flask of Knowledge and Magical Glass — December 5, 2026

- [x] Owner-mapped empty flask (row 313, GLASS_BOTTLE) and Magical Glass (row 49, GLASS_PANE). New filled-flask native identity slimeworks:filled_flask_of_knowledge, using existing minecraft:experience_bottle appearance explicitly because the owner pack has no separate filled asset. No resource pack rewrite or missing custom-model reference.
- [x] Exact Magic Workbench shapes from the public recipe facts: three native Magical Lump II surrounding a Glass Pane (left, right, below) -> eight empty flasks. Magical Glass: Magical Lump II / Gold Dust / Magical Lump II; Filled Flask / Glass Pane / Filled Flask; Magical Lump II / Filled Flask / Magical Lump II -> one. Only authenticated native filled flasks satisfy the latter.
- [x] Empty flask main-hand right click: one level debit, preserves fractional bar progress, converts one held item after inventory capacity preflight. Filled flask right click: consumes one and grants seven experience points, without orb entities. Deliberate performance and conservation adaptation of the documented Bottle o' Enchanting behavior; at most the minimum cost of one level, no RNG experience farming. Reference https://github.com/Slimefun/Slimefun4/wiki/Flask-of-Knowledge and https://jd.papermc.io/paper/26.3/org/bukkit/entity/Player.html .
- [x] Original synchronous debit-before-credit logic, rechecked storage and experience snapshots, verified rollback in reverse order. No refund if the corresponding credit cannot be conclusively reverted. No equipment/offhand writes, no scans/ticks, no dependencies. Filled flasks are handled by the same listener instead of vanilla projectile spawning; permission and event denial honored.
- [x] Native regression source for two documented grids, yield, forged/vanilla filled bottle rejection, output capacity, all experience preconditions and before/after-write/silent-write failure cases. Native proxy uses real Paper storage and simulated XP fields; connected-player behavior not claimed. Actual throwable interception by Rebar and compatibility with installed plugins require live tests.
- [x] Exact-head knowledge flask and Magical Glass CI passed on [run 47589155264](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47589155264) at `226fd8f4`. Magical Glass is a crafting component, not a functional placeable block. Crash recovery is not durable; unconfirmed rollback may require operator reconciliation. Client rendering, TPS and artwork rights remain outstanding.

## Ancient Altar, Pedestals and Blank Rune — December 5, 2026

- [x] Owner mapping rows 336–337 and 408: ancient_pedestal (DISPENSER), ancient_altar (ENCHANTING_TABLE), blank_rune (FIREWORK_STAR). Exact original Magic Workbench acquisition shapes: Pedestal = Obsidian / 8K Gold / Obsidian; empty / Stone / empty; Obsidian / 8K Gold / Obsidian (four output). Altar = empty / Enchanting Table / empty; Magical Lump III / 8K Gold / Magical Lump III; Obsidian / 8K Gold / Obsidian. Native identities and existing models; no asset changes. Sources: https://github.com/Slimefun/Slimefun4/wiki/Ancient-Altar , https://github.com/Slimefun/Slimefun4/wiki/Ancient-Pedestal , public recipe registration ingredient facts.
- [x] Opt in to vanilla placement via Rebar VanillaBlockItem; persist native tile-state role in PDC, reject counterfeit placement, replace one matching vanilla drop rather than generating an additional block drop. Cancel redstone dispenser output from marked pedestals. Shared shaped and shapeless machine processors refuse native pedestal inventories.
- [x] First real ritual: eight marked pedestals at cardinal offsets 2 and diagonal offsets 1, all at altar height; four native Magical Lump I at cardinal positions, four plain Stone on diagonals, held plain Obsidian catalyst. One native Blank Rune. Sources https://wiki.ccnetmc.com/en/Slimefun/Magic and https://slimefun.page/item/414-blank-rune . Original implementation, no imported code.
- [x] Deliberate performance-oriented adaptation: use first slot of each persistent dispenser inventory (remaining slots empty) instead of floating entities and animation. Allow stacked ingredients, one consumed per ritual. Instant result to player storage, capacity preflight, no timer, no orb/display entity, no forced chunk loads. Source snapshots all rechecked before writes; verified sequential debit then player storage credit; on failed credit, verify rollback before refunding pedestal inputs. No crash-durable multi-inventory transaction or claim integration certification.
- [x] Native regression source checks acquisition grids/yields, marker identity, real block layouts including invalid or unmarked pedestals, excluded machine use, exact stacked/repeated ritual quantities, missing/wrong inputs, counterfeit lump, stale catalyst, full player storage, and new guide links. Real Paper dispenser inventories and simulated player storage, not connected-player placement or claim plugin tests.
- [x] Exact-head Ancient Altar CI passed on [run 47593212007](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47593212007) at `7fdc7b9c`. Actual native placement, break/drop, hopper, redstone and restart behavior require focused live tests (tile markers are stored on block states). Visual effects, cross-region synchronization and asset rights remain outstanding.

## Elemental Rune progression and Essence of Afterlife — December 5, 2026

- [x] Verified owner mapping rows 409–415 (ancient_rune_air, earth, fire, water, ender, lightning, rainbow; FIREWORK_STAR) and 259 (essence_of_afterlife; GUNPOWDER). Keep native IDs and existing models.
- [x] Exact nine-cell gameplay recipe positions and yields from public original recipe facts, independently implemented: https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java and https://github.com/Slimefun/Slimefun4/wiki/Ancient-Altar . Blank 1, Air 4, Earth 4, Fire 4, Water 4, Ender 6, Lightning 4, Rainbow 1, Essence 1. Fire consumes Earth Rune; Lightning requires Air and Water; Rainbow consumes Ender Rune; Essence combines the four elements with a Necrotic Skull. All nine displayed ingredients consumed, including water buckets and flint and steel; no implicit container byproducts in this milestone.
- [x] Generalize altar into immutable recipe catalog. Index by held catalyst material, snapshot the eight pedestals once, match all nine exact native or plain items in fixed north-to-south order, preflight selected output quantity and reuse existing verified multi-inventory debit/credit/rollback. No rotation or mirror auto-match for asymmetric patterns. No new timers, entities, chunk loading, or dependency. Retain the Blank Rune regression.
- [x] Shared Ancient Altar ritual catalog and Magical Items pages, English names, explicit central catalyst and output quantities. All seven new runes are craftable magical components; their downstream active powers, Rainbow blocks, Soulbound and Enchantment Rune behavior are not claimed implemented. Essence is a crafting component.
- [x] Native regression source independently verifies exact grids/yields and mapped identities, executes all nine recipes in real marked pedestal inventories, uses actual prior rune outputs to craft dependent runes and Essence, rejects mixed positions and fake catalyst, tests insufficient combined capacity and rollback, and verifies guide topology.
- [ ] Exact-head CI pending. Connected player, claim and region safety, persistent tile restart, live TPS, renderer and artwork rights remain outstanding. No release or pack rewrite.

## Ancient Altar — hopper isolation and persisted ritual regression — December 5, 2026

- [x] Native pedestals are manual-only: cancel InventoryMoveItemEvent for either endpoint only if it is a marked native dispenser. Ordinary dispensers retain hopper behavior. Fast inventory-type filter before any tile read; check the target chunk is loaded; no scans, background work or chunk tickets in production. Guide explicitly describes this restriction.
- [x] Extended existing real ticking hopper fixture: a hopper attempts to insert three Stone from above and another to extract three authentic Magical Lump I from below a native pedestal. Check unchanged source/ingredient and empty receiver after 50 ticks, while the ordinary Enhanced Crafting Table output transfer still succeeds. Test-only forced chunk already used by the fixture.
- [x] Stage a separate remote Ancient Altar with two ingredient sets and consume one set before the existing clean shutdown. On second boot check the central marker, all eight pedestal markers, exact remaining native/vanilla ingredients and empty slots; complete the remaining ritual and reject replay. Simulated player storage is recreated, not persisted. Existing two-boot smoke requires both new markers.
- [ ] Exact-head CI pending. Real player placement, break/drop, live claim integrations, actual redstone behavior, arbitrary hopper networks, abrupt crash recovery and TPS remain unverified. No new dependencies, resource pack changes or releases. Manual-only hopper policy is intentional, not a claim of historical automatic pedestal behavior.

## Ordered altar rotations and final mapped advanced runes — December 5, 2026

- [x] Preserve concurrent elemental rune/Essence and hopper-isolation/restart milestones. Add mapped row 416 Soulbound Rune and row 417 Enchantment Rune (FIREWORK_STAR, native identities, unchanged pack).
- [x] Soulbound ritual: Magical Lump III / Essence of Afterlife / Magical Lump III; Ender Lump III / Ender Rune / Ender Lump III; Magical Lump III / Essence / Magical Lump III. Enchantment: Magical Lump III in four corners, Magical Glass on four cardinal pedestals, Lightning Rune catalyst. One result each. Source: public original recipe registration ingredient facts, no imported implementation.
- [x] Correct the fixed-compass limitation: the official altar usage description permits either axis while retaining ingredient order (https://github.com/Slimefun/Slimefun4/wiki/Ancient-Altar). Match all eight cyclic starting points, including cardinal/diagonal interchange, without moving the catalyst or accepting arbitrary permutations. Reuse one cached snapshot and bounded catalyst-indexed matching. No new scans, timers, tasks, entities or dependencies.
- [x] Eleven shared ritual guide entries, matching native item names and actual result quantities. Native regression source asserts independent grids, 88 rotated real-inventory crafts, rejection of reflected and scrambled rings, stale catalysts, existing capacity/rollback tests, and actual dependency output consumption including two separately crafted Essence items and a Lightning Rune.
- [ ] Exact-head CI pending. Soulbound and Enchantment acquisition only: their item-application effects are not yet implemented. Villager Rune has no verified mapping in this owner pack and requires Strange Nether Goo; do not invent its identity or claim complete magic. Live restart/placement, cross-region ownership, claim integration, connected-client behavior and TPS still require verification. No production release or pack rewrite.

## Soulbound and Enchantment Rune effects — December 5, 2026

- [x] Preserve the eleven existing native rituals, ordered rotations, pedestal hopper isolation and restart tests. Complete actual application effects of the two mapped advanced runes.
- [x] Deliberate performance adaptation of ground-item rune use (https://github.com/Slimefun/Slimefun4/wiki/Ancient-Runes): hold one durable, nonstackable equipment item in main hand, authentic rune in offhand, sneak + Swap Hands (F by default). Use only proposed swap output fields, no direct hand writes, dropped-entity search, animation or background tasks. Require permission, survival/adventure, unchanged proposed original swap inputs and exact rune. Failure cancels without consuming rune. Normal swaps remain vanilla.
- [x] Soulbound uses versioned Slimeworks PDC and a lore line. Reject repeat binding and Curse of Vanishing; protection follows the equipment. Paper death hook moves marked drops into native items-to-keep list and removes them from drops once; skip cancelled or keepInventory deaths. No respawn inventory cache. Other plugins removing drops or stripping metadata, and actual death/respawn, repair, trading and Rebar swap integration require connected-client testing.
- [x] Enchantment randomly improves one compatible vanilla enchanting-table enchantment by one level, capped at its normal maximum. Exclude curses, conflicts and custom enchantments; preserve existing over-level enchantments and metadata. Registry-tag candidates cached at enable; future normally tagged enchants on a compatible target are included. No candidates means no debit. One-increment distribution is an intentional balance choice, not historical RNG parity.
- [x] Guide notes, permission, localization and native regression source: fake rune/lore, repeated binding, vanishing curse, exact one-rune consumption proposal, native armor identity, conflicting/maxed/over-level enchants, permission/creative/cancel/stale swap guards and death drop conservation. Existing altar ritual acquisition tests cover both runes.
- [ ] Exact-head CI pending. Recent elemental/rotation/persistence runs were superseded by concurrent commits; verify full suite at current head. Real player hand swaps, death/respawn, third-party protection and TPS not certified. No new dependencies or resource-pack changes; no release.

## Advanced rune guide startup regression — December 5, 2026

- [x] Diagnosed actual failed [build #87](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47594411925): compilation, unit tests, pack and direct JAR validation passed, but the Paper startup guide constructor rejected eleven notes against its ten-note limit. No gameplay regression was reached in that run.
- [x] Move altar note generation into a pure shared helper, retain seven common instructions and three specialized application instructions, keep the existing hard ten-line validation. Add JVM unit regressions covering every currently registered ritual, counts, orientation, manual-only pedestal loading and distinct advanced rune instructions. No gameplay, model, dependency or packaging changes.
- [ ] Combined native CI pending at the corrected head. Elemental runes, hopper isolation, restart persistence and advanced rune effects still require a successful full-suite run. Connected-player death/respawn, claim integration, renderer, live TPS and artwork rights remain outstanding.

## Synthetic Shulker Shell — December 5, 2026

- [x] Advanced rune guide startup regression corrected and verified by full [build #88](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47595195075) at `ef9eaf24`. Native advanced rune, altar rotations and restart/hopper fixtures passed.
- [x] Preserve owner mapping row 543 SYNTHETIC_SHULKER_SHELL, native slimeworks:synthetic_shulker_shell, SHULKER_SHELL, existing model. Independently author the documented altar recipe: Ender Lump III corners, Ender Rune north/south, Reinforced Plate east/west, Turtle Helmet catalyst. One shell. Public original recipe registration provides ingredient facts; no imported implementation.
- [x] Use Rebar's public VanillaCraftingIngredientItem marker on a dedicated item subclass so the shell participates in ordinary vanilla Shulker Box crafting. No extra recipe listener, tick work, or broad opt-in for other native items. Guide describes mixed natural/synthetic shells.
- [x] Extend independent twelve-ritual fixtures, all eight rotations, actual dependency bank (spend two produced Ender Runes), shared guide counts, note-budget unit coverage and real Paper recipe matching for two synthetic shells and either mixed order; verify registered Rebar marker and plain vanilla box result.
- [ ] Exact-head CI pending. Actual connected-client crafting, shift-clicking and interactions with third-party recipe listeners remain unverified. Live TPS, claim integrations and artwork rights still outstanding. No new dependencies, release or resource-pack rewrite.

## Magic Sugar and Ender Backpack — December 5, 2026

- [x] Synthetic shell and twelve-ritual full suite passed [build #89](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47595458539) at `c0ba5b49`.
- [x] Owner mappings row 41 MAGIC_SUGAR (slimeworks:magic_sugar, SUGAR) and row 35 ENDER_BACKPACK (slimeworks:ender_backpack, PLAYER_HEAD). Preserve existing asset definitions. Exact public recipe facts: Enhanced Crafting Table top row Sugar, Redstone, Glowstone Dust -> one Magic Sugar; Magic Workbench four Ender Lump II corners, leather cardinals, chest center -> one Ender Backpack.
- [x] Magic Sugar uses Paper's native FOOD and CONSUMABLE item components, normal 1.6 second use, always edible, no nutrition/saturation, Speed V for 600 ticks. No timer, bespoke potion refresh, extra debit or ordinary sugar modification. Speed V is selected from documented food behavior (some servers use different balance): https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Magic-Sugar . Native item consumption and other plugins may affect the live experience.
- [x] Ender Backpack main-hand right-click air opens the actual player's vanilla Ender Chest inventory. Air-only deliberately preserves block/machine interactions; require correct current held item, permission, non-spectator and no denied item use. No copied inventory, hidden data storage, entities or scans. Normal InventoryOpenEvent protection remains applicable.
- [x] Both recipe entries share their existing station and Food / Magical Gadgets categories. Native fixture covers independent grids and crafting, native model and consumable components, wrong station, counterfeit, and direct Ender Chest identity plus denied/stale/ordinary-item guards. XP and prior altar/machine checks retained.
- [x] Exact-head Magic Sugar and Ender Backpack CI passed on [run 47596560385](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47596560385) at `805f4f82`, including native Paper/Rebar fixtures and two separate staged installation artifacts. Connected-client eating, actual Ender Chest opening and third-party protection still require verification. No new dependencies, pack rewrite or release.

## Persistent native tile placement and drop integrity — December 5, 2026

- [x] Output Chest placement previously accepted a Rebar ID alone even if its Slimeworks item schema or metadata differed. Require the authentic cached current template and a valid stack quantity; recognized invalid items cancel placement. Altar/Pedestal placement now likewise cancels recognized invalid native items instead of silently allowing vanilla placement. No migration or model-only identity.
- [x] Both tile-marker writers reject unknown preexisting marker values, use non-forced block-state updates and re-read the resulting marker. Existing schema-1 chest and ritual role markers remain unchanged. Output Chest break handling replaces only a single plain vanilla chest drop, never a modified or multi-item stack supplied by another plugin. No new entities, tick work or dependencies.
- [x] Extend real-Paper-block native fixtures for old/future item schema rejection, unknown persisted marker preservation, successful normal marking and modified/multi-item drop conservation. Existing hopper, restart, capacity and merge tests remain.
- [x] Exact-head CI passed on [run 47599041465](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47599041465) at `24b942c6`: Java 25 unit tests, staged pack/mapping, direct JAR validation and native Paper/Rebar transactions all passed. Test placement and drop callbacks use synthetic events and real block state, not connected-client placement or other plugins. Unknown markers are excluded from native routing/rituals; no general quarantine or migration tool. Modified native items intentionally require explicit future recovery rather than automatic placement. Live TPS, crash durability, third-party protection, artwork rights and client rendering remain open. No release or pack change.

## Persistent marker primitive-type guard — December 5, 2026

- [x] Guard Output Chest and Ancient Altar/Pedestal marker reads with typed `has(key, INTEGER)` before `get`. Paper's [26.3 PDC API](https://javadocs.papermc.io/paper/26.3/io/papermc/paper/persistence/PersistentDataContainerView.html) permits an exception if an existing key cannot be read as the requested type. A malformed or future non-integer marker must not throw in normal tile recognition, block placement or nearby output routing. Retain untyped presence checks in the writers so existing foreign-typed values are never overwritten.
- [x] Extend native real-block fixtures for Chest, Altar and Pedestal with a string-valued marker. Assert recognition/routing rejection, native placement cancellation and exact preservation of that string; restore the clean fixture and continue the existing successful placement tests.
- [x] Exact-head primitive-type guard CI passed on [run 47604096392](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47604096392) at `be6520c4`. These guards do not quarantine unknown tiles from ordinary vanilla use, repair corruption or provide migration. No new scanning, scheduled work, dependencies, asset changes or platform changes. Live TPS, connected-client tests, crash recovery, third-party protection and artwork rights remain open.

## Infernal Bonemeal — December 5, 2026

- [x] Owner mapping row 418 INFERNAL_BONEMEAL, slimeworks:infernal_bonemeal, BONE_MEAL, existing model. Original altar recipe from public ingredient facts: Nether Wart / Earth Rune / Nether Wart; Magical Lump II / Bone Meal / Magical Lump II; Nether Wart / Blaze Powder / Nether Wart. Eight per ritual. https://github.com/Slimefun/Slimefun4/wiki/Infernal-Bonemeal and https://slimefun.page/item/424-infernal-bonemeal .
- [x] Functional event-only growth. Main-hand native meal advances one immature Nether Wart age (using the actual Ageable maximum); deliberate deterministic one-stage balance, no area growth or repeated tasks. Mature crop, invalid/old/fake item, non-survival/adventure mode, denied permission or stale inventory does not consume the meal. Deny native meal fallback to ordinary vanilla bone meal, preserve unrelated block use.
- [x] Dispatch cancellable BlockGrowEvent and player-attributed BlockFertilizeEvent before debit. Reject changed event proposals, crop data or held storage snapshots; reuse verified storage-only inventory commit, non-forced block-state write, refund only when no growth and exact debited storage still confirmed. Same-crop reentry rejected within call stack. Not crash-durable and not a guarantee of every claim plugin; no forced chunk loads or new background tasks.
- [x] Add native real-crop fixture covering every age, maturity, protection cancellation, altered proposal, permission/mode, stale/ordinary item, failed debit, offhand and last-item consumption. Extend 13-ritual rotation/dependency, guide topology and note-budget tests.
- [ ] Exact-head CI pending. Connected-client interaction, Rebar/claim integration, crash recovery, real TPS and artwork rights remain outstanding. No release or resource-pack changes.

## Native Rainbow Blocks — December 5, 2026

- [x] Owner-mapped rows 424–429: six normal rainbow families. Eight matching white blocks around an authentic Rainbow Rune yield eight native blocks. Public recipe facts: https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java ; https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Rainbow-Blocks . No imported implementation.
- [x] Register six actual native Rebar block/item pairs; use the pinned public block storage and lifecycle API (https://pylonmc.github.io/documentation/reference/blocks/creating-new-blocks/). Exact current item template before placement. Disable display entities; native color changes preserve pane connections/waterlogging and glazed facing. Refuse foreign-material replacement and drop the native item.
- [x] One event-fed loaded-block round-robin task, starts on first load/place and stops when empty. Configurable cap 32 checks per five ticks, phase every 20 ticks, animation off switch; no per-block tickers, world/entity scans, chunk tickets or new dependencies. Large installations may be temporarily out of phase under the cap; deliberately prioritize TPS. This decorative feature does introduce bounded recurring work when loaded.
- [x] Six real altar and Magical Gadgets guide entries, 19 total rituals. Native regression source exercises exact recipe quantities, real ritual processing, actual Rebar placement, all 16 colors, drop identity, preserved block state, ordinary block exclusion, bounded batches, disabled animation, idle shutdown.
- [x] Exact-head CI [run 47604717430](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47604717430) at `be963371` passed both Infernal Bonemeal and Rainbow native fixtures, full two-boot suite, JUnit, and separate JAR/pack staging. Actual client, unload/reload of colored blocks, explosion/piston/WorldEdit interaction, live TPS and protection integration not certified. Seasonal palettes remain pending. No pack rewrite or release.

## Rainbow animation admission backpressure — December 5, 2026

- [x] Bound the event-fed animation queue itself, not just the per-tick work: `rainbow.max-tracked-blocks` defaults to 4096 and clamps to 1..16384. One entry per position; duplicate registration at capacity replaces the entry without increasing its size. Overflow blocks remain native, craftable, breakable and static, with no retained overflow backlog. They may join on a later load/place when room exists. Warn once per plugin instance rather than once per overflow placement.
- [x] Rotate an existing entry before updating its physical block; remove only the same instance when stale or failed, so no reinsertion can undo synchronous lifecycle removal or exceed the cap. Shutdown permanently closes the queue to later callbacks. Existing 32 checks per five ticks and idle stop remain unchanged; no extra task, scan, chunk ticket or dependency.
- [x] Extend real Paper/Rebar rainbow regression source to test a cap of two with six native blocks, duplicate admission, unchanged overflow color/drop identity, no hidden waiting list, later readmission and shutdown. No platform, asset or release changes.
- [ ] Exact-head CI pending. The cap intentionally sacrifices animation for excess blocks (no immediate backfill). Large-scale profiling, actual chunk unload/reload, restart of colored blocks, connected-client behavior and protection integrations still outstanding.

## Rainbow native restart fixture — December 5, 2026

- [x] Admission cap exact-head CI passed on [run 47608431225](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47608431225) at `55d15cea`.
- [x] Extend the isolated two-boot Paper/Rebar harness to stage all six native rainbow block families in a separate remote chunk with non-base colors. Check reconstructed Rebar identities, palette membership, authentic drops, disabled display entities, and saved glazed orientation after clean shutdown and reload; verify subsequent color changes and ensure a nearby ordinary colored wool block retains vanilla identity and color. Do not require an exact animation phase across restarts.
- [x] Require explicit first- and second-boot rainbow fixture markers in the smoke script. Test-only change: no production scheduler, dependency, pack, namespace or version changes.
- [ ] Exact-head CI pending. Actual scheduler re-admission during arbitrary chunk unload/reload, connected-client rendering, third-party protection, live TPS and crash durability remain unverified.

## Christmas Cookie prerequisite — December 6, 2026

- [x] Previous six-family rainbow restart fixture passed exact-head [CI 47609066748](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47609066748), commit `58a0b78`.
- [x] Owner mapping row 319 CHRISTMAS_COOKIE, slimeworks:christmas_cookie, minecraft:cookie, assets/slimeworks/items/christmas_cookie.json. Register real native item with normal vanilla cookie food/consumable components, no bespoke effect or scheduled task.
- [x] Public observable recipe facts from https://slimefun.page/item/319-christmas-cookie and Slimefun4 public recipe registration: Cookie, Sugar, Lime Dye in the top row of Enhanced Crafting Table produces 16 native Christmas Cookies. Original shared recipe planner and guide only; no copied implementation.
- [x] Link Food and Enhanced Crafting Table utility recipes; retain exact twenty core categories. Deliberate initial year-round availability (no seasonal date gates yet), permitting future Christmas rainbow ritual progression without changing the root layout.
- [x] Native regression source checks exact recipe, authentic model and identity, vanilla nutrition, exact 16-item output, replay rejection, and rejection of modified and native input cookies. Registry and shared guide links checked.
- [ ] Exact-head CI pending; real-client eating/rendering and holiday rainbow recipes not yet implemented or certified. No production timer, resource pack rewrite, dependency or version changes.

## Christmas Rainbow Blocks — December 6, 2026

- [x] Christmas Cookie exact-head CI passed [run 47611304177](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47611304177) at `5cf5aced`, including Java 25, Paper 26.3, Rebar 0.46.1, native behavior and separate JAR/pack staging.
- [x] Extend the native rainbow family registry using owner mapping rows 430–435 (six white-base `rainbow_*_xmas` models); each uses its own native Rebar identity and the existing bounded shared animation task. No new scheduler, dependency, or resource-pack rewrite.
- [x] Implement the documented Christmas ritual layout: red dye / Christmas Cookie / green dye; matching white block / Rainbow Rune / matching white block; green dye / Christmas Cookie / red dye. Two blocks per ritual. Public recipe references: https://slimefun.furryrefuge.com/item/RAINBOW_WOOL_XMAS and https://slimefun.furryrefuge.com/item/RAINBOW_CONCRETE_XMAS . Original shared ritual planner, no imported code.
- [x] Deliberately retain year-round crafting as for the Christmas Cookie; use white/red/green as a selected seasonal palette, not a verified historical animation sequence. Existing six ordinary palettes unchanged. Shared guide exposes all 25 rituals without adding root categories.
- [x] Extend native fixtures for independent layouts and exact yields, fake vanilla cookie rejection, seasonal model identity, palette containment, pane waterlogging/connection and glazed orientation, bounded queue, authentic drops and two-boot persistence for twelve native block families. Extend guide topology and lore limit tests.
- [x] Christmas rainbow native CI passed on [run 47618621981](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47618621981) at `fbc07dfd` after correcting the stale guide category count from 12 to 18. Java 25, pack integrity, direct JAR, native Paper/Rebar and clean two-boot harness passed. Live TPS, real-client behavior, claim compatibility, actual historical Christmas palette parity, abrupt crash recovery and artwork rights remain unverified. Other seasonal editions remain planned. No production release.

## Shared inventory commit stale-plan defense — December 6, 2026

- [x] Recheck source and destination snapshots at the shared commit boundary, before any writes; stale or unreadable snapshots return false without restoring outdated data. Apply the same rule to local and player-storage commits. Reject identical inventory objects passed as both source and destination.
- [x] After debit verification, recheck output snapshot immediately before credit; if a synchronous callback changed the output, leave that destination untouched and attempt verified source rollback. Existing rollback-after-credit safeguards remain intact. This is bounded synchronous defense-in-depth, not cross-thread locking, physical alias detection across distinct wrappers, or crash durability.
- [x] Add five fault-injected native-harness scenarios: stale source, stale destination, stale local plan, same-object alias, and destination change during debit. Existing 17 write/rollback scenarios retained. No new scheduler, namespace, dependency, resource pack or platform version change.
- [x] Exact-head CI passed on [run 47623515194](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47623515194) at `21e2ba2c`: Java 25/JUnit, pack integrity, JAR packaging and native Paper/Rebar smoke suite passed. Connected-client, real protection plugins, TPS and art provenance remain unverified. No production release.

## Immutable output delivery snapshots — December 6, 2026

- [x] Deep-copy both output snapshots at proposal construction and on access, including each mutable ItemStack. Reject unequal snapshot lengths. Compare the internal preflight snapshot without exposing it, and acquire private copies once per external commit. No new scheduler, dependency, namespace or resource-pack change.
- [x] Add fault-injected native coverage for mutation of both original and returned arrays and their item amounts, an exact successful debit/credit after attempted tampering, and mismatched lengths. Require both stale-plan and immutable-delivery markers in the smoke script.
- [x] Exact-head CI passed on [run 47628070273](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47628070273) at `9efde9a3`: Java 25/JUnit, pack integrity, direct JAR packaging and native Paper/Rebar suite passed. This addresses proposal isolation, not cross-thread access, arbitrary external plugin callbacks, or crash durability. Live TPS, connected-client, third-party protection and artwork rights remain outstanding. No production release.

## Physical container alias guard — December 6, 2026

- [x] Before a two-inventory commit, compare block holders by world UUID and coordinates using the pinned Paper Inventory.getHolder(false) and BlockInventoryHolder APIs. Separate wrappers of the same placed block cannot debit/credit that inventory twice. Reject combined DoubleChestInventory sources/destinations rather than risk overlap with a half; native Output Chests are already single-chest-only. Storage-to-output commits also reject combined destinations. Holderless or arbitrary third-party wrappers are not generally identifiable; this is not a general alias guarantee. Holder lookup failures reject the plan without writes. No new tasks, scans, dependencies, pack changes or platform changes.
- [x] Add real Paper fixture with two independent wrappers of the same chest, plus a valid transfer to a distinct dispenser with exact quantity checks and a proxy combined-chest rejection fixture. Require SLIMEWORKS_PHYSICAL_INVENTORY_ALIAS_PASS in the existing smoke suite. Existing fault proxies expose a null holder.
- [x] Exact-head CI passed on [run 47633866597](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47633866597) at `b330f328`: unit tests, pack and mapping, direct JAR packaging and native smoke suite passed. Connected-client, third-party wrappers, crash durability, representative TPS, protection integrations and artwork rights remain outstanding. No production release.

## Source transaction snapshot isolation — December 6, 2026

- [x] Reject null or unequal-length source plans at the shared single- and two-inventory commit boundaries before inventory writes. Copy each caller-owned source snapshot and its ItemStacks before read/write callbacks in the shared commit implementation. Verification and rollback use only these private copies; callbacks cannot inflate a refund by editing the caller's original plan. Applies to dispenser and storage-only player commits. Existing destination isolation and physical alias checks remain.
- [x] Add fault-injected native coverage for caller-side array and stack mutation during debit followed by failed credit, successful local commit despite caller mutation, and malformed source plans rejected with zero writes. Require `SLIMEWORKS_SOURCE_SNAPSHOT_PASS` in smoke CI.
- [x] Exact-head CI passed on [run 47639386746](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47639386746) at `9ad8a3dc`: Java 25 unit tests, pack verification, direct JAR packaging, native Paper/Rebar smoke suite and separate artifact staging. Extra copying is bounded by inventory size; no timers, scans, dependencies, platform or pack changes. This does not protect against arbitrary external writes to live inventories or provide crash durability. Live TPS, client behavior, protection integrations and artwork rights remain open. No production release.

## Post-credit debit verification — December 6, 2026

- [x] Recheck the source after output credit verification. A synchronous callback that changes or restores the debit must not report a successful transaction. Attempt existing verified output rollback, then refund only if the source still matches the debited snapshot. Preserve unexpected source contents and log reconciliation rather than overwrite unrelated edits. No new timers, scans, dependencies, platform or asset changes.
- [x] Extend the existing mandatory source-snapshot native marker with three injected credit callbacks: successful credit with changed source, throwing credit with changed source, and successful credit with fully restored source. Require exact rollback of output and no source overwrite.
- [x] Exact-head CI passed on [run 47644018939](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47644018939) at `2ab287bd`: Java 25 unit tests, pack integrity, direct JAR, native Paper/Rebar transactions and both artifact uploads succeeded. Conservative refund withholding may leave a consumed ingredient requiring manual reconciliation; arbitrary plugin writes to the output, cross-thread edits and abrupt crash recovery are not solved. Live TPS, real client, protection integrations and artwork rights remain outstanding. No production release.

## Powered machine planning — December 6, 2026

- [x] Inspect pinned Rebar 0.46.1-26.3 electricity API availability; retain existing platform and no Pylon dependency. Add original immutable PoweredCycle planner with bounded one-step work, exact integer energy debit, overflow rejection, zero-debit blocked/starved/completed states, and five JUnit regression methods. No runtime registration, scheduler, persistence, guide or resource-pack changes.
- [x] Document [powered machine integration gates](POWERED-MACHINES.md), including explicit energy commit, reserved inputs, pending output, replay prevention, lifecycle and chunk/backpressure requirements.
- [x] Exact-head CI passed on [run 47650000487](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47650000487) at `a3602f74`. No actual energy generation, storage, network integration, powered machine or restart durability is implemented by this primitive. Do not expose the energy category as playable until an actual verified machine exists. Existing release gates remain.

### Rebar energy API native characterization
- [x] Inspect pinned Rebar network and node API: watts, interval-adjusted producer callbacks, cached consumer allocation flag. Identify potential storage acceptance/debit unit mismatch and document as an integration gate, not a verified upstream bug.
- [x] Add CI-only native network probe for exact producer debits across funded/zero-supply/restored/disconnected states, and log a bounded partial acceptor offer, accepted quantity and producer debit. Require probe completion before native first-boot passes; storage mismatch remains an explicit blocker rather than a conservation pass. Dispose all fixture nodes; no global manager tick or scheduler override, no production registration or dependency changes.
- [x] Exact-head [CI 47655150615](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47655150615) at `bd93f9a6` passed single-load transitions and full native suite. Storage diagnostic confirmed `interval=5 offered=5.0 accepted=1.0 producerDebit=0.25 conserved=false`; storage integration is blocked. A passing diagnostic is not a passing conservation check.
- [x] Add bounded competing-load native fixture (20 W source, 10 W and 15 W loads), first and cached tick diagnostics, fully funded and zero-supply transitions, cleanup, and mandatory smoke markers. No production code or platform changes.
- [x] Exact-head [CI 47660948009](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47660948009) passed at `7f651053`. Both first and cached competing-load ticks debited 5.0 rather than the 2.5 delivered to the funded consumer. This confirms a separate energy conservation blocker; fully funded and zero-supply transitions passed.
- [x] Added a CI-only mixed producer/consumer/storage fixture to independently check residual offer and conservation when a funded consumer competes with a partial storage acceptor. One bounded acceptance, cleanup in finally, no production code or platform changes.
- [ ] Mixed-network fixture exact-head CI pending. Storage and competing-load accounting must be resolved before registering any powered machine; actual network tick scheduling, lifecycle/unload persistence, graph scalability, and durable energy/recipe commits remain unverified. Continue unrelated core gameplay while blocked. No production release.

## Valentine and Halloween Rainbow Blocks — December 6, 2026

- [x] Owner mapping rows 436–447 establish twelve additional native item/model identities: six pink-base `rainbow_*_valentine`, six orange-base `rainbow_*_halloween`. Register via the existing family catalog; all four palettes use the same bounded queue, with no new scheduler or dependency. Preserve ordinary and Christmas IDs and palettes.
- [x] Original shared altar recipe implementation from public observable ingredient facts: Valentine red dye / poppy / pink dye; Halloween orange dye / pumpkin / black dye. Both use two matching white blocks, one Rainbow Rune and mirrored bottom row; each produces two native blocks. Reference: https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java . White recipe input is independent from seasonal output material.
- [x] Valentine palette pink/magenta, Halloween orange/black. Year-round crafting is a deliberate choice consistent with existing Christmas content. Update localization, guide notes and exact guide counts (37 total altar rituals, 30 Magical Gadgets entries). No artwork changes.
- [x] Extend native regression source across all 24 families, exact independent recipe layouts, wrong seasonal ingredient rejection, actual native placement, palette membership, drop identity, pane state, glazed orientation, queue budget/fairness, clean restart and ordinary-block isolation; update note-budget tests. Test blocks occupy bounded grids in loaded chunks.
- [ ] Exact-head CI pending. Live TPS, actual connected clients, claim/protection integration, arbitrary unload/reload and abrupt crash behavior remain unverified. No powered machine registration or production release.

## Rainbow slabs and stairs prototype — December 6, 2026

- [x] All 24 existing rainbow blocks passed exact-head [CI 47668691616](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47668691616) at `24bd6915`.
- [x] Owner requests eight additional Slimeworks-exclusive slab/stair types across four palettes. Add original collision-state manifest (3 slab, 40 stair states), deterministic generator (688 models + 688 render definitions + 8 planned inventory definitions), offline tests and native Paper collision-mask fixture; require its smoke marker. Preserve the current release ZIP and gameplay registry.
- [x] Document native shape carrier, Rebar packet-overlay rendering candidate, proposed shaped recipes, safe double-slab placement/drop requirements and client/performance gates in [RAINBOW-SHAPES.md](RAINBOW-SHAPES.md).
- [ ] Exact-head CI pending. No playable slab/stair items, actual packet animation, new resource pack release or registration claimed. Live client rendering, slab merging, neighbor changes, protection, and load remain open.

## Table Saw interaction and chunk admission — December 6, 2026

- [x] Skip unsupported held items and denied click events before inspecting the world; reject unloaded Table Saw anchors before material or support-block reads. Existing loaded-neighbor checks remain. No per-tick work, new recipe, registry, asset or dependency changes.
- [x] Extend the existing mandatory native Table Saw fixture with direct listener invocation using a proxy Player and real Paper storage: denied block/item use, missing permission, offhand/left click, stale held stack, two exact successful cuts, vanilla GUI suppression and blocked storage. Add an unloaded-anchor sentinel which throws on any material or support access. Exact-head CI pending; sentinel does not demonstrate actual live chunk unload/reload or protection-plugin compatibility.
- [ ] Connected client, real protection integrations and live TPS measurements remain required. No production release.

## Rainbow shape packet texture candidate — December 6, 2026

- [x] All 43 collision states and offline generated-model tests passed exact-head [CI 47669579199](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47669579199) at `f9d02cc0`; the subsequent Table Saw build also passed.
- [x] Implement eight planned family definitions with cached per-color/per-state model keys, and an unregistered native Rebar block candidate selecting the existing generated asset paths. Phase changes update packet-texture metadata without writing physical block state. No per-block scheduler or eager entity initialization on phase-only visits.
- [x] CI-only registry/placement fixture exercises all eight families, actual Rebar packet texture initialization and state/phase refresh, exact carrier data preservation, and foreign block rejection. Test schemas are removed after use; require the native texture marker in smoke CI.
- [x] Exact-head [CI 47675707366](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47675707366) at `df796eb5` passed Java 25 unit tests, resource-pack integrity, native Paper/Rebar smoke including the texture marker, and both artifact staging steps.
- [ ] Production shape registration, survival crafting, slab merging and drops, restart persistence, resource-pack staging, no-pack fallback, client packet delivery/appearance, and TPS profiling remain gated. No release asset or existing animation queue changes.

## Rainbow shape geometry reconciliation — December 6, 2026

- [x] Compare actual initialized packet item model to the desired geometry/palette model instead of relying on phase changes alone. Repair stale same-phase geometry and clear foreign-carrier overlays; preserve all physical block data and retain the unloaded-chunk guard and lazy texture initialization.
- [x] Extend the native fixture across all eight families: remove manual refresh between geometry states, check packet air metadata on foreign carrier, then restore a valid carrier at the prior phase and verify the correct model without physical writes.
- [ ] Exact-head CI pending. No production registration, new scheduler, dependencies or release changes. Actual client appearance, viewer delivery, survival placement/stacking/drops, protection, restart, resource-pack integration and load tests remain gated.

## Shared rainbow shape animation budget — December 6, 2026

- [x] Geometry reconciliation passed exact-head [CI 47679690158](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47679690158) at `046d2b5b`.
- [x] Generalize the existing event-fed animation queue to full native rainbow blocks and candidate native shapes, dispatching the appropriate update without creating a new scheduler. One queue cap and bounded batch budget cover both, and old-instance unload/break callbacks cannot remove a newer entry.
- [x] Native fixture exercises mixed real Rebar placement/break events, exact two-entry FIFO batches, cap/duplicate/disabled behavior, later overflow readmission, preservation of top/waterlogged slab and oriented corner stairs, lazy texture initialization, foreign-carrier eviction and idle shutdown. Require the new mixed-queue smoke marker.
- [ ] Exact-head CI pending. No production shape registration, resource-pack revision or release; survival placement/merge/drop, recipe/guide, saved-world persistence, actual client rendering/fallback and measured TPS still gated. The existing Rebar texture transport retains its own traversal costs.


## Rainbow shape drop candidate — December 6, 2026

- [x] Shared animation budget passed exact-head [CI 47681812936](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47681812936) at `4d6eee9e`.
- [x] Implement candidate native drop hook: one item for stairs or single slabs, two for double slabs, no drop on foreign carriers, unloaded chunks or no-drop contexts. Temporary native item registrations exercise all 43 geometry states for each applicable palette family; check repeat-call isolation and exact native identity. Require the drop marker in CI.
- [ ] Exact-head CI pending. Direct callback checks do not verify actual survival item delivery or establish that a double slab was paid for; matching-family placement and merge accounting remain release blockers. No production registration, mapping, resource-pack changes, scheduler, dependency or release changes.

## Owner resource pack v0.0.2 — December 6, 2026

- [x] Latest native shape drop-accounting candidate passed [CI 47685415470](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47685415470) at `7088df12`. Shapes remain gated.
- [x] Inspect new owner upload: 2,724 archive entries, 2,100 valid JSON documents, no CRC errors, unchanged 565-row ID mapping count. New 26.1+ head GUI sizing parity; previous extra armor-trim compatibility assets are absent, as are prototype shape models.
- [x] Reproduce exact upload locally from prior pinned checked-in input; verify SHA-256 `8c01bc299c50f69df6ca9ed814d7bbb180e25e41f6e6d2f97d725b7cbd5f892f` and identical bytes. Change Gradle staging and both workflows to require this exact output, never the old pack. Accept the exact owner ZIP directly when committed later. No unverified merging or gameplay version bump.
- [ ] Exact-head CI pending. Actual client rendering and artwork rights remain unverified. No public release.

## Direct rainbow slab merge admission — December 6, 2026

- [x] Owner pack v0.0.2 exact-head [CI 47690626658](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47690626658) at `62389a87` passed Python tests, Java build, pack integrity and mapping, native smoke, and both direct artifact uploads.
- [x] Add a read-only native direct-face slab merge preview: current loaded block identity, exact same-family item template, legal stack quantity, single slab and exposed face; detached dry double geometry. No inventory debit or world mutation. Test all faces and palettes, stair rejection, foreign items, oversized stacks and proposal isolation. Require native smoke marker.
- [ ] New exact-head CI pending. Player event wiring, protection, collision, water handling, adjacent/side merge, atomic item debit, restart and pack integration remain gated. No new scheduler, production item registration or release.


## Dry rainbow slab merge transaction preparation — December 6, 2026

- [x] Direct merge preview passed exact-head [CI 47691623216](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47691623216) at `db0bc4c6` (all build, native smoke and separate artifact steps).
- [x] Add dry-only detached merge plan with exact hand snapshot, one-item survival debit, creative no-debit, defensive geometry/item copies, stale-plan revalidation and conservative newly occupied half collision checks. Waterlogged slabs are deferred. No mutation, new registry entry or scheduler.
- [x] Native fixtures cover all four palettes, both single-slab halves, quantity/mode/water changes, single-item remainder, copy isolation and real armor stand obstruction; require smoke marker.
- [ ] Exact-head CI pending. Entity query is spatially local but density-dependent. Protection authorization, event routing, hand selection, actual debit/world write, rollback, fluid/adjacent merge handling, restart, client and load tests remain gated. No release or pack changes.


## Dry rainbow slab merge commit candidate — December 6, 2026

- [x] Dry merge preparation passed exact-head [CI 47698148957](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47698148957) at `73053b9f` (unit tests, native smoke, pack and separate artifact uploads).
- [x] Implement authorized synchronous single-slot debit and dry double geometry write with stale-plan/collision recheck, exact postconditions, replay rejection and conservative rollback/refund. No production event route or registration.
- [x] Add native fixtures for both halves and four palettes, survival/creative one/three-item stacks, unrelated slot and identity preservation, drop accounting, stale/replayed plans and injected debit failures. Require smoke marker.
- [ ] Exact-head CI pending. Actual protection authorization, player hand/event routing, block-write fault injection, physics, fluid/side merges, restart/client/load verification and asset rights remain gated. No release.

## Dry rainbow slab post-write rollback — December 6, 2026

- [x] Previous dry merge commit passed exact-head [CI 47704457775](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47704457775) at `a2b945f6`; job steps confirm unit tests, native Paper/Rebar suite, pack validation and separate artifact staging.
- [x] Claim plans before external callbacks, validate mode before final slot/geometry checks, and avoid rollback on exceptions before any write. Add native regression cases for reentry and post-write mode/slot/carrier changes across both halves and all four palettes. Require a new smoke marker.
- [ ] Exact-head CI pending. Block-setter failure injection, actual hand routing, protection, event delivery, physics, restart durability, client appearance, artwork licensing and measured TPS remain gated. No new registry entries, platform changes or release.

## Rainbow shape crafting candidate — December 6, 2026

- [x] Post-write dry slab merge rollback/reentry regression passed exact-head [CI 47710391850](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47710391850) at `3cc60421`. Owner pack v0.0.2 staging also passed.
- [x] Add original gated shape catalog: twelve single-row slab patterns and eight mirrored stair patterns for four palettes. Require matching native item/model/schema and block registration. Reuse existing bounded Enhanced Crafting Table and native Output Chest commit path; normal constructors exclude shapes.
- [x] Real-dispenser CI fixture exercises all 20 grids, exact six/four output, native identities, repeated stacked inputs, ordinary-listener exclusion, mixed and model-only counterfeit rejection, local and external backpressure. Require its smoke marker.
- [ ] Exact-head CI pending; production listener, guide, resource-pack extension, protection-aware player placement/merging, water handling, saved-world persistence, connected-client rendering and live TPS remain gated. No new timers, dependencies, release or owner pack changes.

## Rainbow shape recipe registry admission — December 6, 2026

- [x] Candidate crafting passed exact-head [CI 47715171865](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47715171865) at `ef7bf80b`: unit tests, native Paper/Rebar transactions, complete pack verification and separate artifact staging.
- [x] Check native concrete input item/block schema, carrier, block class and exact template before constructing gated shape recipes from registered items. Native fixture rejects missing and incompatible shape block schemas, then restores the test-only schema and exercises all twenty grids.
- [ ] Exact-head CI pending. Negative concrete registry tests, real player events, protection, fluids, client rendering, persistence, asset rights and live TPS remain gated. No release or platform change.

## Rainbow shape single-placement admission — December 6, 2026

- [x] Candidate crafting and registry admission passed [CI 47715171865](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47715171865) and [CI 47716972284](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47716972284).
- [x] Add dedicated gated RainbowShapeItem placement hooks with exact template, carrier/schema, existing-native, cancellation/canBuild checks at prePlace and place; disallow vanilla-to-native slab conversion (replaced slab or double carrier). Candidate recipes require the dedicated item class. No new tasks or production registrations.
- [x] Add native fixture using synthetic player placement contexts, actual pre-place protection event, native shape creation and real Rebar break/drop delivery. Verify all eight families, late cancellation, modified item rejection, unchanged geometry and one-item drops, and reject both halves of a vanilla slab as a merge source. Require new smoke marker.
- [ ] Exact-head CI pending. Full player event delivery, authorized merge adapter, survival debit, fluid/neighbor handling, connected-client rendering, restart and new pack/guide integration remain gated. No change to the owner v0.0.2 pack or release.

## Gated rainbow slab interaction adapter — December 6, 2026

- [x] Route dry direct-face main-hand interaction snapshots through an explicit authorization callback and stable selected hotbar slot into the existing merge commit. Reject denied clicks, unsupported modes and stale selection; suppress vanilla placement for prepared candidates. No production event registration or default-allow protection policy.
- [x] Add native fixture with real Bukkit storage and native slab geometry, synthetic player/authorization, both halves and all four palettes. Require new CI marker for refusal, slot/mode changes, survival debit, creative and replay checks.
- [ ] Exact-head CI pending. Real protection integration and event dispatch, client synchronization, water/adjacent handling, restart durability, pack/guide integration, rights and live TPS remain gated. No release or platform change.

## Rainbow shape saved-world regression — December 6, 2026

- [x] Candidate placement and explicit merge interaction tests passed exact-head [CI 47722531765](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47722531765) and [CI 47722893568](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47722893568).
- [x] Extend two-boot native harness with 20 actual shape blocks across all eight families in a remote chunk; include four double slabs made through exact native debit, top/bottom single slabs and top/bottom oriented stairs with waterlogging. Register temporary schemas before remote chunk load on both boots. Validate restored native IDs, unchanged geometry, resumed palette model selection and real one/two-unit break drops, ordinary double isolation and cleanup. Require both first-boot and second-boot smoke markers.
- [ ] Exact-head CI pending. No public gameplay registration, pack extension, guide changes, production protection authorizer or release. Clean shutdown persistence is not crash atomicity; client and load verification remain open.

## Rainbow shape guide candidate — December 6, 2026

- [x] Build a detached, explicitly gated shape guide catalog using the same twenty recipe definitions as the real candidate crafting planner. Add one shared entry under Magical Gadgets and Enhanced Crafting Table utilities, with eight native item pages and 20 distinctly labelled pattern previews. Preserve the existing twenty core categories and ordinary guide links.
- [x] Supply English item names for the proposed eight native identities; test actual recipe UI input/output slots, quantity, model and native identity, station links, shared catalog reachability and no leakage into the installed guide. Require a native smoke marker.
- [ ] Exact-head CI pending. Includes the existing full restart checks. The approved owner v0.0.2 pack, production registry and merge authorization remain unchanged; client rendering and live performance have not been certified.

## Rainbow guide assertion repair and pack extension candidate — December 6, 2026

- [x] Inspect failed native CI [47723906145](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47723906145): compile, pack audit and shape crafting passed, but the detached guide assertion expected the wrong key (actual construction uses `category_magical_gadgets`). Correct key and retain exact counts; prohibit installation of validation-only guide.
- [x] Add isolated resource-pack extension builder for the exact owner v0.0.2 source. Append eight nonconflicting native mapping rows with reserved model numbers 2200566–2200573, 688 shape models, 688 render-only item definitions and eight inventory definitions. Preserve all existing member payloads and original mapping bytes; no production staging or new artifact upload.
- [x] Extend strict verifier with explicit shape-aware mode checking the exact generated set and JSON content; default audit remains unchanged. Real owner-pack tests exercise deterministic output, preservation, corrupt render rejection and source checksum gate.
- [ ] Exact-head CI pending; the approved JAR/ZIP pair remains unchanged. No production activation or verified client rendering, no-pack fallback, real claim authorization, fluid merging or live performance claim.

## Rainbow shape invisible-carrier candidate — December 6, 2026

- [x] Corrected detached guide, all twenty preview checks, shape-pack extension and full native restart suite passed exact-head [CI 47724572131](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47724572131) at `2d67e42c`.
- [x] Change experimental packet texture metadata to Rebar's standard air carrier with a dedicated leading shape selector; preserve the rest of the display stack model data and all inventory item identities. Add exact 688-case air dispatcher with empty fallback to the separate preview extension, refusing any existing conflicting member. No change to existing owner runtime asset bytes or installation output.
- [x] Update native texture, mixed queue and restart assertions for the new selector contract; extend static model/pack tests for full selector coverage and corrupt dispatcher rejection.
- [ ] Exact-head CI pending. Actual real-client appearance (with and without pack), compatibility with other packs' air routes, protection authorization, fluid merges and live TPS remain outstanding. No production registration or release.

## Rainbow slab protection bridge — December 6, 2026

- [x] Add a dedicated public Bukkit service interface and gated merge listener: explicit default-false permission, Rebar item-use authorization, exactly one live protection service, fail-closed denial/ambiguity/exception/withdrawal. Do not fake a vanilla placement event into a native block or bypass a claim with an operator check.
- [x] Extend native interaction tests across both halves and all four slab families using real Bukkit service registration, missing/ambiguous providers, explicit denial, exception, withdrawal and actual authorized one-item debit. Require the service smoke marker.
- [ ] Exact-head CI pending. Actual claim plugin adapter and connected-client tests remain unverified. Ordinary build outputs, resource-pack checksum, guide visibility and production registry are unchanged. No public release.

## Rainbow merge authorization reentrancy — December 6, 2026

- [x] Fail-closed protection bridge passed exact-head [CI 47727425006](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47727425006) at `6a943e6c`: compile, unit tests, native smoke (including protection service), full pack audit and separate artifact staging.
- [x] Guard candidate interaction processing on the Paper primary thread across listener instances, rejecting recursive candidate dispatch before a second authorization callback. Reassert event denial on completion of every claimed candidate, including when a callback resets cancellation. Release the guard in `finally`.
- [x] Extend the existing native fixture for each palette and slab half with a nested event via a distinct listener and a denial callback resetting cancellation; verify unchanged storage/geometry for rejected routes and exact outer debit. Existing smoke marker remains mandatory.
- [ ] Exact-head CI pending. This does not authorize actual claims, protect against later unrelated plugin listeners, enable production shapes, or establish Folia support or client rendering. No release or platform change.

## Opt-in rainbow shape preview distribution

- [x] Protection service and reentry regression passed exact-head [CI 47727425006](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47727425006) and [CI 47729326840](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47729326840).
- [x] Add separate paired preview JAR/ZIP, embedded SHA-256, explicit startup config gate, world marker, actual preview registry/guide/crafting and fail-closed merge listener. Ordinary release path retains exact owner pack and inactive shape schemas.
- [x] Separate preview PR workflow tests paired pack, actual installed registry, guide, twenty crafts, placement and two-boot persistence. Exactly two preview artifacts, no automatic publication.
- [ ] Exact-head ordinary and preview CI pending. Disposable test servers only; no verified connected clients, claim adapter, fluid merges, live TPS or production release.

## Preview activation negative regression

- [x] Extract and harden filesystem-only paired-artifact admission, with bounded streaming reads, conservative marker handling, and verification before registering any addon items.
- [x] Add Java unit tests for the ordinary JAR, invalid manifest, missing/oversized/incorrect pack, exact matched pair, repeat startup, mutated pack, and downgrade rejection.
- [ ] Exact-head CI pending. Existing preview startup/real-server tests remain required. No changes to the owner pack, registered gameplay outside preview, or release publication.

## Preview direct-face merge refusal

- [x] Previous admission changes passed exact-head [ordinary CI 47731180428](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47731180428) and [paired preview CI 47731180432](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47731180432) at `43e240ba`, including separate staging and actual preview startup/restart.
- [x] Claim exposed-face native slab clicks before preparation so rejected vanilla/mixed items, wet geometry, unsupported hands, stale slots and block-only denial cannot fall through to an uncancelled vanilla merge. Side/adjacent placement is outside this guard.
- [x] Extend the existing native fixture with explicit denied-event and unchanged inventory/geometry checks across four palettes and both halves. Keep the existing mandatory interaction marker.
- [ ] Exact-head CI pending. Actual client event ordering, waterlogged merging, actual claim adapters, live TPS, Folia and asset redistribution rights are not verified. No ordinary registration, release or platform change.

## Core Useful Items: Portable Crafter — December 6, 2026

- [x] Verified owner resource-pack mapping `slimeworks:portable_crafter` with PLAYER_HEAD and matching item definition. Original enhanced table recipe: Book at slot 0, Crafting Table at slot 1, seven empty slots. Observable recipe and right-click use reference: https://github.com/Slimefun/Slimefun4/wiki/Portable-Crafter and the public item recipe declaration; no implementation copied.
- [x] Native registered Portable Crafter, shared recipe catalog, English name/lore, Useful Items/utility guide navigation, explicit default-true permission and main-hand air-only use. Use Paper MenuType.CRAFTING locationless builder with reachability disabled; no deprecated openWorkbench, synthetic inventory, extra inventory copy or tick task. Keep Rebar item-use and placement restrictions.
- [x] Extend native checks for exact native model/identity, placement denial, repeated crafts, spoof rejection, local/external capacity and Output Chest routing, permission/mode/hand/cancellation/stale held-item validation. Substitute only the actual menu opening callback for proxy-player tests. Update exact ordinary/preview guide counts. Neither approved nor preview resource-pack content changes.
- [ ] Exact-head CI pending. Real connected-player native menu lifecycle, cancellation by installed third-party plugins, inventory closing/disconnect behavior and TPS remain to be tested. No release publication.

## Core components: Cloth, Reinforced Cloth and Duct Tape

- [x] Confirmed the three exact existing owner-pack native mappings and model definitions; Cloth and Reinforced Cloth use PAPER, Duct Tape uses PLAYER_HEAD. No asset modifications.
- [x] Added shared original shaped recipe definitions, English item text and guide links: one White Wool produces eight Cloth; four Cloth around one Lead Ingot produce two Reinforced Cloth; three Aluminum Dust, Slime Ball/White Wool/Slime Ball and three Paper produce two Duct Tape. Exact observed gameplay recipe facts from https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java ; implementation independently authored.
- [x] Extended core component fixture to eleven recipes, including vanilla-ingredient spoof protection, exact shape/debit/yield, local/external backpressure, and actual Cloth output used in reinforcement. Updated ordinary and experimental guide counts. No new listeners, scheduled tasks or power network dependency.
- [ ] Exact-head CI pending. Duct Tape is a craftable component only; machine repairs and downstream hazmat/backpack content are not yet implemented.

## Core Useful Items: Rag, Bandage and Splint

- [x] Textile recipes and both installation profiles passed exact-head CI 47738234965 and 47738234996.
- [x] Register existing pack IDs rag (PAPER), bandage (PAPER), splint (STICK) with independently implemented recipe catalog, English descriptions and shared guide. Observable public recipe facts: six Cloth + two String -> two Rag; two Rag + one String -> four Bandage; two Iron Ingots + three Stick -> four Splint. Reference: https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java . Observable effects documented at https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Medical-Supplies .
- [x] Main-hand right-click-air treatment: Rag/Splint heal at most 4 health points; Bandage 8. Rag and Bandage clear positive fire ticks. Explicitly respect health-regain cancellation, health maximum, permission, Rebar item-use, exact current hand, survival/adventure mode, reentry and no-benefit guards. Debit one item before effect mutation; refund only exact known debit with no observed effect, never overwrite a foreign hand. No timers or periodic scans. Custom injury, bleeding, radiation, Vitamins/Medicine remain future work.
- [x] Extend shared component suite to fourteen grids, real crafted Cloth -> Rag -> Bandage progression, local/external backpressure and spoof checks. Add synthetic-player native health/inventory fixture with actual cancellable regain event and guards/failure scenarios.
- [ ] Exact-head CI pending; live connected-player health, fire and other plugins' hooks require playtesting. No pack changes or publication.

## InfinityExpansion2 resource-pack preparation

- [x] Both medical-supply builds passed CI 47739277786 and 47739277773.
- [x] Owner supplied IE2 artwork imported into the standalone Slimeworks pack:
  125 new direct IDs, all 357 source artwork files, 485 new assets, 690 mapped IDs total.
  Original core bytes preserved except append-only atlases and mapping.
  Archive CRC, 156 PNG payloads, JSON/model/texture/equipment references checked.
- [x] Add exact-checksum optional local IE2 asset distribution task and provenance notes.
- [ ] Expanded binary still needs repository upload; no binary upload path is exposed
  by the current GitHub connector. Standard and Rainbow preview CI remain unchanged.
  No actual IE2 gameplay, client rendering or combined Rainbow preview verified.


## Core Portable Crafter menu reentrancy — December 6, 2026

- [x] Claim authentic main-hand air clicks before permission/research/menu callbacks. Share a scoped primary-thread guard across listener instances; refuse nested menu opens, snapshot the authentic item, recheck online/mode/current hand after authorization and reassert cancellation in `finally`, including on a menu-open exception.
- [x] Extend the existing mandatory Portable Crafter native fixture with a distinct nested listener, callback cancellation reset, injected menu-open exception and successful subsequent click. No additional scheduler, inventory mutation, dependency, asset or registry changes.
- [ ] Exact-head CI pending. A synthetic opener exercises the callback boundary, not a real client crafting menu or actual third-party InventoryOpenEvent ordering. Later listeners may still alter event cancellation. Guard is Paper primary-thread only; Folia, client lifecycle, asset rights and measured TPS remain unverified. No release.

## Combined resource-pack distribution

- [x] Standard and preview CI 47743339768 and 47743339647 passed Portable Crafter recursive-opening protection.
- [x] Make the reviewed local IE2 pack an automatic input of the ordinary two-file distribution when present; preserve exact core fallback if default input absent and fail closed for invalid or explicitly missing IE2 input. CI/release audits check selected input.
- [x] Allow the exact expanded IE2 pack as the Rainbow preview generator base; preserve its existing member bytes and append eight disjoint native mappings, 688 render-only definitions, and the existing air dispatcher. Preview JAR digest pairing retained.
- [ ] Exact-head CI pending. Full expanded integration test executes when the exact binary is available. No binary upload or redistribution permission asserted; remote builds without the approved input remain core-only, no IE2 gameplay registration.

## Core preparation: Tin Can and dairy crafting

- [x] Previous combined-pack selection preview passed CI 47746390481; the ordinary exact-head run was still in progress when this cycle began. Expanded IE2 pack binary/remote coverage remains outstanding.
- [x] Add Tin Can (native ID `slimeworks:can`, PLAYER_HEAD), Heavy Cream (SNOWBALL), Cheese and Butter (PLAYER_HEAD), using the existing approved mapping and model definitions. Independently authored exact recipe grids: 8 Tin Ingots surrounding empty center -> 8 cans; 1 Milk Bucket -> 2 cream; Milk Bucket + Salt -> Cheese; Heavy Cream + Salt -> Butter. Observable recipe facts from the public Slimefun item recipe declarations. No external implementation imported.
- [x] Extend local craft planner with explicit remainder-slot reservations; each milk input returns one plain empty Bucket to its original input cell, separate from the primary output, for both local and Output Chest crafts. This is a deliberate documented container-preservation rule; no new drop entity or extra write outside the existing transaction. Add unit tests for reserved cells and blocked output.
- [x] Prevent native Heavy Cream from falling through to vanilla snowball throwing or dispenser projectile use. Plain snowballs and Dropper transport remain unaffected. English guide links and native tests exercise acquisition, exact debit/remainder, full output, spoofing and cream guards.
- [ ] Exact-head standard/preview CI pending. Actual client projectile handling, medicine/vitamins behavior and custom radiation remain unimplemented/unverified. No resource-pack changes or release.

## Vitamins and Medicine core progression

- [x] Verified the owner pack reserves `slimeworks:vitamins` on NETHER_WART and `slimeworks:medicine` on POTION. Preserve both exact IDs/carriers and all pack bytes.
- [x] Add independently implemented exact recipe grids (Tin Can, Apple, Red Mushroom, Sugar -> Vitamins; Vitamins, Glass Bottle, Heavy Cream -> Medicine), native item registration, Useful Items and shared Enhanced Crafting Table guide. Observable recipe/effect facts from public Slimefun recipe declarations and the Medical Supplies wiki.
- [x] Extend guarded treatment to four hearts, extinguishing and targeted Poison/Wither removal; retain beneficial effects and ordinary cancellation semantics. Native effect removal vetoes are respected; refund only if there was no benefit and the original state/debit are confirmed. No injury/radiation system yet.
- [x] Vitamins cannot fall through to planting or brewing. Medicine retains normal POTION drinking, takes over the completed main-hand consume event, suppresses the default debit/replacement and spends the exact potion in exchange for one glass bottle before treatment. Reject changed item, cancellation, unrelated replacement, stale selection, missing permission and no benefit. Protect both advanced medical identities from vanilla brewing.
- [x] Add native synthetic interaction fixtures for targeted effect changes, denied cures, native drinking route and bottle return, plus actual dispenser and Output Chest progression (Tin Can + Heavy Cream -> Vitamins -> Medicine) and brewing guards.
- [ ] Exact-head CI pending. Actual connected-player drink completion, plugin interaction order, potion-removal cancellation on real clients and live TPS remain unverified. Radiation treatment deliberately inactive. Expanded IE2 binary still not tracked; no release or automatic redistribution.

## Medical treatment reentrancy and cancellation hardening

- [x] Share the primary-thread treatment guard across listener instances and acquire it before permission/research callbacks. Snapshot the authentic expected stack before authorization. Reassert cancellation in `finally` for claimed treatment clicks and completed medicine consumes, including callback mutation or exceptions.
- [x] Extend the mandatory native medical fixture with cross-instance recursive direct calls, nested interactions and nested drinking, callbacks that clear the outer cancellation, exact one-item debit and a single glass bottle. No changes to resource-pack assets, registry or scheduled work.
- [ ] Exact-head ordinary/preview CI pending. Connected-client drinking and later unrelated plugin listeners remain unverified; no Folia or measured TPS claim, no release.


## Shared native menu dispatch — December 6, 2026

- [x] Previous medical reentrancy and cancellation changes passed exact-head [ordinary CI 47748573946](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47748573946) and [preview CI 47748573966](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47748573966) at `a2ebf195`.
- [x] Share the scoped Paper primary-thread menu dispatch guard between Portable Crafter and Ender Backpack. Claim authentic air interactions before permission/research callbacks; Ender Backpack now checks native Rebar research authorization, player availability, exact current hand and spectator state before opening the existing server-owned Ender Chest. No copied inventories, tasks or writes to player storage.
- [x] Extend the native magical utility fixture with offline and post-authorization stale-hand checks, same- and cross-menu recursion in both directions, cancellation reset, injected open failure, subsequent successful open and unchanged Ender Chest contents. Preserve the existing mandatory smoke marker.
- [ ] Exact-head ordinary and preview CI pending. Synthetic player callbacks do not verify connected-client menu lifecycle, actual third-party InventoryOpenEvent ordering, later event listeners, Folia or live TPS. No registry, resource-pack, platform or release change.

## Knowledge Flask exchange admission — December 7, 2026

- [x] Previous shared native menu dispatch passed exact-head [ordinary CI 47750230411](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47750230411) and [preview CI 47750230393](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47750230393) at `740049dc`.
- [x] Scope Flask of Knowledge XP exchanges to the Paper primary thread, with a shared synchronous reentrancy guard acquired before permission and inventory callbacks. Require permission and an online survival/adventure player even for direct exchange calls; revalidate the selected slot and storage before committing. Suppress vanilla use of exact native flask templates on denied/offhand interactions; preserve cancellation after callbacks. Ordinary XP bottles remain unaffected.
- [x] Extend the existing required native knowledge-flask fixture with recursive permission and XP callbacks, offline/permission/stale-slot rejection, cancellation reset, injected permission exception and subsequent successful redemption. Existing XP and storage fault tests remain in place.
- [ ] Exact-head ordinary and preview CI pending. No connected-client verification; stale-schema carrier suppression and rollback under unrelated third-party storage/XP edits need separate review. No release, pack, platform or registry change. Folia unsupported.

## Knowledge Flask rollback conflicts — December 7, 2026

- [x] Previous exchange admission passed exact-head [ordinary CI 47756672937](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47756672937) and [preview CI 47756672924](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47756672924) at `31465120`.
- [x] Restrict rollback to recognizable before/attempted storage snapshots and valid expected XP states. Unknown or unreadable state is not overwritten; retain credit-before-debit-refund ordering and reconciliation logging. A conflict may deliberately leave the debit spent rather than risk duplication or erase another plugin's changes.
- [x] Extend mandatory native flask fixture with four post-write conflict cases (unrelated inventory edits during fill/redeem and unrelated XP changes during fill/redeem), preservation and subsequent successful exchange. Existing before/after/ignored-write fault checks remain.
- [ ] Exact-head CI pending. XP rollback recognition uses level/progress for filling and total points for redemption; same-value third-party changes cannot be distinguished, writes can still trigger third-party callbacks and there is no crash-atomic persistence. Stale-schema suppression, actual connected-player XP, Folia and measured TPS remain open. No asset, platform or release change.


## Knowledge Flask native carrier protection — December 7, 2026

- [x] Previous rollback conflict changes passed exact-head [ordinary CI 47764653023](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47764653023) and [preview CI 47764653006](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47764653006) at `2e8ba8ea`.
- [x] Split native carrier recognition from exact-template exchange admission. Known native flask IDs on their respective vanilla carriers cannot fall through to ordinary item use even when schema metadata is outdated; no migration or XP exchange for stale templates. Cancel native filled-flask projectile launches and native flask dispenser actions; keep ordinary bottles, model-only lookalikes and dropper transport unchanged.
- [x] Extend mandatory native knowledge-flask fixture with stale schema PDC, both hands, XP/storage conservation, synthetic projectile and dispenser events, ordinary carriers, visual-only lookalikes and dropper transport.
- [ ] Exact-head CI pending. Synthetic events do not establish actual projectile/dispenser delivery, event priority against third-party plugins, or connected-client synchronization. Test these on a disposable server, including water/honey bottle filling and XP throwing; no Folia or measured TPS claim. No platform, registry, pack or release change.


## Infernal Bonemeal carrier and transaction admission — December 7, 2026

- [x] Previous knowledge-flask carrier protection passed exact-head [ordinary CI 47772820004](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47772820004) and [preview CI 47772820001](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47772820001) at `1d6af2e7`.
- [x] Block native Infernal Bonemeal (including stale schema) from vanilla dispenser fertilization; preserve ordinary bone meal and dropper transport. Claim a shared Paper-primary-thread guard before permission callbacks, restore claimed interaction cancellation, reject offline/dead players and revalidate debit and crop before updating.
- [x] Extend existing mandatory native fixture with cross-listener recursion in permission and growth callbacks, exception recovery, cancellation reset, stale-schema rejection, offline denial and dispenser/dropper differentiation.
- [ ] Exact-head ordinary and preview CI pending. Synthetic player and dispenser events are not actual client or redstone delivery; real protection plugins, crash-atomic storage, Folia, artwork rights and representative TPS remain unverified. No dependency, platform, registry, pack or release change.


## Manual Gold Pan transaction admission — December 7, 2026

- [x] Previous Infernal Bonemeal carrier/transaction admission passed exact-head [ordinary CI 47781775935](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47781775935) and [preview CI 47781775897](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47781775897) at `f7d8351a`.
- [x] Scope both manual pans to the Paper primary thread and loaded target chunk; share a bounded reentry guard before authorization and block-break callbacks. Require an online living survival/adventure player in the target world, matching exact tool and selected slot; revalidate target/hand before roll and before world mutation. Restore claimed event cancellation even after a callback exception. No change to reward odds or ordinary machine panning.
- [x] Extend the existing mandatory synthetic interaction suite for both gravel and soul sand with offline/creative rejection, protection and roll callback slot changes, permission failure recovery, recursive cross-listener/adjacent-block attempts, cancellation reset and exact reward/tool conservation.
- [ ] Exact-head CI pending. Synthetic players and block-break callbacks do not establish connected-client or actual claim-plugin behavior. Block removal and entity spawning are not crash-atomic; external item spawn cancellation and identical-value world changes cannot be reconciled automatically. Folia, asset rights and representative TPS remain unverified. No platform, registry, pack or release change.


## Advanced rune swap admission — December 7, 2026

- [x] Previous manual Gold Pan transaction admission passed exact-head [ordinary CI 47791415205](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47791415205) and [preview CI 47791415233](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47791415233) at `62ad157e`.
- [x] Scope claimed advanced-rune swaps to the Paper primary thread with a shared synchronous guard; snapshot both hands and selected slot before authorization, revalidate online/living/sneaking/mode, live inventory and proposed swap outputs before applying the native event-only transaction. Denied or exceptional claimed swaps remain cancelled. Ordinary swaps and rune odds are unchanged.
- [x] Extend the mandatory native fixture for cross-listener recursion in authorization and enchantment selection, stale hand/slot/proposal rejection, offline/dead players, failure cancellation and subsequent successful use. No direct inventory write or new scheduled work.
- [ ] Exact-head CI pending. Synthetic swaps cannot verify actual client F-key delivery, subsequent third-party listener edits or crash-atomic item retention. Death-drop reconciliation, Folia, asset rights and representative TPS remain separate outstanding work. No asset, registry, platform or release change.

## Soulbound death-list overlap — December 7, 2026

- [x] Previous advanced rune swap admission passed exact-head [ordinary CI 47800513706](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47800513706) and [preview CI 47800513671](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47800513671) at `d65eca61`. Both jobs and all verification steps succeeded.
- [x] Reconcile overlapping Paper death drop and keep lists by object identity: remove a bound drop already retained by reference without adding a second entry; repeated references in drops are transferred at most once. Equal but distinct equipment remains separate. Preserve existing keep entries, ordinary drops and current schema admission. Work is linear in the two event lists, temporary state only, no player/world scan or scheduled work.
- [x] Extend the mandatory native advanced-rune fixture for pre-retained references, repeated references, distinct equal items, ordinary drop/keep preservation, replay, unknown schemas and identical list aliasing.
- [x] Exact-head ordinary [CI 47811611800](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47811611800) and paired preview [CI 47811611828](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47811611828) passed at `c68a191e`, including native death-list and restart checks. This conservative reference policy assumes repeated references describe one stack; it cannot distinguish a copied item from a legitimate equal separate item or repair duplicates already present in the keep list. Actual connected-player death/respawn and third-party listener ordering, cancelled/keepInventory behavior in live events, crash persistence, Folia, asset rights and TPS remain unverified. No dependency, platform, registry, pack or release change.

## Soulbound schema admission — December 7, 2026

- [x] Check the primitive PDC type before reading the native `slimeworks:soulbound_schema` value. Only integer version 1 on eligible equipment grants retention; malformed/future values cannot throw during the death-drop scan or grant protection.
- [x] Reject applying a new Soulbound Rune to any already-present unsupported marker. Preserve existing PDC and both hands; no implicit migration or downgrade. Ordinary unmarked equipment can still be bound and authentic version 1 remains already-bound. Enchantment selection and death-drop reference reconciliation remain unchanged.
- [x] Extend the mandatory advanced-rune native fixture with STRING, LONG, zero and future integer markers, rejected application and swap with exact original contents, and mixed death drops containing malformed items before a valid bound item. No new assets, dependencies, timers or world scans.
- [x] Exact-head ordinary [CI 47817510612](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47817510612) and preview [CI 47817510706](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47817510706) passed at `2687cdcd` (all jobs and steps). Unsupported bound markers remain ordinary death drops, not silently retained or repaired. Actual repair/anvil/grindstone/crafting semantics and connected-player death/respawn, other plugins, crash durability, Folia, TPS and artwork rights remain unverified. No production release.

## Soulbound anvil conservation — December 7, 2026

- [x] Keep the native anvil responsible for costs and inventory changes; filter preview and raw result-slot extraction by the same bounded two-input rule. An authentic bound primary may be renamed, repaired or enchanted only when the proposed same-material single equipment result remains validly bound and does not have Vanishing Curse. Never consume a marked sacrifice, silently rewrite unknown schema data, or create a binding from unmarked inputs. Ordinary unmarked anvil operations and input recovery remain unchanged.
- [x] Extend the mandatory advanced-rune fixture with native ItemStack proposals and synthetic Paper anvil prepare/click events, stale result rejection, ordinary/valid result admission, malformed marker inputs, distinct bound sacrifices, left/shift/number-key extraction and input recovery. No inventory write, scheduler or external dependency.
- [x] Exact-head [ordinary CI 47821446862](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47821446862) and [preview CI 47821446869](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47821446869) passed at `83fada20`, including all native verification and staging steps. This is a deliberate conservative anvil policy, not a claim of historical Slimefun repair parity. No live client or actual native anvil repair cost/XP debit has been tested; other plugins can change later events. The guard checks the binding and carrier, not every third-party metadata field. Grindstone, crafting repair, smithing, automatic/custom repair, Folia, representative TPS and artwork rights remain separate outstanding work. No platform, assets or production release changed.

## Soulbound vanilla grindstone conservation — December 7, 2026

- [x] Use the nondeprecated Paper `org.bukkit.event.inventory.PrepareGrindstoneEvent` and raw result-slot click guard. Do not rewrite metadata or perform manual item/XP transactions. Single marked durable equipment in either slot may be disenchanted only when the proposed result retains current schema and material, is one eligible item and lacks Vanishing Curse. All two-input operations involving any binding marker are deliberately refused; ordinary unmarked operations and input recovery remain native.
- [x] Extend mandatory advanced-rune native fixture with both input positions, malformed/future markers, fabricated/stripped/cross-material binding, two-input combinations, ordinary inputs, synthetic preview and click proposals, stale second-slot changes, left/shift/hotbar/offhand/drop extraction and input recovery. No scheduler, inventory writes, registry or pack change.
- [x] Exact-head [ordinary CI 47832439458](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47832439458) and [preview CI 47832439469](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47832439469) passed at `19accd29`. This is conservative Slimeworks behavior, not a historical Slimefun parity claim. Native grindstone output metadata, actual connected-player XP/recovery and later plugin listeners remain unverified. Crafting repairs, smithing, automatic/custom repair, Folia, TPS and asset rights are still open. No production release or platform change.

## Soulbound native crafting-grid conservation — December 7, 2026

- [x] Refuse vanilla crafting recipes that involve any current, malformed or future Soulbound marker in their inputs or output. This deliberately blocks grid repairs and foreign recipes that could consume bound equipment. No automatic schema changes or output metadata reconstruction. Ordinary unmarked recipes and ingredient recovery remain native.
- [x] Guard preparation and raw result slot zero of the player 2x2 and workbench 3x3 grids (including Portable Crafter); recheck inputs and current output on extraction. Guard the redstone Crafter separately through its native pre-craft event and own local inventory. No direct debit, output write except clearing a disallowed player preview, scheduler, dependency or world scan.
- [x] Extend the mandatory advanced-rune native fixture with synthetic prepare/click events on both grid sizes, stale previews, malformed/future/current markers, fabricated output, ordinary recipes, input recovery, pre-cancelled events and synthetic automated Crafter events. Real Paper ItemStacks, proxy inventories and block state. See Paper API docs for PrepareItemCraftEvent and CrafterCraftEvent; exact pinned compilation is pending.
- [x] Exact-head [ordinary CI 47842934177](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47842934177) and [preview CI 47842934196](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47842934196) passed at `3e64acd9` (all jobs and steps). This conservative policy may refuse third-party recipes that intentionally preserve a binding. Actual connected-player crafting, shift-craft iteration, redstone Crafter delivery and cancellation, subsequent plugin listeners, smithing and custom/automatic repair are unverified. Folia, asset rights and live TPS remain outstanding; no platform, resource pack or release change.

## Soulbound native smithing conservation — December 7, 2026

- [x] Validate smithing previews and raw result slot three with the same three-input admission rule. For bound equipment, accept a same-carrier native proposal or one of nine explicit diamond-to-netherite transitions with the upgrade template and ingot, only if the result remains validly bound and lacks Vanishing Curse. Refuse marked template/addition, unsupported schemas, fabricated/stripped bindings, and bound Slimeworks equipment with the native item schema until its smithing identity policy is defined. Ordinary unmarked smithing and input recovery remain native. No output reconstruction or manual item debit.
- [x] Extend mandatory advanced-rune native fixture with ordinary and binding-preserving proposals, incompatible material changes, malformed input markers, stale additions, custom equipment refusal, prepare and left/shift/hotbar/offhand/drop result clicks, prior cancellation and recovery. Consulted Paper 26.3 SmithingInventory and PrepareSmithingEvent API; exact pinned compile pending.
- [x] Exact-head [ordinary CI 47855301810](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47855301810) and [preview CI 47855301867](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47855301867) passed at `9da6015b` (all jobs and steps). Synthetic result proposals do not verify that the native server actually preserves a binding on trim or upgrade, validates all metadata, consumes inputs correctly on a real player action, or protects against later plugin overrides. Same-carrier custom recipe validation remains the native recipe engine's responsibility. This is a conservative Slimeworks policy, not historical Slimefun parity. Folia, custom equipment smithing, asset rights, crash durability and measured TPS remain outstanding. No platform, pack, registry or release change.

## Core salted Jerky family — December 7, 2026

- [x] Implement six native Beef, Pork, Chicken, Mutton, Rabbit and Fish Jerky IDs and their exact cooked carriers from the owner mapping CSV (2200019–2200024). No model or asset bytes changed. Six shared Enhanced Crafting Table recipes use one authentic Salt plus one corresponding plain cooked meat; one output. Fish uses cooked cod. Guide Food and station entries share the same pages. No addon gameplay.
- [x] Native Paper FOOD component preserves each carrier's normal hunger points and sets saturation to 20, capped by native hunger. Deliberately permit eating at full hunger; retain the carrier's normal consumable animation and debit. No tick job, custom inventory mutation, or effect listener. Exact recipe placement and full-hunger permission are documented Slimeworks choices; no claim of full historical parity.
- [x] Extend mandatory native dairy/can fixture with all six actual dispenser crafts, repeat routed crafting, blocked output, sugar spoofing, native-meat substitution rejection and authoritative registry/model/component checks. Extend ordinary and preview guide graph assertions. See baseline for observable public references.
- [x] Exact-head [ordinary CI 47868285848](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47868285848) and [preview CI 47868285496](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47868285496) passed at `fdbde05d`. Native data component tests are not connected-player consumption, saturation, or client appearance verification. Fish salmon alternative not implemented. Artwork redistribution clearance, Folia, TPS and release gates unchanged.

## Kelp Cookie and Monster Jerky — December 7, 2026

- [x] Add native Kelp Cookie and Monster Jerky, exact owner CSV IDs 2200025 and 2200043, COOKIE and ROTTEN_FLESH carriers; existing pack untouched. Four dried kelp and one sugar yield two cookies; native salt and plain rotten flesh yield one jerky. Shared station and Food pages, exact grid, instant/no-energy processing.
- [x] Kelp Cookie preserves ordinary cookie components. Monster Jerky replaces the vanilla rotten-flesh consumable effects with native Hunger removal and Saturation I (5 ticks, 100%); preserve base nutrition and allow consumption at full hunger. No extra listener or manual inventory debit. Consulted Paper 26.3 component and registry API; exact pinned compile pending.
- [x] Extend required native food fixture for exact native components, local and routed yield, repeat consumption of recipe ingredients, rejection of custom substitutes, blocked outputs and both guide graphs. Update manual validation and observable reference baseline.
- [x] Exact-head [preview CI 47879677439](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47879677439) passed at `c8c06d45`. [Ordinary CI 47879677468](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47879677468) compiled, passed unit tests and pack audits, but failed the final Food category cardinality check: expected 8, actual 10. The individual ten-entry assertion and shared specialty recipe page checks already passed; the later dairy/food transaction fixture did not execute.
- [ ] Client consumption, actual potion effect timing/removal, later plugin interactions, client appearance, Folia, asset rights and TPS remain unverified. No platform or release change.

## Specialty food native verification correction — December 7, 2026

- [x] Inspect the failed standard job (146840696606) and exact-head guide implementation. Update the independently asserted final Food category count from eight to ten, matching two original entries, six salted jerkies and two specialty foods. Keep all per-recipe identity, shared page, exact-count and planned-category guards; no assertion removed or weakened.
- [x] Exact-head [ordinary CI 47891472551](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47891472551) and [preview CI 47891472367](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47891472367) passed at `1bb764d0`. The corrected standard native fixture verifies the actual local/routed specialty food transactions and native consumption component assertions. No gameplay, dependencies, pack, platform or release change.

## Fortune Cookie — December 7, 2026

- [x] Add native Fortune Cookie (owner mapping row 13, 2200014, COOKIE, `slimeworks:fortune_cookie`); preserve existing pack bytes. One plain paper and one plain cookie in the Enhanced Crafting Table yield one cookie. Food and station share its page, exact grid and guaranteed instant output.
- [x] Native cookie nutrition/debit unchanged. An exact-template, uncancelled PlayerItemConsumeEvent at MONITOR sends one randomly selected original English fortune message. No item, money, XP, effect or inventory reward; no direct inventory write, delayed job or retained player state. No handler for ordinary, model-only or unsupported-schema cookies. No other plugin's cancellation changed.
- [x] Extend required dairy/food fixture for real dispenser local/routed crafts, blocked output, recycling rejection, current PDC/model/template and normal food components, synthetic main/offhand message delivery and cancelled/foreign/stale cookie rejection. Update both standard and preview guide cardinality/links and reference/manual notes.
- [x] Exact-head [ordinary CI 47902930626](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47902930626) and [preview CI 47902930640](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47902930640) passed at `9ce8cf38`. A consume notification is observational, before the final native debit; later listener cancellation or replacement can still invalidate it, and no live client consumption or artwork rendering is asserted. Diet Cookie depends on Elytra Scale progression and remains planned; Folia, TPS, artwork rights, PR reconciliation and release gates remain open.

## Elytra Scale prerequisite — December 7, 2026

- [x] Register only the native `slimeworks:elytra_scale` ingredient (owner CSV row 419, 2200420, FEATHER). Preserve existing asset bytes. Add Ancient Altar acquisition from four Ender Lump III, two Phantom Membranes, two authentic Air Runes and one Feather catalyst. Exact chosen ring and single output are documented independent decisions. No vanilla crafting opt-in.
- [x] Add shared Magical Gadgets and Ancient Altar recipe page with existing bounded transaction instructions. Preserve Magic Items entries and ordered core categories. No new listener, world scan, timer or dependency. Diet Cookie and craftable Elytras remain planned.
- [x] Extend mandatory native elemental ritual fixture with eight rotations, actual crafted Air Rune dependencies, exact yield/identity, model-only ingredient refusal and blocked storage conservation; update standard and preview guide graphs and manual/reference notes.
- [x] Exact-head [ordinary CI 47912006514](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47912006514) and [preview CI 47912006483](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47912006483) at `469e1d84` compiled and passed pack validation, but native runs failed on stale Rainbow fixture counts: ordinary expected 37 rituals rather than 38; preview expected 31 gadget entries rather than 32. The standard fixture stopped before the full run completed; preview restart was not verified.
- [ ] Synthetic player storage and native tile fixtures are not connected-client/protection-plugin testing; actual rendering, redistribution clearance, Folia, representative TPS and release gates remain open. No platform or release change.

## Elytra Scale cross-fixture verification correction — December 7, 2026

- [x] Inspect both failed job logs (146951727121 and 146951726749). Align the Rainbow native ritual count to 38 and require the exact Scale ritual once. Align installed preview gadget count to 32 and Rainbow shape catalog index to 31; check both the Scale and shape page keys and retain the eight-group assertion.
- [x] Correct the separate detached-preview ordinary-guide leakage check to 31 entries and explicitly require the Scale page and absence of the gated shape catalog. Preserve the unchanged installed root check, exact independent guide counts and all recipe, identity, placement, conservation and restart assertions.
- [ ] Corrected exact-head CI pending. No production code or pack bytes changed; the new altar dependency chain and complete ordinary/preview runtime suites must pass before expanding the Diet Cookie recipe. No production release. Actual player/client testing, Folia, rights and representative TPS remain open.

## Diet Cookie — December 7, 2026

- [x] Corrected Elytra Scale baseline exact-head [ordinary CI 47924138373](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47924138373) and [preview CI 47924138157](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47924138157) succeeded at `7bff7257`.
- [x] Native Diet Cookie registration using owner mapping index 14 (2200015, COOKIE). Authentic Elytra Scale plus one plain cookie at Magic Workbench, not Enhanced Crafting Table. Shared Food/station page; existing transaction and routing. Native consumption preserves ordinary cookie nutrition, permits full-hunger use and applies Levitation I for 60 ticks at 100%. No scheduler, custom item debit, flight state, listener, dependency or pack changes.
- [x] Extend mandatory Magic Workbench native fixture for exact grid, PDC/model, native food and effect components, wrong station, counterfeit and future-schema Scale, native-cookie substitution, repeated local/routed craft and blocked outputs. Extend both guide graphs without moving existing entries. Exact-head compilation/native CI pending.
- [ ] Connected-client consumption, actual effect/debit/cancellation, client artwork rendering, Folia, asset redistribution rights, PR #1 reconciliation and representative TPS remain outstanding. Exact recipe layout, yield, levitation strength/duration and full-hunger use are independent decisions. No release.

## Craftable Elytra — December 7, 2026

- [x] Exact-head Diet Cookie [ordinary CI 47934779698](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47934779698) and [preview CI 47934779694](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47934779694) completed successfully at `f9e814bf`.
- [x] Implement native `slimeworks:elytra` (owner mapping index 420, 2200421, ELYTRA), ordinary carrier defaults and existing schema. One output from four authentic Scales, four authentic Air Runes and a pristine plain Leather Chestplate at the Ancient Altar. Shared Magical Gadgets/station page, no new listener, timer, dependency, pack or platform changes. Infused and Soulbound variants remain planned.
- [x] Extend independent native fixtures for all eight rotations, actual crafted prerequisite bank, exact quantities, replay, counterfeit/future-schema scales, customized catalyst refusal, full storage with released catalyst slot, native identity and ordinary/preview guide graphs. Update guide note capacity coverage and manual testing.
- [ ] Exact-head CI pending. Connected-player gliding/equipment, repairs, protection-plugin ordering, Folia, artwork redistribution rights, PR #1 reconciliation and representative TPS remain unverified. No release. Next: Infused Elytra, then independently verified Soulbound behavior and Juicer.

## Expanded owner-supplied addon artwork — December 7, 2026

- [x] Recover the exact previously expanded ordinary IE2 pack; import user-provided updated Legacy addon artwork and matching item-models mapping. Preserve prior 690 mappings and all runtime members except append-only atlas registrations and mapping CSV. Produce 2,515 mappings, 1,846 new PNG files, 4,252 models; validate archive, PNG/JSON decoding, internal references and original member equality. Reserve new model numbers at 2400000+ without modifying numeric dispatchers.
- [x] Pin expanded checksum, add default local expansion preference, explicit-path support and exact-count admission in normal and Rainbow preview distribution. Keep prior IE2 and core inputs; test invalid expanded input and optional exact binary/preview integration.
- [ ] Exact-head CI and actual remote binary staging pending; no repository binary upload or public redistribution. 16 malformed donor models excluded; 153 multiple-carrier candidates need registration-time review. No Legacy implementation or addon gameplay imported. Actual connected-client rendering remains unverified.
- [x] Previous Elytra ordinary CI 47935592461 passed. Preview CI 47935592426 failed on the stale installed shape-guide count; correction committed separately at `97460bb7` before the artwork integration. Full preview restart still needs exact-head verification.

## Infused Elytra — December 7, 2026

- [x] Exact-head ordinary [CI 47945523718](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47945523718) and Rainbow preview [CI 47945523780](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47945523780) passed at `1b8ea8f6`, including the corrected installed craftable-Elytra guide assertion. The optional expanded binary is not tracked, so those runs do not verify actual expanded pack staging.
- [x] Add native `slimeworks:infused_elytra` (reserved mapping 2200422, ELYTRA), built-in Mending I and existing wing equipment asset; preserve all other native EQUIPPABLE properties and GLIDER behavior. No tick task or repair listener. The independently chosen Ancient Altar ring uses four Magical Lump III, one Enchantment Rune, one Air Rune and two Magical Glass around a pristine authentic crafted Elytra. Produce one result; no custom, damaged, enchanted or future-schema catalyst accepted. No resource pack bytes changed.
- [x] Extend independent native ritual grid, rotation, replay, actual crafted dependency bank, counterfeit/catalyst refusal, equipment properties and full-storage replacement checks. Update ordinary and installed/detached preview guide counts and shared station links, manual checks, English lore and recipe note unit fixture.
- [ ] Exact-head ordinary and preview CI pending. Real player flight, native Mending from XP, worn/broken rendering and actual client lifecycle remain unverified. Soulbound Elytra still planned; no automatic conversion of unrelated items, release, new scheduler, platform change or Legacy implementation imported.

## Soulbound Elytra — December 7, 2026

- [x] Infused Elytra ordinary [CI 47952822799](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47952822799) and preview [CI 47952822682](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47952822682) passed at `bbb8f953`. The subsequent stacked ritual rollback/retry test commit `72e68105` is retained.
- [x] Register native `slimeworks:soulbound_elytra` (2200423, ELYTRA), existing inventory and wing asset, Mending I retained by design. Use shared binding marker helper and existing death-drop transfer, not another death handler, respawn queue, inventory copy or tick task. Independently chosen Ancient Altar recipe: pristine Infused Elytra, one Soulbound Rune, four Ender Lump III, two Magical Glass and a Phantom Membrane. Reject modified or already-bound catalysts.
- [x] Extend mandatory native ritual fixture for exact rotations, authentic crafted dependency chain, spoof/damaged/prebound rejection and full storage conservation. Verify binding, native GLIDER/EQUIPPABLE properties, distinct-equal and aliased death drop replay, and reject anvil/grindstone proposals that strip or fabricate crafted wing identity. Add shared guide entry and update standard and both preview guide fixtures; retain stacked rollback/retry tests.
- [ ] Exact-head CI pending. Native test fixtures model death-drop transfer and station proposals, not a connected-player death/respawn or native XP/repair transaction. Later plugin overrides, server crash durability, equipment rendering, Folia and measured TPS unverified. No Legacy implementation, pack edits, new scheduler or release. Next core milestone: Juicer after validation.

## Inventory rollback foreign-edit protection — December 7, 2026

- [x] Soulbound Elytra exact-head [ordinary CI 47955677017](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47955677017) and [preview CI 47955678050](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47955678050) passed at `9a636ecf` (all jobs and steps). This includes the earlier stacked altar tests; connected-player death/respawn remains unverified.
- [x] Harden the shared local/external inventory rollback: a failed setter may partially apply the transaction, but rollback must not replace unexpected third-party slot contents. Only restore if every observed slot matches its before or after plan. Unknown/read-failed states require explicit reconciliation; withhold input refund when output restoration is uncertain. Existing partial-write rollback and exact post-rollback verification retained.
- [x] Extend mandatory native external-commit fixtures with six fault cases (unexpected debit, credit and local edits, both normal-return and throw-after-write). Require exact foreign contents, no extra writes and no input refund while credit is uncertain. No new listeners, scheduled work, recipe changes or dependencies.
- [ ] Exact-head compilation and native CI pending. This policy cannot distinguish an unrelated edit identical to a planned slot state, nor undo callbacks or guarantee crash-atomic persistence. Manual reconciliation may be needed; no production readiness claim. Juicer remains the next gameplay milestone; Folia, connected players, pack rights and representative TPS remain open.

## Core Juicer — December 7, 2026

- [x] Exact-head inventory rollback ordinary [CI 47963586635](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47963586635) and preview [CI 47963586565](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47963586565) passed at `2f463bb7`.
- [x] Six native core juice items from the available owner mapping CSV rows 283–288 (2200284–2200289, POTION). No changed pack bytes or model-only station item registration. Public gameplay references: https://github.com/Slimefun/Slimefun4/wiki/Juicer and https://github.com/Slimefun/Slimefun4/wiki/Juices; upward orientation and no bottle input documented at https://wiki.ccnetmc.com/en/Slimefun/BasicMachines/Juicer.
- [x] Glass above Nether Brick Fence above upward-facing Dispenser, with a complete existing Smeltery taking precedence over ambiguous overlap. One plain fruit/vegetable in slot order, one drink; shared capacity-preflighted local/external inventory transaction. Permission defaults true, denied/offhand interactions refused. No scheduled work.
- [x] Ordinary native drink nutrition six points, saturation 3.6, normal hunger gate; golden juice has Absorption I for 400 ticks and no food benefit. Empty potion contents, explicit ordinary bottle remainder, and brewing-completion guard for native juices. Saturation, hunger gate, bottle remainder and overlap policy are independent implementation choices. No client or historical full parity claim.
- [x] Shared Basic Machines > Juicer and Food pages, six exact previews, English names and lore. Native fixture covers all six item components, real dispenser/chest capacity and exact repeated debit, spoof, orientation, overlap, permissions and synthetic brewing cancellation. Both guide graph fixtures expanded without reordering existing entries.
- [x] Exact-head ordinary [CI 47972113079](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47972113079) and Rainbow preview [CI 47972113032](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47972113032) passed at `36a5891c`. This verifies the six native item components, real local/routed dispenser transactions and synthetic brewing cancellation, not connected-player drinking.
- [ ] Connected-player drinking, native bottle delivery and effect timing, actual brewing event delivery/fuel, later plugin overrides, protection plugins, asset rights, Folia and TPS remain unverified. No release, dependency or platform version change.

## Juicer native brewing verification — December 7, 2026

- [x] Add two actual ticking brewing stands to the existing disposable, temporarily force-loaded native hopper fixture. A plain water bottle and nether wart must complete normally; the same brew with a native Apple Juice in slot 2 must emit a cancelled completion event and preserve all bottles and the ingredient. Observe server-generated events at MONITOR, not direct handler calls. Scope a five-tick brewing duration to those two test coordinates via the current Paper BrewingStartEvent API; reuse the existing 50-tick wait, unregister the probe and clear the tiles before the restart marker. No production scheduler, chunk ticket, gameplay or pack changes.
- [ ] Exact-head ordinary and preview CI pending. Mixed-batch refusal is intentional; vanilla brewing fuel spent at start is not promised refunded. This fixture does not cover actual player drinking, fuel-item consumption, custom recipes or later plugin overrides. No release or platform change.

## Elemental Staff and Water Staff — December 7, 2026

- [x] Exact-head ticking-brew validation [ordinary CI 47980214815](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47980214815) and [preview CI 47980214044](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47980214044) passed at `f988b432`, including real normal and juice-containing brewing stands.
- [x] Register the existing native mapped `staff_elemental` and `staff_elemental_water` (2200133 and 2200135, STICK). Independently authored Magic Workbench recipes: two Magical Book Covers, two Magic Lump III and one plain Stick make the base; two authentic base Staffs, two Lily Pads and Magic Lump II make one Water Staff. Shared Magical Gadgets/station pages and English lore. No pack changes.
- [x] Water Staff main-hand right-click-air clears only positive fire ticks; reusable, no inventory write, resistance effect, other entity, scheduled task or world scan. Require permission, Rebar item-use authorization, exact current template/held item, online living survival/adventure player, and cross-listener reentry guard with cancellation preservation. Base Staff has no active effect.
- [x] Extend existing mandatory native Magic Workbench and magical utility fixtures for exact grids, two actual crafted Staffs, routed and local debit/backpressure, stale/future/custom ingredient refusal, counterfeit/denied/offhand/recursive use and no-benefit behavior. Update exact ordinary/detached/installed guide fixtures.
- [ ] Exact-head compile/native CI pending. Actual connected-client air interaction and fire-tick delivery, later plugin handlers, Folia, measured TPS and client rendering unverified. Infused Hopper deferred until its bounded pickup/protection design; Fire Staff requires Lava Crystal, Wind/Storm need separate movement/effect decisions. No release.

## Lava Crystal and Fire Staff

- [x] Exact-head Elemental and Water Staff [ordinary CI 47980749505](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47980749505) and [preview CI 47980749539](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47980749539) passed at `2672d8e6`.
- [x] Confirm owner pack rows `slimeworks:lava_crystal` (2200159, PLAYER_HEAD) and `slimeworks:staff_elemental_fire` (2200160, STICK). Lava Crystal uses four Magical Lump I, four plain Blaze Powder and one authentic Fire Rune at the Enhanced Crafting Table; Fire Staff uses one authentic Crystal and two base Staffs at Magic Workbench. Exact layouts and one-item outputs chosen independently. Append new utility and magical item pages to avoid shifting existing pages. 
- [x] Native Fire Aspect V on the existing stick carrier; no separate damage, projectile, ignition, fire spread, world scan or scheduler. Built-in enchantment can be modified by ordinary server mechanics; no promise of immutable enchantments. 
- [x] Extend mandatory native Magic Workbench fixture for exact grids and native enchantment, full-grid backpressure, wrong station, counterfeit Fire Rune and Crystal, actual crafted Crystal and base Staff progression, repeated/routed Fire Staff output. Extend both ordinary and preview guide graphs with exact counts and shared recipe pages.
- [ ] Exact-head compile/native CI pending; no connected-player combat or other plugin interaction test. Actual ignition, PvP/claim protection, client rendering, Folia and representative TPS remain unverified. No pack edits or release. Next: independently design guarded Wind Staff movement and hunger cost.

## Wind Staff — December 7, 2026

- [x] Exact-head Lava Crystal and Fire Staff [ordinary CI 47981645565](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47981645565) and [preview CI 47981645479](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47981645479) passed at `363a50e8`.
- [x] Register native mapped `staff_elemental_wind` (2200134, STICK); Magic Workbench recipe from two base Staffs, two plain feathers and Ender Lump III. Reuse bounded transactions, guide and English lore. No asset, dependency or platform change.
- [x] Bounded main-hand directional launch, fixed 2 blocks/tick replacement, one food point, saturation clamp and half-second native namespaced cooldown. Honor denied interactions and food proposals; reject stale template, recursive use, vehicles, empty hunger and non-survival/adventure. Air prediction DENY is not overridden; explicit permitted click on four ordinary terrain materials is the fallback. Later velocity cancellation may still spend hunger. No per-player cache, world scans or tick tasks.
- [x] Extend mandatory native crafting and magical utility fixtures for exact grid, real crafted base Staffs, visual-only Ender Lump, local/routed capacity and repeated craft, identity/cooldown, synthetic food/velocity/cancellation, reentry, foreign edit and denial. Update standard and both preview guide graphs, baseline and manual checks.
- [x] Exact-head Wind Staff [ordinary CI 47983632585](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47983632585) and [preview CI 47983632642](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47983632642) passed at `98e4e766`, including compilation, unit/native fixtures, standalone artifact staging and preview restart.
- [ ] Real connected-client air/block event delivery, actual hunger/velocity application, anti-cheat and claim integration, Folia, TPS, artwork rights and PR #1 reconciliation remain unverified. No release. Storm Staff remains planned.

## Wind Staff fallback hardening

- [x] Capture the actual clicked terrain material and revalidate world, loaded chunk and exact material after permission/research, hunger event, cooldown and before velocity. Never force-load a clicked chunk. Recheck hunger and cooldown immediately before movement; no speculative refund after debit.
- [x] Extend the mandatory native magical utility fixture using four real server-world blocks and synthetic player interactions. Cover all supported surfaces, unrelated container, both event denial channels, callback-driven replacement before/after debit, cooldown tampering, authorization exception and guard recovery. Restore the disposable surface. No new scheduler, dependency, mapping or pack bytes.
- [ ] New exact-head CI pending. Player/network, claims, anti-cheat, Folia, asset rights and representative TPS still unverified. Exact-material replacement with the same material cannot be detected; no generic world transaction or atomic hunger/velocity guarantee. No release. Storm Staff still planned.

## Ordinary Totem of Undying ritual — December 8, 2026

- [x] Exact-head hardened Wind Staff [ordinary CI 47987488328](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47987488328) and [preview CI 47987488307](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47987488307) passed at `c26264c1`.
- [x] Add the documented craftable vanilla Totem to the Ancient Altar using an independently balanced exact ring of four Gold Blocks, two Magical Lump III, two Emeralds and an authentic Essence of Afterlife catalyst. Native recipe ID only, no fabricated item mapping, custom item registration or death handler. Shared Magical Gadgets / altar page appended without moving existing recipe pages (preview shape catalog shifts one entry).
- [x] Extend the mandatory native ritual fixture: independent grid and vanilla output, all eight rotations, actual crafted Essence, visual-only/future-schema refusal, full storage, failed-credit rollback, released-slot success and stale replay. Extend ordinary and both preview guide graphs and note capacity tests.
- [ ] Exact-head compile/native CI pending; actual player resurrection and production protection/plugin interactions remain unverified. Exact historical ring not confirmed; balance is an independent choice. Storm Staff remains deferred pending a safe native eight-charge implementation with explicit lightning/protection policy. No pack changes, dependencies, scheduler, version change, Legacy code or release.

## Totem integration fixture correction — December 8, 2026

- [x] Inspected exact-head ordinary [CI 47995505845](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47995505845) and preview [CI 47995505869](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47995505869) at `5b090bf8`. Preview passed. Ordinary compiled and passed the guide, Ancient Altar and eighteen non-rainbow ritual fixtures (including the Totem), but halted at the Rainbow fixture's stale 41-recipe assertion. No standard installation artifacts were uploaded.
- [x] Reconcile the independent Rainbow catalog fixture with 18 non-rainbow + 24 rainbow recipes (42 total); add exact unique-ID, rainbow partition and single Totem assertions. Existing recipe-specific grids, actual transactions, capacity checks and restart gates remain intact. No production code, assets or platform changes.
- [ ] Corrected exact-head ordinary/preview CI pending. Do not mark the ordinary full native suite, downstream restart or artifact staging verified until it passes. Connected-player resurrection, Staff interactions, Folia, pack attribution and representative TPS remain open. No release.

## Water Staff terrain fallback — December 8, 2026

- [x] Corrected Totem baseline exact-head [ordinary CI 48003171117](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48003171117) and [preview CI 48003171108](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48003171108) passed at `b6c9f51b`.
- [x] Address the same predicted air-interaction denial that motivated the Wind Staff fallback: Water Staff can now extinguish its holder on an allowed main-hand click on plain Stone, Cobblestone, Dirt or Grass Block. Both denial channels respected on blocks; air denial remains untouched. Share the bounded terrain capture/revalidation helper with Wind Staff; no change to its launch, cooldown, or hunger policies.
- [x] Preserve existing native item models, PDC, lore, recipes and stack templates. Update the shared guide recipe notes and manual/reference documentation, not the item lore, to avoid making pre-existing authentic staves fail strict equality. No new listener, recurring task, world scan, chunk load, dependency or platform change.
- [x] Extend mandatory native magical utility fixture with real disposable blocks for all four surfaces, dry use, chest pass-through, both denial channels, permission/offhand, visual counterfeit, callback replacement, world mismatch, authorization failure and guard recovery. Existing Wind tests still cover both terrain and debit failures.
- [ ] New exact-head ordinary and preview CI pending. Connected-client delivery, real fire extinguishing, claim/plugin ordering, same-material replacement detection, Folia and representative TPS remain unverified. Storm Staff remains deferred until its charge and real lightning safety design is settled. No release or pack changes.

## Ordinary Trident ritual — December 8, 2026

- [x] Exact-head Water Staff terrain fallback [ordinary CI 48011337775](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48011337775) and [preview CI 48011337758](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48011337758) passed at `027e54cc`.
- [x] Add one ordinary Minecraft Trident at the Ancient Altar with documented ingredients (two Nautilus Shells, two Magical Lump III, two Water Staves, one Reinforced Alloy, Diamond Sword and Nether Star). Independently arranged ring and plain Star catalyst. Native recipe key only; no additional item registry entry, pack mapping, custom combat or throwing listener. Append shared Magical Gadgets/altar page.
- [x] Extend independent native fixture for exact grid and vanilla output, all eight rotations, visual-only/future-schema Water Staff refusal, visual-only Alloy, damaged Sword, customized Star, full storage, failed-credit rollback/retry, unrelated storage conservation and stale replay. Update both preview guide fixtures, exact catalog partition and note-capacity unit test. Keep existing rune dependency chain bounded independently of newly appended recipes.
- [ ] Exact-head compile and native CI pending. Connected-player throwing, enchanting and repair, protection integrations, Folia, representative TPS and asset attribution remain unverified. No pack, platform, scheduler, dependencies, Legacy changes or release. Storm Staff remains deferred until safe charge and lightning mechanics are designed.

## Strange Nether Goo — December 8, 2026

- [x] Exact-head Trident [ordinary CI 48020855523](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48020855523) and [preview CI 48020855277](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48020855277) passed at `b4c2801a`.
- [x] Confirm available owner CSV index 533, model 2200534, PURPLE_DYE, `slimeworks:strange_nether_goo`. Register a functional barter acquisition item with current native schema, English lore and Magic Items special acquisition page. No new pack bytes or fabricated mapping.
- [x] One plain Gold Ingot and a completed nonempty barter may add one authentic Goo; configurable 5% default bonus, clamped 0..100. Independent balance choice: preserve vanilla and existing plugin loot rather than replace it. Skip cancelled/modified-input/empty/oversized outcomes; cap inspection at 16 stacks and prevent a second Goo on successful event replay. No entity spawning, world scan, per-player state, chunk tickets or scheduler. Guard direct native dye use and dispenser consumption without changing ordinary dye.
- [x] Extend mandatory native technical fixture with synthetic PiglinBarterEvent, exact deterministic 100-roll boundary, cancellation, modified/stacked input, empty/oversized loot, replay, disabled/100% chance and native PDC identity, independent clones. Extend ordinary and both preview guide fixtures; document manual checks.
- [ ] Exact-head CI pending. Real AI-driven barter events, actual dropped item delivery, vanilla crafting interactions, later plugin ordering, client rendering, asset attribution, Folia and measured TPS remain unverified. No Villagers Rune yet; no platform or release changes. Storm Staff remains deferred pending lightning/charge safety design.

## Strange Nether Goo native crafting conservation — December 8, 2026

- [x] Exact-head Nether Goo [ordinary CI 48029978310](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48029978310) and [preview CI 48029978315](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48029978315) passed at `ae32a0d5`. Inspected job steps: unit tests, native Paper/Rebar fixtures, standalone installation artifacts, paired preview and saved-world restart all passed. The barter tests are synthetic event proposals, not real piglin AI.
- [x] Reserve authentic Goo from vanilla material-only dye crafting in the existing bounded native crafting admission gate. Refuse genuine Goo inputs and unregistered Goo output proposals at 2x2/3x3 prepare, all result-slot extraction modes and native redstone Crafter events. Do not mutate ingredients or cancel recovery clicks. Preserve ordinary purple dye and model-only lookalikes; unknown/malformed schema Goo stays reserved by Rebar identity. No new listener registration, task, recipe, mapping, dependency or platform change.
- [x] Extend the mandatory native equipment/crafting fixture using real Paper event objects and native stacks, synthetic inventory/view boundaries: all 13 matrix positions, five extraction types, ingredient recovery, stale preview, current/future/malformed Goo, ordinary and model-only dye, Crafter input/output and existing binding protections. Update manual and reference baseline.
- [ ] Exact-head CI pending. These are proposal fixtures, not connected-player crafting or real redstone execution. Later plugin overrides and other dye-consumption routes are not proven; no global ban on foreign recipes/stations or migration. Villagers Rune remains planned pending safe profession/offer reset design. Storm Staff, Folia, representative TPS, artwork attribution and PR #1 reconciliation remain open. No release.

## Real redstone Crafter conservation — December 8, 2026

- [x] Exact-head Goo crafting guard [ordinary CI 48040180100](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48040180100) and [preview CI 48040180112](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48040180112) completed successfully at `5e397a2c`.
- [x] Extend the existing disposable ticking-chunk fixture with two real north-facing vanilla Crafters, separate receiving chests and single redstone block activations. Plain purple dye + white wool must create exactly one purple wool with exact input debit; authentic Goo + white wool must produce a server-generated cancelled craft and retain both complete input stacks and empty destination. Observe actual events at MONITOR; do not directly invoke the guard. Require the control to succeed; silence is not a pass. Clean fixtures before restart and require a new native smoke marker.
- [ ] Exact-head CI pending; no actual redstone verification claim until this new fixture passes. No production code, new scheduler, mapping, asset, dependency or platform change. Does not prove connected-player grid behavior or foreign plugin ordering. Villagers Rune still planned: public gameplay requires clearing trades and profession, and safe job-site/trader-state handling needs separate validation. Folia, representative TPS, pack rights, PR #1 reconciliation and release remain open.

## Real Crafter event assertion correction — December 8, 2026

- [x] Inspected exact-head [ordinary CI 48049929956](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48049929956/job/147420730332) and [preview CI 48049929797](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/48049929797) at `f99022dd`. Preview succeeded. Ordinary compilation, unit tests, pack/package checks and earlier native fixtures passed; the actual Crafter probe observed one uncancelled control and one cancelled Goo event but its additional unexpected flag was set. Because that assertion stopped verification, actual inventory conservation, downstream restart and standard artifact upload were not established. The old log does not identify which proposal differed.
- [x] Scope the proposal assertion to the exact vanilla `minecraft:dye_purple_wool` recipe on both sides, one purple wool proposal on the uncancelled control, and cancellation on the protected side regardless of its discarded proposed result. Log actual recipe key, result type, quantity and cancellation per observed event. Retain exact event counts, both grids' ingredient equality, empty remaining slots, exact ordinary destination and empty protected destination. No change to production protection or actual conservation expectations.
- [ ] Corrected exact-head CI pending. The old failure may reflect stack equality or a modified proposal; neither is established. If recipe identity, output or ingredient assertions fail, investigate the newly logged details before proceeding. No release, dependency, platform or pack changes. Connected-player behavior, real piglin bartering, Villagers Rune, Folia, asset rights and representative TPS remain open.
