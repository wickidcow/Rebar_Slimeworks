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

        if (!(bottom.getState() instanceof Dispenser dispenser)) return;
        Inventory inventory = dispenser.getInventory();
        ItemStack[] before = inventory.getContents();
        if (before.length != 9) {
            notice(player, "Unexpected dispenser inventory size; crafting stopped.", NamedTextColor.RED);
            return;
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
            if (plan.status() == CraftingTransaction.Status.PATTERN_MISMATCH) {
                notice(player, "Unrecognized recipe. See Slimeworks > Tools > Gold Pan.", NamedTextColor.GRAY);
            } else if (plan.status() == CraftingTransaction.Status.OUTPUT_BLOCKED) {
                notice(player, "Output is blocked; no ingredients were consumed.", NamedTextColor.RED);
            } else {
                notice(player, "Invalid dispenser inventory; no ingredients were consumed.", NamedTextColor.RED);
            }
            return;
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
            notice(player, "Inventory changed while crafting; try again.", NamedTextColor.RED);
            return;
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
            notice(player, "Crafting failed without confirmation; check dispenser contents.", NamedTextColor.RED);
            return;
        }
        notice(player, "Crafted Gold Pan x1. Retrieve it from the dispenser.", NamedTextColor.GREEN);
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
