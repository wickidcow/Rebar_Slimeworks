package com.wickidcow.slimeworks;

import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

/** Native event-only board acquisition; no entity scans, scheduled tasks or persistent player maps. */
public final class BasicCircuitBoardDrops implements Listener {
    public static final String CONFIG_KEY = "drops.basic-circuit-board-percent";
    public static final int DEFAULT_PERCENT = 75;
    private final ItemStack board;
    private final int percent;
    private final IntSupplier roll;

    public BasicCircuitBoardDrops(SlimeworksItems items, int percent) {
        this(items, percent, () -> ThreadLocalRandom.current().nextInt(100));
    }

    /** Deterministic roll injection for the isolated Paper regression harness. */
    public BasicCircuitBoardDrops(SlimeworksItems items, int percent, IntSupplier roll) {
        this.board = Objects.requireNonNull(items).basicCircuitBoard();
        this.percent = Math.clamp(percent, 0, 100);
        this.roll = Objects.requireNonNull(roll);
    }

    public static int configuredPercent(JavaPlugin plugin) {
        return Math.clamp(plugin.getConfig().getInt(CONFIG_KEY, DEFAULT_PERCENT), 0, 100);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (event.getEntityType() != EntityType.IRON_GOLEM) return;
        appendDrop(event.getEntityType(), event.getEntity().getKiller() != null, event.getDrops());
    }

    /** Shared drop calculation, called only once by the death event. */
    public boolean appendDrop(EntityType type, boolean playerCredited, List<ItemStack> drops) {
        if (type != EntityType.IRON_GOLEM || !playerCredited || percent == 0) return false;
        if (percent < 100) {
            int value = roll.getAsInt();
            if (value < 0 || value >= 100) throw new IllegalStateException("Drop roll outside 0..99");
            if (value >= percent) return false;
        }
        drops.add(board.clone());
        return true;
    }
}
