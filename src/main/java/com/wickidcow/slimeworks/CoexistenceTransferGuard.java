package com.wickidcow.slimeworks;

import io.papermc.paper.event.block.BlockPreDispenseEvent;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Directional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;

/**
 * Reserve one physical address independently of the saved contents. In particular,
 * an empty or discharged dispenser can still be one side of a split save.
 * The caller must also control menus and machine work. Lab enrollment only.
 */
public final class CoexistenceTransferGuard implements Listener {
    /**
     * Reserve the peer before login, including when a stale stack is the only
     * surviving copy. Do not depend on a particular session or selected slot.
     */
    public static final class PlayerCustody implements Listener {
        private final UUID peer;
        private final BooleanSupplier settled;

        public PlayerCustody(UUID peer, BooleanSupplier settled) {
            this.peer = Objects.requireNonNull(peer);
            this.settled = Objects.requireNonNull(settled);
        }

        public boolean pending(UUID actor) {
            return peer.equals(actor) && !settled.getAsBoolean();
        }

        // Paper 26.3 dispatches targeted interactions to this same handler list.
        // Ordinary block interaction cancellation alone does not cover frames.
        @EventHandler(priority = EventPriority.LOWEST)
        public void interact(PlayerInteractEntityEvent event) {
            if (pending(event.getPlayer().getUniqueId())) event.setCancelled(true);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void equip(PlayerArmorStandManipulateEvent event) {
            interact(event);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void consume(PlayerItemConsumeEvent event) {
            if (pending(event.getPlayer().getUniqueId())) event.setCancelled(true);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void use(PlayerInteractEvent event) {
            if (pending(event.getPlayer().getUniqueId())) event.setCancelled(true);
        }

        // Death drops bypass PlayerDropItemEvent. Cancel the death itself so
        // Paper retains ownership without us changing the drop list or inventory.
        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void death(PlayerDeathEvent event) {
            if (!pending(event.getEntity().getUniqueId())) return;
            event.setCancelled(true);
            // Avoid Paper's default full heal during quarantine.
            if (event.getReviveHealth() > 1.0) event.setReviveHealth(1.0);
        }

        @EventHandler public void drop(PlayerDropItemEvent event) {
            if (pending(event.getPlayer().getUniqueId())) event.setCancelled(true);
        }

        @EventHandler public void pickup(EntityPickupItemEvent event) {
            if (pending(event.getEntity().getUniqueId())) event.setCancelled(true);
        }

        @EventHandler public void swap(PlayerSwapHandItemsEvent event) {
            if (pending(event.getPlayer().getUniqueId())) event.setCancelled(true);
        }

        @EventHandler public void travel(PlayerTeleportEvent event) {
            if (pending(event.getPlayer().getUniqueId()) && event.getTo() != null
                    && event.getFrom().getWorld() != event.getTo().getWorld()) event.setCancelled(true);
        }
    }

    private static final int MAX_BLAST_BLOCKS = 4096;
    private final UUID world;
    private final int x, y, z;

    public CoexistenceTransferGuard(UUID world, int x, int y, int z) {
        this.world = Objects.requireNonNull(world);
        this.x = x;
        this.y = y;
        this.z = z;
    }

    private boolean target(Block block) {
        return block.getX() == x && block.getY() == y && block.getZ() == z
                && world.equals(block.getWorld().getUID());
    }

    public boolean protects(Inventory inventory) {
        if (inventory == null) return false;
        var pos = inventory.getLocation();
        return pos != null && pos.getBlockX() == x && pos.getBlockY() == y && pos.getBlockZ() == z
                && pos.getWorld() != null && world.equals(pos.getWorld().getUID());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void search(HopperInventorySearchEvent event) {
        // Paper can suppress move events. Also reject a redirected search.
        if (target(event.getSearchBlock()) || protects(event.getInventory())) event.setInventory(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(InventoryMoveItemEvent event) {
        if (protects(event.getSource()) || protects(event.getDestination())) event.setCancelled(true);
    }

    private boolean dispensesThroughSite(Block block) {
        if (!world.equals(block.getWorld().getUID())) return false;
        if (target(block)) return true;
        // An adjacent dropper can insert directly. Inspect only the loaded
        // origin's facing, without looking up or loading the destination.
        long dx = (long) x - block.getX(), dy = (long) y - block.getY(), dz = (long) z - block.getZ();
        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1) return false;
        if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) return true;
        if (block.getType() != Material.DROPPER) return false;
        if (!(block.getBlockData() instanceof Directional dropper)) return true;
        var face = dropper.getFacing();
        return face.getModX() == dx && face.getModY() == dy && face.getModZ() == dz;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void prepareDispense(BlockPreDispenseEvent event) {
        if (dispensesThroughSite(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dispense(BlockDispenseEvent event) {
        if (dispensesThroughSite(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakBlock(BlockBreakEvent event) {
        if (target(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        if (target(event.getBlockPlaced())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void change(EntityChangeBlockEvent event) {
        if (target(event.getBlock())) event.setCancelled(true);
    }

    private boolean protect(List<Block> targets) {
        if (targets.size() > MAX_BLAST_BLOCKS) return false;
        targets.removeIf(this::target);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void explosion(BlockExplodeEvent event) {
        if (world.equals(event.getBlock().getWorld().getUID())
                && (target(event.getBlock()) || !protect(event.blockList()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void explosion(EntityExplodeEvent event) {
        if (world.equals(event.getLocation().getWorld().getUID()) && !protect(event.blockList()))
            event.setCancelled(true);
    }
}
