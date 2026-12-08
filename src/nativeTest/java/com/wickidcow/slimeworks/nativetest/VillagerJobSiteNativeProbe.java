package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Disposable CI-only positive AI test; never included in the installable addon. */
final class VillagerJobSiteNativeProbe {
    private VillagerJobSiteNativeProbe() {}

    static void schedule(JavaPlugin harness, Runnable onPass, Consumer<Throwable> onFailure) {
        var fixture = new Fixture(Bukkit.getWorlds().getFirst());
        try {
            fixture.stage();
            new BukkitRunnable() {
                private int polls;

                @Override
                public void run() {
                    try {
                        if (fixture.acquired()) {
                            cancel();
                            fixture.cleanup();
                            harness.getLogger().info("SLIMEWORKS_NATIVE_VILLAGER_JOB_SITE_PASS (AI-selected farmer, exact composter and new trades)");
                            onPass.run();
                        } else if (++polls >= 80) {
                            throw new AssertionError("AI job acquisition timed out: " + fixture.diagnostics());
                        }
                    } catch (Throwable failure) {
                        cancel();
                        cleanupAfterFailure(fixture, failure);
                        onFailure.accept(failure);
                    }
                }
            }.runTaskTimer(harness, 10L, 10L);
        } catch (Throwable failure) {
            cleanupAfterFailure(fixture, failure);
            onFailure.accept(failure);
        }
    }

    private static void cleanupAfterFailure(Fixture fixture, Throwable failure) {
        try { fixture.cleanup(); }
        catch (Throwable cleanupFailure) { failure.addSuppressed(cleanupFailure); }
    }

    private static final class Fixture {
        private final World world;
        private final int y;
        private final List<Block> placed = new ArrayList<>();
        private final boolean wasForced;
        private final long originalTime, originalGameTime;
        private boolean clockChanged, forcedByProbe;
        private Block job;
        private Villager villager;
        private UUID originalId;

        Fixture(World world) {
            this.world = world;
            y = world.getMinHeight() + 110;
            wasForced = world.isChunkForceLoaded(0, 0);
            originalTime = world.getFullTime();
            originalGameTime = world.getGameTime();
        }

        void stage() {
            if (!wasForced) {
                world.setChunkForceLoaded(0, 0, true);
                forcedByProbe = true;
            }
            check(world.isChunkLoaded(0, 0), "AI probe chunk unavailable");
            // Work well above the other fixtures, inside one chunk, with a flat
            // floor and two-block-high walls. Only overwrite empty air.
            for (int x = 4; x <= 10; x++) {
                for (int z = 4; z <= 10; z++) {
                    place(x, y, z, Material.STONE);
                    if (x == 4 || x == 10 || z == 4 || z == 10) {
                        place(x, y + 1, z, Material.STONE);
                        place(x, y + 2, z, Material.STONE);
                    }
                }
            }
            job = world.getBlockAt(8, y + 1, 7);
            place(8, y + 1, 7, Material.COMPOSTER);
            world.setTime(3000L);
            clockChanged = true;
            villager = world.spawn(new Location(world, 7.5, y + 1, 7.5), Villager.class, v -> {
                v.setAI(false);
                v.setAdult();
                v.setPersistent(true);
            });
            originalId = villager.getUniqueId();
            check(villager.isValid() && !villager.isTrading() && villager.getTrader() == null
                    && villager.getMemory(MemoryKey.JOB_SITE) == null
                    && villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE) == null,
                    "AI probe must start without trader or claimed/potential job site");
            villager.setProfession(Villager.Profession.LIBRARIAN);
            villager.setVillagerLevel(3);
            villager.setVillagerExperience(85);
            villager.setRestocksToday(2);
            var oldTrade = new MerchantRecipe(ItemStack.of(Material.DIAMOND_BLOCK), 12);
            oldTrade.addIngredient(ItemStack.of(Material.EMERALD, 4));
            oldTrade.setUses(5);
            villager.setRecipes(List.of(oldTrade));
            check(villager.getRecipeCount() == 1 && villager.getRecipe(0).getUses() == 5,
                    "AI probe did not stage prior trade");
            // Same public API sequence as the synchronous reset probe.
            villager.setVillagerExperience(0);
            villager.setVillagerLevel(1);
            villager.setRestocksToday(0);
            villager.setProfession(Villager.Profession.NONE);
            villager.setRecipes(List.of());
            check(villager.getProfession() == Villager.Profession.NONE
                    && villager.getRecipeCount() == 0
                    && villager.getMemory(MemoryKey.JOB_SITE) == null
                    && villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE) == null,
                    "Reset did not establish a jobless villager");
            villager.setAI(true);
        }

        private void place(int x, int y, int z, Material material) {
            Block block = world.getBlockAt(x, y, z);
            check(block.getType() == Material.AIR, "AI fixture space occupied: " + block);
            placed.add(block);
            block.setType(material, true);
        }

        boolean acquired() {
            check(villager.isValid() && villager.getUniqueId().equals(originalId),
                    "AI fixture villager disappeared or changed identity");
            Location site = villager.getMemory(MemoryKey.JOB_SITE);
            if (villager.getProfession() != Villager.Profession.FARMER || site == null) return false;
            check(world.equals(site.getWorld()) && site.getBlockX() == job.getX()
                    && site.getBlockY() == job.getY() && site.getBlockZ() == job.getZ(),
                    "Villager claimed an unexpected job site: " + site);
            check(villager.getVillagerLevel() == 1 && villager.getVillagerExperience() == 0,
                    "Newly employed villager retained prior career progression");
            // The public getter may generate the vanilla offers lazily; no
            // resetOffers call or explicit profession assignment after AI starts.
            var offers = villager.getRecipes();
            if (offers.isEmpty()) return false;
            check(offers.stream().noneMatch(offer ->
                    offer.getResult().getType() == Material.DIAMOND_BLOCK),
                    "Previously used custom trade survived natural employment");
            return true;
        }

        String diagnostics() {
            return "profession=" + villager.getProfession()
                    + " site=" + villager.getMemory(MemoryKey.JOB_SITE)
                    + " potential=" + villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE)
                    + " location=" + villager.getLocation() + " time=" + world.getTime();
        }

        void cleanup() {
            if (villager != null) {
                villager.remove();
                villager = null;
            }
            for (int i = placed.size() - 1; i >= 0; i--) {
                placed.get(i).setType(Material.AIR, true);
            }
            placed.clear();
            if (clockChanged) {
                world.setFullTime(originalTime + Math.max(0L, world.getGameTime() - originalGameTime));
                clockChanged = false;
            }
            if (forcedByProbe) {
                world.setChunkForceLoaded(0, 0, false);
                forcedByProbe = false;
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
