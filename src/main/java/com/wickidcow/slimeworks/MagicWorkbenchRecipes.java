package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Ingredient;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes.Recipe;

/** Original shaped component data shared by gameplay and guide. */
public final class MagicWorkbenchRecipes {
    private MagicWorkbenchRecipes() {}

    /** Magical Book Cover belongs at the Enhanced Crafting Table. */
    public static List<Recipe> enhanced(SlimeworksItems items) {
        Ingredient lump = nativeItem("magic_lump_2", items.lump(false, 2));
        return List.of(recipe("magical_book_cover", "Magical Book Cover", items.magicalBookCover(),
                null, lump, null,
                lump, vanilla(Material.BOOK), lump,
                null, lump, null),
                recipe("magic_sugar", "Magic Sugar", items.magicSugar(),
                        vanilla(Material.SUGAR), vanilla(Material.REDSTONE), vanilla(Material.GLOWSTONE_DUST),
                        null, null, null,
                        null, null, null),
                recipe("christmas_cookie", "Christmas Cookie", amount(items.christmasCookie(), 16),
                        vanilla(Material.COOKIE), vanilla(Material.SUGAR), vanilla(Material.LIME_DYE),
                        null, null, null,
                        null, null, null));
    }

    /** Full-grid Enhanced Crafting Table component, appended to the utility catalog. */
    public static Recipe lavaCrystal(SlimeworksItems items) {
        Ingredient lump = nativeItem("magic_lump_1", items.lump(false, 1));
        Ingredient rune = nativeItem("ancient_rune_fire", items.fireRune());
        Ingredient blaze = vanilla(Material.BLAZE_POWDER);
        return recipe("lava_crystal", "Lava Crystal", items.lavaCrystal(),
                lump, blaze, lump,
                blaze, rune, blaze,
                lump, blaze, lump);
    }

    public static List<Recipe> catalog(SlimeworksItems items) {
        Ingredient lump2 = nativeItem("magic_lump_2", items.lump(false, 2));
        Ingredient lump3 = nativeItem("magic_lump_3", items.lump(false, 3));
        Ingredient gold8 = nativeItem("gold_8k", items.gold(8));
        Ingredient filled = nativeItem("filled_flask_of_knowledge", items.filledFlask());
        Ingredient pane = vanilla(Material.GLASS_PANE);
        Ingredient goldDust = nativeItem("gold_dust", items.dust(MetalResource.GOLD));
        Ingredient ender2 = nativeItem("ender_lump_2", items.lump(true, 2));
        Ingredient leather = vanilla(Material.LEATHER);
        Ingredient cover = nativeItem("magical_book_cover", items.magicalBookCover());
        Ingredient staff = nativeItem("staff_elemental", items.elementalStaff());
        Ingredient lily = vanilla(Material.LILY_PAD);
        Ingredient ender3 = nativeItem("ender_lump_3", items.lump(true, 3));
        Ingredient feather = vanilla(Material.FEATHER);
        var recipes = new java.util.ArrayList<>(List.of(
                recipe("common_talisman", "Common Talisman", items.commonTalisman(),
                        lump2, gold8, lump2,
                        null, vanilla(Material.EMERALD), null,
                        lump2, gold8, lump2),
                recipe("necrotic_skull", "Necrotic Skull", items.necroticSkull(),
                        lump3, null, lump3,
                        null, vanilla(Material.WITHER_SKELETON_SKULL), null,
                        lump3, null, lump3),
                recipe("flask_of_knowledge", "Flask of Knowledge", amount(items.flaskOfKnowledge(), 8),
                        null, null, null,
                        lump2, pane, lump2,
                        null, lump2, null),
                recipe("magical_glass", "Magical Glass", items.magicalGlass(),
                        lump2, goldDust, lump2,
                        filled, pane, filled,
                        lump2, filled, lump2),
                recipe("ancient_pedestal", "Ancient Pedestal", amount(items.ancientPedestal(), 4),
                        vanilla(Material.OBSIDIAN), gold8, vanilla(Material.OBSIDIAN),
                        null, vanilla(Material.STONE), null,
                        vanilla(Material.OBSIDIAN), gold8, vanilla(Material.OBSIDIAN)),
                recipe("ancient_altar", "Ancient Altar", items.ancientAltar(),
                        null, vanilla(Material.ENCHANTING_TABLE), null,
                        lump3, gold8, lump3,
                        vanilla(Material.OBSIDIAN), gold8, vanilla(Material.OBSIDIAN)),
                recipe("ender_backpack", "Ender Backpack", items.enderBackpack(),
                        ender2, leather, ender2,
                        leather, vanilla(Material.CHEST), leather,
                        ender2, leather, ender2),
                recipe("diet_cookie", "Diet Cookie", items.dietCookie(),
                        nativeItem("elytra_scale", items.elytraScale()), vanilla(Material.COOKIE), null,
                        null, null, null,
                        null, null, null),
                recipe("staff_elemental", "Elemental Staff", items.elementalStaff(),
                        null, cover, lump3,
                        null, vanilla(Material.STICK), cover,
                        lump3, null, null),
                recipe("staff_elemental_water", "Elemental Staff - Water", items.waterStaff(),
                        staff, lily, null,
                        null, lump2, null,
                        null, lily, staff),
                recipe("staff_elemental_fire", "Elemental Staff - Fire", items.fireStaff(),
                        null, nativeItem("lava_crystal", items.lavaCrystal()), null,
                        null, staff, null,
                        null, staff, null),
                recipe("staff_elemental_wind", "Elemental Staff - Wind", items.windStaff(),
                        staff, vanilla(Material.FEATHER), null,
                        null, nativeItem("ender_lump_3", items.lump(true, 3)), null,
                        null, vanilla(Material.FEATHER), staff),
                recipe("angel_talisman", "Talisman of the Angel", items.angelTalisman(),
                        lump3, feather, lump3,
                        null, nativeItem("common_talisman", items.commonTalisman()), null,
                        lump3, feather, lump3),
                recipe("ender_angel_talisman", "Ender Talisman of the Angel", items.enderAngelTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("angel_talisman", items.angelTalisman()), null,
                        ender3, null, ender3),
                recipe("fire_talisman", "Talisman of the Firefighter", items.fireTalisman(),
                        lump3, nativeItem("lava_crystal", items.lavaCrystal()), lump3,
                        null, nativeItem("common_talisman", items.commonTalisman()), null,
                        lump3, nativeItem("lava_crystal", items.lavaCrystal()), lump3),
                recipe("ender_fire_talisman", "Ender Talisman of the Firefighter", items.enderFireTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("fire_talisman", items.fireTalisman()), null,
                        ender3, null, ender3),
                recipe("water_talisman", "Talisman of the Water Breather", items.waterTalisman(),
                        lump3, null, lump3,
                        vanilla(Material.WATER_BUCKET), nativeItem("common_talisman", items.commonTalisman()), vanilla(Material.FISHING_ROD),
                        lump3, null, lump3),
                recipe("ender_water_talisman", "Ender Talisman of the Water Breather", items.enderWaterTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("water_talisman", items.waterTalisman()), null,
                        ender3, null, ender3),
                recipe("lava_talisman", "Talisman of the Lava Walker", items.lavaTalisman(),
                        lump3, null, lump3,
                        nativeItem("lava_crystal", items.lavaCrystal()), nativeItem("common_talisman", items.commonTalisman()), vanilla(Material.LAVA_BUCKET),
                        lump3, null, lump3),
                recipe("ender_lava_talisman", "Ender Talisman of the Lava Walker", items.enderLavaTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("lava_talisman", items.lavaTalisman()), null,
                        ender3, null, ender3),
                recipe("warrior_talisman", "Talisman of the Warrior", items.warriorTalisman(),
                        lump3, nativeItem("reinforced_alloy_ingot", items.reinforcedAlloy()), lump3,
                        null, nativeItem("common_talisman", items.commonTalisman()), null,
                        lump3, nativeItem("reinforced_alloy_ingot", items.reinforcedAlloy()), lump3),
                recipe("ender_warrior_talisman", "Ender Talisman of the Warrior", items.enderWarriorTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("warrior_talisman", items.warriorTalisman()), null,
                        ender3, null, ender3),
                recipe("knight_talisman", "Talisman of the Knight", items.knightTalisman(),
                        lump3, nativeItem("gilded_iron", items.gildedIron()), lump3,
                        null, nativeItem("warrior_talisman", items.warriorTalisman()), null,
                        lump3, nativeItem("gilded_iron", items.gildedIron()), lump3),
                recipe("ender_knight_talisman", "Ender Talisman of the Knight", items.enderKnightTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("knight_talisman", items.knightTalisman()), null,
                        ender3, null, ender3),
                recipe("traveller_talisman", "Talisman of the Traveller", items.travellerTalisman(),
                        lump3, null, lump3,
                        nativeItem("staff_elemental_wind", items.windStaff()), nativeItem("angel_talisman", items.angelTalisman()),
                        nativeItem("staff_elemental_wind", items.windStaff()),
                        lump3, null, lump3),
                recipe("ender_traveller_talisman", "Ender Talisman of the Traveller", items.enderTravellerTalisman(),
                        ender3, null, ender3,
                        null, nativeItem("traveller_talisman", items.travellerTalisman()), null,
                        ender3, null, ender3)));
        if (items.anvilTalismansEnabled()) {
            recipes.add(recipe("anvil_talisman", "Talisman of the Anvil", items.anvilTalismanTemplate(),
                    lump3, vanilla(Material.ANVIL), lump3,
                    null, nativeItem("common_talisman", items.commonTalisman()), null,
                    lump3, vanilla(Material.ANVIL), lump3));
            recipes.add(recipe("ender_anvil_talisman", "Ender Talisman of the Anvil", items.enderAnvilTalismanTemplate(),
                    ender3, null, ender3,
                    null, nativeItem("anvil_talisman", items.anvilTalismanTemplate()), null,
                    ender3, null, ender3));
        }
        if (items.magicianWiseTalismansEnabled()) {
            Ingredient magician = nativeItem("magician_talisman", items.magicianTalismanTemplate());
            Ingredient glass = nativeItem("magical_glass", items.magicalGlass());
            Ingredient flask = nativeItem("flask_of_knowledge", items.flaskOfKnowledge());
            Ingredient table = vanilla(Material.ENCHANTING_TABLE);
            recipes.add(recipe("magician_talisman", "Talisman of the Magician", items.magicianTalismanTemplate(),
                    ender3, table, ender3,
                    null, nativeItem("common_talisman", items.commonTalisman()), null,
                    ender3, table, ender3));
            recipes.add(recipe("ender_magician_talisman", "Ender Talisman of the Magician", items.enderMagicianTalismanTemplate(),
                    ender3, null, ender3,
                    null, magician, null,
                    ender3, null, ender3));
            recipes.add(recipe("wise_talisman", "Talisman of the Wise", items.wiseTalismanTemplate(),
                    lump3, glass, lump3,
                    flask, magician, flask,
                    lump3, glass, lump3));
            recipes.add(recipe("ender_wise_talisman", "Ender Talisman of the Wise", items.enderWiseTalismanTemplate(),
                    ender3, null, ender3,
                    null, nativeItem("wise_talisman", items.wiseTalismanTemplate()), null,
                    ender3, null, ender3));
        }
        if (items.minerTalismansEnabled()) {
            recipes.add(recipe("miner_talisman", "Talisman of the Miner", items.minerTalismanTemplate(),
                    lump3, nativeItem("synthetic_sapphire", items.syntheticSapphire()), lump3,
                    null, nativeItem("common_talisman", items.commonTalisman()), null,
                    lump3, nativeItem("sifted_ore", items.siftedOre()), lump3));
            recipes.add(recipe("ender_miner_talisman", "Ender Talisman of the Miner", items.enderMinerTalismanTemplate(),
                    ender3, null, ender3,
                    null, nativeItem("miner_talisman", items.minerTalismanTemplate()), null,
                    ender3, null, ender3));
        }
        if (items.remainingTalismansEnabled()) {
            var common=nativeItem("common_talisman",items.commonTalisman());
            var pearl=vanilla(Material.ENDER_PEARL);
            var wind=nativeItem("staff_elemental_wind",items.windStaff());
            var eye=nativeItem("magic_eye_of_ender",items.magicEyeTemplate());
            recipes.add(recipe("magic_eye_of_ender","Magic Eye of Ender",items.magicEyeTemplate(),
                    ender2,pearl,ender2,pearl,vanilla(Material.ENDER_EYE),pearl,ender2,pearl,ender2));
            for (var family:RemainingTalismans.Family.values()) {
                String id=family.spec().ordinary().getKey();
                Ingredient[] grid=switch(family) {
                    case HUNTER -> new Ingredient[]{lump3,null,lump3,
                            nativeItem("monster_jerky",items.monsterJerky()),common,
                            nativeItem("synthetic_sapphire",items.syntheticSapphire()),lump3,null,lump3};
                    case FARMER -> new Ingredient[]{lump3,vanilla(Material.DIAMOND_HOE),lump3,
                            null,common,null,lump3,vanilla(Material.DIAMOND_HOE),lump3};
                    case CAVEMAN -> new Ingredient[]{lump3,null,lump3,
                            nativeItem("ancient_rune_earth",items.earthRune()),
                            nativeItem("miner_talisman",items.minerTalismanTemplate()),
                            vanilla(Material.GOLDEN_PICKAXE),lump3,null,lump3};
                    case WHIRLWIND -> new Ingredient[]{lump3,null,lump3,wind,
                            nativeItem("traveller_talisman",items.travellerTalisman()),wind,lump3,null,lump3};
                    case WIZARD -> new Ingredient[]{ender3,null,ender3,eye,
                            nativeItem("magician_talisman",items.magicianTalismanTemplate()),eye,ender3,null,ender3};
                };
                var ordinary=items.remainingTalismanTemplate(family,false);
                recipes.add(recipe(id,"Talisman of the "+family.title(),ordinary,grid));
                recipes.add(recipe(family.spec().ender().getKey(),"Ender Talisman of the "+family.title(),
                        items.remainingTalismanTemplate(family,true),ender3,null,ender3,
                        null,nativeItem(id,ordinary),null,ender3,null,ender3));
            }
        }
        return List.copyOf(recipes);
    }

    private static ItemStack amount(ItemStack stack, int count) {
        ItemStack copy = stack.clone();
        copy.setAmount(count);
        return copy;
    }

    private static Recipe recipe(String id, String title, ItemStack output, Ingredient... grid) {
        return new Recipe("craft_" + id, title, grid, output);
    }
    private static Ingredient vanilla(Material material) {
        return new Ingredient(material.getKey().toString(), ItemStack.of(material));
    }
    private static Ingredient nativeItem(String id, ItemStack item) {
        return new Ingredient("slimeworks:" + id, item);
    }
}
