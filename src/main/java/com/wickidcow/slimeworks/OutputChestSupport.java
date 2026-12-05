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
        // Preserve item identity even if another plugin (or later vanilla
        // placement) changes the native tile into a double chest. Double
        // chests cannot route outputs, but must never lose their native drop.
        if (!hasNativeMarker(event.getBlockState())) return;
        for (Item dropped : event.getItems()) {
            ItemStack original = dropped.getItemStack();
            if (original != null && original.getType() == Material.CHEST) {
                dropped.setItemStack(items.outputChest());
                return; // Exactly ONE replacement, never extra drops.
            }
        }
    }

    /** Identity is stored on the tile, independently of the Chest block shape. */
    public boolean hasNativeMarker(BlockState state) {
        if (!(state instanceof Chest chest) || state.getType() != Material.CHEST) return false;
        Integer version = chest.getPersistentDataContainer()
                .get(marker, PersistentDataType.INTEGER);
        return version != null && version == 1;
    }

    public boolean isNativeChest(BlockState state) {
        if (!hasNativeMarker(state)) return false;
        Chest chest = (Chest) state;
        // Routing is allowed only for a single inventory tile, even though
        // recovery of the native item from a broken double chest still works.
        return chest.getBlockData() instanceof org.bukkit.block.data.type.Chest data
                && data.getType() == Type.SINGLE;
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
        return insertResult(after, result, destination.getMaxStackSize(), true)
                ? new Delivery(destination, before, after) : null;
    }

    /**
     * Bounded capacity check and optional insertion into a PRIVATE snapshot.
     * Validate every slot first. Preserve the existing preference for a complete
     * merge, then an empty slot; use aggregate partial-stack capacity only if
     * neither is available. A rejected plan never modifies even the snapshot.
     */
    static boolean insertResult(ItemStack[] snapshot, ItemStack result, int limit, boolean apply) {
        if (result == null || result.getType().isAir() || result.getAmount() < 1 ||
                result.getAmount() > Math.min(result.getMaxStackSize(), limit)) return false;
        int empty = -1, merge = -1, partialCapacity = 0;
        for (int i = 0; i < snapshot.length; i++) {
            ItemStack stack = snapshot[i];
            if (stack == null || stack.getType().isAir()) {
                if (empty < 0) empty = i;
                continue;
            }
            if (stack.getAmount() < 1 ||
                    stack.getAmount() > Math.min(stack.getMaxStackSize(), limit)) return false;
            if (!stack.isSimilar(result)) continue;
            int room = Math.min(Math.min(stack.getMaxStackSize(), result.getMaxStackSize()), limit)
                    - stack.getAmount();
            if (room >= result.getAmount() && merge < 0) merge = i;
            // Saturate the capacity counter at the requested output quantity.
            partialCapacity += Math.min(room, result.getAmount() - partialCapacity);
        }
        if (merge < 0 && empty < 0 && partialCapacity < result.getAmount()) return false;
        if (!apply) return true;
        if (merge >= 0) {
            snapshot[merge].setAmount(snapshot[merge].getAmount() + result.getAmount());
        } else if (empty >= 0) {
            snapshot[empty] = result.clone();
        } else {
            int remaining = result.getAmount();
            for (ItemStack stack : snapshot) {
                if (remaining == 0) break;
                if (stack == null || stack.getType().isAir() || !stack.isSimilar(result)) continue;
                int room = Math.min(Math.min(stack.getMaxStackSize(), result.getMaxStackSize()), limit)
                        - stack.getAmount();
                int moved = Math.min(room, remaining);
                if (moved > 0) {
                    stack.setAmount(stack.getAmount() + moved);
                    remaining -= moved;
                }
            }
        }
        return true;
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
