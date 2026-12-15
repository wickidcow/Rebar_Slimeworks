package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;

/**
 * Inactive, one-transfer-at-a-time Core Cargo preflight.
 *
 * This is NOT an automated cargo machine, item, scheduler or durable transaction.
 * Future integration needs authenticated owners, loaded topology, energy receipts,
 * persistent intent/CAS and protected commit/rollback semantics before any write.
 *
 * All work is bounded to two local inventories of at most 54 slots each.
 * No chunk tickets, network traversal, catch-up jobs or per-world registry.
 */
public final class CargoTransferPlanner {
    private static final int MAX_SLOTS = 54;
    private CargoTransferPlanner() {}

    public enum Status { READY, INVALID_REQUEST, SOURCE_UNAVAILABLE, INPUT_MISSING, OUTPUT_BLOCKED }

    public record Result(Status status, Transfer transfer) {
        public Result {
            Objects.requireNonNull(status, "status");
            if ((status == Status.READY) != (transfer != null))
                throw new IllegalArgumentException("A ready transfer requires a plan");
        }
    }

    /**
     * Holds ONLY private snapshots and a destination proposal. No constructor
     * performs an inventory write, and accessors cannot mutate the saved plans.
     * The Inventory reference is an identity, never authority to commit.
     */
    public record Transfer(Inventory source, int sourceSlot, int amount,
                    ItemStack[] sourceBefore, ItemStack[] sourceAfter,
                    OutputChestSupport.Delivery destination) {
        public Transfer {
            Objects.requireNonNull(source);
            Objects.requireNonNull(destination);
            if (sourceSlot < 0 || sourceBefore == null || sourceSlot >= sourceBefore.length ||
                    sourceAfter == null || sourceBefore.length != sourceAfter.length ||
                    amount < 1 || amount > 64)
                throw new IllegalArgumentException("Invalid cargo plan");
            sourceBefore = copy(sourceBefore);
            sourceAfter = copy(sourceAfter);
        }

        @Override public ItemStack[] sourceBefore() { return copy(sourceBefore); }
        @Override public ItemStack[] sourceAfter() { return copy(sourceAfter); }
    }

    /**
     * Snapshot one explicit slot and one explicit destination, never a route.
     * The caller must supply a genuine expected native template when moving
     * Slimeworks items; cosmetic model names are insufficient. An incomplete
     * or stale selection returns a status and performs NO writes.
     */
    public static Result prepare(Inventory source, Inventory destination, int sourceSlot,
                          ItemStack expected, int amount) {
        // Never inspect even an Inventory holder on a different thread.
        if (!Bukkit.isPrimaryThread()) return new Result(Status.SOURCE_UNAVAILABLE, null);
        if (source == null || destination == null || source == destination ||
                source instanceof DoubleChestInventory || destination instanceof DoubleChestInventory ||
                expected == null || expected.getType() == Material.AIR ||
                expected.getAmount() != 1 || amount < 1 ||
                amount > Math.min(64, expected.getMaxStackSize())) {
            return new Result(Status.INVALID_REQUEST, null);
        }
        try {
            Block from = safeBlock(source), to = safeBlock(destination);
            if (from == null || to == null || from.equals(to)) {
                return new Result(Status.SOURCE_UNAVAILABLE, null);
            }
            int sourceSize = source.getSize(), destinationSize = destination.getSize();
            int sourceLimit = source.getMaxStackSize(), destinationLimit = destination.getMaxStackSize();
            if (sourceSize < 1 || sourceSize > MAX_SLOTS ||
                    destinationSize < 1 || destinationSize > MAX_SLOTS ||
                    sourceSlot < 0 || sourceSlot >= sourceSize ||
                    sourceLimit < 1 || destinationLimit < 1)
                return new Result(Status.INVALID_REQUEST, null);

            ItemStack[] before = copy(source.getContents());
            if (before.length != sourceSize || !valid(before, sourceLimit))
                return new Result(Status.INVALID_REQUEST, null);

            ItemStack actual = before[sourceSlot];
            if (actual == null || actual.getType().isAir() ||
                    !actual.isSimilar(expected) || actual.getAmount() < amount)
                return new Result(Status.INPUT_MISSING, null);
            if (amount > destinationLimit)
                return new Result(Status.OUTPUT_BLOCKED, null);

            ItemStack moved = actual.clone();
            moved.setAmount(amount);
            ItemStack[] after = copy(before);
            if (actual.getAmount() == amount) after[sourceSlot] = null;
            else after[sourceSlot].setAmount(actual.getAmount() - amount);

            // Existing shared insertion logic uses strict isSimilar metadata
            // equality and rejects malformed occupied slots or insufficient
            // aggregate space. Its Delivery owns deep defensive snapshots.
            OutputChestSupport.Delivery output = OutputChestSupport.previewInsertion(destination, moved);
            if (output == null || output.before().length != destinationSize)
                return new Result(Status.OUTPUT_BLOCKED, null);
            return new Result(Status.READY,
                    new Transfer(source, sourceSlot, amount, before, after, output));
        } catch (RuntimeException unsupported) {
            // Unknown holder, stale chunk, changed inventory API, or unreadable
            // item is NOT permission to invent a fallback or consume an item.
            return new Result(Status.SOURCE_UNAVAILABLE, null);
        }
    }

    private static Block safeBlock(Inventory inventory) {
        if (!(inventory.getHolder(false) instanceof BlockInventoryHolder holder))
            return null;
        Block block = holder.getBlock();
        if (!SingleInputMachine.available(block))
            return null;
        var state = block.getState();
        if (!(state instanceof org.bukkit.block.Container container) ||
                !(state instanceof org.bukkit.block.TileState tile) ||
                PoweredMachineLifecycleGuard.inspectState(state) !=
                        PoweredMachineLifecycleGuard.Disposition.ORDINARY) return null;
        // Specialized inventories (furnaces, brewing, crafters, hoppers, etc.)
        // have slot-specific rules. Generic inventory insertion must not
        // bypass those rules. Only basic, unrestricted containers are in scope.
        boolean basicStorage = switch (state.getType()) {
            case CHEST, TRAPPED_CHEST, BARREL, DISPENSER, DROPPER -> true;
            default -> false;
        };
        if (!basicStorage) return null;
        // No actor/key or loot-generation authorization exists in this planner.
        // Refuse before reading any inventory contents: a pending loot table
        // can populate on access, and a vanilla lock is not an ordinary store.
        if (container.isLocked() ||
                (state instanceof org.bukkit.loot.Lootable lootable && lootable.hasLootTable()))
            return null;
        // Even opaque foreign tile-PDC keys can represent protected ownership.
        // Never adopt a third-party chest, an Output Chest, or a reserved
        // future powered tile as an ordinary Cargo endpoint.
        if (!tile.getPersistentDataContainer().getKeys().isEmpty()) return null;
        if (state instanceof Chest chest &&
                (!(chest.getBlockData() instanceof org.bukkit.block.data.type.Chest data) ||
                        data.getType() != Type.SINGLE)) return null;
        return block;
    }

    private static boolean valid(ItemStack[] stacks, int limit) {
        for (ItemStack item : stacks) {
            if (item == null || item.getType().isAir()) continue;
            if (item.getAmount() < 1 || item.getAmount() > Math.min(limit, item.getMaxStackSize()))
                return false;
        }
        return true;
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(item -> item == null ? null : item.clone())
                .toArray(ItemStack[]::new);
    }
}
