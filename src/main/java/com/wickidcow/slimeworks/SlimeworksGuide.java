package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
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

        GoldPanRecipePage goldPanPage = new GoldPanRecipePage();
        GuidePage workbenchPage = new EnhancedTablePage(goldPanPage);
        goldPanPage.setStationPage(workbenchPage);

        for (Category cat : CATEGORIES) {
            NamedPage group = page("category_" + cat.id(), cat.title());
            if (cat.id().equals("basic_machines")) {
                group.addPage(Material.CRAFTING_TABLE, workbenchPage);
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
                            "B . . . . . . . Q",
                            ". . . . T . . . .",
                            ". . . . D . . . .",
                            ". . . . U . . . .",
                            ". . . . R . . . .",
                            ". . . . . . . . ."
                    )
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
                            "Output Chest support is planned, NOT active"))
                    .addIngredient('R', new PageButton(Material.BOWL, goldPanPage))
                    .build();
        }
    }

    /** Dispenser crafting recipe with a Legacy-style input -> output presentation. */
    private final class GoldPanRecipePage implements GuidePage {
        private GuidePage stationPage;

        void setStationPage(GuidePage stationPage) {
            this.stationPage = stationPage;
        }

        @Override
        public NamespacedKey getKey() {
            return new NamespacedKey(plugin, "gold_pan_recipe");
        }

        @Override
        public Component getTitle() {
            return Component.text("Gold Pan — Enhanced Crafting Recipe", NamedTextColor.DARK_GREEN);
        }

        @Override
        public Gui getGui(Player player) {
            // Slimefun-style recipe viewer with the input matrix lowered ONE row.
            // Dark green glass encloses the outside of the 3x3 recipe; gray panes
            // are intentionally empty input slots, distinct from that frame.
            // Back (0,0) and Search (8,0) remain fixed at the TOP of the page.
            // Center: station/arrow; right: the real output, not an input slot.
            Item empty = icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "Leave empty", "This Dispenser slot must be empty");
            Item frame = Item.simple(ItemStackBuilder.of(Material.GREEN_STAINED_GLASS_PANE)
                    .name(Component.text(" ", NamedTextColor.DARK_GREEN)));
            return Gui.builder()
                    .setStructure(
                            "B . L . . . . H Q",
                            "G G G G G . . . .",
                            "G a b c G . . . .",
                            "G d e f G . A O .",
                            "G g h i G . S . .",
                            "G G G G G . I . ."
                    )
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                    .addIngredient('G', frame)
                    .addIngredient('L', icon(Material.DISPENSER, "INPUTS: Dispenser 3 x 3",
                            "Top row: Stone | Bowl | Stone",
                            "Middle row: Stone | Stone | Stone",
                            "Bottom row: Empty | Empty | Empty"))
                    .addIngredient('H', icon(Material.OAK_SIGN, "OUTPUT",
                            "Each right-click crafts exactly one Gold Pan",
                            "Keep an existing Gold Pan in one empty recipe slot",
                            "Repeats stack the output while ingredients remain",
                            "Remove the output when its stack is full"))
                    .addIngredient('a', icon(Material.STONE, "Stone x1", "Row 1, slot 1"))
                    .addIngredient('b', icon(Material.BOWL, "Bowl x1", "Row 1, slot 2"))
                    .addIngredient('c', icon(Material.STONE, "Stone x1", "Row 1, slot 3"))
                    .addIngredient('d', icon(Material.STONE, "Stone x1", "Row 2, slot 4"))
                    .addIngredient('e', icon(Material.STONE, "Stone x1", "Row 2, slot 5"))
                    .addIngredient('f', icon(Material.STONE, "Stone x1", "Row 2, slot 6"))
                    .addIngredient('g', empty)
                    .addIngredient('h', empty)
                    .addIngredient('i', empty)
                    .addIngredient('A', icon(Material.ARROW, "CRAFT INTO",
                            "Click the Crafting Table directly ABOVE the Dispenser",
                            "The Dispenser itself only opens its inventory"))
                    .addIngredient('O', Item.simple(ItemStackBuilder.of(items.goldPan())
                            .name(Component.text("Gold Pan x1", NamedTextColor.GREEN))
                            .lore(Component.text("Recipe output: slimeworks:gold_pan", NamedTextColor.GRAY))
                            .lore(Component.text("Crafts instantly with 5 Stone + 1 Bowl", NamedTextColor.GRAY))
                            .lore(Component.text("Appears inside the Dispenser", NamedTextColor.GRAY))))
                    .addIngredient('S', new PageButton(Material.CRAFTING_TABLE, stationPage))
                    .addIngredient('I', icon(Material.PAPER, "How to craft",
                            "1. Place a Dispenser on the ground",
                            "2. Place a Crafting Table DIRECTLY ABOVE it",
                            "3. Load the six materials in the exact grid",
                            "4. Close Dispenser; right-click TOP Crafting Table",
                            "5. Collect Gold Pan from the Dispenser",
                            "Right-clicking the Dispenser DOES NOT craft"))
                    .build();
        }
    }
}
