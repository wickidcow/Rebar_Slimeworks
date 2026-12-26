package com.wickidcow.slimeworks;

import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Candidate native shape catalog. Not registered on a production server until
 * the renderer, placement, recipes and resource-pack gates are satisfied.
 */
public enum RainbowShapeFamily {
    SLAB("rainbow_slab", Material.STONE_SLAB, RainbowFamily.CONCRETE),
    STAIRS("rainbow_stairs", Material.STONE_STAIRS, RainbowFamily.CONCRETE),
    SLAB_XMAS("rainbow_slab_xmas", Material.STONE_SLAB, RainbowFamily.CONCRETE_XMAS),
    STAIRS_XMAS("rainbow_stairs_xmas", Material.STONE_STAIRS, RainbowFamily.CONCRETE_XMAS),
    SLAB_VALENTINE("rainbow_slab_valentine", Material.STONE_SLAB, RainbowFamily.CONCRETE_VALENTINE),
    STAIRS_VALENTINE("rainbow_stairs_valentine", Material.STONE_STAIRS, RainbowFamily.CONCRETE_VALENTINE),
    SLAB_HALLOWEEN("rainbow_slab_halloween", Material.STONE_SLAB, RainbowFamily.CONCRETE_HALLOWEEN),
    STAIRS_HALLOWEEN("rainbow_stairs_halloween", Material.STONE_STAIRS, RainbowFamily.CONCRETE_HALLOWEEN);

    private final NamespacedKey key;
    private final Material carrier;
    private final RainbowFamily concrete;
    private final Map<VisualState, Key[]> models;

    private record VisualState(Slab.Type slab, org.bukkit.block.data.Bisected.Half half,
                               org.bukkit.block.BlockFace facing, Stairs.Shape shape) {}

    RainbowShapeFamily(String id, Material carrier, RainbowFamily concrete) {
        this.key = new NamespacedKey("slimeworks", id);
        this.carrier = carrier;
        this.concrete = concrete;
        var table = new HashMap<VisualState, Key[]>();
        if (carrier == Material.STONE_SLAB) {
            for (var type : Slab.Type.values())
                table.put(new VisualState(type, null, null, null), keys("slab", lower(type)));
        } else {
            for (var half : org.bukkit.block.data.Bisected.Half.values())
                for (var facing : java.util.List.of(org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.EAST,
                        org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.WEST))
                    for (var shape : Stairs.Shape.values())
                        table.put(new VisualState(null, half, facing, shape),
                                keys("stairs", lower(half) + "/" + lower(facing) + "/" + lower(shape)));
        }
        models = Map.copyOf(table);
    }

    private Key[] keys(String kind, String state) {
        Key[] result = new Key[concrete.colorCount()];
        for (int phase = 0; phase < result.length; phase++) {
            String color = concrete.color(phase).getKey().getKey().replaceFirst("_concrete$", "");
            result[phase] = Key.key("slimeworks:prototype/rainbow_shapes/" + kind + "/" + color + "/" + state);
        }
        return result;
    }

    private static String lower(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    public NamespacedKey key() { return key; }
    public Material carrier() { return carrier; }
    public RainbowFamily concrete() { return concrete; }
    public int phaseIndex(int phase) { return Math.floorMod(phase, concrete.colorCount()); }
    public int stateCount() { return models.size(); }

    /** Null means that the physical carrier no longer matches this native block. */
    public Key model(BlockData data, int phase) {
        if (data == null || data.getMaterial() != carrier) return null;
        VisualState state;
        if (data instanceof Slab slab) state = new VisualState(slab.getType(), null, null, null);
        else if (data instanceof Stairs stairs)
            state = new VisualState(null, stairs.getHalf(), stairs.getFacing(), stairs.getShape());
        else return null;
        Key[] variants = models.get(state);
        return variants == null ? null : variants[phaseIndex(phase)];
    }

    public static RainbowShapeFamily byKey(NamespacedKey key) {
        for (var family : values()) if (family.key.equals(key)) return family;
        throw new IllegalArgumentException("Unknown rainbow shape: " + key);
    }
}
