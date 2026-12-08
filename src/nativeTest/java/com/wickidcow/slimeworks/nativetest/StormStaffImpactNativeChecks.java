package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.StormStaffAuthorization;
import com.wickidcow.slimeworks.StormStaffImpact;
import com.wickidcow.slimeworks.StormStaffProtection;
import com.wickidcow.slimeworks.StormStaffTarget;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Cow;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Disposable ticking comparison, and explicit area-authorization failure controls. */
final class StormStaffImpactNativeChecks {
    private StormStaffImpactNativeChecks() {}

    static void schedule(JavaPlugin harness, SlimeworksItems items, Runnable onPass, Consumer<Throwable> onFailure) {
        var fixture = new Fixture(harness);
        try {
            fixture.stage(items);
            Bukkit.getScheduler().runTaskLater(harness, () -> {
                try {
                    fixture.verify();
                    fixture.cleanup();
                    harness.getLogger().info("SLIMEWORKS_NATIVE_STORM_IMPACT_PASS (area authorization, real damage control, effect-only non-damage and ignition observation)");
                    onPass.run();
                } catch (Throwable failure) {
                    try { fixture.cleanup(); } catch (Throwable cleanup) { failure.addSuppressed(cleanup); }
                    onFailure.accept(failure);
                }
            }, 40L);
        } catch (Throwable failure) {
            try { fixture.cleanup(); } catch (Throwable cleanup) { failure.addSuppressed(cleanup); }
            onFailure.accept(failure);
        }
    }

    private static final class Fixture implements Listener {
        final JavaPlugin harness;
        final World world = Bukkit.getWorlds().getFirst();
        final int y = world.getMinHeight() + 180;
        final List<int[]> forced = new ArrayList<>();
        final List<Block> placed = new ArrayList<>();
        Cow control, effect;
        LightningStrike realBolt, effectBolt;
        double effectHealth;
        int realDamage, effectDamage, effectIgnition, realIgnition;

        Fixture(JavaPlugin harness) { this.harness = harness; }

        void stage(SlimeworksItems items) {
            for (int x = -1; x <= 2; x++) for (int z = -1; z <= 0; z++) {
                if (!world.isChunkForceLoaded(x,z)) {
                    world.setChunkForceLoaded(x,z,true);
                    forced.add(new int[]{x,z});
                }
                check(world.isChunkLoaded(x,z), "Impact fixture needs loaded chunk");
            }
            // Two separated elevated platforms; only fixture-owned blocks changed.
            for (int center : new int[]{7,39}) {
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                    Block block = world.getBlockAt(center + dx, y, 7 + dz);
                    check(block.getType().isAir(), "Impact fixture would overwrite a block");
                    placed.add(block);
                    block.setType(Material.STONE, false);
                }
            }
            verifyPolicy();
            StormStaffDamageNativeChecks.run(harness, items, new Location(world,7.5,y+12,7.5,0,90));
            control = spawn(7.5);
            effect = spawn(39.5);
            effectHealth = effect.getHealth();
            Bukkit.getPluginManager().registerEvents(this, harness);
            realBolt = world.strikeLightning(control.getLocation());
            effectBolt = world.strikeLightningEffect(effect.getLocation());
            check(realBolt.isValid() && !realBolt.isEffect() && effectBolt.isValid() && effectBolt.isEffect(),
                    "Expected distinct admitted native bolt kinds");
        }

        Cow spawn(double x) {
            return world.spawn(new Location(world,x,y+1,7.5), Cow.class, cow -> {
                cow.setAI(false);
                cow.setPersistent(true);
                cow.setGravity(false);
            });
        }

        void verifyPolicy() {
            var eye = new Location(world,7.5,y+12,7.5,0,90);
            var target = StormStaffTarget.resolve(eye,eye.getDirection());
            check(target != null, "Impact target unavailable");
            var impact = StormStaffImpact.capture(target);
            check(impact != null && impact.worldId().equals(world.getUID()) &&
                    impact.maxX()-impact.minX()==16 && impact.maxY()-impact.minY()==16 &&
                    impact.maxZ()-impact.minZ()==16, "Wrong conservative impact volume");
            check(StormStaffImpact.capture(new Location(world,7.5,world.getMinHeight()+1,7.5)) == null &&
                    StormStaffImpact.capture(new Location(world,7.5,world.getMaxHeight()-1,7.5)) == null &&
                    StormStaffImpact.capture(new Location(world,Double.NaN,y,7.5)) == null,
                    "Invalid impact admitted");
            var remote = new Location(world,160_007.5,y,160_007.5);
            int cx=remote.getBlockX()>>4, cz=remote.getBlockZ()>>4;
            check(!world.isChunkLoaded(cx,cz) && StormStaffImpact.capture(remote)==null &&
                    !world.isChunkLoaded(cx,cz), "Remote area admitted or loaded");
            var services = Bukkit.getServicesManager();
            var logger = harness.getLogger();
            boolean[] permitted = {true};
            GameMode[] mode = {GameMode.SURVIVAL};
            int[] calls = {0};
            Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class}, (self, method, args) -> switch(method.getName()) {
                        case "isOnline" -> true;
                        case "isDead", "isInsideVehicle" -> false;
                        case "getGameMode" -> mode[0];
                        case "getWorld" -> world;
                        case "getLocation" -> eye.clone().subtract(0,1.62,0);
                        case "getEyeLocation" -> eye.clone();
                        case "hasPermission" -> {
                            check(StormStaffAuthorization.PERMISSION.equals(args[0]), "Wrong permission");
                            yield permitted[0];
                        }
                        default -> throw new AssertionError("Unexpected player method: " + method.getName());
                    });
            StormStaffProtection approve = (p,a) -> {
                calls[0]++;
                check(p == player && a.equals(impact), "Provider did not receive exact impact");
                check(!StormStaffAuthorization.allows(player,target,logger), "Recursive approval admitted");
                return true;
            };
            StormStaffProtection deny = (p,a) -> false;
            StormStaffProtection throwing = (p,a) -> { throw new IllegalStateException("Intentional protection test"); };
            StormStaffProtection moving = (p,a) -> { eye.setYaw(90); return true; };
            StormStaffProtection withdrawing = new StormStaffProtection() {
                @Override public boolean canStrike(Player p, StormStaffImpact a) {
                    services.unregister(StormStaffProtection.class,this);
                    return true;
                }
            };
            check(services.getRegistrations(StormStaffProtection.class).isEmpty(), "Unexpected default provider");
            try {
                check(!StormStaffAuthorization.allows(player,target,logger), "Absent provider admitted");
                services.register(StormStaffProtection.class,approve,harness,ServicePriority.Normal);
                permitted[0]=false;
                check(!StormStaffAuthorization.allows(player,target,logger) && calls[0]==0, "Permission denial reached provider");
                permitted[0]=true;
                mode[0]=GameMode.CREATIVE;
                check(!StormStaffAuthorization.allows(player,target,logger) && calls[0]==0, "Creative reached provider");
                mode[0]=GameMode.SURVIVAL;
                check(!StormStaffAuthorization.allows(player,target.clone().add(1,0,0),logger) &&
                        calls[0]==0, "Stale target reached provider");
                check(StormStaffAuthorization.allows(player,target,logger) && calls[0]==1, "Valid preflight denied");
                services.register(StormStaffProtection.class,deny,harness,ServicePriority.Normal);
                check(!StormStaffAuthorization.allows(player,target,logger) && calls[0]==1, "Ambiguous providers admitted");
                services.unregister(StormStaffProtection.class,approve);
                check(!StormStaffAuthorization.allows(player,target,logger), "Deny provider admitted");
                services.unregister(StormStaffProtection.class,deny);
                services.register(StormStaffProtection.class,throwing,harness,ServicePriority.Normal);
                check(!StormStaffAuthorization.allows(player,target,logger), "Throwing provider admitted");
                services.unregister(StormStaffProtection.class,throwing);
                services.register(StormStaffProtection.class,moving,harness,ServicePriority.Normal);
                check(!StormStaffAuthorization.allows(player,target,logger), "Changed aim admitted");
                eye.setYaw(0);
                services.unregister(StormStaffProtection.class,moving);
                services.register(StormStaffProtection.class,withdrawing,harness,ServicePriority.Normal);
                check(!StormStaffAuthorization.allows(player,target,logger), "Withdrawn provider admitted");
            } finally {
                for (var provider : List.of(approve,deny,throwing,moving,withdrawing))
                    services.unregister(StormStaffProtection.class,provider);
            }
        }

        @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
        public void damage(EntityDamageEvent event) {
            if (event.getCause()!=EntityDamageEvent.DamageCause.LIGHTNING) return;
            if (event.getEntity().equals(control)) realDamage++;
            if (event.getEntity().equals(effect)) effectDamage++;
        }

        @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=false)
        public void ignition(BlockIgniteEvent event) {
            if (!event.getBlock().getWorld().equals(world) ||
                    event.getCause()!=BlockIgniteEvent.IgniteCause.LIGHTNING ||
                    event.getBlock().getY()<y-2 || event.getBlock().getY()>y+6 ||
                    Math.abs(event.getBlock().getZ()-7)>6) return;
            int x=event.getBlock().getX();
            if (Math.abs(x-7)<=6) { realIgnition++; event.setCancelled(true); }
            if (Math.abs(x-39)<=6) { effectIgnition++; event.setCancelled(true); }
        }

        void verify() {
            check(realDamage>0, "Positive real bolt did not deliver a lightning damage event");
            check(effect.isValid() && effect.getHealth()==effectHealth && effect.getFireTicks()<=0 &&
                    effectDamage==0 && effectIgnition==0, "Effect-only bolt caused damage or ignition");
            harness.getLogger().info("Storm impact probe: real damage="+realDamage+", control ignition attempts="+realIgnition+
                    ", effect damage="+effectDamage+", effect ignition attempts="+effectIgnition);
        }

        void cleanup() {
            HandlerList.unregisterAll(this);
            if (realBolt!=null) realBolt.remove();
            if (effectBolt!=null) effectBolt.remove();
            if (control!=null) control.remove();
            if (effect!=null) effect.remove();
            for (Block block : placed) block.setType(Material.AIR,false);
            for (int[] chunk : forced) world.setChunkForceLoaded(chunk[0],chunk[1],false);
        }
    }

    private static void check(boolean condition,String reason) { if (!condition) throw new AssertionError(reason); }
}
