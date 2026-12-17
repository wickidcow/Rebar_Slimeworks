package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.VillagerCareerReset;
import com.wickidcow.slimeworks.VillagerRuneAuthorization;
import com.wickidcow.slimeworks.VillagerRuneProtection;
import com.wickidcow.slimeworks.VillagerRuneTransaction;
import io.github.pylonmc.rebar.item.RebarItem;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.AncientAltarRecipes;
import com.wickidcow.slimeworks.AncientAltarSupport;
import com.wickidcow.slimeworks.SlimeworksGuide;
import io.github.pylonmc.rebar.guide.button.PageButton;
import io.github.pylonmc.rebar.content.guide.RebarGuide;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.RegisteredListener;
import java.util.logging.Logger;
import io.github.pylonmc.rebar.guide.pages.base.GuidePage;
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import java.util.Arrays;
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

    private static final NamespacedKey RUNE = new NamespacedKey("slimeworks", "ancient_rune_villagers");
    private static final NamespacedKey RITUAL = new NamespacedKey("slimeworks", "ritual_ancient_rune_villagers");

    private static GuidePage installedLanding() {
        var roots = RebarGuide.getRootPage().getButtons().stream()
                .filter(PageButton.class::isInstance).map(PageButton.class::cast)
                .filter(b -> b.getPage().getKey().getNamespace().equals("slimeworks")).toList();
        check(roots.size() == 1, "Expected one installed Slimeworks guide root");
        return roots.getFirst().getPage();
    }


    static void verifyStormDisabledStartup(JavaPlugin addon) {
        check(!addon.getConfig().getBoolean("storm-staff.enabled", false), "Expected default-off Storm Staff");
        check(!RebarRegistry.ITEMS.getKeys().contains(com.wickidcow.slimeworks.StormStaffCharge.ID),
                "Disabled Storm Staff registered");
        check(HandlerList.getRegisteredListeners(addon).stream()
                .noneMatch(l -> l.getListener() instanceof com.wickidcow.slimeworks.StormStaffListener),
                "Disabled Storm Staff listener registered");
        var core = Fixture.page(installedLanding(), 0);
        var gadgets = Fixture.page(core, 12);
        var altarGuide = Fixture.page(Fixture.page(core, 2), 12);
        var altarCatalog = ((PageButton) altarGuide.getGui(null).getItem(6, 5)).getPage();
        var key = new NamespacedKey("slimeworks", "ritual_staff_elemental_storm");
        for (var parent : List.of(gadgets, altarCatalog))
            check(((SimpleStaticGuidePage) parent).getButtons().stream()
                    .filter(PageButton.class::isInstance).map(PageButton.class::cast)
                    .noneMatch(button -> button.getPage().getKey().equals(key)), "Disabled Staff guide entry");
        addon.getLogger().info("SLIMEWORKS_NATIVE_STORM_DISABLED_PASS");
    }

    static ItemStack verifyStormOptInStartup(JavaPlugin addon, Logger logger) throws Exception {
        var items = new SlimeworksItems(addon);
        var id = com.wickidcow.slimeworks.StormStaffCharge.ID;
        check(items.stormStaffEnabled() && RebarRegistry.ITEMS.getKeys().contains(id) &&
                RebarItem.isRebarItem(items.stormStaffTemplate(), id), "Opt-in Storm Staff registry missing");
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.staff.storm.use");
        check(permission != null && permission.getDefault() == org.bukkit.permissions.PermissionDefault.FALSE,
                "Storm permission must be explicit");
        check(Bukkit.getServicesManager().getRegistrations(com.wickidcow.slimeworks.StormStaffProtection.class).isEmpty(),
                "Automatic Storm protection provider installed");
        var listeners = HandlerList.getRegisteredListeners(addon).stream()
                .map(RegisteredListener::getListener).distinct().toList();
        var altar = listeners.stream().filter(AncientAltarSupport.class::isInstance)
                .map(AncientAltarSupport.class::cast).toList();
        var handlers = Arrays.stream(org.bukkit.event.player.PlayerInteractEvent.getHandlerList().getRegisteredListeners())
                .filter(l -> l.getPlugin() == addon &&
                        l.getListener() instanceof com.wickidcow.slimeworks.StormStaffListener).toList();
        check(altar.size() == 1 && handlers.size() == 1 &&
                handlers.getFirst().getPriority() == org.bukkit.event.EventPriority.HIGHEST,
                "Wrong installed Staff handler count or priority");
        World world = Bukkit.getWorlds().getFirst();
        world.getChunkAt(0, 0);
        var fixture = new Fixture(world);
        ItemStack crafted;
        try {
            crafted = fixture.verifyStormRecipe(items, altar.getFirst(), installedLanding(), handlers.getFirst());
        } finally {
            fixture.cleanup();
        }
        logger.info("SLIMEWORKS_NATIVE_STORM_OPT_IN_PASS (installed registry, guide, altar, guarded handler)");
        return crafted;
    }

    static void verifyDisabledStartup(JavaPlugin addon) {
        check(addon != null && addon.isEnabled(), "Slimeworks not enabled");
        check(!addon.getConfig().getBoolean("villagers-rune.enabled", false), "Expected default-off boot");
        check(!RebarRegistry.ITEMS.getKeys().contains(RUNE), "Disabled Rune registered at startup");
        check(HandlerList.getRegisteredListeners(addon).stream()
                .noneMatch(l -> l.getListener() instanceof VillagerRuneTransaction),
                "Disabled Rune listener registered at startup");
        var core = Fixture.page(installedLanding(), 0);
        var magic = Fixture.page(core, 9);
        var altarGuide = Fixture.page(Fixture.page(core, 2), 12);
        var altarCatalog = ((PageButton) altarGuide.getGui(null).getItem(6, 5)).getPage();
        for (var parent : List.of(magic, altarCatalog)) {
            check(((SimpleStaticGuidePage) parent).getButtons().stream()
                    .filter(PageButton.class::isInstance).map(PageButton.class::cast)
                    .noneMatch(b -> b.getPage().getKey().equals(RITUAL)),
                    "Disabled Rune guide entry installed");
        }
        addon.getLogger().info("SLIMEWORKS_NATIVE_VILLAGERS_DISABLED_PASS");
    }

    /** Third boot of the actual ordinary JAR, with opt-in config set before enable.
     * No test registration, alternate guide, or injected research predicate. */
    static void verifyOptInStartup(JavaPlugin addon, Logger logger) throws Exception {
        check(addon.isEnabled() && addon.getConfig().getBoolean("villagers-rune.enabled", false),
                "Expected enabled opt-in server");
        var items = new SlimeworksItems(addon);
        check(items.villagersRuneEnabled() && RebarRegistry.ITEMS.getKeys().contains(RUNE) &&
                RebarItem.isRebarItem(items.villagersRune(), RUNE), "Opt-in startup registry missing Rune");
        var permission = Bukkit.getPluginManager().getPermission(VillagerRuneAuthorization.PERMISSION);
        check(permission != null && permission.getDefault() == org.bukkit.permissions.PermissionDefault.FALSE,
                "Villagers Rune permission must be explicitly granted");
        check(Bukkit.getServicesManager().getRegistrations(VillagerRuneProtection.class).isEmpty(),
                "Unexpected automatic protection allow provider");
        var listeners = HandlerList.getRegisteredListeners(addon).stream()
                .map(RegisteredListener::getListener).distinct().toList();
        var altars = listeners.stream().filter(AncientAltarSupport.class::isInstance)
                .map(AncientAltarSupport.class::cast).toList();
        var transactions = listeners.stream().filter(VillagerRuneTransaction.class::isInstance)
                .map(VillagerRuneTransaction.class::cast).toList();
        check(altars.size() == 1 && transactions.size() == 1, "Expected one installed altar and Rune listener");
        var transaction = transactions.getFirst();
        var handlers = Arrays.stream(PlayerInteractEntityEvent.getHandlerList().getRegisteredListeners())
                .filter(l -> l.getPlugin() == addon && l.getListener() == transaction).toList();
        check(handlers.size() == 1 && handlers.getFirst().getPriority() == org.bukkit.event.EventPriority.HIGHEST,
                "Expected one actual HIGHEST Rune entity handler");

        // The first two boots already ran the complete ordinary suite. Reuse
        // its exact eight-rotation ritual fixture with the installed listener
        // and installed guide, rather than a separately constructed catalog.
        World world = Bukkit.getWorlds().getFirst();
        world.getChunkAt(0, 0);
        var fixture = new Fixture(world);
        try {
            ItemStack crafted = fixture.verifyRuneRecipe(items, altars.getFirst(), installedLanding());
            check(crafted.getAmount() == 3 && crafted.isSimilar(items.villagersRune()),
                    "Actual startup altar did not yield three native Runes");
            fixture.verifyInstalledDenial(handlers.getFirst(), crafted);
        } finally {
            fixture.cleanup();
        }
        logger.info("SLIMEWORKS_NATIVE_VILLAGERS_OPT_IN_PASS (actual registry, installed guide/altar, provider-absent listener denial)");
    }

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
            // Default production registry/guide assertions ran before this late,
            // disposable first-boot opt-in fixture. Use the real production template.
            var addon = (JavaPlugin) Bukkit.getPluginManager().getPlugin("Slimeworks");
            check(addon != null && !addon.getConfig().getBoolean("villagers-rune.enabled", false),
                    "Ordinary smoke must start with Villagers Rune disabled");
            var id = new NamespacedKey("slimeworks", "ancient_rune_villagers");
            var schema = new NamespacedKey("slimeworks", "item_schema_version");
            var disabled = new SlimeworksItems(addon);
            check(!disabled.villagersRuneEnabled() && !RebarRegistry.ITEMS.getKeys().contains(id) &&
                    AncientAltarRecipes.catalog(disabled).stream().noneMatch(r -> r.id().equals("ritual_ancient_rune_villagers")),
                    "Disabled Rune leaked into registry or catalog");
            var enabled = new SlimeworksItems(addon, true);
            var template = enabled.villagersRune();
            enabled.registerVillagersRune();
            check(template.getType() == Material.FIREWORK_STAR && template.getAmount() == 1 &&
                    Integer.valueOf(1).equals(template.getPersistentDataContainer().get(schema, PersistentDataType.INTEGER)) &&
                    Key.key(id.toString()).equals(template.getData(DataComponentTypes.ITEM_MODEL)) &&
                    RebarRegistry.ITEMS.getKeys().contains(id) && RebarItem.isRebarItem(template, id),
                    "Opted-in production Rune identity/model mismatch");
            ItemStack crafted = verifyRuneRecipe(enabled, new AncientAltarSupport(enabled, addon.getLogger()),
                    new SlimeworksGuide(addon, enabled).landingPage());
            boolean[] researchAllowed = {true};
            var transaction = new VillagerRuneTransaction(template, harness.getLogger(), p -> researchAllowed[0]);
            var services = Bukkit.getServicesManager();
            Villager subject = spawnExperiencedVillager();
            var two = crafted.clone();
            two.setAmount(2);
            ItemStack[] held = {two.clone()};
            int[] slot = {4}, writes = {0}, behavior = {0};
            Runnable[] afterDebit = {() -> {}};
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
                            if (fail == 5) afterDebit[0].run();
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
                        case "sendActionBar" -> null;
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
                researchAllowed[0] = false;
                var locked = click.get();
                transaction.onInteract(locked);
                check(locked.isCancelled() && writes[0] == 0 && two.equals(held[0]) &&
                        subject.getProfession() == Villager.Profession.LIBRARIAN, "Research-denied Rune reset or traded");
                researchAllowed[0] = true;
                afterDebit[0] = () -> services.unregister(VillagerRuneProtection.class, approve);
                behavior[0] = 5;
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.CHANGED &&
                        two.equals(held[0]) && subject.getProfession() == Villager.Profession.LIBRARIAN,
                        "Provider withdrawal during debit was not refunded");
                services.register(VillagerRuneProtection.class, approve, harness, ServicePriority.Normal);
                afterDebit[0] = () -> researchAllowed[0] = false;
                behavior[0] = 5;
                check(transaction.attempt(click.get()) == VillagerRuneTransaction.Status.CHANGED &&
                        two.equals(held[0]) && subject.getProfession() == Villager.Profession.LIBRARIAN,
                        "Research withdrawal during debit was not refunded");
                researchAllowed[0] = true;
                afterDebit[0] = () -> {};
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
                transaction.onInteract(accepted);
                check(accepted.isCancelled() && template.equals(held[0]) &&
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
                transaction.onInteract(last);
                check(last.isCancelled() && held[0] == null &&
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


        private ItemStack verifyStormRecipe(SlimeworksItems items, AncientAltarSupport machine, GuidePage landing,
                                       RegisteredListener handler) throws Exception {
            var key = new NamespacedKey("slimeworks", "ritual_staff_elemental_storm");
            var recipe = AncientAltarRecipes.catalog(items).stream().filter(r -> r.id().equals(key.getKey())).findFirst().orElseThrow();
            var lightning = items.lightningRune();
            var e3 = items.lump(true, 3);
            ItemStack[] expected = {items.windStaff(), e3, lightning, lightning, items.magicSugar(),
                    lightning, lightning, e3, items.waterStaff()};
            var template = items.stormStaffTemplate();
            var charges = new com.wickidcow.slimeworks.StormStaffCharge(template, Bukkit.getLogger());
            check(Arrays.equals(expected, recipe.grid()) && template.equals(recipe.result()) &&
                    charges.remaining(template) == 8, "Wrong Storm ritual or starting charge");
            var core = page(landing, 0);
            var gadgets = page(core, 12);
            var altarGuide = page(page(core, 2), 12);
            var altarCatalog = ((PageButton) altarGuide.getGui(null).getItem(6, 5)).getPage();
            var guide = findPage(gadgets, key);
            check(guide == findPage(altarCatalog, key) &&
                    guide.getGui(null).getItem(7, 5) instanceof PageButton link &&
                    link.getPage() == altarGuide, "Storm guide not shared with installed altar");
            int h = y + 6;
            place(7, h, 7, Material.ENCHANTING_TABLE);
            Block altar = world.getBlockAt(7, h, 7);
            check(machine.markPlacedBlock(altar, items.ancientAltar()), "Storm altar mark failed");
            int[][] offsets = {{-1,-1},{0,-2},{1,-1},{-2,0},{2,0},{-1,1},{0,2},{1,1}};
            int[] cells = {0,1,2,3,5,6,7,8}, ring = {0,1,2,5,8,7,6,3};
            var pedestals = new ArrayList<Inventory>();
            for (int[] offset : offsets) {
                int x = 7 + offset[0], z = 7 + offset[1];
                place(x, h, z, Material.DISPENSER);
                Block block = world.getBlockAt(x, h, z);
                check(machine.markPlacedBlock(block, items.ancientPedestal()), "Storm pedestal mark failed");
                pedestals.add(((Dispenser) block.getState()).getInventory());
            }
            Inventory storage = Bukkit.createInventory(null, 36);
            int[] writes = {0};
            PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> 4;
                        case "getMaxStackSize" -> 64;
                        case "getStorageContents" -> storage.getContents();
                        case "setStorageContents" -> { storage.setContents((ItemStack[]) args[0]); yield null; }
                        case "getItemInMainHand" -> storage.getItem(4);
                        case "getItem" -> storage.getItem((int) args[0]);
                        case "setItem" -> { writes[0]++; throw new AssertionError("Denied Staff debit"); }
                        default -> throw new AssertionError("Unexpected Storm inventory method: " + method.getName());
                    });
            try {
                for (int shift = 0; shift < 8; shift++) {
                    var rotated = recipe.grid();
                    for (int i = 0; i < ring.length; i++)
                        rotated[ring[(i + shift) % ring.length]] = expected[ring[i]].clone();
                    storage.clear();
                    storage.setItem(4, expected[4].clone());
                    for (int i = 0; i < cells.length; i++) pedestals.get(i).setItem(0, rotated[cells[i]]);
                    check(machine.ritual(altar, inventory, expected[4]) == AncientAltarSupport.Status.CRAFTED &&
                            charges.remaining(storage.getItem(0)) == 8 && storage.getItem(4) == null &&
                            pedestals.stream().allMatch(Inventory::isEmpty), "Storm rotation failed: " + shift);
                    check(machine.ritual(altar, inventory, expected[4]) == AncientAltarSupport.Status.CHANGED, "Storm replay");
                }
                var crafted = storage.getItem(0).clone();
                storage.clear();
                storage.setItem(4, expected[4].clone());
                for (int i = 0; i < cells.length; i++) pedestals.get(i).setItem(0, expected[cells[i]].clone());
                var fake = ItemStack.of(Material.FIREWORK_STAR);
                fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:ancient_rune_lightning"));
                pedestals.get(2).setItem(0, fake);
                check(machine.ritual(altar, inventory, expected[4]) == AncientAltarSupport.Status.INPUT_MISSING &&
                        fake.equals(pedestals.get(2).getItem(0)) && expected[4].equals(storage.getItem(4)), "Fake Lightning Rune accepted");
                pedestals.get(2).setItem(0, expected[2].clone());
                for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
                var stacked = expected[4].clone(); stacked.setAmount(2);
                storage.setItem(4, stacked);
                check(machine.ritual(altar, inventory, stacked) == AncientAltarSupport.Status.OUTPUT_BLOCKED &&
                        stacked.equals(storage.getItem(4)), "Full storage consumed catalyst");
                for (int i = 0; i < cells.length; i++)
                    check(expected[cells[i]].equals(pedestals.get(i).getItem(0)), "Blocked Staff ritual consumed ring");
                storage.clear(); storage.setItem(4, crafted);
                var eye = new Location(world, 7.5, h + 5, 7.5);
                Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                        new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                            case "getInventory" -> inventory;
                            case "getGameMode" -> GameMode.SURVIVAL;
                            case "isOnline" -> true;
                            case "isDead", "isInsideVehicle" -> false;
                            case "getEyeLocation" -> eye.clone();
                            case "hasPermission" -> true;
                            default -> throw new AssertionError("Unexpected Storm player method: " + method.getName());
                        });
                var action = org.bukkit.event.block.Action.RIGHT_CLICK_AIR;
                var denied = new org.bukkit.event.player.PlayerInteractEvent(player, action, crafted, null,
                        org.bukkit.block.BlockFace.SELF, EquipmentSlot.HAND);
                denied.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
                handler.callEvent(denied);
                check(denied.useItemInHand() == org.bukkit.event.Event.Result.DENY &&
                        crafted.equals(storage.getItem(4)) && writes[0] == 0, "Missing provider did not fail closed");
                var offhand = new org.bukkit.event.player.PlayerInteractEvent(player, action, crafted, null,
                        org.bukkit.block.BlockFace.SELF, EquipmentSlot.OFF_HAND);
                offhand.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
                handler.callEvent(offhand);
                check(offhand.useItemInHand() == org.bukkit.event.Event.Result.ALLOW && writes[0] == 0, "Offhand changed");
                var cancelled = new org.bukkit.event.player.PlayerInteractEvent(player, action, crafted, null,
                        org.bukkit.block.BlockFace.SELF, EquipmentSlot.HAND);
                cancelled.setCancelled(true);
                handler.callEvent(cancelled);
                check(cancelled.useItemInHand() == org.bukkit.event.Event.Result.DENY && writes[0] == 0, "Cancellation overridden");
                return crafted.clone();
            } finally {
                pedestals.forEach(Inventory::clear);
                storage.clear();
                for (int[] offset : offsets) world.getBlockAt(7 + offset[0], h, 7 + offset[1]).setType(Material.AIR, false);
                altar.setType(Material.AIR, false);
            }
        }

        private ItemStack verifyRuneRecipe(SlimeworksItems items, AncientAltarSupport machine, GuidePage landing) {
            var recipes = AncientAltarRecipes.catalog(items);
            var matches = recipes.stream().filter(r -> r.id().equals("ritual_ancient_rune_villagers")).toList();
            check(matches.size() == 1, "Expected exactly one opted-in Rune ritual");
            var recipe = matches.getFirst();
            ItemStack[] expected = {ItemStack.of(Material.CRYING_OBSIDIAN), items.strangeNetherGoo(), items.lump(false, 3),
                    items.magicalGlass(), items.fireRune(), items.magicalGlass(),
                    items.lump(false, 3), items.strangeNetherGoo(), ItemStack.of(Material.CRYING_OBSIDIAN)};
            ItemStack output = items.villagersRune();
            output.setAmount(3);
            check(Arrays.equals(expected, recipe.grid()) && output.equals(recipe.result()), "Wrong exact Rune ritual");
            // Default boot uses a detached opt-in guide; actual opt-in boot
            // passes the root already installed by production onEnable.
            var core = page(landing, 0);
            var magic = page(core, 9);
            var altarGuide = page(page(core, 2), 12);
            var altarCatalog = ((PageButton) altarGuide.getGui(null).getItem(6, 5)).getPage();
            var guideKey = new NamespacedKey("slimeworks", "ritual_ancient_rune_villagers");
            var magicPage = findPage(magic, guideKey);
            check(magicPage == findPage(altarCatalog, guideKey) &&
                    magicPage.getGui(null).getItem(7, 5) instanceof PageButton link &&
                    link.getPage() == altarGuide, "Opted-in Rune guide must share its station page");

            // Eight real marked dispensers and altar, in the already loaded test chunk.
            int h = y + 6;
            place(7, h, 7, Material.ENCHANTING_TABLE);
            Block altar = world.getBlockAt(7, h, 7);
            check(machine.markPlacedBlock(altar, items.ancientAltar()), "Rune altar mark failed");
            int[][] offsets = {{-1,-1},{0,-2},{1,-1},{-2,0},{2,0},{-1,1},{0,2},{1,1}};
            int[] cells = {0,1,2,3,5,6,7,8}, ring = {0,1,2,5,8,7,6,3};
            var pedestals = new ArrayList<Inventory>();
            for (int[] offset : offsets) {
                int x = 7 + offset[0], z = 7 + offset[1];
                place(x, h, z, Material.DISPENSER);
                Block block = world.getBlockAt(x, h, z);
                check(machine.markPlacedBlock(block, items.ancientPedestal()), "Rune pedestal mark failed");
                pedestals.add(((Dispenser) block.getState()).getInventory());
            }
            Inventory storage = Bukkit.createInventory(null, 36);
            PlayerInventory player = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch (method.getName()) {
                        case "getHeldItemSlot" -> 4;
                        case "getMaxStackSize" -> 64;
                        case "getStorageContents" -> storage.getContents();
                        case "setStorageContents" -> { storage.setContents((ItemStack[]) args[0]); yield null; }
                        default -> throw new AssertionError("Unexpected altar inventory method: " + method.getName());
                    });
            try {
                for (int shift = 0; shift < 8; shift++) {
                    var rotated = recipe.grid();
                    for (int i = 0; i < ring.length; i++)
                        rotated[ring[(i + shift) % ring.length]] = expected[ring[i]].clone();
                    storage.clear();
                    storage.setItem(4, expected[4].clone());
                    for (int i = 0; i < cells.length; i++) pedestals.get(i).setItem(0, rotated[cells[i]]);
                    check(machine.ritual(altar, player, expected[4]) == AncientAltarSupport.Status.CRAFTED &&
                            output.equals(storage.getItem(0)) && storage.getItem(4) == null,
                            "Rune ritual rotation failed: " + shift);
                    check(pedestals.stream().allMatch(Inventory::isEmpty), "Rune ritual left inputs");
                    check(machine.ritual(altar, player, expected[4]) == AncientAltarSupport.Status.CHANGED,
                            "Rune ritual replay succeeded");
                }
                ItemStack crafted = storage.getItem(0).clone();
                storage.clear();
                storage.setItem(4, expected[4].clone());
                for (int i = 0; i < cells.length; i++) pedestals.get(i).setItem(0, expected[cells[i]].clone());
                var fake = ItemStack.of(Material.PURPLE_DYE);
                fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:strange_nether_goo"));
                pedestals.get(1).setItem(0, fake);
                check(machine.ritual(altar, player, expected[4]) == AncientAltarSupport.Status.INPUT_MISSING &&
                        fake.equals(pedestals.get(1).getItem(0)) && expected[4].equals(storage.getItem(4)),
                        "Counterfeit Goo was accepted");
                pedestals.get(1).setItem(0, expected[1].clone());
                for (int i = 0; i < 36; i++) storage.setItem(i, ItemStack.of(Material.DIRT, 64));
                ItemStack stacked = expected[4].clone();
                stacked.setAmount(2);
                storage.setItem(4, stacked);
                check(machine.ritual(altar, player, stacked) == AncientAltarSupport.Status.OUTPUT_BLOCKED &&
                        stacked.equals(storage.getItem(4)), "Full storage consumed Rune catalyst");
                for (int i = 0; i < cells.length; i++)
                    check(expected[cells[i]].equals(pedestals.get(i).getItem(0)), "Blocked ritual consumed ring ingredient");
                return crafted;
            } finally {
                pedestals.forEach(Inventory::clear);
                storage.clear();
                // Remove only this fixture's tiles; the enclosing cleanup restores
                // its original chunk ticket and the separate AI fixture.
                for (int[] offset : offsets) world.getBlockAt(7 + offset[0], h, 7 + offset[1]).setType(Material.AIR, false);
                altar.setType(Material.AIR, false);
            }
        }

        private void verifyInstalledDenial(RegisteredListener handler, ItemStack crafted) throws Exception {
            Villager subject = spawnExperiencedVillager();
            try {
                subject.setAI(true);
                check(VillagerCareerReset.inspect(subject) == VillagerCareerReset.Status.ELIGIBLE,
                        "Startup denial fixture not eligible");
                ItemStack[] held = {crafted.clone()};
                int[] writes = {0}, messages = {0};
                PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(
                        PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
                        (self, method, args) -> switch (method.getName()) {
                            case "getHeldItemSlot" -> 4;
                            case "getMaxStackSize" -> 64;
                            case "getItem" -> {
                                check(Integer.valueOf(4).equals(args[0]), "Unexpected startup slot read");
                                yield held[0].clone();
                            }
                            case "setItem" -> { writes[0]++; throw new AssertionError("Denied startup debit"); }
                            default -> throw new AssertionError("Unexpected startup inventory call: " + method.getName());
                        });
                Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                        new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                            case "getInventory" -> inventory;
                            case "getLocation" -> subject.getLocation().clone();
                            case "getGameMode" -> GameMode.SURVIVAL;
                            case "hasPermission" -> true;
                            case "isOnline" -> true;
                            case "isDead" -> false;
                            case "getWorld" -> world;
                            case "sendActionBar" -> { messages[0]++; yield null; }
                            default -> throw new AssertionError("Unexpected startup player call: " + method.getName());
                        });
                // Invoke only the real registered handler: the Player is a
                // synthetic proxy, so unrelated Rebar/other handlers are not
                // part of this test. No provider is registered or bypassed.
                var denied = new PlayerInteractEntityEvent(player, subject, EquipmentSlot.HAND);
                handler.callEvent(denied);
                check(denied.isCancelled() && crafted.equals(held[0]) && messages[0] == 1,
                        "Installed handler failed closed without protection");
                var stale = crafted.clone();
                stale.editMeta(meta -> meta.getPersistentDataContainer().set(
                        new NamespacedKey("slimeworks", "item_schema_version"), PersistentDataType.INTEGER, 2));
                held[0] = stale.clone();
                var unknown = new PlayerInteractEntityEvent(player, subject, EquipmentSlot.HAND);
                handler.callEvent(unknown);
                check(unknown.isCancelled() && stale.equals(held[0]), "Future-schema Rune not refused");
                held[0] = crafted.clone();
                var offhand = new PlayerInteractEntityEvent(player, subject, EquipmentSlot.OFF_HAND);
                handler.callEvent(offhand);
                check(!offhand.isCancelled() && crafted.equals(held[0]), "Offhand changed by Rune listener");
                var cancelled = new PlayerInteractEntityEvent(player, subject, EquipmentSlot.HAND);
                cancelled.setCancelled(true);
                handler.callEvent(cancelled);
                check(cancelled.isCancelled() && crafted.equals(held[0]), "Prior cancellation overridden");
                held[0] = ItemStack.of(Material.FIREWORK_STAR);
                var ordinary = new PlayerInteractEntityEvent(player, subject, EquipmentSlot.HAND);
                handler.callEvent(ordinary);
                check(!ordinary.isCancelled() && held[0].equals(ItemStack.of(Material.FIREWORK_STAR)),
                        "Ordinary star interaction intercepted");
                check(writes[0] == 0 && messages[0] == 2 &&
                        subject.getProfession() == Villager.Profession.LIBRARIAN &&
                        subject.getVillagerLevel() == 3 && subject.getVillagerExperience() == 85 &&
                        subject.getRestocksToday() == 2 && subject.getRecipeCount() == 1 &&
                        subject.getRecipe(0).getUses() == 5,
                        "Refused/ordinary startup interaction changed career or inventory");
            } finally {
                subject.remove();
            }
        }

        private static GuidePage page(GuidePage parent, int index) {
            return ((PageButton) ((SimpleStaticGuidePage) parent).getButtons().get(index)).getPage();
        }

        private static GuidePage findPage(GuidePage parent, NamespacedKey key) {
            var pages = ((SimpleStaticGuidePage) parent).getButtons().stream()
                    .filter(PageButton.class::isInstance).map(PageButton.class::cast).map(PageButton::getPage)
                    .filter(p -> p.getKey().equals(key)).toList();
            check(pages.size() == 1, "Expected one guide page for " + key);
            return pages.getFirst();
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
