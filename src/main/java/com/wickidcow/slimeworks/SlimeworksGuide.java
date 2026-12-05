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

/** Rebar Guide > Slimeworks > 20 core categories > optional subcategory / item. */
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

    public SlimeworksGuide(JavaPlugin plugin, SlimeworksItems items) {
        this.plugin = plugin;
        this.items = items;

        // The first click on Slimeworks opens the full category list directly.
        // Back and Search are supplied by Rebar's standard page header.
        landing = page("core", "Slimeworks Core");

        // One reusable preview schema for ALL recipe styles. Only the
        // Gold Pan is implemented as playable crafting in this milestone.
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
        GuidePage workbenchPage = new EnhancedTablePage(goldPanPage);
        GuidePage outputChestPage = new OutputChestGuidePage();
        goldPanPage.setStationPage(workbenchPage);

        for (Category cat : CATEGORIES) {
            NamedPage group = page("category_" + cat.id(), cat.title());
            if (cat.id().equals("basic_machines")) {
                group.addPage(Material.CRAFTING_TABLE, workbenchPage);
                group.addPage(items.outputChest(), outputChestPage);
            }
            if (cat.id().equals("tools")) {
                group.addPage(Material.BOWL, goldPanPage);
            }
            if (cat.id().equals("resources")) {
                group.addItem(items.siftedOre());
            }
            landing.addPage(cat.material(), group);
        }

        // Rebar normally names PageButtons after the target page. Keep the
        // root entry labelled "Slimeworks", while that target page is titled
        // "Core / Addons" and directly shows the two actual choices.
        this.rootButton = new PageButton(Material.SLIME_BLOCK, landing) {
            @Override
            public ItemProvider getItemProvider(Player viewer) {
                return ItemStackBuilder.of(Material.SLIME_BLOCK)
                        .name(Component.text("Slimeworks", NamedTextColor.DARK_GREEN))
                        .lore(Component.text("Browse core categories", NamedTextColor.GRAY));
            }
        };
    }

    public void install() {
        RebarGuide.getRootPage().addButton(rootButton);
    }

    public void uninstall() {
        RebarGuide.getRootPage().getButtons().remove(rootButton);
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

        private EnhancedTablePage(GuidePage goldPanPage) {
            this.goldPanPage = goldPanPage;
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
                            ". . . . R . . . .",
                            ". . . . . . . . ."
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
                            "Output Chest survival recipe awaits native Lead Ingots"))
                    .addIngredient('R', new PageButton(Material.BOWL, goldPanPage))
                    .build();
        }
    }


    /**
     * Output Chest info, not a claimed survival crafting recipe.
     * First deployment is testable using the native registered Rebar item.
     * The canonical 5-lead-ingot recipe must wait until real Lead Ingots exist.
     */
    private final class OutputChestGuidePage implements GuidePage {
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
                    .addIngredient('L', icon(Material.BARRIER, "Survival recipe not yet available",
                            "Traditional recipe: 5 Lead Ingots + Chest + Hopper",
                            "Lead Ingots are a future Slimeworks core resource",
                            "Use a native test item via Rebar admin tools only",
                            "Do not substitute Iron Ingots or fake Lead Ingots"))
                    .build();
        }
    }
}
