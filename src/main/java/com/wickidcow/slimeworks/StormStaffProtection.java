package com.wickidcow.slimeworks;

import org.bukkit.entity.Player;

/**
 * Server-specific protection bridge. No implementation is bundled.
 * Decide whether this player may invoke the Storm Staff throughout the
 * entire immutable impact volume, not merely at its center. Consult all
 * applicable claims, PvP, managed entities and block/effect policies.
 * Return false on unknown policy or when coverage cannot be established.
 * Callback must be synchronous, read-only and bounded; never load chunks,
 * modify state, or dispatch fake player events. This is preflight only;
 * actual effect-specific authorization is still required at execution.
 */
@FunctionalInterface
public interface StormStaffProtection {
    boolean canStrike(Player player, StormStaffImpact impact);
}
