package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RecipeViewDefinition;
import com.wickidcow.slimeworks.RecipeViewLayout;
import com.wickidcow.slimeworks.SlimeworksRecipePage;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * Native Paper/Rebar runtime probe for the SHARED recipe page renderer.
 *
 * The first Gold Pan recipe is real registered content. Other examples are
 * synthetic display-only test data and NEVER become craftable items.
 */
final class NativeRecipePreviewChecks {
    private NativeRecipePreviewChecks() {}

    static void run(GuidePage registeredGoldPan) {
        require(registeredGoldPan instanceof SlimeworksRecipePage,
                "Gold Pan must use the reusable recipe page, not a one-off UI");
        require(registeredGoldPan.getGui(null) != null,
                "Gold Pan recipe page failed to build its 6x9 native GUI");

        for (RecipeViewLayout.Style style : RecipeViewLayout.Style.values()) {
            ItemStack[] inputs = new ItemStack[9];
            inputs[0] = ItemStack.of(Material.STONE, 2);
            inputs[1] = ItemStack.of(Material.BOWL);
            ItemStack[] outputs = new ItemStack[]{
                    ItemStack.of(Material.IRON_INGOT),
                    ItemStack.of(Material.REDSTONE, 2),
                    ItemStack.of(Material.GOLD_NUGGET)
            };
            var view = new RecipeViewDefinition(
                    new NamespacedKey("slimeworks",
                            "ci_only_" + style.name().toLowerCase(Locale.ROOT)),
                    "CI-only recipe UI probe",
                    style,
                    Material.CRAFTING_TABLE,
                    "CI-only station (no gameplay registration)",
                    inputs,
                    outputs,
                    List.of("GUI preview only", "Never registered for gameplay")
            );

            // Must not expose caller-owned mutable ItemStacks or return live
            // references to the stored icon templates.
            inputs[0].setAmount(17);
            outputs[0].setAmount(50);
            require(view.inputAt(0).getAmount() == 2,
                    "Recipe view inputs were not defensively cloned");
            require(view.outputAt(0).getAmount() == 1,
                    "Recipe view outputs were not defensively cloned");
            view.outputAt(0).setAmount(20);
            require(view.outputAt(0).getAmount() == 1,
                    "Output accessor returned a mutable internal template");

            var page = new SlimeworksRecipePage(view);
            require(page.getKey().equals(view.key()),
                    "Shared recipe renderer lost its stable namespaced key");
            require(page.getGui(null) != null,
                    "Shared recipe renderer failed for " + style);
        }

        // All nine result icons must build in every preview style, without
        // registering additional gameplay recipes or changing the real guide.
        ItemStack[] fullInputs = new ItemStack[9];
        fullInputs[0] = ItemStack.of(Material.STONE);
        ItemStack[] nineResults = new ItemStack[9];
        for (int i = 0; i < nineResults.length; i++) {
            nineResults[i] = ItemStack.of(Material.IRON_NUGGET, i + 1);
        }
        for (RecipeViewLayout.Style style : RecipeViewLayout.Style.values()) {
            var nine = new RecipeViewDefinition(
                    new NamespacedKey("slimeworks", "ci_only_nine_" + style.name().toLowerCase(Locale.ROOT)),
                    "CI-only nine possible output positions",
                    style,
                    Material.CRAFTING_TABLE,
                    "CI-only station",
                    fullInputs,
                    nineResults,
                    List.of("Output grid inspection only")
            );
            require(nine.resultCount() == 9, "Nine output positions were not preserved");
            require(nine.outputAt(8).getAmount() == 9,
                    "Ninth result metadata was changed");
            require(new SlimeworksRecipePage(nine).getGui(null) != null,
                    "3x3 output renderer failed for " + style);
        }

        // Regression: custom items often share a vanilla base material.
        // The displayed input must keep its name and exact required count.
        ItemStack named = ItemStack.of(Material.SUGAR, 2);
        var name = net.kyori.adventure.text.Component.text("CI-only named dust");
        named.setData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_NAME, name);
        ItemStack[] namedInputs = new ItemStack[9];
        namedInputs[0] = named;
        var namedView = new RecipeViewDefinition(
                new NamespacedKey("slimeworks", "ci_only_named_input"),
                "CI-only named ingredient", RecipeViewLayout.Style.MACHINE_PROCESSING,
                Material.FURNACE, "CI-only station", namedInputs,
                new ItemStack[]{ItemStack.of(Material.IRON_INGOT)}, List.of("Preview only"));
        var inputIcon = new SlimeworksRecipePage(namedView).getGui(null)
                .getItem(1, 2).getItemProvider(null).get();
        require(name.equals(inputIcon.getData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_NAME)),
                "Recipe renderer replaced a custom ingredient name with its vanilla base material");
        require(inputIcon.getAmount() == 2, "Recipe renderer changed required quantity");
        require(name.equals(named.getData(io.papermc.paper.datacomponent.DataComponentTypes.CUSTOM_NAME)),
                "Rendering changed the original input stack");

        ItemStack[] badInputs = new ItemStack[9];
        badInputs[0] = ItemStack.of(Material.STONE);
        boolean rejected = false;
        try {
            new RecipeViewDefinition(
                    new NamespacedKey("slimeworks", "invalid_ci_preview"),
                    "Invalid preview",
                    RecipeViewLayout.Style.SHAPED,
                    Material.CRAFTING_TABLE,
                    "Test",
                    badInputs,
                    new ItemStack[]{
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT),
                            ItemStack.of(Material.DIRT)
                    },
                    List.of("Rejected as ten outputs")
            );
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "Ten-result recipe previews must fail closed");
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }
}
