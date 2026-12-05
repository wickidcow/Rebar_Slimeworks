package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.Objects;

/**
 * Native Output Chest marker and bounded, event-only routing utility.
 *
 * Unlike ordinary chests, a native Output Chest has a persistent block-state
 * marker written when an authentic Rebar item is placed. The route only checks
 * four *loaded*, horizontal neighbor blocks of a machine Dispenser. No ticking,
 * chunk-loading, entity search, or world-wide state map is used.
 *
 * This milestone deliberately supports only SINGLE chests; double-chest merge
 * and explosion recovery need separate inventory-safety validation.
 */
public final class OutputChestSupport implements Listener {
    private static final BlockFace[] SIDES = {
            BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST
    };

    private final SlimeworksItems items;
    private final NamespacedKey marker;

    public OutputChestSupport(JavaPlugin plugin, SlimeworksItems items) {
        Objects.requireNonNull(plugin, "plugin");
        this.items = Objects.requireNonNull(items, "items");
        this.marker = new NamespacedKey(plugin, "output_chest_block_schema");
    }

    /**
     * Mark a real chest tile only when the placed item is an authentic native
     * Slimeworks Output Chest. Exposed for native server verification.
     */
    public boolean markPlacedBlock(Block placed, ItemStack placedItem) {
        if (placed == null || placed.getType() != Material.CHEST ||
                !RebarItem.isRebarItem(placedItem, items.outputChestKey())) {
            return false;
        }
        if (!(placed.getState() instanceof Chest state)) return false;
        if (!(state.getBlockData() instanceof org.bukkit.block.data.type.Chest chestData) ||
                chestData.getType() != Type.SINGLE) {
            return false;
        }
        state.getPersistentDataContainer().set(marker, PersistentDataType.INTEGER, 1);
        return state.update(true, false);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.canBuild() ||
                !RebarItem.isRebarItem(event.getItemInHand(), items.outputChestKey())) return;
        Block placed = event.getBlockPlaced();
        if (placed.getType() != Material.CHEST) return;
        if (!(placed.getBlockData() instanceof org.bukkit.block.data.type.Chest chestData) ||
                chestData.getType() != Type.SINGLE) {
            // Rebar's native chest cannot safely operate as a double chest yet.
            // Deny placement so the player keeps the authentic item, instead
            // of silently consuming it as an unmarked vanilla double chest.
            event.setCancelled(true);
            return;
        }
        if (!markPlacedBlock(placed, event.getItemInHand())) {
            event.setCancelled(true); // Fail closed if tile-PDC update fails.
        }
    }

    /** Preserve the native identity if vanilla drops one chest item. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        if (!isNativeChest(event.getBlockState())) return;
        for (Item dropped : event.getItems()) {
            ItemStack original = dropped.getItemStack();
            if (original != null && original.getType() == Material.CHEST) {
                dropped.setItemStack(items.outputChest());
                return; // Exactly ONE replacement, never extra drops.
            }
        }
    }

    public boolean isNativeChest(BlockState state) {
        if (!(state instanceof Chest chest) || state.getType() != Material.CHEST) return false;
        // Bukkit's single-inventory API does not cover safely merging two
        // distinct chest halves during a crafting transaction.
        if (!(chest.getBlockData() instanceof org.bukkit.block.data.type.Chest data) ||
                data.getType() != Type.SINGLE) {
            return false;
        }
        Integer version = chest.getPersistentDataContainer()
                .get(marker, PersistentDataType.INTEGER);
        return version != null && version == 1;
    }

    /** Deterministic, bounded horizontal search; never force-load a chunk. */
    public Chest findNearby(Block dispenser) {
        Objects.requireNonNull(dispenser, "dispenser");
        for (BlockFace face : SIDES) {
            Block block = dispenser.getRelative(face);
            if (!dispenser.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) {
                continue;
            }
            if (block.getType() != Material.CHEST) continue;
            BlockState state = block.getState();
            if (isNativeChest(state)) return (Chest) state;
        }
        return null;
    }

    /**
     * Immutable-SNAPSHOT delivery proposal. Never modifies the live inventory.
     * Caller must recheck both snapshots on the owning server thread before
     * committing any changes.
     */
    public record Delivery(Inventory inventory, ItemStack[] before, ItemStack[] after) {}

    public static Delivery previewInsertion(Inventory destination, ItemStack result) {
        if (destination == null || result == null || result.getType().isAir() ||
                result.getAmount() < 1 || result.getAmount() > result.getMaxStackSize()) {
            return null;
        }
        ItemStack[] before = cloneContents(destination.getContents());
        ItemStack[] after = cloneContents(before);
        int empty = -1;
        int merge = -1;
        final int inventoryMax = destination.getMaxStackSize();
        if (inventoryMax < result.getAmount()) return null;

        // Validate the WHOLE destination before selecting a slot. Never
        // overlook malformed stacks in later chest slots just because an
        // earlier compatible Gold Pan stack has spare room.
        for (int i = 0; i < after.length; i++) {
            ItemStack stack = after[i];
            if (stack == null || stack.getType().isAir()) {
                if (empty == -1) empty = i;
                continue;
            }
            if (stack.getAmount() < 1 ||
                    stack.getAmount() > Math.min(stack.getMaxStackSize(), inventoryMax)) {
                return null;
            }
            if (merge < 0 && stack.isSimilar(result) &&
                    (long) stack.getAmount() + result.getAmount() <=
                            Math.min(Math.min(stack.getMaxStackSize(),
                                    result.getMaxStackSize()), inventoryMax)) {
                merge = i;
            }
        }
        if (merge >= 0) {
            ItemStack stack = after[merge];
            stack.setAmount(stack.getAmount() + result.getAmount());
            return new Delivery(destination, before, after);
        }
        if (empty < 0) return null;
        after[empty] = result.clone();
        return new Delivery(destination, before, after);
    }

    private static ItemStack[] cloneContents(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].clone();
        }
        return copy;
    }

    public static boolean stillMatches(Delivery delivery) {
        return delivery != null &&
                Arrays.equals(delivery.before(), delivery.inventory().getContents());
    }
}
