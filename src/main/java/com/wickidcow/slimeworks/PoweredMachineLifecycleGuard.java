package com.wickidcow.slimeworks;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTopology.Position;
import io.papermc.paper.event.block.BlockPreDispenseEvent;
import io.papermc.paper.event.player.PlayerPickBlockEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The no-argument marker reader is used only for standalone safety checks.
 * Enrolled pairs and stationary networks retain fixed addresses while
 * storage is being read. Never load a chunk or read a block snapshot on the
 * hopper event path. No handler consumes or restores an item.
 */
final class PoweredMachineLifecycleGuard implements Listener {
    private static final NamespacedKey INSTALLATION =
            new NamespacedKey("slimeworks", "powered_installation_v1");
    private static final NamespacedKey CLAIM =
            new NamespacedKey("slimeworks", "powered_intake_claim_v1");

    private final Node source;
    private final Node load;
    private final Set<Position> sites;
    private final boolean startup;

    PoweredMachineLifecycleGuard() {
        this(Set.of(), false);
    }

    PoweredMachineLifecycleGuard(Node source, Node load) {
        this.source = source;
        this.load = load;
        sites = Set.of();
        startup = false;
    }

    private PoweredMachineLifecycleGuard(Set<Position> sites, boolean startup) {
        source = load = null;
        this.sites = sites;
        this.startup = startup;
    }

    // Supply a trusted server plan before dispatching storage work. Retain the
    // listener across unloads and failed acknowledgements for the entire installation.
    static PoweredMachineLifecycleGuard stationary(SlimeworksEnergyFuel.Plan plan) {
        if (!Bukkit.isPrimaryThread() || plan == null) return null;
        var sites = SlimeworksEnergyTopology.stationarySites(plan, PoweredMachineLifecycleGuard::installed);
        return sites.isEmpty() ? null : new PoweredMachineLifecycleGuard(sites, false);
    }

    // Register from independent owner configuration before dispatching any
    // storage work. A failed or late read must never narrow the protected set.
    static PoweredMachineLifecycleGuard beforeLoad(List<Position> declared) {
        if (!Bukkit.isPrimaryThread()) return null;
        var sites = SlimeworksEnergyTopology.stationaryFootprint(declared);
        if (sites.isEmpty()) return null;
        for (var site : sites) {
            var world = Bukkit.getWorld(site.world());
            if (world == null || site.y() < world.getMinHeight() || site.y() >= world.getMaxHeight()
                    || world.isChunkLoaded(site.x() >> 4, site.z() >> 4)) return null;
        }
        return new PoweredMachineLifecycleGuard(sites, true);
    }

    static NamespacedKey stationaryKey(UUID componentEpoch) {
        return new NamespacedKey("slimeworks", "stationary_charge_v1/" + componentEpoch);
    }

    // The owner supplies the independently persisted debit and current slot
    // revision. A match grants neither payment nor permission to remove the guard.
    boolean matchesStationary(SlimeworksEnergyPins.StationaryHold hold, String savedPin,
                              SlimeworksEnergyFuel.Credit saved, SlimeworksEnergyTileReader reader,
                              LongSupplier slotRevision, Supplier<SlimeworksEnergyFuel.Debit> persisted) {
        if (!Bukkit.isPrimaryThread() || !startup || hold == null || saved == null || reader == null) return false;
        try {
            var owner = reader.savedCoal(saved.debit(), slotRevision, persisted);
            var key = stationaryKey(saved.debit().plan().before().componentEpoch());
            return hold.matchesPhysical(sites, savedPin, saved, chunk -> {
                var world = Bukkit.getWorld(chunk.world());
                if (world == null || !world.isChunkLoaded(chunk.x(), chunk.z())
                        || !Bukkit.isOwnedByCurrentRegion(world, chunk.x(), chunk.z())) return null;
                return world.getChunkAt(chunk.x(), chunk.z(), false).getPersistentDataContainer()
                        .get(key, PersistentDataType.STRING);
            }, owner);
        } catch (IOException | RuntimeException unavailable) {
            return false;
        }
    }

    static World loadedWorld(Node node) {
        var world = Bukkit.getWorld(node.world());
        int x = node.x() >> 4, z = node.z() >> 4;
        if (world == null || node.y() < world.getMinHeight() || node.y() >= world.getMaxHeight()
                || !world.isChunkLoaded(x, z) || !Bukkit.isOwnedByCurrentRegion(world, x, z)) return null;
        return world;
    }

    static boolean installed(Node node) {
        try {
            var world = loadedWorld(node);
            if (world == null) return false;
            return node.installation().equals(PoweredTileOwnershipStore.readInstallation(
                    world.getBlockAt(node.x(), node.y(), node.z())));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private boolean fixed() {
        return source != null || !sites.isEmpty();
    }

    private boolean owns(UUID world, int x, int y, int z) {
        if (!sites.isEmpty()) return sites.contains(new Position(world, x, y, z));
        return source.world().equals(world)
                && (at(source, x, y, z) || at(load, x, y, z));
    }

    private static boolean at(Node node, int x, int y, int z) {
        return node.x() == x && node.y() == y && node.z() == z;
    }

    enum Disposition { ORDINARY, PROTECTED, UNAVAILABLE }

    static Disposition inspect(Block block) {
        if (block == null || !Bukkit.isPrimaryThread()) return Disposition.UNAVAILABLE;
        var world = block.getWorld();
        if (!world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4))
            return Disposition.UNAVAILABLE;
        return inspectState(block.getState());
    }

    /** Accept a snapshot from BlockPlaceEvent before the old PDC is erased. */
    static Disposition inspectState(BlockState state) {
        if (!(state instanceof TileState tile)) return Disposition.ORDINARY;
        PersistentDataContainer pdc = tile.getPersistentDataContainer();
        return pdc.has(INSTALLATION) || pdc.has(CLAIM) || PoweredTileOwnershipStore.hasEnergyReceipt(pdc)
                ? Disposition.PROTECTED : Disposition.ORDINARY;
    }

    /**
     * Shared live-gameplay boundary: never treat a reserved powered tile as a
     * plain manual crafting/processing Dispenser. Even unknown/wrong-typed
     * PDC data must stop the manual recipe before any inventory mutation.
     * Verify again immediately before writing; no chunk load or scan.
     */
    static boolean permitsManualDispenser(Block block) {
        if (block == null || !Bukkit.isPrimaryThread() ||
                !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) ||
                block.getType() != Material.DISPENSER) return false;
        return inspectState(block.getState()) == Disposition.ORDINARY;
    }

    private boolean guarded(Block block) {
        if (fixed()) return owns(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        return inspect(block) != Disposition.ORDINARY;
    }

    private boolean guarded(Inventory inventory) {
        if (inventory == null || !Bukkit.isPrimaryThread()) return true;
        // Do not inspect or traverse other inventories, or any unloaded chunk.
        try {
            if (fixed()) {
                if (inventory.getType() != InventoryType.DISPENSER) return false;
                var pos = inventory.getLocation();
                // Custom, locationless GUIs do not identify a physical dispenser.
                return pos != null && (!pos.isWorldLoaded() || owns(pos.getWorld().getUID(),
                        pos.getBlockX(), pos.getBlockY(), pos.getBlockZ()));
            }
            return inventory.getHolder(false) instanceof BlockInventoryHolder holder &&
                    guarded(holder.getBlock());
        } catch (RuntimeException invalidHolder) {
            return true;
        }
    }

    /** Future active powered machines must refuse any ordinary item drop. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (guarded(event.getBlock())) {
            event.setDropItems(false);
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        // A plugin might propose replacing an occupied tile. Check the old
        // state, not just the newly placed block which may have no marker.
        if (guarded(event.getBlockPlaced()) || replaced(event.getBlockReplacedState())) {
            event.setCancelled(true);
        } else if (event instanceof BlockMultiPlaceEvent multi) {
            for (var state : multi.getReplacedBlockStates()) {
                if (replaced(state)) {
                    event.setCancelled(true);
                    break;
                }
            }
        }
    }

    private boolean replaced(BlockState state) {
        return !fixed() ? inspectState(state) != Disposition.ORDINARY
                : owns(state.getWorld().getUID(), state.getX(), state.getY(), state.getZ());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDestroy(BlockDestroyEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPick(PlayerPickBlockEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPreDispense(BlockPreDispenseEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
    }

    /** Redstone must not dispense reserved or unfinished inputs. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
    }

    /** A player may not open and edit an unfinished escrow through vanilla UI. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction().isRightClick() && event.getClickedBlock() != null &&
                guarded(event.getClickedBlock())) {
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (guarded(event.getView().getTopInventory())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (guarded(event.getView().getTopInventory())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (guarded(event.getView().getTopInventory())) event.setCancelled(true);
    }

    // Paper can suppress InventoryMoveItemEvent. Exclude both transfer directions
    // during lookup, including a dispenser substituted by an earlier listener.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSearch(HopperInventorySearchEvent event) {
        var candidate = event.getInventory();
        if (candidate != null && (guarded(event.getSearchBlock()) || guarded(candidate)))
            event.setInventory(null);
    }

    /** Both hopper extraction and insertion are refused for owned tiles. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(InventoryMoveItemEvent event) {
        if (guarded(event.getSource()) || guarded(event.getDestination()))
            event.setCancelled(true);
    }

    /** Remove reserved tiles from explosion block lists before drops spawn. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        if (guarded(event.getBlock())) event.setCancelled(true);
        else event.blockList().removeIf(this::guarded);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplosion(EntityExplodeEvent event) {
        event.blockList().removeIf(this::guarded);
    }

    /** A piston must not relocate the tile without its installation owner. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    @SuppressWarnings("deprecation")
    public void onPistonExtend(BlockPistonExtendEvent event) {
        // A length-only event materializes every relative block in getBlocks().
        int length = event.getLength();
        if (length < 0 || length > SlimeworksEnergyIndex.MAX_PISTON_BLOCKS
                || blockedMovement(event.getBlocks())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (blockedMovement(event.getBlocks())) event.setCancelled(true);
    }

    private boolean blockedMovement(List<Block> blocks) {
        if (blocks.size() > SlimeworksEnergyIndex.MAX_PISTON_BLOCKS) return true;
        for (Block block : blocks) if (guarded(block)) return true;
        return false;
    }
}
