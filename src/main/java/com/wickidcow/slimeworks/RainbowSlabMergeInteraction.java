package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.block.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.PlayerInventory;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Gated direct-face interaction adapter. Not a registered listener.
 * No default authorizer: a production integration must supply a real
 * protection decision for the proposed change to the existing native block.
 */
public final class RainbowSlabMergeInteraction {
    private RainbowSlabMergeInteraction() {}

    // Main-thread-only, shared across listener instances. A protection callback
    // must not recursively enter another candidate (even at a different block).
    private static boolean candidateActive;

    public enum Result { IGNORED, DENIED, CHANGED, MERGED, FAILED }

    @FunctionalInterface
    public interface Authorizer {
        boolean allows(Player player, Block block, Slab before, Slab after);
    }

    public static Result attempt(PlayerInteractEvent event, Authorizer authorization, Logger logger) {
        Objects.requireNonNull(authorization);
        Objects.requireNonNull(logger);
        if (!Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK ||
                event.getHand() != EquipmentSlot.HAND ||
                event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return Result.IGNORED;
        var held = event.getItem();
        if (held == null || held.getType() != Material.STONE_SLAB) return Result.IGNORED;
        Block block = event.getClickedBlock();
        if (block == null || !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                !(BlockStorage.get(block) instanceof RainbowShapeBlock shape)) return Result.IGNORED;
        if (candidateActive) {
            event.setCancelled(true);
            return Result.DENIED;
        }
        candidateActive = true;
        try {
            return attemptCandidate(event, authorization, logger, held, block, shape);
        } finally {
            candidateActive = false;
        }
    }

    private static Result attemptCandidate(PlayerInteractEvent event, Authorizer authorization, Logger logger,
                                           org.bukkit.inventory.ItemStack held, Block block, RainbowShapeBlock shape) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        int slot = inventory.getHeldItemSlot();
        GameMode mode = player.getGameMode();
        if (slot < 0 || slot > 8 || (mode != GameMode.SURVIVAL && mode != GameMode.CREATIVE) ||
                !player.isOnline() || !player.getWorld().equals(block.getWorld()) ||
                !held.equals(inventory.getItem(slot))) return Result.CHANGED;
        var plan = shape.prepareDryDirectMerge(held, event.getBlockFace(), mode == GameMode.CREATIVE);
        if (plan == null) return Result.IGNORED;

        // Claim this candidate before calling external authorization. Suppress
        // the vanilla merge even if authorization denies or the plan goes stale.
        event.setCancelled(true);
        try {
            if (!authorization.allows(player, block, plan.before(), plan.after())) return Result.DENIED;
            if (!stable(player, inventory, slot, mode, block) ||
                    !plan.isCurrent(inventory.getItem(slot), mode == GameMode.CREATIVE))
                return Result.CHANGED;
            return plan.commitAuthorized(inventory, slot, () -> {
                if (!stable(player, inventory, slot, mode, block))
                    throw new IllegalStateException("Selected hand, world or mode changed during merge");
                return mode == GameMode.CREATIVE;
            }, logger) ? Result.MERGED : Result.FAILED;
        } catch (RuntimeException failure) {
            logger.warning("SLIMEWORKS slab interaction rejected: " + failure);
            return Result.FAILED;
        } finally {
            // A provider may dispatch other events synchronously; keep this
            // claimed interaction denied even if a callback reset its flags.
            event.setCancelled(true);
        }
    }

    private static boolean stable(Player player, PlayerInventory inventory, int slot, GameMode mode, Block block) {
        return player.isOnline() && player.getWorld().equals(block.getWorld()) &&
                player.getGameMode() == mode && inventory.getHeldItemSlot() == slot;
    }
}
