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
import java.util.UUID;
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
    /** Ordinary vanilla containers have no guaranteed per-installation UUID.
     * Capture world/position/material to reject a replaced DIFFERENT-type
     * block. Identical replacements still need a future installation owner. */
    public record Endpoint(UUID world, int x, int y, int z, Material material) {
        public Endpoint {
            Objects.requireNonNull(world, "world");
            Objects.requireNonNull(material, "material");
        }

        static Endpoint capture(Block block) {
            return new Endpoint(block.getWorld().getUID(), block.getX(), block.getY(),
                    block.getZ(), block.getType());
        }

        boolean matches(Block block) {
            return block != null && world.equals(block.getWorld().getUID()) &&
                    x == block.getX() && y == block.getY() && z == block.getZ() &&
                    material == block.getType();
        }
    }

    public record Transfer(Inventory source, int sourceSlot, int amount,
                    ItemStack[] sourceBefore, ItemStack[] sourceAfter,
                    OutputChestSupport.Delivery destination,
                    Endpoint sourceEndpoint, Endpoint destinationEndpoint,
                    int sourceLimit, int destinationLimit) {
        public Transfer {
            Objects.requireNonNull(source);
            Objects.requireNonNull(destination);
            Objects.requireNonNull(sourceEndpoint);
            Objects.requireNonNull(destinationEndpoint);
            if (sourceSlot < 0 || sourceBefore == null || sourceSlot >= sourceBefore.length ||
                    sourceAfter == null || sourceBefore.length != sourceAfter.length ||
                    amount < 1 || amount > 64 || sourceLimit < 1 || destinationLimit < 1)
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
            // A Bukkit inventory getter can synchronously invoke another
            // plugin. Capture the original live block identities BEFORE
            // reading their contents, then verify them again before READY.
            Endpoint sourceEndpoint = Endpoint.capture(from);
            Endpoint destinationEndpoint = Endpoint.capture(to);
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
            // No ready proposal may outlive a foreign ownership/lock/loot
            // callback or a slot/capacity change that occurred while planning.
            // Keep this check read-only and finite; it is NOT a durable lock.
            Block liveFrom = safeBlock(source), liveTo = safeBlock(destination);
            if (liveFrom == null || liveTo == null ||
                    !sourceEndpoint.matches(liveFrom) || !destinationEndpoint.matches(liveTo) ||
                    source.getSize() != sourceSize || destination.getSize() != destinationSize ||
                    source.getMaxStackSize() != sourceLimit ||
                    destination.getMaxStackSize() != destinationLimit ||
                    !Arrays.equals(before, source.getContents()) ||
                    !Arrays.equals(output.before(), destination.getContents()))
                return new Result(Status.SOURCE_UNAVAILABLE, null);
            return new Result(Status.READY,
                    new Transfer(source, sourceSlot, amount, before, after, output,
                            sourceEndpoint, destinationEndpoint, sourceLimit, destinationLimit));
        } catch (RuntimeException unsupported) {
            // Unknown holder, stale chunk, changed inventory API, or unreadable
            // item is NOT permission to invent a fallback or consume an item.
            return new Result(Status.SOURCE_UNAVAILABLE, null);
        }
    }

    /**
     * Read-only, phase-independent endpoint admission intended for future
     * bounded commit guards. Unlike snapshot revalidation it can be checked
     * before, between and after debit/credit without rejecting expected
     * inventory mutations. It NEVER grants a transfer or protection permission.
     *
     * Old ordinary vanilla tiles have no per-placement identity: replacing
     * a container with the same material at identical coordinates cannot
     * be distinguished here. A live Cargo network needs installation IDs
     * plus durable intent/CAS before using either endpoint for writes.
     */
    public static boolean endpointsRemainAdmitted(Transfer plan) {
        if (plan == null || !Bukkit.isPrimaryThread()) return false;
        try {
            Inventory source = plan.source();
            Inventory destination = plan.destination().inventory();
            if (source == destination || source instanceof DoubleChestInventory ||
                    destination instanceof DoubleChestInventory) return false;
            Block from = safeBlock(source), to = safeBlock(destination);
            return from != null && to != null && !from.equals(to) &&
                    plan.sourceEndpoint().matches(from) &&
                    plan.destinationEndpoint().matches(to) &&
                    source.getSize() == plan.sourceBefore().length &&
                    destination.getSize() == plan.destination().before().length &&
                    source.getMaxStackSize() == plan.sourceLimit() &&
                    destination.getMaxStackSize() == plan.destinationLimit();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /**
     * Rebuild the entire proposed debit/credit from CURRENT read-only
     * inventories and strict item identity. Reject stale changes in any slot,
     * changed placement/material, capacity, metadata, locks, or ownership.
     * This is only a pre-debit proposal check, NOT a commit, receipt, durable
     * reservation, or safe post-debit guard. No inventory is written.
     */
    public static boolean revalidateBefore(Transfer plan) {
        if (plan == null || !endpointsRemainAdmitted(plan)) return false;
        try {
            ItemStack[] before = plan.sourceBefore();
            ItemStack selected = before[plan.sourceSlot()];
            if (selected == null || selected.getType().isAir()) return false;
            ItemStack expected = selected.clone();
            expected.setAmount(1);
            Result current = prepare(plan.source(), plan.destination().inventory(),
                    plan.sourceSlot(), expected, plan.amount());
            if (current.status() != Status.READY) return false;
            Transfer fresh = current.transfer();
            return fresh.sourceEndpoint().equals(plan.sourceEndpoint()) &&
                    fresh.destinationEndpoint().equals(plan.destinationEndpoint()) &&
                    fresh.sourceLimit() == plan.sourceLimit() &&
                    fresh.destinationLimit() == plan.destinationLimit() &&
                    Arrays.equals(fresh.sourceBefore(), plan.sourceBefore()) &&
                    Arrays.equals(fresh.sourceAfter(), plan.sourceAfter()) &&
                    Arrays.equals(fresh.destination().before(), plan.destination().before()) &&
                    Arrays.equals(fresh.destination().after(), plan.destination().after());
        } catch (RuntimeException stale) {
            return false;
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
