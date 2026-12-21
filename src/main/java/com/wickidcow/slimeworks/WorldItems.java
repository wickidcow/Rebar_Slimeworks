package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/** Installed once in isolated mode only. Keep disabled types registered for lossless storage. */
final class WorldItems implements org.bukkit.event.Listener {
    private static UUID world;
    private static Set<String> disabled = Set.of();

    static void install(Path directory, UUID id) throws IOException, InvalidConfigurationException {
        Path path = directory.resolve("items.yml");
        var keys = RebarRegistry.ITEMS.getKeys().stream().filter(k -> k.getNamespace().equals("slimeworks"))
                .map(k -> k.getKey()).sorted().toList();
        if (keys.isEmpty()) throw new IOException("No registered Slimeworks items");
        var file = new YamlConfiguration();
        file.options().pathSeparator(':');
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            file.options().setHeader(java.util.List.of("Set individual Slimeworks IDs to false. Restart after editing."));
            for (String key : keys) file.set(key, true);
            Files.writeString(path, file.saveToString(), java.nio.file.StandardOpenOption.CREATE_NEW);
        }
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe items.yml");
        file.load(path.toFile());
        var off = new HashSet<String>();
        for (String key : file.getKeys(false)) {
            if (!keys.contains(key) || !file.isBoolean(key)) throw new IOException("Invalid items.yml setting " + key);
            if (!file.getBoolean(key)) off.add(key);
        }
        world = id;
        disabled = Set.copyOf(off);
    }

    static boolean blocked(World location, ItemStack... stacks) {
        if (disabled.isEmpty() || !world.equals(location.getUID())) return false;
        for (ItemStack stack : stacks) {
            if (stack == null || stack.getType().isAir() || !RebarItem.isRebarItem(stack)) continue;
            var item = RebarItem.fromStack(stack);
            if (item != null && item.getKey().getNamespace().equals("slimeworks")
                    && disabled.contains(item.getKey().getKey())) return true;
        }
        return false;
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
    public void interact(org.bukkit.event.player.PlayerInteractEvent event) {
        if (blocked(event.getPlayer().getWorld(), event.getItem())) event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST, ignoreCancelled = true)
    public void consume(org.bukkit.event.player.PlayerItemConsumeEvent event) {
        if (blocked(event.getPlayer().getWorld(), event.getItem())) event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST, ignoreCancelled = true)
    public void dispense(org.bukkit.event.block.BlockDispenseEvent event) {
        if (world.equals(event.getBlock().getWorld().getUID())
                && (EnergyHardwarePlacementGuard.isDormantHardware(event.getItem())
                || blocked(event.getBlock().getWorld(), event.getItem()))) event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST, ignoreCancelled = true)
    public void craft(org.bukkit.event.inventory.CraftItemEvent event) {
        World location = event.getWhoClicked().getWorld();
        if (blocked(location, event.getInventory().getMatrix()) || blocked(location, event.getCurrentItem()))
            event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void mine(org.bukkit.event.block.BlockBreakEvent event) {
        if (blocked(event.getPlayer().getWorld(), event.getPlayer().getInventory().getItemInMainHand()))
            event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void hit(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof org.bukkit.entity.Player player
                && blocked(player.getWorld(), player.getInventory().getItemInMainHand())) event.setCancelled(true);
    }
}
