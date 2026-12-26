package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener.Outcome;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.OutputChestSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class MagicWorkbenchNativeChecks {
    private MagicWorkbenchNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.magicworkbench.use");
        check(permission != null && permission.getDefault().getValue(false), "Magic Workbench permission missing");
        Block table = world.getBlockAt(50, world.getMinHeight() + 57, 50);
        Block vertical = table.getRelative(BlockFace.DOWN);
        table.setType(Material.CRAFTING_TABLE, false);
        var local = new EnhancedCraftingListener(items, logger);
        var chests = new OutputChestSupport(addon, items);
        var recipes = MagicWorkbenchRecipes.catalog(items).stream()
                .filter(recipe -> recipe.id().equals("craft_common_talisman") || recipe.id().equals("craft_necrotic_skull") || recipe.id().equals("craft_diet_cookie") || recipe.id().equals("craft_staff_elemental") || recipe.id().equals("craft_staff_elemental_water") || recipe.id().equals("craft_staff_elemental_fire") || recipe.id().equals("craft_staff_elemental_wind") || recipe.id().equals("craft_angel_talisman") || recipe.id().equals("craft_ender_angel_talisman") || recipe.id().equals("craft_fire_talisman") || recipe.id().equals("craft_ender_fire_talisman") || recipe.id().equals("craft_ender_water_talisman") || recipe.id().equals("craft_ender_lava_talisman") || recipe.id().equals("craft_warrior_talisman") || recipe.id().equals("craft_ender_warrior_talisman") || recipe.id().equals("craft_knight_talisman") || recipe.id().equals("craft_ender_knight_talisman") || recipe.id().equals("craft_traveller_talisman") || recipe.id().equals("craft_ender_traveller_talisman"))
                .toList();
        check(recipes.size() == 19, "Expected nineteen stackable-input magic recipes");
        var water = MagicWorkbenchRecipes.catalog(items).stream()
                .filter(recipe -> recipe.id().equals("craft_water_talisman")).findFirst().orElseThrow();
        var lavaWalker = MagicWorkbenchRecipes.catalog(items).stream()
                .filter(recipe -> recipe.id().equals("craft_lava_talisman")).findFirst().orElseThrow();
        var bucketRecipes = List.of(water, lavaWalker);
        var cover = MagicWorkbenchRecipes.enhanced(items).getFirst();
        var lava = MagicWorkbenchRecipes.lavaCrystal(items);

        ItemStack m2 = items.lump(false, 2), m3 = items.lump(false, 3), g8 = items.gold(8);
        assertRecipe(cover, "magical_book_cover", items.magicalBookCover(),
                null, m2, null, m2, ItemStack.of(Material.BOOK), m2, null, m2, null);
        assertRecipe(recipes.get(0), "common_talisman", items.commonTalisman(),
                m2, g8, m2, null, ItemStack.of(Material.EMERALD), null, m2, g8, m2);
        assertRecipe(recipes.get(1), "necrotic_skull", items.necroticSkull(),
                m3, null, m3, null, ItemStack.of(Material.WITHER_SKELETON_SKULL), null, m3, null, m3);
        assertRecipe(recipes.get(2), "diet_cookie", items.dietCookie(),
                items.elytraScale(), ItemStack.of(Material.COOKIE), null, null, null, null, null, null, null);
        assertRecipe(recipes.get(3), "staff_elemental", items.elementalStaff(),
                null, items.magicalBookCover(), m3, null, ItemStack.of(Material.STICK),
                items.magicalBookCover(), m3, null, null);
        assertRecipe(recipes.get(4), "staff_elemental_water", items.waterStaff(),
                items.elementalStaff(), ItemStack.of(Material.LILY_PAD), null, null, m2, null,
                null, ItemStack.of(Material.LILY_PAD), items.elementalStaff());
        assertRecipe(recipes.get(5), "staff_elemental_fire", items.fireStaff(),
                null, items.lavaCrystal(), null, null, items.elementalStaff(), null,
                null, items.elementalStaff(), null);
        assertRecipe(recipes.get(6), "staff_elemental_wind", items.windStaff(),
                items.elementalStaff(), ItemStack.of(Material.FEATHER), null, null, items.lump(true, 3), null,
                null, ItemStack.of(Material.FEATHER), items.elementalStaff());
        ItemStack feather = ItemStack.of(Material.FEATHER), ender3 = items.lump(true, 3);
        assertRecipe(recipes.get(7), "angel_talisman", items.angelTalisman(),
                m3, feather, m3, null, items.commonTalisman(), null, m3, feather, m3);
        assertRecipe(recipes.get(8), "ender_angel_talisman", items.enderAngelTalisman(),
                ender3, null, ender3, null, items.angelTalisman(), null, ender3, null, ender3);
        assertRecipe(recipes.get(9), "fire_talisman", items.fireTalisman(),
                m3, items.lavaCrystal(), m3, null, items.commonTalisman(), null, m3, items.lavaCrystal(), m3);
        assertRecipe(recipes.get(10), "ender_fire_talisman", items.enderFireTalisman(),
                ender3, null, ender3, null, items.fireTalisman(), null, ender3, null, ender3);
        assertRecipe(water, "water_talisman", items.waterTalisman(),
                m3, null, m3, ItemStack.of(Material.WATER_BUCKET), items.commonTalisman(),
                ItemStack.of(Material.FISHING_ROD), m3, null, m3);
        assertRecipe(lavaWalker, "lava_talisman", items.lavaTalisman(),
                m3, null, m3, items.lavaCrystal(), items.commonTalisman(),
                ItemStack.of(Material.LAVA_BUCKET), m3, null, m3);
        assertRecipe(recipes.get(11), "ender_water_talisman", items.enderWaterTalisman(),
                ender3, null, ender3, null, items.waterTalisman(), null, ender3, null, ender3);
        assertRecipe(recipes.get(12), "ender_lava_talisman", items.enderLavaTalisman(),
                ender3, null, ender3, null, items.lavaTalisman(), null, ender3, null, ender3);
        assertRecipe(recipes.get(13), "warrior_talisman", items.warriorTalisman(),
                m3, items.reinforcedAlloy(), m3, null, items.commonTalisman(), null, m3, items.reinforcedAlloy(), m3);
        assertRecipe(recipes.get(14), "ender_warrior_talisman", items.enderWarriorTalisman(),
                ender3, null, ender3, null, items.warriorTalisman(), null, ender3, null, ender3);
        assertRecipe(recipes.get(15), "knight_talisman", items.knightTalisman(),
                m3, items.gildedIron(), m3, null, items.warriorTalisman(), null, m3, items.gildedIron(), m3);
        assertRecipe(recipes.get(16), "ender_knight_talisman", items.enderKnightTalisman(),
                ender3, null, ender3, null, items.knightTalisman(), null, ender3, null, ender3);
        assertRecipe(recipes.get(17), "traveller_talisman", items.travellerTalisman(),
                m3, null, m3, items.windStaff(), items.angelTalisman(), items.windStaff(), m3, null, m3);
        assertRecipe(recipes.get(18), "ender_traveller_talisman", items.enderTravellerTalisman(),
                ender3, null, ender3, null, items.travellerTalisman(), null, ender3, null, ender3);
        ItemStack m1 = items.lump(false, 1), blaze = ItemStack.of(Material.BLAZE_POWDER);
        assertRecipe(lava, "lava_crystal", items.lavaCrystal(),
                m1, blaze, m1, blaze, items.fireRune(), blaze, m1, blaze, m1);
        check(items.lavaCrystal().getType() == Material.PLAYER_HEAD &&
                items.fireStaff().getType() == Material.STICK &&
                items.fireStaff().getEnchantments().equals(java.util.Map.of(org.bukkit.enchantments.Enchantment.FIRE_ASPECT, 5)) &&
                items.elementalStaff().getEnchantments().isEmpty() &&
                items.waterStaff().getEnchantments().isEmpty() &&
                ItemStack.of(Material.STICK).getEnchantments().isEmpty(),
                "Fire Staff must have exactly native Fire Aspect V on its mapped carrier");
        var vanillaCookie = ItemStack.of(Material.COOKIE);
        var diet = items.dietCookie();
        var food = diet.getData(DataComponentTypes.FOOD);
        var vanillaFood = vanillaCookie.getData(DataComponentTypes.FOOD);
        var consume = diet.getData(DataComponentTypes.CONSUMABLE);
        var vanillaConsume = vanillaCookie.getData(DataComponentTypes.CONSUMABLE);
        check(food.canAlwaysEat() && food.nutrition() == vanillaFood.nutrition() &&
                food.saturation() == vanillaFood.saturation(), "Diet Cookie nutrition/admission incorrect");
        check(consume.consumeSeconds() == vanillaConsume.consumeSeconds() &&
                consume.animation() == vanillaConsume.animation() && consume.consumeEffects().size() == 1 &&
                consume.consumeEffects().getFirst() instanceof
                        io.papermc.paper.datacomponent.item.consumable.ConsumeEffect.ApplyStatusEffects effect &&
                effect.probability() == 1f && effect.effects().size() == 1 &&
                effect.effects().getFirst().getType().equals(org.bukkit.potion.PotionEffectType.LEVITATION) &&
                effect.effects().getFirst().getDuration() == 60 && effect.effects().getFirst().getAmplifier() == 0,
                "Diet Cookie native consumption must apply exactly Levitation I for 60 ticks");
        try {
            // Independent structure checks in all directions with real block states.
            for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST)) {
                Block input = table.getRelative(face), shelf = table.getRelative(face.getOppositeFace());
                input.setType(Material.DISPENSER, false);
                shelf.setType(Material.BOOKSHELF, false);
                Inventory inv = ((Dispenser) input.getState()).getInventory();
                try {
                    check(input.equals(EnhancedCraftingListener.findMagicDispenser(table)), "Missing orientation: " + face);
                    inv.setContents(recipes.getFirst().inputs());
                    check(local.craftMagic(table) == Outcome.CRAFTED && inv.getItem(0).equals(items.commonTalisman()),
                            "Magic recipe failed at " + face);
                    shelf.setType(Material.CHISELED_BOOKSHELF, false);
                    check(local.craftMagic(table) == Outcome.INVALID_STRUCTURE, "Wrong shelf accepted");
                } finally {
                    inv.clear();
                    input.setType(Material.AIR, false);
                    shelf.setType(Material.AIR, false);
                }
            }
            Block input = table.getRelative(BlockFace.EAST), shelf = table.getRelative(BlockFace.WEST);
            Block crossInput = table.getRelative(BlockFace.NORTH), crossShelf = table.getRelative(BlockFace.SOUTH);
            input.setType(Material.DISPENSER, false);
            shelf.setType(Material.BOOKSHELF, false);
            Inventory inv = ((Dispenser) input.getState()).getInventory();
            // A known valid east/west station cannot be selected when another
            // horizontal orientation is unavailable. Proxy only that neighbor;
            // keep the actual table, inventory and all other blocks native.
            Block unknown = NativeChecks.unavailableBlock(world);
            Block boundaryTable = (Block) java.lang.reflect.Proxy.newProxyInstance(
                    Block.class.getClassLoader(), new Class<?>[]{Block.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("getRelative") && args != null &&
                                args.length == 1 && args[0] == BlockFace.NORTH) return unknown;
                        return method.invoke(table, args);
                    });
            inv.setContents(recipes.getFirst().inputs());
            var boundaryBefore = snapshot(inv);
            check(EnhancedCraftingListener.findMagicDispenser(boundaryTable) == null &&
                    local.craftMagic(boundaryTable) == Outcome.INVALID_STRUCTURE &&
                    Arrays.equals(boundaryBefore, snapshot(inv)) &&
                    !world.isChunkLoaded(unknown.getX() >> 4, unknown.getZ() >> 4),
                    "Unknown Magic Workbench orientation selected an inventory or loaded a chunk");
            crossInput.setType(Material.DISPENSER, false);
            crossShelf.setType(Material.BOOKSHELF, false);
            Inventory other = ((Dispenser) crossInput.getState()).getInventory();
            inv.setContents(recipes.get(0).inputs());
            other.setContents(recipes.get(1).inputs());
            var before = snapshot(inv);
            var otherBefore = snapshot(other);
            check(local.craftMagic(table) == Outcome.INVALID_STRUCTURE &&
                    Arrays.equals(before, snapshot(inv)) && Arrays.equals(otherBefore, snapshot(other)),
                    "Ambiguous crossing selected a dispenser");
            other.clear();
            crossInput.setType(Material.AIR, false);
            crossShelf.setType(Material.AIR, false);

            vertical.setType(Material.DISPENSER, false);
            Inventory ordinary = ((Dispenser) vertical.getState()).getInventory();
            ItemStack craftedCrystal;
            try {
                ordinary.setContents(cover.inputs());
                check(local.craftMagic(table) == Outcome.INVALID_STRUCTURE && Arrays.equals(before, snapshot(inv)),
                        "Magic Workbench overrode vertical Enhanced Crafting Table");
                check(local.craft(table) == Outcome.CRAFTED && ordinary.getItem(0).equals(items.magicalBookCover()),
                        "Book Cover failed at Enhanced Crafting Table");
                ordinary.setContents(doubled(lava.inputs()));
                var lavaBefore = snapshot(ordinary);
                check(local.craft(table) == Outcome.OUTPUT_BLOCKED && Arrays.equals(lavaBefore, snapshot(ordinary)),
                        "Full stacked Lava Crystal grid consumed ingredients without result space");
                ordinary.setContents(lava.inputs());
                var fakeRune = ItemStack.of(items.fireRune().getType());
                fakeRune.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:ancient_rune_fire"));
                ordinary.setItem(4, fakeRune);
                lavaBefore = snapshot(ordinary);
                check(local.craft(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(lavaBefore, snapshot(ordinary)),
                        "Visual-only Fire Rune accepted");
                ordinary.setContents(lava.inputs());
                check(local.craft(table) == Outcome.CRAFTED && items.lavaCrystal().equals(ordinary.getItem(0)),
                        "Actual Lava Crystal craft failed");
                craftedCrystal = ordinary.getItem(0).clone();
                for (int slot = 1; slot < 9; slot++) check(ordinary.getItem(slot) == null, "Crystal craft left input");
                check(local.craft(table) == Outcome.PATTERN_MISMATCH, "Lava Crystal replay produced another crystal");
                for (var recipe : bucketRecipes) {
                    ordinary.setContents(recipe.inputs());
                    var ordinaryBefore = snapshot(ordinary);
                    check(local.craft(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(ordinaryBefore,snapshot(ordinary)),
                            "Enhanced table accepted a bucket talisman");
                }
                for (var recipe : recipes) {
                    ordinary.setContents(recipe.inputs());
                    var ordinaryBefore = snapshot(ordinary);
                    check(local.craft(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(ordinaryBefore, snapshot(ordinary)),
                            "Enhanced Crafting Table accepted Magic Workbench recipe: " + recipe.id());
                }
            } finally {
                ordinary.clear();
                vertical.setType(Material.AIR, false);
            }

            inv.setContents(cover.inputs());
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Magic Workbench accepted Book Cover");
            inv.setContents(lava.inputs());
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Lava Crystal crafted at wrong station");
            for (var recipe : recipes) {
                inv.setContents(recipe.inputs());
                check(local.craftMagic(table) == Outcome.CRAFTED && inv.getItem(0).equals(recipe.output()),
                        "Incorrect local result: " + recipe.id());
                for (int i = 1; i < 9; i++) check(inv.getItem(i) == null, "Incorrect magic ingredient debit");
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH, "Magic output duplicated");

                inv.setContents(recipe.inputs());
                int occupied = 0;
                while (recipe.grid()[occupied] == null) occupied++;
                ItemStack fake = ItemStack.of(recipe.inputs()[occupied].getType());
                fake.setData(DataComponentTypes.ITEM_MODEL, Key.key(recipe.grid()[occupied].id()));
                inv.setItem(occupied, fake);
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Counterfeit magic ingredient accepted");

                inv.setContents(doubled(recipe.inputs()));
                int empty = 0;
                while (recipe.grid()[empty] != null) empty++;
                inv.setItem(empty, amount(recipe.output(), recipe.output().getMaxStackSize()));
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.OUTPUT_BLOCKED &&
                        Arrays.equals(before, snapshot(inv)), "Blocked magic recipe debited input");
                inv.setItem(empty, null);
                check(local.craftMagic(table) == Outcome.CRAFTED && inv.getItem(empty).equals(recipe.output()),
                        "Stacked magic recipe failed");
                check(local.craftMagic(table) == Outcome.CRAFTED &&
                        inv.getItem(empty).equals(amount(recipe.output(), 2)), "Repeated magic craft did not stack");
            }

            // The water upgrade consumes two actually produced base staves.
            var baseStaff = recipes.get(3);
            var waterStaff = recipes.get(4);
            inv.setContents(doubled(baseStaff.inputs()));
            check(local.craftMagic(table) == Outcome.CRAFTED && local.craftMagic(table) == Outcome.CRAFTED,
                    "Two base Staff crafts failed");
            var craftedStaves = inv.getItem(0).clone();
            check(craftedStaves.equals(amount(items.elementalStaff(), 2)), "Wrong base Staff yield");
            var waterGrid = waterStaff.inputs();
            waterGrid[0] = amount(craftedStaves, 1);
            waterGrid[8] = amount(craftedStaves, 1);
            inv.setContents(waterGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED &&
                    items.waterStaff().equals(inv.getItem(0)), "Actual Staff upgrade failed");
            for (int slot = 1; slot < 9; slot++) check(inv.getItem(slot) == null, "Staff upgrade left input");
            var futureStaff = items.elementalStaff();
            futureStaff.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (var invalid : List.of(ItemStack.of(Material.STICK), futureStaff, items.waterStaff())) {
                inv.setContents(waterGrid);
                inv.setItem(8, invalid);
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Invalid second base Staff accepted");
            }

            // Consume the actual Crystal made above and two newly crafted base Staffs.
            inv.setContents(doubled(baseStaff.inputs()));
            check(local.craftMagic(table) == Outcome.CRAFTED && local.craftMagic(table) == Outcome.CRAFTED,
                    "Fire Staff prerequisites failed");
            craftedStaves = inv.getItem(0).clone();
            var fireRecipe = recipes.get(5);
            var fireGrid = fireRecipe.inputs();
            fireGrid[1] = craftedCrystal;
            fireGrid[4] = amount(craftedStaves, 1);
            fireGrid[7] = amount(craftedStaves, 1);
            inv.setContents(fireGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED && items.fireStaff().equals(inv.getItem(0)),
                    "Actual Lava Crystal and Staff progression failed");
            for (int slot = 1; slot < 9; slot++) check(inv.getItem(slot) == null, "Fire Staff craft left inputs");
            var counterfeitCrystal = ItemStack.of(Material.PLAYER_HEAD);
            counterfeitCrystal.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:lava_crystal"));
            inv.setContents(fireGrid);
            inv.setItem(1, counterfeitCrystal);
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Visual-only Crystal accepted");

            inv.setContents(doubled(baseStaff.inputs()));
            check(local.craftMagic(table) == Outcome.CRAFTED && local.craftMagic(table) == Outcome.CRAFTED,
                    "Wind Staff prerequisites failed");
            craftedStaves = inv.getItem(0).clone();
            var windGrid = recipes.get(6).inputs();
            windGrid[0] = amount(craftedStaves, 1);
            windGrid[8] = amount(craftedStaves, 1);
            inv.setContents(windGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED && items.windStaff().equals(inv.getItem(0)),
                    "Actual Wind Staff progression failed");
            for (int slot = 1; slot < 9; slot++) check(inv.getItem(slot) == null, "Wind Staff left input");
            var fakeLump = ItemStack.of(items.lump(true, 3).getType());
            fakeLump.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:ender_lump_3"));
            inv.setContents(windGrid); inv.setItem(4, fakeLump);
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                    "Visual-only Ender Lump accepted");

            // Exercise the authentic Common -> Angel -> Ender progression.
            inv.setContents(recipes.get(0).inputs());
            check(local.craftMagic(table) == Outcome.CRAFTED && items.commonTalisman().equals(inv.getItem(0)),
                    "Common Talisman prerequisite failed");
            var angelGrid = recipes.get(7).inputs();
            angelGrid[4] = inv.getItem(0).clone();
            inv.setContents(angelGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED && items.angelTalisman().equals(inv.getItem(0)),
                    "Actual Common Talisman upgrade failed");
            var enderGrid = recipes.get(8).inputs();
            enderGrid[4] = inv.getItem(0).clone();
            inv.setContents(enderGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED && items.enderAngelTalisman().equals(inv.getItem(0)),
                    "Actual Angel Talisman upgrade failed");
            for (int slot = 1; slot < 9; slot++) check(inv.getItem(slot) == null, "Ender Talisman left inputs");
            var counterfeitAngel = ItemStack.of(Material.EMERALD);
            counterfeitAngel.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:angel_talisman"));
            var futureAngel = items.angelTalisman();
            futureAngel.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (var invalid : List.of(counterfeitAngel, futureAngel, items.enderAngelTalisman(), items.commonTalisman())) {
                inv.setContents(enderGrid);
                inv.setItem(4, invalid);
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Invalid Angel Talisman accepted as upgrade input");
            }

            // Native Lava Crystals and a crafted Common Talisman feed the Firefighter upgrade.
            // Crystal station progression is already verified above; here the Common and Firefighter
            // outputs are carried between two real Magic Workbench crafts.
            inv.setContents(recipes.get(0).inputs());
            check(local.craftMagic(table) == Outcome.CRAFTED && items.commonTalisman().equals(inv.getItem(0)),
                    "Firefighter Common prerequisite failed");
            var fireTalismanGrid = recipes.get(9).inputs();
            fireTalismanGrid[4] = inv.getItem(0).clone();
            inv.setContents(fireTalismanGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED && items.fireTalisman().equals(inv.getItem(0)),
                    "Actual Firefighter Talisman progression failed");
            var enderFireGrid = recipes.get(10).inputs();
            enderFireGrid[4] = inv.getItem(0).clone();
            inv.setContents(enderFireGrid);
            check(local.craftMagic(table) == Outcome.CRAFTED && items.enderFireTalisman().equals(inv.getItem(0)),
                    "Actual Ender Firefighter upgrade failed");
            for (int slot = 1; slot < 9; slot++) check(inv.getItem(slot) == null, "Ender Firefighter left input");
            var fakeFire = ItemStack.of(Material.EMERALD);
            fakeFire.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:fire_talisman"));
            var futureFire = items.fireTalisman();
            futureFire.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (var invalid : List.of(fakeFire, futureFire, items.commonTalisman(),
                    ItemStack.of(Material.EMERALD), items.enderFireTalisman(), items.enderAngelTalisman())) {
                inv.setContents(enderFireGrid);
                inv.setItem(4, invalid);
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before, snapshot(inv)),
                        "Invalid Firefighter upgrade catalyst accepted: " + invalid);
            }
            // Both Tier II recipes intentionally use the same outer ingredients.
            // A real Angel in the center is a valid DIFFERENT recipe, not a
            // counterfeit Firefighter. Require exactly the correct native result.
            inv.setContents(enderFireGrid);
            inv.setItem(4, items.angelTalisman());
            check(local.craftMagic(table) == Outcome.CRAFTED &&
                    items.enderAngelTalisman().equals(inv.getItem(0)),
                    "Shared upgrade shape selected the wrong native talisman");
            for (int slot = 1; slot < 9; slot++)
                check(inv.getItem(slot) == null, "Angel cross-recipe left inputs");
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                    "Cross-recipe output could be replayed");
            inv.setContents(enderGrid);
            inv.setItem(4, items.fireTalisman());
            check(local.craftMagic(table) == Outcome.CRAFTED &&
                    items.enderFireTalisman().equals(inv.getItem(0)),
                    "Shared upgrade shape failed reverse native identity selection");
            for (int slot = 1; slot < 9; slot++)
                check(inv.getItem(slot) == null, "Firefighter cross-recipe left inputs");

            // Craft Common -> environmental Tier I -> Tier II with real local inventory
            // and assert the bucket remainder stays in its original slot.
            for (int family = 0; family < bucketRecipes.size(); family++) {
                var recipe = bucketRecipes.get(family);
                int bucketSlot = family == 0 ? 3 : 5;
                inv.setContents(recipes.get(0).inputs());
                check(local.craftMagic(table) == Outcome.CRAFTED && items.commonTalisman().equals(inv.getItem(0)),
                        "Environmental Common Talisman prerequisite failed");
                var grid = recipe.inputs();
                grid[4] = inv.getItem(0).clone();
                inv.setContents(grid);
                inv.setItem(1, amount(recipe.output(), recipe.output().getMaxStackSize()));
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.OUTPUT_BLOCKED && Arrays.equals(before,snapshot(inv)),
                        "Blocked environmental recipe consumed a bucket or ingredient");
                for (var invalid : List.of(ItemStack.of(Material.BUCKET),
                        ItemStack.of(family == 0 ? Material.LAVA_BUCKET : Material.WATER_BUCKET))) {
                    inv.setContents(grid); inv.setItem(bucketSlot,invalid);
                    before = snapshot(inv);
                    check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                            "Incorrect filled bucket was accepted");
                }
                var namedBucket = grid[bucketSlot].clone();
                namedBucket.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom bucket")));
                inv.setContents(grid); inv.setItem(bucketSlot,namedBucket);
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                        "Customized bucket was consumed");
                inv.setContents(grid);
                if (family == 0) {
                    var damagedRod = grid[5].clone();
                    damagedRod.setData(DataComponentTypes.DAMAGE,1);
                    inv.setItem(5,damagedRod);
                    before = snapshot(inv);
                    check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                            "Damaged fishing rod was consumed");
                    inv.setContents(grid);
                }
                check(local.craftMagic(table) == Outcome.CRAFTED && recipe.output().equals(inv.getItem(0)) &&
                        ItemStack.of(Material.BUCKET).equals(inv.getItem(bucketSlot)),
                        "Environmental craft lost the output or empty bucket");
                for (int slot=1; slot<9; slot++) if (slot != bucketSlot)
                    check(inv.getItem(slot) == null, "Environmental craft left an input");
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                        "Environmental craft replay spent a remainder");
                var upgrade = recipes.get(11 + family);
                var upgradeGrid = upgrade.inputs();
                upgradeGrid[4] = inv.getItem(0).clone();
                inv.setContents(upgradeGrid);
                check(local.craftMagic(table) == Outcome.CRAFTED && upgrade.output().equals(inv.getItem(0)),
                        "Actual environmental Tier II progression failed");
                for (int slot=1;slot<9;slot++) check(inv.getItem(slot)==null,"Tier II left an input");
            }
            // Exercise the real Common -> Warrior -> Knight -> Ender Knight chain.
            inv.setContents(recipes.get(0).inputs());
            check(local.craftMagic(table)==Outcome.CRAFTED && items.commonTalisman().equals(inv.getItem(0)),
                    "Combat Common Talisman prerequisite failed");
            var warriorGrid=recipes.get(13).inputs();
            warriorGrid[4]=inv.getItem(0).clone();
            inv.setContents(warriorGrid);
            check(local.craftMagic(table)==Outcome.CRAFTED && items.warriorTalisman().equals(inv.getItem(0)),
                    "Authentic Warrior craft failed");
            var knightGrid=recipes.get(15).inputs();
            knightGrid[4]=inv.getItem(0).clone();
            inv.setContents(knightGrid);
            check(local.craftMagic(table)==Outcome.CRAFTED && items.knightTalisman().equals(inv.getItem(0)),
                    "Authentic Knight craft failed");
            var enderKnightGrid=recipes.get(16).inputs();
            enderKnightGrid[4]=inv.getItem(0).clone();
            inv.setContents(enderKnightGrid);
            check(local.craftMagic(table)==Outcome.CRAFTED && items.enderKnightTalisman().equals(inv.getItem(0)),
                    "Authentic Ender Knight craft failed");
            for (int slot=1;slot<9;slot++) check(inv.getItem(slot)==null,"Knight upgrade left inputs");
            // Carry actual earlier outputs through the Traveller progression.
            inv.setContents(recipes.get(0).inputs());
            check(local.craftMagic(table)==Outcome.CRAFTED && items.commonTalisman().equals(inv.getItem(0)),
                    "Traveller Common prerequisite failed");
            var travellerAngelGrid=recipes.get(7).inputs();
            travellerAngelGrid[4]=inv.getItem(0).clone();
            inv.setContents(travellerAngelGrid);
            check(local.craftMagic(table)==Outcome.CRAFTED && items.angelTalisman().equals(inv.getItem(0)),
                    "Traveller Angel prerequisite failed");
            var craftedAngel=inv.getItem(0).clone();
            var winds=recipes.get(6).inputs();
            inv.setContents(doubled(winds));
            check(local.craftMagic(table)==Outcome.CRAFTED && local.craftMagic(table)==Outcome.CRAFTED &&
                    amount(items.windStaff(),2).equals(inv.getItem(2)),
                    "Traveller Wind Staff prerequisites failed");
            var craftedWind=inv.getItem(2).asQuantity(1);
            var travellerGrid=recipes.get(17).inputs();
            travellerGrid[3]=craftedWind.clone();
            travellerGrid[4]=craftedAngel;
            travellerGrid[5]=craftedWind.clone();
            for (var invalid:List.of(ItemStack.of(Material.STICK),items.waterStaff(),items.elementalStaff())) {
                inv.setContents(travellerGrid); inv.setItem(3,invalid);
                before=snapshot(inv);
                check(local.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                        "Wrong staff accepted as Traveller ingredient");
            }
            inv.setContents(travellerGrid);
            check(local.craftMagic(table)==Outcome.CRAFTED && items.travellerTalisman().equals(inv.getItem(0)),
                    "Authentic Traveller craft failed");
            var enderTravellerGrid=recipes.get(18).inputs();
            enderTravellerGrid[4]=inv.getItem(0).clone();
            inv.setContents(enderTravellerGrid);
            check(local.craftMagic(table)==Outcome.CRAFTED && items.enderTravellerTalisman().equals(inv.getItem(0)),
                    "Authentic Ender Traveller craft failed");
            for (int slot=1;slot<9;slot++) check(inv.getItem(slot)==null,"Traveller upgrade left inputs");
            // Seven recipes share their outer Ender Lump pattern. Each genuine center
            // must select its own native output, and no model-only or future center may match.
            var tierOne = List.of(items.angelTalisman(),items.fireTalisman(),items.waterTalisman(),items.lavaTalisman(),
                    items.warriorTalisman(),items.knightTalisman(),items.travellerTalisman());
            var tierTwo = List.of(items.enderAngelTalisman(),items.enderFireTalisman(),items.enderWaterTalisman(),items.enderLavaTalisman(),
                    items.enderWarriorTalisman(),items.enderKnightTalisman(),items.enderTravellerTalisman());
            for (int type=0;type<tierOne.size();type++) {
                inv.setContents(enderFireGrid); inv.setItem(4,tierOne.get(type));
                check(local.craftMagic(table)==Outcome.CRAFTED && tierTwo.get(type).equals(inv.getItem(0)),
                        "Seven-family shared upgrade selected a wrong output");
                for (int slot=1;slot<9;slot++) check(inv.getItem(slot)==null,"Shared upgrade left input");
                var modelOnly = ItemStack.of(Material.EMERALD);
                modelOnly.setData(DataComponentTypes.ITEM_MODEL,tierOne.get(type).getData(DataComponentTypes.ITEM_MODEL));
                var future = tierOne.get(type).clone();
                future.editMeta(meta -> meta.getPersistentDataContainer().set(
                        new NamespacedKey("slimeworks","item_schema_version"),
                        org.bukkit.persistence.PersistentDataType.INTEGER,2));
                for (var invalid : List.of(modelOnly,future,tierTwo.get(type))) {
                    inv.setContents(enderFireGrid); inv.setItem(4,invalid);
                    before=snapshot(inv);
                    check(local.craftMagic(table)==Outcome.PATTERN_MISMATCH && Arrays.equals(before,snapshot(inv)),
                            "Shared environmental recipe accepted invalid catalyst");
                }
            }

            var dietRecipe = recipes.get(2);
            var fakeScale = ItemStack.of(Material.FEATHER);
            fakeScale.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:elytra_scale"));
            var futureScale = items.elytraScale();
            futureScale.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks","item_schema_version"),
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2));
            for (var invalid : List.of(ItemStack.of(Material.FEATHER), fakeScale, futureScale)) {
                inv.setContents(dietRecipe.inputs());
                inv.setItem(0, invalid);
                before = snapshot(inv);
                check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(before, snapshot(inv)), "Unauthenticated scale accepted");
            }
            inv.setContents(dietRecipe.inputs());
            inv.setItem(1, items.fortuneCookie());
            before = snapshot(inv);
            check(local.craftMagic(table) == Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(before, snapshot(inv)), "Native cookie accepted as plain cookie");

            Block chest = input.getRelative(BlockFace.EAST);
            chest.setType(Material.CHEST, false);
            Inventory output = ((Chest) chest.getState()).getInventory();
            try {
                check(chests.markPlacedBlock(chest, items.outputChest()), "Could not mark magic Output Chest");
                var routed = new EnhancedCraftingListener(items, logger, chests);
                for (int family=0; family<bucketRecipes.size(); family++) {
                    var recipe=bucketRecipes.get(family);
                    int bucketSlot=family==0?3:5;
                    inv.setContents(recipe.inputs());
                    for (int slot=0;slot<output.getSize();slot++) output.setItem(slot,ItemStack.of(Material.DIRT,64));
                    before=snapshot(inv);
                    var destBefore=snapshot(output);
                    check(routed.craftMagic(table)==Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before,snapshot(inv)) && Arrays.equals(destBefore,snapshot(output)),
                            "Blocked routed bucket craft changed either inventory");
                    output.clear();
                    check(routed.craftMagic(table)==Outcome.CRAFTED && recipe.output().equals(output.getItem(0)) &&
                            ItemStack.of(Material.BUCKET).equals(inv.getItem(bucketSlot)),
                            "Routed bucket craft lost container or output");
                    for (int slot=0;slot<9;slot++) if (slot!=bucketSlot)
                        check(inv.getItem(slot)==null,"Routed bucket craft left an input");
                    before=snapshot(inv); destBefore=snapshot(output);
                    check(routed.craftMagic(table)==Outcome.PATTERN_MISMATCH &&
                            Arrays.equals(before,snapshot(inv)) && Arrays.equals(destBefore,snapshot(output)),
                            "Routed bucket replay changed inventory");
                }
                for (var recipe : recipes) {
                    inv.setContents(doubled(recipe.inputs()));
                    for (int i = 0; i < output.getSize(); i++) output.setItem(i, ItemStack.of(Material.DIRT, 64));
                    before = snapshot(inv);
                    var destBefore = snapshot(output);
                    check(routed.craftMagic(table) == Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before, snapshot(inv)) && Arrays.equals(destBefore, snapshot(output)),
                            "Full magic destination debited inputs");
                    output.clear();
                    check(routed.craftMagic(table) == Outcome.CRAFTED &&
                            Arrays.equals(recipe.inputs(), snapshot(inv)) &&
                            output.getItem(0).equals(recipe.output()), "First routed magic craft failed");
                    check(routed.craftMagic(table) == Outcome.CRAFTED && inv.isEmpty() &&
                            output.getItem(0).equals(amount(recipe.output(), 2)), "Second routed magic craft failed");
                    check(routed.craftMagic(table) == Outcome.PATTERN_MISMATCH, "External magic output duplicated");
                }
            } finally {
                output.clear();
                chest.setType(Material.AIR, false);
            }
        } finally {
            for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.DOWN)) {
                Block block = table.getRelative(face);
                if (block.getState() instanceof Dispenser dispenser) dispenser.getInventory().clear();
                block.setType(Material.AIR, false);
            }
            table.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_MAGIC_WORKBENCH_PASS (twenty-one selected recipes, exact bucket return, four orientations, Staff and Talisman progression, routing and Diet Cookie components)");
    }

    private static void assertRecipe(TechnicalCraftingRecipes.Recipe recipe, String id,
                                     ItemStack result, ItemStack... inputs) {
        check(recipe.id().equals("craft_" + id) && Arrays.equals(recipe.inputs(), inputs) &&
                recipe.output().equals(result), "Wrong documented grid: " + id);
        check(RebarItem.isRebarItem(recipe.output(), new NamespacedKey("slimeworks", id)) &&
                Key.key("slimeworks:" + id).equals(recipe.output().getData(DataComponentTypes.ITEM_MODEL)),
                "Missing native magical item identity/model");
    }
    private static ItemStack amount(ItemStack item, int n) {
        ItemStack copy = item.clone();
        copy.setAmount(n);
        return copy;
    }
    private static ItemStack[] doubled(ItemStack[] inputs) {
        return Arrays.stream(inputs).map(stack -> stack == null ? null : amount(stack, 2 * stack.getAmount()))
                .toArray(ItemStack[]::new);
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
