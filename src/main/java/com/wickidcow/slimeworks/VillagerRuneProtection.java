package com.wickidcow.slimeworks;

import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;

/**
 * Explicit protection bridge for the future Villagers Rune. Exactly one live
 * provider must consult all applicable claim, NPC and entity-edit policies
 * for this player and this specific villager. Ordinary interaction permission
 * is not permission to erase a villager's career and trades.
 *
 * The synchronous callback is read-only: do not change the player, entity,
 * inventory or world, open trades, or dispatch synthetic interaction events.
 * Return false if any relevant protection decision is unavailable.
 * No provider is bundled by Slimeworks.
 */
@FunctionalInterface
public interface VillagerRuneProtection {
    boolean canReset(Player player, Villager villager);
}
