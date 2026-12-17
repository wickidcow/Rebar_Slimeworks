package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.research.Research;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * Single precisely aimed hostile target; no lightning entity, ignition,
 * scheduler or installed interaction handler. Paper only.
 */
public final class StormStaffDamage {
    public static final double DAMAGE = 5.0;
    public static final double MAX_IMPACT_DISTANCE = 3.0;
    private static boolean active;
    private final StormStaffCharge charge;
    private final Logger logger;
    private final Predicate<Player> research;
    private final BiConsumer<Monster, Player> damage;

    public StormStaffDamage(StormStaffCharge charge, Logger logger) {
        this(charge, logger, p -> Research.canPlayerUse(p, StormStaffCharge.ID, false),
                (victim, player) -> victim.damage(DAMAGE, player));
    }

    /** Native-test seam; production constructor uses native player-attributed damage. */
    public StormStaffDamage(StormStaffCharge charge, Logger logger, Predicate<Player> research,
                            BiConsumer<Monster, Player> damage) {
        this.charge = Objects.requireNonNull(charge);
        this.logger = Objects.requireNonNull(logger);
        this.research = Objects.requireNonNull(research);
        this.damage = Objects.requireNonNull(damage);
    }

    static boolean eligible(Monster victim, Location center) {
        if (victim == null || center == null || center.getWorld() == null ||
                !victim.isValid() || victim.isDead() || victim.isInvulnerable() ||
                victim.isInsideVehicle() || !victim.getPassengers().isEmpty() ||
                !victim.getWorld().equals(center.getWorld())) return false;
        Location at = victim.getLocation();
        return Double.isFinite(at.getX()) && Double.isFinite(at.getY()) && Double.isFinite(at.getZ()) &&
                at.distanceSquared(center) <= MAX_IMPACT_DISTANCE * MAX_IMPACT_DISTANCE &&
                center.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }

    /** Resolve one candidate from the live aim; the transaction revalidates it. */
    public StormStaffCharge.Status attemptAimed(Player player) {
        if (!Bukkit.isPrimaryThread() || active || player == null) return StormStaffCharge.Status.DENIED;
        // Acquire before permission callbacks, not just before the debit.
        active = true;
        try {
            if (!player.isOnline() || player.isDead() || player.isInsideVehicle() ||
                    (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE))
                return StormStaffCharge.Status.DENIED;
            var inventory = player.getInventory();
            int slot = inventory.getHeldItemSlot();
            if (slot < 0 || slot > 8) return StormStaffCharge.Status.INVALID;
            var held = inventory.getItem(slot);
            if (charge.remaining(held) < 1) return StormStaffCharge.Status.INVALID;
            var expected = held.clone();
            var eye = player.getEyeLocation().clone();
            if (!player.hasPermission(StormStaffAuthorization.PERMISSION) ||
                    StormStaffAuthorization.uniqueLiveProvider() == null)
                return StormStaffCharge.Status.DENIED;
            var center = StormStaffTarget.resolve(eye, eye.getDirection());
            var victim = StormStaffTarget.resolveVictim(player, center);
            if (inventory != player.getInventory() || inventory.getHeldItemSlot() != slot ||
                    !expected.equals(inventory.getItem(slot)) || !eye.equals(player.getEyeLocation()))
                return StormStaffCharge.Status.CHANGED;
            return victim == null ? StormStaffCharge.Status.DENIED : attemptLocked(player, victim, center);
        } catch (RuntimeException failure) {
            logger.warning("Storm Staff aim failed: " + failure);
            return StormStaffCharge.Status.DENIED;
        } finally {
            active = false;
        }
    }

    /**
     * The caller supplies one explicit candidate and the exact block aim;
     * both must still match the native ray before and after debit.
     * SPENT means one charge was debited and native damage was dispatched,
     * not that health necessarily decreased. No refund once dispatch starts:
     * cancellation, damage modifiers or another listener may have side effects.
     */
    public StormStaffCharge.Status attempt(Player player, LivingEntity candidate, Location expectedTarget) {
        if (!Bukkit.isPrimaryThread() || active || player == null ||
                !(candidate instanceof Monster victim) || expectedTarget == null)
            return StormStaffCharge.Status.DENIED;
        active = true;
        try {
            return attemptLocked(player, victim, expectedTarget);
        } finally {
            active = false;
        }
    }

    // Both entry points hold the same primary-thread guard throughout.
    private StormStaffCharge.Status attemptLocked(Player player, Monster victim, Location expectedTarget) {
        try {
            var center = expectedTarget.clone();
            var inventory = player.getInventory();
            int slot = inventory.getHeldItemSlot();
            if (slot < 0 || slot > 8) return StormStaffCharge.Status.INVALID;
            var held = inventory.getItem(slot);
            if (charge.remaining(held) < 1) return StormStaffCharge.Status.INVALID;
            var before = held.clone();
            if (!eligible(victim, center)) return StormStaffCharge.Status.DENIED;
            var position = player.getLocation().clone();
            var eye = player.getEyeLocation().clone();
            var victimAt = victim.getLocation().clone();
            var mode = player.getGameMode();
            var provider = StormStaffAuthorization.uniqueLiveProvider();
            if (provider == null || StormStaffTarget.resolveVictim(player, center) != victim)
                return StormStaffCharge.Status.DENIED;

            // Use the same provider registration and exact pose on both sides
            // of debit. No policy is cached across interactions.
            java.util.function.BooleanSupplier confirm = () ->
                    stable(player, inventory, slot, position, eye, mode, victim, victimAt, center) &&
                    StormStaffAuthorization.uniqueLiveProvider() == provider &&
                    research.test(player) &&
                    StormStaffAuthorization.allowsDamage(player, victim, center, logger) &&
                    research.test(player) &&
                    StormStaffAuthorization.uniqueLiveProvider() == provider &&
                    stable(player, inventory, slot, position, eye, mode, victim, victimAt, center) &&
                    StormStaffTarget.resolveVictim(player, center) == victim;

            if (!confirm.getAsBoolean()) return StormStaffCharge.Status.DENIED;
            if (!before.equals(inventory.getItem(slot))) return StormStaffCharge.Status.CHANGED;
            var result = charge.debitThen(inventory, slot, before, confirm, () -> damage.accept(victim, player));
            if (result == StormStaffCharge.Status.SPENT) showFeedback(player, center);
            return result;
        } catch (RuntimeException failure) {
            logger.warning("Storm Staff damage preflight failed: " + failure);
            return StormStaffCharge.Status.DENIED;
        }
    }

    /** One player-only cosmetic packet burst after a confirmed debit and dispatch.
     * Not a lightning entity, not a world particle broadcast, and not hit confirmation.
     * A cosmetic failure cannot change a completed transaction or grant a refund.
     */
    private void showFeedback(Player player, Location center) {
        try {
            if (!player.isOnline() || player.isDead() || !player.getWorld().equals(center.getWorld()) ||
                    !center.getWorld().isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4) ||
                    player.getLocation().distanceSquared(center) > 32.0 * 32.0) return;
            player.spawnParticle(Particle.ELECTRIC_SPARK, center.clone(), 16, 0.25, 0.35, 0.25, 0.02);
        } catch (RuntimeException ignored) {
            // Best-effort presentation only. No retry, refund or noisy log loop.
        }
    }

    private static boolean stable(Player player, PlayerInventory inventory, int slot,
                                  Location position, Location eye, GameMode mode,
                                  Monster victim, Location victimAt, Location center) {
        return player.isOnline() && !player.isDead() && !player.isInsideVehicle() &&
                (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) &&
                player.getGameMode() == mode && player.getInventory() == inventory &&
                inventory.getHeldItemSlot() == slot &&
                position.equals(player.getLocation()) && eye.equals(player.getEyeLocation()) &&
                player.getWorld().equals(center.getWorld()) &&
                victimAt.equals(victim.getLocation()) && eligible(victim, center);
    }
}
