package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.logging.Logger;

/**
 * Unregistered pre-hit authorization prerequisite for the Sword of Beheading.
 * The returned observation is only valid during the damage observation window.
 * It is neither proof of the engine's fatal weapon nor permission to deliver
 * loot. No listener, inventory debit, random roll or drop delivery is installed.
 */
public final class BeheadingAuthorization {
    public static final String PERMISSION = "slimeworks.weapons.beheading.use";
    private static final int MAX_ATTEMPTS = 4096;
    // Primary-thread only. Values do not retain the weak event keys.
    private static final WeakHashMap<EntityDamageByEntityEvent, Boolean> ATTEMPTED = new WeakHashMap<>();
    private static boolean active;
    private final BiPredicate<Player, NamespacedKey> research;
    private final Logger logger;
    private boolean warned;

    public BeheadingAuthorization(Logger logger) {
        this((player, id) -> Research.canPlayerUse(player, id, false), logger);
    }

    public BeheadingAuthorization(BiPredicate<Player, NamespacedKey> research, Logger logger) {
        this.research = Objects.requireNonNull(research);
        this.logger = Objects.requireNonNull(logger);
    }

    public BeheadingWeaponSnapshot.Observation authorize(EntityDamageByEntityEvent hit, ItemStack canonical) {
        if (!Bukkit.isPrimaryThread() || active || hit == null || hit.isCancelled() ||
                !(hit.getDamager() instanceof Player player)) return null;
        active = true;
        try {
            if (ATTEMPTED.containsKey(hit) || ATTEMPTED.size() >= MAX_ATTEMPTS) return null;
            // Capture before calling permission or research providers: a provider
            // must not be able to substitute a different held weapon unnoticed.
            var observation = BeheadingWeaponSnapshot.capture(hit, canonical);
            if (observation == null) return null;
            // Once a genuine hit is admitted, refusal, stale state and exceptions
            // are terminal for this exact event, across all gate instances.
            ATTEMPTED.put(hit, Boolean.TRUE);
            if (!player.hasPermission(PERMISSION) || !observation.isCurrentAtObservation() ||
                    !research.test(player, BeheadingWeaponSnapshot.ID) ||
                    !player.hasPermission(PERMISSION) || !observation.isCurrentAtObservation()) return null;
            return observation;
        } catch (RuntimeException failure) {
            if (!warned) {
                warned = true;
                logger.warning("Sword of Beheading authorization failed (first runtime failure): " +
                        failure.getClass().getSimpleName());
            }
            return null;
        } finally {
            active = false;
        }
    }
}
