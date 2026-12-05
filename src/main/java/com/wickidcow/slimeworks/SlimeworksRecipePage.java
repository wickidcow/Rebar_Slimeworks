package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.content.guide.RebarGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import xyz.xenondevs.invui.gui.Gui;
import xyz.xenondevs.invui.item.Item;

import java.util.Locale;
import java.util.Objects;

/**
 * Reusable recipe presentation. It renders a display definition, not an active
 * crafting registration, and is shared across all future Slimeworks recipe
 * categories. Every recipe uses the same 6x9 navigation/header/input/output
 * locations and the same glass border, regardless of actual processing style.
 */
public final class SlimeworksRecipePage implements GuidePage {
    private final RecipeViewDefinition definition;
    private GuidePage stationPage;

    public SlimeworksRecipePage(RecipeViewDefinition definition) {
        this.definition = Objects.requireNonNull(definition, "definition");
    }

    /** Optional link to a multiblock or processing machine explanation page. */
    public void setStationPage(GuidePage stationPage) {
        this.stationPage = Objects.requireNonNull(stationPage, "stationPage");
    }

    @Override
    public NamespacedKey getKey() {
        return definition.key();
    }

    @Override
    public Component getTitle() {
        return Component.text(definition.title(), NamedTextColor.DARK_GREEN);
    }

    @Override
    public Gui getGui(Player player) {
        Item frame = Item.simple(ItemStackBuilder.of(Material.GREEN_STAINED_GLASS_PANE)
                .name(Component.text(" ", NamedTextColor.DARK_GREEN)));

        return Gui.builder()
                .setStructure(RecipeViewLayout.structure())
                .addIngredient('B', RebarGuide.getBackButton())
                .addIngredient('Q', RebarGuide.getSearchItemsAndFluidsButton())
                .addIngredient('G', frame)
                .addIngredient('L', label(Material.DISPENSER, "INPUTS: " + kindDescription(),
                        "Nine positions; hover each for ingredient quantities",
                        "Green glass is a visual frame, NOT part of the recipe"))
                .addIngredient('H', label(Material.OAK_SIGN, "OUTPUTS",
                        "One primary result; optional secondary results",
                        "Output slots are distinct from the ingredient grid"))
                .addIngredient('a', input(0))
                .addIngredient('b', input(1))
                .addIngredient('c', input(2))
                .addIngredient('d', input(3))
                .addIngredient('e', input(4))
                .addIngredient('f', input(5))
                .addIngredient('g', input(6))
                .addIngredient('h', input(7))
                .addIngredient('i', input(8))
                .addIngredient('A', label(Material.ARROW, "CRAFTING / PROCESSING",
                        "Recipe type: " + kindDescription(),
                        "Requires: " + definition.stationName()))
                .addIngredient('O', output(0))
                .addIngredient('U', output(1))
                .addIngredient('V', output(2))
                .addIngredient('S', station())
                .addIngredient('I', label(Material.PAPER, "Recipe instructions",
                        definition.notes().toArray(String[]::new)))
                .build();
    }

    private String kindDescription() {
        return switch (definition.style()) {
            case SHAPED -> "Shaped 3x3";
            case SHAPELESS -> "Shapeless (any order)";
            case MULTIBLOCK -> "Multiblock";
            case MACHINE_PROCESSING -> "Machine processing";
            case SPECIAL -> "Special";
        };
    }

    private Item input(int index) {
        ItemStack ingredient = definition.inputAt(index);
        if (ingredient == null || ingredient.getType().isAir()) {
            String description = definition.style() == RecipeViewLayout.Style.SHAPED
                    ? "This dispenser slot MUST stay empty"
                    : "Unused input position (not a required ingredient)";
            return label(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "Empty", description);
        }
        String name = ingredient.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Item.simple(ItemStackBuilder.of(ingredient)
                .name(Component.text(name + " x" + ingredient.getAmount(), NamedTextColor.YELLOW))
                .lore(Component.text("Input slot " + (index + 1), NamedTextColor.GRAY)));
    }

    private Item output(int index) {
        ItemStack result = definition.outputAt(index);
        if (result == null) {
            // The generic layout reserves space for up to three outputs, but a
            // single-output recipe must not display misleading placeholders.
            return Item.simple(ItemStack.of(Material.AIR));
        }
        return Item.simple(ItemStackBuilder.of(result)
                .lore(Component.text(index == 0 ? "PRIMARY OUTPUT" : "SECONDARY OUTPUT",
                        NamedTextColor.GREEN))
                .lore(Component.text("Amount: " + result.getAmount(), NamedTextColor.GRAY)));
    }

    private Item station() {
        if (stationPage != null) {
            return new PageButton(definition.stationIcon(), stationPage);
        }
        return label(definition.stationIcon(), definition.stationName(),
                "Required crafting/processing station",
                "No station guide page currently registered");
    }

    private static Item label(Material type, String title, String... details) {
        ItemStackBuilder builder = ItemStackBuilder.of(type)
                .name(Component.text(title, NamedTextColor.YELLOW));
        for (String detail : details) {
            builder.lore(Component.text(detail, NamedTextColor.GRAY));
        }
        return Item.simple(builder);
    }
}
