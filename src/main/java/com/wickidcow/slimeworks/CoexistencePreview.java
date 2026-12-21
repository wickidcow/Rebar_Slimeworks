package com.wickidcow.slimeworks;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Select either read-only preview or isolated gameplay before ordinary registration. */
final class CoexistencePreview implements Listener {
    final CoexistencePolicy policy;
    private final Plugin legacy;
    private final Object settings;
    private final Method released;
    private boolean failed;

    private CoexistencePreview(CoexistencePolicy policy, Plugin legacy) throws ReflectiveOperationException {
        this.policy = policy;
        this.legacy = legacy;
        settings = legacy.getClass().getMethod("getWorldSettingsService").invoke(null);
        released = settings.getClass().getMethod("isMultiblockWorldDisabled", UUID.class);
    }

    static boolean installOrStop(SlimeworksPlugin plugin) {
        var manager = plugin.getServer().getPluginManager();
        Plugin legacy = manager.getPlugin("Slimefun");
        try {
            // Bukkit's normal getConfig() may silently substitute defaults after a parse failure.
            var config = new YamlConfiguration();
            config.load(new File(plugin.getDataFolder(), "config.yml"));
            if (config.contains("coexistence") && !config.isBoolean("coexistence.enabled"))
                throw new IllegalArgumentException("Expected coexistence.enabled to be true or false");
            if (!config.getBoolean("coexistence.enabled")) {
                if (legacy == null) return false;
                throw new IllegalStateException("Slimefun detected. Unrestricted Slimeworks startup refused");
            }
            if (legacy == null || !legacy.isEnabled())
                throw new IllegalStateException("Coexistence requires running Slimefun Legacy");
            String uuid = config.getString("coexistence.world-uuid", "");
            UUID id = UUID.fromString(uuid);
            if (!id.toString().equalsIgnoreCase(uuid))
                throw new IllegalArgumentException("Use the full world UUID");
            var policy = new CoexistencePolicy(config.getString("coexistence.world"), id);
            var gate = new CoexistencePreview(policy, legacy);
            manager.registerEvents(new ChargedCapacitorGuard(id), plugin);
            if (config.contains("coexistence.gameplay") && !config.isBoolean("coexistence.gameplay"))
                throw new IllegalArgumentException("Expected boolean coexistence.gameplay");
            if (config.getBoolean("coexistence.gameplay", true)) {
                var file = CoexistenceStations.prepare(plugin.getDataFolder().toPath(), policy.name());
                var worldSettings = new YamlConfiguration();
                worldSettings.load(file.toFile());
                var stations = CoexistenceStations.parse(worldSettings.getValues(false));
                var isolation = new CoexistenceInventories(plugin, gate);
                plugin.registerWithRebar();
                var items = new SlimeworksItems(plugin);
                items.registerCoexistence();
                WorldItems.install(file.getParent(), id);
                manager.registerEvents(new WorldItems(), plugin);
                isolation.install(plugin);
                var machines = new CoexistenceMachines(plugin, isolation, items, gate, stations);
                manager.registerEvents(machines, plugin);
                manager.registerEvents(machines.generators, plugin);
                plugin.getLogger().info("World settings " + file + " " + stations);
                plugin.getLogger().warning("Staging gameplay armed for " + policy + ". Requires isolated MVI arrival.");
                return true;
            }
            manager.registerEvents(gate, plugin);
            plugin.getLogger().info("Read-only table preview for " + policy + ". No Slimeworks gameplay enabled.");
        } catch (ReflectiveOperationException | IOException | InvalidConfigurationException | RuntimeException ex) {
            plugin.getLogger().severe("Slimeworks startup stopped: " + ex);
            manager.disablePlugin(plugin);
        }
        return true;
    }

    boolean matches(org.bukkit.World world) {
        return world != null && (policy.name().equalsIgnoreCase(world.getName()) || policy.id().equals(world.getUID()));
    }

    boolean allowed(org.bukkit.entity.Player player, org.bukkit.World world) {
        return world != null && policy.admits(world.getName(), world.getUID(),
                player.hasPermission("slimeworks.coexistence.play"), this::released);
    }

    private boolean released(UUID id) {
        if (failed || !legacy.isEnabled()) return false;
        try {
            return Boolean.TRUE.equals(released.invoke(settings, id));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            failed = true;
            Bukkit.getLogger().severe("Slimeworks coexistence stopped: " + ex);
            return false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void inspect(PlayerInteractEvent event) {
        if (!Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND || event.hasItem()
                || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        var top = event.getClickedBlock();
        if (top == null || top.getType() != Material.CRAFTING_TABLE) return;
        var world = top.getWorld();
        var player = event.getPlayer();
        if (player.getWorld() != world || !player.isSneaking() || top.getY() <= world.getMinHeight()
                || !policy.admits(world.getName(), world.getUID(),
                        player.hasPermission("slimeworks.coexistence.preview"), this::released)) return;
        // Same column, no neighbouring chunk reads. Never open a live inventory or generate loot.
        var bottom = top.getRelative(BlockFace.DOWN);
        if (bottom.getType() != Material.DISPENSER || !(bottom.getState() instanceof Dispenser dispenser)
                || dispenser.isLocked() || dispenser.getLootTable() != null) return;
        var inventory = dispenser.getSnapshotInventory();
        if (inventory.getSize() != 9) return;
        var slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack == null || stack.getType().isAir()) {
                slots[i] = new CraftingTransaction.Slot(null, 0, 0, false);
            } else {
                Material type = stack.getType();
                boolean plain = (type == Material.STONE || type == Material.BOWL) && stack.isSimilar(ItemStack.of(type));
                slots[i] = new CraftingTransaction.Slot(plain ? type.getKey().toString() : "foreign",
                        stack.getAmount(), stack.getMaxStackSize(), false);
            }
        }
        player.sendMessage("[Slimeworks preview] Enhanced Crafting Table | Gold Pan: "
                + CoexistencePolicy.preview(slots) + " | No items changed.");
    }
}
