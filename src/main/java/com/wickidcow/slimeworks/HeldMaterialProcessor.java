package com.wickidcow.slimeworks;

import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/** Shared bounded transaction for click-driven held-item machines. */
public final class HeldMaterialProcessor {
    private HeldMaterialProcessor() {}
    public enum Status { CRAFTED, INPUT_MISSING, INVALID_STRUCTURE, INVALID_INVENTORY, OUTPUT_BLOCKED, CHANGED, COMMIT_FAILED }

    /** All possible outcomes must fit before the selector is called, exactly once. */
    public static Status process(PlayerInventory inventory, ItemStack expectedHand, Block outputAnchor,
                                 List<ItemStack> outcomes, IntSupplier select, BooleanSupplier structure,
                                 OutputChestSupport chests, Logger logger, String context) {
        if (!SingleInputMachine.available(outputAnchor)) return Status.INVALID_STRUCTURE;
        Objects.requireNonNull(inventory);
        if (expectedHand == null || expectedHand.getType().isAir()) return Status.INPUT_MISSING;
        if (outcomes == null || outcomes.isEmpty() || outcomes.size() > 9) return Status.INVALID_INVENTORY;
        if (!structure.getAsBoolean()) return Status.INVALID_STRUCTURE;
        int held = inventory.getHeldItemSlot();
        ItemStack[] before = copy(inventory.getStorageContents());
        if (before.length != 36 || held < 0 || held > 8) return Status.INVALID_INVENTORY;
        ItemStack actual = before[held];
        if (!Objects.equals(actual, expectedHand)) return Status.CHANGED;
        int limit = inventory.getMaxStackSize();
        if (limit < 1) return Status.INVALID_INVENTORY;
        for (ItemStack stack : before) {
            if (stack != null && !stack.getType().isAir() &&
                    (stack.getAmount() < 1 || stack.getAmount() > Math.min(limit, stack.getMaxStackSize())))
                return Status.INVALID_INVENTORY;
        }
        ItemStack[] debited = copy(before);
        if (actual.getAmount() == 1) debited[held] = null;
        else debited[held].setAmount(actual.getAmount() - 1);

        var route = chests == null ? new OutputChestSupport.Route(true, null)
                : chests.resolveNearby(outputAnchor);
        if (!route.resolved()) return Status.CHANGED;
        var chest = route.chest();
        Inventory destination = chest == null ? null : chest.getInventory();
        ItemStack[] outputBefore = destination == null ? debited : copy(destination.getContents());
        int outputLimit = destination == null ? limit : destination.getMaxStackSize();
        if (outputLimit < 1) return Status.OUTPUT_BLOCKED;

        // Never allow selective-capacity retries to bias random results.
        for (ItemStack outcome : outcomes) {
            if (WorldItems.blocked(outputAnchor.getWorld(), actual, outcome)) return Status.OUTPUT_BLOCKED;
            if (!OutputChestSupport.insertResult(outputBefore, outcome, outputLimit, false))
                return Status.OUTPUT_BLOCKED;
        }
        if (!SingleInputMachine.available(outputAnchor) ||
                !structure.getAsBoolean() ||
                (chests != null && !chests.routeStillMatches(outputAnchor, route)) ||
                inventory.getHeldItemSlot() != held ||
                inventory.getMaxStackSize() != limit ||
                (destination != null && destination.getMaxStackSize() != outputLimit) ||
                !Arrays.equals(before, inventory.getStorageContents()) ||
                (destination != null && !Arrays.equals(outputBefore, destination.getContents())))
            return Status.CHANGED;
        int selected = select.getAsInt();
        // A random callback is allowed to observe the world, not silently
        // change the inventory limits that made this roll admissible.
        if (inventory.getMaxStackSize() != limit ||
                (destination != null && destination.getMaxStackSize() != outputLimit))
            return Status.CHANGED;
        if (selected < 0 || selected >= outcomes.size()) throw new IllegalStateException("Outcome index out of range");
        ItemStack[] outputAfter = copy(outputBefore);
        if (!OutputChestSupport.insertResult(outputAfter, outcomes.get(selected), outputLimit, true))
            return Status.CHANGED;
        if (!SingleInputMachine.available(outputAnchor) ||
                !structure.getAsBoolean() ||
                (chests != null && !chests.routeStillMatches(outputAnchor, route)) ||
                inventory.getHeldItemSlot() != held ||
                inventory.getMaxStackSize() != limit ||
                (destination != null && destination.getMaxStackSize() != outputLimit) ||
                !Arrays.equals(before, inventory.getStorageContents()) ||
                (destination != null && !Arrays.equals(outputBefore, destination.getContents())))
            return Status.CHANGED;
        String location = context + " at " + outputAnchor.getLocation();
        if (destination == null) {
            return ExternalInventoryCommit.commitStorageOnly(inventory, before, outputAfter, logger, location)
                    ? Status.CRAFTED : Status.COMMIT_FAILED;
        }
        var delivery = new OutputChestSupport.Delivery(destination, outputBefore, outputAfter);
        return ExternalInventoryCommit.commitStorage(inventory, before, debited, delivery,
                logger, location,
                () -> true, // Player storage is guarded by exact storage snapshots.
                () -> SingleInputMachine.available(outputAnchor) && structure.getAsBoolean() &&
                        chests.routeStillMatches(outputAnchor, route))
                ? Status.CRAFTED : Status.COMMIT_FAILED;
    }
    private static ItemStack[] copy(ItemStack[] items) {
        return Arrays.stream(items).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }
}
