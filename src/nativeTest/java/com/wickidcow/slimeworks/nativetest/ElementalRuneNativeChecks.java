package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.AncientAltarRecipes;
import com.wickidcow.slimeworks.AncientAltarSupport;
import com.wickidcow.slimeworks.AncientAltarSupport.Status;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.logging.Logger;

final class ElementalRuneNativeChecks {
    private ElementalRuneNativeChecks() {}
    private static final int[][] OFFSETS = {{-1,-1},{0,-2},{1,-1},{-2,0},{2,0},{-1,1},{0,2},{1,1}};
    private static final int[] CELLS = {0,1,2,3,5,6,7,8};
    private static final int[] RING = {0,1,2,5,8,7,6,3};

    static void run(World world, SlimeworksItems items, Logger logger) {
        var machine = new AncientAltarSupport(items, logger);
        var catalog = AncientAltarRecipes.catalog(items).stream()
                .filter(recipe -> !recipe.id().startsWith("ritual_rainbow_")).toList();
        check(catalog.size() == 19, "Expected nineteen non-rainbow altar rituals");
        var byId = new LinkedHashMap<String, AncientAltarRecipes.Ritual>();
        for (var recipe : catalog) check(byId.put(recipe.id(), recipe) == null, "Duplicate altar recipe");

        // Independent readable row fixtures: actual slots and native identities
        // checked separately from the production catalog.
        Map<String, ItemStack> nativeItems = Map.ofEntries(
                Map.entry("m1", items.lump(false, 1)), Map.entry("m2", items.lump(false, 2)),
                Map.entry("m3", items.lump(false, 3)), Map.entry("e3", items.lump(true, 3)),
                Map.entry("blank", items.blankRune()), Map.entry("air", items.airRune()),
                Map.entry("earth", items.earthRune()), Map.entry("fire", items.fireRune()),
                Map.entry("water", items.waterRune()), Map.entry("ender", items.enderRune()),
                Map.entry("skull", items.necroticSkull()), Map.entry("essence", items.essenceOfAfterlife()),
                Map.entry("glass", items.magicalGlass()), Map.entry("lightning", items.lightningRune()),
                Map.entry("plate", items.reinforcedPlate()), Map.entry("scale", items.elytraScale()),
                Map.entry("enchantment", items.enchantmentRune()), Map.entry("elytra", items.elytra()),
                Map.entry("soulbound", items.soulboundRune()), Map.entry("infused", items.infusedElytra()),
                Map.entry("staff", items.waterStaff()), Map.entry("alloy", items.reinforcedAlloy()));
        String[][] fixtures = {
                {"blank_rune","1","STONE m1 STONE m1 OBSIDIAN m1 STONE m1 STONE"},
                {"ancient_rune_air","4","FEATHER m1 FEATHER GHAST_TEAR blank GHAST_TEAR FEATHER m1 FEATHER"},
                {"ancient_rune_earth","4","DIRT m1 STONE OBSIDIAN blank OBSIDIAN STONE m1 DIRT"},
                {"ancient_rune_fire","4","FIRE_CHARGE m2 FIRE_CHARGE BLAZE_POWDER earth FLINT_AND_STEEL FIRE_CHARGE m2 FIRE_CHARGE"},
                {"ancient_rune_water","4","SALMON m2 WATER_BUCKET SAND blank SAND WATER_BUCKET m2 COD"},
                {"ancient_rune_ender","6","ENDER_PEARL e3 ENDER_PEARL ENDER_EYE blank ENDER_EYE ENDER_PEARL e3 ENDER_PEARL"},
                {"ancient_rune_lightning","4","IRON_INGOT m3 IRON_INGOT air PHANTOM_MEMBRANE water IRON_INGOT m3 IRON_INGOT"},
                {"ancient_rune_rainbow","1","RED_DYE m3 CYAN_DYE WHITE_WOOL ender WHITE_WOOL YELLOW_DYE e3 MAGENTA_DYE"},
                {"essence_of_afterlife","1","e3 air e3 earth skull fire e3 water e3"},
                {"ancient_rune_soulbound","1","m3 essence m3 e3 ender e3 m3 essence m3"},
                {"ancient_rune_enchantment","1","m3 glass m3 glass lightning glass m3 glass m3"},
                {"synthetic_shulker_shell","1","e3 ender e3 plate TURTLE_HELMET plate e3 ender e3"},
                {"infernal_bonemeal","8","NETHER_WART earth NETHER_WART m2 BONE_MEAL m2 NETHER_WART BLAZE_POWDER NETHER_WART"},
                {"elytra_scale","1","e3 PHANTOM_MEMBRANE e3 air FEATHER air e3 PHANTOM_MEMBRANE e3"},
                {"elytra","1","air scale air scale LEATHER_CHESTPLATE scale air scale air"},
                {"infused_elytra","1","m3 enchantment m3 glass elytra glass m3 air m3"},
                {"soulbound_elytra","1","e3 soulbound e3 glass infused glass e3 PHANTOM_MEMBRANE e3"},
                {"totem_of_undying","1","GOLD_BLOCK m3 GOLD_BLOCK EMERALD essence EMERALD GOLD_BLOCK m3 GOLD_BLOCK"},
                {"trident","1","NAUTILUS_SHELL m3 NAUTILUS_SHELL staff NETHER_STAR staff alloy m3 DIAMOND_SWORD"}
        };
        for (String[] fixture : fixtures) {
            var recipe = byId.get("ritual_" + fixture[0]);
            check(recipe != null, "Missing ritual " + fixture[0]);
            var grid = Arrays.stream(fixture[2].split(" ")).map(token -> nativeItems.containsKey(token)
                    ? nativeItems.get(token).clone() : ItemStack.of(Material.valueOf(token))).toArray(ItemStack[]::new);
            check(Arrays.equals(grid, recipe.grid()) && recipe.result().getAmount() == Integer.parseInt(fixture[1]),
                    "Wrong independent grid or yield: " + fixture[0]);
            if (fixture[0].equals("totem_of_undying")) {
                check(recipe.result().equals(ItemStack.of(Material.TOTEM_OF_UNDYING)) &&
                        !RebarItem.isRebarItem(recipe.result()), "Totem must be ordinary vanilla output");
            } else if (fixture[0].equals("trident")) {
                check(recipe.result().equals(ItemStack.of(Material.TRIDENT)) &&
                        !RebarItem.isRebarItem(recipe.result()), "Trident must be ordinary vanilla output");
            } else {
                check(RebarItem.isRebarItem(recipe.result(), new NamespacedKey("slimeworks", fixture[0])) &&
                        Key.key("slimeworks:" + fixture[0]).equals(recipe.result().getData(DataComponentTypes.ITEM_MODEL)),
                        "Missing mapped rune identity/model: " + fixture[0]);
            }
            // Accessors must not leak the cached mutable templates.
            recipe.grid()[0].setAmount(2);
            recipe.result().setAmount(1);
            check(Arrays.equals(grid, recipe.grid()) && recipe.result().getAmount() == Integer.parseInt(fixture[1]),
                    "Ritual templates escaped defensive copying");
        }

        Block altar = world.getBlockAt(56, world.getMinHeight() + 63, 56);
        altar.setType(Material.ENCHANTING_TABLE, false);
        var pedestals = new ArrayList<Block>();
        var inventories = new ArrayList<Inventory>();
        Inventory storage = Bukkit.createInventory(null, 36);
        var fixture = new Storage(storage);
        try {
            check(machine.markPlacedBlock(altar, items.ancientAltar()), "Could not mark rune altar");
            for (int[] offset : OFFSETS) {
                Block block = altar.getRelative(offset[0], 0, offset[1]);
                block.setType(Material.DISPENSER, false);
                pedestals.add(block);
                check(machine.markPlacedBlock(block, items.ancientPedestal()), "Could not mark rune pedestal");
                inventories.add(((Dispenser) block.getState()).getInventory());
            }

            // Every recipe may start at any of eight pedestals. The center
            // catalyst is unchanged; arbitrary permutations remain invalid.
            for (var recipe : catalog) {
                for (int shift = 0; shift < RING.length; shift++) {
                    ItemStack[] rotated = rotate(recipe.grid(), shift);
                    load(rotated, inventories, storage);
                    check(machine.ritual(altar, fixture.player, rotated[4]) == Status.CRAFTED &&
                            storage.getItem(0).equals(recipe.result()) && storage.getItem(4) == null,
                            "Native ritual failed at shift " + shift + ": " + recipe.id());
                    for (Inventory inventory : inventories) check(inventory.isEmpty(), "Ritual retained an input");
                    check(machine.ritual(altar, fixture.player, rotated[4]) == Status.CHANGED,
                            "Stale ritual catalyst replay accepted");
                }
            }

            // The same catalyst does not permit an incomplete or swapped layout.
            var earth = byId.get("ritual_ancient_rune_earth");
            var grid = earth.grid();
            ItemStack first = grid[0]; grid[0] = grid[2]; grid[2] = first;
            load(grid, inventories, storage);
            var before = snapshots(inventories);
            var playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)), "Swapped Earth pattern accepted");
            var air = byId.get("ritual_ancient_rune_air");
            grid = air.grid();
            ItemStack fake = ItemStack.of(Material.FIREWORK_STAR);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:blank_rune"));
            grid[4] = fake;
            load(grid, inventories, storage);
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, fake) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)), "Fake catalyst accepted");

            // Multi-item outputs must not overfill or partially debit. A
            // blocked complete Air recipe cannot fall through to another one.
            load(air.grid(), inventories, storage);
            for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, amount(items.blankRune(), 2));
            storage.setItem(0, amount(items.airRune(), 62));
            storage.setItem(1, amount(items.airRune(), 63));
            before = snapshots(inventories);
            playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, amount(items.blankRune(), 2)) == Status.OUTPUT_BLOCKED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Insufficient aggregate rune capacity consumed ingredients");
            storage.setItem(1, amount(items.airRune(), 62));
            check(machine.ritual(altar, fixture.player, amount(items.blankRune(), 2)) == Status.CRAFTED &&
                    storage.getItem(0).getAmount() == 64 && storage.getItem(1).getAmount() == 64 &&
                    storage.getItem(4).equals(items.blankRune()), "Four-rune split capacity failed");

            // Exercise repeated rituals with stacked ingredients on real tiles.
            // Two crafts exhaust one pedestal while all other input stacks
            // retain exactly one item. A stale click cannot spend the next set.
            grid = air.grid();
            load(grid, inventories, storage);
            storage.setItem(4, amount(grid[4], 3));
            for (int i = 0; i < CELLS.length; i++)
                inventories.get(i).setItem(0, amount(grid[CELLS[i]], i == 0 ? 2 : 3));
            check(machine.ritual(altar, fixture.player, amount(grid[4], 3)) == Status.CRAFTED &&
                    amount(items.airRune(), 4).equals(storage.getItem(0)) &&
                    amount(grid[4], 2).equals(storage.getItem(4)), "Stacked ritual first yield/debit");
            for (int i = 0; i < CELLS.length; i++)
                check(amount(grid[CELLS[i]], i == 0 ? 1 : 2).equals(inventories.get(i).getItem(0)),
                        "Stacked ritual first pedestal debit: " + i);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, amount(grid[4], 3)) == Status.CHANGED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Stale stacked catalyst replay changed inventory");

            // Failure after credit must roll back the second cast, including
            // the first successful result and the remaining pedestal counts.
            fixture.failAfter = true;
            check(machine.ritual(altar, fixture.player, amount(grid[4], 2)) == Status.COMMIT_FAILED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Stacked ritual rollback lost prior output or inputs");
            check(machine.ritual(altar, fixture.player, amount(grid[4], 2)) == Status.CRAFTED &&
                    amount(items.airRune(), 8).equals(storage.getItem(0)) &&
                    grid[4].equals(storage.getItem(4)), "Stacked ritual retry did not credit exactly once");
            check(inventories.get(0).isEmpty(), "Exhausted pedestal retained an ingredient");
            for (int i = 1; i < CELLS.length; i++)
                check(grid[CELLS[i]].equals(inventories.get(i).getItem(0)),
                        "Stacked ritual second pedestal debit: " + i);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Incomplete stacked ritual changed remaining inputs or output");

            // Actual crafted rune results feed the next ritual. Keep a bounded
            // bank of produced ingredients rather than inventing fresh runes.
            var bank = new java.util.HashMap<String, ItemStack>();
            for (int i = 0; i < 5; i++) {
                var blank = byId.get("ritual_blank_rune");
                load(blank.grid(), inventories, storage);
                check(machine.ritual(altar, fixture.player, blank.grid()[4]) == Status.CRAFTED, "Blank prerequisite failed");
                deposit(bank, "blank_rune", storage.getItem(0));
            }
            // Soulbound consumes two separately produced Essence outputs.
            for (var recipe : catalog.subList(1, 14)) {
                if (recipe.id().equals("ritual_ancient_rune_soulbound")) {
                    check(bank.get("essence_of_afterlife").equals(items.essenceOfAfterlife()), "Missing first Essence");
                    craftFromBank(byId.get("ritual_essence_of_afterlife"), bank, inventories, storage, altar, machine, fixture, items);
                    check(bank.get("essence_of_afterlife").equals(amount(items.essenceOfAfterlife(), 2)), "Missing second Essence");
                }
                if (recipe.id().equals("ritual_elytra_scale"))
                    craftFromBank(byId.get("ritual_ancient_rune_air"), bank, inventories, storage, altar, machine, fixture, items);
                craftFromBank(recipe, bank, inventories, storage, altar, machine, fixture, items);
            }
            check(bank.get("elytra_scale").equals(items.elytraScale()) &&
                    bank.get("ancient_rune_air").getAmount() == 3 &&
                    items.elytraScale().getType() == Material.FEATHER,
                    "Scale must consume two actually crafted Air Runes");
            check(bank.get("synthetic_shulker_shell").equals(items.syntheticShulkerShell()) &&
                    bank.get("ancient_rune_ender").getAmount() == 2, "Synthetic shell did not spend two real Ender Runes");
            checkShellCrafting(world, bank.get("synthetic_shulker_shell"), items);
            check(bank.get("infernal_bonemeal").equals(amount(items.infernalBonemeal(), 8)), "Infernal Bonemeal ritual yield");
            check(!bank.containsKey("essence_of_afterlife") &&
                    bank.get("ancient_rune_soulbound").equals(items.soulboundRune()) &&
                    bank.get("ancient_rune_enchantment").equals(items.enchantmentRune()),
                    "Advanced ritual chain did not conserve dependencies");

            // Exercise the vanilla-output recipe with an actually crafted Essence.
            // Keep the existing progression bank unchanged for subsequent Elytra checks.
            var essenceRecipe = byId.get("ritual_essence_of_afterlife");
            load(essenceRecipe.grid(), inventories, storage);
            check(machine.ritual(altar, fixture.player, essenceRecipe.grid()[4]) == Status.CRAFTED,
                    "Totem prerequisite craft failed");
            var craftedEssence = storage.getItem(0).clone();
            var totem = byId.get("ritual_totem_of_undying");
            var totemGrid = totem.grid();
            totemGrid[4] = craftedEssence;
            var fakeEssence = ItemStack.of(craftedEssence.getType());
            fakeEssence.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:essence_of_afterlife"));
            var futureEssence = craftedEssence.clone();
            futureEssence.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (var invalid : List.of(fakeEssence, futureEssence)) {
                load(totemGrid, inventories, storage);
                storage.setItem(4, invalid);
                before = snapshots(inventories); playerBefore = snapshot(storage);
                check(machine.ritual(altar, fixture.player, invalid) == Status.INPUT_MISSING &&
                        same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                        "Counterfeit or future Essence accepted");
            }
            load(totemGrid, inventories, storage);
            for (int slot = 0; slot < storage.getSize(); slot++) storage.setItem(slot, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, amount(craftedEssence, 2));
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, amount(craftedEssence, 2)) == Status.OUTPUT_BLOCKED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Full Totem storage debited inputs");
            storage.setItem(4, craftedEssence);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            fixture.failAfter = true;
            check(machine.ritual(altar, fixture.player, craftedEssence) == Status.COMMIT_FAILED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Totem failed-credit rollback lost ingredients");
            check(machine.ritual(altar, fixture.player, craftedEssence) == Status.CRAFTED &&
                    ItemStack.of(Material.TOTEM_OF_UNDYING).equals(storage.getItem(4)) &&
                    inventories.stream().allMatch(Inventory::isEmpty),
                    "Actual Totem craft did not use released catalyst slot");
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, craftedEssence) == Status.CHANGED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Totem replay created another result");

            // The vanilla weapon must consume only pristine, authentic ingredients.
            var trident = byId.get("ritual_trident");
            var tridentGrid = trident.grid();
            var fakeStaff = ItemStack.of(Material.STICK);
            fakeStaff.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:staff_elemental_water"));
            var futureWaterStaff = items.waterStaff();
            futureWaterStaff.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            var fakeAlloy = ItemStack.of(Material.IRON_INGOT);
            fakeAlloy.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:reinforced_alloy_ingot"));
            var damagedSword = ItemStack.of(Material.DIAMOND_SWORD);
            damagedSword.editMeta(org.bukkit.inventory.meta.Damageable.class, meta -> meta.setDamage(1));
            var customStar = ItemStack.of(Material.NETHER_STAR);
            customStar.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom Star")));
            for (var invalid : List.of(fakeStaff, futureWaterStaff, items.elementalStaff(), fakeAlloy, damagedSword, customStar)) {
                var invalidGrid = trident.grid();
                int cell = invalid.getType() == Material.STICK ? 3 :
                        invalid.getType() == Material.IRON_INGOT ? 6 :
                        invalid.getType() == Material.DIAMOND_SWORD ? 8 : 4;
                invalidGrid[cell] = invalid;
                load(invalidGrid, inventories, storage);
                before = snapshots(inventories); playerBefore = snapshot(storage);
                check(machine.ritual(altar, fixture.player, invalidGrid[4]) == Status.INPUT_MISSING &&
                        same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                        "Trident consumed invalid ingredient: " + cell);
            }
            load(tridentGrid, inventories, storage);
            for (int slot = 0; slot < storage.getSize(); slot++) storage.setItem(slot, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, amount(tridentGrid[4], 2));
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, amount(tridentGrid[4], 2)) == Status.OUTPUT_BLOCKED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Full Trident storage consumed ingredients");
            storage.setItem(4, tridentGrid[4]);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            fixture.failAfter = true;
            check(machine.ritual(altar, fixture.player, tridentGrid[4]) == Status.COMMIT_FAILED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Trident failed-credit rollback lost inputs");
            check(machine.ritual(altar, fixture.player, tridentGrid[4]) == Status.CRAFTED &&
                    ItemStack.of(Material.TRIDENT).equals(storage.getItem(4)) &&
                    inventories.stream().allMatch(Inventory::isEmpty),
                    "Trident failed to use released catalyst slot");
            for (int slot = 0; slot < storage.getSize(); slot++) if (slot != 4)
                check(ItemStack.of(Material.DIRT, 64).equals(storage.getItem(slot)), "Trident changed unrelated storage");
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, tridentGrid[4]) == Status.CHANGED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)), "Trident replay created output");

            // Use actual produced Air Runes and four distinct crafted Scales, not registry grants.
            for (int i = 0; i < 2; i++) {
                craftFromBank(byId.get("ritual_blank_rune"), bank, inventories, storage, altar, machine, fixture, items);
                craftFromBank(byId.get("ritual_ancient_rune_air"), bank, inventories, storage, altar, machine, fixture, items);
            }
            for (int i = 0; i < 3; i++)
                craftFromBank(byId.get("ritual_elytra_scale"), bank, inventories, storage, altar, machine, fixture, items);
            check(bank.get("elytra_scale").getAmount() == 4 && bank.get("ancient_rune_air").getAmount() == 5,
                    "Elytra prerequisite quantities incorrect");
            var elytra = byId.get("ritual_elytra");
            craftFromBank(elytra, bank, inventories, storage, altar, machine, fixture, items);
            check(!bank.containsKey("elytra_scale") && bank.get("ancient_rune_air").getAmount() == 1 &&
                    bank.get("elytra").equals(items.elytra()) && items.elytra().getType() == Material.ELYTRA &&
                    items.elytra().getMaxStackSize() == 1 && items.elytra().getEnchantments().isEmpty(),
                    "Elytra did not conserve crafted prerequisites or native equipment properties");
            check(!RebarItem.isRebarItem(ItemStack.of(Material.ELYTRA)), "Vanilla Elytra was converted");

            // Upgrade the actual previously crafted Elytra and runes, not grants.
            var infused = byId.get("ritual_infused_elytra");
            craftFromBank(infused, bank, inventories, storage, altar, machine, fixture, items);
            var wings = bank.get("infused_elytra");
            var equipment = wings.getData(DataComponentTypes.EQUIPPABLE);
            var ordinary = ItemStack.of(Material.ELYTRA).getData(DataComponentTypes.EQUIPPABLE);
            check(!bank.containsKey("elytra") && !bank.containsKey("ancient_rune_air") &&
                    !bank.containsKey("ancient_rune_enchantment") &&
                    wings.equals(items.infusedElytra()) && wings.getType() == Material.ELYTRA &&
                    wings.getMaxStackSize() == 1 &&
                    wings.getEnchantments().equals(Map.of(org.bukkit.enchantments.Enchantment.MENDING, 1)) &&
                    wings.hasData(DataComponentTypes.GLIDER) && equipment != null && ordinary != null &&
                    Key.key("slimeworks:infused_elytra").equals(equipment.assetId()) &&
                    equipment.toBuilder().assetId(ordinary.assetId()).build().equals(ordinary),
                    "Infused Elytra lost native equipment properties, Mending or ingredient conservation");

            var boundRecipe = byId.get("ritual_soulbound_elytra");
            craftFromBank(boundRecipe, bank, inventories, storage, altar, machine, fixture, items);
            var boundWings = bank.get("soulbound_elytra");
            var boundEquipment = boundWings.getData(DataComponentTypes.EQUIPPABLE);
            check(!bank.containsKey("infused_elytra") && !bank.containsKey("ancient_rune_soulbound") &&
                    boundWings.equals(items.soulboundElytra()) &&
                    com.wickidcow.slimeworks.AdvancedRuneListener.isBound(boundWings) &&
                    boundWings.getEnchantments().equals(wings.getEnchantments()) &&
                    boundWings.hasData(DataComponentTypes.GLIDER) && boundEquipment != null &&
                    Key.key("slimeworks:soulbound_elytra").equals(boundEquipment.assetId()) &&
                    boundEquipment.toBuilder().assetId(ordinary.assetId()).build().equals(ordinary),
                    "Soulbound Elytra lost binding, Mending, equipment properties or ingredient conservation");

            var counterfeitInfused = ItemStack.of(Material.ELYTRA);
            counterfeitInfused.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:infused_elytra"));
            var damagedInfused = items.infusedElytra();
            damagedInfused.setData(DataComponentTypes.DAMAGE, 1);
            var prebound = new com.wickidcow.slimeworks.AdvancedRuneListener(items, size -> 0)
                    .apply(items.infusedElytra(), items.soulboundRune()).target();
            for (ItemStack invalid : List.of(items.elytra(), counterfeitInfused, damagedInfused, prebound, boundWings)) {
                grid = boundRecipe.grid(); grid[4] = invalid;
                load(grid, inventories, storage);
                before = snapshots(inventories); playerBefore = snapshot(storage);
                check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                        same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                        "Soulbound Elytra accepted noncanonical catalyst");
            }
            grid = boundRecipe.grid();
            load(grid, inventories, storage);
            for (int slot = 0; slot < 36; slot++) if (slot != 4) storage.setItem(slot, ItemStack.of(Material.DIRT, 64));
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.CRAFTED &&
                    items.soulboundElytra().equals(storage.getItem(4)), "Bound upgrade failed with full storage");
            for (Inventory inventory : inventories) check(inventory.isEmpty(), "Bound upgrade retained an ingredient");
            for (int slot = 0; slot < 36; slot++) if (slot != 4)
                check(ItemStack.of(Material.DIRT, 64).equals(storage.getItem(slot)), "Bound upgrade changed unrelated storage");

            // Refuse vanilla, visual-only, damaged, renamed, enchanted and future-schema catalysts.
            var counterfeit = ItemStack.of(Material.ELYTRA);
            counterfeit.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:elytra"));
            var damaged = items.elytra();
            damaged.setData(DataComponentTypes.DAMAGE, 1);
            var renamed = items.elytra();
            renamed.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Renamed wings")));
            var enchanted = items.elytra();
            enchanted.editMeta(meta -> meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, false));
            var future = items.elytra();
            future.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (ItemStack invalid : List.of(ItemStack.of(Material.ELYTRA), counterfeit, damaged, renamed, enchanted, future, wings)) {
                grid = infused.grid();
                grid[4] = invalid;
                load(grid, inventories, storage);
                before = snapshots(inventories); playerBefore = snapshot(storage);
                check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                        same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                        "Infused Elytra accepted a noncanonical catalyst");
            }
            grid = infused.grid();
            load(grid, inventories, storage);
            for (int slot = 0; slot < 36; slot++) if (slot != 4) storage.setItem(slot, ItemStack.of(Material.DIRT, 64));
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.CRAFTED &&
                    items.infusedElytra().equals(storage.getItem(4)), "Infusion did not reuse freed catalyst slot");
            for (Inventory inventory : inventories) check(inventory.isEmpty(), "Infusion retained an ingredient");
            for (int slot = 0; slot < 36; slot++) if (slot != 4)
                check(ItemStack.of(Material.DIRT, 64).equals(storage.getItem(slot)), "Infusion changed unrelated storage");

            // Refuse a visual-only Scale, an unsupported schema and a custom chestplate.
            ItemStack fakeScale = ItemStack.of(Material.FEATHER);
            fakeScale.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:elytra_scale"));
            ItemStack futureScale = items.elytraScale();
            futureScale.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (ItemStack invalid : List.of(ItemStack.of(Material.FEATHER), fakeScale, futureScale)) {
                grid = elytra.grid(); grid[1] = invalid;
                load(grid, inventories, storage);
                before = snapshots(inventories); playerBefore = snapshot(storage);
                check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                        same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                        "Elytra accepted unauthenticated Scale");
            }
            grid = elytra.grid();
            grid[4].editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom chestplate")));
            load(grid, inventories, storage);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Elytra consumed a customized catalyst");

            // Even full storage can fit one unstackable result into the slot freed by the catalyst.
            grid = elytra.grid(); load(grid, inventories, storage);
            for (int i = 0; i < 36; i++) if (i != 4) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.CRAFTED &&
                    items.elytra().equals(storage.getItem(4)), "Elytra did not use the freed catalyst slot");
            for (Inventory inventory : inventories) check(inventory.isEmpty(), "Elytra retained an ingredient");
            for (int i = 0; i < 36; i++) if (i != 4)
                check(ItemStack.of(Material.DIRT, 64).equals(storage.getItem(i)), "Elytra changed unrelated storage");

            // Scale acquisition refuses visual-only Air Runes and blocked storage.
            var scale = byId.get("ritual_elytra_scale");
            grid = scale.grid();
            ItemStack fakeAir = ItemStack.of(items.airRune().getType());
            fakeAir.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:ancient_rune_air"));
            grid[3] = fakeAir;
            load(grid, inventories, storage);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, grid[4]) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Scale accepted a model-only Air Rune");
            grid = scale.grid();
            load(grid, inventories, storage);
            for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
            storage.setItem(4, amount(grid[4], 2));
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, amount(grid[4], 2)) == Status.OUTPUT_BLOCKED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Blocked scale output consumed ingredients");

            // An asymmetric Rainbow ring cannot be reflected or scrambled.
            var rainbow = byId.get("ritual_ancient_rune_rainbow");
            ItemStack[] reflected = rainbow.grid();
            ItemStack[] original = rainbow.grid();
            for (int i = 0; i < RING.length; i++)
                reflected[RING[i]] = original[RING[(RING.length - i) % RING.length]];
            load(reflected, inventories, storage);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            check(machine.ritual(altar, fixture.player, reflected[4]) == Status.INPUT_MISSING &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Reflected Rainbow ring accepted");

            // Fault injection after the result write must remove the credit
            // before restoring all eight pedestal snapshots.
            load(air.grid(), inventories, storage);
            before = snapshots(inventories); playerBefore = snapshot(storage);
            fixture.failAfter = true;
            check(machine.ritual(altar, fixture.player, air.grid()[4]) == Status.COMMIT_FAILED &&
                    same(before, inventories) && Arrays.equals(playerBefore, snapshot(storage)),
                    "Multi-output ritual rollback failed");
        } finally {
            storage.clear();
            inventories.forEach(Inventory::clear);
            pedestals.forEach(block -> block.setType(Material.AIR, false));
            altar.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_ELEMENTAL_RUNES_PASS (" + catalog.size() + " rituals, eight rotations, stacked rollback/retry, native yields, dependency chain and synthetic shell crafting)");
    }

    private static void checkShellCrafting(World world, ItemStack shell, SlimeworksItems items) {
        Class<?> vanillaIngredient = io.github.pylonmc.rebar.item.interfaces.VanillaCraftingIngredientItem.class;
        check(RebarItem.isRebarItem(shell, vanillaIngredient), "Synthetic shell lacks Rebar's vanilla crafting opt-in");
        check(!RebarItem.isRebarItem(items.enderRune(), vanillaIngredient), "Unrelated rune is a vanilla crafting ingredient");
        check(!RebarItem.isRebarItem(ItemStack.of(Material.SHULKER_SHELL), vanillaIngredient),
                "Ordinary shell must remain vanilla");
        // Exercise actual Paper recipe matching with both synthetic shells
        // and mixed natural/synthetic inputs in both orders. Rebar's marker
        // opt-in, rather than a parallel crafting listener, permits vanilla use.
        for (int variant = 0; variant < 3; variant++) {
            ItemStack[] matrix = new ItemStack[9];
            matrix[1] = variant == 1 ? ItemStack.of(Material.SHULKER_SHELL) : shell.clone();
            matrix[4] = ItemStack.of(Material.CHEST);
            matrix[7] = variant == 2 ? ItemStack.of(Material.SHULKER_SHELL) : shell.clone();
            var recipe = Bukkit.getCraftingRecipe(matrix, world);
            check(recipe != null && recipe.getResult().getType() == Material.SHULKER_BOX &&
                    recipe.getResult().getAmount() == 1 && !RebarItem.isRebarItem(recipe.getResult()),
                    "Synthetic/mixed vanilla Shulker Box recipe did not match: " + variant);
        }
        ItemStack[] incomplete = new ItemStack[9];
        incomplete[1] = shell.clone();
        incomplete[4] = ItemStack.of(Material.CHEST);
        check(Bukkit.getCraftingRecipe(incomplete, world) == null, "One shell must not craft a box");
    }

    private static ItemStack[] rotate(ItemStack[] grid, int shift) {
        ItemStack[] result = new ItemStack[9];
        result[4] = grid[4].clone();
        for (int i = 0; i < RING.length; i++)
            result[RING[(i + shift) % RING.length]] = grid[RING[i]].clone();
        return result;
    }

    private static void craftFromBank(AncientAltarRecipes.Ritual recipe, Map<String, ItemStack> bank,
                                      List<Inventory> inventories, Inventory storage, Block altar,
                                      AncientAltarSupport machine, Storage fixture, SlimeworksItems items) {
        ItemStack[] actual = recipe.grid();
        for (int i = 0; i < actual.length; i++) {
            ItemStack input = actual[i];
            if (!RebarItem.isRebarItem(input) ||
                    (input.getType() != Material.FIREWORK_STAR && !input.isSimilar(items.essenceOfAfterlife()) &&
                            !input.isSimilar(items.elytraScale()) && !input.isSimilar(items.elytra()) &&
                            !input.isSimilar(items.infusedElytra()))) continue;
            String id = input.getData(DataComponentTypes.ITEM_MODEL).value();
            ItemStack available = bank.get(id);
            check(available != null && available.getAmount() > 0 && available.isSimilar(input),
                    "Missing actual earlier ritual result: " + id);
            actual[i] = amount(available, 1);
            if (available.getAmount() == 1) bank.remove(id);
            else available.setAmount(available.getAmount() - 1);
        }
        load(actual, inventories, storage);
        check(machine.ritual(altar, fixture.player, actual[4]) == Status.CRAFTED &&
                storage.getItem(0).equals(recipe.result()), "Dependent rune failed: " + recipe.id());
        deposit(bank, recipe.id().substring("ritual_".length()), storage.getItem(0));
    }

    private static void deposit(Map<String, ItemStack> bank, String id, ItemStack item) {
        ItemStack current = bank.get(id);
        bank.put(id, amount(item, item.getAmount() + (current == null ? 0 : current.getAmount())));
    }
    private static void load(ItemStack[] grid, List<Inventory> pedestals, Inventory storage) {
        storage.clear();
        storage.setItem(4, grid[4].clone());
        for (int i = 0; i < CELLS.length; i++) {
            pedestals.get(i).clear();
            pedestals.get(i).setItem(0, grid[CELLS[i]].clone());
        }
    }
    private static final class Storage {
        boolean failAfter;
        final PlayerInventory player;
        Storage(Inventory inventory) {
            player = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> 4;
                        case "getMaxStackSize" -> inventory.getMaxStackSize();
                        case "getStorageContents" -> snapshot(inventory);
                        case "setStorageContents" -> {
                            inventory.setContents((ItemStack[]) args[0]);
                            if (failAfter) { failAfter = false; throw new IllegalStateException("test after write"); }
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected player inventory call: " + method.getName());
                    });
        }
    }
    private static ItemStack amount(ItemStack stack, int count) {
        ItemStack copy = stack.clone(); copy.setAmount(count); return copy;
    }
    private static List<ItemStack[]> snapshots(List<Inventory> inventories) {
        return inventories.stream().map(ElementalRuneNativeChecks::snapshot).toList();
    }
    private static boolean same(List<ItemStack[]> expected, List<Inventory> inventories) {
        for (int i = 0; i < inventories.size(); i++)
            if (!Arrays.equals(expected.get(i), snapshot(inventories.get(i)))) return false;
        return true;
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String reason) { if (!valid) throw new AssertionError(reason); }
}
