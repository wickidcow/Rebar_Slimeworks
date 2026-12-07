package com.wickidcow.slimeworks;

import org.bukkit.block.Block;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.Player;

/**
 * Claim-protection bridge for a Slimeworks direct slab merge. An integrating
 * plugin registers exactly one implementation with Bukkit's ServicesManager.
 * It must explicitly authorize this player changing THIS existing block,
 * consulting every applicable protection/claim policy. A general permission
 * or a right-click allowance alone is not sufficient.
 *
 * Called synchronously with detached proposed block data. Implementations
 * must not change the world, inventory, or dispatch a synthetic placement
 * event: Rebar rejects vanilla placement into an existing native block.
 * Return false for unknown/unavailable protection decisions.
 */
@FunctionalInterface
public interface RainbowSlabMergeProtection {
    boolean canMerge(Player player, Block block, Slab before, Slab after);
}
