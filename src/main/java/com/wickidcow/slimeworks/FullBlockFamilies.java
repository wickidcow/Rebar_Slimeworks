package com.wickidcow.slimeworks;

import org.bukkit.Material;
import java.util.ArrayList;
import java.util.List;

/** Explicit equivalent full blocks shared by processing catalogs.
 * No substring matching that could turn slabs, stairs, ore or infested
 * blocks into full-resource outputs. Reviewed when a new platform is added. */
public final class FullBlockFamilies {
    private FullBlockFamilies() {}
    public static final List<Material> SAND_STONE = List.of(
            Material.COBBLESTONE, Material.MOSSY_COBBLESTONE,
            Material.STONE, Material.SMOOTH_STONE,
            Material.STONE_BRICKS, Material.MOSSY_STONE_BRICKS,
            Material.CRACKED_STONE_BRICKS, Material.CHISELED_STONE_BRICKS,
            Material.ANDESITE, Material.POLISHED_ANDESITE,
            Material.DIORITE, Material.POLISHED_DIORITE,
            Material.GRANITE, Material.POLISHED_GRANITE,
            Material.COBBLED_DEEPSLATE, Material.DEEPSLATE, Material.POLISHED_DEEPSLATE,
            Material.DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS,
            Material.DEEPSLATE_TILES, Material.CRACKED_DEEPSLATE_TILES, Material.CHISELED_DEEPSLATE,
            Material.TUFF, Material.POLISHED_TUFF, Material.TUFF_BRICKS,
            Material.CHISELED_TUFF, Material.CHISELED_TUFF_BRICKS);
    public static final List<Material> BLACKSTONE = List.of(
            Material.BLACKSTONE, Material.POLISHED_BLACKSTONE, Material.POLISHED_BLACKSTONE_BRICKS,
            Material.CRACKED_POLISHED_BLACKSTONE_BRICKS, Material.CHISELED_POLISHED_BLACKSTONE);
    public static final List<Material> SANDSTONE = List.of(
            Material.SANDSTONE, Material.CUT_SANDSTONE, Material.CHISELED_SANDSTONE, Material.SMOOTH_SANDSTONE);
    public static final List<Material> RED_SANDSTONE = List.of(
            Material.RED_SANDSTONE, Material.CUT_RED_SANDSTONE, Material.CHISELED_RED_SANDSTONE, Material.SMOOTH_RED_SANDSTONE);
    public static final List<Material> QUARTZ = List.of(
            Material.QUARTZ_BLOCK, Material.CHISELED_QUARTZ_BLOCK, Material.QUARTZ_PILLAR,
            Material.QUARTZ_BRICKS, Material.SMOOTH_QUARTZ);

    public static List<Material> stones() {
        var all = new ArrayList<>(SAND_STONE);
        all.addAll(BLACKSTONE);
        return List.copyOf(all);
    }
}
