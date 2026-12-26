package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;

/** Disposable server only. Keep the first furnace ticking while the second leaves memory. */
final class FurnaceChunkNativeChecks implements Listener, AutoCloseable {
    private final JavaPlugin plugin;
    private final World world;
    private final Runnable releaseFirst;
    private final int x = FuelReceiptNativeChecks.SECOND.blockX >> 4;
    private final int z = PoweredEmptyInstallationNativeChecks.Z_RESTART >> 4;
    private final List<Integer> targets;
    private final Set<Integer> unloaded = new HashSet<>();
    private int retained;
    private boolean closed, reloaded;

    FurnaceChunkNativeChecks(JavaPlugin plugin, boolean withBuffer) {
        targets = withBuffer ? List.of(x, x - 1) : List.of(x);
        this.plugin = plugin;
        world = Bukkit.getWorlds().getFirst();
        releaseFirst = PoweredEmptyInstallationNativeChecks.retainDebitChunk(world, plugin);
    }

    // Only the initial disposable world may create the distant test chunk.
    void load(boolean seed, Runnable ready) {
        int target = targets.get(retained);
        world.getChunkAtAsync(target, z, seed).thenAccept(chunk -> {
            if (!Bukkit.isPrimaryThread() || closed || !plugin.isEnabled() || chunk == null
                    || chunk.getWorld() != world || chunk.getX() != target || chunk.getZ() != z
                    || !world.isChunkLoaded(target, z) || !world.addPluginChunkTicket(target, z, plugin))
                throw new AssertionError("Second furnace chunk unavailable");
            retained++;
            if (retained == targets.size()) ready.run();
            else load(seed, ready);
        }).exceptionally(error -> {
            fail(error);
            return null;
        });
    }

    @EventHandler public void onUnload(ChunkUnloadEvent event) {
        if (event.getWorld() == world && targets.contains(event.getChunk().getX()) && event.getChunk().getZ() == z
                && !unloaded.add(event.getChunk().getX())) reloaded = true;
    }

    @EventHandler public void onLoad(ChunkLoadEvent event) {
        if (event.getWorld() == world && targets.contains(event.getChunk().getX()) && event.getChunk().getZ() == z)
            reloaded = true;
    }

    void unload(Runnable absent) {
        if (retained != targets.size() || closed) throw new AssertionError("Unload without a retained furnace");
        // Each round needs its own event after the previous explicit reload.
        unloaded.clear();
        reloaded = false;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        releaseSecond();
        for (int target : targets) {
            if (!world.unloadChunkRequest(target, z)) throw new AssertionError("Unload request refused");
        }
        awaitUnload(200, absent);
    }

    private boolean stillPresent() {
        return unloaded.size() != targets.size() || targets.stream().anyMatch(target -> world.isChunkLoaded(target, z));
    }

    // An accepted request can still leave the chunk loaded for several ticks.
    private void awaitUnload(int remaining, Runnable absent) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                if (remaining > 1 && stillPresent()) {
                    awaitUnload(remaining - 1, absent);
                    return;
                }
                requireAbsent();
                absent.run();
            } catch (Throwable error) {
                fail(error);
            }
        }, 1L);
    }

    void requireAbsent() {
        if (reloaded || stillPresent()
                || !world.isChunkLoaded(FuelReceiptNativeChecks.FIRST.blockX >> 4, z))
            throw new AssertionError("Expected only the retained first furnace to remain loaded");
    }

    void reload(Runnable ready) {
        requireAbsent();
        HandlerList.unregisterAll(this);
        load(false, ready);
    }

    private void releaseSecond() {
        while (retained > 0) {
            if (!world.removePluginChunkTicket(targets.get(--retained), z, plugin))
                throw new AssertionError("Lost second furnace ticket");
        }
    }

    private void fail(Throwable error) {
        plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", error);
        if (Bukkit.isPrimaryThread()) close();
        else if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, this::close);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        HandlerList.unregisterAll(this);
        try {
            releaseSecond();
        } finally {
            releaseFirst.run();
        }
    }
}
