package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import io.github.pylonmc.rebar.util.gui.GuiItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import xyz.xenondevs.invui.gui.Gui;
import xyz.xenondevs.invui.item.Item;
import xyz.xenondevs.invui.item.ItemProvider;

/** Rebar Guide > Slimeworks > Core / Addons > Slimeworks Core > category > item. */
public final class SlimeworksGuide {
    private record Category(String id, String title, Material material) {}

    private static final Category[] CATEGORIES = {
        new Category("weapons", "Weapons", Material.IRON_SWORD),
        new Category("useful_items", "Useful Items", Material.COMPASS),
        new Category("basic_machines", "Basic Machines", Material.CRAFTING_TABLE),
        new Category("tools", "Tools", Material.IRON_PICKAXE),
        new Category("resources", "Resources", Material.IRON_INGOT),
        new Category("extra_gear", "ExtraGear", Material.DIAMOND_CHESTPLATE),
        new Category("extra_tools", "ExtraTools", Material.DIAMOND_PICKAXE),
        new Category("armor", "Armor", Material.IRON_CHESTPLATE),
        new Category("food", "Food", Material.BREAD),
        new Category("magic_items", "Magic Items", Material.ENCHANTED_BOOK),
        new Category("magical_armor", "Magical Armor", Material.GOLDEN_CHESTPLATE),
        new Category("technical_components", "Technical Components", Material.REDSTONE),
        new Category("magical_gadgets", "Magical Gadgets", Material.ENDER_EYE),
        new Category("miscellaneous_items", "Miscellaneous Items", Material.CHEST),
        new Category("talismans_tier_i", "Talismans (Tier I)", Material.RABBIT_FOOT),
        new Category("talismans_tier_ii", "Talismans (Tier II)", Material.TOTEM_OF_UNDYING),
        new Category("energy_and_electricity", "Energy and Electricity", Material.REDSTONE_LAMP),
        new Category("cargo_management", "Cargo Management", Material.HOPPER),
        new Category("gps_based_machines", "GPS Based Machines", Material.RECOVERY_COMPASS),
        new Category("programmable_androids", "Programmable Androids", Material.ARMOR_STAND)
    };

    private final JavaPlugin plugin;
    private final SlimeworksItems items;
    private final NamedPage landing;
    private final PageButton rootButton;
    private final boolean validationOnly;

    public SlimeworksGuide(JavaPlugin plugin, SlimeworksItems items) {
        this(plugin, items, false, false);
    }

    /** Build a detached guide with the gated shape catalog for native validation.
     * The normal plugin guide continues to omit these entries. */
    public static SlimeworksGuide forRainbowShapeValidation(JavaPlugin plugin, SlimeworksItems items) {
        return new SlimeworksGuide(plugin, items, true, true);
    }

    static SlimeworksGuide forRainbowShapePreview(JavaPlugin plugin, SlimeworksItems items) {
        return new SlimeworksGuide(plugin, items, true, false);
    }

    private SlimeworksGuide(JavaPlugin plugin, SlimeworksItems items, boolean shapeValidation, boolean validationOnly) {
        this.plugin = plugin;
        this.items = items;
        this.validationOnly = validationOnly;

        // The selection page leaves room for independently implemented addons.
        // Until an addon has working content, it gets no clickable guide entry.
        landing = page("core_addons", "Core / Addons");
        NamedPage core = page("core", "Slimeworks Core");
        landing.addPage(Material.SLIME_BLOCK, core);

        // Reusable preview schema for shaped Enhanced Crafting Table recipes.
        org.bukkit.inventory.ItemStack[] goldInputs = new org.bukkit.inventory.ItemStack[9];
        for (int i : new int[]{0, 2, 3, 4, 5}) {
            goldInputs[i] = org.bukkit.inventory.ItemStack.of(Material.STONE);
        }
        goldInputs[1] = org.bukkit.inventory.ItemStack.of(Material.BOWL);
        SlimeworksRecipePage goldPanPage = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "gold_pan_recipe"),
                "Gold Pan — Enhanced Crafting Recipe",
                RecipeViewLayout.Style.SHAPED,
                Material.CRAFTING_TABLE,
                "Enhanced Crafting Table",
                goldInputs,
                new org.bukkit.inventory.ItemStack[]{items.goldPan()},
                java.util.List.of(
                        "1. Place the Dispenser on the ground",
                        "2. Place the Crafting Table directly ABOVE it",
                        "3. Put 5 Stone + 1 Bowl into the exact grid",
                        "4. Close Dispenser; right-click the TOP Crafting Table",
                        "5. Receive one Gold Pan INSIDE the Dispenser",
                        "Further clicks stack Gold Pans while ingredients remain"
                )));
        var netherUpgrade = PanningRecipes.netherUpgrade(items);
        var netherDetails = new java.util.ArrayList<String>();
        netherDetails.add("Five plain Nether Brick items and one authentic Gold Pan");
        netherDetails.add("Right-click the Crafting Table directly above the Dispenser");
        netherDetails.add("Immediate crafting; no electricity");
        netherDetails.add("Main hand on Soul Sand: one block, one dropped result");
        for (var outcome : PanningRecipes.outcomes(items, Material.SOUL_SAND)) {
            netherDetails.add(outcome.item().getType().getKey().getKey().replace('_', ' ') + ": " + outcome.percent() + "%");
        }
        SlimeworksRecipePage netherPanPage = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, netherUpgrade.id()), netherUpgrade.title(),
                RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                netherUpgrade.inputs(), new org.bukkit.inventory.ItemStack[]{netherUpgrade.output()}, netherDetails));
        org.bukkit.inventory.ItemStack[] chunkInputs = new org.bukkit.inventory.ItemStack[9];
        for (int i = 0; i < chunkInputs.length; i++) {
            chunkInputs[i] = i == 4 ? org.bukkit.inventory.ItemStack.of(Material.FLINT) : items.compressedCarbon();
        }
        SlimeworksRecipePage chunkRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "craft_carbon_chunk"), "Carbon Chunk — Enhanced Crafting Table",
                RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                chunkInputs, new org.bukkit.inventory.ItemStack[]{items.carbonChunk()},
                java.util.List.of("Place one native Compressed Carbon in each of the eight outer slots",
                        "Put plain Flint in the exact center slot",
                        "Right-click the Crafting Table above the Dispenser",
                        "For stacked ingredients use an adjacent native Output Chest or clear a result slot",
                        "One complete recipe consumes eight Compressed Carbon and one Flint")));
        NamedPage technicalCrafting = page("technical_crafting", "Technical Component Recipes");
        NamedPage lumpCrafting = page("lump_crafting", "Lump Upgrade Recipes");
        NamedPage utilityCrafting = page("utility_crafting", "Utility and Component Recipes");
        GuidePage workbenchPage = new EnhancedTablePage(goldPanPage, netherPanPage, chunkRecipe,
                technicalCrafting, lumpCrafting, utilityCrafting);
        GuidePage rainbowShapes = shapeValidation ? buildRainbowShapeCatalog(workbenchPage) : null;
        java.util.Map<String, SlimeworksRecipePage> technicalPages = new java.util.LinkedHashMap<>();
        var technicalRecipes = new java.util.ArrayList<>(TechnicalCraftingRecipes.catalog(items));
        technicalRecipes.addAll(CoreComponentRecipes.electrical(items));
        for (TechnicalCraftingRecipes.Recipe recipe : technicalRecipes) {
            SlimeworksRecipePage entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                    recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Place each displayed ingredient in its exact Dispenser slot",
                            "Use authentic native Slimeworks components",
                            "Right-click the Crafting Table directly above the Dispenser",
                            "Consumes one complete grid; no electricity",
                            "Immediate processing; deterministic with valid inputs and output space",
                            "Stacked full-grid inputs need an adjacent native Output Chest")));
            entry.setStationPage(workbenchPage);
            technicalCrafting.addPage(recipe.output(), entry);
            technicalPages.put(recipe.id(), entry);
        }

        // Eight passive, independently-registered classic power items.
        // No actual generator, cable, capacitor or receipt is active.
        var energyHardwarePages = new java.util.LinkedHashMap<String, SlimeworksRecipePage>();
        for (var recipe : EnergyHardwareRecipes.catalog(items)) {
            var entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE,
                    "Enhanced Crafting Table", recipe.inputs(),
                    new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Load the displayed native ingredients into the Dispenser",
                            "Right-click the Crafting Table directly above it",
                            "Consumes one complete recipe; Output Chest supported",
                            "STAGED: electricity is not enabled yet",
                            "Do not place this hardware until energy installation is released")));
            entry.setStationPage(workbenchPage);
            energyHardwarePages.put(recipe.id(), entry);
        }
        // Native starter weapons share the Enhanced Crafting Table, without
        // introducing any new combat event handler or server-wide task.
        var weaponPages = new java.util.LinkedHashMap<String, SlimeworksRecipePage>();
        for (var recipe : WalkingStickRecipes.catalog(items)) {
            var entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                    recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Three plain Oak Logs down the middle column",
                            "Grandpa also requires one plain Leather in each upper corner",
                            "Right-click the Crafting Table directly above the Dispenser",
                            recipe.id().equals("craft_grandmas_walking_stick") ?
                                    "Vanilla Knockback II on a native Slimeworks Stick" :
                                    "Vanilla Knockback V on a native Slimeworks Stick",
                            "One output per completed recipe; blocked output consumes nothing")));
            entry.setStationPage(workbenchPage);
            weaponPages.put(recipe.id(), entry);
        }
        var cobaltRecipe = CobaltPickaxeRecipe.recipe(items);
        var cobaltPickaxePage = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin,cobaltRecipe.id()),cobaltRecipe.title(),
                RecipeViewLayout.Style.SHAPED,Material.CRAFTING_TABLE,"Enhanced Crafting Table",
                cobaltRecipe.inputs(),new org.bukkit.inventory.ItemStack[]{cobaltRecipe.output()},
                java.util.List.of("Three authentic Cobalt Ingots across the top row",
                        "Two authentic Nickel Ingots as the central handle",
                        "Right-click the Crafting Table above the Dispenser",
                        "Native Iron Pickaxe with Efficiency VI and Unbreaking X",
                        "Ordinary vanilla mining and wear; no custom listener",
                        "Blocked native Output Chest consumes no ingredients")));
        cobaltPickaxePage.setStationPage(workbenchPage);
        java.util.Map<String, SlimeworksRecipePage> utilityPages = new java.util.LinkedHashMap<>();
        var utilityRecipes = new java.util.ArrayList<>(CoreComponentRecipes.utility(items));
        utilityRecipes.addAll(MagicWorkbenchRecipes.enhanced(items));
        utilityRecipes.add(PortableCrafterRecipe.recipe(items));
        utilityRecipes.addAll(TextileRecipes.catalog(items));
        utilityRecipes.addAll(MedicalRecipes.catalog(items));
        utilityRecipes.addAll(DairyAndCanRecipes.catalog(items));
        utilityRecipes.addAll(AdvancedMedicalRecipes.catalog(items));
        utilityRecipes.addAll(JerkyRecipes.catalog(items));
        utilityRecipes.addAll(SpecialFoodRecipes.catalog(items));
        utilityRecipes.add(MagicWorkbenchRecipes.lavaCrystal(items));
        for (var recipe : utilityRecipes) {
            var notes = new java.util.ArrayList<>(java.util.List.of("Load the displayed exact grid, including its empty slots",
                            "Right-click the Crafting Table above the Dispenser",
                            "Produces " + recipe.output().getAmount() + " per click",
                            "Blocked output consumes nothing"));
            if (recipe.id().equals("craft_vitamins") || recipe.id().equals("craft_medicine")) {
                notes.add(recipe.id().equals("craft_medicine") ? "Drink in your main hand; returns the empty bottle"
                        : "Right-click air in your main hand");
                notes.add("Restores up to four hearts and removes fire, poison and wither");
                notes.add("Radiation treatment awaits the native radiation system");
            }
            if (recipe.id().equals("craft_heavy_cream") || recipe.id().equals("craft_cheese")) {
                notes.add("The empty bucket remains in its original Dispenser slot");
                notes.add("The crafted result needs separate output space");
            }
            if (recipe.id().equals("craft_heavy_cream"))
                notes.add("Crafting ingredient only; cannot be thrown");
            if (recipe.id().equals("craft_rag") || recipe.id().equals("craft_bandage") ||
                    recipe.id().equals("craft_splint")) {
                notes.add("Right-click air with the supply in your main hand");
                notes.add(recipe.id().equals("craft_bandage") ? "Restores up to four hearts" : "Restores up to two hearts");
                if (!recipe.id().equals("craft_splint")) notes.add("Also extinguishes ordinary burning");
                notes.add("Consumes one only when treatment has a benefit");
            }
            if (recipe.id().equals("craft_portable_crafter")) {
                notes.add("Right-click the air with the authentic crafter in your main hand");
                notes.add("Opens a normal Minecraft crafting table; no electricity");
                notes.add("Cannot be placed as a decorative head");
            }
            if (recipe.id().equals("craft_magic_sugar")) {
                notes.add("Eat by holding use; grants Speed V for 30 seconds");
                notes.add("Can be eaten at full hunger; restores no hunger or saturation");
            }
            if (recipe.id().equals("craft_monster_jerky")) {
                notes.add("Eat normally, even at full hunger");
                notes.add("Removes Hunger and grants Saturation I for 5 ticks");
                notes.add("No vanilla rotten-flesh Hunger chance");
            } else if (recipe.id().endsWith("_jerky")) {
                notes.add("Eat normally, even at full hunger");
                notes.add("Normal cooked-meat hunger points; fills saturation up to current hunger");
                if (recipe.id().equals("craft_fish_jerky")) notes.add("Uses cooked cod");
            }
            if (recipe.id().equals("craft_fortune_cookie")) {
                notes.add("Eat normally to receive one random fortune message");
                notes.add("Normal cookie nutrition; no material or XP reward");
            }
            if (recipe.id().equals("craft_kelp_cookie")) {
                notes.add("Normal vanilla cookie nutrition and consumption");
            }
            if (recipe.id().equals("craft_christmas_cookie")) {
                notes.add("Festive food with normal vanilla cookie nutrition");
                notes.add("Also a native ingredient for future Christmas rituals");
            }
            SlimeworksRecipePage preview = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                    recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    notes));
            preview.setStationPage(workbenchPage);
            utilityCrafting.addPage(recipe.output(), preview);
            utilityPages.put(recipe.id(), preview);
        }
        if (rainbowShapes != null)
            utilityCrafting.addPage(Material.STONE_STAIRS, rainbowShapes);
        java.util.Map<String, SlimeworksRecipePage> lumpPages = new java.util.LinkedHashMap<>();
        for (var recipe : LumpRecipes.upgrades(items)) {
            SlimeworksRecipePage entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                    recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Place four matching native lumps in the top-left 2x2 square",
                            "Leave the other five slots empty",
                            "Click the Crafting Table above the Dispenser",
                            "Immediate; one result, deterministic, no electricity",
                            "Recycle higher tiers at the Grind Stone")));
            entry.setStationPage(workbenchPage);
            lumpCrafting.addPage(recipe.output(), entry);
            lumpPages.put(recipe.id(), entry);
        }
        org.bukkit.inventory.ItemStack[] golemInput = new org.bukkit.inventory.ItemStack[9];
        golemInput[4] = org.bukkit.inventory.ItemStack.of(Material.IRON_GOLEM_SPAWN_EGG);
        SlimeworksRecipePage basicBoardPage = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "obtain_basic_circuit_board"), "Basic Circuit Board — Mob Drop",
                RecipeViewLayout.Style.SPECIAL, Material.IRON_GOLEM_SPAWN_EGG, "Player-credited Iron Golem kill",
                golemInput, new org.bukkit.inventory.ItemStack[]{items.basicCircuitBoard()},
                java.util.List.of("The spawn egg icon represents an Iron Golem; it is NOT a crafting ingredient",
                        "Kill an Iron Golem as a player",
                        "Configured drop chance: " + BasicCircuitBoardDrops.configuredPercent(plugin) + "%",
                        "At most one native Basic Circuit Board is added per eligible death",
                        "Non-player deaths do not roll for this drop")));
        org.bukkit.inventory.ItemStack[] barterInput = new org.bukkit.inventory.ItemStack[9];
        barterInput[4] = org.bukkit.inventory.ItemStack.of(Material.GOLD_INGOT);
        SlimeworksRecipePage gooPage = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "obtain_strange_nether_goo"), "Strange Nether Goo — Barter",
                RecipeViewLayout.Style.SPECIAL, Material.PIGLIN_SPAWN_EGG, "Piglin bartering",
                barterInput, new org.bukkit.inventory.ItemStack[]{items.strangeNetherGoo()},
                java.util.List.of("Complete a normal barter using one plain Gold Ingot",
                        "Configured bonus chance: " + StrangeNetherGooBarter.configuredPercent(plugin) + "%",
                        "One native Goo may be added; ordinary barter loot is preserved",
                        "Cancelled, empty, modified-input or oversized barters do not roll",
                        "Normal piglin barter timing; no machine or electricity",
                        "Future Villagers Rune ingredient; that rune is not implemented yet")));
        chunkRecipe.setStationPage(workbenchPage);
        GuidePage outputChestPage = new OutputChestGuidePage(utilityPages.get("craft_output_chest"));
        goldPanPage.setStationPage(workbenchPage);
        netherPanPage.setStationPage(workbenchPage);

        // Native washer: one sifted ore gives ONE of nine equally likely dusts.
        org.bukkit.inventory.ItemStack[] oreInputs = new org.bukkit.inventory.ItemStack[9];
        oreInputs[4] = items.siftedOre();
        org.bukkit.inventory.ItemStack[] dustResults = new org.bukkit.inventory.ItemStack[9];
        for (MetalResource metal : MetalResource.values()) {
            dustResults[metal.ordinal()] = items.dust(metal);
        }
        SlimeworksRecipePage oreRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "ore_washer_recipe"), "Ore Washer — Sifted Ore to Metal Dust",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.CAULDRON, "Ore Washer",
                oreInputs, dustResults, java.util.List.of(
                        "1. Cauldron at bottom, wooden Fence in center, Dispenser on TOP",
                        "2. Place authentic Sifted Ore into upper Dispenser",
                        "3. Close inventory and RIGHT-CLICK the central Fence",
                        "4. ONE random dust is produced per Sifted Ore",
                        "5. All nine dusts equally likely; output must fit ANY of them",
                        "6. Output Chest next to Dispenser collects the result"
                )));
        org.bukkit.inventory.ItemStack[] saltInputs = new org.bukkit.inventory.ItemStack[9];
        saltInputs[4] = org.bukkit.inventory.ItemStack.of(Material.SAND, 2);
        SlimeworksRecipePage saltRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "wash_salt"), "Salt — Ore Washer",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.CAULDRON, "Ore Washer",
                saltInputs, new org.bukkit.inventory.ItemStack[]{items.salt()},
                java.util.List.of(
                        "Put 2 plain Sand anywhere in the Dispenser (split stacks allowed)",
                        "Right-click the wooden Fence; produces 1 Salt",
                        "Manual, immediate processing; no electrical energy",
                        "100% Salt; Sifted Ore takes priority when present",
                        "Adjacent native Output Chest receives the result"
                )));
        org.bukkit.inventory.ItemStack[] pulverizedInputs = new org.bukkit.inventory.ItemStack[9];
        pulverizedInputs[4] = items.pulverizedOre();
        SlimeworksRecipePage pureOreRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "wash_pulverized_ore"), "Pure Ore Cluster — Ore Washer",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.CAULDRON, "Ore Washer",
                pulverizedInputs, new org.bukkit.inventory.ItemStack[]{items.pureOreCluster()},
                java.util.List.of("Put one native Pulverized Ore into the upper Dispenser",
                        "Right-click the wooden Fence; produces one Pure Ore Cluster",
                        "Sifted Ore and complete Salt recipes take priority",
                        "Immediate, deterministic, no electricity",
                        "Full output destination consumes nothing")));
        GuidePage washerInfo = new OreWasherGuidePage(oreRecipe, saltRecipe, pureOreRecipe);
        pureOreRecipe.setStationPage(washerInfo);
        oreRecipe.setStationPage(washerInfo);
        saltRecipe.setStationPage(washerInfo);

        org.bukkit.inventory.ItemStack[] solderInputs = new org.bukkit.inventory.ItemStack[9];
        solderInputs[3] = items.dust(MetalResource.LEAD);
        solderInputs[4] = items.dust(MetalResource.TIN);
        solderInputs[5] = items.ingot(MetalResource.LEAD);
        SlimeworksRecipePage solderRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_solder"), "Solder Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                solderInputs, new org.bukkit.inventory.ItemStack[]{items.solder()},
                java.util.List.of(
                        "Load 1 Lead Dust, 1 Tin Dust and 1 Lead Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Solder recipe takes priority over other alloys and single-dust smelting",
                        "Incomplete alloy inputs may be smelted as ordinary dusts",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] bronzeInputs = new org.bukkit.inventory.ItemStack[9];
        bronzeInputs[3] = items.dust(MetalResource.COPPER);
        bronzeInputs[4] = items.dust(MetalResource.TIN);
        bronzeInputs[5] = items.ingot(MetalResource.COPPER);
        SlimeworksRecipePage bronzeRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_bronze"), "Bronze Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                bronzeInputs, new org.bukkit.inventory.ItemStack[]{items.bronze()},
                java.util.List.of(
                        "Load 1 Copper Dust, 1 Tin Dust and 1 Copper Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Bronze takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] brassInputs = new org.bukkit.inventory.ItemStack[9];
        brassInputs[3] = items.dust(MetalResource.COPPER);
        brassInputs[4] = items.dust(MetalResource.ZINC);
        brassInputs[5] = items.ingot(MetalResource.COPPER);
        SlimeworksRecipePage brassRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_brass"), "Brass Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                brassInputs, new org.bukkit.inventory.ItemStack[]{items.brass()},
                java.util.List.of(
                        "Load 1 Copper Dust, 1 Zinc Dust and 1 Copper Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Brass takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] duraluminInputs = new org.bukkit.inventory.ItemStack[9];
        duraluminInputs[3] = items.dust(MetalResource.ALUMINUM);
        duraluminInputs[4] = items.dust(MetalResource.COPPER);
        duraluminInputs[5] = items.ingot(MetalResource.ALUMINUM);
        SlimeworksRecipePage duraluminRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_duralumin"), "Duralumin Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                duraluminInputs, new org.bukkit.inventory.ItemStack[]{items.duralumin()},
                java.util.List.of(
                        "Load 1 Aluminum Dust, 1 Copper Dust and 1 Aluminum Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Duralumin takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] billonInputs = new org.bukkit.inventory.ItemStack[9];
        billonInputs[3] = items.dust(MetalResource.SILVER);
        billonInputs[4] = items.dust(MetalResource.COPPER);
        billonInputs[5] = items.ingot(MetalResource.SILVER);
        SlimeworksRecipePage billonRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_billon"), "Billon Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                billonInputs, new org.bukkit.inventory.ItemStack[]{items.billon()},
                java.util.List.of(
                        "Load 1 Silver Dust, 1 Copper Dust and 1 Silver Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Billon takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] aluminumBrassInputs = new org.bukkit.inventory.ItemStack[9];
        aluminumBrassInputs[3] = items.dust(MetalResource.ALUMINUM);
        aluminumBrassInputs[4] = items.brass();
        aluminumBrassInputs[5] = items.ingot(MetalResource.ALUMINUM);
        SlimeworksRecipePage aluminumBrassRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_aluminum_brass"), "Aluminum Brass Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                aluminumBrassInputs, new org.bukkit.inventory.ItemStack[]{items.aluminumBrass()},
                java.util.List.of(
                        "Load 1 Aluminum Dust, 1 Brass Ingot and 1 Aluminum Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Aluminum Brass takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] aluminumBronzeInputs = new org.bukkit.inventory.ItemStack[9];
        aluminumBronzeInputs[3] = items.dust(MetalResource.ALUMINUM);
        aluminumBronzeInputs[4] = items.bronze();
        aluminumBronzeInputs[5] = items.ingot(MetalResource.ALUMINUM);
        SlimeworksRecipePage aluminumBronzeRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_aluminum_bronze"), "Aluminum Bronze Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                aluminumBronzeInputs, new org.bukkit.inventory.ItemStack[]{items.aluminumBronze()},
                java.util.List.of(
                        "Load 1 Aluminum Dust, 1 Bronze Ingot and 1 Aluminum Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Aluminum Bronze takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] corinthianInputs = new org.bukkit.inventory.ItemStack[9];
        corinthianInputs[1] = items.dust(MetalResource.SILVER);
        corinthianInputs[3] = items.dust(MetalResource.GOLD);
        corinthianInputs[5] = items.dust(MetalResource.COPPER);
        corinthianInputs[7] = items.bronze();
        SlimeworksRecipePage corinthianRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_corinthian_bronze"), "Corinthian Bronze Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                corinthianInputs, new org.bukkit.inventory.ItemStack[]{items.corinthianBronze()},
                java.util.List.of(
                        "Load 1 Silver Dust, 1 Gold Dust, 1 Copper Dust and 1 Bronze Ingot in any slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Corinthian Bronze takes priority over single-dust smelting",
                        "Complete alloys are tried in the order shown in Alloys",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks the recipe without consuming inputs"
                )));
        org.bukkit.inventory.ItemStack[] steelInputs = new org.bukkit.inventory.ItemStack[9];
        steelInputs[3] = items.dust(MetalResource.IRON);
        steelInputs[4] = items.carbon();
        steelInputs[5] = items.ingot(MetalResource.IRON);
        SlimeworksRecipePage steelRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_steel"), "Steel Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                steelInputs, new org.bukkit.inventory.ItemStack[]{items.steel()},
                java.util.List.of(
                        "Load 1 native Iron Dust, 1 native Carbon and 1 plain Iron Ingot",
                        "Ingredients may be in any Dispenser slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete alloys take priority over individual dusts",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks processing without consuming ingredients"
                )));
        org.bukkit.inventory.ItemStack[] damascusInputs = new org.bukkit.inventory.ItemStack[9];
        damascusInputs[1] = items.steel();
        damascusInputs[3] = items.dust(MetalResource.IRON);
        damascusInputs[4] = items.carbon();
        damascusInputs[5] = items.ingot(MetalResource.IRON);
        SlimeworksRecipePage damascusRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_damascus_steel"), "Damascus Steel Ingot — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                damascusInputs, new org.bukkit.inventory.ItemStack[]{items.damascusSteel()},
                java.util.List.of(
                        "Load 1 native Steel Ingot, 1 native Iron Dust, 1 native Carbon and 1 plain Iron Ingot",
                        "Ingredients may be in any Dispenser slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete Damascus Steel takes priority over basic Steel",
                        "Manual, immediate processing; 100% output, no electricity",
                        "A full Output Chest blocks processing without consuming ingredients"
                )));
        // Reuse the same catalogs from Resources and the machine page. The
        // multiblock diagram no longer needs one slot per new alloy.
        NamedPage alloys = page("resources_alloys", "Alloys — Smeltery");
        NamedPage metalIngots = page("resources_ingots", "Ingots — Smeltery");
        org.bukkit.inventory.ItemStack[] rawInputs = new org.bukkit.inventory.ItemStack[9];
        rawInputs[3] = items.syntheticDiamond();
        rawInputs[4] = items.carbonChunk();
        rawInputs[5] = org.bukkit.inventory.ItemStack.of(Material.GLASS_PANE);
        SlimeworksRecipePage rawRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "smelt_raw_carbonado"), "Raw Carbonado — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                rawInputs, new org.bukkit.inventory.ItemStack[]{items.rawCarbonado()},
                java.util.List.of("Load one Synthetic Diamond, one Carbon Chunk and one plain Glass Pane",
                        "Vanilla diamonds are not Synthetic Diamond",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete recipes take priority over ordinary dusts",
                        "Manual, immediate, 100% output; no electrical energy",
                        "Full output destination blocks without ingredient loss")));
        NamedPage specialSmelting = page("smeltery_materials", "Smeltery — Special Materials");
        GuidePage smelteryInfo = new SmelteryGuidePage(metalIngots, alloys, rawRecipe, specialSmelting);
        rawRecipe.setStationPage(smelteryInfo);
        solderRecipe.setStationPage(smelteryInfo);
        bronzeRecipe.setStationPage(smelteryInfo);
        brassRecipe.setStationPage(smelteryInfo);
        duraluminRecipe.setStationPage(smelteryInfo);
        billonRecipe.setStationPage(smelteryInfo);
        aluminumBrassRecipe.setStationPage(smelteryInfo);
        aluminumBronzeRecipe.setStationPage(smelteryInfo);
        corinthianRecipe.setStationPage(smelteryInfo);
        steelRecipe.setStationPage(smelteryInfo);
        damascusRecipe.setStationPage(smelteryInfo);
        alloys.addPage(items.solder(), solderRecipe);
        alloys.addPage(items.bronze(), bronzeRecipe);
        alloys.addPage(items.brass(), brassRecipe);
        alloys.addPage(items.duralumin(), duraluminRecipe);
        alloys.addPage(items.billon(), billonRecipe);
        alloys.addPage(items.aluminumBrass(), aluminumBrassRecipe);
        alloys.addPage(items.aluminumBronze(), aluminumBronzeRecipe);
        alloys.addPage(items.corinthianBronze(), corinthianRecipe);
        alloys.addPage(items.damascusSteel(), damascusRecipe);
        alloys.addPage(items.steel(), steelRecipe);
        addSmelteryRecipe(alloys, smelteryInfo, "smelt_hardened_metal", "Hardened Metal",
                items.hardenedMetal(), "Load one each of Damascus Steel, Duralumin, Compressed Carbon and Aluminum Bronze",
                items.damascusSteel(), items.duralumin(), items.compressedCarbon(), items.aluminumBronze());
        addSmelteryRecipe(alloys, smelteryInfo, "smelt_reinforced_alloy", "Reinforced Alloy Ingot",
                items.reinforcedAlloy(), "Load Damascus Steel, Hardened Metal, Corinthian Bronze, Solder, Billon and 24-Carat Gold",
                items.damascusSteel(), items.hardenedMetal(), items.corinthianBronze(),
                items.solder(), items.billon(), items.gold(24));
        NamedPage metalDusts = page("resources_dusts", "Dusts — Ore Washer");
        for (MetalResource metal : MetalResource.values()) {
            org.bukkit.inventory.ItemStack[] smeltInputs = new org.bukkit.inventory.ItemStack[9];
            smeltInputs[4] = items.dust(metal);
            String metalName = metal.name().substring(0, 1) + metal.name().substring(1).toLowerCase(java.util.Locale.ROOT);
            String resultName = metal == MetalResource.GOLD ? "4-Carat Gold" : metalName + " Ingot";
            SlimeworksRecipePage smeltRecipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, "smelt_" + metal.name().toLowerCase(java.util.Locale.ROOT)),
                    "Smeltery — " + metalName + " Dust to " + resultName,
                    RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                    smeltInputs, new org.bukkit.inventory.ItemStack[]{items.ingot(metal)},
                    java.util.List.of(
                            "1. Place an authentic " + metalName + " Dust into the Dispenser",
                            "2. Build Nether Brick Fence ABOVE that Dispenser",
                            "3. Set Nether Bricks on the two opposite sides",
                            "4. Maintain FIRE directly below the Dispenser",
                            "5. RIGHT-CLICK the Nether Brick Fence",
                            "6. Receive one " + resultName,
                            "7. An adjacent native Output Chest receives the result",
                            "Manual, immediate; 100% output, no electricity",
                            "Complete alloy recipes take priority over single-dust smelting"
                    )));
            smeltRecipe.setStationPage(smelteryInfo);
            metalDusts.addPage(items.dust(metal), oreRecipe);
            metalIngots.addPage(items.ingot(metal), smeltRecipe);
        }

        java.util.Map<String, SlimeworksRecipePage> supplementalPages = new java.util.HashMap<>();
        for (SupplementalSmelteryRecipes.Recipe recipe : SupplementalSmelteryRecipes.catalog(items)) {
            NamedPage destination = recipe.group() == SupplementalSmelteryRecipes.Group.ALLOY ? alloys : specialSmelting;
            SlimeworksRecipePage entry = addSmelteryRecipe(destination, smelteryInfo, recipe.id(),
                    recipe.title(), recipe.output(), recipe.description(),
                    recipe.inputs().toArray(org.bukkit.inventory.ItemStack[]::new));
            supplementalPages.put(recipe.id(), entry);
        }

        NamedPage refinedGold = page("resources_refined_gold", "Gold Refining — 6 to 24 Carat");
        for (int carat = 4; carat < 24; carat += 2) {
            addSmelteryRecipe(refinedGold, smelteryInfo, "refine_gold_" + (carat + 2) + "k",
                    "Gold Ingot (" + (carat + 2) + "-Carat)", items.gold(carat + 2),
                    "Load one native " + carat + "-Carat Gold Ingot and one Gold Dust",
                    items.gold(carat), items.dust(MetalResource.GOLD));
        }
        metalIngots.addPage(items.gold(24), refinedGold);

        // One shared processing catalog from Resources and the multiblock.
        NamedPage carbonRecipes = page("resources_carbon", "Compressor Recipes");
        GuidePage compressorInfo = new CompressorGuidePage(carbonRecipes);
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_coal_blocks",
                "Coal Blocks to Carbon", org.bukkit.inventory.ItemStack.of(Material.COAL_BLOCK, 8),
                quantity(items.carbon(), 9));
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_charcoal",
                "Charcoal to Coal", org.bukkit.inventory.ItemStack.of(Material.CHARCOAL, 4),
                org.bukkit.inventory.ItemStack.of(Material.COAL));
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_coal",
                "Coal to Carbon", org.bukkit.inventory.ItemStack.of(Material.COAL, 8), items.carbon());
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_carbon",
                "Carbon to Compressed Carbon", quantity(items.carbon(), 4), items.compressedCarbon());
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_steel",
                "Steel Ingot to Steel Plate", quantity(items.steel(), 8), items.steelPlate());
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_reinforced_alloy",
                "Reinforced Alloy to Reinforced Plate", quantity(items.reinforcedAlloy(), 8), items.reinforcedPlate());
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_stone_chunk",
                "Stone Chunks to Cobblestone", quantity(items.stoneChunk(), 4), org.bukkit.inventory.ItemStack.of(Material.COBBLESTONE));
        addCompressionRecipe(carbonRecipes, compressorInfo, "compress_flint",
                "Flint to Cobblestone", org.bukkit.inventory.ItemStack.of(Material.FLINT, 8),
                org.bukkit.inventory.ItemStack.of(Material.COBBLESTONE));

        NamedPage crystals = page("resources_crystals", "Carbon Chunk and Crystals");
        NamedPage pressureRecipes = page("pressure_recipes", "Pressure Chamber Recipes");
        GuidePage pressureInfo = new PressureChamberGuidePage(pressureRecipes);
        SlimeworksRecipePage diamondRecipe = pressureRecipe("press_diamond", "Synthetic Diamond",
                items.carbonChunk(), items.syntheticDiamond(), pressureInfo);
        SlimeworksRecipePage carbonadoRecipe = pressureRecipe("press_carbonado", "Carbonado",
                items.rawCarbonado(), items.carbonado(), pressureInfo);
        pressureRecipes.addPage(items.syntheticDiamond(), diamondRecipe);
        pressureRecipes.addPage(items.carbonado(), carbonadoRecipe);
        crystals.addPage(items.carbonChunk(), chunkRecipe);
        crystals.addPage(items.syntheticDiamond(), diamondRecipe);
        crystals.addPage(items.rawCarbonado(), rawRecipe);
        crystals.addPage(items.carbonado(), carbonadoRecipe);
        crystals.addPage(items.syntheticSapphire(), supplementalPages.get("smelt_synthetic_sapphire"));
        crystals.addPage(items.syntheticEmerald(), supplementalPages.get("smelt_synthetic_emerald"));

        NamedPage crusherCatalog = page("crusher_recipes", "Ore Crusher Recipes");
        GuidePage crusherInfo = new OreCrusherGuidePage(crusherCatalog);
        NamedPage oreProcessing = page("resources_ore_processing", "Crushed Ore and Minerals");
        java.util.Map<String, SlimeworksRecipePage> crusherPages = new java.util.HashMap<>();
        for (OreCrusherRecipes.Group type : OreCrusherRecipes.Group.values()) {
            NamedPage sub = page("crusher_" + type.name().toLowerCase(java.util.Locale.ROOT), type.title());
            crusherCatalog.addPage(type.icon(), sub);
            for (OreCrusherRecipes.Recipe recipe : OreCrusherRecipes.catalog(items)) {
                if (recipe.group() != type) continue;
                org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
                inputs[4] = recipe.input();
                SlimeworksRecipePage entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                        new NamespacedKey(plugin, recipe.id()), recipe.title() + " — Ore Crusher",
                        RecipeViewLayout.Style.MACHINE_PROCESSING, Material.IRON_BARS, "Ore Crusher",
                        inputs, new org.bukkit.inventory.ItemStack[]{recipe.output()},
                        java.util.List.of("Place the displayed input quantity in any Dispenser slots",
                                "Right-click the Nether Brick Fence above the upward-facing Dispenser",
                                "Complete recipes are chosen by input slot order, then catalog order",
                                "Immediate; deterministic output, no electricity",
                                "A full destination blocks processing without consuming ingredients")));
                entry.setStationPage(crusherInfo);
                sub.addPage(recipe.output(), entry);
                crusherPages.put(recipe.id(), entry);
            }
        }
        oreProcessing.addPage(items.crushedOre(), crusherPages.get("crush_sifted_ore"));
        oreProcessing.addPage(items.pulverizedOre(), crusherPages.get("crush_crushed_ore"));
        oreProcessing.addPage(items.pureOreCluster(), pureOreRecipe);
        oreProcessing.addPage(items.tinyUranium(), crusherPages.get("crush_pure_ore_cluster"));
        oreProcessing.addPage(items.sulfate(), crusherPages.get("crush_magma_block"));
        oreProcessing.addPage(Material.NETHERRACK, crusherPages.get("crush_netherrack"));
        oreProcessing.addPage(items.silicon(), supplementalPages.get("smelt_silicon"));

        NamedPage grindingCatalog = page("grind_stone_recipes", "Grind Stone Recipes");
        GuidePage grindStoneInfo = new GrindStoneGuidePage(grindingCatalog);
        java.util.Map<String, SlimeworksRecipePage> grindingPages = new java.util.HashMap<>();
        java.util.Map<GrindStoneRecipes.Group, NamedPage> grindingGroups =
                new java.util.EnumMap<>(GrindStoneRecipes.Group.class);
        grindingGroups.put(GrindStoneRecipes.Group.ORIGINAL, grindingCatalog);
        for (GrindStoneRecipes.Recipe recipe : GrindStoneRecipes.catalog(items)) {
            NamedPage destination = grindingGroups.computeIfAbsent(recipe.group(), group -> {
                NamedPage created = page("grind_variants_" + group.name().toLowerCase(java.util.Locale.ROOT), group.title());
                grindingCatalog.addPage(group.icon(), created);
                return created;
            });
            org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
            inputs[4] = recipe.input();
            SlimeworksRecipePage entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title() + " — Grind Stone",
                    RecipeViewLayout.Style.MACHINE_PROCESSING, Material.OAK_FENCE, "Grind Stone",
                    inputs, new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Put the displayed quantity in any Dispenser slots",
                            "Right-click the wooden Fence above an upward-facing Dispenser",
                            "Complete recipes are chosen in input material slot order",
                            "Immediate; deterministic output, no electricity",
                            "A full destination blocks processing without consuming ingredients")));
            entry.setStationPage(grindStoneInfo);
            destination.addPage(recipe.input(), entry);
            grindingPages.put(recipe.id(), entry);
        }

        NamedPage juicerCatalog = page("juicer_recipes", "Juicer Recipes");
        GuidePage juicerInfo = new JuicerGuidePage(juicerCatalog);
        var juicePages = new java.util.EnumMap<JuiceRecipes, SlimeworksRecipePage>(JuiceRecipes.class);
        for (JuiceRecipes juice : JuiceRecipes.values()) {
            org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
            inputs[4] = juice.ingredient();
            var entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, "juice_" + juice.id()), juice.title(),
                    RecipeViewLayout.Style.MACHINE_PROCESSING, Material.GLASS_BOTTLE, "Juicer",
                    inputs, new org.bukkit.inventory.ItemStack[]{items.juice(juice)},
                    java.util.List.of("Load one plain ingredient in any Dispenser slot; no bottle required",
                            "Right-click the Nether Brick Fence; instant, guaranteed, no energy",
                            juice.golden() ? "Absorption I for 20 seconds" : "Restores 6 hunger points",
                            "Returns an empty glass bottle after drinking",
                            "A full destination blocks processing without consuming ingredients")));
            entry.setStationPage(juicerInfo);
            juicerCatalog.addPage(items.juice(juice), entry);
            juicePages.put(juice, entry);
        }

        NamedPage tableSawRecipes = page("table_saw_recipes", "Table Saw Recipes");
        GuidePage tableSawInfo = new TableSawGuidePage(tableSawRecipes);
        // Each family has a small catalog, rather than one oversized page.
        java.util.Map<String, NamedPage> woodGroups = new java.util.LinkedHashMap<>();
        for (TableSawRecipes.Recipe recipe : TableSawRecipes.catalog()) {
            NamedPage family = woodGroups.computeIfAbsent(recipe.family(), name -> {
                NamedPage created = page("saw_family_" + name, TableSawRecipes.displayName(name));
                tableSawRecipes.addPage(Material.valueOf(name.toUpperCase(java.util.Locale.ROOT) + "_PLANKS"), created);
                return created;
            });
            org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
            inputs[4] = recipe.input();
            SlimeworksRecipePage entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.MACHINE_PROCESSING, Material.STONECUTTER, "Table Saw",
                    inputs, new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Hold one displayed plain input in your main hand",
                            "Right-click the Stonecutter in the Table Saw structure",
                            "Consumes exactly one item per successful click",
                            "An adjacent native Output Chest receives the result; otherwise your inventory",
                            "If the destination is full, nothing is consumed")));
            entry.setStationPage(tableSawInfo);
            family.addPage(recipe.input(), entry);
        }

        NamedPage panningCatalog = page("panning_recipes", "Panning — Gravel and Soul Sand");
        GuidePage panningInfo = new PanningGuidePage(panningCatalog);
        for (Material input : java.util.List.of(Material.GRAVEL, Material.SOUL_SAND)) {
            org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
            inputs[4] = org.bukkit.inventory.ItemStack.of(input);
            var outcomes = PanningRecipes.outcomes(items, input);
            var results = outcomes.stream().map(PanningRecipes.Outcome::item)
                    .toArray(org.bukkit.inventory.ItemStack[]::new);
            var notes = new java.util.ArrayList<String>();
            notes.add("Hold one plain " + TableSawRecipes.displayName(input.getKey().getKey()) + " in main hand");
            notes.add("Right-click any wooden Trapdoor above a Cauldron");
            notes.add("Exactly one random result per click; room required for every possible result");
            notes.add("An adjacent native Output Chest receives the result; otherwise player storage");
            for (var outcome : outcomes) {
                String resultName = outcome.item().isSimilar(items.siftedOre()) ? "Sifted Ore" :
                        TableSawRecipes.displayName(outcome.item().getType().getKey().getKey());
                notes.add(resultName + ": " + outcome.percent() + "%");
            }
            SlimeworksRecipePage entry = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, "pan_" + input.getKey().getKey()),
                    "Pan " + TableSawRecipes.displayName(input.getKey().getKey()),
                    RecipeViewLayout.Style.MACHINE_PROCESSING, Material.CAULDRON, "Automated Panning Machine",
                    inputs, results, notes));
            entry.setStationPage(panningInfo);
            panningCatalog.addPage(input, entry);
        }

        NamedPage armorCatalog = page("armor_forge_recipes", "Armor Forge Recipes");
        GuidePage armorForgeInfo = new ArmorForgeGuidePage(armorCatalog);
        java.util.Map<ArmorForgeRecipes.Family, NamedPage> armorGroups =
                new java.util.EnumMap<>(ArmorForgeRecipes.Family.class);
        for (var entry : ArmorForgeRecipes.catalog(items)) {
            var recipe = entry.recipe();
            NamedPage set = armorGroups.computeIfAbsent(entry.family(), family -> {
                NamedPage created = page("armor_set_" + family.id(), family.title() + " Armor");
                armorCatalog.addPage(items.armor(family, ArmorForgeRecipes.Piece.CHESTPLATE), created);
                return created;
            });
            SlimeworksRecipePage preview = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.ANVIL, "Armor Forge",
                    recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    java.util.List.of("Place authentic ingredients in the exact armor pattern shown",
                            "Right-click an undamaged Anvil above an upward-facing Dispenser",
                            "One armor piece per click; remove finished unstackable armor before repeating",
                            entry.family().enchantmentDescription(),
                            "Adjacent native Output Chest receives the result; blocked output consumes nothing")));
            preview.setStationPage(armorForgeInfo);
            set.addPage(recipe.output(), preview);
        }

        NamedPage magicWorkbenchCatalog = page("magic_workbench_recipes", "Magic Workbench Recipes");
        GuidePage magicWorkbenchInfo = new MagicWorkbenchGuidePage(magicWorkbenchCatalog);
        java.util.Map<String, SlimeworksRecipePage> magicWorkbenchPages = new java.util.LinkedHashMap<>();
        var magicSource = new java.util.ArrayList<>(MagicWorkbenchRecipes.catalog(items));
        magicSource.add(VampireBladeRecipes.recipe(items));
        magicSource.addAll(SoulboundEquipmentRecipes.catalog(items));
        for (var recipe : magicSource) {
            var notes = new java.util.ArrayList<>(java.util.List.of("Load the exact 3x3 grid into the adjacent Dispenser",
                            "Bookshelf, Crafting Table and Dispenser in one horizontal line",
                            "Right-click the central Crafting Table",
                            "Produces " + recipe.output().getAmount() + " per click",
                            "A vertical Enhanced Crafting Table takes priority; keep only one valid horizontal orientation",
                            "A native Output Chest next to the Dispenser collects results; blocked output consumes nothing"));
            if (recipe.id().startsWith("craft_soulbound_")) {
                notes.add("Two genuine Essence of Afterlife around one plain vanilla item");
                notes.add("Native item remains Soulbound after death; no separate tick handler");
                notes.add("Unenchanted base item uses regular vanilla combat, mining or armor");
                notes.add("Vanilla repair must preserve its registered Rebar identity");
            }
            if (recipe.id().equals("craft_blade_of_vampires")) {
                notes.add("Golden Sword: Fire Aspect II, Sharpness II, Unbreaking IV");
                notes.add("45% chance to heal up to two Hearts on direct eligible melee");
                notes.add("Cancelled attacks or healing proposals grant no recovery");
                notes.add("Requires research, permission and authentic native blade");
            }
            if (recipe.id().equals("craft_diet_cookie")) {
                notes.add("Eat normally, even at full hunger; grants Levitation I for 3 seconds");
                notes.add("Normal cookie nutrition; beware falling after the effect ends");
                notes.add("Requires an authentic Elytra Scale from the Ancient Altar");
            }
            if (recipe.id().equals("craft_staff_elemental")) {
                notes.add("Crafting component for elemental staff upgrades");
                notes.add("The base staff has no active magical effect");
            }
            if (recipe.id().equals("craft_staff_elemental_water")) {
                notes.add("Main-hand right-click air when allowed, or plain stone, cobblestone, dirt or grass block");
                notes.add("Extinguishes existing fire; reusable, no fire resistance or effect on others");
                notes.add("Requires permission and an authentic staff");
            }
            if (recipe.id().equals("craft_staff_elemental_wind")) {
                notes.add("Main-hand right-click air if allowed, or plain stone, cobblestone, dirt or grass block");
                notes.add("Launches in your look direction for one food point; half-second cooldown");
                notes.add("Normal fall damage; denied interactions and empty hunger do not launch");
            }
            if (recipe.id().equals("craft_staff_elemental_fire")) {
                notes.add("Built-in Fire Aspect V; ordinary Minecraft melee combat");
                notes.add("No right-click projectile or custom ignition handler");
            }
            if (recipe.id().equals("craft_angel_talisman")) {
                notes.add("Carry in your inventory; 75% chance to negate ordinary fall damage");
                notes.add("Reusable; additional copies do not increase the chance");
            }
            if (recipe.id().equals("craft_ender_angel_talisman")) {
                notes.add("Carry in your inventory or Ender Chest; 75% chance to negate fall damage");
                notes.add("Reusable; does not stack its effect with other Angel Talismans");
            }
            if (recipe.id().equals("craft_fire_talisman") || recipe.id().equals("craft_ender_fire_talisman")) {
                notes.add(recipe.id().equals("craft_fire_talisman") ? "Carry in your inventory or offhand" :
                        "Carry in your inventory, offhand or Ender Chest");
                notes.add("Consumes one when burning damage triggers Fire Resistance I for 3 minutes");
                notes.add("Does not spend another while Fire Resistance is already active");
            }
            if (recipe.id().equals("craft_water_talisman") || recipe.id().equals("craft_ender_water_talisman") ||
                    recipe.id().equals("craft_lava_talisman") || recipe.id().equals("craft_ender_lava_talisman")) {
                boolean ender = recipe.id().startsWith("craft_ender_");
                boolean water = recipe.id().contains("water_talisman");
                notes.add(ender ? "Carry in your inventory, offhand or Ender Chest" : "Carry in your inventory or offhand");
                notes.add(water ? "Drowning damage consumes one for Water Breathing I (3 minutes)" :
                        "Lava damage consumes one for Fire Resistance I (3 minutes)");
                notes.add("Does not spend another while the matching potion effect is active");
                if (!ender) notes.add("The empty bucket remains in its original Dispenser slot");
            }
            if (recipe.id().equals("craft_warrior_talisman") || recipe.id().equals("craft_ender_warrior_talisman") ||
                    recipe.id().equals("craft_knight_talisman") || recipe.id().equals("craft_ender_knight_talisman")) {
                boolean ender = recipe.id().startsWith("craft_ender_");
                boolean warrior = recipe.id().contains("warrior_talisman");
                notes.add(ender ? "Carry in your inventory, offhand or Ender Chest" : "Carry in your inventory or offhand");
                notes.add(warrior ? "A combat hit consumes one for Strength III (3 minutes)" :
                        "A combat hit has a 30% chance to consume one for Regeneration IV (5 seconds)");
                notes.add("Does not cancel the hit or spend another while the matching effect is active");
            }
            if (recipe.id().equals("craft_traveller_talisman") || recipe.id().equals("craft_ender_traveller_talisman")) {
                notes.add(recipe.id().startsWith("craft_ender_") ? "Carry in inventory, offhand or Ender Chest" :
                        "Carry in inventory or offhand");
                notes.add("60% chance of Speed I for 3 minutes when starting to sprint");
                notes.add("Reusable; one roll per start, no replacement of an existing Speed effect");
            }
            if (recipe.id().equals("craft_anvil_talisman") || recipe.id().equals("craft_ender_anvil_talisman")) {
                notes.add(recipe.id().startsWith("craft_ender_") ? "Carry in inventory, offhand or Ender Chest" :
                        "Carry in inventory or offhand");
                notes.add("Experimental: consumes one to repair a uniquely held supported vanilla tool before it breaks");
                notes.add("Explicit permission and research required; ambiguous or unsupported tools are not repaired");
            }
            if (recipe.id().equals("craft_magician_talisman") || recipe.id().equals("craft_ender_magician_talisman") ||
                    recipe.id().equals("craft_wise_talisman") || recipe.id().equals("craft_ender_wise_talisman")) {
                boolean magician = recipe.id().contains("magician_talisman");
                notes.add(recipe.id().startsWith("craft_ender_") ? "Carry in inventory, offhand or Ender Chest" :
                        "Carry in inventory or offhand");
                notes.add(magician ? "Experimental: 80% chance of one extra compatible enchantment on eligible vanilla equipment" :
                        "Experimental: 20% chance of double XP from eligible attributed single-count natural orbs");
                notes.add("Reusable; explicit permission and research required; no repeat roll");
            }
            if (recipe.id().equals("craft_miner_talisman") || recipe.id().equals("craft_ender_miner_talisman")) {
                notes.add(recipe.id().startsWith("craft_ender_") ? "Carry in inventory, offhand or Ender Chest" :
                        "Carry in inventory or offhand");
                notes.add("Experimental: 20% chance to double one eligible ordinary ore resource stack");
                notes.add("Reusable; permission and research required; no Silk Touch or oversized outputs");
            }
            if (recipe.id().equals("craft_magic_eye_of_ender")) {
                notes.add("Experimental crafting component for Wizard Talismans");
                notes.add("Pearl launching is not available until Ender Armor is implemented");
            }
            for (var family:RemainingTalismans.Family.values()) {
                if (recipe.id().equals("craft_"+family.spec().ordinary().getKey()) ||
                        recipe.id().equals("craft_"+family.spec().ender().getKey())) {
                    notes.add(recipe.id().startsWith("craft_ender_") ?
                            "Carry in inventory, offhand or Ender Chest" : "Carry in inventory or offhand");
                    notes.add(family.description());
                    notes.add("Experimental; reusable; explicit permission and research required");
                }
            }
            if (recipe.id().equals("craft_ender_backpack")) {
                notes.add("Hold the backpack in main hand and right-click air");
                notes.add("Opens your own vanilla Ender Chest; never stores a second copy of its contents");
            }
            SlimeworksRecipePage preview = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, recipe.id()), recipe.title(),
                    RecipeViewLayout.Style.SHAPED, Material.BOOKSHELF, "Magic Workbench",
                    recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()},
                    notes));
            preview.setStationPage(magicWorkbenchInfo);
            magicWorkbenchCatalog.addPage(recipe.output(), preview);
            magicWorkbenchPages.put(recipe.id(), preview);
        }

        org.bukkit.inventory.ItemStack[] flaskInputs = new org.bukkit.inventory.ItemStack[9];
        flaskInputs[4] = items.flaskOfKnowledge();
        SlimeworksRecipePage filledFlaskPage = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, "fill_flask_of_knowledge"), "Filled Flask of Knowledge",
                RecipeViewLayout.Style.SPECIAL, Material.EXPERIENCE_BOTTLE, "Player interaction",
                flaskInputs, new org.bukkit.inventory.ItemStack[]{items.filledFlask()},
                java.util.List.of("Hold one native Flask of Knowledge and right-click",
                        "Costs one full experience level; preserves existing fractional bar progress",
                        "You need at least level 1 and room for the filled flask",
                        "Right-click the filled flask to redeem seven experience points",
                        "The filled flask uses a vanilla bottle appearance but has its own native ID",
                        "Three filled flasks are consumed by the Magical Glass recipe")));

        AncientAltarGuidePage altarInfo = new AncientAltarGuidePage();
        NamedPage altarCatalog = page("ancient_altar_recipes", "Ancient Altar Rituals");
        java.util.Map<String, SlimeworksRecipePage> altarPages = new java.util.LinkedHashMap<>();
        var altarRecipes = AncientAltarRecipes.catalog(items);
        for (var ritual : altarRecipes) {
            var ritualNotes = RitualGuideNotes.forRecipe(ritual.id(), ritual.result().getAmount());
            SlimeworksRecipePage preview = new SlimeworksRecipePage(new RecipeViewDefinition(
                    new NamespacedKey(plugin, ritual.id()), ritual.title() + " — Ancient Altar",
                    RecipeViewLayout.Style.SPECIAL, Material.ENCHANTING_TABLE, "Ancient Altar",
                    ritual.grid(), new org.bukkit.inventory.ItemStack[]{ritual.result()},
                    ritualNotes));
            preview.setStationPage(altarInfo);
            altarCatalog.addPage(ritual.result(), preview);
            altarPages.put(ritual.id(), preview);
        }
        altarInfo.setRecipes(altarCatalog);

        for (Category cat : CATEGORIES) {
            NamedPage group = page("category_" + cat.id(), cat.title());
            if (cat.id().equals("weapons")) {
                group.addPage(items.grandmasWalkingStick(), weaponPages.get("craft_grandmas_walking_stick"));
                group.addPage(items.grandpasWalkingStick(), weaponPages.get("craft_grandpas_walking_stick"));
                group.addPage(items.bladeOfVampires(),magicWorkbenchPages.get("craft_blade_of_vampires"));
                for (var kind : SoulboundEquipmentRecipes.Kind.values())
                    if (kind.group() == SoulboundEquipmentRecipes.Group.WEAPON)
                        group.addPage(items.soulbound(kind),magicWorkbenchPages.get("craft_"+kind.id()));
            }
            if (cat.id().equals("basic_machines")) {
                group.addPage(Material.CRAFTING_TABLE, workbenchPage);
                group.addPage(items.outputChest(), outputChestPage);
                group.addPage(Material.CAULDRON, washerInfo);
                group.addPage(Material.FURNACE, smelteryInfo);
                group.addPage(Material.PISTON, compressorInfo);
                group.addPage(Material.CAULDRON, pressureInfo);
                group.addPage(Material.IRON_BARS, crusherInfo);
                group.addPage(Material.OAK_FENCE, grindStoneInfo);
                group.addPage(Material.STONECUTTER, tableSawInfo);
                group.addPage(Material.OAK_TRAPDOOR, panningInfo);
                group.addPage(Material.ANVIL, armorForgeInfo);
                group.addPage(Material.BOOKSHELF, magicWorkbenchInfo);
                group.addPage(items.ancientAltar(), altarInfo);
                group.addPage(Material.GLASS_BOTTLE, juicerInfo);
            }
            if (cat.id().equals("useful_items")) {
                group.addPage(items.portableCrafter(), utilityPages.get("craft_portable_crafter"));
                group.addPage(items.rag(), utilityPages.get("craft_rag"));
                group.addPage(items.bandage(), utilityPages.get("craft_bandage"));
                group.addPage(items.splint(), utilityPages.get("craft_splint"));
                group.addPage(items.vitamins(), utilityPages.get("craft_vitamins"));
                group.addPage(items.medicine(), utilityPages.get("craft_medicine"));
            }
            if (cat.id().equals("tools")) {
                group.addPage(items.goldPan(), goldPanPage);
                group.addPage(items.netherGoldPan(), netherPanPage);
                group.addPage(items.cobaltPickaxe(),cobaltPickaxePage);
                for (var kind : SoulboundEquipmentRecipes.Kind.values())
                    if (kind.group() == SoulboundEquipmentRecipes.Group.TOOL)
                        group.addPage(items.soulbound(kind),magicWorkbenchPages.get("craft_"+kind.id()));
            }
            if (cat.id().equals("resources")) {
                group.addPage(items.siftedOre(), oreRecipe);
                group.addPage(Material.GUNPOWDER, metalDusts);
                group.addPage(Material.IRON_INGOT, metalIngots);
                group.addPage(items.solder(), alloys);
                group.addPage(items.carbon(), carbonRecipes);
                group.addPage(items.syntheticDiamond(), crystals);
                group.addPage(items.crushedOre(), oreProcessing);
            }
            if (cat.id().equals("armor")) {
                for (ArmorForgeRecipes.Family family : ArmorForgeRecipes.Family.values()) {
                    group.addPage(items.armor(family, ArmorForgeRecipes.Piece.CHESTPLATE), armorGroups.get(family));
                }
            }
            if (cat.id().equals("magical_armor")) {
                for (var kind : SoulboundEquipmentRecipes.Kind.values())
                    if (kind.group() == SoulboundEquipmentRecipes.Group.ARMOR)
                        group.addPage(items.soulbound(kind),magicWorkbenchPages.get("craft_"+kind.id()));
            }
            if (cat.id().equals("food")) {
                group.addPage(items.magicSugar(), utilityPages.get("craft_magic_sugar"));
                group.addPage(items.christmasCookie(), utilityPages.get("craft_christmas_cookie"));
                for (var kind : JerkyRecipes.Kind.values())
                    group.addPage(items.jerky(kind), utilityPages.get("craft_" + kind.id()));
                group.addPage(items.kelpCookie(), utilityPages.get("craft_kelp_cookie"));
                group.addPage(items.monsterJerky(), utilityPages.get("craft_monster_jerky"));
                group.addPage(items.fortuneCookie(), utilityPages.get("craft_fortune_cookie"));
                group.addPage(items.dietCookie(), magicWorkbenchPages.get("craft_diet_cookie"));
                for (JuiceRecipes juice : JuiceRecipes.values()) group.addPage(items.juice(juice), juicePages.get(juice));
            }
            if (cat.id().equals("magic_items")) {
                for (LumpRecipes.Family family : LumpRecipes.Family.values()) {
                    group.addPage(family.item(items, 1), grindingPages.get(family.obtainId()));
                    for (int tier = 2; tier <= 3; tier++) {
                        group.addPage(family.item(items, tier), lumpPages.get(family.upgradeId(tier)));
                    }
                }
                group.addPage(items.magicalBookCover(), utilityPages.get("craft_magical_book_cover"));
                group.addPage(items.commonTalisman(), magicWorkbenchPages.get("craft_common_talisman"));
                group.addPage(items.necroticSkull(), magicWorkbenchPages.get("craft_necrotic_skull"));
                group.addPage(items.magicalGlass(), magicWorkbenchPages.get("craft_magical_glass"));
                for (var ritual : altarRecipes)
                    if (!ritual.id().startsWith("ritual_rainbow_") && !ritual.id().equals("ritual_elytra_scale") && !ritual.id().equals("ritual_elytra") && !ritual.id().equals("ritual_infused_elytra") && !ritual.id().equals("ritual_soulbound_elytra") && !ritual.id().equals("ritual_totem_of_undying") && !ritual.id().equals("ritual_trident") && !ritual.id().equals("ritual_staff_elemental_storm"))
                        group.addPage(ritual.result(), altarPages.get(ritual.id()));
                group.addPage(items.lavaCrystal(), utilityPages.get("craft_lava_crystal"));
                group.addPage(items.strangeNetherGoo(), gooPage);
            }
            if (cat.id().equals("magical_gadgets")) {
                group.addPage(items.flaskOfKnowledge(), magicWorkbenchPages.get("craft_flask_of_knowledge"));
                group.addPage(items.filledFlask(), filledFlaskPage);
                group.addPage(items.ancientPedestal(), magicWorkbenchPages.get("craft_ancient_pedestal"));
                group.addPage(items.ancientAltar(), magicWorkbenchPages.get("craft_ancient_altar"));
                group.addPage(items.enderBackpack(), magicWorkbenchPages.get("craft_ender_backpack"));
                group.addPage(items.infernalBonemeal(), altarPages.get("ritual_infernal_bonemeal"));
                group.addPage(items.elytraScale(), altarPages.get("ritual_elytra_scale"));
                group.addPage(items.elytra(), altarPages.get("ritual_elytra"));
                group.addPage(items.infusedElytra(), altarPages.get("ritual_infused_elytra"));
                group.addPage(items.soulboundElytra(), altarPages.get("ritual_soulbound_elytra"));
                group.addPage(items.elementalStaff(), magicWorkbenchPages.get("craft_staff_elemental"));
                group.addPage(items.waterStaff(), magicWorkbenchPages.get("craft_staff_elemental_water"));
                group.addPage(items.fireStaff(), magicWorkbenchPages.get("craft_staff_elemental_fire"));
                group.addPage(items.windStaff(), magicWorkbenchPages.get("craft_staff_elemental_wind"));
                if (items.stormStaffEnabled())
                    group.addPage(items.stormStaffTemplate(), altarPages.get("ritual_staff_elemental_storm"));
                for (RainbowFamily family : RainbowFamily.values())
                    group.addPage(items.rainbowBlock(family), altarPages.get("ritual_" + family.key().getKey()));
                group.addPage(Material.TOTEM_OF_UNDYING, altarPages.get("ritual_totem_of_undying"));
                group.addPage(Material.TRIDENT, altarPages.get("ritual_trident"));
                if (rainbowShapes != null)
                    group.addPage(Material.STONE_SLAB, rainbowShapes);
                if (items.remainingTalismansEnabled())
                    group.addPage(items.magicEyeTemplate(),magicWorkbenchPages.get("craft_magic_eye_of_ender"));
            }
            if (cat.id().equals("talismans_tier_i")) {
                group.addPage(items.angelTalisman(), magicWorkbenchPages.get("craft_angel_talisman"));
                group.addPage(items.fireTalisman(), magicWorkbenchPages.get("craft_fire_talisman"));
                group.addPage(items.waterTalisman(), magicWorkbenchPages.get("craft_water_talisman"));
                group.addPage(items.lavaTalisman(), magicWorkbenchPages.get("craft_lava_talisman"));
                group.addPage(items.warriorTalisman(), magicWorkbenchPages.get("craft_warrior_talisman"));
                group.addPage(items.knightTalisman(), magicWorkbenchPages.get("craft_knight_talisman"));
                group.addPage(items.travellerTalisman(), magicWorkbenchPages.get("craft_traveller_talisman"));
                if (items.anvilTalismansEnabled())
                    group.addPage(items.anvilTalismanTemplate(), magicWorkbenchPages.get("craft_anvil_talisman"));
                if (items.magicianWiseTalismansEnabled()) {
                    group.addPage(items.magicianTalismanTemplate(), magicWorkbenchPages.get("craft_magician_talisman"));
                    group.addPage(items.wiseTalismanTemplate(), magicWorkbenchPages.get("craft_wise_talisman"));
                }
                if (items.minerTalismansEnabled())
                    group.addPage(items.minerTalismanTemplate(), magicWorkbenchPages.get("craft_miner_talisman"));
                if (items.remainingTalismansEnabled())
                    for (var family:RemainingTalismans.Family.values())
                        group.addPage(items.remainingTalismanTemplate(family,false),
                                magicWorkbenchPages.get("craft_"+family.spec().id(false).getKey()));
            }
            if (cat.id().equals("talismans_tier_ii")) {
                group.addPage(items.enderAngelTalisman(), magicWorkbenchPages.get("craft_ender_angel_talisman"));
                group.addPage(items.enderFireTalisman(), magicWorkbenchPages.get("craft_ender_fire_talisman"));
                group.addPage(items.enderWaterTalisman(), magicWorkbenchPages.get("craft_ender_water_talisman"));
                group.addPage(items.enderLavaTalisman(), magicWorkbenchPages.get("craft_ender_lava_talisman"));
                group.addPage(items.enderWarriorTalisman(), magicWorkbenchPages.get("craft_ender_warrior_talisman"));
                group.addPage(items.enderKnightTalisman(), magicWorkbenchPages.get("craft_ender_knight_talisman"));
                group.addPage(items.enderTravellerTalisman(), magicWorkbenchPages.get("craft_ender_traveller_talisman"));
                if (items.anvilTalismansEnabled())
                    group.addPage(items.enderAnvilTalismanTemplate(), magicWorkbenchPages.get("craft_ender_anvil_talisman"));
                if (items.magicianWiseTalismansEnabled()) {
                    group.addPage(items.enderMagicianTalismanTemplate(), magicWorkbenchPages.get("craft_ender_magician_talisman"));
                    group.addPage(items.enderWiseTalismanTemplate(), magicWorkbenchPages.get("craft_ender_wise_talisman"));
                }
                if (items.minerTalismansEnabled())
                    group.addPage(items.enderMinerTalismanTemplate(), magicWorkbenchPages.get("craft_ender_miner_talisman"));
                if (items.remainingTalismansEnabled())
                    for (var family:RemainingTalismans.Family.values())
                        group.addPage(items.remainingTalismanTemplate(family,true),
                                magicWorkbenchPages.get("craft_"+family.spec().id(true).getKey()));
            }
            if (cat.id().equals("energy_and_electricity")) {
                for (var recipe : EnergyHardwareRecipes.catalog(items))
                    group.addPage(recipe.output(), energyHardwarePages.get(recipe.id()));
            }
            if (cat.id().equals("technical_components")) {
                group.addPage(items.basicCircuitBoard(), basicBoardPage);
                group.addPage(items.advancedCircuitBoard(), technicalPages.get("craft_advanced_circuit_board"));
                group.addPage(items.magnet(), supplementalPages.get("smelt_magnet"));
                group.addPage(items.powerCrystal(), technicalPages.get("craft_power_crystal"));
                group.addPage(items.photovoltaicCell(), technicalPages.get("craft_solar_panel"));
                group.addPage(items.battery(), technicalPages.get("craft_battery"));
                group.addPage(items.copperWire(), technicalPages.get("craft_copper_wire"));
                group.addPage(items.electromagnet(), technicalPages.get("craft_electro_magnet"));
                group.addPage(items.electricMotor(), technicalPages.get("craft_electric_motor"));
                group.addPage(items.heatingCoil(), technicalPages.get("craft_heating_coil"));
                group.addPage(items.coolingUnit(), technicalPages.get("craft_cooling_unit"));
                group.addPage(items.reinforcedCloth(), utilityPages.get("craft_reinforced_cloth"));
            }
            if (cat.id().equals("miscellaneous_items")) {
                group.addPage(items.salt(), saltRecipe);
                group.addPage(items.stoneChunk(), grindingPages.get("grind_dirt"));
                group.addPage(items.wheatFlour(), grindingPages.get("grind_wheat"));
                group.addPage(items.chain(), utilityPages.get("craft_chain"));
                group.addPage(items.cloth(), utilityPages.get("craft_cloth"));
                group.addPage(items.ductTape(), utilityPages.get("craft_duct_tape"));
                group.addPage(items.tinCan(), utilityPages.get("craft_can"));
                group.addPage(items.heavyCream(), utilityPages.get("craft_heavy_cream"));
                group.addPage(items.cheese(), utilityPages.get("craft_cheese"));
                group.addPage(items.butter(), utilityPages.get("craft_butter"));
            }
            core.addPage(cat.material(), group);
        }

        // Rebar normally names PageButtons after the target page. Keep the
        // root entry labelled "Slimeworks", while that target page is titled
        // "Core / Addons" and exposes only implemented content.
        this.rootButton = new PageButton(Material.SLIME_BLOCK, landing) {
            @Override
            public ItemProvider getItemProvider(Player viewer) {
                return ItemStackBuilder.of(Material.SLIME_BLOCK)
                        .name(Component.text("Slimeworks", NamedTextColor.DARK_GREEN))
                        .lore(Component.text("Browse Slimeworks Core", NamedTextColor.GRAY));
            }
        };
    }

    /** The detached root is useful for inspecting a guide before installing it. */
    public GuidePage landingPage() { return landing; }

    private GuidePage buildRainbowShapeCatalog(GuidePage workbench) {
        var catalog = RainbowShapeRecipes.catalog(items);
        NamedPage root = page("rainbow_shapes", "Rainbow Slabs and Stairs");
        for (var family : RainbowShapeFamily.values()) {
            var shapeRecipes = catalog.stream()
                    .filter(recipe -> recipe.output().isSimilar(items.rainbowShape(family))).toList();
            boolean slab = family.carrier() == Material.STONE_SLAB;
            if (shapeRecipes.size() != (slab ? 3 : 2))
                throw new IllegalStateException("Missing rainbow shape patterns: " + family);
            NamedPage group = page("patterns_" + family.key().getKey(), shapeRecipes.getFirst().title());
            for (var recipe : shapeRecipes) {
                String pattern = slab ? switch (recipe.id().charAt(recipe.id().length()-1)) {
                    case '1' -> "Top row";
                    case '2' -> "Middle row";
                    case '3' -> "Bottom row";
                    default -> throw new IllegalStateException("Invalid slab recipe ID: " + recipe.id());
                } : recipe.id().endsWith("_left") ? "Left pattern" : "Right pattern";
                var notes = new java.util.ArrayList<>(java.util.List.of(
                        "Use only matching native Rainbow Concrete, never ordinary concrete",
                        "Fill the exact shown slots in the Dispenser",
                        "Right-click the Crafting Table above the Dispenser",
                        "Produces " + recipe.output().getAmount() + " per click",
                        "Blocked output consumes nothing",
                        "Other patterns in this category produce the same item"));
                if (slab) {
                    notes.add("Direct merging requires two identical native slabs");
                    notes.add("Only authorized dry main-hand direct-face merges are supported by the candidate");
                } else notes.add("Placement retains the native stair orientation, half and corner");
                var preview = new SlimeworksRecipePage(new RecipeViewDefinition(
                        new NamespacedKey(plugin, recipe.id()), recipe.title() + " — " + pattern,
                        RecipeViewLayout.Style.SHAPED, Material.CRAFTING_TABLE, "Enhanced Crafting Table",
                        recipe.inputs(), new org.bukkit.inventory.ItemStack[]{recipe.output()}, notes));
                preview.setStationPage(workbench);
                group.addPage(recipe.output(), preview);
            }
            root.addPage(items.rainbowShape(family), group);
        }
        return root;
    }

    public void install() {
        if (validationOnly)
            throw new IllegalStateException("The rainbow shape validation guide cannot be installed");
        RebarGuide.getRootPage().addButton(rootButton);
    }

    public void uninstall() {
        RebarGuide.getRootPage().getButtons().remove(rootButton);
    }

    private static org.bukkit.inventory.ItemStack quantity(org.bukkit.inventory.ItemStack item, int amount) {
        org.bukkit.inventory.ItemStack copy = item.clone();
        copy.setAmount(amount);
        return copy;
    }

    private SlimeworksRecipePage addSmelteryRecipe(NamedPage catalog, GuidePage station, String id, String name,
                                   org.bukkit.inventory.ItemStack output, String ingredientsDescription,
                                   org.bukkit.inventory.ItemStack... ingredients) {
        org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
        int[] positions = switch (ingredients.length) {
            case 1 -> new int[]{4};
            case 2 -> new int[]{3, 5};
            case 3 -> new int[]{3, 4, 5};
            case 4 -> new int[]{1, 3, 5, 7};
            case 5 -> new int[]{1, 3, 4, 5, 7};
            case 6 -> new int[]{0, 1, 2, 3, 4, 5};
            default -> throw new IllegalArgumentException("Unexpected Smeltery recipe size");
        };
        for (int i = 0; i < ingredients.length; i++) inputs[positions[i]] = ingredients[i];
        SlimeworksRecipePage recipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, id), name + " — Smeltery",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.FURNACE, "Smeltery",
                inputs, new org.bukkit.inventory.ItemStack[]{output},
                java.util.List.of(ingredientsDescription, "Inputs may be in any Dispenser slots",
                        "Right-click Nether Brick Fence with fire below Dispenser",
                        "Complete alloys precede gold refining; both precede individual dusts",
                        "One result per click, no electricity; blocked output consumes nothing")));
        recipe.setStationPage(station);
        catalog.addPage(output, recipe);
        return recipe;
    }

    private void addCompressionRecipe(NamedPage catalog, GuidePage station, String id, String title,
                                      org.bukkit.inventory.ItemStack input, org.bukkit.inventory.ItemStack output) {
        org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
        inputs[4] = input;
        SlimeworksRecipePage recipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, id), title + " — Compressor",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.PISTON, "Compressor",
                inputs, new org.bukkit.inventory.ItemStack[]{output},
                java.util.List.of(
                        "Place the displayed input quantity in any Dispenser slots",
                        "Right-click the Nether Brick Fence above the Dispenser",
                        "Immediate; 100% deterministic, no electricity",
                        "Complete recipes follow the displayed catalog order",
                        "A full output destination blocks processing without consumption"
                )));
        recipe.setStationPage(station);
        catalog.addPage(output, recipe);
    }

    private final class CompressorGuidePage implements GuidePage {
        private final GuidePage recipes;
        private CompressorGuidePage(GuidePage recipes) { this.recipes = recipes; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "compressor"); }
        @Override public Component getTitle() {
            return Component.text("Compressor", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder()
                    .setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . P D P . . . .",
                            ". . . . . . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.NETHER_BRICK_FENCE, "TOP: Nether Brick Fence",
                            "Right-click the fence to compress"))
                    .addIngredient('P', icon(Material.PISTON, "Piston support", "Two opposite sides; orientation does not matter"))
                    .addIngredient('D', icon(Material.DISPENSER, "Dispenser facing UP", "Load ingredients in any slots"))
                    .addIngredient('R', new PageButton(items.carbon(), recipes))
                    .addIngredient('I', icon(Material.PAPER, "How to compress",
                            "Place two opposite Pistons beside an upward-facing Dispenser",
                            "Put a Nether Brick Fence directly above",
                            "One complete recipe per main-hand click",
                            "Native Output Chest beside Dispenser collects results"))
                    .build();
        }
    }

    private SlimeworksRecipePage pressureRecipe(String id, String name,
                                                org.bukkit.inventory.ItemStack input,
                                                org.bukkit.inventory.ItemStack output, GuidePage station) {
        org.bukkit.inventory.ItemStack[] inputs = new org.bukkit.inventory.ItemStack[9];
        inputs[4] = input;
        SlimeworksRecipePage recipe = new SlimeworksRecipePage(new RecipeViewDefinition(
                new NamespacedKey(plugin, id), name + " — Pressure Chamber",
                RecipeViewLayout.Style.MACHINE_PROCESSING, Material.CAULDRON, "Pressure Chamber",
                inputs, new org.bukkit.inventory.ItemStack[]{output},
                java.util.List.of("Load the authentic ingredient in the upper Dispenser",
                        "Right-click the Cauldron at the bottom of the multiblock",
                        "One input produces one result; immediate, no electricity",
                        "An adjacent native Output Chest receives the result",
                        "Blocked output consumes nothing")));
        recipe.setStationPage(station);
        return recipe;
    }

    private final class PressureChamberGuidePage implements GuidePage {
        private final GuidePage recipes;
        private PressureChamberGuidePage(GuidePage recipes) { this.recipes = recipes; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "pressure_chamber"); }
        @Override public Component getTitle() {
            return Component.text("Pressure Chamber — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . S D S . . .",
                            ". . . P G P . . .",
                            ". . . P C P . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('S', icon(Material.SMOOTH_STONE_SLAB, "Top side: Smooth Stone Slab"))
                    .addIngredient('D', icon(Material.DISPENSER, "Top center: Dispenser facing DOWN",
                            "Insert ingredients here"))
                    .addIngredient('P', icon(Material.PISTON, "Opposite Pistons on both lower levels"))
                    .addIngredient('G', icon(Material.GLASS, "Middle center: Glass"))
                    .addIngredient('C', icon(Material.CAULDRON, "Bottom center: Cauldron",
                            "Right-click this block to process"))
                    .addIngredient('R', new PageButton(items.syntheticDiamond(), recipes))
                    .addIngredient('I', icon(Material.PAPER, "Structure and operation",
                            "All three levels share the same horizontal axis (E/W or N/S)",
                            "Top: Slab, downward Dispenser, Slab",
                            "Middle: Piston, Glass, Piston",
                            "Bottom: Piston, Cauldron, Piston",
                            "Output Chest beside upper Dispenser collects results"))
                    .build();
        }
    }

    private final class OreCrusherGuidePage implements GuidePage {
        private final GuidePage catalog;
        private OreCrusherGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "ore_crusher"); }
        @Override public Component getTitle() {
            return Component.text("Ore Crusher — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . . X D X . . .",
                            ". . . . . . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('X', icon(Material.IRON_BARS, "Side support", "Two opposite Iron Bars"))
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.NETHER_BRICK_FENCE, "Nether Brick Fence",
                            "Right-click to crush"))
                    .addIngredient('D', icon(Material.DISPENSER, "Dispenser facing UP", "Load ingredients here"))
                    .addIngredient('R', new PageButton(items.crushedOre(), catalog))
                    .addIngredient('I', icon(Material.PAPER, "How to crush",
                            "Place two opposite Iron Bars beside the upward-facing Dispenser",
                            "Nether Brick Fence directly above",
                            "One recipe per click; output must fit",
                            "An adjacent native Output Chest collects results"))
                    .build();
        }
    }

    private final class GrindStoneGuidePage implements GuidePage {
        private final GuidePage catalog;
        private GrindStoneGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "grind_stone"); }
        @Override public Component getTitle() {
            return Component.text("Grind Stone — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . . . D . . . .",
                            ". . . . . . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.OAK_FENCE, "Upper wooden Fence",
                            "Any wooden fence; right-click to grind"))
                    .addIngredient('D', icon(Material.DISPENSER, "Dispenser facing UP",
                            "Load ingredients here"))
                    .addIngredient('R', new PageButton(items.stoneChunk(), catalog))
                    .addIngredient('I', icon(Material.PAPER, "How to grind",
                            "Place a wooden Fence directly above an upward-facing Dispenser",
                            "Right-click the Fence; one complete recipe per click",
                            "An adjacent native Output Chest collects results"))
                    .build();
        }
    }

    private final class JuicerGuidePage implements GuidePage {
        private final GuidePage catalog;
        private JuicerGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "juicer"); }
        @Override public Component getTitle() {
            return Component.text("Juicer — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . G . . . .",
                            ". . . . N . . . .",
                            ". . . . D . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('G', icon(Material.GLASS, "Top: Glass", "Directly above the fence"))
                    .addIngredient('N', icon(Material.NETHER_BRICK_FENCE, "Middle: Nether Brick Fence", "Right-click here"))
                    .addIngredient('D', icon(Material.DISPENSER, "Bottom: Dispenser facing UP", "Load one plain fruit or vegetable"))
                    .addIngredient('R', new PageButton(items.juice(JuiceRecipes.APPLE), catalog))
                    .addIngredient('I', icon(Material.PAPER, "How to juice",
                            "Glass above Nether Brick Fence above upward-facing Dispenser",
                            "A complete Smeltery takes priority; build the Juicer separately",
                            "One recipe per click; no bottle or electricity required",
                            "An adjacent native Output Chest collects results"))
                    .build();
        }
    }

    private final class TableSawGuidePage implements GuidePage {
        private final GuidePage catalog;
        private TableSawGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "table_saw"); }
        @Override public Component getTitle() {
            return Component.text("Table Saw — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . . . . . .",
                            ". . . X C X . . .",
                            ". . . . I . . . .",
                            ". . . . R . . . .",
                            ". . . . P . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('X', icon(Material.SMOOTH_STONE_SLAB, "Smooth Stone Slab",
                            "Two opposite horizontal supports"))
                    .addIngredient('C', icon(Material.STONECUTTER, "Stonecutter", "Right-click with wood, bamboo or planks"))
                    .addIngredient('I', icon(Material.IRON_BLOCK, "Iron Block", "Directly below Stonecutter"))
                    .addIngredient('R', new PageButton(Material.OAK_PLANKS, catalog))
                    .addIngredient('P', icon(Material.PAPER, "How to saw",
                            "Iron Block at bottom, Stonecutter directly above",
                            "Smooth Stone Slabs on two opposite sides at Stonecutter height",
                            "Hold supported material; right-click once per input",
                            "Outputs go to adjacent native Output Chest, otherwise player storage",
                            "No item entities, timers or electricity"))
                    .build();
        }
    }

    private final class PanningGuidePage implements GuidePage {
        private final GuidePage catalog;
        private PanningGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "automated_panning_machine"); }
        @Override public Component getTitle() {
            return Component.text("Automated Panning Machine — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . . . C . . . .",
                            ". . . . . . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.OAK_TRAPDOOR, "Upper wooden Trapdoor",
                            "Any Minecraft wooden trapdoor; right-click with Gravel or Soul Sand"))
                    .addIngredient('C', icon(Material.CAULDRON, "Lower Cauldron",
                            "Empty or water-filled; no liquid is consumed"))
                    .addIngredient('R', new PageButton(Material.GRAVEL, catalog))
                    .addIngredient('I', icon(Material.PAPER, "How to pan",
                            "Place wooden Trapdoor directly above Cauldron",
                            "Hold plain Gravel or Soul Sand and right-click once",
                            "One weighted random reward; all possibilities must fit",
                            "Output Chest beside Cauldron, otherwise player storage",
                            "Immediate; no background ticking, item entities or animation"))
                    .build();
        }
    }

    private final class ArmorForgeGuidePage implements GuidePage {
        private final GuidePage catalog;
        private ArmorForgeGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "armor_forge"); }
        @Override public Component getTitle() {
            return Component.text("Armor Forge — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . . . D . . . .",
                            ". . . . . . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.ANVIL, "Undamaged Anvil", "Right-click to craft armor"))
                    .addIngredient('D', icon(Material.DISPENSER, "Dispenser facing UP", "Load exact 3x3 recipe"))
                    .addIngredient('R', new PageButton(Material.IRON_CHESTPLATE, catalog))
                    .addIngredient('I', icon(Material.PAPER, "Armor Forge",
                            "Place an undamaged Anvil above an upward-facing Dispenser",
                            "Load the displayed 3x3 recipe and right-click the Anvil",
                            "Collect one unstackable armor piece or route into Output Chest",
                            "No energy, no anvil damage, no background processing"))
                    .build();
        }
    }

    private final class MagicWorkbenchGuidePage implements GuidePage {
        private final GuidePage catalog;
        private MagicWorkbenchGuidePage(GuidePage catalog) { this.catalog = catalog; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "magic_workbench"); }
        @Override public Component getTitle() {
            return Component.text("Magic Workbench — Multiblock", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . . . . . .",
                            ". . . H T D . . .",
                            ". . . . . . . . .",
                            ". . . . R . . . .",
                            ". . . . I . . . .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('H', icon(Material.BOOKSHELF, "Bookshelf", "Opposite the Dispenser"))
                    .addIngredient('T', icon(Material.CRAFTING_TABLE, "Crafting Table", "Right-click the central table"))
                    .addIngredient('D', icon(Material.DISPENSER, "Dispenser", "Same height as the table; load the exact grid"))
                    .addIngredient('R', new PageButton(items.commonTalisman(), catalog))
                    .addIngredient('I', icon(Material.PAPER, "How to craft",
                            "Bookshelf — Crafting Table — Dispenser in one horizontal line",
                            "Any horizontal orientation; use one dispenser only",
                            "Do not put a second Dispenser below the table",
                            "Manual crafting; no animations, ticking or electricity",
                            "Native Output Chest adjacent to the Dispenser collects results"))
                    .build();
        }
    }

    private final class AncientAltarGuidePage implements GuidePage {
        private GuidePage recipes;
        private void setRecipes(GuidePage recipes) { this.recipes = recipes; }
        @Override public NamespacedKey getKey() { return new NamespacedKey(plugin, "ancient_altar"); }
        @Override public Component getTitle() {
            return Component.text("Ancient Altar — Eight Pedestals", NamedTextColor.DARK_GREEN);
        }
        @Override public Gui getGui(Player player) {
            return Gui.builder().setStructure(RecipeViewLayout.detailHeader(),
                            ". . . . P . . . .",
                            ". . . P . P . . .",
                            ". . P . A . P . .",
                            ". . . P . P . . .",
                            ". . . . P . R I .")
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('A', Item.simple(ItemStackBuilder.of(items.ancientAltar())))
                    .addIngredient('P', Item.simple(ItemStackBuilder.of(items.ancientPedestal())))
                    .addIngredient('R', new PageButton(items.blankRune(), recipes))
                    .addIngredient('I', icon(Material.PAPER, "Ritual instructions",
                            "The eight native Pedestals must share the altar's height",
                            "Four cardinal positions at distance 2, four diagonals at distance 1",
                            "Open each pedestal and use its first inventory slot",
                            "Manual loading only; hopper transfers and redstone ejection are blocked",
                            "Preserve the clockwise ingredient order; start at any pedestal",
                            "Hold the catalyst and right-click the center",
                            "Immediate result in player storage; no display entities or timers"))
                    .build();
        }
    }

    private NamedPage page(String key, String title) {
        return new NamedPage(new NamespacedKey(plugin, key), title);
    }

    private static final class NamedPage extends SimpleStaticGuidePage {
        private final String title;

        NamedPage(NamespacedKey key, String title) {
            super(key);
            this.title = title;
        }

        @Override
        public Component getTitle() {
            return Component.text(title, NamedTextColor.DARK_GREEN);
        }
    }

    /** Reusable non-interactive icon with explicit descriptive tooltips. */
    private static Item icon(Material type, String title, String... details) {
        ItemStackBuilder builder = ItemStackBuilder.of(type).name(Component.text(title, NamedTextColor.YELLOW));
        for (String detail : details) {
            builder.lore(Component.text(detail, NamedTextColor.GRAY));
        }
        return Item.simple(builder);
    }

    private final class EnhancedTablePage implements GuidePage {
        private final GuidePage goldPanPage;
        private final GuidePage netherPanPage;

        private final GuidePage chunkRecipe;
        private final GuidePage technicalCrafting;
        private final GuidePage lumpCrafting;
        private final GuidePage utilityCrafting;

        private EnhancedTablePage(GuidePage goldPanPage, GuidePage netherPanPage, GuidePage chunkRecipe,
                                  GuidePage technicalCrafting, GuidePage lumpCrafting, GuidePage utilityCrafting) {
            this.goldPanPage = goldPanPage;
            this.netherPanPage = netherPanPage;
            this.chunkRecipe = chunkRecipe;
            this.technicalCrafting = technicalCrafting;
            this.lumpCrafting = lumpCrafting;
            this.utilityCrafting = utilityCrafting;
        }

        @Override
        public NamespacedKey getKey() {
            return new NamespacedKey(plugin, "enhanced_crafting_table");
        }

        @Override
        public Component getTitle() {
            return Component.text("Enhanced Crafting Table — Multiblock", NamedTextColor.DARK_GREEN);
        }

        @Override
        public Gui getGui(Player player) {
            // This is a VERTICAL layer diagram: top must be directly over bottom.
            return Gui.builder()
                    .setStructure(
                            RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . . . D . . . .",
                            ". . . . U . . . .",
                            ". V . R . K . M .",
                            ". . . N . C . . ."
                    )
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.CRAFTING_TABLE, "UPPER BLOCK: Crafting Table",
                            "Position: 1 block ABOVE the Dispenser",
                            "Interaction: RIGHT-CLICK this Crafting Table"))
                    .addIngredient('D', icon(Material.DISPENSER, "LOWER BLOCK: Dispenser",
                            "Place directly BELOW the Crafting Table",
                            "Use its 3 x 3 inventory for shaped ingredients",
                            "Any dispenser facing is allowed; Droppers are not"))
                    .addIngredient('U', icon(Material.PAPER, "How to use",
                            "Place ingredients in the Dispenser in the shown grid",
                            "Close the Dispenser and right-click the upper table",
                            "Crafted item appears in the Dispenser",
                            "An authentic Output Chest BESIDE Dispenser routes results",
                            "Craft your own Output Chest via Utility and Component Recipes"))
                    .addIngredient('R', new PageButton(items.goldPan(), goldPanPage))
                    .addIngredient('N', new PageButton(items.netherGoldPan(), netherPanPage))
                    .addIngredient('K', new PageButton(items.carbonChunk(), chunkRecipe))
                    .addIngredient('V', new PageButton(items.advancedCircuitBoard(), technicalCrafting))
                    .addIngredient('M', new PageButton(items.lump(false, 2), lumpCrafting))
                    .addIngredient('C', new PageButton(items.outputChest(), utilityCrafting))
                    .build();
        }
    }


    /** Native Output Chest usage, with the same survival recipe linked from the workbench. */
    private final class OutputChestGuidePage implements GuidePage {
        private final GuidePage recipe;
        private OutputChestGuidePage(GuidePage recipe) { this.recipe = recipe; }

        @Override
        public NamespacedKey getKey() {
            return new NamespacedKey(plugin, "output_chest_info");
        }

        @Override
        public Component getTitle() {
            return Component.text("Output Chest — Adjacent Machine Output", NamedTextColor.DARK_GREEN);
        }

        @Override
        public Gui getGui(Player player) {
            return Gui.builder()
                    .setStructure(
                            RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . . . D C . . .",
                            ". . . . U . . . .",
                            ". . . . L . . . .",
                            ". . . . . . . . ."
                    )
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.CRAFTING_TABLE, "Enhanced Crafting Table (upper)",
                            "Place directly ABOVE the Dispenser"))
                    .addIngredient('D', icon(Material.DISPENSER, "Crafting Dispenser",
                            "Load the shaped recipe in this 3x3 inventory",
                            "Right-click the Crafting Table ABOVE to craft"))
                    .addIngredient('C', Item.simple(ItemStackBuilder.of(items.outputChest())
                            .name(Component.text("Native Slimeworks Output Chest", NamedTextColor.GREEN))
                            .lore(Component.text("Place NEXT TO the Dispenser", NamedTextColor.GRAY))
                            .lore(Component.text("Collects freshly crafted machine outputs", NamedTextColor.GRAY))))
                    .addIngredient('U', icon(Material.PAPER, "How the Output Chest works",
                            "A native Slimeworks Output Chest is required",
                            "Ordinary vanilla Chests will not intercept results",
                            "Place 1 single Chest adjacent on N/E/S/W side",
                            "A full Output Chest BLOCKS crafting safely",
                            "No ingredient loss, world scans or chunk loading",
                            "Double Chests are not supported in this milestone"))
                    .addIngredient('L', new PageButton(items.outputChest(), recipe))
                    .build();
        }
    }


    /** Native three-block Ore Washer; the Dispenser is ABOVE the wooden Fence. */
    private final class OreWasherGuidePage implements GuidePage {
        private final GuidePage recipe;
        private final GuidePage saltRecipe;
        private final GuidePage pureOreRecipe;
        private OreWasherGuidePage(GuidePage recipe, GuidePage saltRecipe, GuidePage pureOreRecipe) {
            this.recipe = recipe;
            this.saltRecipe = saltRecipe;
            this.pureOreRecipe = pureOreRecipe;
        }

        @Override public NamespacedKey getKey() {
            return new NamespacedKey(plugin, "ore_washer");
        }

        @Override public Component getTitle() {
            return Component.text("Ore Washer — Sifted Ore Processing", NamedTextColor.DARK_GREEN);
        }

        @Override public Gui getGui(Player player) {
            return Gui.builder()
                    .setStructure(
                            RecipeViewLayout.detailHeader(),
                            ". . . . D . . . .",
                            ". . . . T . . . .",
                            ". . . . C . . . .",
                            ". . . R S P . . .",
                            ". . . . I . . . ."
                    )
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('D', icon(Material.DISPENSER, "TOP: Dispenser",
                            "Put Sifted Ore in the Dispenser inventory"))
                    .addIngredient('T', icon(Material.OAK_FENCE, "MIDDLE: Wooden Fence",
                            "RIGHT-CLICK this Fence to wash Sifted Ore"))
                    .addIngredient('C', icon(Material.CAULDRON, "BOTTOM: Cauldron",
                            "Normal empty or water Cauldron"))
                    .addIngredient('R', new PageButton(items.siftedOre(), recipe))
                    .addIngredient('S', new PageButton(items.salt(), saltRecipe))
                    .addIngredient('P', new PageButton(items.pureOreCluster(), pureOreRecipe))
                    .addIngredient('I', icon(Material.PAPER, "Ore Washer",
                            "From BOTTOM to TOP: Cauldron, Wooden Fence, Dispenser",
                            "RIGHT-CLICK the center Fence with 1 Sifted Ore inside",
                            "Produces exactly ONE of nine equally likely Dusts",
                            "Or wash two plain Sand into one Salt (ore has priority)",
                            "Pulverized Ore becomes Pure Ore Cluster after Salt recipes",
                            "Adjacent native Output Chest captures results"))
                    .build();
        }
    }

    /** Smeltery: Nether Brick Fence above Dispenser, two side supports, fire below. */
    private final class SmelteryGuidePage implements GuidePage {
        private final GuidePage ingots;
        private final GuidePage alloys;

        private final GuidePage rawRecipe;
        private final GuidePage specialSmelting;

        private SmelteryGuidePage(GuidePage ingots, GuidePage alloys, GuidePage rawRecipe, GuidePage specialSmelting) {
            this.ingots = ingots;
            this.alloys = alloys;
            this.rawRecipe = rawRecipe;
            this.specialSmelting = specialSmelting;
        }

        @Override public NamespacedKey getKey() {
            return new NamespacedKey(plugin, "smeltery");
        }

        @Override public Component getTitle() {
            return Component.text("Smeltery — Ingots and Alloys", NamedTextColor.DARK_GREEN);
        }

        @Override public Gui getGui(Player player) {
            return Gui.builder()
                    .setStructure(
                            RecipeViewLayout.detailHeader(),
                            ". . . . T . . . .",
                            ". . W D E . . . .",
                            ". . . . A . . . .",
                            ". M . L . R . K .",
                            ". . . . I . . . ."
                    )
                    .addIngredient('F', GuiItems.background())
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('T', icon(Material.NETHER_BRICK_FENCE, "TOP: Nether Brick Fence",
                            "RIGHT-CLICK this Fence to process one recipe"))
                    .addIngredient('W', icon(Material.NETHER_BRICKS, "WEST: Nether Bricks",
                            "One of two opposite supporting blocks"))
                    .addIngredient('D', icon(Material.DISPENSER, "CENTER: Dispenser",
                            "Put authentic ingredients inside; any slots"))
                    .addIngredient('E', icon(Material.NETHER_BRICKS, "EAST: Nether Bricks",
                            "Alternatively use north/south opposite sides"))
                    .addIngredient('A', icon(Material.FLINT_AND_STEEL, "UNDER Dispenser: Fire",
                            "The dispenser MUST have FIRE directly below it",
                            "Relight the fire if it goes out"))
                    .addIngredient('L', new PageButton(Material.IRON_INGOT, ingots))
                    .addIngredient('R', new PageButton(items.solder(), alloys))
                    .addIngredient('K', new PageButton(items.rawCarbonado(), rawRecipe))
                    .addIngredient('M', new PageButton(items.syntheticSapphire(), specialSmelting))
                    .addIngredient('I', icon(Material.PAPER, "How to smelt",
                            "Build Dispenser with 2 opposite Nether Brick supports",
                            "Nether Brick Fence directly ABOVE, fire directly BELOW",
                            "Right-click Fence; complete alloys take priority in catalog order",
                            "Otherwise one Dust converts to one Ingot",
                            "Native Output Chest beside Dispenser collects results"))
                    .build();
        }
    }
}
