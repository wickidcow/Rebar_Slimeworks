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
import xyz.xenondevs.invui.item.impl.SimpleItem;

/** Rebar Guide > Slimeworks > Core / Addons > Slimeworks Core > 20 familiar categories. */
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

        landing = page("landing", "Slimeworks");
        NamedPage selection = page("core_addons", "Core / Addons");
        NamedPage core = page("core", "Slimeworks Core");
        NamedPage addons = page("addons_planned", "Addons (planned — not yet functional)");

        landing.addPage(Material.BOOK, selection);
        selection.addPage(Material.SLIME_BLOCK, core);
        selection.addPage(Material.BARRIER, addons);

        GuidePage goldPanPage = new GoldPanRecipePage();
        GuidePage workbenchPage = new EnhancedTablePage(goldPanPage);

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
            core.addPage(cat.material(), group);
        }

        this.rootButton = new PageButton(Material.SLIME_BLOCK, landing);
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
        return new SimpleItem(builder);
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
            return Gui.normal()
                    .setStructure(
                            ". . . . B . . . .",
                            ". . . . T . . . .",
                            ". . . . D . . . .",
                            ". . . . U . . . .",
                            ". . . . R . . . .",
                            ". . . . . . . . ."
                    )
                    .addIngredient('B', RebarGuide.getBackButton())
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

    private final class GoldPanRecipePage implements GuidePage {
        @Override
        public NamespacedKey getKey() {
            return new NamespacedKey(plugin, "gold_pan_recipe");
        }

        @Override
        public Component getTitle() {
            return Component.text("Gold Pan — Shaped 3 x 3 Recipe", NamedTextColor.DARK_GREEN);
        }

        @Override
        public Gui getGui(Player player) {
            // Keep the 3x3 matrix intact; station and output are visually separated.
            Item empty = icon(Material.BLACK_STAINED_GLASS_PANE, "Empty recipe slot", "Leave this dispenser slot empty");
            return Gui.normal()
                    .setStructure(
                            ". . . . B . . . .",
                            ". a b c . S . O .",
                            ". d e f . . . . .",
                            ". g h i . . . . .",
                            ". . . . I . . . .",
                            ". . . . . . . . ."
                    )
                    .addIngredient('B', RebarGuide.getBackButton())
                    .addIngredient('a', icon(Material.STONE, "Stone x1", "Dispenser: row 1, column 1"))
                    .addIngredient('b', icon(Material.BOWL, "Bowl x1", "Dispenser: row 1, column 2"))
                    .addIngredient('c', icon(Material.STONE, "Stone x1", "Dispenser: row 1, column 3"))
                    .addIngredient('d', icon(Material.STONE, "Stone x1", "Dispenser: row 2, column 1"))
                    .addIngredient('e', icon(Material.STONE, "Stone x1", "Dispenser: row 2, column 2"))
                    .addIngredient('f', icon(Material.STONE, "Stone x1", "Dispenser: row 2, column 3"))
                    .addIngredient('g', empty)
                    .addIngredient('h', empty)
                    .addIngredient('i', empty)
                    .addIngredient('S', icon(Material.CRAFTING_TABLE, "Required station",
                            "Enhanced Crafting Table",
                            "Crafting Table directly ABOVE a Dispenser",
                            "Right-click upper table after loading 3 x 3 grid"))
                    .addIngredient('O', new SimpleItem(ItemStackBuilder.of(items.goldPan())
                            .name(Component.text("OUTPUT: Gold Pan x1", NamedTextColor.GREEN))
                            .lore(Component.text("Output appears inside the Dispenser", NamedTextColor.GRAY))))
                    .addIngredient('I', icon(Material.PAPER, "Recipe and interaction",
                            "Type: shaped; 5 Stone + 1 Bowl",
                            "No processing time, power, or fuel",
                            "No random output: exactly 1 Gold Pan",
                            "Gold Pan on Gravel: Flint 40%, Sifted Ore 35%,",
                            "Clay Ball 20%, Iron Nugget 5%"))
                    .build();
        }
    }
}
