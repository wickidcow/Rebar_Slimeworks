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
    WOOL_XMAS("rainbow_wool_xmas", "Rainbow Wool (Christmas)", "WOOL", Season.CHRISTMAS),
    GLASS_XMAS("rainbow_glass_xmas", "Rainbow Glass (Christmas)", "STAINED_GLASS", Season.CHRISTMAS),
    PANE_XMAS("rainbow_glass_pane_xmas", "Rainbow Glass Pane (Christmas)", "STAINED_GLASS_PANE", Season.CHRISTMAS),
    CLAY_XMAS("rainbow_clay_xmas", "Rainbow Clay (Christmas)", "TERRACOTTA", Season.CHRISTMAS),
    CONCRETE_XMAS("rainbow_concrete_xmas", "Rainbow Concrete (Christmas)", "CONCRETE", Season.CHRISTMAS),
    GLAZED_XMAS("rainbow_glazed_terracotta_xmas", "Rainbow Glazed Terracotta (Christmas)", "GLAZED_TERRACOTTA", Season.CHRISTMAS),
    WOOL_VALENTINE("rainbow_wool_valentine", "Rainbow Wool (Valentine's Day)", "WOOL", Season.VALENTINE),
    GLASS_VALENTINE("rainbow_glass_valentine", "Rainbow Glass (Valentine's Day)", "STAINED_GLASS", Season.VALENTINE),
    PANE_VALENTINE("rainbow_glass_pane_valentine", "Rainbow Glass Pane (Valentine's Day)", "STAINED_GLASS_PANE", Season.VALENTINE),
    CLAY_VALENTINE("rainbow_clay_valentine", "Rainbow Clay (Valentine's Day)", "TERRACOTTA", Season.VALENTINE),
    CONCRETE_VALENTINE("rainbow_concrete_valentine", "Rainbow Concrete (Valentine's Day)", "CONCRETE", Season.VALENTINE),
    GLAZED_VALENTINE("rainbow_glazed_terracotta_valentine", "Rainbow Glazed Terracotta (Valentine's Day)", "GLAZED_TERRACOTTA", Season.VALENTINE),
    WOOL_HALLOWEEN("rainbow_wool_halloween", "Rainbow Wool (Halloween)", "WOOL", Season.HALLOWEEN),
    GLASS_HALLOWEEN("rainbow_glass_halloween", "Rainbow Glass (Halloween)", "STAINED_GLASS", Season.HALLOWEEN),
    PANE_HALLOWEEN("rainbow_glass_pane_halloween", "Rainbow Glass Pane (Halloween)", "STAINED_GLASS_PANE", Season.HALLOWEEN),
    CLAY_HALLOWEEN("rainbow_clay_halloween", "Rainbow Clay (Halloween)", "TERRACOTTA", Season.HALLOWEEN),
    CONCRETE_HALLOWEEN("rainbow_concrete_halloween", "Rainbow Concrete (Halloween)", "CONCRETE", Season.HALLOWEEN),
    GLAZED_HALLOWEEN("rainbow_glazed_terracotta_halloween", "Rainbow Glazed Terracotta (Halloween)", "GLAZED_TERRACOTTA", Season.HALLOWEEN);

    public enum Season { NORMAL, CHRISTMAS, VALENTINE, HALLOWEEN }
    private final NamespacedKey key;
    private final String title;
    private final Season season;
    private final Material whiteBase;
    private final Material[] colors;
    private final EnumSet<Material> members = EnumSet.noneOf(Material.class);

    RainbowFamily(String id, String title, String suffix) {
        this(id, title, suffix, Season.NORMAL);
    }

    RainbowFamily(String id, String title, String suffix, Season season) {
        this.season = season;
        this.whiteBase = Material.valueOf("WHITE_" + suffix);
        this.key = new NamespacedKey("slimeworks", id);
        this.title = title;
        DyeColor[] dyes = switch (season) {
            case NORMAL -> DyeColor.values();
            case CHRISTMAS -> new DyeColor[]{DyeColor.WHITE, DyeColor.RED, DyeColor.GREEN};
            case VALENTINE -> new DyeColor[]{DyeColor.PINK, DyeColor.MAGENTA};
            case HALLOWEEN -> new DyeColor[]{DyeColor.ORANGE, DyeColor.BLACK};
        };
        colors = new Material[dyes.length];
        for (int i = 0; i < dyes.length; i++) {
            colors[i] = Material.valueOf(dyes[i].name() + "_" + suffix);
            members.add(colors[i]);
        }
    }
    public NamespacedKey key() { return key; }
    public String title() { return title; }
    public boolean christmas() { return season == Season.CHRISTMAS; }
    public Season season() { return season; }
    public Material whiteBase() { return whiteBase; }
    public Material base() { return colors[0]; }
    public int colorCount() { return colors.length; }
    public Material color(int phase) { return colors[Math.floorMod(phase, colors.length)]; }
    public boolean owns(Material material) { return members.contains(material); }
    public static RainbowFamily byKey(NamespacedKey key) {
        for (RainbowFamily family : values()) if (family.key.equals(key)) return family;
        throw new IllegalArgumentException("Unknown rainbow block: " + key);
    }
}
