package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Arrays;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Click-driven 3x3 dispenser processing. No tick scans or unsafe async access.
 * A pure planner preflights the complete operation before any inventory writes.
 *
 * Limitation: inventory.setContents is a Bukkit operation, not a durable database
 * transaction. Restart, hopper, plugin claim, and rapid-click integration tests
 * are still required before treating this as production-verified.
 */
public final class EnhancedCraftingListener implements Listener {
    private static final GridPattern GOLD_PAN = new GridPattern(
            "minecraft:stone", "minecraft:bowl", "minecraft:stone",
            "minecraft:stone", "minecraft:stone", "minecraft:stone",
            null, null, null
    );

    private final SlimeworksItems items;
    private final Logger logger;

    public EnhancedCraftingListener(SlimeworksItems items, Logger logger) {
        this.items = items;
        this.logger = logger;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.useInteractedBlock() == Event.Result.DENY) return;

        Block top = event.getClickedBlock();
        if (top == null || top.getType() != Material.CRAFTING_TABLE) return;
        Block bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER) return;

        Player player = event.getPlayer();
        event.setCancelled(true);
        if (!player.hasPermission("slimeworks.craft.use")) {
            notice(player, "You do not have permission to use Slimeworks crafting.", NamedTextColor.RED);
            return;
        }

        Outcome outcome = craft(top);
        switch (outcome) {
            case CRAFTED -> notice(player, "Crafted Gold Pan x1. Retrieve it from the dispenser.", NamedTextColor.GREEN);
            case PATTERN_MISMATCH -> notice(player, "Unrecognized recipe. See Slimeworks > Tools > Gold Pan.", NamedTextColor.GRAY);
            case OUTPUT_BLOCKED -> notice(player, "Output is blocked; no ingredients were consumed.", NamedTextColor.RED);
            case INSUFFICIENT_INGREDIENTS -> notice(player, "Not enough ingredients; no items were consumed.", NamedTextColor.GRAY);
            case INVALID_INVENTORY -> notice(player, "Invalid dispenser inventory; no ingredients were consumed.", NamedTextColor.RED);
            case CHANGED -> notice(player, "Inventory changed while crafting; try again.", NamedTextColor.RED);
            case COMMIT_FAILED -> notice(player, "Crafting failed without confirmation; check dispenser contents.", NamedTextColor.RED);
            case INVALID_STRUCTURE -> { /* Structure no longer exists. */ }
        }
    }

    public enum Outcome {
        CRAFTED, INVALID_STRUCTURE, PATTERN_MISMATCH, INSUFFICIENT_INGREDIENTS, OUTPUT_BLOCKED,
        INVALID_INVENTORY, CHANGED, COMMIT_FAILED
    }

    /**
     * Machine operation on the owning server thread. The event entry point is
     * responsible for interaction authorization before invoking this operation.
     * Also exercised directly by the isolated native-server test plugin.
     */
    public Outcome craft(Block top) {
        if (top == null || top.getType() != Material.CRAFTING_TABLE) return Outcome.INVALID_STRUCTURE;
        Block bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER ||
                !(bottom.getState() instanceof Dispenser dispenser)) return Outcome.INVALID_STRUCTURE;
        Inventory inventory = dispenser.getInventory();
        // Bukkit implementations may return live stack references: copy before
        // planning so the recheck and rollback use an independent snapshot.
        ItemStack[] before = cloneContents(inventory.getContents());
        if (before.length != 9) {
            return Outcome.INVALID_INVENTORY;
        }

        // Matching real metadata matters: renamed tools or other plugin items
        // are never silently treated as vanilla Stone/Bowl.
        ItemStack result = items.goldPan();
        CraftingTransaction.Slot[] slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < 9; i++) {
            ItemStack current = before[i];
            if (current == null || current.getType().isAir()) {
                slots[i] = new CraftingTransaction.Slot(null, 0, 0, false);
            } else {
                slots[i] = new CraftingTransaction.Slot(
                        ingredientId(current),
                        current.getAmount(),
                        current.getMaxStackSize(),
                        current.isSimilar(result)
                );
            }
        }

        CraftingTransaction.Plan plan = CraftingTransaction.plan(
                GOLD_PAN, slots, result.getAmount(), result.getMaxStackSize()
        );
        if (plan.status() != CraftingTransaction.Status.READY) {
            return switch (plan.status()) {
                case PATTERN_MISMATCH -> Outcome.PATTERN_MISMATCH;
                case INSUFFICIENT_INPUT -> Outcome.INSUFFICIENT_INGREDIENTS;
                case OUTPUT_BLOCKED -> Outcome.OUTPUT_BLOCKED;
                case INVALID_STACK -> Outcome.INVALID_INVENTORY;
                case READY -> throw new IllegalStateException("Unexpected ready plan");
            };
        }

        ItemStack[] after = cloneContents(before);
        for (int i = 0; i < 9; i++) {
            int remaining = plan.remainingAt(i);
            if (remaining == 0) {
                after[i] = null;
            } else {
                after[i].setAmount(remaining);
            }
        }
        int outputSlot = plan.outputSlot();
        if (plan.mergeWithExisting()) {
            ItemStack stack = after[outputSlot];
            stack.setAmount(stack.getAmount() + result.getAmount());
        } else {
            after[outputSlot] = result;
        }

        // Recheck the snapshot after planning. This is still the same server
        // thread, but rejects unexpected synchronous inventory changes.
        if (!Arrays.equals(before, inventory.getContents())) {
            return Outcome.CHANGED;
        }

        try {
            inventory.setContents(after);
        } catch (RuntimeException exception) {
            logger.severe("Enhanced Crafting Table inventory commit failed; attempting rollback: " + exception);
            try {
                inventory.setContents(before);
            } catch (RuntimeException rollback) {
                logger.severe("Enhanced Crafting Table inventory rollback FAILED; investigate dispenser at "
                        + bottom.getLocation() + ": " + rollback);
            }
            return Outcome.COMMIT_FAILED;
        }
        return Outcome.CRAFTED;
    }

    private static ItemStack[] cloneContents(ItemStack[] source) {
        ItemStack[] target = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            target[i] = source[i] == null ? null : source[i].clone();
        }
        return target;
    }

    private static String ingredientId(ItemStack stack) {
        if (RebarItem.isRebarItem(stack) || stack.hasItemMeta()) {
            return "invalid:custom_ingredient";
        }
        return "minecraft:" + stack.getType().name().toLowerCase(Locale.ROOT);
    }

    private static void notice(Player player, String text, NamedTextColor color) {
        player.sendActionBar(Component.text(text, color));
    }
}
