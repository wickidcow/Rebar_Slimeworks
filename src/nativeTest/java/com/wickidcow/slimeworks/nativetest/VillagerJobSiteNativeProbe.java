package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.VillagerCareerReset;
import com.wickidcow.slimeworks.VillagerRuneAuthorization;
import com.wickidcow.slimeworks.VillagerRuneProtection;
import com.wickidcow.slimeworks.VillagerRuneTransaction;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.ServicePriority;
import java.lang.reflect.Proxy;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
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
            fixture.stage(harness);
            new BukkitRunnable() {
                private int polls;

                @Override
                public void run() {
                    try {
                        if (fixture.acquired()) {
                            cancel();
                            fixture.cleanup();
                            harness.getLogger().info("SLIMEWORKS_NATIVE_VILLAGER_JOB_SITE_PASS (guarded career reset, managed-entity refusals, fail-closed protection preflight, guarded Rune debit, AI-selected farmer, claimed-site refusal)");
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

        void stage(JavaPlugin harness) {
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
            // Refusal probes must not mutate the age/brain of the positive
            // AI-acquisition subject. Both fixtures are staged in this tick.
            verifyRefusals();
            verifyProtection(harness);
            verifyRuneTransaction(harness);
            villager = spawnExperiencedVillager();
            originalId = villager.getUniqueId();
            villager.setAI(true);
            check(VillagerCareerReset.inspect(villager) == VillagerCareerReset.Status.ELIGIBLE,
                    "Plain jobless-POI experienced villager must be eligible");
            check(VillagerCareerReset.reset(villager) == VillagerCareerReset.Status.RESET,
                    "Career reset primitive refused eligible villager");
            check(villager.getProfession() == Villager.Profession.NONE
                    && villager.getRecipeCount() == 0
                    && villager.getMemory(MemoryKey.JOB_SITE) == null
                    && villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE) == null,
                    "Reset did not establish a jobless villager");
            check(VillagerCareerReset.reset(villager) == VillagerCareerReset.Status.NO_PROFESSION,
                    "Reset replay on already jobless villager must be refused");
        }

        private Villager spawnExperiencedVillager() {
            Villager subject = world.spawn(new Location(world, 7.5, y + 1, 7.5), Villager.class, v -> {
                v.setAI(false);
                v.setAdult();
                v.setPersistent(true);
            });
            try {
                stageCareer(subject);
                return subject;
            } catch (RuntimeException | Error failure) {
                subject.remove();
                throw failure;
            }
        }

        private void stageCareer(Villager subject) {
            check(subject.isValid() && !subject.isTrading() && subject.getTrader() == null
                    && subject.getMemory(MemoryKey.JOB_SITE) == null
                    && subject.getMemory(MemoryKey.POTENTIAL_JOB_SITE) == null,
                    "AI probe must start without trader or claimed/potential job site");
            subject.setProfession(Villager.Profession.LIBRARIAN);
            subject.setVillagerLevel(3);
            subject.setVillagerExperience(85);
            subject.setRestocksToday(2);
            var oldTrade = new MerchantRecipe(ItemStack.of(Material.DIAMOND_BLOCK), 12);
            oldTrade.addIngredient(ItemStack.of(Material.EMERALD, 4));
            oldTrade.setUses(5);
            subject.setRecipes(List.of(oldTrade));
            check(subject.getRecipeCount() == 1 && subject.getRecipe(0).getUses() == 5,
                    "AI probe did not stage prior trade");
        }

        private void verifyRefusals() {
            Villager subject = spawnExperiencedVillager();
            try {
                expectRefusal(subject, VillagerCareerReset.Status.AI_DISABLED);
                subject.setAI(true);
                subject.customName(Component.text("Managed test villager"));
                expectRefusal(subject, VillagerCareerReset.Status.CUSTOM_ENTITY);
                subject.customName(null);
                var managed = new NamespacedKey("slimeworks", "native_test_managed_villager");
                subject.getPersistentDataContainer().set(managed, PersistentDataType.INTEGER, 1);
                expectRefusal(subject, VillagerCareerReset.Status.CUSTOM_ENTITY);
                subject.getPersistentDataContainer().remove(managed);
                subject.addScoreboardTag("slimeworks_native_test_managed");
                expectRefusal(subject, VillagerCareerReset.Status.CUSTOM_ENTITY);
                subject.removeScoreboardTag("slimeworks_native_test_managed");
                subject.setBaby();
                expectRefusal(subject, VillagerCareerReset.Status.CHILD);
            } finally {
                subject.remove();
            }
        }

        private void verifyProtection(JavaPlugin harness) {
            Villager subject = spawnExperiencedVillager();
            var services = Bukkit.getServicesManager();
            boolean[] permission = {true};
            GameMode[] mode = {GameMode.SURVIVAL};
            Location[] position = {subject.getLocation().clone()};
            int[] calls = {0};
            var logger = harness.getLogger();
            Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                        case "isOnline" -> true;
                        case "isDead" -> false;
                        case "getGameMode" -> mode[0];
                        case "getWorld" -> world;
                        case "getLocation" -> position[0].clone();
                        case "hasPermission" -> {
                            check(VillagerRuneAuthorization.PERMISSION.equals(args[0]), "Wrong permission");
                            yield permission[0];
                        }
                        default -> throw new AssertionError("Unexpected authorization player method: " + method.getName());
                    });
            var event = new PlayerInteractEntityEvent(player, subject, EquipmentSlot.HAND);
            VillagerRuneProtection approve = (p,v) -> {
                calls[0]++;
                check(p == player && v == subject, "Wrong protection target");
                check(!VillagerRuneAuthorization.allows(event, logger), "Recursive authorization accepted");
                return true;
            };
            VillagerRuneProtection deny = (p,v) -> false;
            VillagerRuneProtection throwing = (p,v) -> { throw new IllegalStateException("Intentional protection test"); };
            VillagerRuneProtection withdrawing = new VillagerRuneProtection() {
                @Override public boolean canReset(Player p, Villager v) {
                    services.unregister(VillagerRuneProtection.class, this);
                    return true;
                }
            };
            VillagerRuneProtection moving = (p,v) -> {
                position[0].add(1, 0, 0);
                return true;
            };
            VillagerRuneProtection cancelling = (p,v) -> {
                event.setCancelled(true);
                return true;
            };
            try {
                subject.setAI(true);
                check(services.getRegistrations(VillagerRuneProtection.class).isEmpty(),
                        "Unexpected provider in isolated server");
                check(!VillagerRuneAuthorization.allows(event, logger), "No provider allowed reset");
                services.register(VillagerRuneProtection.class, approve, harness, ServicePriority.Normal);
                permission[0] = false;
                check(!VillagerRuneAuthorization.allows(event, logger) && calls[0] == 0,
                        "Permission denial reached provider");
                permission[0] = true;
                mode[0] = GameMode.CREATIVE;
                check(!VillagerRuneAuthorization.allows(event, logger) && calls[0] == 0,
                        "Creative interaction reached provider");
                mode[0] = GameMode.SURVIVAL;
                check(!VillagerRuneAuthorization.allows(new PlayerInteractEntityEvent(player, subject, EquipmentSlot.OFF_HAND), logger)
                        && calls[0] == 0, "Offhand interaction reached provider");
                event.setCancelled(true);
                check(!VillagerRuneAuthorization.allows(event, logger) && calls[0] == 0,
                        "Cancelled event reached provider");
                event.setCancelled(false);
                services.register(VillagerRuneProtection.class, deny, harness, ServicePriority.High);
                check(!VillagerRuneAuthorization.allows(event, logger) && calls[0] == 0,
                        "Ambiguous providers selected a winner");
                services.unregister(VillagerRuneProtection.class, approve);
                check(!VillagerRuneAuthorization.allows(event, logger), "Explicit denial accepted");
                services.unregister(VillagerRuneProtection.class, deny);
                for (var rejected : List.of(throwing, withdrawing, moving, cancelling)) {
                    services.register(VillagerRuneProtection.class, rejected, harness, ServicePriority.Normal);
                    check(!VillagerRuneAuthorization.allows(event, logger), "Invalidated provider approval accepted");
                    services.unregister(VillagerRuneProtection.class, rejected);
                    event.setCancelled(false);
                    position[0] = subject.getLocation().clone();
                }
                services.register(VillagerRuneProtection.class, approve, harness, ServicePriority.Normal);
                check(VillagerRuneAuthorization.allows(event, logger) && calls[0] == 1 && !event.isCancelled(),
                        "Valid authorization failed or preflight mutated event");
                check(subject.getProfession() == Villager.Profession.LIBRARIAN &&
                        subject.getVillagerLevel() == 3 && subject.getVillagerExperience() == 85 &&
                        subject.getRestocksToday() == 2 && subject.getRecipeCount() == 1 &&
                        subject.getRecipe(0).getUses() == 5 &&
                        subject.getRecipe(0).getResult().getType() == Material.DIAMOND_BLOCK,
                        "Authorization preflight changed career or offers");
            } finally {
                for (var provider : List.of(approve, deny, throwing, withdrawing, moving, cancelling))
                    services.unregister(VillagerRuneProtection.class, provider);
                subject.remove();
            }
        }

        private void verifyRuneTransaction(JavaPlugin harness) {
            // All production registry/guide assertions ran before this late,
            // disposable first-boot probe. Never register this item in the
            // installable addon just to make the test pass.
            var id = new NamespacedKey("slimeworks", "ancient_rune_villagers");
            var schema = new NamespacedKey("slimeworks", "item_schema_version");
            check(!RebarRegistry.ITEMS.getKeys().contains(id),
                    "Unfinished Villagers Rune unexpectedly registered before native fixture");
            var template = ItemStackBuilder.rebar(Material.FIREWORK_STAR, id)
                    .editPdc(pdc -> pdc.set(schema, PersistentDataType.INTEGER, 1)).build();
            check(template.getType() == Material.FIREWORK_STAR && template.getAmount() == 1
                            && Integer.valueOf(1).equals(template.getPersistentDataContainer()
                            .get(schema, PersistentDataType.INTEGER)),
                    "CI Rune fixture has wrong material, amount or schema");
            harness.getLogger().info("Villagers Rune fixture identity before registration: "
                    + RebarItem.isRebarItem(template, id));
            RebarItem.register(RebarItem.class, template.clone());
            check(RebarRegistry.ITEMS.getKeys().contains(id) && RebarItem.isRebarItem(template, id),
                    "CI Rune fixture registration did not establish native identity");
            var transaction = new VillagerRuneTransaction(template, harness.getLogger());
            var services = Bukkit.getServicesManager();
            Villager subject = spawnExperiencedVillager();
            var two = template.clone();
            two.setAmount(2);
            ItemStack[] held = {two.clone()};
            int[] slot = {4}, writes = {0}, behavior = {0};
            PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(
                    PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
                    (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> slot[0];
                        case "getMaxStackSize" -> 64;
                        case "getItem" -> {
                            check(Integer.valueOf(4).equals(args[0]), "Unexpected slot read");
                            yield held[0] == null ? null : held[0].clone();
                        }
                        case "setItem" -> {
                            check(Integer.valueOf(4).equals(args[0]), "Unexpected slot write");
                            writes[0]++;
                            int fail = behavior[0];
                            behavior[0] = 0;
                            if (fail == 1) throw new IllegalStateException("Before debit");
                            held[0] = args[1] == null ? null : ((ItemStack) args[1]).clone();
                            if (fail == 2) throw new IllegalStateException("After debit");
                            if (fail == 3) slot[0] = 5;
                            if (fail == 4) {
                                held[0] = ItemStack.of(Material.DIAMOND);
                                throw new IllegalStateException("Unrelated replacement");
                            }
                            yield null;
                        }
                        default -> throw new AssertionError("Unexpected Rune inventory call: " + method.getName());
                    });
            Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                    new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                        case "isOnline" -> true;
                        case "isDead" -> false;
                        case "getGameMode" -> GameMode.SURVIVAL;
                        case "getWorld" -> world;
                        case "getLocation" -> subject.getLocation().clone();
                        case "getInventory" -> inventory;
                        case "hasPermission" -> true;
                        default -> throw new AssertionError("Unexpected Rune player call: " + method.getName());
                    });
            java.util.function.Supplier<PlayerInteractEntityEvent> click =
                    () -> new PlayerInteractEntityEvent(player, subject, EquipmentSlot.HAND);
            VillagerRuneProtection changing = (p,v) -> {
                held[0] = ItemStack.of(Material.DIAMOND);
                return true;
            };
            VillagerRuneProtection approve = (p,v) -> {
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.DENIED,
                        "Recursive Rune transaction accepted");
                return true;
            };
            try {
                subject.setAI(true);
                var noProvider = click.get();
                check(transaction.attempt(noProvider) == VillagerRuneTransaction.Status.DENIED &&
                        noProvider.isCancelled() && two.equals(held[0]) && writes[0] == 0,
                        "Missing provider debited Rune or allowed trade");
                services.register(VillagerRuneProtection.class, changing, harness, ServicePriority.Normal);
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.CHANGED &&
                        held[0].getType() == Material.DIAMOND && writes[0] == 0,
                        "Callback replacement was overwritten");
                services.unregister(VillagerRuneProtection.class, changing);
                services.register(VillagerRuneProtection.class, approve, harness, ServicePriority.Normal);
                held[0] = ItemStack.of(Material.FIREWORK_STAR);
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.IGNORED && writes[0] == 0,
                        "Ordinary firework star entered Rune transaction");
                var future = template.clone();
                future.editMeta(meta -> meta.getPersistentDataContainer().set(
                        new NamespacedKey("slimeworks", "item_schema_version"), PersistentDataType.INTEGER, 2));
                held[0] = future;
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.IGNORED && writes[0] == 0,
                        "Future-schema Rune entered transaction");
                held[0] = two.clone();
                for (int failure : new int[]{1, 2, 3}) {
                    behavior[0] = failure;
                    var wanted = failure == 3 ? VillagerRuneTransaction.Status.CHANGED :
                            VillagerRuneTransaction.Status.DEBIT_FAILED;
                    check(transaction.attempt(click.get()) == wanted && two.equals(held[0]),
                            "Failed debit not conserved: " + failure);
                    slot[0] = 4;
                    check(subject.getProfession() == Villager.Profession.LIBRARIAN &&
                            subject.getVillagerExperience() == 85 && subject.getRecipeCount() == 1 &&
                            subject.getRecipe(0).getUses() == 5, "Failed debit mutated career");
                }
                behavior[0] = 4;
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.RECONCILIATION_REQUIRED &&
                        held[0].getType() == Material.DIAMOND &&
                        subject.getProfession() == Villager.Profession.LIBRARIAN,
                        "Unrelated slot edit overwritten or career reset without confirmed debit");
                // Disposable fixture reconciliation: deliberately restore only
                // the test's own synthetic inventory before the positive case.
                held[0] = two.clone();
                var accepted = click.get();
                check(transaction.attempt(accepted) == VillagerRuneTransaction.Status.RESET &&
                        accepted.isCancelled() && template.equals(held[0]) &&
                        subject.getProfession() == Villager.Profession.NONE &&
                        subject.getVillagerExperience() == 0 && subject.getVillagerLevel() == 1 &&
                        subject.getRecipeCount() == 0, "Successful transaction did not debit exactly one Rune");
                int after = writes[0];
                check(transaction.attempt(accepted) == VillagerRuneTransaction.Status.IGNORED &&
                        transaction.attempt(click.get()) == VillagerRuneTransaction.Status.DENIED &&
                        writes[0] == after && template.equals(held[0]), "Replay consumed another Rune");

                // Same disposable entity, explicitly restaged within this
                // server tick; exercise the last-item null-slot debit/refund.
                stageCareer(subject);
                check(VillagerCareerReset.inspect(subject) == VillagerCareerReset.Status.ELIGIBLE,
                        "Restaged final-item test subject is not eligible");
                for (int failure : new int[]{1, 2, 3}) {
                    behavior[0] = failure;
                    var wanted = failure == 3 ? VillagerRuneTransaction.Status.CHANGED :
                            VillagerRuneTransaction.Status.DEBIT_FAILED;
                    check(transaction.attempt(click.get()) == wanted && template.equals(held[0]),
                            "Final-item debit failure not conserved: " + failure);
                    slot[0] = 4;
                    check(subject.getProfession() == Villager.Profession.LIBRARIAN &&
                            subject.getVillagerExperience() == 85 && subject.getRecipeCount() == 1 &&
                            subject.getRecipe(0).getUses() == 5, "Final-item failure mutated career");
                }
                var last = click.get();
                check(transaction.attempt(last) == VillagerRuneTransaction.Status.RESET &&
                        last.isCancelled() && held[0] == null &&
                        subject.getProfession() == Villager.Profession.NONE &&
                        subject.getVillagerExperience() == 0 && subject.getRecipeCount() == 0,
                        "Final Rune did not clear slot and reset career");
                after = writes[0];
                check(transaction.attempt(last) == VillagerRuneTransaction.Status.IGNORED &&
                        transaction.attempt(click.get()) == VillagerRuneTransaction.Status.IGNORED &&
                        held[0] == null && writes[0] == after, "Empty-slot replay changed inventory");
            } finally {
                services.unregister(VillagerRuneProtection.class, changing);
                services.unregister(VillagerRuneProtection.class, approve);
                subject.remove();
            }
        }

        private void expectRefusal(Villager subject, VillagerCareerReset.Status expected) {
            var profession = subject.getProfession();
            int level = subject.getVillagerLevel(), xp = subject.getVillagerExperience();
            int restocks = subject.getRestocksToday(), count = subject.getRecipeCount();
            var first = subject.getRecipe(0).getResult().clone();
            int uses = subject.getRecipe(0).getUses();
            check(VillagerCareerReset.inspect(subject) == expected
                    && VillagerCareerReset.reset(subject) == expected,
                    "Wrong admission or reset refusal: " + expected);
            check(subject.getProfession() == profession && subject.getVillagerLevel() == level
                    && subject.getVillagerExperience() == xp && subject.getRestocksToday() == restocks
                    && subject.getRecipeCount() == count && subject.getRecipe(0).getUses() == uses
                    && subject.getRecipe(0).getResult().equals(first),
                    "Refused reset altered career or offers: " + expected);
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
            // A genuinely acquired site must not be reset or lose its memory.
            expectRefusal(villager, VillagerCareerReset.Status.JOB_SITE);
            check(site.equals(villager.getMemory(MemoryKey.JOB_SITE)),
                    "Refused reset altered a real claimed job site");
            return true;
        }

        String diagnostics() {
            return "profession=" + villager.getProfession()
                    + " site=" + villager.getMemory(MemoryKey.JOB_SITE)
                    + " potential=" + villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE)
                    + " location=" + villager.getLocation() + " time=" + world.getTime()
                    + " age=" + villager.getAge() + " ai=" + villager.hasAI()
                    + " jobBlock=" + job.getType() + " jobLocation=" + job.getLocation();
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
