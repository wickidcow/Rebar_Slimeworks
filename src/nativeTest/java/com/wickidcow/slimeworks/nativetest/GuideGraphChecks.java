package com.wickidcow.slimeworks.nativetest;

import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.NamespacedKey;
import xyz.xenondevs.invui.item.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Test-only Rebar guide topology assertions, no Minecraft client rendering.
 * Uses the actual registered Rebar guide and item registry on a Paper server.
 */
final class GuideGraphChecks {
    private GuideGraphChecks() {}

    private static final List<String> CORE_ORDER = List.of(
            "weapons", "useful_items", "basic_machines", "tools", "resources",
            "extra_gear", "extra_tools", "armor", "food", "magic_items",
            "magical_armor", "technical_components", "magical_gadgets",
            "miscellaneous_items", "talismans_tier_i", "talismans_tier_ii",
            "energy_and_electricity", "cargo_management", "gps_based_machines",
            "programmable_androids"
    );

    static void run() {
        var root = RebarGuide.getRootPage();
        List<PageButton> slimeworks = root.getButtons().stream()
                .filter(item -> item instanceof PageButton)
                .map(item -> (PageButton) item)
                .filter(button -> button.getPage().getKey().getNamespace().equals("slimeworks"))
                .toList();
        check(slimeworks.size() == 1,
                "Rebar root must contain exactly one Slimeworks category entry");
        GuidePage selection = slimeworks.getFirst().getPage();
        check(selection.getKey().equals(key("core_addons")),
                "Slimeworks root must open Core / Addons");
        check(selection.getTitle().equals(net.kyori.adventure.text.Component.text(
                "Core / Addons", net.kyori.adventure.text.format.NamedTextColor.DARK_GREEN)),
                "Selection page title must be Core / Addons");
        var choices = buttons(selection);
        check(choices.size() == 1 && choices.getFirst() instanceof PageButton,
                "Only implemented Core may be offered; no empty addon placeholder");
        GuidePage core = ((PageButton) choices.getFirst()).getPage();
        check(core.getKey().equals(key("core")), "Core selection must open Slimeworks Core");
        check(core.getTitle().equals(net.kyori.adventure.text.Component.text(
                "Slimeworks Core", net.kyori.adventure.text.format.NamedTextColor.DARK_GREEN)),
                "Core page title must be Slimeworks Core");
        var categories = buttons(core);
        check(categories.size() == CORE_ORDER.size(), "All twenty core categories must exist");
        var weapons = buttons(((PageButton) categories.getFirst()).getPage());
        check(weapons.size() == 6
                && weapons.get(0) instanceof PageButton grandma
                && grandma.getPage().getKey().equals(key("craft_grandmas_walking_stick"))
                && weapons.get(1) instanceof PageButton grandpa
                && grandpa.getPage().getKey().equals(key("craft_grandpas_walking_stick"))
                && weapons.get(2) instanceof PageButton vampire
                && vampire.getPage().getKey().equals(key("craft_blade_of_vampires")),
                "Weapons must contain walking sticks, Blade and three native Soulbound weapons");
        var actualKeys = new ArrayList<String>();
        for (Item icon : categories) {
            check(icon instanceof PageButton, "Every category icon must lead to a guide page");
            GuidePage target = ((PageButton) icon).getPage();
            check(target.getKey().getNamespace().equals("slimeworks"),
                    "Category must use native Slimeworks namespace");
            actualKeys.add(target.getKey().getKey());
        }
        var expected = CORE_ORDER.stream().map(id -> "category_" + id).toList();
        check(actualKeys.equals(expected), "Category order differs from the owner's exact requested order");

        Set<NamespacedKey> workingItems = RebarRegistry.ITEMS.getKeys().stream()
                .filter(id -> "slimeworks".equals(id.getNamespace()))
                .collect(Collectors.toUnmodifiableSet());
        var expectedItemIds = new java.util.HashSet<>(Set.of(
                key("gold_pan"), key("nether_gold_pan"), key("sifted_ore"), key("output_chest"), key("salt"), key("solder_ingot"), key("bronze_ingot"), key("brass_ingot"), key("duralumin_ingot"), key("billon_ingot"), key("aluminum_brass_ingot"), key("aluminum_bronze_ingot"), key("corinthian_bronze_ingot"), key("carbon"), key("compressed_carbon"), key("steel_ingot"), key("damascus_steel_ingot"), key("steel_plate"), key("carbon_chunk"), key("synthetic_diamond"), key("raw_carbonado"), key("carbonado"), key("hardened_metal_ingot"), key("reinforced_alloy_ingot"), key("reinforced_plate"), key("crushed_ore"), key("pulverized_ore"), key("pure_ore_cluster"), key("tiny_uranium"), key("sulfate"), key("stone_chunk"), key("wheat_flour"), key("silicon"), key("ferrosilicon"), key("nickel_ingot"), key("cobalt_ingot"), key("gilded_iron"), key("redstone_alloy"), key("synthetic_sapphire"), key("synthetic_emerald"), key("basic_circuit_board"), key("advanced_circuit_board"), key("magnet"), key("power_crystal"), key("solar_panel"), key("magic_lump_1"), key("magic_lump_2"), key("magic_lump_3"), key("ender_lump_1"), key("ender_lump_2"), key("ender_lump_3"), key("battery"), key("copper_wire"), key("electro_magnet"), key("electric_motor"), key("heating_coil"), key("cooling_unit"), key("chain"), key("magical_book_cover"), key("common_talisman"), key("necrotic_skull"), key("flask_of_knowledge"), key("filled_flask_of_knowledge"), key("magical_glass"), key("ancient_pedestal"), key("ancient_altar"), key("blank_rune"), key("ancient_rune_air"), key("ancient_rune_earth"), key("ancient_rune_fire"), key("ancient_rune_water"), key("ancient_rune_ender"), key("ancient_rune_lightning"), key("ancient_rune_rainbow"), key("essence_of_afterlife"), key("ancient_rune_soulbound"), key("ancient_rune_enchantment"), key("synthetic_shulker_shell"), key("ender_backpack"), key("portable_crafter"), key("cloth"), key("reinforced_cloth"), key("duct_tape"), key("rag"), key("bandage"), key("splint"), key("can"), key("heavy_cream"), key("cheese"), key("butter"), key("vitamins"), key("medicine"), key("magic_sugar"), key("christmas_cookie"), key("infernal_bonemeal"), key("rainbow_wool"), key("rainbow_glass"), key("rainbow_glass_pane"), key("rainbow_clay"), key("rainbow_concrete"), key("rainbow_glazed_terracotta"), key("rainbow_wool_xmas"), key("rainbow_glass_xmas"), key("rainbow_glass_pane_xmas"), key("rainbow_clay_xmas"), key("rainbow_concrete_xmas"), key("rainbow_glazed_terracotta_xmas"), key("rainbow_wool_valentine"), key("rainbow_glass_valentine"), key("rainbow_glass_pane_valentine"), key("rainbow_clay_valentine"), key("rainbow_concrete_valentine"), key("rainbow_glazed_terracotta_valentine"), key("rainbow_wool_halloween"), key("rainbow_glass_halloween"), key("rainbow_glass_pane_halloween"), key("rainbow_clay_halloween"), key("rainbow_concrete_halloween"), key("rainbow_glazed_terracotta_halloween")));
        for (com.wickidcow.slimeworks.MetalResource metal : com.wickidcow.slimeworks.MetalResource.values()) {
            expectedItemIds.add(key(metal.dustId()));
            if (metal.usesNativeIngot()) expectedItemIds.add(key(metal.ingotId()));
        }
        for (int carat = 6; carat <= 24; carat += 2) expectedItemIds.add(key("gold_" + carat + "k"));
        for (var family : com.wickidcow.slimeworks.ArmorForgeRecipes.Family.values())
            for (var piece : com.wickidcow.slimeworks.ArmorForgeRecipes.Piece.values())
                expectedItemIds.add(key(family.itemId(piece)));
        for (var kind : com.wickidcow.slimeworks.JerkyRecipes.Kind.values()) expectedItemIds.add(key(kind.id()));
        expectedItemIds.add(key("kelp_cookie"));
        expectedItemIds.add(key("monster_jerky"));
        expectedItemIds.add(key("fortune_cookie"));
        expectedItemIds.add(key("diet_cookie"));
        for (var juice : com.wickidcow.slimeworks.JuiceRecipes.values()) expectedItemIds.add(key(juice.id()));
        expectedItemIds.add(key("elytra_scale"));
        expectedItemIds.add(key("elytra"));
        expectedItemIds.add(key("infused_elytra"));
        expectedItemIds.add(key("soulbound_elytra"));
        expectedItemIds.add(key("staff_elemental"));
        expectedItemIds.add(key("staff_elemental_water"));
        expectedItemIds.add(key("lava_crystal"));
        expectedItemIds.add(key("staff_elemental_fire"));
        expectedItemIds.add(key("staff_elemental_wind"));
        expectedItemIds.add(key("grandmas_walking_stick"));
        expectedItemIds.add(key("grandpas_walking_stick"));
        expectedItemIds.add(key("blade_of_vampires"));
        for (var kind : com.wickidcow.slimeworks.SoulboundEquipmentRecipes.Kind.values())
            expectedItemIds.add(key(kind.id()));
        expectedItemIds.add(key("cobalt_pickaxe"));
        expectedItemIds.add(key("angel_talisman"));
        expectedItemIds.add(key("ender_angel_talisman"));
        expectedItemIds.add(key("fire_talisman"));
        expectedItemIds.add(key("ender_fire_talisman"));
        expectedItemIds.add(key("water_talisman"));
        expectedItemIds.add(key("ender_water_talisman"));
        expectedItemIds.add(key("lava_talisman"));
        expectedItemIds.add(key("ender_lava_talisman"));
        expectedItemIds.add(key("warrior_talisman"));
        expectedItemIds.add(key("ender_warrior_talisman"));
        expectedItemIds.add(key("knight_talisman"));
        expectedItemIds.add(key("ender_knight_talisman"));
        expectedItemIds.add(key("traveller_talisman"));
        expectedItemIds.add(key("ender_traveller_talisman"));
        expectedItemIds.add(key("strange_nether_goo"));
        // Passive power hardware counts as registered native inventory items,
        // not as playable energy nodes; the placement guard denies real blocks.
        for (String hardwareId : List.of(
                "energy_regulator", "energy_connector",
                "small_capacitor", "medium_capacitor", "big_capacitor",
                "large_capacitor", "carbonado_edged_capacitor", "energized_capacitor"))
            expectedItemIds.add(key(hardwareId));
        check(workingItems.equals(expectedItemIds),
                "Only registered and modeled metals / core functional items may exist");

        GuidePage machine = ((PageButton) buttons(((PageButton) categories.get(2)).getPage())
                .getFirst()).getPage();
        GuidePage recipe = ((PageButton) buttons(((PageButton) categories.get(3)).getPage())
                .getFirst()).getPage();
        check(machine.getKey().equals(key("enhanced_crafting_table")),
                "Basic Machines must link to Enhanced Crafting Table");
        check(recipe.getKey().equals(key("gold_pan_recipe")),
                "Tools must link to the Gold Pan recipe");
        GuidePage cobaltPickaxe = ((PageButton) buttons(((PageButton) categories.get(3)).getPage()).get(2)).getPage();
        check(cobaltPickaxe.getKey().equals(key("craft_cobalt_pickaxe")) &&
                cobaltPickaxe.getGui(null).getItem(7,5) instanceof PageButton cobaltStation &&
                cobaltStation.getPage() == machine, "Native Cobalt Pickaxe guide/station link missing");
        GuidePage netherPan = ((PageButton) buttons(((PageButton) categories.get(3)).getPage()).get(1)).getPage();
        check(netherPan.getKey().equals(key("nether_gold_pan_recipe")) &&
                machine.getGui(null).getItem(3, 5) instanceof PageButton netherLink && netherLink.getPage() == netherPan &&
                netherPan.getGui(null).getItem(7, 5) instanceof PageButton stationLink && stationLink.getPage() == machine,
                "Nether Gold Pan must link to Tools and Enhanced Crafting Table");
        GuidePage outputChestInfo = ((PageButton) buttons(((PageButton) categories.get(2)).getPage())
                .get(1)).getPage();
        check(outputChestInfo.getKey().equals(key("output_chest_info")),
                "Basic Machines must link to Output Chest information");

        GuidePage washerInfo = ((PageButton) buttons(((PageButton) categories.get(2)).getPage())
                .get(2)).getPage();
        GuidePage smelteryInfo = ((PageButton) buttons(((PageButton) categories.get(2)).getPage())
                .get(3)).getPage();
        check(washerInfo.getKey().equals(key("ore_washer")),
                "Basic Machines must open Ore Washer multiblock guide");
        check(smelteryInfo.getKey().equals(key("smeltery")),
                "Basic Machines must open Smeltery multiblock guide");
        check(washerInfo.getGui(null) != null && smelteryInfo.getGui(null) != null,
                "Native Ore Washer / Smeltery GUI structure failed");
        GuidePage resources = ((PageButton) categories.get(4)).getPage();
        check(buttons(resources).size() == 7,
                "Resources must have Sifted Ore, Dusts, Ingots, Alloys and Compressor Recipes");
        GuidePage compressor = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(4)).getPage();
        GuidePage carbon = ((PageButton) buttons(resources).get(4)).getPage();
        check(compressor.getKey().equals(key("compressor")) && carbon.getKey().equals(key("resources_carbon")),
                "Compressor and resource catalog must be reachable");
        check(compressor.getGui(null).getItem(4, 4) instanceof PageButton compressorLink &&
                        compressorLink.getPage() == carbon,
                "Compressor must link to the shared resource catalog");
        var compressionKeys = List.of("compress_coal_blocks", "compress_charcoal", "compress_coal", "compress_carbon", "compress_steel", "compress_reinforced_alloy", "compress_stone_chunk", "compress_flint");
        check(buttons(carbon).size() == compressionKeys.size(), "All eight compression recipes must be available");
        for (int i = 0; i < compressionKeys.size(); i++) {
            GuidePage compression = ((PageButton) buttons(carbon).get(i)).getPage();
            check(compression.getKey().equals(key(compressionKeys.get(i))), "Compression recipe missing or out of order");
            check(compression.getGui(null).getItem(7, 5) instanceof PageButton station && station.getPage() == compressor,
                    "Compression recipe must link to its station");
        }
        GuidePage pressure = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(5)).getPage();
        GuidePage crystals = ((PageButton) buttons(resources).get(5)).getPage();
        check(pressure.getKey().equals(key("pressure_chamber")) &&
                crystals.getKey().equals(key("resources_crystals")), "Pressure and crystal catalogs missing");
        var crystalKeys = List.of("craft_carbon_chunk", "press_diamond", "smelt_raw_carbonado", "press_carbonado", "smelt_synthetic_sapphire", "smelt_synthetic_emerald");
        var stations = List.of(machine, pressure, smelteryInfo, pressure, smelteryInfo, smelteryInfo);
        check(buttons(crystals).size() == crystalKeys.size(), "All six crystal recipes must be reachable");
        for (int i = 0; i < crystalKeys.size(); i++) {
            GuidePage page = ((PageButton) buttons(crystals).get(i)).getPage();
            check(page.getKey().equals(key(crystalKeys.get(i))), "Crystal recipe missing or misordered");
            check(page.getGui(null).getItem(7, 5) instanceof PageButton link && link.getPage() == stations.get(i),
                    "Crystal recipe does not link to its actual station");
        }
        check(machine.getGui(null).getItem(5, 4) instanceof PageButton chunkLink &&
                chunkLink.getPage() == ((PageButton) buttons(crystals).get(0)).getPage(),
                "Workbench must link to Carbon Chunk");
        check(smelteryInfo.getGui(null).getItem(7, 4) instanceof PageButton rawLink &&
                rawLink.getPage() == ((PageButton) buttons(crystals).get(2)).getPage(),
                "Smeltery must link to Raw Carbonado");
        check(pressure.getGui(null).getItem(4, 4) instanceof PageButton pressLink &&
                buttons(pressLink.getPage()).size() == 2, "Both Pressure recipes must be reachable");
        GuidePage crusher = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(6)).getPage();
        check(crusher.getKey().equals(key("ore_crusher")), "Ore Crusher missing");
        check(crusher.getGui(null).getItem(4, 4) instanceof PageButton, "Ore Crusher recipe catalog missing");
        GuidePage crusherCatalog = ((PageButton) crusher.getGui(null).getItem(4, 4)).getPage();
        check(crusherCatalog.getKey().equals(key("crusher_recipes")) && buttons(crusherCatalog).size() == 5,
                "Expected five Ore Crusher recipe groups");
        int crusherCount = 0;
        for (Item group : buttons(crusherCatalog)) {
            for (Item button : buttons(((PageButton) group).getPage())) {
                GuidePage recipePage = ((PageButton) button).getPage();
                check(recipePage.getGui(null).getItem(7, 5) instanceof PageButton link && link.getPage() == crusher,
                        "Ore Crusher recipe lacks station link: " + recipePage.getKey());
                crusherCount++;
            }
        }
        check(crusherCount == 76, "Expected all 76 implemented crusher recipes");
        GuidePage oreProcessing = ((PageButton) buttons(resources).get(6)).getPage();
        check(oreProcessing.getKey().equals(key("resources_ore_processing")) && buttons(oreProcessing).size() == 7,
                "Ore processing resource catalog missing");
        GuidePage pure = ((PageButton) buttons(oreProcessing).get(2)).getPage();
        check(pure.getKey().equals(key("wash_pulverized_ore")) &&
                pure.getGui(null).getItem(7, 5) instanceof PageButton washerLink && washerLink.getPage() == washerInfo,
                "Pure Ore Cluster recipe must link to the Ore Washer");
        check(washerInfo.getGui(null).getItem(5, 4) instanceof PageButton pureLink &&
                pureLink.getPage() == pure, "Ore Washer must link to the Pure Ore Cluster recipe");
        GuidePage alloys = ((PageButton) buttons(resources).get(3)).getPage();
        check(alloys.getKey().equals(key("resources_alloys")) && buttons(alloys).size() == 17,
                "All seventeen core alloys should appear in Alloys");
        GuidePage solder = ((PageButton) buttons(alloys).getFirst()).getPage();
        check(solder.getKey().equals(key("smelt_solder")) && solder.getGui(null) != null,
                "Solder recipe page must build");
        GuidePage bronze = ((PageButton) buttons(alloys).get(1)).getPage();
        check(bronze.getKey().equals(key("smelt_bronze")) && bronze.getGui(null) != null,
                "Bronze recipe page must build");
        GuidePage brass = ((PageButton) buttons(alloys).get(2)).getPage();
        check(brass.getKey().equals(key("smelt_brass")) && brass.getGui(null) != null,
                "Brass recipe page must build");
        GuidePage duralumin = ((PageButton) buttons(alloys).get(3)).getPage();
        check(duralumin.getKey().equals(key("smelt_duralumin")) && duralumin.getGui(null) != null,
                "Duralumin recipe page must build");
        GuidePage billon = ((PageButton) buttons(alloys).get(4)).getPage();
        check(billon.getKey().equals(key("smelt_billon")) && billon.getGui(null) != null,
                "Billon recipe page must build");
        GuidePage aluminumBrass = ((PageButton) buttons(alloys).get(5)).getPage();
        check(aluminumBrass.getKey().equals(key("smelt_aluminum_brass")) && aluminumBrass.getGui(null) != null,
                "Aluminum Brass recipe page must build");
        GuidePage aluminumBronze = ((PageButton) buttons(alloys).get(6)).getPage();
        check(aluminumBronze.getKey().equals(key("smelt_aluminum_bronze")) && aluminumBronze.getGui(null) != null,
                "Aluminum Bronze recipe page must build");
        GuidePage corinthian = ((PageButton) buttons(alloys).get(7)).getPage();
        check(corinthian.getKey().equals(key("smelt_corinthian_bronze")) && corinthian.getGui(null) != null,
                "Corinthian Bronze recipe page must build");
        GuidePage damascus = ((PageButton) buttons(alloys).get(8)).getPage();
        check(damascus.getKey().equals(key("smelt_damascus_steel")) && damascus.getGui(null) != null,
                "Damascus Steel recipe page must build before the overlapping Steel recipe");
        GuidePage steel = ((PageButton) buttons(alloys).get(9)).getPage();
        check(steel.getKey().equals(key("smelt_steel")) && steel.getGui(null) != null,
                "Steel recipe page must build");
        check(((PageButton) buttons(alloys).get(10)).getPage().getKey().equals(key("smelt_hardened_metal")),
                "Hardened Metal missing");
        check(((PageButton) buttons(alloys).get(11)).getPage().getKey().equals(key("smelt_reinforced_alloy")),
                "Reinforced Alloy missing");
        var additionalAlloys = List.of("smelt_ferrosilicon", "smelt_cobalt", "smelt_nickel", "smelt_gilded_iron", "smelt_redstone_alloy");
        for (int i = 0; i < additionalAlloys.size(); i++) {
            GuidePage entry = ((PageButton) buttons(alloys).get(12 + i)).getPage();
            check(entry.getKey().equals(key(additionalAlloys.get(i))), "Missing core alloy " + additionalAlloys.get(i));
        }
        check(smelteryInfo.getGui(null).getItem(1, 4) instanceof PageButton,
                "Smeltery materials catalog missing");
        GuidePage specialSmelting = ((PageButton) smelteryInfo.getGui(null).getItem(1, 4)).getPage();
        check(specialSmelting.getKey().equals(key("smeltery_materials")) && buttons(specialSmelting).size() == 4,
                "Expected Silicon, two synthetic gems and Magnet in the Smeltery materials catalog");
        check(((PageButton) buttons(specialSmelting).get(0)).getPage() ==
                ((PageButton) buttons(oreProcessing).get(6)).getPage(), "Silicon recipe link mismatch");
        for (int i = 1; i <= 2; i++)
            check(((PageButton) buttons(specialSmelting).get(i)).getPage() ==
                    ((PageButton) buttons(crystals).get(3 + i)).getPage(), "Shared gem recipe link mismatch");
        GuidePage energy = ((PageButton) categories.get(16)).getPage();
        var hardwareKeys = List.of("energy_regulator", "energy_connector",
                "small_capacitor", "medium_capacitor", "big_capacitor",
                "large_capacitor", "carbonado_edged_capacitor", "energized_capacitor");
        check(buttons(energy).size() == hardwareKeys.size(),
                "Energy and Electricity must contain eight native hardware recipes");
        for (int i = 0; i < hardwareKeys.size(); i++) {
            var page = ((PageButton) buttons(energy).get(i)).getPage();
            check(page.getKey().equals(key("craft_" + hardwareKeys.get(i))) &&
                    page.getGui(null).getItem(7, 5) instanceof PageButton link &&
                    link.getPage() == machine, "Energy hardware recipe/station missing");
        }
        GuidePage technical = ((PageButton) categories.get(11)).getPage();
        var technicalKeys = List.of("obtain_basic_circuit_board", "craft_advanced_circuit_board",
                "smelt_magnet", "craft_power_crystal", "craft_solar_panel",
                "craft_battery", "craft_copper_wire", "craft_electro_magnet", "craft_electric_motor", "craft_heating_coil", "craft_cooling_unit", "craft_reinforced_cloth");
        check(buttons(technical).size() == technicalKeys.size(), "All twelve implemented technical components must be reachable");
        for (int i = 0; i < technicalKeys.size(); i++) {
            GuidePage entry = ((PageButton) buttons(technical).get(i)).getPage();
            check(entry.getKey().equals(key(technicalKeys.get(i))) && entry.getGui(null) != null,
                    "Missing or invalid technical guide page: " + technicalKeys.get(i));
        }
        check(((PageButton) buttons(specialSmelting).get(3)).getPage() ==
                ((PageButton) buttons(technical).get(2)).getPage(), "Shared Magnet recipe link mismatch");
        check(machine.getGui(null).getItem(1, 4) instanceof PageButton, "Technical crafting catalog missing");
        GuidePage technicalCrafting = ((PageButton) machine.getGui(null).getItem(1, 4)).getPage();
        check(technicalCrafting.getKey().equals(key("technical_crafting")) &&
                buttons(technicalCrafting).size() == 9, "Expected nine technical shaped recipes");
        for (int i = 0; i < 9; i++) {
            GuidePage entry = ((PageButton) buttons(technicalCrafting).get(i)).getPage();
            check(entry == ((PageButton) buttons(technical).get(i == 0 ? 1 : i + 2)).getPage(),
                    "Technical recipe catalog must reuse the same pages");
            check(entry.getGui(null).getItem(7, 5) instanceof PageButton station && station.getPage() == machine,
                    "Technical recipe must link to Enhanced Crafting Table");
        }
        check(machine.getGui(null).getItem(5, 5) instanceof PageButton, "Utility recipe catalog missing");
        GuidePage utilityCrafting = ((PageButton) machine.getGui(null).getItem(5, 5)).getPage();
        check(utilityCrafting.getKey().equals(key("utility_crafting")) && buttons(utilityCrafting).size() == 28,
                "Expected twenty-eight utility recipes");
        GuidePage chestRecipe = ((PageButton) buttons(utilityCrafting).getFirst()).getPage();
        check(chestRecipe.getKey().equals(key("craft_output_chest")) &&
                outputChestInfo.getGui(null).getItem(4, 4) instanceof PageButton chestLink &&
                chestLink.getPage() == chestRecipe, "Output Chest info must link to actual survival recipe");
        GuidePage chainRecipe = ((PageButton) buttons(utilityCrafting).get(1)).getPage();
        check(chainRecipe.getKey().equals(key("craft_chain")), "Missing native chain recipe");
        GuidePage portable = ((PageButton) buttons(((PageButton) categories.get(1)).getPage()).getFirst()).getPage();
        check(portable == ((PageButton) buttons(utilityCrafting).get(5)).getPage() &&
                portable.getKey().equals(key("craft_portable_crafter")), "Portable Crafter guide link mismatch");
        GuidePage misc = ((PageButton) categories.get(13)).getPage();
        check(((PageButton) buttons(misc).get(4)).getPage() ==
                ((PageButton) buttons(utilityCrafting).get(6)).getPage() &&
                ((PageButton) buttons(misc).get(4)).getPage().getKey().equals(key("craft_cloth")),
                "Cloth guide link mismatch");
        check(((PageButton) buttons(technical).get(11)).getPage() ==
                ((PageButton) buttons(utilityCrafting).get(7)).getPage(),
                "Reinforced Cloth guide link mismatch");
        check(((PageButton) buttons(misc).get(5)).getPage() ==
                ((PageButton) buttons(utilityCrafting).get(8)).getPage() &&
                ((PageButton) buttons(misc).get(5)).getPage().getKey().equals(key("craft_duct_tape")),
                "Duct Tape guide link mismatch");
        GuidePage useful = ((PageButton) categories.get(1)).getPage();
        String[] medicalKeys = {"craft_rag", "craft_bandage", "craft_splint"};
        for (int i = 0; i < medicalKeys.length; i++) {
            var entry = ((PageButton) buttons(useful).get(i + 1)).getPage();
            check(entry == ((PageButton) buttons(utilityCrafting).get(i + 9)).getPage() &&
                    entry.getKey().equals(key(medicalKeys[i])), "Medical supply guide link mismatch");
        }
        String[] dairyKeys = {"craft_can", "craft_heavy_cream", "craft_cheese", "craft_butter"};
        for (int i = 0; i < dairyKeys.length; i++) {
            var entry = ((PageButton) buttons(misc).get(6 + i)).getPage();
            check(entry == ((PageButton) buttons(utilityCrafting).get(12 + i)).getPage() &&
                    entry.getKey().equals(key(dairyKeys[i])), "Dairy/Can guide link mismatch");
        }
        String[] advancedMedicalKeys = {"craft_vitamins", "craft_medicine"};
        for (int i = 0; i < advancedMedicalKeys.length; i++) {
            var entry = ((PageButton) buttons(useful).get(4 + i)).getPage();
            check(entry == ((PageButton) buttons(utilityCrafting).get(16 + i)).getPage() &&
                    entry.getKey().equals(key(advancedMedicalKeys[i])), "Advanced medical guide link mismatch");
        }
        for (Item button : buttons(utilityCrafting)) {
            check(((PageButton) button).getPage().getGui(null).getItem(7, 5) instanceof PageButton station &&
                    station.getPage() == machine, "Utility recipe station link missing");
        }
        GuidePage dustGroup = ((PageButton) buttons(resources).get(1)).getPage();
        GuidePage ingotGroup = ((PageButton) buttons(resources).get(2)).getPage();
        check(buttons(dustGroup).size() == 9 && buttons(ingotGroup).size() == 10,
                "Every one of the nine metals must appear in Resources");
        // Both navigation paths must use the identical catalog objects; every
        // recipe remains reachable when the number of alloys exceeds a row.
        var smelteryGui = smelteryInfo.getGui(null);
        check(smelteryGui.getItem(3, 4) instanceof PageButton ingotsButton
                        && ingotsButton.getPage() == ingotGroup,
                "Smeltery ingot link must open the shared Resources catalog");
        check(smelteryGui.getItem(5, 4) instanceof PageButton alloysButton
                        && alloysButton.getPage() == alloys,
                "Smeltery alloy link must open the shared Resources catalog");
        for (com.wickidcow.slimeworks.MetalResource metal : com.wickidcow.slimeworks.MetalResource.values()) {
            GuidePage ingotRecipe = ((PageButton) buttons(ingotGroup).get(metal.ordinal())).getPage();
            check(ingotRecipe.getKey().equals(key("smelt_" + metal.name().toLowerCase(java.util.Locale.ROOT))),
                    "Ingot catalog has a missing or misordered recipe: " + metal);
            var station = ingotRecipe.getGui(null).getItem(7, 5);
            check(station instanceof PageButton link && link.getPage() == smelteryInfo,
                    "Ingot recipe must link back to its actual Smeltery");
        }
        GuidePage goldGroup = ((PageButton) buttons(ingotGroup).get(9)).getPage();
        check(goldGroup.getKey().equals(key("resources_refined_gold")) && buttons(goldGroup).size() == 10,
                "All ten gold refinement tiers must be reachable");
        for (int carat = 6; carat <= 24; carat += 2) {
            GuidePage gold = ((PageButton) buttons(goldGroup).get((carat - 6) / 2)).getPage();
            check(gold.getKey().equals(key("refine_gold_" + carat + "k")), "Wrong gold tier order");
            check(gold.getGui(null).getItem(7, 5) instanceof PageButton link && link.getPage() == smelteryInfo,
                    "Gold tier recipe must link to Smeltery");
        }
        for (Item button : buttons(alloys)) {
            var station = ((PageButton) button).getPage().getGui(null).getItem(7, 5);
            check(station instanceof PageButton link && link.getPage() == smelteryInfo,
                    "Alloy recipe must link back to its actual Smeltery");
        }
        GuidePage grindStone = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(7)).getPage();
        check(grindStone.getKey().equals(key("grind_stone")), "Grind Stone missing");
        check(grindStone.getGui(null).getItem(4, 4) instanceof PageButton, "Grinding catalog missing");
        GuidePage grindingCatalog = ((PageButton) grindStone.getGui(null).getItem(4, 4)).getPage();
        check(grindingCatalog.getKey().equals(key("grind_stone_recipes")) &&
                buttons(grindingCatalog).size() == 24, "Expected twenty original recipes and four recipe groups");
        java.util.Map<String, GuidePage> grindingPages = new java.util.HashMap<>();
        for (Item button : buttons(grindingCatalog)) {
            GuidePage entry = ((PageButton) button).getPage();
            if (entry.getKey().getKey().startsWith("grind_variants_")) {
                for (Item child : buttons(entry)) {
                    checkGrindPage(((PageButton) child).getPage(), grindStone, grindingPages);
                }
            } else {
                checkGrindPage(entry, grindStone, grindingPages);
            }
        }
        check(grindingPages.size() == 65, "All grinding pages must be reachable");
        GuidePage magical = ((PageButton) categories.get(9)).getPage();
        check(buttons(magical).size() == 25, "Expected six lumps, four components, thirteen rituals, Lava Crystal and barter Goo");
        GuidePage goo = ((PageButton) buttons(magical).get(24)).getPage();
        check(goo.getKey().equals(key("obtain_strange_nether_goo")) && goo.getGui(null) != null,
                "Strange Nether Goo acquisition page missing");
        GuidePage crystal = ((PageButton) buttons(magical).get(23)).getPage();
        check(crystal == ((PageButton) buttons(utilityCrafting).get(27)).getPage() &&
                crystal.getKey().equals(key("craft_lava_crystal")) &&
                crystal.getGui(null).getItem(7, 5) instanceof PageButton crystalStation &&
                crystalStation.getPage() == machine, "Shared Lava Crystal recipe missing");
        GuidePage magicWorkbench = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(11)).getPage();
        check(magicWorkbench.getKey().equals(key("magic_workbench")), "Magic Workbench missing");
        check(magicWorkbench.getGui(null).getItem(4, 4) instanceof PageButton, "Missing Magic Workbench catalog");
        GuidePage magicWorkbenchCatalog = ((PageButton) magicWorkbench.getGui(null).getItem(4, 4)).getPage();
        check(magicWorkbenchCatalog.getKey().equals(key("magic_workbench_recipes")) &&
                buttons(magicWorkbenchCatalog).size() == 38, "Expected thirty-eight Magic Workbench recipes");
        GuidePage bladeRecipe = ((PageButton) buttons(magicWorkbenchCatalog).get(26)).getPage();
        check(bladeRecipe == ((PageButton) weapons.get(2)).getPage() &&
                bladeRecipe.getKey().equals(key("craft_blade_of_vampires")) &&
                bladeRecipe.getGui(null).getItem(7,5) instanceof PageButton bladeStation &&
                bladeStation.getPage() == magicWorkbench, "Blade recipe must link to Magic Workbench");
        int soulIndex = 27;
        for (var kind : com.wickidcow.slimeworks.SoulboundEquipmentRecipes.Kind.values()) {
            GuidePage entry = ((PageButton) buttons(magicWorkbenchCatalog).get(soulIndex++)).getPage();
            int category = switch (kind.group()) {
                case WEAPON -> 0;
                case TOOL -> 3;
                case ARMOR -> 10;
            };
            int categorySlot = switch (kind.group()) {
                case WEAPON -> 3 + kind.ordinal();
                case TOOL -> kind.ordinal();
                case ARMOR -> kind.ordinal() - 7;
            };
            GuidePage categoryEntry = ((PageButton) buttons(((PageButton) categories.get(category)).getPage())
                    .get(categorySlot)).getPage();
            check(entry == categoryEntry && entry.getKey().equals(key("craft_" + kind.id())) &&
                    entry.getGui(null).getItem(7,5) instanceof PageButton soulStation &&
                    soulStation.getPage() == magicWorkbench,
                    "Soulbound family guide must reuse the Workbench page: " + kind.id());
        }
        GuidePage cover = ((PageButton) buttons(magical).get(6)).getPage();
        check(cover == ((PageButton) buttons(utilityCrafting).get(2)).getPage() &&
                cover.getKey().equals(key("craft_magical_book_cover")) &&
                cover.getGui(null).getItem(7, 5) instanceof PageButton coverStation &&
                coverStation.getPage() == machine, "Book Cover must link to Enhanced Crafting Table");
        for (int i = 0; i < 2; i++) {
            GuidePage entry = ((PageButton) buttons(magicWorkbenchCatalog).get(i)).getPage();
            check(entry == ((PageButton) buttons(magical).get(7 + i)).getPage() &&
                    entry.getKey().equals(key(i == 0 ? "craft_common_talisman" : "craft_necrotic_skull")),
                    "Magic Workbench catalog must share exact magical item pages");
            check(entry.getGui(null).getItem(7, 5) instanceof PageButton station &&
                    station.getPage() == magicWorkbench, "Magic recipe must link to its station");
        }
        check(machine.getGui(null).getItem(7, 4) instanceof PageButton, "Lump upgrade catalog missing");
        GuidePage lumpCrafting = ((PageButton) machine.getGui(null).getItem(7, 4)).getPage();
        check(lumpCrafting.getKey().equals(key("lump_crafting")) &&
                buttons(lumpCrafting).size() == 4, "All four upgrades must be reachable");
        GuidePage gadgets = ((PageButton) categories.get(12)).getPage();
        check(buttons(gadgets).size() == 40, "Magical gadget acquisition guide entries missing");
        GuidePage backpack = ((PageButton) buttons(gadgets).get(4)).getPage();
        check(backpack == ((PageButton) buttons(magicWorkbenchCatalog).get(6)).getPage() &&
                backpack.getKey().equals(key("craft_ender_backpack")), "Ender Backpack recipe link mismatch");
        GuidePage food = ((PageButton) categories.get(8)).getPage();
        check(buttons(food).size() == 18, "Food recipes missing");
        GuidePage juicer = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(13)).getPage();
        check(juicer.getKey().equals(key("juicer")) &&
                juicer.getGui(null).getItem(4, 4) instanceof PageButton, "Juicer guide or catalog missing");
        GuidePage juiceCatalog = ((PageButton) juicer.getGui(null).getItem(4, 4)).getPage();
        check(juiceCatalog.getKey().equals(key("juicer_recipes")) && buttons(juiceCatalog).size() == 6,
                "All six juice recipes must be reachable");
        for (var juice : com.wickidcow.slimeworks.JuiceRecipes.values()) {
            GuidePage entry = ((PageButton) buttons(food).get(12 + juice.ordinal())).getPage();
            check(entry == ((PageButton) buttons(juiceCatalog).get(juice.ordinal())).getPage() &&
                    entry.getKey().equals(key("juice_" + juice.id())) &&
                    entry.getGui(null).getItem(7, 5) instanceof PageButton station && station.getPage() == juicer,
                    "Juice recipe must share Food and station page");
        }
        GuidePage diet = ((PageButton) buttons(food).get(11)).getPage();
        check(diet == ((PageButton) buttons(magicWorkbenchCatalog).get(7)).getPage() &&
                diet.getKey().equals(key("craft_diet_cookie")) &&
                diet.getGui(null).getItem(7, 5) instanceof PageButton dietStation &&
                dietStation.getPage() == magicWorkbench, "Diet Cookie must share the Magic Workbench page");
        GuidePage sugar = ((PageButton) buttons(food).getFirst()).getPage();
        check(sugar == ((PageButton) buttons(utilityCrafting).get(3)).getPage() &&
                sugar.getKey().equals(key("craft_magic_sugar")), "Magic Sugar recipe link mismatch");
        GuidePage cookie = ((PageButton) buttons(food).get(1)).getPage();
        check(cookie == ((PageButton) buttons(utilityCrafting).get(4)).getPage() &&
                cookie.getKey().equals(key("craft_christmas_cookie")), "Christmas Cookie recipe link mismatch");
        var jerkyKinds = com.wickidcow.slimeworks.JerkyRecipes.Kind.values();
        for (int i = 0; i < jerkyKinds.length; i++) {
            GuidePage page = ((PageButton) buttons(food).get(2 + i)).getPage();
            check(page == ((PageButton) buttons(utilityCrafting).get(18 + i)).getPage() &&
                    page.getKey().equals(key("craft_" + jerkyKinds[i].id())),
                    "Jerky must share the station recipe page");
        }
        String[] specialtyKeys = {"craft_kelp_cookie","craft_monster_jerky","craft_fortune_cookie"};
        for (int i = 0; i < specialtyKeys.length; i++) {
            GuidePage page = ((PageButton) buttons(food).get(8 + i)).getPage();
            check(page == ((PageButton) buttons(utilityCrafting).get(24 + i)).getPage() &&
                    page.getKey().equals(key(specialtyKeys[i])),
                    "Specialty food must share the station recipe page");
        }
        GuidePage flaskRecipe = ((PageButton) buttons(gadgets).get(0)).getPage();
        GuidePage glassRecipe = ((PageButton) buttons(magical).get(9)).getPage();
        check(flaskRecipe == ((PageButton) buttons(magicWorkbenchCatalog).get(2)).getPage() &&
                flaskRecipe.getKey().equals(key("craft_flask_of_knowledge")), "Flask recipe not shared");
        check(glassRecipe == ((PageButton) buttons(magicWorkbenchCatalog).get(3)).getPage() &&
                glassRecipe.getKey().equals(key("craft_magical_glass")), "Magical Glass recipe not shared");
        check(((PageButton) buttons(gadgets).get(1)).getPage().getKey().equals(key("fill_flask_of_knowledge")),
                "Filled Flask guide missing");
        for (GuidePage entry : List.of(flaskRecipe, glassRecipe))
            check(entry.getGui(null).getItem(7, 5) instanceof PageButton station &&
                    station.getPage() == magicWorkbench, "Flask/Glass guide station mismatch");
        for (int i = 0; i < 2; i++) {
            GuidePage acquisition = ((PageButton) buttons(gadgets).get(i + 2)).getPage();
            check(acquisition == ((PageButton) buttons(magicWorkbenchCatalog).get(i + 4)).getPage() &&
                    acquisition.getKey().equals(key(i == 0 ? "craft_ancient_pedestal" : "craft_ancient_altar")),
                    "Ancient Altar acquisition page mismatch");
        }
        GuidePage altar = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(12)).getPage();
        check(altar.getKey().equals(key("ancient_altar")), "Ancient Altar structure page missing");
        check(altar.getGui(null).getItem(6, 5) instanceof PageButton, "Missing altar ritual catalog");
        GuidePage rituals = ((PageButton) altar.getGui(null).getItem(6, 5)).getPage();
        check(rituals.getKey().equals(key("ancient_altar_recipes")) && buttons(rituals).size() == 43,
                "All forty-three altar rituals must be reachable");
        var ritualIds = List.of("blank_rune", "ancient_rune_air", "ancient_rune_earth",
                "ancient_rune_fire", "ancient_rune_water", "ancient_rune_ender",
                "ancient_rune_lightning", "ancient_rune_rainbow", "essence_of_afterlife", "ancient_rune_soulbound", "ancient_rune_enchantment", "synthetic_shulker_shell", "infernal_bonemeal");
        check(((PageButton) buttons(gadgets).get(5)).getPage() == ((PageButton) buttons(rituals).get(12)).getPage(), "Infernal Bonemeal guide link mismatch");
        for (int i = 0; i < ritualIds.size(); i++) {
            GuidePage ritual = ((PageButton) buttons(rituals).get(i)).getPage();
            check(ritual == ((PageButton) buttons(magical).get(10 + i)).getPage() &&
                    ritual.getKey().equals(key("ritual_" + ritualIds.get(i))) &&
                    ritual.getGui(null).getItem(7, 5) instanceof PageButton altarLink &&
                    altarLink.getPage() == altar, "Shared altar recipe link missing: " + ritualIds.get(i));
        }
        GuidePage scale = ((PageButton) buttons(gadgets).get(6)).getPage();
        check(scale == ((PageButton) buttons(rituals).get(13)).getPage() &&
                scale.getKey().equals(key("ritual_elytra_scale")) &&
                scale.getGui(null).getItem(7, 5) instanceof PageButton station &&
                station.getPage() == altar, "Shared Elytra Scale ritual page missing");
        GuidePage elytra = ((PageButton) buttons(gadgets).get(7)).getPage();
        check(elytra == ((PageButton) buttons(rituals).get(14)).getPage() &&
                elytra.getKey().equals(key("ritual_elytra")) &&
                elytra.getGui(null).getItem(7, 5) instanceof PageButton elytraStation &&
                elytraStation.getPage() == altar, "Shared Elytra ritual page missing");
        GuidePage infused = ((PageButton) buttons(gadgets).get(8)).getPage();
        check(infused == ((PageButton) buttons(rituals).get(15)).getPage() &&
                infused.getKey().equals(key("ritual_infused_elytra")) &&
                infused.getGui(null).getItem(7, 5) instanceof PageButton infusedStation &&
                infusedStation.getPage() == altar, "Shared Infused Elytra ritual page missing");
        GuidePage soulboundElytra = ((PageButton) buttons(gadgets).get(9)).getPage();
        check(soulboundElytra == ((PageButton) buttons(rituals).get(16)).getPage() &&
                soulboundElytra.getKey().equals(key("ritual_soulbound_elytra")) &&
                soulboundElytra.getGui(null).getItem(7, 5) instanceof PageButton boundStation &&
                boundStation.getPage() == altar, "Shared Soulbound Elytra ritual page missing");
        for (int tier = 0; tier < 2; tier++) {
            var category = ((PageButton) categories.get(14 + tier)).getPage();
            check(buttons(category).size() == 7, "Expected seven working talismans per tier");
            var talisman = ((PageButton) buttons(category).getFirst()).getPage();
            check(talisman == ((PageButton) buttons(magicWorkbenchCatalog).get(12 + tier)).getPage() &&
                    talisman.getKey().equals(key(tier == 0 ? "craft_angel_talisman" : "craft_ender_angel_talisman")) &&
                    talisman.getGui(null).getItem(7,5) instanceof PageButton talismanStation &&
                    talismanStation.getPage() == magicWorkbench, "Shared Angel Talisman recipe link missing");
            var fire = ((PageButton) buttons(category).get(1)).getPage();
            check(fire == ((PageButton) buttons(magicWorkbenchCatalog).get(14 + tier)).getPage() &&
                    fire.getKey().equals(key(tier == 0 ? "craft_fire_talisman" : "craft_ender_fire_talisman")) &&
                    fire.getGui(null).getItem(7,5) instanceof PageButton fireStation &&
                    fireStation.getPage() == magicWorkbench, "Shared Firefighter Talisman recipe link missing");
            var water = ((PageButton) buttons(category).get(2)).getPage();
            var lava = ((PageButton) buttons(category).get(3)).getPage();
            check(water == ((PageButton) buttons(magicWorkbenchCatalog).get(16+tier)).getPage() &&
                    water.getKey().equals(key(tier==0?"craft_water_talisman":"craft_ender_water_talisman")) &&
                    water.getGui(null).getItem(7,5) instanceof PageButton waterStation &&
                    waterStation.getPage()==magicWorkbench, "Shared Water Breather recipe missing");
            check(lava == ((PageButton) buttons(magicWorkbenchCatalog).get(18+tier)).getPage() &&
                    lava.getKey().equals(key(tier==0?"craft_lava_talisman":"craft_ender_lava_talisman")) &&
                    lava.getGui(null).getItem(7,5) instanceof PageButton lavaStation &&
                    lavaStation.getPage()==magicWorkbench, "Shared Lava Walker recipe missing");
            var warrior = ((PageButton) buttons(category).get(4)).getPage();
            var knight = ((PageButton) buttons(category).get(5)).getPage();
            check(warrior == ((PageButton) buttons(magicWorkbenchCatalog).get(20+tier)).getPage() &&
                    warrior.getKey().equals(key(tier==0?"craft_warrior_talisman":"craft_ender_warrior_talisman")) &&
                    warrior.getGui(null).getItem(7,5) instanceof PageButton warriorStation &&
                    warriorStation.getPage()==magicWorkbench, "Shared Warrior recipe missing");
            check(knight == ((PageButton) buttons(magicWorkbenchCatalog).get(22+tier)).getPage() &&
                    knight.getKey().equals(key(tier==0?"craft_knight_talisman":"craft_ender_knight_talisman")) &&
                    knight.getGui(null).getItem(7,5) instanceof PageButton knightStation &&
                    knightStation.getPage()==magicWorkbench, "Shared Knight recipe missing");
            var traveller = ((PageButton) buttons(category).get(6)).getPage();
            check(traveller == ((PageButton) buttons(magicWorkbenchCatalog).get(24+tier)).getPage() &&
                    traveller.getKey().equals(key(tier==0?"craft_traveller_talisman":"craft_ender_traveller_talisman")) &&
                    traveller.getGui(null).getItem(7,5) instanceof PageButton travellerStation &&
                    travellerStation.getPage()==magicWorkbench, "Shared Traveller recipe missing");
        }
        var staffKeys = List.of("craft_staff_elemental", "craft_staff_elemental_water", "craft_staff_elemental_fire", "craft_staff_elemental_wind");
        for (int staffIndex = 0; staffIndex < staffKeys.size(); staffIndex++) {
            GuidePage staff = ((PageButton) buttons(gadgets).get(10 + staffIndex)).getPage();
            check(staff == ((PageButton) buttons(magicWorkbenchCatalog).get(8 + staffIndex)).getPage() &&
                    staff.getKey().equals(key(staffKeys.get(staffIndex))) &&
                    staff.getGui(null).getItem(7, 5) instanceof PageButton staffStation &&
                    staffStation.getPage() == magicWorkbench, "Shared Staff recipe page missing");
        }
        int rainbowIndex = 0;
        for (var family : com.wickidcow.slimeworks.RainbowFamily.values()) {
            GuidePage rainbow = ((PageButton) buttons(gadgets).get(14 + rainbowIndex)).getPage();
            check(rainbow == ((PageButton) buttons(rituals).get(17 + rainbowIndex)).getPage() &&
                    rainbow.getKey().equals(key("ritual_" + family.key().getKey())) &&
                    rainbow.getGui(null).getItem(7, 5) instanceof PageButton station &&
                    station.getPage() == altar, "Missing shared rainbow ritual: " + family);
            rainbowIndex++;
        }
        GuidePage totem = ((PageButton) buttons(gadgets).get(38)).getPage();
        check(totem == ((PageButton) buttons(rituals).get(41)).getPage() &&
                totem.getKey().equals(key("ritual_totem_of_undying")) &&
                totem.getGui(null).getItem(7, 5) instanceof PageButton totemStation &&
                totemStation.getPage() == altar, "Shared vanilla Totem ritual page missing");
        GuidePage trident = ((PageButton) buttons(gadgets).get(39)).getPage();
        check(trident == ((PageButton) buttons(rituals).get(42)).getPage() &&
                trident.getKey().equals(key("ritual_trident")) &&
                trident.getGui(null).getItem(7, 5) instanceof PageButton tridentStation &&
                tridentStation.getPage() == altar, "Shared vanilla Trident ritual page missing");
        int magicIndex = 0, upgradeIndex = 0;
        for (var family : com.wickidcow.slimeworks.LumpRecipes.Family.values()) {
            check(((PageButton) buttons(magical).get(magicIndex++)).getPage() ==
                    grindingPages.get(family.obtainId()), "Starter lump guide must link to actual grinding recipe");
            for (int tier = 2; tier <= 3; tier++) {
                GuidePage upgrade = ((PageButton) buttons(lumpCrafting).get(upgradeIndex++)).getPage();
                check(upgrade == ((PageButton) buttons(magical).get(magicIndex++)).getPage() &&
                        upgrade.getKey().equals(key(family.upgradeId(tier))), "Shared lump upgrade page mismatch");
                check(upgrade.getGui(null).getItem(7, 5) instanceof PageButton station && station.getPage() == machine,
                        "Lump upgrade must link to Enhanced Crafting Table");
                check(grindingPages.containsKey(family.recycleId(tier)), "Lump recycling page missing");
            }
        }
        GuidePage saw = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(8)).getPage();
        check(saw.getKey().equals(key("table_saw")), "Table Saw missing");
        check(saw.getGui(null).getItem(4, 4) instanceof PageButton, "Table Saw catalog missing");
        GuidePage sawCatalog = ((PageButton) saw.getGui(null).getItem(4, 4)).getPage();
        check(sawCatalog.getKey().equals(key("table_saw_recipes")), "Wrong Table Saw catalog");
        var expectedSawKeys = new java.util.HashSet<String>();
        for (var entry : com.wickidcow.slimeworks.TableSawRecipes.catalog()) expectedSawKeys.add(entry.id());
        var actualSawKeys = new java.util.HashSet<String>();
        for (Item familyButton : buttons(sawCatalog)) {
            for (Item entryButton : buttons(((PageButton) familyButton).getPage())) {
                GuidePage entry = ((PageButton) entryButton).getPage();
                check(entry.getGui(null).getItem(7, 5) instanceof PageButton link && link.getPage() == saw,
                        "Saw recipe lacks station link");
                check(actualSawKeys.add(entry.getKey().getKey()), "Duplicate Table Saw recipe");
            }
        }
        check(actualSawKeys.equals(expectedSawKeys), "Table Saw guide and gameplay catalog differ");
        GuidePage miscellaneous = ((PageButton) categories.get(13)).getPage();
        check(((PageButton) buttons(miscellaneous).get(1)).getPage() == grindingPages.get("grind_dirt") &&
                ((PageButton) buttons(miscellaneous).get(2)).getPage() == grindingPages.get("grind_wheat"),
                "Stone Chunk and Wheat Flour must link to their real recipes");
        check(((PageButton) buttons(miscellaneous).get(3)).getPage() == chainRecipe,
                "Miscellaneous Items must link to the native Chain recipe");
        GuidePage saltRecipe = ((PageButton) buttons(miscellaneous).getFirst()).getPage();
        check(saltRecipe.getKey().equals(key("wash_salt")),
                "Miscellaneous Items must link to Salt washing");
        check(saltRecipe.getGui(null) != null, "Salt recipe GUI must build");
        GuidePage panning = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(9)).getPage();
        check(panning.getKey().equals(key("automated_panning_machine")), "Panning Machine missing");
        check(panning.getGui(null).getItem(4, 4) instanceof PageButton, "Panning catalog missing");
        GuidePage panningCatalog = ((PageButton) panning.getGui(null).getItem(4, 4)).getPage();
        check(panningCatalog.getKey().equals(key("panning_recipes")) && buttons(panningCatalog).size() == 2,
                "Both panning inputs must have a guide page");
        for (int i = 0; i < 2; i++) {
            GuidePage entry = ((PageButton) buttons(panningCatalog).get(i)).getPage();
            check(entry.getKey().equals(key(i == 0 ? "pan_gravel" : "pan_soul_sand")), "Wrong panning recipe");
            check(entry.getGui(null).getItem(7, 5) instanceof PageButton link && link.getPage() == panning,
                    "Panning recipe lacks station link");
        }
        GuidePage forge = ((PageButton) buttons(((PageButton) categories.get(2)).getPage()).get(10)).getPage();
        check(forge.getKey().equals(key("armor_forge")), "Armor Forge missing");
        check(forge.getGui(null).getItem(4, 4) instanceof PageButton, "Armor Forge catalog missing");
        GuidePage forgeCatalog = ((PageButton) forge.getGui(null).getItem(4, 4)).getPage();
        GuidePage armor = ((PageButton) categories.get(7)).getPage();
        var armorFamilies = com.wickidcow.slimeworks.ArmorForgeRecipes.Family.values();
        check(forgeCatalog.getKey().equals(key("armor_forge_recipes")) &&
                buttons(forgeCatalog).size() == armorFamilies.length &&
                buttons(armor).size() == armorFamilies.length, "All six armor families must be reachable");
        for (int family = 0; family < armorFamilies.length; family++) {
            GuidePage set = ((PageButton) buttons(armor).get(family)).getPage();
            check(set == ((PageButton) buttons(forgeCatalog).get(family)).getPage(), "Armor set catalog not shared");
            var armorPieces = com.wickidcow.slimeworks.ArmorForgeRecipes.Piece.values();
            check(buttons(set).size() == armorPieces.length, "Armor set is incomplete");
            for (int piece = 0; piece < armorPieces.length; piece++) {
                GuidePage entry = ((PageButton) buttons(set).get(piece)).getPage();
                check(entry.getKey().equals(key("forge_" + armorFamilies[family].itemId(armorPieces[piece]))),
                        "Missing armor recipe");
                check(entry.getGui(null).getItem(7, 5) instanceof PageButton station &&
                        station.getPage() == forge, "Armor recipe station link mismatch");
            }
        }
        NativeRecipePreviewChecks.run(recipe);

        for (int index = 0; index < categories.size(); index++) {
            var category = (PageButton) categories.get(index);
            int expectedCount = switch (CORE_ORDER.get(index)) {
                case "weapons" -> 6; // Three starters plus native Soulbound Sword/Trident/Bow.
                case "basic_machines" -> 14;
                case "armor" -> 6;
                case "tools" -> 7; // Two Pans, Cobalt and four Soulbound diamond tools.
                case "magical_armor" -> 4; // Four Soulbound diamond armor pieces.
                case "useful_items" -> 6;
                case "miscellaneous_items" -> 10;
                case "technical_components" -> 12;
                case "energy_and_electricity" -> 8;
                case "magic_items" -> 25;
                case "magical_gadgets" -> 40; // Sixteen utilities/components and twenty-four rainbow blocks.
                case "food" -> 18; // Two original foods, six jerkies, four specialties, six juices.
                case "resources" -> 7;
                case "talismans_tier_i", "talismans_tier_ii" -> 7;
                default -> 0;
            };
            int actualCount = buttons(category.getPage()).size();
            check(actualCount == expectedCount,
                    "Unexpected planned or missing content in category " + CORE_ORDER.get(index)
                            + ": expected " + expectedCount + ", got " + actualCount);
        }
    }

    private static void checkGrindPage(GuidePage entry, GuidePage stationPage,
                                       java.util.Map<String, GuidePage> pages) {
        check(entry.getGui(null).getItem(7, 5) instanceof PageButton station && station.getPage() == stationPage,
                "Grinding recipe missing station link: " + entry.getKey());
        check(pages.put(entry.getKey().getKey(), entry) == null, "Duplicate grinding page");
    }

    private static List<Item> buttons(GuidePage page) {
        check(page instanceof SimpleStaticGuidePage, "Expected a static guide page: " + page.getKey());
        return ((SimpleStaticGuidePage) page).getButtons();
    }

    private static NamespacedKey key(String id) {
        return new NamespacedKey("slimeworks", id);
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }
}
