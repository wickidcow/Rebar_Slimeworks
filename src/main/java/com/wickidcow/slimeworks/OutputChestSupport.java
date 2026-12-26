package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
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
import java.util.UUID;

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
    private final NamespacedKey installation;
    private final ItemStack template;

    public OutputChestSupport(JavaPlugin plugin, SlimeworksItems items) {
        Objects.requireNonNull(plugin, "plugin");
        this.items = Objects.requireNonNull(items, "items");
        this.marker = new NamespacedKey(plugin, "output_chest_block_schema");
        this.installation = new NamespacedKey(plugin, "output_chest_installation_v1");
        this.template = items.outputChest();
    }

    /**
     * Mark a real chest tile only when the placed item is an authentic native
     * Slimeworks Output Chest. Exposed for native server verification.
     */
    public boolean markPlacedBlock(Block placed, ItemStack placedItem) {
        if (!SingleInputMachine.available(placed) || placed.getType() != Material.CHEST ||
                !NativePlacementIdentity.matches(placedItem, items.outputChestKey(), template)) {
            return false;
        }
        if (!(placed.getState() instanceof Chest state) ||
                PoweredMachineLifecycleGuard.inspectState(state) !=
                        PoweredMachineLifecycleGuard.Disposition.ORDINARY) return false;
        if (!(state.getBlockData() instanceof org.bukkit.block.data.type.Chest chestData) ||
                chestData.getType() != Type.SINGLE) {
            return false;
        }
        // Never silently downgrade an existing marker of an unknown schema.
        var pdc = state.getPersistentDataContainer();
        // Existing schema-only chests remain usable without implicit migration.
        if (pdc.has(marker)) return isNativeChest(state);
        // A fresh native placement must never adopt an occupied or
        // foreign-tagged ordinary chest. Existing native tiles above retain
        // their idempotent schema/installation handling.
        if (!pdc.getKeys().isEmpty()) return false;
        ItemStack[] existing = state.getBlockInventory().getContents();
        if (existing == null || existing.length != 27) return false;
        for (ItemStack stack : existing) {
            if (stack != null && !stack.getType().isAir()) return false;
        }
        String id = UUID.randomUUID().toString();
        pdc.set(marker, PersistentDataType.INTEGER, 1);
        pdc.set(installation, PersistentDataType.STRING, id);
        if (!state.update(false, false)) return false;
        BlockState live = placed.getState();
        return isNativeChest(live) && id.equals(installationId((Chest) live));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!Bukkit.isPrimaryThread() || !event.canBuild() || event.isCancelled()) return;
        Block placed = event.getBlockPlaced();
        if (!SingleInputMachine.available(placed)) {
            event.setCancelled(true);
            return;
        }
        if (placed.getType() != Material.CHEST) return;
        // The live tile may already be a clean replacement. Inspect the
        // captured pre-placement state before either single or merge admission,
        // for ordinary as well as native chest items. Do not adopt or discard
        // unresolved ownership just because the incoming item is vanilla.
        BlockState replaced = event.getBlockReplacedState();
        if (PoweredMachineLifecycleGuard.inspectState(replaced) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY ||
                (replaced instanceof Chest oldChest && hasOutputEvidence(oldChest))) {
            event.setCancelled(true);
            return;
        }
        boolean nativeItem = RebarItem.isRebarItem(event.getItemInHand(), items.outputChestKey());
        if (!(placed.getBlockData() instanceof org.bukkit.block.data.type.Chest chestData)) {
            if (nativeItem) event.setCancelled(true);
            return;
        }
        if (chestData.getType() != Type.SINGLE) {
            // A vanilla chest placed second must not disable an existing native
            // Output Chest by joining it into an unsupported double chest.
            if (nativeItem || unsafeMergePartner(placed, chestData)) event.setCancelled(true);
            return;
        }
        if (!nativeItem) return;
        if (!markPlacedBlock(placed, event.getItemInHand())) {
            event.setCancelled(true); // Fail closed if tile-PDC update fails.
        }
    }

    private static BlockFace mergeDirection(org.bukkit.block.data.type.Chest data) {
        BlockFace clockwise = switch (data.getFacing()) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            case WEST -> BlockFace.NORTH;
            default -> null;
        };
        if (clockwise == null || data.getType() == Type.SINGLE) return null;
        return data.getType() == Type.LEFT ? clockwise : clockwise.getOppositeFace();
    }

    private boolean unsafeMergePartner(Block placed, org.bukkit.block.data.type.Chest data) {
        BlockFace direction = mergeDirection(data);
        if (direction == null) return true;
        Block partner = placed.getRelative(direction);
        // An unavailable partner may conceal a marked chest. Do not load it
        // or permit a merge that could disable its native output route.
        if (!SingleInputMachine.available(partner)) return true;
        if (partner.getType() != Material.CHEST) return false;
        // The partner can still be SINGLE during tentative placement. Even
        // an unsupported marker is owned data; never join it into a double.
        if (!(partner.getState() instanceof Chest state)) return true;
        return hasOutputEvidence(state) ||
                PoweredMachineLifecycleGuard.inspectState(state) !=
                        PoweredMachineLifecycleGuard.Disposition.ORDINARY;
    }

    /** Preserve the native identity if vanilla drops one chest item. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        // Preserve item identity even if another plugin (or later vanilla
        // placement) changes the native tile into a double chest. Double
        // chests cannot route outputs, but must never lose their native drop.
        // A powered installation/claim on the same tile is unresolved
        // ownership evidence, not authorization to mint a native chest item.
        // Do not reinterpret or clear that evidence during an ordinary drop.
        if (!hasNativeMarker(event.getBlockState()) ||
                !validInstallation((Chest) event.getBlockState()) ||
                PoweredMachineLifecycleGuard.inspectState(event.getBlockState()) !=
                        PoweredMachineLifecycleGuard.Disposition.ORDINARY) return;
        for (Item dropped : event.getItems()) {
            ItemStack original = dropped.getItemStack();
            if (original != null && original.getAmount() == 1 &&
                    original.isSimilar(ItemStack.of(Material.CHEST))) {
                dropped.setItemStack(template.clone());
                return; // Exactly ONE replacement, never extra drops.
            }
        }
    }

    /** Identity is stored on the tile, independently of the Chest block shape. */
    public boolean hasNativeMarker(BlockState state) {
        if (!(state instanceof Chest chest) || state.getType() != Material.CHEST) return false;
        var pdc = chest.getPersistentDataContainer();
        // A persisted key may exist with a different primitive type. Paper's
        // typed get can throw in that case; do not interpret or rewrite it.
        if (!pdc.has(marker, PersistentDataType.INTEGER)) return false;
        Integer version = pdc.get(marker, PersistentDataType.INTEGER);
        return version != null && version == 1;
    }

    public boolean isNativeChest(BlockState state) {
        if (!hasNativeMarker(state) || PoweredMachineLifecycleGuard.inspectState(state) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY) return false;
        Chest chest = (Chest) state;
        if (!validInstallation(chest)) return false;
        // Routing is allowed only for a single inventory tile, even though
        // recovery of the native item from a broken double chest still works.
        return chest.getBlockData() instanceof org.bukkit.block.data.type.Chest data
                && data.getType() == Type.SINGLE;
    }

    private boolean hasOutputEvidence(Chest chest) {
        var pdc = chest.getPersistentDataContainer();
        return pdc.has(marker) || pdc.has(installation);
    }

    private String installationId(Chest chest) {
        var pdc = chest.getPersistentDataContainer();
        return pdc.has(installation, PersistentDataType.STRING)
                ? pdc.get(installation, PersistentDataType.STRING) : null;
    }

    private boolean validInstallation(Chest chest) {
        if (!chest.getPersistentDataContainer().has(installation)) return true;
        String id = installationId(chest);
        if (id == null || id.length() != 36) return false;
        try {
            return UUID.fromString(id).toString().equals(id);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** A resolved route can be local (no chest); an unknown route cannot be used. */
    public record Route(boolean resolved, Chest chest) {}

    /**
     * Deterministic N/E/S/W priority. An unavailable earlier neighbor may
     * hide a native Output Chest; do not fall back to a lower priority route.
     * Once a native chest is found, later neighbors cannot affect selection.
     */
    public Route resolveNearby(Block dispenser) {
        if (!SingleInputMachine.available(dispenser)) return new Route(false, null);
        for (BlockFace face : SIDES) {
            Block block = dispenser.getRelative(face);
            if (!SingleInputMachine.available(block)) return new Route(false, null);
            if (block.getType() != Material.CHEST) continue;
            BlockState state = block.getState();
            if (!(state instanceof Chest chest) || PoweredMachineLifecycleGuard.inspectState(state) !=
                    PoweredMachineLifecycleGuard.Disposition.ORDINARY) return new Route(false, null);
            // A marked but unsupported tile is owned data, not an ordinary chest.
            // Never bypass it by choosing a later route or local output.
            if (isNativeChest(chest)) return new Route(true, chest);
            if (hasOutputEvidence(chest) || !ordinaryChest(block, chest))
                return new Route(false, null);
        }
        return new Route(true, null);
    }

    /**
     * An unmarked half is ordinary storage only if its actual partner is
     * loaded, reciprocal and unmarked too. Never obtain a combined inventory
     * merely to inspect ownership; each tile carries its own PDC.
     */
    private boolean ordinaryChest(Block block, Chest chest) {
        if (!(chest.getBlockData() instanceof org.bukkit.block.data.type.Chest data)) return false;
        if (data.getType() == Type.SINGLE) return true;
        BlockFace direction = mergeDirection(data);
        if (direction == null) return false;
        Block partner = block.getRelative(direction);
        if (!SingleInputMachine.available(partner) || partner.getType() != Material.CHEST ||
                !(partner.getState() instanceof Chest other) ||
                hasOutputEvidence(other) ||
                PoweredMachineLifecycleGuard.inspectState(other) !=
                        PoweredMachineLifecycleGuard.Disposition.ORDINARY ||
                !(other.getBlockData() instanceof org.bukkit.block.data.type.Chest otherData)) return false;
        return otherData.getFacing() == data.getFacing() &&
                otherData.getType() != Type.SINGLE &&
                mergeDirection(otherData) == direction.getOppositeFace();
    }

    /** Diagnostic lookup only: null does not distinguish local from unknown. */
    public Chest findNearby(Block dispenser) {
        return resolveNearby(dispenser).chest();
    }

    /** Re-resolve before committing, including when the original route was local. */
    public boolean routeStillMatches(Block anchor, Route expected) {
        if (!expected.resolved()) return false;
        Route current = resolveNearby(anchor);
        if (!current.resolved()) return false;
        if (expected.chest() == null || current.chest() == null)
            return expected.chest() == null && current.chest() == null;
        // Coordinates alone cannot distinguish a replacement chest with
        // identical contents. Compare placement evidence from the tile snapshots.
        // Older schema-only tiles deliberately retain the weaker legacy check.
        return expected.chest().getBlock().equals(current.chest().getBlock()) &&
                validInstallation(expected.chest()) &&
                Objects.equals(installationId(expected.chest()), installationId(current.chest()));
    }

    /**
     * Immutable-SNAPSHOT delivery proposal. Never modifies the live inventory.
     * Caller must recheck both snapshots on the owning server thread before
     * committing any changes.
     */
    public record Delivery(Inventory inventory, ItemStack[] before, ItemStack[] after) {
        public Delivery {
            Objects.requireNonNull(inventory, "inventory");
            Objects.requireNonNull(before, "before");
            Objects.requireNonNull(after, "after");
            if (before.length != after.length) {
                throw new IllegalArgumentException("Delivery snapshot lengths differ");
            }
            before = cloneContents(before);
            after = cloneContents(after);
        }

        // Records are only shallowly immutable by default.
        @Override public ItemStack[] before() { return cloneContents(before); }
        @Override public ItemStack[] after() { return cloneContents(after); }
    }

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
                Arrays.equals(delivery.before, delivery.inventory().getContents());
    }
}
