package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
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

import java.util.Locale;

/**
 * Single-interaction, synchronous 3x3 dispenser crafting. No machine tick or chunk scan.
 *
 * Each invocation builds a complete proposed inventory, verifies output capacity,
 * then commits it with setContents once. Canceled interactions do not mutate state.
 */
public final class EnhancedCraftingListener implements Listener {
    private static final GridPattern GOLD_PAN = new GridPattern(
            "minecraft:stone", "minecraft:bowl", "minecraft:stone",
            "minecraft:stone", "minecraft:stone", "minecraft:stone",
            null, null, null
    );

    private final SlimeworksItems items;

    public EnhancedCraftingListener(SlimeworksItems items) {
        this.items = items;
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
        event.setCancelled(true); // this multiblock intercepts only the actual table-over-dispenser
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

        String[] keys = new String[9];
        for (int i = 0; i < 9; i++) keys[i] = ingredientId(before[i]);

        if (!GOLD_PAN.matches(keys)) {
            notice(player, "Unrecognized recipe. See Slimeworks > Tools > Gold Pan.", NamedTextColor.GRAY);
            return;
        }

        ItemStack[] after = cloneContents(before);
        for (int i = 0; i < 9; i++) {
            if (GOLD_PAN.at(i) == null) continue;
            ItemStack input = after[i];
            if (input == null || input.getAmount() < 1) return;
            if (input.getAmount() == 1) after[i] = null;
            else input.setAmount(input.getAmount() - 1);
        }

        // Never consume ingredients unless the output fits in this dispenser.
        if (!addResult(after, items.goldPan())) {
            notice(player, "Output is blocked; no ingredients were consumed.", NamedTextColor.RED);
            return;
        }

        // Paper main-thread event: no scheduling or additional mutation between plan and commit.
        inventory.setContents(after);
        notice(player, "Crafted Gold Pan x1. Retrieve it from the dispenser.", NamedTextColor.GREEN);
    }

    private static ItemStack[] cloneContents(ItemStack[] source) {
        ItemStack[] target = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            target[i] = source[i] == null ? null : source[i].clone();
        }
        return target;
    }

    private static boolean addResult(ItemStack[] slots, ItemStack result) {
        for (ItemStack stack : slots) {
            if (stack != null && !stack.getType().isAir() && stack.isSimilar(result)
                    && stack.getAmount() <= stack.getMaxStackSize() - result.getAmount()) {
                stack.setAmount(stack.getAmount() + result.getAmount());
                return true;
            }
        }
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null || slots[i].getType().isAir()) {
                slots[i] = result.clone();
                return true;
            }
        }
        return false;
    }

    private static String ingredientId(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        if (RebarItem.isRebarItem(stack) || stack.hasItemMeta()) {
            // Don't consume another addon's custom items even if their base material matches.
            return "invalid:custom_ingredient";
        }
        return "minecraft:" + stack.getType().name().toLowerCase(Locale.ROOT);
    }

    private static void notice(Player player, String text, NamedTextColor color) {
        player.sendActionBar(Component.text(text, color));
    }
}
