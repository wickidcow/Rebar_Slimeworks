package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable display data, intentionally separate from actual crafting logic.
 * A preview can be created for a planned recipe but must NEVER be mistaken for
 * gameplay registration. All mutable Bukkit ItemStacks are cloned both ways.
 */
public final class RecipeViewDefinition {
    public static final int MAX_NOTES = 10;
    private final NamespacedKey key;
    private final String title;
    private final RecipeViewLayout.Style style;
    private final Material stationIcon;
    private final String stationName;
    private final ItemStack[] ingredients;
    private final ItemStack[] results;
    private final List<String> notes;

    public RecipeViewDefinition(
            NamespacedKey key,
            String title,
            RecipeViewLayout.Style style,
            Material stationIcon,
            String stationName,
            ItemStack[] ingredients,
            ItemStack[] results,
            List<String> notes
    ) {
        this.key = Objects.requireNonNull(key, "key");
        this.title = requireText(title, "title");
        this.style = Objects.requireNonNull(style, "style");
        this.stationIcon = Objects.requireNonNull(stationIcon, "stationIcon");
        this.stationName = requireText(stationName, "stationName");
        if (stationIcon.isAir()) throw new IllegalArgumentException("Station must have a visible icon");
        Objects.requireNonNull(ingredients, "ingredients");
        Objects.requireNonNull(results, "results");
        if (ingredients.length != 9) throw new IllegalArgumentException("The input grid must contain exactly nine positions");
        long count = Arrays.stream(ingredients).filter(Objects::nonNull).count();
        RecipeViewLayout.validate(style, Math.toIntExact(count), results.length);
        for (ItemStack result : results) {
            if (result == null || result.getType().isAir() || result.getAmount() < 1) {
                throw new IllegalArgumentException("Every result must be an actual nonempty item");
            }
        }
        this.ingredients = copy(ingredients);
        this.results = copy(results);
        if (notes == null || notes.isEmpty() || notes.size() > MAX_NOTES ||
                notes.stream().anyMatch(x -> x == null || x.isBlank())) {
            throw new IllegalArgumentException("Provide 1..10 nonblank recipe notes");
        }
        this.notes = List.copyOf(notes);
    }

    private static String requireText(String text, String name) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException(name + " cannot be blank");
        return text;
    }

    private static ItemStack[] copy(ItemStack[] items) {
        ItemStack[] result = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            result[i] = items[i] == null ? null : items[i].clone();
        }
        return result;
    }

    public NamespacedKey key() { return key; }
    public String title() { return title; }
    public RecipeViewLayout.Style style() { return style; }
    public Material stationIcon() { return stationIcon; }
    public String stationName() { return stationName; }
    public int resultCount() { return results.length; }
    public List<String> notes() { return notes; }
    public ItemStack inputAt(int slot) { return ingredients[slot] == null ? null : ingredients[slot].clone(); }
    public ItemStack outputAt(int slot) {
        if (slot < 0 || slot >= results.length) return null;
        return results[slot].clone();
    }
}
