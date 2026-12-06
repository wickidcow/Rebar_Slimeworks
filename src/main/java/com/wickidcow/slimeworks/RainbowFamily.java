package com.wickidcow.slimeworks;

import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import java.util.EnumSet;

/** Mapped block families with every dye-color variant cached. */
public enum RainbowFamily {
    WOOL("rainbow_wool", "Rainbow Wool", "WOOL"),
    GLASS("rainbow_glass", "Rainbow Glass", "STAINED_GLASS"),
    PANE("rainbow_glass_pane", "Rainbow Glass Pane", "STAINED_GLASS_PANE"),
    CLAY("rainbow_clay", "Rainbow Clay", "TERRACOTTA"),
    CONCRETE("rainbow_concrete", "Rainbow Concrete", "CONCRETE"),
    GLAZED("rainbow_glazed_terracotta", "Rainbow Glazed Terracotta", "GLAZED_TERRACOTTA");
    private final NamespacedKey key;
    private final String title;
    private final Material[] colors;
    private final EnumSet<Material> members = EnumSet.noneOf(Material.class);

    RainbowFamily(String id, String title, String suffix) {
        this.key = new NamespacedKey("slimeworks", id);
        this.title = title;
        DyeColor[] dyes = DyeColor.values();
        colors = new Material[dyes.length];
        for (int i = 0; i < dyes.length; i++) {
            colors[i] = Material.valueOf(dyes[i].name() + "_" + suffix);
            members.add(colors[i]);
        }
    }
    public NamespacedKey key() { return key; }
    public String title() { return title; }
    public Material base() { return colors[0]; }
    public int colorCount() { return colors.length; }
    public Material color(int phase) { return colors[Math.floorMod(phase, colors.length)]; }
    public boolean owns(Material material) { return members.contains(material); }
    public static RainbowFamily byKey(NamespacedKey key) {
        for (RainbowFamily family : values()) if (family.key.equals(key)) return family;
        throw new IllegalArgumentException("Unknown rainbow block: " + key);
    }
}
