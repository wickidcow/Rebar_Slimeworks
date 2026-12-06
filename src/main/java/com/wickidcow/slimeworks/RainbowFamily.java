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
    GLAZED("rainbow_glazed_terracotta", "Rainbow Glazed Terracotta", "GLAZED_TERRACOTTA"),
    WOOL_XMAS("rainbow_wool_xmas", "Rainbow Wool (Christmas)", "WOOL", true),
    GLASS_XMAS("rainbow_glass_xmas", "Rainbow Glass (Christmas)", "STAINED_GLASS", true),
    PANE_XMAS("rainbow_glass_pane_xmas", "Rainbow Glass Pane (Christmas)", "STAINED_GLASS_PANE", true),
    CLAY_XMAS("rainbow_clay_xmas", "Rainbow Clay (Christmas)", "TERRACOTTA", true),
    CONCRETE_XMAS("rainbow_concrete_xmas", "Rainbow Concrete (Christmas)", "CONCRETE", true),
    GLAZED_XMAS("rainbow_glazed_terracotta_xmas", "Rainbow Glazed Terracotta (Christmas)", "GLAZED_TERRACOTTA", true);
    private final NamespacedKey key;
    private final String title;
    private final boolean christmas;
    private final Material[] colors;
    private final EnumSet<Material> members = EnumSet.noneOf(Material.class);

    RainbowFamily(String id, String title, String suffix) {
        this(id, title, suffix, false);
    }

    RainbowFamily(String id, String title, String suffix, boolean christmas) {
        this.christmas = christmas;
        this.key = new NamespacedKey("slimeworks", id);
        this.title = title;
        DyeColor[] dyes = christmas ? new DyeColor[]{DyeColor.WHITE, DyeColor.RED, DyeColor.GREEN} : DyeColor.values();
        colors = new Material[dyes.length];
        for (int i = 0; i < dyes.length; i++) {
            colors[i] = Material.valueOf(dyes[i].name() + "_" + suffix);
            members.add(colors[i]);
        }
    }
    public NamespacedKey key() { return key; }
    public String title() { return title; }
    public boolean christmas() { return christmas; }
    public Material base() { return colors[0]; }
    public int colorCount() { return colors.length; }
    public Material color(int phase) { return colors[Math.floorMod(phase, colors.length)]; }
    public boolean owns(Material material) { return members.contains(material); }
    public static RainbowFamily byKey(NamespacedKey key) {
        for (RainbowFamily family : values()) if (family.key.equals(key)) return family;
        throw new IllegalArgumentException("Unknown rainbow block: " + key);
    }
}
