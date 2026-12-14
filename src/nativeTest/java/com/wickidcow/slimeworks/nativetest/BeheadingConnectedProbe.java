package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.BeheadingDrops;
import com.wickidcow.slimeworks.BeheadingWeaponSnapshot;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * Disposable connected-client evidence collector, never in the installation
 * JAR. Registers only a test template; no damage, item, loot or XP mutation.
 * One selected player, one attack observation, at most 120 log records.
 * Observations are evidence, not proof of the engine's actual weapon.
 */
final class BeheadingConnectedProbe implements Listener {
    private static final int LIMIT = 120;
    private final JavaPlugin plugin;
    private final UUID selected;
    private final ItemStack template;
    private int records, sequence, tick, earlySlot;
    private Entity target;
    private ItemStack earlyHand;
    private EntityDamageByEntityEvent lowestHit, monitorHit;
    private boolean monitorSnapshot;

    private BeheadingConnectedProbe(JavaPlugin plugin, UUID selected, ItemStack template) {
        this.plugin = plugin;
        this.selected = selected;
        this.template = template;
    }

    static void start(JavaPlugin plugin) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Probe requires primary thread");
        // Invalid or missing UUID fails closed; no test template is registered.
        UUID selected = UUID.fromString(System.getProperty("slimeworks.native.beheadingPlayer", ""));
        var id = BeheadingWeaponSnapshot.ID;
        if (RebarRegistry.ITEMS.getKeys().contains(id))
            throw new IllegalStateException("Beheading already registered; probe refused");
        var template = ItemStackBuilder.rebar(Material.IRON_SWORD, id)
                .set(DataComponentTypes.ITEM_MODEL, Key.key(id.toString()))
                .editPdc(pdc -> pdc.set(new NamespacedKey("slimeworks", "item_schema_version"),
                        PersistentDataType.INTEGER, 1)).build();
        RebarItem.register(RebarItem.class, template.clone());
        Bukkit.getPluginManager().registerEvents(new BeheadingConnectedProbe(plugin, selected, template), plugin);
        plugin.getLogger().info("SLIMEWORKS_BEHEADING_PROBE_READY (disposable server only; no rewards)");
    }

    private boolean selected(Player player) {
        return Bukkit.isPrimaryThread() && records < LIMIT && selected.equals(player.getUniqueId());
    }

    private boolean current(Entity entity) {
        return target == entity && tick == Bukkit.getCurrentTick();
    }

    private String hand(Player player) {
        var inventory = player.getInventory();
        return " slot=" + inventory.getHeldItemSlot() + " " + item(inventory.getItemInMainHand());
    }

    private String item(ItemStack item) {
        int wear = item.getItemMeta() instanceof Damageable damageable ? damageable.getDamage() : -1;
        return "material=" + item.getType().name()
                + " native=" + RebarItem.isRebarItem(item, BeheadingWeaponSnapshot.ID)
                + " wear=" + wear;
    }

    private void record(String message) {
        if (records >= LIMIT) return;
        records++;
        plugin.getLogger().info("SLIMEWORKS_BEHEADING_TRACE seq=" + sequence
                + " tick=" + Bukkit.getCurrentTick() + " " + message);
        if (records == LIMIT) {
            target = null;
            earlyHand = null;
            lowestHit = null;
            monitorHit = null;
            plugin.getLogger().info("SLIMEWORKS_BEHEADING_TRACE_LIMIT (restart disposable server for more)");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void pre(PrePlayerAttackEntityEvent event) {
        var player = event.getPlayer();
        if (!selected(player)) return;
        sequence++;
        tick = Bukkit.getCurrentTick();
        target = event.getAttacked();
        lowestHit = null;
        monitorHit = null;
        monitorSnapshot = false;
        earlySlot = player.getInventory().getHeldItemSlot();
        earlyHand = player.getInventory().getItemInMainHand().clone();
        record("pre target=" + target.getType().name() + " willAttack=" + event.willAttack()
                + " cancelled=" + event.isCancelled() + hand(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void preEnd(PrePlayerAttackEntityEvent event) {
        var player = event.getPlayer();
        if (!selected(player) || !current(event.getAttacked())) return;
        record("pre-monitor cancelled=" + event.isCancelled() + " unchanged=" + sameHand(player)
                + hand(player));
    }

    private boolean sameHand(Player player) {
        return earlyHand != null && earlySlot == player.getInventory().getHeldItemSlot()
                && earlyHand.equals(player.getInventory().getItemInMainHand());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void damageStart(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !selected(player)) return;
        boolean associated = current(event.getEntity());
        if (associated) lowestHit = event;
        record("damage-lowest target=" + event.getEntityType().name() + " preMatch=" + associated
                + " cause=" + event.getCause().name() + " cancelled=" + event.isCancelled()
                + " unchanged=" + (associated && sameHand(player)) + hand(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void damageEnd(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !selected(player)) return;
        boolean associated = current(event.getEntity()) && lowestHit == event;
        boolean snapshot = BeheadingWeaponSnapshot.capture(event, template) != null;
        if (associated) {
            monitorHit = event;
            monitorSnapshot = snapshot;
        }
        record("damage-monitor target=" + event.getEntityType().name() + " exactLowest=" + associated
                + " cancelled=" + event.isCancelled() + " finalDamage=" + event.getFinalDamage()
                + " snapshot=" + snapshot + " unchanged=" + (associated && sameHand(player)) + hand(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void death(EntityDeathEvent event) {
        if (!(event.getDamageSource().getCausingEntity() instanceof Player player) || !selected(player)) return;
        boolean exact = current(event.getEntity()) && monitorHit != null
                && BeheadingDrops.matchesObservedHit(event, monitorHit, tick);
        record("death target=" + event.getEntityType().name() + " exactHit=" + exact
                + " observedSnapshot=" + (exact && monitorSnapshot)
                + " cancelled=" + event.isCancelled() + " drops=" + event.getDrops().size()
                + " xp=" + event.getDroppedExp() + hand(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void wear(PlayerItemDamageEvent event) {
        if (!selected(event.getPlayer())) return;
        record("wear cancelled=" + event.isCancelled() + " damage=" + event.getDamage()
                + " " + item(event.getItem()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void broken(PlayerItemBreakEvent event) {
        if (!selected(event.getPlayer())) return;
        record("break " + item(event.getBrokenItem()));
    }
}
