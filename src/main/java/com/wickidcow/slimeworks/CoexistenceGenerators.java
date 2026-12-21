package com.wickidcow.slimeworks;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import com.wickidcow.slimeworks.CoexistenceGrid.Part;
import com.wickidcow.slimeworks.CoexistenceGrid.Point;

/** Only manually armed generators. No chunk tickets, storage callbacks or elapsed-time catch-up. */
final class CoexistenceGenerators implements Listener {
    private record Entry(WeakReference<Player> owner, CoexistenceGrid grid, Inventory inventory, int last) {}
    private final LinkedHashMap<Point, Entry> active = new LinkedHashMap<>();
    private final Plugin plugin;
    private final CoexistenceMachines machines;
    private final CoexistenceInventories isolation;
    private final UUID worldId;
    private BukkitTask task;

    CoexistenceGenerators(Plugin plugin, CoexistenceMachines machines, CoexistenceInventories isolation, UUID worldId) {
        this.plugin = plugin;
        this.machines = machines;
        this.isolation = isolation;
        this.worldId = worldId;
    }

    private static CoexistenceGrid trace(World world, Point point) {
        return CoexistenceGrid.trace(point, p -> !world.isChunkLoaded(p.x() >> 4, p.z() >> 4) ? null : switch (world.getBlockAt(p.x(), p.y(), p.z()).getType()) {
            case COAL_BLOCK -> Part.SOURCE;
            case WAXED_COPPER_BLOCK -> Part.CABLE;
            case BLAST_FURNACE -> Part.LOAD;
            case PISTON -> Part.COMPRESSOR;
            case STICKY_PISTON -> Part.PRESS;
            case STONECUTTER -> Part.SAW;
            case GRINDSTONE -> Part.GRINDER;
            case ANVIL -> Part.CRUSHER;
            case CAULDRON -> Part.WASHER;
            case COMPOSTER -> Part.PANNING;
            case SMOKER -> Part.JUICER;
            case FURNACE -> Part.SMELTERY;
            default -> Part.EMPTY;
        });
    }

    String toggle(Player player, Block top) {
        var p = new Point(top.getX(), top.getY(), top.getZ());
        var running = active.get(p);
        if (running != null) {
            if (running.owner.get() != player) return "Generator in use by another tester";
            active.remove(p);
            return "Generator stopped";
        }
        if (active.size() >= 32) return "Generator limit reached";
        var grid = trace(top.getWorld(), p);
        if (grid == null || !machines.enabled(grid.machine(), player) || !grid.funded(worldId)) return "Check copper connections and chunk boundaries";
        for (var other : active.values())
            if (!java.util.Collections.disjoint(grid.parts().keySet(), other.grid.parts().keySet()))
                return "Network already in use";
        var inventory = ((Dispenser) top.getRelative(BlockFace.DOWN).getState()).getInventory();
        active.put(p, new Entry(new WeakReference<>(player), grid, inventory, Bukkit.getCurrentTick()));
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
        return "Generator started with " + grid.loads() + " " + grid.machine() + " unit(s). Click again to stop.";
    }

    private void tick() {
        if (active.isEmpty() || machines.stopped()) {
            active.clear();
            task.cancel();
            task = null;
            return;
        }
        // Pause under sustained server load. Never replay missed cycles.
        if (Bukkit.getAverageTickTime() >= 45.0) return;
        var first = active.firstEntry();
        var entry = first.getValue();
        int now = Bukkit.getCurrentTick();
        if (Integer.compareUnsigned(now - entry.last, 20) < 0) return;
        Point p = first.getKey();
        active.remove(p);
        try {
            Player owner = entry.owner.get();
            if (owner == null || !owner.isOnline() || owner.isDead() || owner.getGameMode() != GameMode.SURVIVAL
                    || !worldId.equals(owner.getWorld().getUID()) || !machines.enabled(entry.grid.machine(), owner) || !isolation.admits(owner)) return;
            World world = owner.getWorld();
            if (!world.isChunkLoaded(p.x() >> 4, p.z() >> 4)) return;
            Block top = world.getBlockAt(p.x(), p.y(), p.z());
            if (owner.getLocation().distanceSquared(top.getLocation()) > 32 * 32
                    || !entry.grid.equals(trace(world, p))) return;
            Block bottom = top.getRelative(BlockFace.DOWN);
            if (!(bottom.getState() instanceof Dispenser d) || !entry.inventory.equals(d.getInventory())) return;
            if (d.getInventory().getViewers().isEmpty()) {
                // The identical immutable grid already passed the routing check at activation.
                // GridWorkshop still reserves actual fuel and charge from a fresh snapshot.
                if (!CoexistenceMachines.usable(bottom)
                        || !machines.automatic(bottom, entry.grid)) return;
            }
            active.put(p, new Entry(entry.owner, entry.grid, entry.inventory, now));
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Generator disarmed at " + p, ex);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dispense(BlockDispenseEvent event) {
        Block block = event.getBlock();
        if (active.isEmpty() || !worldId.equals(block.getWorld().getUID())) return;
        var entry = active.get(new Point(block.getX(), block.getY() + 1, block.getZ()));
        if (entry != null && block.getState() instanceof Dispenser dispenser
                && entry.inventory.equals(dispenser.getInventory())) event.setCancelled(true);
    }

    private void invalidate(Block block) {
        if (active.isEmpty() || !worldId.equals(block.getWorld().getUID())) return;
        Point point = new Point(block.getX(), block.getY(), block.getZ());
        active.remove(new Point(point.x(), point.y() + 1, point.z()));
        active.values().removeIf(entry -> entry.grid.parts().containsKey(point));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broken(BlockBreakEvent event) { invalidate(event.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void placed(BlockPlaceEvent event) { invalidate(event.getBlockPlaced()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void unload(ChunkUnloadEvent event) {
        if (!worldId.equals(event.getWorld().getUID()) || active.isEmpty()) return;
        int x = event.getChunk().getX(), z = event.getChunk().getZ();
        active.values().removeIf(e -> e.grid.touches(x, z));
    }

    private void forget(Player player) {
        active.values().removeIf(e -> e.owner.get() == player);
    }

    @EventHandler public void leave(PlayerQuitEvent event) { forget(event.getPlayer()); }
    @EventHandler public void change(PlayerChangedWorldEvent event) { forget(event.getPlayer()); }
}
