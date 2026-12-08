package com.wickidcow.slimeworks;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Shared, conservative terrain fallback for event-only self-targeted staves.
 * Capture and revalidate on the Paper primary thread; never load a chunk.
 */
record StaffTerrain(Block block, Material originalType) {
    static boolean allowed(Material type) {
        return type == Material.STONE || type == Material.COBBLESTONE ||
                type == Material.DIRT || type == Material.GRASS_BLOCK;
    }

    static StaffTerrain capture(Block block) {
        if (block == null || !loaded(block)) return null;
        Material type = block.getType();
        return allowed(type) ? new StaffTerrain(block, type) : null;
    }

    static boolean current(StaffTerrain surface, Player player) {
        if (surface == null) return true; // Allowed air interaction.
        Block block = surface.block();
        return block.getWorld().equals(player.getWorld()) && loaded(block) &&
                block.getType() == surface.originalType();
    }

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }
}
