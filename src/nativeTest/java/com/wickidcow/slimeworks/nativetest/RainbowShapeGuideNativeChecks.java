package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;
import xyz.xenondevs.invui.item.Item;

import java.util.HashSet;
import java.util.List;
import java.util.logging.Logger;

/** Inspect the actual detached Rebar GUI, with no additional installed root. */
final class RainbowShapeGuideNativeChecks {
    private RainbowShapeGuideNativeChecks() {}

    static void run(JavaPlugin addon, SlimeworksItems items, Logger logger) {
        var installed = List.copyOf(RebarGuide.getRootPage().getButtons());
        var guide = SlimeworksGuide.forRainbowShapeValidation(addon, items);
        var core = page(guide.landingPage(), 0);
        var categories = buttons(core);
        check(categories.size() == 20, "Core category count changed");
        var gadgets = page(core, 12);
        check(gadgets.getKey().equals(key("category_magical_gadgets")),
                "Wrong Magical Gadgets category key: " + gadgets.getKey());
        check(buttons(gadgets).size() == 41,
                "Expected existing 40 gadgets and one shape catalog, got " + buttons(gadgets).size());
        check(page(gadgets, 7).getKey().equals(key("ritual_elytra")), "Preview Elytra guide missing");
        check(page(gadgets, 8).getKey().equals(key("ritual_infused_elytra")), "Preview Infused Elytra guide missing");
        check(page(gadgets, 9).getKey().equals(key("ritual_soulbound_elytra")), "Preview Soulbound Elytra guide missing");
        check(page(gadgets, 38).getKey().equals(key("ritual_totem_of_undying")), "Preview Totem guide missing");
        check(page(gadgets, 39).getKey().equals(key("ritual_trident")), "Preview Trident guide missing");
        var shapes = page(gadgets, 40);
        check(shapes.getKey().equals(key("rainbow_shapes")) && buttons(shapes).size() == 8,
                "Missing eight native shape categories");
        var machine = page(page(core, 2), 0);
        check(machine.getKey().equals(key("enhanced_crafting_table")), "Wrong crafting station");
        var utility = ((PageButton) machine.getGui(null).getItem(5,5)).getPage();
        check(utility.getKey().equals(key("utility_crafting")) && buttons(utility).size() == 29 &&
                page(utility, 28) == shapes, "Utility route must reuse the same shape catalog");

        var food = page(core,8);
        check(buttons(food).size() == 18 && page(food,10) == page(utility,26) &&
                page(food,10).getKey().equals(key("craft_fortune_cookie")),
                "Preview Fortune Cookie must reuse the station recipe page");
        var juicer = page(page(core, 2), 13);
        var juiceCatalog = ((PageButton) juicer.getGui(null).getItem(4,4)).getPage();
        check(juicer.getKey().equals(key("juicer")) && buttons(juiceCatalog).size() == 6,
                "Preview Juicer missing");
        for (var juice : JuiceRecipes.values())
            check(page(food, 12 + juice.ordinal()) == page(juiceCatalog, juice.ordinal()) &&
                    page(food, 12 + juice.ordinal()).getKey().equals(key("juice_" + juice.id())),
                    "Preview juice page missing or duplicated");
        var magic = page(page(core, 2), 11);
        var magicCatalog = ((PageButton) magic.getGui(null).getItem(4,4)).getPage();
        check(magic.getKey().equals(key("magic_workbench")) && buttons(magicCatalog).size() == 38 &&
                page(food,11) == page(magicCatalog,7) &&
                page(food,11).getKey().equals(key("craft_diet_cookie")),
                "Preview Diet Cookie must reuse the Magic Workbench recipe page");
        check(buttons(page(core,0)).size()==6 &&
                page(page(core,0),2)==page(magicCatalog,26) &&
                page(magicCatalog,26).getKey().equals(key("craft_blade_of_vampires")),
                "Preview Weapons must share the new native Magic Workbench Blade page");
        check(page(gadgets,10) == page(magicCatalog,8) && page(gadgets,11) == page(magicCatalog,9) &&
                page(gadgets,10).getKey().equals(key("craft_staff_elemental")) &&
                page(gadgets,11).getKey().equals(key("craft_staff_elemental_water")) &&
                page(gadgets,12) == page(magicCatalog,10) &&
                page(gadgets,12).getKey().equals(key("craft_staff_elemental_fire")) &&
                page(gadgets,13) == page(magicCatalog,11) &&
                page(gadgets,13).getKey().equals(key("craft_staff_elemental_wind")), "Preview Staff pages missing");
        check(buttons(page(core,14)).size() == 7 && buttons(page(core,15)).size() == 7 &&
                page(page(core,14),0) == page(magicCatalog,12) &&
                page(page(core,15),0) == page(magicCatalog,13) &&
                page(magicCatalog,12).getKey().equals(key("craft_angel_talisman")) &&
                page(magicCatalog,13).getKey().equals(key("craft_ender_angel_talisman")) &&
                page(page(core,14),1) == page(magicCatalog,14) &&
                page(page(core,15),1) == page(magicCatalog,15) &&
                page(magicCatalog,14).getKey().equals(key("craft_fire_talisman")) &&
                page(magicCatalog,15).getKey().equals(key("craft_ender_fire_talisman")) &&
                page(page(core,14),2) == page(magicCatalog,16) &&
                page(page(core,15),2) == page(magicCatalog,17) &&
                page(page(core,14),3) == page(magicCatalog,18) &&
                page(page(core,15),3) == page(magicCatalog,19) &&
                page(magicCatalog,16).getKey().equals(key("craft_water_talisman")) &&
                page(magicCatalog,17).getKey().equals(key("craft_ender_water_talisman")) &&
                page(magicCatalog,18).getKey().equals(key("craft_lava_talisman")) &&
                page(magicCatalog,19).getKey().equals(key("craft_ender_lava_talisman")) &&
                page(page(core,14),4)==page(magicCatalog,20) &&
                page(page(core,15),4)==page(magicCatalog,21) &&
                page(page(core,14),5)==page(magicCatalog,22) &&
                page(page(core,15),5)==page(magicCatalog,23) &&
                page(magicCatalog,20).getKey().equals(key("craft_warrior_talisman")) &&
                page(magicCatalog,21).getKey().equals(key("craft_ender_warrior_talisman")) &&
                page(magicCatalog,22).getKey().equals(key("craft_knight_talisman")) &&
                page(magicCatalog,23).getKey().equals(key("craft_ender_knight_talisman")) &&
                page(page(core,14),6)==page(magicCatalog,24) &&
                page(page(core,15),6)==page(magicCatalog,25) &&
                page(magicCatalog,24).getKey().equals(key("craft_traveller_talisman")) &&
                page(magicCatalog,25).getKey().equals(key("craft_ender_traveller_talisman")),
                "Preview talisman guide pages missing");
        check(page(page(core,9),23) == page(utility,27) &&
                page(utility,27).getKey().equals(key("craft_lava_crystal")), "Preview Crystal page missing");

        check(buttons(page(core,9)).size() == 25 &&
                page(page(core,9),24).getKey().equals(key("obtain_strange_nether_goo")), "Preview Goo acquisition missing");

        var actualRecipes = RainbowShapeRecipes.catalog(items);
        var seen = new HashSet<NamespacedKey>();
        for (var family : RainbowShapeFamily.values()) {
            GuidePage group = page(shapes, family.ordinal());
            check(group.getKey().equals(key("patterns_" + family.key().getKey())), "Wrong family page");
            boolean slab = family.carrier() == Material.STONE_SLAB;
            var familyRecipes = actualRecipes.stream()
                    .filter(recipe -> recipe.output().isSimilar(items.rainbowShape(family))).toList();
            check(buttons(group).size() == (slab ? 3 : 2), "Missing shape pattern");
            for (int i=0; i<familyRecipes.size(); i++) {
                var recipe = familyRecipes.get(i);
                GuidePage entry = page(group, i);
                check(entry instanceof SlimeworksRecipePage && entry.getKey().equals(key(recipe.id())) &&
                        seen.add(entry.getKey()), "Wrong or duplicate recipe preview");
                var gui = entry.getGui(null);
                check(gui.getItem(7, 5) instanceof PageButton station && station.getPage() == machine,
                        "Recipe does not link to its actual station");
                var inputs = recipe.inputs();
                for (int slot=0; slot<9; slot++) {
                    var icon = gui.getItem(1+slot%3, 2+slot/3).getItemProvider(null).get();
                    var expected = inputs[slot];
                    if (expected == null)
                        check(icon.getType() == Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                                "Nonempty icon for empty ingredient slot");
                    else check(icon.getAmount() == expected.getAmount() &&
                            RebarItem.isRebarItem(icon, family.concrete().key()) &&
                            expected.getData(DataComponentTypes.ITEM_MODEL)
                                    .equals(icon.getData(DataComponentTypes.ITEM_MODEL)),
                            "Preview changed native ingredient identity or quantity");
                }
                var output = gui.getItem(7,3).getItemProvider(null).get();
                check(RebarItem.isRebarItem(output, family.key()) &&
                        output.getAmount() == (slab ? 6 : 4) &&
                        recipe.output().getData(DataComponentTypes.ITEM_MODEL)
                                .equals(output.getData(DataComponentTypes.ITEM_MODEL)),
                        "Preview changed native output identity or quantity");
            }
        }
        check(seen.size() == 20, "Guide did not expose all twenty patterns");
        // Even while the temporary schemas exist, the ordinary constructor
        // must remain gated, and creating a candidate cannot install it.
        try {
            guide.install();
            throw new AssertionError("Validation-only guide could be installed");
        } catch (IllegalStateException expected) {
            check(installed.equals(RebarGuide.getRootPage().getButtons()),
                    "Rejected installation modified the root");
        }
        var ordinary = new SlimeworksGuide(addon, items);
        var ordinaryGadgets = page(page(ordinary.landingPage(), 0), 12);
        check(buttons(ordinaryGadgets).size() == 40 &&
                page(ordinaryGadgets, 39).getKey().equals(key("ritual_trident")) &&
                page(ordinaryGadgets, 38).getKey().equals(key("ritual_totem_of_undying")) &&
                page(ordinaryGadgets, 6).getKey().equals(key("ritual_elytra_scale")) &&
                page(ordinaryGadgets, 7).getKey().equals(key("ritual_elytra")) &&
                page(ordinaryGadgets, 8).getKey().equals(key("ritual_infused_elytra")) &&
                page(ordinaryGadgets, 9).getKey().equals(key("ritual_soulbound_elytra")) &&
                page(ordinaryGadgets, 10).getKey().equals(key("craft_staff_elemental")) &&
                page(ordinaryGadgets, 11).getKey().equals(key("craft_staff_elemental_water")) &&
                page(ordinaryGadgets, 12).getKey().equals(key("craft_staff_elemental_fire")) &&
                page(ordinaryGadgets, 13).getKey().equals(key("craft_staff_elemental_wind")) &&
                buttons(ordinaryGadgets).stream().filter(PageButton.class::isInstance)
                        .map(PageButton.class::cast).noneMatch(b -> b.getPage().getKey().equals(key("rainbow_shapes"))) &&
                installed.equals(RebarGuide.getRootPage().getButtons()),
                "Candidate leaked into the normal installed guide");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_GUIDE_PASS (8 families, 20 previews, exact icons, shared station, gated root)");
    }

    private static List<Item> buttons(GuidePage page) {
        check(page instanceof SimpleStaticGuidePage, "Expected static guide page");
        return ((SimpleStaticGuidePage) page).getButtons();
    }
    private static GuidePage page(GuidePage parent, int index) {
        check(buttons(parent).get(index) instanceof PageButton, "Expected page link");
        return ((PageButton) buttons(parent).get(index)).getPage();
    }
    private static NamespacedKey key(String id) { return new NamespacedKey("slimeworks", id); }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
