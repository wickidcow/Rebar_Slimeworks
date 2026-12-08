package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.StormStaffTarget;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LightningStrike;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.weather.LightningStrikeEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/** Required disposable Paper-only probe. Never included in installation JAR. */
final class StormStaffNativeChecks {
    private StormStaffNativeChecks() {}

    static void run(World world, JavaPlugin harness, Logger logger) {
        check(!RebarRegistry.ITEMS.getKeys().contains(new NamespacedKey("slimeworks", "staff_elemental_storm")),
                "Unfinished Storm Staff must not appear in production registry");
        int y = world.getMinHeight() + 150;
        Location eye = new Location(world, 7.5, y + 12, 7.5);
        Vector down = new Vector(0, -1, 0);
        List<int[]> forced = new ArrayList<>();
        List<Block> placed = new ArrayList<>();
        try {
            // Only the disposable fixture may acquire chunk tickets.
            for (int x = -1; x <= 0; x++) for (int z = -1; z <= 0; z++) {
                if (!world.isChunkForceLoaded(x, z)) {
                    world.setChunkForceLoaded(x, z, true);
                    forced.add(new int[]{x,z});
                }
                check(world.isChunkLoaded(x, z), "Storm fixture needs loaded chunk");
            }
            // Vertical ray wholly in known empty space. A nearer block must
            // occlude the distant block; removing it reveals the far target.
            Block far = place(world, 7, y + 1, 7, placed);
            Block near = place(world, 7, y + 7, 7, placed);
            Location first = StormStaffTarget.resolve(eye, down);
            check(first != null && Math.abs(first.getY() - (near.getY() + 1.01)) < 0.001,
                    "Storm target did not choose nearest visible face: " + first);
            check(eye.getY() == y + 12 && down.equals(new Vector(0, -1, 0)),
                    "Target resolver mutated caller input");
            near.setType(Material.AIR, false);
            Location second = StormStaffTarget.resolve(eye, new Vector(0, -8, 0));
            check(second != null && Math.abs(second.getY() - (far.getY() + 1.01)) < 0.001,
                    "Storm target did not reveal far face: " + second);
            check(StormStaffTarget.resolve(eye, new Vector(0, 1, 0)) == null &&
                    StormStaffTarget.resolve(eye, new Vector()) == null &&
                    StormStaffTarget.resolve(eye, new Vector(Double.NaN, 0, 0)) == null &&
                    StormStaffTarget.resolve(new Location(world, 7.5, Double.NaN, 7.5), down) == null,
                    "Invalid direction/origin or empty sky accepted");
            Location tooLow = new Location(world, 7.5, world.getMinHeight() + 1, 7.5);
            check(StormStaffTarget.resolve(tooLow, down) == null, "Out-of-world ray accepted");

            // Actual unloaded world coordinates. No calls to getBlockAt,
            // getChunkAt or loadChunk may be made there by the test or helper.
            Location remote = new Location(world, 160_007.5, y + 12, 160_007.5);
            int rx = remote.getBlockX() >> 4, rz = remote.getBlockZ() >> 4;
            for (int x = rx - 1; x <= rx; x++) for (int z = rz - 1; z <= rz; z++)
                check(!world.isChunkLoaded(x,z), "Remote fixture unexpectedly loaded");
            check(StormStaffTarget.resolve(remote, down) == null, "Unloaded ray admitted");
            for (int x = rx - 1; x <= rx; x++) for (int z = rz - 1; z <= rz; z++)
                check(!world.isChunkLoaded(x,z), "Storm resolver loaded remote chunk");

            verifyNativeStrike(world, harness, second);
            logger.info("SLIMEWORKS_NATIVE_STORM_PREFLIGHT_PASS (nearest face, empty/invalid/unloaded aim, native strike cancellation and admission)");
        } finally {
            for (Block block : placed) block.setType(Material.AIR, false);
            for (int[] chunk : forced) world.setChunkForceLoaded(chunk[0], chunk[1], false);
        }
    }

    private static Block place(World world, int x, int y, int z, List<Block> placed) {
        Block block = world.getBlockAt(x,y,z);
        check(block.getType().isAir(), "Storm fixture would overwrite an existing block");
        placed.add(block);
        block.setType(Material.STONE, false);
        return block;
    }

    private static void verifyNativeStrike(World world, JavaPlugin harness, Location target) {
        final class Probe implements Listener {
            boolean deny = true;
            int observed, cancelled;
            UUID lastId;
            @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
            public void gate(LightningStrikeEvent event) {
                if (event.getWorld().equals(world) && event.getLightning().getLocation().distanceSquared(target) < 0.01 && deny)
                    event.setCancelled(true);
            }
            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
            public void observe(LightningStrikeEvent event) {
                if (!event.getWorld().equals(world) || event.getLightning().getLocation().distanceSquared(target) >= 0.01) return;
                check(event.getCause() == LightningStrikeEvent.Cause.CUSTOM, "Unexpected lightning event cause");
                observed++;
                if (event.isCancelled()) cancelled++;
                lastId = event.getLightning().getUniqueId();
            }
        }
        Probe probe = new Probe();
        Bukkit.getPluginManager().registerEvents(probe, harness);
        LightningStrike denied = null, allowed = null;
        try {
            denied = world.strikeLightning(target);
            check(probe.observed == 1 && probe.cancelled == 1 &&
                    denied.getUniqueId().equals(probe.lastId) && !denied.isValid(),
                    "Cancelled native strike not observably rejected");
            probe.deny = false;
            allowed = world.strikeLightning(target);
            check(probe.observed == 2 && probe.cancelled == 1 &&
                    allowed.getUniqueId().equals(probe.lastId) && allowed.isValid(),
                    "Accepted native strike not observably admitted");
        } finally {
            // Never leave a live bolt to tick, ignite blocks, or hurt entities.
            if (denied != null) denied.remove();
            if (allowed != null) allowed.remove();
            HandlerList.unregisterAll(probe);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
