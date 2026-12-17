package com.wickidcow.slimeworks;

import java.util.Arrays;
import java.util.List;

/**
 * Independent, version-stable Slimeworks resource ID catalog.
 *
 * This is the nine-dust progression from Sifted Ore through the Ore Washer
 * into a Smeltery. Metal records describe exact owner-pack identifiers and
 * vanilla base materials. Vanilla iron is returned as vanilla IRON_INGOT;
 * Gold Dust makes authentic Slimeworks 4-carat Gold, not vanilla Gold.
 *
 * Gameplay machines remain event-driven; this catalog has no ticking logic.
 */
public enum MetalResource {
    IRON("iron_dust", "GUNPOWDER", null, "IRON_INGOT"),
    GOLD("gold_dust", "GLOWSTONE_DUST", "gold_4k", "GOLD_INGOT"),
    COPPER("copper_dust", "GLOWSTONE_DUST", "copper_ingot", "BRICK"),
    TIN("tin_dust", "SUGAR", "tin_ingot", "IRON_INGOT"),
    SILVER("silver_dust", "SUGAR", "silver_ingot", "IRON_INGOT"),
    ALUMINUM("aluminum_dust", "SUGAR", "aluminum_ingot", "IRON_INGOT"),
    LEAD("lead_dust", "GUNPOWDER", "lead_ingot", "IRON_INGOT"),
    ZINC("zinc_dust", "SUGAR", "zinc_ingot", "IRON_INGOT"),
    MAGNESIUM("magnesium_dust", "SUGAR", "magnesium_ingot", "IRON_INGOT");

    private final String dustId;
    private final String dustBase;
    private final String ingotId; // Null: vanilla iron ingot rather than a fabricated custom ID.
    private final String ingotBase;

    MetalResource(String dustId, String dustBase, String ingotId, String ingotBase) {
        this.dustId = dustId;
        this.dustBase = dustBase;
        this.ingotId = ingotId;
        this.ingotBase = ingotBase;
    }

    public String dustId() { return dustId; }
    public String dustBase() { return dustBase; }
    public String ingotId() { return ingotId; }
    public String ingotBase() { return ingotBase; }
    public String dustKey() { return "slimeworks:" + dustId; }
    public String ingotKey() { return ingotId == null ? "minecraft:iron_ingot" : "slimeworks:" + ingotId; }
    public boolean usesNativeIngot() { return ingotId != null; }

    /** Deterministic nine-way uniform index, exactly one dust per wash. */
    public static MetalResource fromRoll(int roll) {
        if (roll < 0 || roll >= values().length) throw new IllegalArgumentException("Roll must be 0..8");
        return values()[roll];
    }

    public static List<MetalResource> all() {
        return List.of(values());
    }

    public static MetalResource fromDustId(String namespacedId) {
        return Arrays.stream(values())
                .filter(metal -> metal.dustKey().equals(namespacedId))
                .findFirst().orElse(null);
    }
}
