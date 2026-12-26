package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;

/** Six core juices; the owner mapping determines the native item IDs. */
public enum JuiceRecipes {
    APPLE(Material.APPLE, "apple_juice", "Apple Juice"),
    CARROT(Material.CARROT, "carrot_juice", "Carrot Juice"),
    MELON(Material.MELON_SLICE, "melon_juice", "Melon Juice"),
    PUMPKIN(Material.PUMPKIN, "pumpkin_juice", "Pumpkin Juice"),
    SWEET_BERRY(Material.SWEET_BERRIES, "sweet_berry_juice", "Sweet Berry Juice"),
    GOLDEN_APPLE(Material.GOLDEN_APPLE, "golden_apple_juice", "Golden Apple Juice");

    private final Material input;
    private final String id, title;
    JuiceRecipes(Material input, String id, String title) {
        this.input = input;
        this.id = id;
        this.title = title;
    }
    public Material input() { return input; }
    public String id() { return id; }
    public String title() { return title; }
    public NamespacedKey key() { return new NamespacedKey("slimeworks", id); }
    public ItemStack ingredient() { return ItemStack.of(input); }
    public boolean golden() { return this == GOLDEN_APPLE; }
}
