# Gameplay reference baseline and fidelity notes

The first milestone uses the Slimefun4 public wiki's January 12, 2025 pages as the reference for the **observable** Enhanced Crafting Table and Gold Pan behavior, plus the Slimefun4 Wiki Gold Pan 3x3 recipe illustration. This is a behavioral specification, not copied implementation code.

- Enhanced Crafting Table: vanilla Crafting Table directly above a vanilla Dispenser (not Dropper); facing of dispenser irrelevant. Right-click table to process dispenser inventory.
- Input: exact shaped 3x3 arrangement in the dispenser; for this milestone, one validated recipe is registered.
- The native recipe matcher records required quantities per occupied slot rather than assuming one item per occupied slot. For the **current Gold Pan recipe, every occupied slot still requires exactly one**, as specified by the selected baseline. Multi-quantity recipes are only tested as planner fixtures; they are not registered as new content.
- Output: goes into Dispenser or a genuinely marked Output Chest beside the machine; Output Chest routing code and native tests are now implemented but require full exact-head CI verification.
- Gold Pan: five Stone in top-left/top-right and all three positions in middle row, Bowl top-middle; bottom row empty. Output: one native slimeworks:gold_pan.
- Gold Pan on Gravel: consume one gravel block on authorized interaction; returns Flint 40%, native slimeworks:sifted_ore 35%, Clay Ball 20%, or Iron Nugget 5%.
- Sifted Ore: identity, drop creation and new Ore Washer handling implemented. Nine equal-probability dusts map to their original Slimefun-style native namespaced models. Lead Dust can now be smelted to native Lead Ingot. Exact-head CI pending.

References (gameplay facts only):
https://github.com/Slimefun/Slimefun4/wiki/Enhanced-Crafting-Table
https://github.com/Slimefun/Slimefun4/wiki/Gold-Pan
https://slimefun-4.fandom.com/wiki/Gold_pan
https://slimefun-guide.com/tools/gold-pan/

Differences / deliberately limited behavior:
- No Legacy ID recognition, aliasing, item conversion, or migration.
- Native Output Chest, nine Metal Dusts and their Smeltery conversions are implemented in this draft branch; real-client and full integration verification remains pending. Other complex alloys and extra washer recipes remain planned.
- No automated timers or chunk scans: processing happens only in response to a valid player interaction.
- Currently fail-closed for non-vanilla item metadata in vanilla ingredient slots to avoid consuming other plugins' custom items.
- A protection-plugin compatibility pass is mandatory before gameplay is labeled verified; a block-break permission event is dispatched before Gold Pan removes gravel.

## Salt washer recipe

Public observable reference: https://slimefun.fandom.com/wiki/Ore_Washer and Slimefun4 RC16 (September 7, 2020) release notes: https://github.com/Slimefun/Slimefun4/blob/experimental/CHANGELOG.md . Two plain Sand produce one Salt. Slimeworks permits split stacks and gives Sifted Ore precedence when both recipes are available. These selection/backpressure rules are independent design decisions, not verified historical behavior.

## Salted Jerky core family

Observable reference: https://github.com/Slimefun/Slimefun4/wiki/Meat-Jerky (January 12, 2025) describes salt plus meat in the Enhanced Crafting Table and replenished saturation. https://cluelesscraft.com/slimefun/food/ lists six cooked proteins including rabbit and cod, one salt and one meat. Owner mapping CSV rows 18–23 identify the six native IDs, model numbers 2200019–2200024, and cooked carriers. Independently chosen exact shaped placement: salt in cell 0, protein in cell 1, other cells empty, one output. Preserve carrier hunger, permit eating at full hunger, use native saturation capped by hunger. No salmon variant in this first implementation; not a claim of historical exact grid or consumption parity.

## Kelp Cookie and Monster Jerky

Observable recipe facts: https://cluelesscraft.com/slimefun/food/ (four dried kelp plus sugar for two cookies; rotten flesh plus salt for jerky), https://slimefun.page/item/33-monster-jerky and https://github.com/Slimefun/Slimefun4/wiki/Monster-Jerky (Hunger removal and Saturation I for 0.25 s). Owner CSV confirms native IDs `slimeworks:kelp_cookie` (2200025, COOKIE) and `slimeworks:monster_jerky` (2200043, ROTTEN_FLESH). Original exact grid choice: kelp in four corners with sugar at center; jerky salt and flesh in first two cells. Cookie keeps vanilla nutrition, jerky keeps vanilla flesh nutrition, replaces its Hunger chance with targeted removal and a five-tick guaranteed saturation effect, and permits eating at full hunger. These are independent native component implementations, not copied implementation or full historical parity claims.

## Fortune Cookie

Observable references: https://github.com/Slimefun/Slimefun4/wiki/Fortune-Cookie (consumption displays a fortune), https://slimefun.page/item/4-fortune-cookie and https://cluelesscraft.com/slimefun/food/ (one paper and one cookie at Enhanced Crafting Table). The owner mapping row 13 defines `slimeworks:fortune_cookie`, 2200014, COOKIE. Original exact grid: paper in cell 0, cookie in cell 1, one result. Native cookie nutrition and use restrictions are unchanged. Independently authored eight English messages, uniformly selected at uncancelled native consumption notification; no copied messages, extra effect or material reward. MONITOR is observational, not proof the engine committed consumption. Diet Cookie's Elytra Scale prerequisite is not bypassed.

## Elytra Scale

Observable public references: https://github.com/Slimefun/Slimefun4/wiki/Elytras (Magical Gadgets crafting component) and https://slimefun.page/item/425-elytra-scale (Ancient Altar; two Phantom Membranes, four Ender Lump III, one Feather, two Air Runes). Owner Slimeworks-Item-ID-Mapping.csv index 419 confirms `slimeworks:elytra_scale`, 2200420, FEATHER. Independently selected layout: Ender Lump III in four corners, membranes north/south, Air Runes west/east, plain feather catalyst at center. Produce one native Scale; the public ingredient list does not establish exact original arrangement or output quantity. Use existing rotational altar matching and delivery to player storage. No flight effect, vanilla feather substitution or recipe bypass. Diet Cookie and the actual Elytra family are future consumers.

## Diet Cookie

Observable references: https://cluelesscraft.com/slimefun/food/ and https://slimefun.page/item/5-diet-cookie specify one cookie and one Elytra Scale at the Magic Workbench and temporary levitation. The owner mapping index 14 specifies `slimeworks:diet_cookie`, 2200015, COOKIE. Original grid: authentic Scale in cell 0, plain Cookie in cell 1, one result. Choose Levitation I for 60 ticks, normal cookie nutrition and permission to eat at full hunger; duration/amplifier, exact layout and yield are independent choices rather than a verified historical Slimefun4 parity claim. Native Paper consumption commits the debit and effect; no synthetic flight, timer or extra listener. No fall-damage immunity.

## Craftable Elytra

Observable references: https://github.com/Slimefun/Slimefun4/wiki/Elytras and https://slimefun.page/item/426-elytra document a normal glider made at the Ancient Altar from four Air Runes, four Elytra Scales and a Leather Chestplate. Owner mapping CSV index 420 specifies `slimeworks:elytra`, 2200421, ELYTRA, vanilla appearance. Original ring: Air Runes in corners, Scales on cardinal pedestals, pristine plain Leather Chestplate as held catalyst; one native output. Existing rotational matcher and transaction deliver it to storage. Uses native Elytra carrier defaults; no custom flight scheduler, enchantment, death-retention, or automatic conversion of vanilla equipment. Exact arrangement, pristine-catalyst rule and native identity are independent choices; live flight and repair compatibility remain unverified. Infused and Soulbound variants remain planned.

### Infused Elytra

Observable reference: https://github.com/Slimefun/Slimefun4/wiki/Elytras
describes the Infused Elytra as an Elytra with Mending. The exact recipe ring,
native-ID requirement and rejection of modified catalysts are independently
chosen Slimeworks policy. Implementation uses the original project-native
ritual transaction and Paper 26.3 Equippable builder (asset ID only), not
the historical plugin implementation. No claim of exact recipe parity.

### Soulbound Elytra
Public observable feature: https://github.com/Slimefun/Slimefun4/wiki/Elytras
identifies the Soulbound Elytra as kept on death. Slimeworks independently
chooses to preserve Mending from the Infused Elytra and use the shared
current binding marker. The exact ring and strict pristine catalyst policy
are independent balance choices. No separate respawn inventory restoration.

### Juicer and core juices

Observable gameplay: [Juicer wiki](https://github.com/Slimefun/Slimefun4/wiki/Juicer), [Juices wiki](https://github.com/Slimefun/Slimefun4/wiki/Juices), [CCNet Juicer](https://wiki.ccnetmc.com/en/Slimefun/BasicMachines/Juicer). Glass / Nether Brick Fence / upward-facing Dispenser, click fence after loading one plain apple, carrot, melon slice, pumpkin, sweet berries or golden apple; no bottle ingredient. One native corresponding drink, immediate and without electricity; ordinary juices restore six hunger points, golden juice grants Absorption I for 20 seconds. Slimeworks choices: normal hunger gate, 3.6 saturation, one empty bottle on consumption, no brewing conversion, complete Smeltery priority, adjacent marked Output Chest or local capacity. Owner mapping CSV rows 283–288; no imported implementation or asset changes.

### Elemental Staff and Water Staff
Observable behavior and station: https://github.com/Slimefun/Slimefun4/wiki/Elemental-Staves .
Ingredient references: https://slimefun.page/item/124-elemental-staff and
https://slimefun.page/item/126-elemental-staff-water . Owner mapping IDs
2200133 and 2200135, STICK. Exact base and Water recipe layouts, one-item
yields, permission and main-hand/self-only restrictions are independent
Slimeworks decisions. Water Staff clears present fire without a status effect
or consumption; the base is a component. Like the Wind Staff it permits a
main-hand click on ordinary Stone, Cobblestone, Dirt or Grass Block as a
fallback for vanilla-predicted air denial. Both event denial channels and
loaded, unchanged terrain in the player's world are required for block use.
No copied implementation. Existing item lore is intentionally retained for
strict template compatibility; the guide explains the additional controls.

### Lava Crystal and Fire Staff

Public observable references: https://github.com/Slimefun/Slimefun4/wiki/Magical-Items and https://slimefun.page/item/151-lava-crystal (four Magic Lump I, four Blaze Powder and Fire Rune at Enhanced Crafting Table); https://slimefun.furryrefuge.com/item/STAFF_ELEMENTAL_FIRE (Crystal plus two base staves at Magic Workbench); https://github.com/Slimefun/Slimefun4/wiki/Elemental-Staves (Fire Aspect V stick). Verified current owner pack mapping 2200159 and 2200160 and carriers. Exact grid and yields are independent choices; native enchantment only. No custom combat implementation or asset changes.

### Wind Staff

Observable behavior: https://github.com/Slimefun/Slimefun4/wiki/Elemental-Staves and https://slimefun.page/item/125-elemental-staff-wind (two Elemental Staves, one Ender Lump III, two feathers at Magic Workbench; forward launch for one hunger point). Owner mapping CSV index 133 gives 2200134, STICK. Independent grid: base staves in cells 0 and 8, feathers in 1 and 7, native Ender Lump III in 4. One result. For multiplayer safety use fixed 2 blocks/tick replacement velocity, 10-tick native namespaced cooldown, survival/adventure only, no vehicle, clamp saturation to remaining food, cancellable hunger proposal and strict revalidation. Air events pre-denied by vanilla or a plugin cannot be distinguished safely; do not override DENY. An explicitly allowed main-hand click on plain Stone, Cobblestone, Dirt or Grass Block is a conservative fallback, not historical parity. No fall immunity, teleport, world scan, chunk ticket or scheduler. A subsequent native velocity/anti-cheat cancellation can still leave hunger spent; no automatic refund. Connected-client delivery remains unverified.

Wind fallback hardening: the terrain click is a world/chunk/material snapshot, not a generic permission bypass. Exact material and loaded chunk are rechecked around synchronous callbacks; changes to an identical material are indistinguishable. Hunger and cooldown are revalidated before applying movement. No speculative post-debit refund.

### Totem of Undying

Public behavior: https://github.com/Slimefun/Slimefun4/wiki/Totem-of-Undying describes an Ancient Altar recipe for the ordinary vanilla Totem, not a custom Slimefun item. https://cluelesscraft.com/slimefun/magical-items/ documents Essence of Afterlife as a prerequisite. The exact ring was not verified from a public recipe image; the independently chosen balance is four plain Gold Blocks in corners, two Magical Lump III on north/south, two plain Emeralds on east/west, and authentic Essence of Afterlife as held catalyst. One vanilla Totem of Undying. Only the ritual key is custom (`slimeworks:ritual_totem_of_undying`); no custom mapping, item registration, resurrection listener or vanilla-item migration. Uses normal Minecraft held-totem behavior, not a new death mechanic.

### Trident

Public gameplay references: https://wiki.ccnetmc.com/en/Slimefun/Magic describes ordinary Tridents as Ancient Altar outputs; https://slimefun.page/item/429--trident lists two Nautilus Shells, two Magical Lump III, two Water Staves, one Reinforced Alloy Ingot, a Diamond Sword and a Nether Star. Slimeworks independently arranges the ring as Shell / Lump III / Shell, Staff / Nether Star / Staff, Alloy / Lump III / Diamond Sword. The plain Nether Star is the held catalyst; every input must match its current pristine template. One plain vanilla Trident, no custom item ID, mapping, enchantment, projectile, combat handler or tick task. The ingredient arrangement and catalyst are independent balance decisions, not historical grid parity.

### Strange Nether Goo

Observable acquisition: https://github.com/Slimefun/Slimefun4/wiki/Magical-Items and https://slimefun-guide.com/magical-items/strange-nether-goo/ (piglin barter reward, future Villagers Rune ingredient). Available owner Slimeworks-Item-ID-Mapping.csv index 533 specifies 2200534, PURPLE_DYE, slimeworks:strange_nether_goo. The exact historical odds are not established. Slimeworks chooses a configurable 5% **bonus** rather than replacing vanilla loot, preserves the existing outcome, requires one unmodified Gold Ingot, skips empty or over-16-stack outcomes and avoids adding a second authentic Goo. Uses Paper's cancellable PiglinBarterEvent (https://javadocs.papermc.io/paper/26.3/org/bukkit/event/entity/PiglinBarterEvent.html); no separate entity drops or timer. Direct dye interactions and dispenser activation guarded for native identity, not vanilla purple dye. Native 2x2/3x3 crafting and the redstone Crafter reserve genuine Goo (including unknown-schema copies), rejecting both ingredient consumption and unregistered output proposals. Model-only lookalikes and ordinary dye are not native identity and remain outside this guard. Later plugin overrides, connected-player crafting, real redstone delivery, actual barter delivery and client rendering remain unverified. No Villagers Rune yet.

### Ancient Rune (Villagers) — planned, not registered

Public observable gameplay: https://github.com/Slimefun/Slimefun4/wiki/Ancient-Runes (right-click a villager to reset profession and trades) and https://cluelesscraft.com/slimefun/magical-items/ (two each Crying Obsidian, Strange Nether Goo, Magical Lump III, Magical Glass; Fire Rune catalyst; three outputs). The available owner Slimeworks-Item-ID-Mapping.csv row 542 reserves `slimeworks:ancient_rune_villagers`, model 2200543, FIREWORK_STAR, `assets/slimeworks/items/ancient_rune_villagers.json`. Exact layout and use policy still to be decided. Paper 26.3 public API references: https://javadocs.papermc.io/paper/26.3/org/bukkit/entity/Villager.html and https://javadocs.papermc.io/paper/26.3/org/bukkit/inventory/Merchant.html and https://javadocs.papermc.io/paper/26.3/org/bukkit/entity/memory/MemoryKey.html . Merchant#setRecipes does not update active selected trades. Erasing a JOB_SITE memory does not establish release of the underlying POI reservation; do not do that speculatively. Mandatory native preflight tests explicit API resets only on an isolated villager without job-site memories, with no active trading and AI disabled. No production activation or guide entry yet; job acquisition and protection compatibility are unverified.

The native AI follow-up fixture (CI only) uses an enclosed temporary platform, a real composter during working hours, and a previously employed villager reset without clearing POI memories. It requires natural FARMER acquisition and the exact JOB_SITE location with new offers. Public references: https://minecraft.wiki/w/Villager and https://javadocs.papermc.io/paper/26.3/org/bukkit/entity/memory/MemoryKey.html . Verification is pending; no claim about freeing an existing POI, real player interactions, or production Rune registration.

The conservative `VillagerCareerReset` primitive now models only the subset of reset behavior for eligible, unmarked, employed villagers without job-site memories. It checks entity thread ownership (https://javadocs.papermc.io/paper/26.3/org/bukkit/Bukkit.html), active trading, age, AI, profession and common management markers. This is deliberately narrower than unrestricted right-click resets: no claimed/potential job-site mutation and no promise of NPC or claim detection. The Rune is still unregistered. Public API setters are not atomic; protection and item consumption remain separate release gates.

### Opt-in Villagers Rune gameplay

The independently chosen ring places two Crying Obsidian in northwest/southeast, two native Goo in north/south, two Magical Lump III in northeast/southwest, two Magical Glass east/west, and an authentic Fire Rune held at center; three native outputs. Startup opt-in `villagers-rune.enabled: true` admits the mapped item, Ancient Altar recipe, Magic Items page and main-hand interaction. Default false: no registry entry, recipe, or guide entry. Every reset requires explicit `slimeworks.runes.villagers.use` (default false), Rebar research admission, exactly one live approving `VillagerRuneProtection` service, and the existing conservative career policy. No claim/NPC adapter bundled; opt-in alone cannot authorize reset. A server-specific bridge must consult all applicable claim, NPC and entity-edit policy and refuse unknown decisions. No POI memory clearing, entity replacement, scheduler, or speculative refund after partial reset. Research/provider withdrawal during a debit must abort and refund only the attributable slot state. Existing Runes should be removed from a persistent world before disabling registration; no automatic migration. Exact layout, restrictive admission and optional exposure are independent implementation decisions.

### Elemental Staff (Storm) — implementation preflight, not registered

Public observable behavior: https://github.com/Slimefun/Slimefun4/wiki/Elemental-Staves (aimed lightning; eight uses before breaking). The accessible owner Slimeworks-Item-ID-Mapping.csv row index 160 specifies `slimeworks:staff_elemental_storm`, 2200161, STICK, `assets/slimeworks/items/staff_elemental_storm.json`. No original implementation code consulted. Paper public APIs: https://javadocs.papermc.io/paper/26.3/org/bukkit/World.html and https://javadocs.papermc.io/paper/26.3/org/bukkit/event/weather/LightningStrikeEvent.html . Slimeworks independently chooses a 24-block solid-block ray with eight-block preflight margin around the full ray, at most sixteen chunk checks and strict height/border admission. This is a conservative target policy, not historical targeting parity. Native world ray traces may load chunks; check all relevant rectangle chunks before calling. No strike listener, damage, recipe, registration or charge state yet. Disposable integration probe removes admitted and cancelled native bolts before a game tick; it cannot establish damage/fire protection. Future activation requires a safe impact-area policy and verified eight-use consumption.

### Storm Staff finite-use charge preflight

The independent state contract uses `slimeworks:storm_staff_uses_remaining` INTEGER 1–8 plus current item schema and registered native identity. A fresh mapped Stick has maximum stack size 1 and eight uses, with no vanilla MAX_DAMAGE component. Compare the entire canonical template after normalizing only the charge value; malformed, missing, zero, out-of-range, modified, stacked and future-schema items are not automatically repaired or recharged. Each verified single-slot debit decrements once; the eighth removes the item. Reserve native and charge-marked items in existing anvil/grindstone/smithing/crafting/Crafter gates and exclude them from advanced rune enhancement. The debit primitive is not a strike authorization or gameplay listener. Only an attributable pre-effect slot state is refundable; unknown edits require reconciliation. No rollback after a strike is attempted is implemented. Paper API references: https://javadocs.papermc.io/paper/26.3/org/bukkit/inventory/ItemStack.html and https://javadocs.papermc.io/paper/26.3/io/papermc/paper/datacomponent/DataComponentTypes.html . No production registry, recipe or guide entry yet.

### Storm Staff impact authorization preflight

Use an immutable world UUID and target-centered ±8-block volume, checking full height/border bounds and at most four loaded chunks, with no block/entity enumeration. Require exactly one live read-only `StormStaffProtection` service and explicit `slimeworks.staff.storm.use` permission check; no permission declaration or provider is installed until activation. Re-resolve the exact target and volume after provider calls; refuse changed pose/mode/permission/provider, absent/ambiguous decisions, reentry and exceptions. This volume is a conservative preflight policy, **not** a bound on native lightning effects. Native lightning can cause secondary world/entity changes; use the separate `World.strikeLightningEffect` API as the candidate visual primitive (https://javadocs.papermc.io/paper/26.3/org/bukkit/World.html). A ticking disposable comparison tests the visual bolt against a real damage control. Controlled, independently authorized damage and any transformation/fire policy remain a separate decision before activation. No damaging listener, recipe, guide or production registration.

### Storm Staff controlled damage transaction (unregistered)

The pinned Paper public `Damageable.damage(double, Entity)` API (https://jd.papermc.io/paper/26.3/org/bukkit/entity/Damageable.html) supplies native attributed damage rather than a direct health setter or unrestricted lightning. Independent conservative policy: one explicitly selected `Monster` at most three blocks from the exact loaded aim, no players/passive targets, no mounted/passenger targets, no target search or automatic area damage. Nominal 5 HP damage, subject to native modifiers and cancellation, not historical damage parity. Require the same unique live provider to explicitly allow both the ±8-block area and the particular victim (`canDamage` defaults false for existing area-only bridges), current research and permission. Exact pose/target/selected-slot revalidation before and after charge debit; callback rejection refunds only attributable pre-effect state. Hold reentry guard through effect dispatch. Once damage is attempted, do not manufacture a refund after cancellation/exception or foreign edits: the public damage method returns void and callbacks may already have acted. SPENT denotes dispatch and debit, not actual health loss. No lightning visual, production listener, recipe or registration in this transaction; target acquisition and any visual-world side effects still need proof before activation.

### Storm Staff precise target admission

Use a zero-expansion native entity ray limited to the previously admitted block collision distance (maximum 24 blocks). Exclude only the caster and non-living entities; the first living entity must be an eligible Monster within 3 blocks of the block impact. A passive mob, other player or nearer out-of-impact hostile prevents casting rather than being skipped. Re-resolve the block and victim before authorization and after each authorization/debit callback phase; never substitute a different victim. The Paper native spatial query is distance-bounded but may inspect more candidates in dense areas; no claim of constant CPU cost. See https://jd.papermc.io/paper/26.3/org/bukkit/World.html . Still no registered item, listener or guide. No visual lightning spawned in this helper; prefer a subsequent cosmetic particle/sound implementation to avoid lightning rod, copper or game-event side effects.

### Storm Staff cosmetic feedback
Paper 26.3 Player.spawnParticle API: https://jd.papermc.io/paper/26.3/org/bukkit/entity/Player.html .
Independent Slimeworks choice: one 16-particle electric-spark burst to the caster only, after charge debit and damage dispatch are confirmed. No actual lightning entity (including effect-only lightning), world broadcast or extra damage. Feedback indicates dispatch, not successful health reduction. Presentation exceptions never alter the committed charge.

### Experimental Storm Staff ritual and activation

The specific public acquisition recipe at https://slimefun.page/item/152-elemental-staff-storm lists Ancient Altar, Wind Staff, Water Staff, two Ender Lump III, four Lightning Runes and Magic Sugar. The more general wiki https://github.com/Slimefun/Slimefun4/wiki/Elemental-Staves describes Magic Workbench broadly; use the specific recipe reference. Independent clockwise ring layout (NW,N,NE,E,SE,S,SW,W): Wind Staff, Ender Lump III, Lightning Rune, Lightning Rune, Water Staff, Ender Lump III, Lightning Rune, Lightning Rune; Magic Sugar held at center. One eight-charge output. Default-off `storm-staff.enabled` controls actual registration, altar recipe, guide and listener. Only allowed main-hand right clicks; block clicks restricted to existing plain terrain whitelist. Prior item/block denials honored. Requires permission, research and unique live protection provider. No real lightning, only the existing bounded hostile damage and cosmetic dispatch. A cancelled damage event may spend a charge. No provider adapter shipped. Exact connected-client right-click-air admission (including native predicted denial) remains to be verified; do not override denied item interactions to force it.

### Angel Talismans (Tier I and II)
Observable gameplay: https://github.com/Slimefun/Slimefun4/wiki/Talismans
(75% nonconsuming chance to negate fall damage, Magic Workbench), and recipe
ingredients at https://slimefun.page/item/168-talisman-of-the-angel and
https://slimefun.page/item/169-ender-talisman-of-the-angel . Owner CSV verifies
2200175/2200176 and native Emerald carriers. Independent grids use the center
Common Talisman or Angel and four appropriate tier-III lumps at corners;
the Tier I recipe adds two Feathers on the north and south edges. Tier I
checks storage/offhand; Tier II also checks the native Ender Chest. One roll
per eligible dispatched event, nonconsuming, never combined probability.
No copied implementation or changes to normal damage causes.

### Firefighter Talismans
Observable sources: https://github.com/Slimefun/Slimefun4/wiki/Talismans ,
https://wiki.ccnetmc.com/slimefun/talismans ,
https://slimefun.page/item/170-talisman-of-the-firefighter and
https://slimefun.page/item/171-ender-talisman-of-the-firefighter .
Owner CSV reserves 2200177/2200178 on Emerald. Ingredient lists match the
public recipes; exact grids and one-item yields are Slimeworks choices.
Fire Resistance I for three minutes is documented. Trigger specifically on
positive burning ticks (not lava or contact fire), preserve an existing
effect, debit one item and cancel the initiating tick on confirmed admission.
Tier II additionally accepts its own Ender Chest. Native potion admission
uses LivingEntity.addPotionEffect(PotionEffect) without forcing overrides;
explicit refusal plus no observed effect permits attributable refund only.
No assertion of full historical parity or crash-atomic persistence.

### Environmental Talismans: Water Breather and Lava Walker
Observable gameplay: https://github.com/Slimefun/Slimefun4/wiki/Talismans
(three minutes of water breathing on drowning; fire resistance on lava contact,
consumable; Ender tier also works from Ender Chest). Ingredient references:
https://slimefun.furryrefuge.com/item/WATER_TALISMAN ,
https://slimefun.furryrefuge.com/item/LAVA_TALISMAN ,
https://slimefun.furryrefuge.com/item/ENDER_WATER_TALISMAN and
https://slimefun.furryrefuge.com/item/ENDER_LAVA_TALISMAN .
The owner CSV reserves water 2200173/2200174 and lava 2200171/2200172, EMERALD.
These sources display four outputs; Slimeworks retains its independent
one-output convention and returns the empty bucket in its original cell.
The independently selected grid and pristine fishing rod policy are documented
balance choices. Native LAVA and DROWNING damage events, rather than fluid
contact scans, select exactly one family. Share guarded debit, reauthorization,
potion admission and attributable refund with Firefighter; existing Fire
Resistance prevents redundant spending of either fire-protection family.

### Warrior and Knight Talismans
Public gameplay reference: https://github.com/Slimefun/Slimefun4/wiki/Talismans .
Public ingredient lists: https://slimefun.page/item/176-talisman-of-the-warrior ,
https://slimefun.page/item/177-ender-talisman-of-the-warrior ,
https://slimefun.page/item/178-talisman-of-the-knight ,
https://slimefun.page/item/179-ender-talisman-of-the-knight .
Owner CSV verifies 2200183–2200186 on Emerald. Warrior uses Common Talisman
and two Reinforced Alloy Ingots; Knight upgrades Warrior with two Gilded Iron;
both require four Magical Lump III. The Ender upgrades use four Ender Lump III.
Original layouts and single-output convention are Slimeworks choices (the
reference displays four outputs). Strength III for 3 minutes and 30% chance
of Regeneration IV for 5 seconds follow the public behavior. Limit triggers
to positive incoming melee, sweeping and projectile damage, preserve incoming
damage and existing matching effects, allow both distinct buffs on one hit,
and stop on failed/uncertain debit. Damage event admission occurs before the
final native hit; a later veto or lethal hit may still consume a talisman.
No forced potion effect or speculative refund.

### Traveller Talismans
Observable behavior: https://github.com/Slimefun/Slimefun4/wiki/Talismans .
Public recipe ingredients: https://slimefun.furryrefuge.com/item/TRAVELLER_TALISMAN
and https://slimefun.furryrefuge.com/item/ENDER_TRAVELLER_TALISMAN .
Owner mapping verifies 2200181/2200182, EMERALD. Slimeworks chooses exact
four-corner Lump III layouts with the two Wind Staves and Angel at center row,
and the corresponding Ender upgrade, one output. 60% nonconsuming Speed I
for three minutes on a positive sprint-start proposal; no existing Speed
replacement, one roll regardless of item count. Paper PlayerToggleSprintEvent
and native potion admission; never alter sprint cancellation. Later handlers
can still veto the actual sprint. No historical grid or live-client parity claim.

### Anvil Talismans — planned, pre-break primitive
Public gameplay: https://github.com/Slimefun/Slimefun4/wiki/Talismans and
https://wiki.ccnetmc.com/en/Slimefun/Talismans (one consumable repairs a
tool at its breaking point; some complex tools excluded).
Public recipes: https://slimefun.page/item/156-talisman-of-the-anvil and
https://slimefun.page/item/157-ender-talisman-of-the-anvil list Magic Workbench,
Common Talisman, two anvils, four Magical Lump III; Tier II uses the
ordinary talisman and four Ender Lump III. The reference yields four items;
Slimeworks will retain its independent one-output convention. Owner CSV
reserves 2200165 and 2200166 on Emerald. Paper 26.3
https://jd.papermc.io/paper/26.3/org/bukkit/event/player/PlayerItemDamageEvent.html
and https://jd.papermc.io/paper/26.3/org/bukkit/entity/LivingEntity.html
expose the durability proposal and native damage pipeline. Initial design
prefers pre-break modification of the original event item (DAMAGE only)
rather than replacing an item after a break event. Deliberately exclude
unsupported custom identities and nonterminal or already broken tools;
preserve native Soulbound on supported vanilla tools. No live-player
event guarantee or production activation yet.

### Anvil Talismans — guarded debit preflight
Paper 26.3 PlayerItemDamageEvent exposes the damage proposal and event item,
not a hand/slot. Slimeworks conservatively requires a unique exact match
across storage and offhand in the selected main hand or offhand, with the
same inventory and selected slot throughout. Debit one genuine permitted,
researched talisman from the exact original source; recheck live event and
tool before changing only the event item's DAMAGE component. Observe the
original held slot after repair before cancelling. Equal stacks alone do not
establish native reference identity; a detached event item can cause an
uncertain debit, never an automatic tool copy or talisman refund. Refund
only attributable pre-repair failures; later plugin changes and crashes are
not atomic. No production activation in this stage.

### Anvil Talismans — experimental startup option
The pinned implementation exposes the two existing mapped Emerald templates
only with `anvil-talismans.enabled: true` at startup. Independent ordinary
grid uses four Magical Lump III in corners, two plain Anvils top and bottom
center, Common Talisman center. Ender upgrade uses four Ender Lump III around
the ordinary item. One result, no added textures. Explicit
`slimeworks.talismans.anvil.use` permission (default false) and matching
research required. No armor, Elytra or unknown custom equipment; unique
held-tool identification and original event item only. Actual connected
player event identity and later plugin ordering remain unverified.

### Wise Talismans — planned, XP proposal preflight

Observable gameplay references (not implementation): https://slimefun-4.fandom.com/wiki/Talismans and
https://github.com/Slimefun/Slimefun4/blob/experimental/CHANGELOG.md (RC 20 introduced Wise).
The documented effect is a reusable 20% chance to double XP gain.
Paper's public API exposes the native gain amount and optional source entity:
https://javadocs.papermc.io/paper/26.3/org/bukkit/event/player/PlayerExpChangeEvent.html
and https://javadocs.papermc.io/paper/26.3/org/bukkit/entity/ExperienceOrb.SpawnReason.html .

Independent conservative preflight: only one attributed natural orb XP
proposal, maximum input 1024, exact player/source and balance recheck,
one attempt per plan, no separate XP grant or orb mutation. Explicitly
exclude source-less, unknown/custom, experience bottle, death recovery and
grindstone gains to avoid obvious XP recycling paths. Native orb attribution
is a candidate policy, not proof of provenance, especially when orbs merge.
Verify actual Paper pickup/Mending ordering, authorize current possession,
research and permission, and obtain exact owner mapping before registration.
This is intentionally narrower than the public gameplay description and
does not expose a recipe or guide entry yet.

### Wise Talisman progression and admission
Public recipe references: https://slimefun.furryrefuge.com/item/WISE_TALISMAN
and https://slimefun.furryrefuge.com/item/ENDER_WISE_TALISMAN .
The ordinary item requires Magician Talisman, four Magical Lump III, two
Magical Glass and two Flask of Knowledge; four Ender Lump III upgrade
the authentic Wise. The owner mapping CSV gives 2200531 and 2200532,
EMERALD, native slimeworks IDs. Keep both unregistered until the missing
Magician prerequisite is available. Paper's experience orb count API
(https://jd.papermc.io/paper/26.3/org/bukkit/entity/ExperienceOrb.html)
allows conservative refusal of stacked orbs and revalidation of source
XP. Guard exact possession and one roll on the existing experience
proposal. Bounded weak event keys avoid retaining completed events;
saturation refuses bonuses, not native experience. No world/item/XP
balance write. This is not proof of actual connected-player pickup or
full historical XP-source parity.

### Magician Talismans — native enchanting proposal
Public observable gameplay: https://github.com/Slimefun/Slimefun4/wiki/Talismans
(80% chance of one extra enchantment, reusable).
Public recipe reference: https://beyondhorizonsmc.com/wiki/items/magician_talisman
(Common Talisman, four Ender Lump III and two Enchanting Tables).
Owner CSV reserves 2200179/2200180, Emerald. Public Paper API:
https://jd.papermc.io/paper/26.3/org/bukkit/event/enchantment/EnchantItemEvent.html
and https://jd.papermc.io/paper/26.3/org/bukkit/enchantments/Enchantment.html .
Use the native enchanting-table registry tag, ordinary minecraft noncursed
compatible enchantments, one new normal starting level, no existing-level
changes. Initial scope is unenchanted, damageable, default-model vanilla
equipment with no custom PDC, not books or custom equipment. Require exact
table/view, target, lapis, current player level, cost/button/hint and offer
snapshot; deny stale/invalid proposals. No direct enchant, XP grant/debit,
lapis write or change to cancellation. Later native/third-party processing
owns final delivery; connected-player behavior is unverified. One chance
roll per admitted event instance, bounded weak replay guard. Neither
Magician nor dependent Wise is exposed until controlled startup activation.

### Magician and Wise — experimental startup integration
The shared `magician-wise-talismans.enabled: true` gate is default off.
Magic Workbench Magician: four Ender Lump III corners, two Enchanting Tables
top/bottom center, Common Talisman center. Wise: four Magical Lump III corners,
two Magical Glass top/bottom center, two empty Flasks of Knowledge left/right
center, genuine Magician center. Ender variants use the existing four Ender
Lump III upgrade shape and their corresponding ordinary item. One result
per craft; exact layouts independently chosen. Permissions
`slimeworks.talismans.magician.use` and `slimeworks.talismans.wise.use`
both default false. Research and the already tested strict admission policies
remain required. Both are reusable. No live player commit or full gameplay
parity claim, and no asset change.

### Miner Talismans — native resource proposal
Public behavior: https://github.com/Slimefun/Slimefun4/wiki/Talismans
(20% chance, reusable). Public ingredients:
https://slimefun.page/item/158-talisman-of-the-miner (Synthetic Sapphire,
Sifted Ore, Common Talisman, four Magical Lump III).
Use the existing computed drop via Paper BlockDropItemEvent
(https://jd.papermc.io/paper/26.3/org/bukkit/event/block/BlockDropItemEvent.html).
Independent conservative scope: one exact plain resource stack from
supported vanilla ores; no extra spawn or repeated loot calculation,
no ore-block bonus including Silk Touch and Ancient Debris, preserve
Fortune if the doubled result fits. No natural-placement provenance
guarantee. Exact tool, state, entity and possession rechecks, bounded
event replay guard. Native captured-drop and connected-player delivery
remain unverified. No registry or guide exposure in this stage.

### Miner — controlled startup
Default-off `miner-talismans.enabled` enables the existing native Miner pair.
Use four Magical Lump III corners, Synthetic Sapphire north, Sifted Ore south,
Common Talisman center; four Ender Lump III around genuine Miner for upgrade.
One output each. Exact layout is an independent choice. Explicit
`slimeworks.talismans.miner.use` and corresponding research required.
No gameplay promise beyond the previously tested conservative single-stack
proposal; actual connected-player mining and later plugin ordering remain open.

### Final core talisman batch
Observable behavior: https://github.com/Slimefun/Slimefun4/wiki/Talismans ,
https://slimefun-4.fandom.com/wiki/Talismans and historical Hunter restrictions
https://wiki.ccnetmc.com/en/Slimefun/Talismans . Public ingredient references:
https://slimefun.page/item/162-talisman-of-the-hunter ,
https://slimefun.page/item/160-talisman-of-the-farmer ,
https://slimefun.page/item/180-talisman-of-the-caveman ,
https://slimefun.page/item/190-talisman-of-the-whirlwind ,
https://beyondhorizonsmc.com/wiki/items/wizard_talisman and
https://beyondhorizonsmc.com/wiki/items/magic_eye_of_ender .
Independent conservative implementation: native loot proposals, no new drop
spawns, only whitelisted ordinary stacks; one existing hostile arrow,
no new projectile or pickup; native Fortune IV/V proposal only. The Haste II
30-second duration and Wizard's equal IV/V and 40% one-level non-hint drawback
are explicit provisional balance choices. No native enchanting commit or
projectile physics parity claim. Shared bounded read-only admission can
serve future addon pairs without adding a recurring scan.

### Infernal Expansion talisman extension
Public documented behavior: https://github.com/NotKirzu/InfernalExpansion
(Piglin Talisman protects against zombified piglin targeting; Ender tier
works with Ender Chest). Reserve the distinct source identities
PIGLIN_TALISMAN and ENDER_PIGLIN_TALISMAN under native slimeworks keys.
Owner-provided donor item-models YAML has zero values for both and the
reviewed core/expanded packs lack verified model entries. Keep absent from
core registry/recipe/guide until the addon module and correct textures
are ready. Use a separate EntityTargetLivingEntityEvent policy with
shared bounded admission, no world scan or periodic target reset.
No copy of Infernal Expansion or Slimefun implementation code.

### Native Grandma and Grandpa Walking Sticks (starter Weapons)

Based only on observable public gameplay: the [Walking Sticks overview](https://github.com/Slimefun/Slimefun4/wiki/Walking-Sticks)
documents Knockback II and V, [Grandpa's recipe](https://slimefun-4.fandom.com/wiki/Grandpas_Walking_Stick)
documents Leather in the two top corners and three Oak Logs down the middle
column, while [Grandma's recipe](https://slimefun-guide.com/weapons/grandmas-walking-stick/)
uses three Oak Logs. The registered `slimeworks:grandmas_walking_stick`
and `slimeworks:grandpas_walking_stick` identities use their own existing
owner-pack models, versioned Rebar PDC and vanilla unsafe Knockback enchantment.
No Legacy implementation code or runtime is imported.

Crafting reuses the existing Enhanced Crafting Table inventory commit,
exact plain-ingredient identity and native Output Chest routing. Native tests
cover exact grids, missing/fake/renamed ingredients, no replay, local one-item
results and blocked routed output. No recurring tasks, combat listener,
custom knockback force or entity spawn. Exact connected-player Knockback V
physics, client models, third-party PvP cancellation and large-server TPS
remain unverified.

### Blade of Vampires — independently authored native core weapon

Observable Slimefun gameplay documents a Golden Sword with Fire Aspect II,
Sharpness II, Unbreaking IV, and a 45% chance to regain two Hearts.
Public ingredient descriptions name two Wither Skeleton Skulls and a Blaze
Rod at the Magic Workbench. Their exact grid location is not verified
by those text sources; Slimeworks independently places skulls in the
top corners and a rod in the center. Owner mapped ID
`slimeworks:blade_of_vampires`, number 2200237, GOLDEN_SWORD and
`assets/slimeworks/items/blade_of_vampires.json` already exist in the
checked-in resource pack. No Slimefun source imported.

The native sword uses Minecraft's ordinary enchantments and damage.
The event-only Life Steal listener handles at most one 45% chance roll for
a direct, uncancelled positive-damage melee hit against a living target.
It requires authentic versioned Rebar item metadata, exact enchantments
and model, normal vanilla durability only, explicit permission and research.
A 4096-key weak event replay map and reentrancy guard prevent retries, with
no scheduler or chunk/world scan. Successful admission sends a cancellable
Paper EntityRegainHealthEvent and caps the committed health at the
authorized amount and the live maximum. Invalid/cancelled/changed proposals
fail closed. Late plugin cancellation after HIGHEST and actual native
combat outcome remain unverified; connected-player PvP/protection, texture
and TPS profiling must precede production approval.

### Sword of Beheading — death-drop proposal only
Observable behavior: https://github.com/Slimefun/Slimefun4/wiki/Sword-of-Beheading documents an Iron Sword with special head-drop chances (Creeper, Skeleton, Zombie 40%; Wither Skeleton 25%; players 70%). https://slimefun.page/item/38-sword-of-beheading lists two Emeralds, two Magical Lump II and a Blaze Rod at Enhanced Crafting Table. This implementation stage independently supports only the four documented mob probabilities. It appends one ordinary head to an existing valid native death proposal, not to the world or inventory; no extra skull when one is already present. Reject named or PDC-marked mobs, indirect sources, cancelled events, stale drops and XP, and lists of eight or more entries. The restricted scope is not historical parity. Native item mapping, fatal-hit weapon provenance, recipe, authorization and installed handler are separate unfinished gates. No player heads, registration or artwork changes.

The next native verification gate uses actual Paper mob damage and death
dispatch, not constructed damage events: cancelled damage must not kill,
and the fatal event must be the exact last-damage event with matching
direct source in the same tick. The public Entity#getLastDamageCause
getter can also return cancelled events, so cancellation and identity
must both be checked. The native test does not substitute a mob's weapon
for evidence of a real player's sword at the moment of attack. No production
weapon-attribution cache or listener is installed; require further
connected-player evidence before enabling head drops.

The stateless observed-hit association guard cross-checks the exact event,
current tick, victim, direct and causing attacker, damage type, cancellation
and positive finite final damage. The native fixture now also rejects an
earlier nonlethal hit from the same attacker in the same tick. This guard is
not weapon attribution or authorization; no production listener calls it.
A connected-player weapon snapshot and final-durability evidence remain
separate prerequisites.

### Core Cobalt Pickaxe (December 14, 2026)
Independent vanilla-mining Iron Pickaxe with Efficiency VI and Unbreaking X,
as documented by https://github.com/Slimefun/Slimefun4/wiki/Cobalt-Pickaxe.
The material list (three Cobalt Ingots, two Nickel Ingots) is independently
documented at https://cluelesscraft.com/slimefun/tools/.
The owner's 565-row Slimeworks mapping reserves
`slimeworks:cobalt_pickaxe` (2200258, minecraft:iron_pickaxe) with an
existing model. The arrangement is the conventional pickaxe shape, not
confirmed exact historical grid placement.

Native Rebar identity uses the existing versioned schema and the two
unsafe vanilla enchants. Its Enhanced Crafting Table recipe and Tools guide
share one catalog. Actual dispenser/native Output Chest tests exercise
ingredient identity, renamed/model-only/future-schema refusal, output
capacity and no-replay conservation. No new mining listener, scheduler,
world scan, alternate mining drops, power network, Pylon or Legacy code.
Live mining speed/durability, PvP/protection plugins, client appearance,
Folia and representative server MSPT are not yet established by these tests.

### Native Soulbound Core family — 11 weapons, tools and armor pieces

The historical Slimefun recipe registry data confirms that every mapped
Soulbound Sword, Trident, Bow, Pickaxe, Axe, Shovel, Hoe, Helmet, Chestplate,
Leggings and Boots is produced in the **Magic Workbench**, with authentic
Essence of Afterlife at top center and bottom center, and a plain,
undamaged vanilla equipment item in the center. The publicly documented
behavior is unenchanted diamond equipment / vanilla trident and bow that
remain in player inventory on death. Sources:
- https://github.com/Slimefun/Slimefun4/wiki/Soulbound-Tools
- https://github.com/Slimefun/Slimefun4/wiki/Soulbound-Weapons
- https://github.com/Slimefun/Slimefun4/blob/experimental/src/main/java/io/github/thebusybiscuit/slimefun4/implementation/setup/SlimefunItemSetup.java

Slimeworks implements this mechanic independently: the existing 565-row
owner pack contains `slimeworks:soulbound_sword` through
`slimeworks:soulbound_boots` with mapped model numbers 2200272–2200282.
All eleven are genuine version-1 Rebar registered items using their exact
vanilla base carriers and an original Soulbound marker. Existing
`AdvancedRuneListener` handles retained drops and unknown item schemas.
The sealed constructor-only seeding method accepts exclusively these
eleven mapped enum IDs/carriers and does not bypass runtime Rebar
registration for player items. Existing vanilla armor equip/durability and
combat continue without added event handlers. The owner pack retains
its existing bow pull and armor trim model resources; assets unchanged.

Recipe pages are appended to the Magic Workbench catalog after all optional
Talisman recipes and the Blade of Vampires, preserving existing recipe
indices; links appear in Weapons (3), Tools (4) and Magical Armor (4).
Rebar root topology remains unchanged. The shared transaction ensures
one unstackable output per complete center equipment item and preserves
both inventories on a full native Output Chest. New actual Paper/Rebar
fixture tests all eleven local/routed recipes, false or renamed center
items, spoofed/future-schema Essence, native marker and idempotent death
retention. No new world scans, schedulers, alternate death inventories,
custom damage, addon integrations or Legacy item conversions.

Connected-player player-death and KeepInventory behavior, broken/returned
thrown Tridents, native item repairs and Smithing, armor/trim and bow
pull rendering on Java/Bedrock, Folia, third-party event ordering and
real player-count TPS/MSPT remain unverified. The historical source is
used strictly for gameplay recipes/behavioral facts; no source copied.

## Ancient Altar conservative rollback on ambiguous foreign writes

Slimeworks' independently authored eight-source ritual commits its pedestal debits before attempting a player-storage credit. Bukkit does not provide a durable atomic transaction across those nine inventories. A thrown output-write or another plugin changing an input during an attempted credit cannot be safely resolved by rewriting arbitrary slot contents to their pre-ritual snapshots. The rollback implementation now verifies the player's **entire** storage equals the exact before/after expected snapshots and checks **all** attempted pedestals before issuing any refunds. Any divergent item, changed owner or unreadable container stops automatic rollback; preserved source and player state require operator reconciliation. This is a stricter safety choice than any claimed parity with historical implementations and does not guarantee crash-safe transactions.
