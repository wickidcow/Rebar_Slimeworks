package com.wickidcow.slimeworks;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;

/** Multiverse-Inventories owns player profiles. Never copy, save, clear or restore player stacks here. */
final class CoexistenceInventories implements Listener {
    private static final String ROOT = "org.mvplugins.multiverse.inventories.";
    private final Plugin mvi;
    private final CoexistencePreview gate;
    private final Object groups;
    private final Object config;
    private final Method bypass;
    private final Method forWorld;
    private final Set<Object> required;
    private final Map<UUID, String> arrivals = new HashMap<>();
    private final Map<UUID, String> sessions = new HashMap<>();
    private final Class<? extends Event> change;
    private boolean failed;

    CoexistenceInventories(Plugin plugin, CoexistencePreview gate) throws ReflectiveOperationException {
        this.gate = gate;
        mvi = plugin.getServer().getPluginManager().getPlugin("Multiverse-Inventories");
        if (mvi == null || !mvi.isEnabled()) throw new IllegalStateException("Multiverse-Inventories required");
        var loader = mvi.getClass().getClassLoader();
        var api = loader.loadClass(ROOT + "MultiverseInventoriesApi").getMethod("get").invoke(null);
        groups = read(api, "getWorldGroupManager");
        config = read(api, "getInventoriesConfig");
        bypass = config.getClass().getMethod("getEnableBypassPermissions");
        forWorld = loader.loadClass(ROOT + "profile.group.WorldGroupManager")
                .getMethod("getGroupsForWorld", String.class);
        var shares = loader.loadClass(ROOT + "share.Sharables");
        required = Set.of(shares.getField("INVENTORY").get(null), shares.getField("ARMOR").get(null),
                shares.getField("OFF_HAND").get(null), shares.getField("ENDER_CHEST").get(null));
        change = loader.loadClass(ROOT + "event.WorldChangeShareHandlingEvent").asSubclass(Event.class);
    }

    void install(Plugin plugin) {
        var manager = plugin.getServer().getPluginManager();
        manager.registerEvents(this, plugin);
        manager.registerEvent(change, this, EventPriority.MONITOR, (listener, event) -> observe(event), plugin, true);
    }

    private static Object read(Object owner, String method) throws ReflectiveOperationException {
        return owner.getClass().getMethod(method).invoke(owner);
    }

    private String dedicatedGroup() throws ReflectiveOperationException {
        if (failed || !mvi.isEnabled() || !Boolean.FALSE.equals(bypass.invoke(config))) return null;
        String world = gate.policy.name().toLowerCase(java.util.Locale.ROOT);
        var matches = (List<?>) forWorld.invoke(groups, world);
        if (matches.size() != 1) return null;
        Object group = matches.getFirst();
        String name = (String) read(group, "getName");
        return CoexistencePolicy.isolated(world, name, (Set<?>) read(group, "getConfigWorlds"),
                (Set<?>) read(group, "getApplicableWorlds"), (Set<?>) read(group, "getApplicableShares"),
                required) ? name : null;
    }

    private void stop(Exception ex) {
        if (!failed) mvi.getLogger().severe("Slimeworks inventory checks suspended: " + ex);
        failed = true;
        sessions.clear();
        arrivals.clear();
    }

    // MVI emits this before switching. Require a subsequent PlayerChangedWorldEvent as well.
    private void observe(Event event) {
        if (!change.isInstance(event) || failed) return;
        try {
            if (!gate.policy.name().equals(read(event, "getToWorld"))) return;
            Player player = (Player) read(event, "getPlayer");
            UUID id = player.getUniqueId();
            arrivals.remove(id);
            sessions.remove(id);
            String group = dedicatedGroup();
            if (group == null || !gate.allowed(player, player.getWorld())) return;
            var saved = new HashSet<>();
            for (Object profile : (List<?>) read(event, "getWriteProfiles")) {
                var key = read(profile, "getProfileKey");
                if (!id.equals(read(key, "getPlayerUUID")) || group.equals(read(key, "getDataName"))) return;
                saved.addAll((Set<?>) read(profile, "getShares"));
            }
            if (!saved.containsAll(required)) return;
            int found = 0;
            for (Object profile : (List<?>) read(event, "getReadProfiles")) {
                var fields = (Set<?>) read(profile, "getShares");
                if (java.util.Collections.disjoint(required, fields)) continue;
                var key = read(profile, "getProfileKey");
                if (!id.equals(read(key, "getPlayerUUID")) || !group.equals(read(key, "getDataName"))
                        || !"GROUP".equals(((Enum<?>) read(key, "getContainerType")).name())
                        || !fields.containsAll(required)) return;
                found++;
            }
            if (found == 1) arrivals.put(id, group);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            stop(ex);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void changed(PlayerChangedWorldEvent event) {
        var player = event.getPlayer();
        var id = player.getUniqueId();
        sessions.remove(id);
        String group = arrivals.remove(id);
        if (group != null && gate.allowed(player, player.getWorld())) sessions.put(id, group);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        arrivals.remove(event.getPlayer().getUniqueId());
        sessions.remove(event.getPlayer().getUniqueId());
    }

    boolean admits(Player player) {
        UUID id = player.getUniqueId();
        String expected = sessions.get(id);
        if (expected == null) return false;
        try {
            if (gate.allowed(player, player.getWorld()) && expected.equals(dedicatedGroup())) return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            stop(ex);
        }
        sessions.remove(id);
        return false;
    }

    private boolean ready(Player player, World world) {
        try {
            return gate.allowed(player, world) && dedicatedGroup() != null;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            stop(ex);
            return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void travel(PlayerTeleportEvent event) {
        if (event.getTo() == null) return;
        World from = event.getFrom().getWorld(), to = event.getTo().getWorld();
        if (from == to || (!gate.matches(from) && !gate.matches(to))) return;
        Player player = event.getPlayer();
        var view = player.getOpenInventory();
        if (event instanceof PlayerPortalEvent || player.isInsideVehicle() || !player.getPassengers().isEmpty()
                || !player.getItemOnCursor().getType().isAir() || view.getType() != InventoryType.CRAFTING
                || !view.getTopInventory().isEmpty() || (gate.matches(to) && !ready(player, to))
                || (gate.matches(from) && !safeExit(player.getUniqueId()))) {
            event.setCancelled(true);
            player.sendMessage("Slimeworks travel blocked. Clear cursor and crafting grid, close menus and check isolation.");
        }
    }

    private boolean safeExit(UUID id) {
        try {
            String current = dedicatedGroup();
            return current != null && current.equals(sessions.getOrDefault(id, current));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            stop(ex);
            return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void portal(PlayerPortalEvent event) { travel(event); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void portal(EntityPortalEvent event) {
        if (gate.matches(event.getFrom().getWorld())
                || (event.getTo() != null && gate.matches(event.getTo().getWorld()))) event.setCancelled(true);
    }
}
