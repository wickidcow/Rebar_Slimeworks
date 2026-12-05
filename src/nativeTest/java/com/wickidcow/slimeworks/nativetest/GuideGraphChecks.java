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
                .filter(button -> button.getPage().getKey().equals(key("core_addons")))
                .toList();
        check(slimeworks.size() == 1,
                "Rebar root must contain exactly one Slimeworks Core / Addons entry");
        // There is NO extra landing page between the Rebar root button
        // and the Core / Addons selector.
        GuidePage selection = slimeworks.getFirst().getPage();
        var selections = buttons(selection);
        check(selections.size() == 2, "Core/Addons selector should have exactly two entries");
        check(selections.get(0) instanceof PageButton &&
                ((PageButton) selections.get(0)).getPage().getKey().equals(key("core")),
                "Core must be first selection");
        check(selections.get(1) instanceof PageButton &&
                ((PageButton) selections.get(1)).getPage().getKey().equals(key("addons_planned")),
                "Planned addons must be clearly separated");
        GuidePage addons = ((PageButton) selections.get(1)).getPage();
        check(buttons(addons).isEmpty(), "No addon content may masquerade as implemented");

        GuidePage core = ((PageButton) selections.get(0)).getPage();
        var categories = buttons(core);
        check(categories.size() == CORE_ORDER.size(), "All twenty core categories must exist");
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
        check(workingItems.equals(Set.of(key("gold_pan"), key("sifted_ore"))),
                "The first milestone must not register 565 asset placeholders as gameplay items");

        GuidePage machine = ((PageButton) buttons(((PageButton) categories.get(2)).getPage())
                .getFirst()).getPage();
        GuidePage recipe = ((PageButton) buttons(((PageButton) categories.get(3)).getPage())
                .getFirst()).getPage();
        check(machine.getKey().equals(key("enhanced_crafting_table")),
                "Basic Machines must link to Enhanced Crafting Table");
        check(recipe.getKey().equals(key("gold_pan_recipe")),
                "Tools must link to the Gold Pan recipe");

        for (int index = 0; index < categories.size(); index++) {
            var category = (PageButton) categories.get(index);
            int expectedCount = switch (CORE_ORDER.get(index)) {
                case "basic_machines", "tools", "resources" -> 1;
                default -> 0;
            };
            check(buttons(category.getPage()).size() == expectedCount,
                    "Unexpected planned or missing content in category " + CORE_ORDER.get(index));
        }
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
