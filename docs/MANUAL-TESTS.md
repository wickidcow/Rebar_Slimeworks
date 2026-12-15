# Slimeworks v0.0.1 — manual gameplay acceptance checklist

**Status: pending.** This is a human-run acceptance plan, not evidence that these checks passed.
Perform on a **disposable test server** with Paper 26.3, Java 25, upstream Rebar
0.47.0-26.3, the tested direct-install Slimeworks-0.0.1.jar, and the matching
SlimeworksResourcepack.zip. Do not replace production AlbionMC files for this test.

## Future powered-machine empty-installation rollback (inactive)

- [ ] After authentic placement and permission/protection tests exist, verify a just-provisioned, empty machine with zero work can have its exact installation UUID safely removed before any item debit. The operation must return no item, drop no block, open no GUI and leave all other PDC untouched.
- [ ] Verify missing/wrong/old installation IDs, foreign PDC, corrupt marker type, changed/filled source slots, an existing claim (even if all nine slots are later emptied), and an already-withdrawn tile cannot be released. Preserve all evidence for operator reconciliation.
- [ ] Repeat with a clean saved-world restart. This does not establish sudden-crash consistency, owner-item refund safety, or automatic repair of pending/escrowed jobs.

## Future powered-machine permission and protection checks (not active)

- [ ] Verify that a genuine powered machine item, once implemented, requires the `slimeworks.machine.place` permission (default denied) and exactly one enabled `PoweredMachinePlacementProtection` implementation registered in Bukkit ServicesManager. Missing, disabled, conflicting, throwing, slow, or refusing protection must deny; do not install a permissive bundled fallback.
- [ ] With Towny, WorldGuard, residence/region providers and other claim plugins, verify the provider checks the actual actor, exact block being replaced, supporting block, and machine key, including changing player location, permission, hand, or tile state while a callback executes. Confirm both normal and Creative/offhand/cancelled placement remain safe. Folia threading requires separate explicit implementation and tests.
- [ ] Do not treat the test-only positive policy callback as successful placement: no registered powered Dispenser item exists in this candidate, and the real native+policy entry point must still reject all current tokens.

## Native placement identity acceptance

- [ ] On a connected client, confirm a crafted authentic Output Chest still places and routes correctly, and that changing a vanilla chest name or giving it a matching item-model texture cannot create native output routing. Unsupported native item schemas should cancel rather than turn the item into a plain chest.
- [ ] Before any powered Dispenser item is registered, confirm neither an existing native Output Chest token nor a copied/disguised item can provision a powered machine. Once genuine machine items exist, test permissions, claim plugins, wrong carrier, corrupt/foreign tile PDC, dispenser hopper behavior and exact item consumption using connected players. The current candidate does not activate this listener.

## Future authentic machine placement qualification (NOT yet enabled)

- [ ] Once real powered-machine items and a permission/protection-aware placement listener exist, verify that each *authentic* new placement receives a unique server-generated installation UUID that is never read from the item metadata. Distinct machines and reinstalling at the same coordinate must never reuse one owner token.
- [ ] Verify prefilled, foreign-tagged, corrupt, already-claimed and wrong-carrier tiles refuse adoption without changing their PDC or inventory. Check stale ingredients and changed canonical recipes between provisioning and claim attachment; a failed/uncertain PDC update must not auto-retry, drop inputs or create output.
- [ ] Validate a full clean restart preserves owner/recipe evidence and stops prepared/pending/escrowed work for explicit reconciliation. Separate abrupt-crash durability, protection plugin ordering and loaded-chunk/Folia tests are required before enabling any automated production logic.

## Future operator reconciliation qualification (NOT available in this candidate)

- [ ] When powered machines and an administrator-only reconciliation workflow are implemented, verify that missing, foreign, wrong-type and corrupt saved ownership is reported without silently clearing evidence, moving items or spawning output.
- [ ] Confirm that both a source matching pre-debit and a source matching post-debit stay stopped after restart. Identically refilled inputs cannot grant another run. Test actual manual approval/release separately; the current read-only prototype never authorizes it.

## Future machine lifecycle qualification (NOT enabled in this candidate)

- [ ] When real powered machines and their recovery controls are eventually enabled, test actual connected-player block break, cancelled break, creative removal, block replacement, fluid damage, explosions, piston moves, dispenser redstone, GUI clicks/drags, hoppers from either direction, other plugins' automation and chunk unload. A protected machine must never create free drops or allow an unrecorded inventory debit. Reconcile stopped work explicitly rather than auto-refunding a possibly credited output. These are **pending live acceptance checks**, not currently playable commands or machines.
- [ ] Verify that the lifecycle listener stays unregistered and ordinary vanilla dispensers remain unaffected in the current development build. Audit existing PDC keys and foreign plugin interactions before enabling any event guard. Validate future cleanup/release separately; never remove ownership evidence solely because a tile fails to deserialize.

## Fresh-install and guide

- [ ] Boot a never-Slimefun world using only Rebar + Slimeworks. Confirm no Pylon, Slimefun4 or Slimefun Legacy dependency is required. Confirm upstream Rebar 0.47.0-26.3 and test all 24 Core Rainbow block registrations and restart recovery. The separately opted-in Rainbow preview must preserve slab/stair registration and restart behavior. Do not try Rebar 0.46 on an existing world.
- [ ] As a connected, permitted player run `/slimeworks open_guide` and `/sw open_guide` when no other plugin owns the short alias. Confirm the same existing Core / Addons page appears, then click Back to return to the original Rebar root without duplicate Slimeworks entries. The bare `/slimeworks` and `/sw` should also work. Try repeated opens after navigating elsewhere, wrong arguments, console execution, and denial of `slimeworks.guide.open`; none should create free items or mutate the inventory. Alias collisions must not replace another plugin's `/sw` command.
- [ ] In the Rebar Guide click **Slimeworks** → **Core / Addons** → **Slimeworks Core**. Confirm the selection offers only implemented Core, and Core displays all 20 categories in the specified order. Back returns through Core / Addons to the Rebar root.
- [ ] Verify exactly twenty categories and the owner's exact order from docs/PROGRESS.md.
- [ ] Confirm Back is exactly the **second top-row slot** (column 2), and Search is exactly the **second from the right** (column 8), on the Core / Addons screen, Core category screen, subcategories, Enhanced Crafting Table details and Gold Pan recipe page. Back must return to the prior page.
- [ ] Open Basic Machines > Enhanced Crafting Table: visually confirm the labeled **vertical** Crafting Table-over-Dispenser diagram and activation instructions.
- [ ] Open Tools > Gold Pan: **Back** occupies the second top-row slot and **Search** occupies the second from the top-right (eighth slot), with neutral gray header panes in the outer corners; below the header is a green-glass frame around the lowered 3 × 3 Dispenser inputs. The **processing arrow is one cell LEFT** of the output area. The right-hand side is a **3 × 3 possible-output grid (nine slots)** with the Gold Pan in the CENTER and eight gray placeholder panes. The **Enhanced Crafting Table station icon is immediately LEFT** of the bottom-right Recipe Instructions icon. Check that clicking the station opens its multiblock explanation and Back returns correctly.
- [ ] Confirm planned addons do not appear as working crafting items or grant cheat-spawnable placeholders.

## Enhanced Crafting Table — dispenser inventory

Place a **Crafting Table directly above a Dispenser** (not Dropper). Face the Dispenser in several directions.

The first available recipe is:

```text
  STONE | BOWL  | STONE
  STONE | STONE | STONE
  empty | empty | empty
```

- [ ] Insert one of each and right-click the upper crafting table with the main hand: exactly one native Gold Pan is produced **in the Dispenser**, with precisely 5 Stone and 1 Bowl consumed.
- [ ] Repeat with each ingredient stack set to 64: one Gold Pan appears, and each of the six ingredient stacks changes from 64 to 63. **Without removing that output**, right-click again: the Gold Pan output stack becomes 2, and each ingredient stack becomes 62. Repeatedly craft up to 64 outputs, consuming one set per click and never creating a free item.
- [ ] A second fast right-click without replenishing ingredients produces **no** additional Gold Pan.
- [ ] Try offhand interaction, left click, a Dropper below the table, wrong recipe shape, a **foreign item** in an otherwise-required-empty recipe slot and a renamed Bowl: no unauthorized item consumption or output.
- [ ] With enough ingredients, place an **authentic Gold Pan x64** in a required-empty slot: further crafting must be blocked, with no ingredient loss. At Gold Pan x63, precisely one additional craft should merge into that stack.
- [ ] Try two finished Gold Pan stacks in different empty recipe slots, or a fake renamed/model-only Bowl: no recipe bypass or extra item generation.
- [ ] Remove permission `slimeworks.craft.use` and retry: no craft. Restore permission when finished.
- [ ] Have two connected test players interact rapidly and observe exact total items. Test during normal hopper insertion/extraction; no extra or lost items.
- [ ] Break/rebuild the structure, unload its chunk naturally, return, and restart the server with a real crafted item still in a container. Check stable native identity and exact counts.

## Ore Washer → nine Metal Dusts → Smeltery → Ingots

- [ ] Build a Cauldron on the bottom, a wooden Fence directly above it, then a Dispenser **on top**. Place genuine `slimeworks:sifted_ore` into that upper Dispenser. Close it and RIGHT-CLICK the middle Fence.
- [ ] Exactly **one** Sifted Ore must be consumed and exactly **one** native Dust produced. Nine possible dusts: Iron, Gold, Copper, Tin, Silver, Aluminum, Lead, Zinc, Magnesium. Chance should be ~1/9 each over many rolls; do not expect all nine from one operation.
- [ ] Repeat with stacks of Sifted Ore, several dust results and a nearly/full Dispenser. Never create free dust and never consume an item when no output can fit.
- [ ] Use an ordinary Chest beside the Dispenser; outputs must stay in the Dispenser. Then use a real Output Chest; new dusts must route there. A full Output Chest must block without loss.
- [ ] Test missing Cauldron, wrong block order, wrong item model, offhand, no `slimeworks.washer.use` permission, and cancelled/protected interactions; nothing must process.
- [ ] Build the Smeltery: Nether Brick Fence directly **above** a Dispenser, Nether Bricks on BOTH opposite sides of that Dispenser, and a lit Fire block directly **below** it. Load one genuine native dust into the Dispenser and right-click the Nether Brick Fence.
- [ ] All nine dusts must yield one matching Ingot. Iron Dust → vanilla Iron Ingot; Gold Dust → native 4-Carat Gold Ingot; Lead Dust → authentic `slimeworks:lead_ingot`. Other dusts yield their matching native ingots.
- [ ] Check empty/unlit fire, incorrect supports, fake lookalike dust, full output, Output Chest routing, hopper interactions, and saved-item identity after server restart.
- [ ] Check that both machines show consistent Back/Search in the top row and matching machine/recipe pages in Rebar Guide → Slimeworks → Core / Addons → Slimeworks Core → Basic Machines / Resources.
- [ ] Use `/spark profiler` on a disposable test server while several players repeatedly wash/smelt. These machines are click-only; no tick scanning should appear.

## Native Output Chest (survival recipe still pending)

- [ ] Obtain an authentic `slimeworks:output_chest` for **operator testing** using native Rebar item tools. The 5-Lead-Ingot recipe is **not** implemented yet, and an ordinary Chest must not count.
- [ ] Place a SINGLE Output Chest directly **N/E/S/W** of the Dispenser under the Crafting Table; place an ordinary vanilla Chest on a different side.
- [ ] Craft a Gold Pan with normal ingredients. Exactly one item should appear in the native Output Chest (not the Dispenser or vanilla Chest) and only one set of ingredients should disappear.
- [ ] Refill ingredients and craft a second Gold Pan. The native Output Chest should have two, merging if compatible.
- [ ] Completely fill the Output Chest, then try crafting again. No ingredients should be consumed and no Gold Pan should appear anywhere.
- [ ] Remove the native Output Chest and repeat crafting with only an ordinary Chest beside the Dispenser. The result must return to the Dispenser.
- [ ] Restart the server with an Output Chest placed; check it retains its native marker and still receives new results.
- [ ] Break the Output Chest with Survival drops enabled; the native Slimeworks Output Chest item should return, not a generic Chest. Test block protections and keep a backup; explosions/double-chest conversion remain unverified.

## Gold Pan and protection

- [ ] Right-click gravel with a legitimate native Gold Pan: exactly one gravel block is processed and one documented result occurs.
- [ ] Use a renamed vanilla Bowl or lookalike model: **no** Gold Pan processing.
- [ ] Deny `slimeworks.tools.goldpan`: no gravel consumption or reward.
- [ ] Protect the gravel and crafting station with the actual server's claim plugin; test both owners and outsiders. Denied edits must produce **zero** rewards and leave the block intact.
- [ ] Test both hands, creative/survival rules and relevant custom item metadata without relying on lore or texture alone for item identity.

## Resources and server load

- [ ] Install SlimeworksResourcepack.zip on a Minecraft **26.3 client**. Confirm Gold Pan and Sifted Ore textures, all relevant guide icons, and displayed multiblock instructions.
- [ ] Restart the client with the pack enabled and disabled. Confirm graceful vanilla fallback and no missing purple/black textures on relevant items.
- [ ] Measure TPS/MSPT using spark on an **isolated representative test server** while several players repeatedly craft or use Gold Pans, with and without nearby hopper activity. Save a profiler URL and workloads. Do not infer "lag-free" from one quiet idle test.
- [ ] Before distributing assets publicly, review third-party image, model and texture licenses individually. Credits alone are not permission.

## Release gate

Mark a check verified only with the real server/client versions, test method and observed result. Core is NOT finished; Output Chest, Ore Washer and all subsequent machinery remain planned. The eventual GitHub Release must have exactly **two installation downloads**: Slimeworks-0.0.1.jar and SlimeworksResourcepack.zip.

### Metal machine survival permissions

- [ ] As a fresh non-OP with no extra permission grants, successfully operate both machines.
- [ ] Explicitly deny `slimeworks.washer.use` and `slimeworks.smeltery.use` separately; a denied click must leave the dispenser unchanged. Restore permissions afterward.
- [ ] With a claim plugin, deny interaction with each activation fence and verify no input consumption or output. Offhand and left-click interactions must not process recipes.

## Smeltery: Duralumin
- [ ] Load two each of native Aluminum Dust, Copper Dust and Aluminum Ingot in separate dispenser slots. Right-click twice; two native Duralumin Ingots should stack, with no ingredients left. A third click must not produce another ingot.
- [ ] Try a model-only fake Aluminum Ingot; it must not satisfy the Duralumin recipe. A valid dust can still be smelted individually.
- [ ] Fill the local dispenser with nonmatching stacks and two of each ingredient; processing must be blocked without consuming ingredients. Repeat with a full adjacent native Output Chest, then clear space and ensure exactly one result is routed.
- [ ] Verify the Duralumin model, English name and recipe via both the Smeltery and Resources > Alloys, including back navigation.

## Smeltery: Billon
- [ ] Load two each of native Silver Dust, Copper Dust and Silver Ingot in separate dispenser slots. Right-click twice; two native Billon Ingots should stack, with no ingredients left. A third click must not produce another ingot.
- [ ] Try a model-only fake Silver Ingot; it must not satisfy the Billon recipe. A valid dust can still be smelted individually.
- [ ] Fill the local dispenser with nonmatching stacks and two of each ingredient; processing must be blocked without consuming ingredients. Repeat with a full adjacent native Output Chest, then clear space and ensure exactly one result is routed.
- [ ] Verify the Billon model, English name and recipe via both the Smeltery and Resources > Alloys, including back navigation.

## Smeltery: Aluminum Brass
- [ ] Load two each of authentic Aluminum Dust, Brass Ingot and Aluminum Ingot in separate dispenser slots. Two clicks should yield exactly two stacked native Aluminum Brass Ingots; a third must not produce another.
- [ ] Try a model-only Brass Ingot; it must not satisfy the recipe. Ordinary dust processing may still occur.
- [ ] Test complete inputs with a full local dispenser and marked Output Chest separately. Ingredients must remain unchanged when blocked. Clear space and verify one routed result.
- [ ] Verify item model, English name and both recipe links (Smeltery and Resources > Alloys), including back navigation.

## Smeltery guide navigation and item names
- [ ] Open Basic Machines > Smeltery; click Ingots and Alloys and confirm the same recipes as Resources > Ingots and Alloys. Each recipe's station button must return to the Smeltery diagram, with normal Back/Search controls retained.
- [ ] Hover native dusts and alloy ingredients: show their actual localized item names (not Sugar, Brick or Gold Ingot merely because those are base materials), with exact required amounts in the tooltip.
- [ ] Open Gold Dust's recipe: its output name is 4-Carat Gold. Other ingot recipes must not mention 4-Carat Gold as an alternate output. Check immediate processing, deterministic output and no electrical energy.

## Smeltery: Aluminum Bronze
- [ ] Load two each of authentic Aluminum Dust, Bronze Ingot and Aluminum Ingot in separate dispenser slots. Two clicks should yield exactly two stacked native Aluminum Bronze Ingots; a third must not produce another.
- [ ] Try a model-only Bronze Ingot; it must not satisfy the recipe. Ordinary dust processing may still occur.
- [ ] With both Brass and Bronze Ingots present and only one Aluminum Dust and Aluminum Ingot, Aluminum Brass takes priority; Bronze remains untouched.
- [ ] Test complete inputs with a full local dispenser and marked Output Chest separately. Ingredients must remain unchanged when blocked. Clear space and verify one routed result.
- [ ] Verify the item model, name and both recipe paths including back navigation.

## Smeltery: Corinthian Bronze
- [ ] Load two each of authentic Silver Dust, Gold Dust, Copper Dust and Bronze Ingot in separate slots. Two clicks yield two stacked native Corinthian Bronze Ingots; a third must not produce another.
- [ ] A model-only Bronze Ingot must not satisfy the alloy; ordinary dust smelting may still occur.
- [ ] Add authentic Silver Ingot to a complete Corinthian Bronze recipe; Billon must retain priority and leave Gold Dust and Bronze untouched.
- [ ] Test blocked local and native external output separately. Both inventories must remain unchanged when blocked. Clear space and confirm exactly one output.
- [ ] Confirm model, localized name, all four inputs, and both recipe paths with back navigation.

## Compressor and Carbon
- [ ] Build upward-facing Dispenser between two opposite Pistons with Nether Brick Fence above. Test both axes, and confirm an incorrectly facing Dispenser is not recognized.
- [ ] Compress 8 Coal split across slots to 1 Carbon; 8 Coal Blocks to 9 Carbon; 4 Charcoal to 1 Coal; 4 native Carbon to 1 Compressed Carbon.
- [ ] Test repeated clicks, insufficient ingredients, counterfeit Carbon and full local/external output inventories. Verify no loss and no extra output.
- [ ] Verify the shared recipe catalog through Basic Machines and Resources, English alloy names and Carbon textures on a real client.

## Steel and Steel Plate
- [ ] In the lit Smeltery, use one Iron Dust, one Carbon and one ordinary Iron Ingot; verify one native Steel Ingot. Repeat with stacked ingredients and fake Carbon.
- [ ] In the Compressor, insert seven Steel Ingots (no result), then add one native Steel Ingot (one Steel Plate). Test full local and external destinations without ingredient loss.
- [ ] Verify both guide recipe pages, their station links, English names and models.

## Carbon Chunk through Carbonado
- [ ] In Enhanced Crafting Table, place plain Flint in the center and one native Compressed Carbon in every surrounding cell. Verify one native Carbon Chunk; wrong shape or fake Compressed Carbon must not craft.
- [ ] Repeat with stacked inputs and no free output slot; nothing is consumed. Repeat with adjacent native Output Chest; each click consumes one full grid.
- [ ] Build Pressure Chamber: top Slab/Dispenser facing DOWN/Slab, middle Piston/Glass/Piston, bottom Piston/Cauldron/Piston, aligned on one axis. Click Cauldron with native Carbon Chunk in the top Dispenser. Verify one Synthetic Diamond.
- [ ] Smelt native Synthetic Diamond + native Carbon Chunk + plain Glass Pane, then press Raw Carbonado into Carbonado. Vanilla Diamond is not accepted. Test full output destinations, permission denial, offhand, all four recipe pages and textures.

## Damascus Steel
- [ ] Put 1 native Steel Ingot, 1 native Iron Dust, 1 native Carbon and 1 plain Iron Ingot in arbitrary Dispenser slots; right-click the lit Smeltery. Exactly one native Damascus Steel must appear rather than basic Steel. Repeat with two sets and verify no extra result.
- [ ] Substitute model-only Steel: it cannot satisfy Damascus. The complete basic Steel recipe may still run and must preserve the fake.
- [ ] Fill local and adjacent native output inventories separately, leaving room only for basic Steel. A complete Damascus recipe must not fall back; both inventories must remain unchanged. Free space and verify exactly one result.
- [ ] Check English localization, item model, Alloys recipe order and station return link on a connected client.

## Advanced alloy progression
- [ ] Refine eleven Gold Dust into one 24-carat Gold Ingot, through all ten intermediate refinement recipes.
- [ ] Collect Steel between clicks for ordinary Steel; leave it in the Dispenser with remaining ingredients to produce Damascus on the next click.
- [ ] Craft Hardened Metal, then Reinforced Alloy with all six native ingredients. Reject lower-purity or model-only gold.
- [ ] Compress eight Reinforced Alloy Ingots, including split stacks, into one native Reinforced Plate. Test full output inventories and guide/model rendering.

## Ore Crusher and ore refinement
- [ ] Build two opposite Iron Bars around an upward-facing Dispenser, Nether Brick Fence directly above. Test both axes and incorrect orientation.
- [ ] Test ore doubling, raw metals, recycling, and aggregate recipes; check exact outputs and full local/external inventory behavior.
- [ ] Crush Sifted Ore twice, wash Pulverized Ore into Pure Ore Cluster, then crush the cluster into Tiny Pile of Uranium. Reject model-only items. Confirm new resource and machine guide pages, permissions and models.

## Grind Stone and recycling
- [ ] Place any wooden Fence directly above an upward-facing Dispenser and right-click. Wrong orientation and Nether Brick Fence must not grind.
- [ ] Grind ordinary aggregates into Gravel; one Dirt into Stone Chunk; Wheat into Wheat Flour; one Diamond into four Carbon. Test all catalog recipes, counterfeit inputs and blocked outputs.
- [ ] Compress four native Stone Chunks or eight plain Flint into one Cobblestone. Verify split stacks, actual output chest routing, correct resource-pack models and guide pages.

- [ ] Load two Blaze Rods into a Grind Stone with all other slots occupied. With two compatible Blaze Powder stacks at 62 each, one click fills both to 64 and consumes exactly one rod; with 62 and 63, it must consume none. Repeat with an adjacent native Output Chest, including a renamed powder stack which must not count as capacity. A full routed output must not fall back to the dispenser.

## Output Chest double placement protection
- [ ] Place a native Output Chest as a single chest, then try to merge a vanilla Chest from either side for every facing. The second placement must be rejected and the original chest must retain its contents, marker and machine routing; the placed item must remain in the player's inventory.
- [ ] Verify ordinary double chests still form, a deliberately separate single chest next to a native chest remains allowed, and placing a native chest to form a double chest is still denied. Repeat near a chunk boundary and with claim plugins. Existing double chests and explosion recovery remain separate test cases.

## Remaining alloys and synthetic gems
- [ ] Produce Silicon from one Quartz Block and use it to make Ferrosilicon; make Redstone Alloy using the four documented ingredients. Verify native IDs and exact quantities.
- [ ] Craft Nickel, then Cobalt. A complete Cobalt recipe takes precedence over Nickel when both match. Remove earlier alloy ingredients to avoid unintended recipe selection.
- [ ] Produce Gilded Iron from 24-carat gold and Iron Dust; reject lower-purity gold.
- [ ] Smelt Sapphire and Emerald using the guide recipes; verify English names, texture rendering and authentic item stacking. Vanilla villager/enchanting parity is a separate test.
- [ ] Verify every new recipe with full local/external destinations and no ingredient consumption on rejection.

## Technical components
- [ ] Kill Iron Golems with a player; observe a configurable Basic Circuit Board drop (75% default). Other mobs and deaths without a credited player must not produce boards. Test the 0 and 100 settings after restart.
- [ ] Fill all nine slots with the displayed Advanced Circuit Board or Power Crystal recipe. Verify one native result. Reject wrong slots, ordinary vanilla rails/diamonds, and model-only fake items.
- [ ] With stacked ingredients in all nine cells, local crafting must refuse to consume ingredients when no result slot can be freed. Repeat with an adjacent native Output Chest; block a full destination and verify exact routed output.
- [ ] Smelt native Nickel Ingot, Aluminum Dust, Iron Dust and Cobalt Ingot into Magnet. Verify shared guide entries and actual client textures.

## External inventory commit failure recovery

Native harness tests exceptions before/after debit, credit and rollback, plus ignored writes. If the destination can be verified at its original contents, refund the input; otherwise report a failed craft and withhold the refund to prevent duplication of a possibly credited result. Inspect both inventories and logs containing `SLIMEWORKS RECONCILIATION REQUIRED` before any manual refund. No automatic repair or crash-durable guarantee. Injected tests do not replace live claim-plugin tests.

## Photovoltaic Cell

Enhanced Crafting Table: top row plain Glass x3, middle row native Silicon x3, bottom row native Ferrosilicon x3 (one item per cell). Click once for one native Photovoltaic Cell (slimeworks:solar_panel). Swap rows or substitute a model-only Ferrosilicon: no craft, inventory unchanged. Stacked full-grid inputs must use an adjacent native Output Chest; a blocked destination consumes nothing. Collect the output before retrying. This component does not generate energy and is not a placeable daylight detector.

## Table Saw
- [ ] Place an Iron Block beneath a Stonecutter with Smooth Stone Slabs on two opposite sides at Stonecutter height. Test both orientations.
- [ ] Hold plain logs, wood, stripped logs, nether stems/hyphae or planks. Right-click with main hand. Verify eight planks per log variant and four sticks per plank, no dropped entities or armor/offhand writes.
- [ ] Fill inventory and retry with a stacked input. If the output cannot fit, no input is consumed. Test the same with an adjacent marked Output Chest and a full destination.
- [ ] Check ordinary Stonecutter behavior outside the multiblock, counterfeit wood, offhand, permission denials and every supported guide recipe. Confirm actual client behavior and claim plugins.

## Modern wood and processing variants
- [ ] Test each current wood family (especially Poplar), ordinary/stripped logs and wood, Crimson/Warped stems and hyphae. Verify matching planks; all planks produce four sticks.
- [ ] Both Bamboo Block variants produce four Bamboo Planks; full Bamboo Mosaic produces four sticks. Slabs, stairs, doors, saplings and roots are not treated as full raw wood blocks.
- [ ] Crush each raw-metal storage block to nine matching native dusts. Test full stone variants with original aggregate yields (Blackstone family -> red sand).
- [ ] Grind polished, brick, cracked/chiseled, tuff, deepslate, sandstone, red sandstone, basalt and quartz variants; verify exact quantities and colors, and no full-block output from partial geometry. Review the new guide subgroups and full destination behavior.

## Automated Panning Machine
- [ ] Place any wooden Trapdoor (including Pale Oak and Poplar) directly above an empty or water Cauldron. Hold Gravel or Soul Sand, right-click once; verify one result from the documented table.
- [ ] Verify new variants with same wooden trapdoor tag, metal trapdoors rejected, no offhand or permission-denied conversion.
- [ ] Fill the inventory or Output Chest so only one possible outcome fits; no input should be consumed and no roll drawn. Free sufficient space for every possibility and retry.
- [ ] Check full result conservation, native Sifted Ore and no item entities. Test the Table Saw again after the shared held-material refactor.

## Magical and Ender Lumps

Grind one Nether Wart or Eye of Ender for two corresponding tier I lumps. Four matching native lumps in the top-left 2x2 Enhanced Crafting Table grid craft one next tier (through III). Grind a higher tier to recover four lower-tier items. Do not mix families, use modified or model-only lookalikes, or shift the square. Test a full Output Chest: no input consumed. Verify exact quantity and identity after repeated crafts and recycling; there must be no resource gain from the upgrade/recycle loop. All 65 grinding recipes are exercised by the native harness. Actual connected client rendering is a separate check.

## Nether Gold Pan

Use five plain Nether Brick items, not blocks, around the native Gold Pan: brick/pan/brick, three bricks, then three empty cells. Test stacked crafting and full routed Output Chest. Right-click Soul Sand with an authentic Nether Gold Pan in the main hand. One block disappears; one of six guide rewards drops; the tool remains. Repeat on consumed block, plain/model-only bowl, regular Gold Pan, offhand, Gravel, Soul Soil and a protected claim; none should give a reward. Live protection and spawn-event interference remain manual checks.

## Armor Forge
- [ ] Build an undamaged Anvil directly above an upward-facing Dispenser; test any anvil orientation, damaged anvils and ordinary anvils outside the structure.
- [ ] Craft all four pieces for Damascus Steel, Reinforced Alloy, Cactus, Gilded Iron and 12-Carat Gold using the shown standard armor patterns. Confirm exact consumption and the documented enchantments; Cactus should be green leather.
- [ ] Test ordinary ingots and counterfeit native alloy items, wrong pattern, wrong station, permission denial, offhand, output collection between crafts and adjacent native Output Chest capacity.
- [ ] Equip each set with a real client; confirm texture, armor protection, durability, trims and repair behavior. These live tests are separate from isolated CI.

## Output Chest and electrical progression
- [ ] Craft a native Output Chest using five Lead Ingots, a Hopper and a Chest; use the exact guide pattern (bottom-left/right empty). Place it beside a machine and verify routing, break/drop, restart persistence and protection against vanilla double-chest merging.
- [ ] Craft Battery, eight Copper Wire, Electromagnet, Electric Motor and Heating Coil. Verify native quantities and exact 3x3 patterns, reject ordinary Copper and counterfeit components. Test full destination and repeated crafting.
- [ ] Craft eight Chain items from three native Steel Ingots in the anti-diagonal. Craft all four Chainmail pieces using these native chains; check unenchanted armor, correct mapping and client rendering.

## Magic Workbench
- [ ] Build Bookshelf, Crafting Table, Dispenser in one straight horizontal line. Test all four orientations, Chiseled Bookshelf rejection, and a cross with two matching pairs. A vertical Enhanced Crafting Table should retain priority.
- [ ] Craft Magical Book Cover at the Enhanced Crafting Table and Common Talisman / Necrotic Skull at the Magic Workbench using the exact displayed ingredients.
- [ ] Reject wrong station, incorrect shapes, plain Gold Ingots and model-only Magical Lumps. Verify repeated output stacking, local collection and a full adjacent native Output Chest without input loss.
- [ ] Check default permission and real claim protection, guide navigation and all three item models. These isolated native checks are not a connected-client rendering or TPS test.

## Cooling Unit

In the Enhanced Crafting Table load three ordinary Ice across the top and bottom rows; native Aluminum Ingot, Electric Motor, Aluminum Ingot across the middle. One Cooling Unit should appear per craft. Packed/blue ice, model-only aluminum, misplaced or missing ingredients must fail. With double quantities in all nine slots and no Output Chest, processing must block without debit; attach a native Output Chest and confirm two clicks produce exactly two units, no remaining inputs, no third result. Verify the same recipe is reachable from Technical Components and the station's recipe catalog. This does not implement refrigeration or energy networks.

## Knowledge Flasks and Magical Glass
- [ ] Craft eight empty flasks in Magic Workbench. Hold an authentic empty flask and right-click at level 1 or higher; consumes one level while retaining bar progress. Full storage with stacked flasks must not consume XP.
- [ ] Right-click an authentic filled flask; grants exactly seven points and consumes one, with no orb entities. Test at high levels, level zero, creative mode, offhand, denied interaction, repeated clicks and stale held item. Ordinary bottles retain vanilla behavior.
- [ ] Craft Magical Glass with three genuine filled flasks; normal bottles and model-only fakes must fail. Confirm exact grid, full destinations and guide/renderer. Filled flask intentionally uses vanilla experience bottle appearance.

## Ancient Altar
- [ ] Craft the native Altar and eight Pedestals at Magic Workbench. Place the altar centrally, four pedestals two blocks away in cardinal directions and four one-block diagonal pedestals at the same height.
- [ ] In the first slot of each cardinal pedestal put Magical Lump I; in the first slot of each diagonal put Stone. Other slots must be empty. Right-click the altar with ordinary Obsidian to create one Blank Rune.
- [ ] Repeat with stacked ingredients; check full player storage, counterfeit items, missing pedestal and blocked claim interactions. Pedestal redstone must not eject items; no other Slimeworks station may process a marked pedestal.
- [ ] Verify client placement, correct drops, vanilla inventory content recovery, hopper interaction, restart persistence and connected player permissions. No animations or dropped ritual output entities in this design.

## Elemental runes and Essence
- [ ] Open the Ancient Altar recipe catalog from Basic Machines. Follow the fixed north-to-south diagram, with the center cell held in the main hand. Use the first slot of each native pedestal.
- [ ] Craft Air, Earth, Fire, Water, Ender, Lightning and Rainbow using actual prior rune outputs. Confirm yields 4/4/4/4/6/4/1, respectively, and one Essence of Afterlife.
- [ ] Check asymmetric Earth/Water/Lightning layouts, plain versus counterfeit ingredients, consumed water buckets and flint and steel, full output capacity, failed credit rollback and replay.
- [ ] These runes are crafting components; active magic effects, Soulbound and Enchantment Rune behavior and rainbow-block animation require separate implementation and testing.

- [ ] Ancient Altar manual-only policy: put a hopper above a native pedestal and another below it. Verify neither inserts nor extracts items, source and destination quantities are unchanged, and ordinary dispensers still transfer normally. Manual opening and retrieval must continue working. Cleanly restart with one completed and one remaining ritual set; check the nine native markers and exact remaining items, finish the second ritual, and reject a third click. CI now exercises the real hopper fixtures and clean two-boot server sequence; connected-player behavior and abrupt crashes are separate tests.

## Ordered altar rotations and advanced rune acquisition
- [ ] Start any rune pattern at each of eight pedestals while preserving clockwise order, and reject a reflected or scrambled Rainbow pattern.
- [ ] Craft two Essence of Afterlife, then use them with four Magical Lump III, two Ender Lump III and an Ender Rune to craft Soulbound Rune.
- [ ] Craft Enchantment Rune with four Magical Lump III, four Magical Glass and a Lightning Rune. Check models, exact one-item yield, full storage and rollback. These two runes are not yet applied to equipment; that gameplay requires separate verified implementation.

## Advanced Rune effects
- [ ] With native Soulbound or Enchantment Rune in offhand, single durable equipment item in main hand, sneak and press Swap Hands (F by default). Verify one rune is consumed and the result remains in main hand.
- [ ] Test normal swaps, permission/creative/cancelled swaps, fake runes, already-bound equipment, vanishing curse and maxed/conflicting enchants. Native armor identity and existing enchant levels must survive application.
- [ ] Test actual death and respawn with keepInventory on/off, duplicate identical equipment, offhand and armor; ensure no double drop or lost bound item. Test other death plugins, repair, trims and metadata. No ground-item scans.

## Synthetic Shulker Shell
- [ ] Craft one using the Ancient Altar with a Turtle Helmet catalyst, four Ender Lump III, two Ender Runes and two Reinforced Plates.
- [ ] In a normal crafting table use two synthetic shells or one synthetic and one natural shell with a chest; verify one plain Shulker Box, including both mixed orders, recipe book and shift-click.
- [ ] Confirm only the actual synthetic shell has the native crafting opt-in. No generic rune or other unrelated item may be substituted.

## Magic Sugar and Ender Backpack
- [ ] Craft Magic Sugar from Sugar / Redstone / Glowstone Dust in the top row. Consume at full hunger and verify Speed V for 30 seconds with no added food/saturation. Check cancellation and actual vanilla item decrement.
- [ ] Craft Ender Backpack at the Magic Workbench. Hold it in the main hand and right-click air; open the same Ender Chest accessible at a normal block. Verify inventory persistence, no duplicated contents or item consumption, permission denial, offhand, spectator, counterfeit and other plugins' inventory protection.

## Native tile identity guards

On a staging world, use authentic Output Chest, Ancient Altar and Ancient Pedestal items for placement and ordinary break recovery. A copy retaining the Rebar ID but carrying a noncurrent slimeworks:item_schema_version must refuse placement; no ordinary block should consume it. In the native fixture, stage an unknown tile marker version and verify it is not downgraded by marker writers. Only an unmodified single vanilla chest drop is eligible for native recovery; modified or multi-item drops must be left untouched. Unknown tile markers require explicit administrative investigation rather than automatic conversion.

## Infernal Bonemeal
- [ ] Craft eight at the Ancient Altar using the guide. Right-click immature Nether Wart in survival: one meal, one growth stage; no meal spent on mature crops.
- [ ] Test other plants, offhand, counterfeit, creative and permission denial; native meal must not behave as vanilla bone meal. Test protected claims and actual cancellation of growth and fertilization, inventory debit, and repeated clicks.

## Rainbow blocks
- [ ] Craft and place all six normal rainbow blocks; verify eight per ritual, all colors, native break drop, pane connections and glazed facing.
- [ ] Test real player placement, cancellation, piston, explosion, external replacement, chunk unload/reload and restart. Profile large installations at the default animation budget; animation can be disabled.
- [ ] Seasonal variants remain planned.
- [ ] Set `rainbow.max-tracked-blocks: 2` on staging and restart. Place three native rainbow blocks in one loaded area; two animate, one stays static but drops its native item. Break one tracked block; the skipped block only becomes eligible on a later load/place. Verify no overflow backlog or repeated capacity warnings, then restore the default.

### Christmas Rainbow Blocks
- Craft the six seasonal blocks in the Ancient Altar using the guide's ordered ring. Confirm two outputs per recipe, one Rainbow Rune and two authentic Christmas Cookies consumed; ordinary cookies must not work.
- Place each, check only white/red/green phases, and break to recover its specific Christmas item rather than the normal rainbow equivalent. Verify seasonal panes preserve connections and waterlogging, and seasonal glazed terracotta preserves facing.
- Test mixed normal/Christmas installations at the configured animation capacity, unload/reload and clean restart; confirm identity and palette survive and that no ordinary blocks animate. Record live TPS and client behavior separately from native fixtures.

## Shared transaction stale-plan defense (automated fault injection)

- [ ] Confirm the native harness reports `SLIMEWORKS_STALE_COMMIT_PASS` alongside the existing external/local commit markers. It must reject stale local/source/output snapshots without writes, reject identical source/destination objects, and preserve an output change injected during debit while restoring the source. This is proxy-inventory testing, not a live multi-plugin stress result.

## Output delivery proposal isolation

- [ ] Require `SLIMEWORKS_DELIVERY_SNAPSHOT_PASS`: attempts to modify original and accessor-returned arrays and ItemStacks must not alter the planned debit/credit; exact source and destination quantities are asserted. Reject mismatched snapshot lengths before any writes. The smoke script now also requires the stale-plan marker. Proxy inventory fixture, not a live multi-plugin stress test.

## Physical container alias guard (native fixture)

- [ ] Require `SLIMEWORKS_PHYSICAL_INVENTORY_ALIAS_PASS` in the native smoke log. Two independent live inventory wrappers of the same physical chest must be rejected before any mutation; a distinct container must accept a valid debit/credit. Combined chest wrappers are rejected as unsupported for external commits. This does not certify arbitrary plugin wrappers or concurrent edits.

## Source transaction snapshot isolation (native fixture)

- [ ] Require `SLIMEWORKS_SOURCE_SNAPSHOT_PASS`: injected caller-side edits to the original debit/refund arrays during inventory writes must not inflate refunds, change expected output quantities or cause valid local writes to be rejected. Null and unequal-length source plans must perform no writes. These are proxy-inventory tests, not a connected-client or concurrent plugin stress test.

## Post-credit debit verification (native fixture)

- [ ] The existing `SLIMEWORKS_SOURCE_SNAPSHOT_PASS` marker now also requires credit callbacks that change the source during a successful or throwing output write, and a callback that restores the entire debit. The transaction must return false, restore the destination and preserve unexpected source contents without a stale refund. Reconciliation logs are expected for these intentional faults. Proxy inventory testing only; do not interpret as crash durability or live plugin interoperability.

## Soulbound schema safety

In a disposable test world, use a normal unmarked durable item and a native Soulbound Rune: one rune is spent and an integer version 1 marker is added. An already-bound item must refuse another rune. Stage equipment with an unsupported integer version or an incorrectly typed `slimeworks:soulbound_schema` value; attempts to bind it must leave the item and rune untouched, and death handling must leave it in ordinary drops while retaining other valid bound equipment. The required advanced-rune native fixture exercises those cases with actual Paper ItemStacks and synthetic swaps/death lists. Unsupported data requires explicit administrator recovery; never assume an unknown version provides death protection. Real player death, repair and respawn remain separate manual tests.

## Soulbound anvil conservation

- [ ] With bound equipment in the primary anvil slot, rename, repair with ordinary material, and add a compatible enchantment. When the native output preserves the current binding and material, verify the usual cost, exact inventory debit and continued death retention. Do not add Vanishing Curse.
- [ ] Try a bound second-slot sacrifice, two bound items, unsupported schema in either slot, and a plugin-modified unbound result. The result must be absent or its extraction refused; neither input nor XP should be spent. Test ordinary, shift, hotbar-key and offhand-key clicks, then remove both inputs normally. Confirm unmarked vanilla anvils work. The native fixture models previews and clicks; actual anvil cost and client synchronization require this manual pass. Other repair stations are not covered by this guard.

## Soulbound vanilla grindstone conservation

- [ ] Disenchant a single valid Soulbound item in either input slot; only take a result preserving the same carrier and current binding, and verify native XP and death retention. If vanilla produces an unbound result, expect the preview to be refused (do not silently restore the marker). Try a two-item repair with either or both items marked, malformed/future schemas, and an altered result; no extraction or debit is permitted. Test left/shift/hotbar/offhand/drop clicks and input recovery. Verify normal unmarked grindstone operations still work. Native fixture uses synthetic preview and click proposals; this manual pass is needed for actual player XP and synchronization.

## Soulbound native crafting grids

Try repairing a bound tool with an ordinary tool in the personal 2x2 grid, a crafting table, and the Portable Crafter. A marked input (including unsupported schema) must never yield a grid repair or other craft. Try normal clicks, shift-click, hotbar and offhand shortcuts and recover both inputs unchanged. Unmarked repairs and unrelated crafting should work normally. In a disposable redstone Crafter, attempt the same recipe, verify no consumption or output, remove the marked input and verify ordinary crafting resumes. Repeat with a hopper feeding inputs. The mandatory advanced-rune fixture uses synthetic events and actual ItemStacks; these live interaction/redstone checks remain manual. Use an allowed marker-preserving anvil operation instead of grid repair.

## Soulbound native smithing

On a disposable server, upgrade a bound diamond sword/tool/armor piece with an ordinary upgrade template and Netherite Ingot, and trim a bound vanilla armor piece. If the native output retains the binding, verify exact input debit and subsequent death retention; otherwise the result must be refused without automatic marker rewriting. Test ordinary unmarked upgrades, malformed markers in each input, output stripped of the marker or with Vanishing Curse, stale preview, bound native Slimeworks armor (deliberately refused), normal/shift/hotbar/offhand/drop result clicks and input recovery. Native fixtures use synthetic proposals; actual smithing and subsequent respawn remain manual checks.

## Salted Jerky

Craft each of the six food entries with native Salt in the top-left slot, matching plain cooked meat in the top-middle slot, and all other cells empty. Confirm one of each consumed, one native output, no replay with the result alone, and no loss with a blocked Output Chest. Plain sugar and native jerky used as plain meat must fail. At hunger below 20, eat the item normally and check that hunger rises by its vanilla carrier's food value and saturation fills to resulting hunger; repeat at hunger 20 with depleted saturation. Verify one item consumed, ordinary animation, no effect, and the correct client model. Cooked cod is the supported Fish Jerky ingredient. Native component and craft fixtures do not establish live eating behavior.

## Specialty foods

- [ ] Craft Kelp Cookie from the four corners of dried kelp and center sugar: exactly two cookies. Craft Monster Jerky from native Salt and plain rotten flesh in the first two cells: exactly one. Verify output chest capacity, repeated crafts and custom substitutes refusing to craft.
- [ ] Consume Kelp Cookie at partial hunger: normal cookie nutrition, normal debit. Consume Monster Jerky with active Hunger, another unrelated effect and partially depleted hunger/saturation: remove only Hunger, grant Saturation I, debit exactly one and never introduce the default flesh Hunger effect. Repeat at full hunger, with cancelled consumption and with ordinary rotten flesh as control. Record actual connected-player effect and client visuals independently of native component checks.

## Fortune Cookie

- [ ] Craft one from plain paper and plain cookie at the Enhanced Crafting Table; verify both recipe links, native model and exact debit. Full Output Chest and custom-cookie substitution must leave inputs untouched.
- [ ] Eat from either hand while hungry; expect ordinary cookie hunger restoration/debit and one private fortune. Cancel consumption through a protection plugin and confirm no fortune; ordinary cookies, other native cookies and model-only/stale-schema lookalikes must not receive it. Native fixture tests synthetic event notification, not final connected-player debit or later listener ordering.

## Elytra Scale

In a disposable world, use the Magical Gadgets page and build the native Ancient Altar as shown. Put one authentic Ender Lump III in each diagonal pedestal, plain Phantom Membranes north/south, authentic Air Runes east/west, and right-click the altar with a plain Feather. One native Scale should enter player storage, all nine inputs should be debited once, and a repeated click without inputs must not create another. Rotate the ring, substitute model-only Air Runes, fill player storage (leave two catalyst feathers in hand), and test protection/rollback. The native ritual fixture covers rotation, actual Air Rune progression and blocked storage; live players, rendering and real protection plugins still need verification.

## Diet Cookie

- [ ] Obtain an authentic Elytra Scale through the Ancient Altar, then craft with one plain cookie at the Magic Workbench. Check exact recipe page and station navigation, output model, local and routed blocked outputs, repeated crafts, rejected model-only Scale, unsupported schema and native cookie substitutions; Enhanced Crafting Table must reject the same grid.
- [ ] Eat from both hands while hungry and at full hunger; verify one item consumed, normal nutrition, Levitation I for 60 ticks at 20 TPS, no effect before completion or after cancellation, and normal falling after expiration. Verify client rendering and protection-plugin behavior; native component inspection is not live consumption verification.

## Craftable Elytra

Craft four Scales and four Air Runes. Load the four corner pedestals with Air Runes, four cardinal pedestals with Scales, hold a pristine plain Leather Chestplate and right-click the marked Ancient Altar. Expect one native Elytra, exact debit and no replay. Try rotated rings, plain/model-only/stale-schema Scales and custom or damaged chestplates (must fail without debit), and a full inventory whose catalyst slot becomes free. Confirm the shared Magical Gadgets/station guide page. On a connected client, equip, glide, land, use fireworks, check durability, broken-state behavior, repair, drop/pickup and restart identity, and confirm no special Mending or death-retention. The native inventory harness does not establish these live equipment behaviors.

### Infused Elytra

On a disposable server with the matched resource pack, craft a canonical
Slimeworks Elytra, an Enchantment Rune and an Air Rune. Use the Infused Elytra
guide recipe on the Ancient Altar with four Magical Lump III and two Magical
Glass. Verify one result, all nine ingredients consumed and no replay.
Repeat with full storage (the consumed Elytra frees its slot). Reject vanilla,
model-only, damaged, named, already enchanted or future-schema Elytra without
changing any ingredients. Equip the result, check inventory and worn wing
art, glide, take ordinary durability damage and collect XP to verify native
Mending I, including the broken model threshold. Check anvil, equip/swap,
disconnect and relog; no death-retention behavior is claimed. Repeat without
the pack to verify functional vanilla fallback.

### Soulbound Elytra
Use the Ancient Altar guide to upgrade a canonical Infused Elytra with the
Soulbound Rune, four Ender Lump III, two Magical Glass and Phantom Membrane.
Confirm exact debit and one bound Mending wing. Reject damaged, disguised,
already-bound or changed catalysts without debit. On a disposable server,
test death with keepInventory false (exactly one retained wing, no duplicate
drop) and true (native inventory unchanged). Test worn and carried variants,
ordinary Infused wings, repeated death/reconnect, repairs/renames, grindstone
and other plugin death hooks. Confirm client normal/broken/worn appearance;
synthetic fixtures do not replace these actual client tests.

### Juicer connected-player checks (pending)

Build Glass directly above Nether Brick Fence above upward-facing Dispenser. Right-click the fence as a permitted non-operator. Try all six ordinary vanilla produce inputs one at a time, then stacked, with plain vs marked items, full local/routed inventories and denied claim interactions. Verify guide shows the same recipe via Food and Basic Machines. Confirm normal juice gives six hunger points, golden juice grants Absorption I for 20 seconds, native debit produces exactly one empty bottle (including full storage), cancelled drinks do not grant effects, and native juices cannot be transformed by brewing. Test hopper extraction, cross-chunk output, restart and actual artwork. A full overlapping Smeltery must remain a Smeltery.

For automated brewing regression, the native CI fixture now stages two real brewing stands with water and nether wart, one with a native Apple Juice in another bottle slot. It requires an ordinary completed brew and a cancelled mixed brew with unchanged bottles and ingredient. The CI-only probe shortens just those two stands to five ticks and observes actual completion events; exact-head CI is pending. On a connected test server, also check normal-duration brewing with blaze powder, fuel expenditure, all bottle slots and other plugins. Cancellation is not a promise of a fuel refund.

### Elemental Staff / Water Staff
Craft two base staves at the Magic Workbench, then upgrade with two Lily Pads
and one Magic Lump II. Confirm exact guide recipe, output chest routing,
blocked-output conservation, and rejection of ordinary sticks/model-only and
future-schema staves. With a real player in survival and adventure, burn
briefly, move away from the source, then right-click air with an authentic
Water Staff in the main hand. Verify the current fire is extinguished, no
stack debit, no permanent fire resistance, no effect on others, no effect
on dry use, and permission/offhand/denied events are respected. Also verify
native air-click delivery with the pinned Paper/Rebar combination. If air
use is pre-denied, click plain Stone, Cobblestone, Dirt or Grass Block with
an allowed interaction. Verify a chest still opens normally, both denial
channels suppress extinguishing, and permission callbacks replacing the
block or changing world cannot activate the effect. No automatic override
of vanilla or protection-plugin denial. Item lore remains unchanged to
preserve existing strict template identity; the guide documents fallback.

### Lava Crystal and Fire Staff
At an Enhanced Crafting Table load four Magical Lump I, four plain Blaze Powder and one genuine Fire Rune according to the guide. Confirm exactly one Crystal and no replay. Verify a full grid of stacked inputs without output room cannot debit, and that model-only Fire Runes fail. Upgrade two crafted base staves and the Crystal at Magic Workbench. Confirm exact debit, native Fire Aspect V, routed outputs and wrong-station rejection. On a disposable server with actual clients, test ordinary melee hit and fire duration, denied PvP/claim interactions and vanilla anvil/grindstone behavior. No right-click projectile or custom fire behavior.

## Wind Staff

Craft the mapped staff from two authentic base Staffs, two feathers and Ender Lump III at Magic Workbench. Confirm normal/blocked/repeated output, counterfeit refusal and shared guide. With a connected survival player, try allowed right-click air and allowed right-click Stone, Cobblestone, Dirt or Grass Block (no interactive blocks). Confirm one food point spent, saturation clamped only if needed, 2 blocks/tick directional replacement, native half-second cooldown, no item debit and normal fall damage. Repeat with zero food, offhand, denied permission, a vehicle, a claim plugin, a cancelled/altered food proposal, and anti-cheat velocity cancellation. Vanilla may predict DENY on air clicks; do not override it. Actual launch and hunger/velocity ordering must be checked live before calling behavior verified. No automatic hunger refund for a later velocity cancellation.

Wind fallback regression: a native fixture now uses actual Stone, Cobblestone, Dirt and Grass Block with synthetic player callbacks. Confirm live that either denial channel prevents launch and changing the block or player world during authorization cannot launch against stale state. No refund if a callback changes state after hunger was debited. Same-material replacement is not detectable by this check.

## Totem of Undying ritual

Use an authentic Essence of Afterlife, four plain Gold Blocks, two plain Emeralds and two Magical Lump III in the displayed ring. Check that the shared Magical Gadgets / Ancient Altar preview returns one ordinary Totem of Undying with no Slimeworks model or item marker. Verify a model-only or future-schema Essence fails, full storage with a stacked catalyst blocks without debit, and a single catalyst can free its own slot. On an isolated test world, hold the crafted totem in either hand and exercise ordinary Minecraft resurrection, including its one-item consumption; this connected-player behavior has not been verified by the native inventory fixtures.

## Ordinary Trident ritual

Use two plain Nautilus Shells, two authentic Magical Lump III, two authentic Water Staves, one authentic Reinforced Alloy, a pristine plain Diamond Sword and a plain Nether Star (held catalyst) as shown by the Ancient Altar recipe in Magical Gadgets. Verify all eight ring rotations, exact debit and one ordinary Trident. Counterfeit/future-schema Staff or Alloy and damaged/custom sword or catalyst must fail without consumption. Full storage with a stacked catalyst must refuse; a single Star frees space for the Trident. Check normal connected-player throwing, returning with Loyalty, enchanting and repair independently; no new combat mechanics are promised.

## Strange Nether Goo

On a disposable Paper/Rebar server, set drops.strange-nether-goo-percent to 100 and restart. Barter one ordinary gold ingot with an adult piglin and confirm one authentic Goo accompanies the unchanged native outcome; use 0 and restart to verify normal barter. Check a cancelled barter with a protection plugin and renamed/non-native gold input; neither should append Goo. Test dropped and hand-delivered gold, real item delivery, repeated trades, Goo stack identity after restart, direct sheep/sign dye attempts versus ordinary dye, and dispenser/dropper behavior. Check that ordinary purple dye colors white wool in a 2x2/3x3 grid and in a redstone Crafter, but genuine Goo (including unknown-schema copies) leaves all ingredients untouched with no output. Try normal, shift-click, number-key, offhand and drop result extraction; remove the Goo input normally afterward. Confirm a model-only dye is not treated as authentic Goo. These proposal fixtures are not connected-player or real redstone verification; comprehensive dye-consumption prevention across other plugins and stations is not claimed. Restore default 5% after testing. The Villagers Rune is not yet implemented.

### Actual Crafter conservation fixture

The ordinary native smoke suite now requires `SLIMEWORKS_NATIVE_GOO_CRAFTER_PASS`. In an isolated Paper test world, pulse two vanilla Crafters aimed at separate chests: one with two white wool and two ordinary purple dye, the other with two white wool and two authentic Strange Nether Goo. Each receives exactly one activation. The first must consume one of each and deliver one purple wool; the second must emit a cancelled CrafterCraftEvent, retain both two-item stacks and deliver nothing. The probe observes server events without altering them and clears the disposable blocks before restart. Until exact-head CI succeeds this is an implemented test, not verified behavior. Connected-player extraction and later plugin overrides remain separate tests.

The real Crafter probe additionally records each observed recipe key, proposed result type/count and cancellation. Require the exact vanilla dye recipe for both events and one purple wool proposal on the successful control. A cancelled proposal is not delivered; its result metadata is not a conservation requirement. The protected inputs must still be completely unchanged and the protected sink empty. The first real-event run observed the expected cancellation counts but failed its auxiliary assertion; corrected CI must pass before the conservation behavior is called verified.

## Opt-in Villagers Rune

Test on a disposable Paper server. Default `villagers-rune.enabled: false` must omit item, recipe and guide entry. To exercise opt-in, set true and restart, explicitly grant `slimeworks.runes.villagers.use` and configure a server-specific plugin implementing `com.wickidcow.slimeworks.VillagerRuneProtection`. Register exactly one implementation through Bukkit ServicesManager with the provider's plugin owner and ServicePriority.Normal; it must consult all installed claim/NPC/entity-edit policies, remain read-only and fail closed. No provider is shipped; do not use a blanket allow provider in production. Rebar research must permit use. Craft from the documented altar ring (two Goo, two Magic Lump III, two Magical Glass, two Crying Obsidian, Fire Rune) for three authentic Runes. Try rotated ring, fake Goo, full storage and repeated click. Right-click an eligible adult employed villager with no job-site memories, not trading or custom marked: consume exactly one from main hand and reset career/XP/trades; allow natural job acquisition. Verify denied research, permission, no/ambiguous/withdrawn provider, active trade, claimed/potential site, offhand, ordinary star and final-item debit. Verify real event ordering, client synchronization and actual claim/NPC plugin behavior. Later plugin overrides and partial entity-setter failure are not crash-atomic; inspect reconciliation logs before refunding. Remove outstanding Runes before disabling this optional registry in a persistent world. The isolated native fixture does not boot a second fully opted-in production server; actual startup and connected-player behavior remain manual gates.

### Actual opt-in boot gate

The ordinary CI script now retains both default boots, checking the absent item/listener/guide each time, then reboots the disposable world with `villagers-rune.enabled: true` using the same installable JAR. Its third phase requires actual startup registration, installed guide and altar recipe, permission default false, no default provider, eight ring rotations and denial via the registered Rune handler. The test invokes only that registered handler with a synthetic player; it does not establish whole-event ordering, positive live research or connected-player operation. No opt-in item is retained across this third shutdown. Exact-head CI must pass before this gate is marked verified.

## Storm Staff charge preflight

The ordinary CI-only late-registration fixture exercises all eight debits and native NBT round trips, stale snapshots, malformed/missing/future-schema/out-of-range charges, forged appearance, final-use removal, refunds on setter exceptions or slot change, foreign edit refusal and reentry. Station checks exercise shared policy functions, not connected-client repair or actual redstone delivery for this item. Verify real station clicks, inventory transfers, saved-world reload, protection authorization and damage/fire policy before exposing the Staff. No production item, recipe or strike listener exists yet.

## Storm Staff impact preflight

Mandatory ordinary smoke now checks a real-world area with a synthetic player and actual services registry: absent, deny, ambiguous, throwing and withdrawing providers; permission, creative mode, stale target, changed aim and recursive authorization. A positive preflight is not an authorization for an arbitrary native bolt. In the disposable ticking world, compare a real damaging bolt and an effect-only bolt over two separated platforms with cows, monitoring lightning damage and cancelling fixture-area lightning ignition events to avoid stray fires. Require positive real lightning damage, no effect-only damage, unchanged effect subject health/fire state and zero effect-area lightning ignition attempts. The control ignition count is diagnostic (dependent on native rules); no claim that all fire/transformations, protected players or mod/plugin interactions are validated. Only the fixture acquires temporary chunk tickets or schedules work.

## Storm Staff controlled damage preflight

The ordinary disposable native fixture checks missing and area-only providers, distinct victim policy, research/permission denial, passive/distant rejection, first/final-charge refunds when provider/research/victim policy withdraw during the debit, reentry, native damage delivery and native cancellation, and no refund after an uncertain dispatch. A synthetic player cannot serve as a CraftBukkit damage source; the test-only seam passes a real disposable Cow to the actual Zombie's native damage method. This is not proof of connected-player source attribution or actual interaction delivery. Native damage cancellation deliberately spends the charge once dispatch starts; check player messaging and protection integration before enabling. No visual bolt or target search in this transaction, no automatic permission or provider.

## Storm Staff aimed transaction

Native fixture stages a real Zombie on the block ray, a closer passive occluder, a nearer hostile outside impact distance, and a temporary solid obstruction. It then introduces a passive occluder during first/final-use inventory writes; require exact refund and no damage dispatch. Positive synthetic-player `attemptAimed` uses the same transaction with a real disposable native source. Still verify actual connected-client aiming, dense mobs, player attribution and station behavior. No client visual effects or production activation yet.

### Storm Staff cosmetic feedback (pre-activation fixture)
On the disposable test server, use the native fixture to verify one exact player-only spark request after confirmed debit and dispatch, no request after denied or uncertain dispatch, and no refund or retry after a presentation exception. Test both initial permission and presentation callback reentry. The proxy fixture checks API arguments, not actual network delivery. After a separately approved opt-in startup is implemented, verify particle visibility on a connected client, including cancelled damage, final-use removal and disconnect/world-change behavior.

## Experimental Storm Staff startup

Default off: no registry, guide entry or installed listener. On an isolated server set `storm-staff.enabled: true` before restart. Check Magical Gadgets and Ancient Altar share the one-output recipe, all eight rotations, blocked storage and counterfeit Lightning Rune. Grant `slimeworks.staff.storm.use` and research only to test users, install a server-specific live area/victim provider; without it the Staff must never damage or debit. Check allowed main-hand right-click air/ordinary terrain, denied block interaction, offhand, stale item and actual damage event attribution, and save/restart partially used items. Never bypass a denied native item event to achieve air casting. Remove outstanding Staves before disabling registration. The native opt-in smoke uses synthetic players and tests denial only; positive live permission/research/claim and client behavior are separate gates.

### Storm Staff saved-world chest gate

The ordinary CI smoke stages two test copies of the actual altar-crafted Staff at five and one remaining uses via the real charge debit helper, alongside three ordinary sticks in a disposable vanilla chest. It then shuts down normally and boots a fourth JVM with the same world, JAR and opt-in configuration. The required restart marker checks exact chest slots, native identity, charge counts, extraction and exhaustion using synthetic selected-slot inventory, stale replay, and the unrelated sticks. The fixture is removed before the final shutdown. This gate is pending exact-head CI; it is not a connected-player inventory save, actual cast, forced-crash recovery, or permission/provider verification.

### Angel Talismans
Craft the Common -> Angel -> Ender progression at Magic Workbench; verify
the exact grids, matching model IDs and both tier pages. On a disposable
server with real clients, perform repeated ordinary falls with Tier I in
storage/offhand, then in Ender Chest alone (should not work). Test Tier II
in inventory and Ender Chest, multiple copies and both tiers simultaneously;
the chance should remain 75%, not guaranteed. Check permissions, research,
pre-cancelled damage, ordinary fire/elytra collision, creative/spectator and
inventory conservation. Synthetic tests prove the deterministic roll boundary,
not statistical live client results. No protection from other damage causes.

### Firefighter Talismans
Craft both tier recipes at Magic Workbench, check existing pack visuals,
and burn on a disposable server with an actual client. Verify exactly one
item consumed at a burning tick, Fire Resistance I for three minutes, no
further debit while active, and correct Tier II Ender Chest and offhand use.
Tier I in Ender Chest alone, direct lava/contact damage, unrelated damage,
pre-existing resistance, cancelled damage, denied research or permission
must not spend. Test an actual plugin veto of the potion change event and
confirm no benefit and exact slot refund; never automatically compensate
an uncertain dispatch or changed slot. Synthetic regression tests are not
a substitute for actual server event order or connected-player testing.

### Water Breather and Lava Walker
At Magic Workbench craft each normal talisman and upgrade it with Ender Lumps.
Check the empty bucket remains in its input cell for local and routed output,
no debit on blocked capacity, no customized bucket or damaged rod acceptance,
and each of the four Tier II centers selects its correct own output.
On a disposable server use actual players, ordinary drowning and positive
lava damage, not artificial health writes. Verify exactly one matching
talisman consumed and native three-minute protection; test inventory, offhand,
Tier II Ender Chest, existing effects, other damage causes and actual potion
event veto. Firefighter and Lava Walker must not consume redundantly while
Fire Resistance is active. Test denied permission/research, logout/death or
foreign inventory edits during callbacks; verify no automatic duplicate
refund. Synthetic fixtures do not prove connected-player timing.

### Warrior and Knight Talismans
Craft Common -> Warrior -> Knight and each Ender upgrade at the Magic
Workbench. Verify exact inputs and corresponding outputs, routed/full-output
conservation, native identity and guide links. With real clients, test direct
melee, sweeping and projectile damage in survival/adventure. Warrior grants
Strength III for three minutes; Knight grants Regeneration IV for five seconds
on a 30% roll. Neither cancels nor modifies the incoming hit. Verify exact
single-item debit, both independent effects on one hit, no stacking or repeat
spend while the effect exists, Ender tier from Ender Chest, denied research,
permission and pre-cancelled/zero/noncombat damage. Test a real potion veto
and foreign inventory mutation. Actual connected-player timing, later damage
event cancellation and lethal hits require manual verification.

### Traveller Talismans
Craft the Angel and two Wind Staves, then Traveller and its Ender upgrade
at Magic Workbench. Verify exact ingredient debit, routed output, identity
and matching guide pages. On a disposable server with an actual client,
begin and stop sprinting with each tier in inventory/offhand and Tier II in
Ender Chest. Confirm nonconsuming Speed I for three minutes on successful
60% rolls, one chance per start, no refresh or replacement of existing Speed.
Test cancelled sprint and potion events, denied permission/research,
reentry and inventory changes. Synthetic deterministic rolls do not prove
live movement timing or client rendering. No periodic movement scan.

### Anvil Talisman (pre-activation)
Run the required native preflight; compare actual ordinary wear, terminal
break and in-place repair of disposable equipment with native damage
cancellation. Verify the complete repaired stack, not just its material,
including enchantments, name, lore and Soulbound marker. Reject stale
damage proposals, stacked/foreign/custom/broken tools and nonterminal
damage. The native comparison uses a disposable mob, not a connected
player; do not treat this as proof of actual player damage event timing.
Before activation, verify exact inventory/offhand/Ender Chest debit, native
player event-item identity, cancellation ordering, unsupported tools and
recovery without ever copying a broken item back into inventory. No
production recipe or registry entry during this preflight.

### Anvil Talisman exact debit preflight
Run the disposable native inventory-mirror fixture after the normal
registration checks. Verify one item consumed from storage/offhand or
Tier II Ender Chest, a uniquely matching original held tool repaired without
replacement, and exact preservation of other components and slots. Test
ambiguous equal items, detached event item, selected-slot changes, native
damage change/cancellation, denied research or permission, post-write
failure, foreign slot, replaced inventory, disconnect and recursive use.
An uncertain repair is not automatically compensated. Test-only late
registration and synthetic player are not production exposure or live-player
verification. Before enabling on a real server, validate actual player mining,
combat and offhand durability events with a disposable world and protection
plugins.

### Experimental Anvil startup
Test in a disposable world. Default configuration must not register either
item, recipe, page or listener. Set `anvil-talismans.enabled: true` before
restart, explicitly grant `slimeworks.talismans.anvil.use` and admit research
for the desired tier; do not enable this on production before connected-client
checks. Verify the two shared recipe pages, exact blocked-output conservation,
and corresponding crafted items. Damage a supported vanilla tool in each hand
until terminal wear and verify the original metadata, exact one-item debit
and cancellation. Repeat with competing plugin event cancellation, held-slot
changes and duplicate worn tools. Synthetic native tests do not establish
the real connected-player pipeline. Remove outstanding Anvil Talismans
before disabling registration in any persistent world.

### Wise admission (pre-activation)
Run the late disposable native fixture for both mapped items, one 20%
roll per retained eligible event, no talisman or orb consumption and no
direct XP write. Verify only single-count attributed supported sources
are admitted; changes to the source amount, count, player balance or
possession must refuse the bonus. Test weak replay guard with retained
misses and successes across listener instances, callback faults and
capacity. Actual connected-client pickups, Mending, XP conversion loops,
orb merge provenance, Magician acquisition and opt-in/default behavior
require further validation. Do not register or expose the Wise recipe
before its authentic prerequisite is implemented.

### Magician Talisman (pre-activation)
Use the mandatory synthetic native enchantment fixture to verify the
80/100 proposal boundary, one compatible added starting-level enchantment,
no conflict, treasure, curse or duplicate, and no changes to the original
item, lapis, XP level, event cost or cancellation. Check ordinary/offhand
and Ender Chest possession, permission/research, foreign metadata, changed
table/view/offer and callback reentry. Before activation, test an actual
connected player enchanting at a real table, with native lapis and XP
consumption, cancellation and competing plugins. Do not infer successful
native delivery from synthetic proposal modification alone.

### Experimental Magician/Wise startup
On a disposable server restart with `magician-wise-talismans.enabled: true`.
Check both families in the registry and both guide categories; the default
configuration must omit them. Craft Common -> Magician -> Wise and both Ender
upgrades; confirm full-grid and full-chest rejection, exact identity and one
output. Explicitly grant each permission and admit research only for tests.
Use actual connected-player enchanting and natural attributed XP pickups;
verify one extra compatible enchantment or eligible doubled XP, no repeat
roll, correct native lapis/XP debit, no direct equipment/XP grant, and unchanged
talismans. Check Mending, merged/foreign/unsupported XP, cancellation and
other plugins. Synthetic tests only verify event proposals and installed
handler denial, not final live delivery. Remove outstanding items before
disabling their registry in a persistent world.

### Miner Talisman (pre-activation)
Verify the required disposable native fixture: 18 ore mappings and
20/100 rolls, exact existing entity update, Fortune-sized outputs,
Silk Touch/Ancient Debris exclusions, cancelled events, wrong and mixed
drops, stack capacity, stale tool and drop state, both tiers, and replay.
Before enabling, test actual connected-player mining and native captured
drops, last-use tool break, claims and competing drop plugins. Check that
no ore block, additional drop entity, inventory grant or XP bonus is
created. Single-stack initial policy is deliberately narrower than
historical behavior.

### Experimental Miner Talismans
On an isolated server, verify the pair is absent by default. Set
`miner-talismans.enabled: true`, restart, and explicitly grant the Miner
permission and research to a test player. Craft both tiers at the Magic
Workbench, including full marked Output Chest refusal. Mine ordinary ore
with normal and Fortune pickaxes; check one 20% roll per eligible native
single-stack drop, no bonus for Silk Touch, Ancient Debris, mixed or
oversized output, no consumption, no XP change. Tier I works in carried
storage/offhand; Tier II also in Ender Chest. Repeat with protection and
drop-modifying plugins; capture native results and last-use tool behavior.
Remove outstanding Miner items before disabling the experimental gate.

### Consolidated remaining talismans
On disposable Paper test worlds enable Miner, Magician/Wise and
remaining-talismans. Check all five ordinary/Ender pairs and Magic Eye,
unique authentic crafting inputs, blocked/replayed outputs and no
vanilla fallback for Magic Eye. Test actual connected-player Hunter
loot with mob equipment/picked-up items, Farmer mature and immature
crops/seeds, Caveman ore and active Haste, Whirlwind native skeleton
arrow collision and pickup/replay with claim plugins, Wizard actual
table output/cost and Fortune IV/V. Verify denied permission/research,
ordinary vs Ender Chest, cancellation and late plugin modifications.
Profile dense simultaneous mining/combat and inventory activity with
Spark before enabling. Native fixtures exercise proposals, not final
live delivery. Infernal Piglin pair reserved but absent; no invented
model IDs or addon activation.

### Walking Sticks — connected player checks (pending)

On a disposable Paper/Rebar test server, craft Grandma's from three plain
Oak Logs in the middle column and Grandpa's with two plain Leather in the
upper corners. Inspect both native models and their Knockback II / V.
Try mixed wood, renamed or model-only Oak Logs, wrong leather, occupied
required-empty cells, repeated clicks, a full native Output Chest, and a
hopper at the dispenser. Verify that normal PvP protections cancel damage,
that native Knockback V actually behaves as desired for a connected player,
and that saved sticks retain PDC, enchantment and models after restart.
Synthetic native tests alone do not establish player combat behavior.

### Blade of Vampires — connected-player acceptance (pending)

Craft with two plain Wither Skeleton Skulls in the upper corners, one plain
Blaze Rod in the middle, all other cells empty in a Magic Workbench.
Verify native GOLDEN_SWORD, Fire Aspect II, Sharpness II, Unbreaking IV,
correct resource model, one output per complete craft and no consumption
on a blocked native Output Chest. Try other skulls, renamed/model-only
ingredients, forged swords, extra enchants, future-schema IDs, damaged
genuine sword, denied research/permission, full health, creative mode,
cancelled attacks, sweep/projectile, plugin-regain veto, rapid repeated
attacks and clean restart. Measure damage, healing and durability with
real player/mobs and WorldGuard/Towny-like protections; synthetic native
tests alone are not final delivered damage or a TPS guarantee.


### Sword of Beheading — native player provenance gate (pending)

The exact owner mapping is `slimeworks:sword_of_beheading`, iron sword, model 2200048. The late native fixture registers a test-only template; it is not a survival item or a production listener. Before activation, use an isolated Paper/Rebar server and a connected survival player. Record event identity, server tick, direct/causing entity match, selected slot, native item identity and durability at damage observation and death (do not record player names or full inventory). Check nonlethal then lethal attacks, swapped sword at a competing plugin callback, one-durability sword breaking on the fatal hit, cancelled damage/death, projectiles and sweep attacks. Require exact fatal observation and actual attack weapon evidence, not the item held at death; refuse ambiguous delivery. Verify no extra skulls, XP or item restoration in the observation-only build. Synthetic fixtures cannot close this gate.

#### Optional connected-client evidence collector (test-only)

Build `nativeTestJar` from this same commit and install its
`build/native-test/SlimeworksNativeChecks.jar` alongside the normal Slimeworks
JAR **only in a disposable, isolated server**. Do not use a copied production
world or real player inventories. Supply these JVM flags before `-jar`:

```
-Dslimeworks.native.beheadingProbe=true -Dslimeworks.native.beheadingPlayer=<test-player-uuid>
```

Replace the placeholder with the test account UUID. The probe mode bypasses the
automatic native world fixtures, registers the test-only mapped template and
does not enable any skull rewards. Wait for `SLIMEWORKS_BEHEADING_PROBE_READY`.
Use the documented Rebar admin command `/rb give <test-player> slimeworks:sword_of_beheading 1`.
Switch to survival and attack ordinary, unnamed mobs with this sword and a
plain iron sword. Include a nonlethal then lethal attack, a sweep, an indirect
kill, cancellation, and the final use of a nearly broken genuine sword.
Use a separately controlled test protection/swap listener for callback cases;
the probe itself never alters the weapon or event.

Collect only `SLIMEWORKS_BEHEADING_TRACE` lines (no full logs, player names,
UUIDs or inventory dumps). The probe reports pre-attack, lowest and monitor
damage, death association, item wear and break callbacks in observed order.
One attack record is retained; 120 trace lines maximum per boot.
An exact-hit flag and an observed snapshot are necessary evidence, not proof
of which item the native engine used. Check the sequence, tick, slot, wear,
cancellation and hand change together. Missing or conflicting observations
must remain inconclusive. Death counts and XP are observational only; compare
actual native drops with the vanilla control. Stop and discard the test world
and remove the native test plugin/flags afterward. Never distribute the probe
or test-only sword as production gameplay.

### Core Cobalt Pickaxe — live player checks (pending)
On a disposable Paper/Rebar server, make one native Cobalt Pickaxe from
three native Cobalt Ingots across the top of an Enhanced Crafting Table
dispenser and two native Nickel Ingots in its central handle. Check the
iron-pickaxe carrier, mapped model, Efficiency VI and Unbreaking X. Try
ordinary/counterfeit ingots, alternate cell order, two complete batches,
full native Output Chest, hoppers and repeated clicks. Mine blocks to
validate vanilla mining speed, expected drops, durability and protection
plugin cancellation. Restart with a used pickaxe and check persistence
and inventory conservation; native proxy tests are not a connected player.

### Native Soulbound equipment repair and identity safety — live acceptance pending

In a disposable Paper/Rebar server, use a real Soulbound Rune on a genuine
Cobalt Pickaxe and a Blade of Vampires. Check one-rune debit, native item ID,
model, enchantments and persistent Soulbound marker. Rename and repair the
items with a vanilla anvil and disenchant through a grindstone: if vanilla
preserves all registered native identity and custom data, allow the native
result; if it removes or alters any identity/schema/custom state, deny the
result and preserve inputs and XP. Check vanilla unmarked equipment remains
usable, and that malformed/native-tagged lookalikes, PDC changes and
native sacrificial items do not launder into a different registered item.
Verify normal and shift/hotbar/offhand/drop result clicks, anvil XP
accounting, real player death/respawn, clean world restart, and protection
plugins. This is not a migration or repair of legacy items; native CI
fixtures cannot establish connected-client synchronization or full TPS.

### Native Soulbound death identity and corruption policy — manual acceptance pending

On a disposable Paper/Rebar server, apply one genuine Soulbound Rune to a
Cobalt Pickaxe and a Blade of Vampires, then wear and rename them.
Confirm the bound item survives a real player death/respawn with its
native item ID, exact versioned schema, model, enchantments, durability,
owner PDC and lore. Replay a death-drop processing test; no extra copy
may exist in drops and kept inventory simultaneously. Vanilla bound
diamond equipment should remain eligible. Test invalid/future schema,
stripped Rebar key, spoofed Slimeworks model and a swapped carrier:
all must remain ordinary death drops rather than receiving protected
native retention, and a Rune application must not change them. Do not
perform any of these destructive tests on AlbionMC production data.

### Eleven Soulbound Core equipment recipes — connected-client acceptance pending

In a disposable Paper/Rebar world use a Magic Workbench (one bookshelf,
crafting table and dispenser in a horizontal row). Place one authentic
Essence of Afterlife in the top-center and bottom-center slots, and one
**plain undamaged vanilla item** in the center: Diamond Sword, Trident,
Bow, Diamond Pickaxe, Diamond Axe, Diamond Shovel, Diamond Hoe,
Diamond Helmet, Diamond Chestplate, Diamond Leggings or Diamond Boots.
Confirm each recipe yields one genuinely registered `slimeworks:soulbound_*`
item, with its own model and version-1 Soulbound marker, no enchantment,
and no duplicate after repeated clicks.

Try renamed/damaged center base items, fake Essence and altered model/schema
ingredients; verify no consumption. Try a fully occupied native Output
Chest: neither input nor output may change. Because the base equipment is
unstackable, each additional output requires **another center item**,
not a stacked center slot. Verify the book's correct station/recipe links,
including newly populated Magical Armor.

Equip every armor piece and test diamond protection, trims, normal wear,
anvil and grindstone identity preservation, native item use for the tools,
and natural arrow/bow pull visuals. Throw and recover a Soulbound Trident,
including Loyalty, breakage and a death while it is in flight: these
special cases still require actual connected-player evidence. Test real
death/respawn with KeepInventory on/off and another death listener; no
extra keep-list copy may exist alongside native drops. Validate the
resource-pack overlays on Java clients and Geyser/Bedrock separately,
loaded-chunk behavior, WorldGuard/Towny policies and representative TPS.
The native CI fixture does not prove all these interactions.

## Manual shapeless ingredient overlap and conservation — added regression

- [ ] On an isolated, disposable Paper/Rebar server, exercise any future shapeless manual recipe with overlapping alternatives (for example, one IRON-only requirement and one IRON-or-GOLD requirement). A valid assignment must use the interchangeable GOLD instead of unnecessarily rejecting the recipe; each stack is debited at most its starting amount. Confirm exact leftovers and one output.
- [ ] Fill all but the source slots, test a blocked output, add a lookalike native component, or supply too little of the narrow ingredient while total supply is sufficient. Require no debit or output. Repeat with a native Output Chest route, cancelled player interaction, and an already-owned powered machine tile. This native test is a bounded transaction fixture, not connected-player gameplay evidence.

## Ancient Altar ambiguous failed-credit recovery (new safeguard)

- [ ] On an isolated Paper/Rebar server with test-only fault-injection plugins, complete a valid eight-pedestal ritual, then force one unexpected player storage change during output credit. Expect no replacement of the foreign item and no automatic return of already debited pedestal inputs. Capture minimal diagnostic evidence and reconcile explicitly.
- [ ] Repeat with one different pedestal altered after its source debit and before player credit. Preserve the new foreign pedestal contents; the other seven source pedestals must not be partially refunded on that ambiguous transaction. Check clean before/after/ignored output-failure controls still restore exactly, and successful normal rituals still mint one output only. Never perform these destructive fault tests in an existing production world; native fixture success is not sudden-crash atomicity.
