package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;

import static com.wickidcow.slimeworks.nativetest.ProductionInternals.*;

/** Two independent ledgers, witnesses and physical pairs in separate test chunks. */
enum FuelReceiptNativeChecks {
    FIRST("", 0), SECOND("_second", 128);

    private final String suffix;
    final int blockX;

    FuelReceiptNativeChecks(String suffix, int offset) {
        this.suffix = suffix;
        blockX = PoweredEmptyInstallationNativeChecks.X + offset;
    }

    NamespacedKey key(String name) {
        return new NamespacedKey("slimeworksnativechecks", name + suffix);
    }

    private static final Class<?> STORE = type("SlimeworksEnergyStore");
    private static final Class<?> STATE = type("SlimeworksEnergyTickJournal$State");
    private static final Class<?> PREPARED = type("SlimeworksEnergyFuel$Prepared");
    private static final Class<?> HOLD = type("SlimeworksEnergyStore$FuelReservation");

    @FunctionalInterface
    interface Completion {
        void run() throws Exception;
    }

    record Review(Object index, Trial trial, String rosterSha256) {
        void checkBalance(Object row, long isolated) {
            var plan = invoke(trial.debit(), "plan", new Class<?>[0]);
            if (!rosterSha256.equals(invoke(row, "rosterSha256", new Class<?>[0])) ||
                    !invoke(plan, "operation", new Class<?>[0]).equals(invoke(row, "operation", new Class<?>[0])) ||
                    !trial.generator().equals(invoke(row, "generator", new Class<?>[0])) ||
                    (long) invoke(row, "storedBefore", new Class<?>[0]) != (trial.transfer() == null ? 10L : 0L) ||
                    (long) invoke(row, "isolatedUnits", new Class<?>[0]) != isolated ||
                    (long) invoke(row, "postedBalance", new Class<?>[0]) != isolated ||
                    (long) invoke(row, "completedTransfers", new Class<?>[0]) != 0L)
                throw new AssertionError("Wrong pinned generator balance");
            Object projected = invoke(row, "projectedBalances", new Class<?>[0]);
            Object pending = invoke(row, "reservation", new Class<?>[0]);
            if (trial.transfer() == null) {
                if (pending != null || !Map.of(trial.generator(), 10L).equals(projected))
                    throw new AssertionError("Debit-only generator gained a transfer");
                return;
            }
            var consumer = trial.transfer().consumer();
            Object flow = construct(type("SlimeworksEnergyNetwork$Flow"),
                    new Class<?>[]{UUID.class, UUID.class, long.class}, trial.generator(), consumer, 5L);
            Object admission = construct(type("SlimeworksEnergyNetwork$Admission"),
                    new Class<?>[]{UUID.class, long.class}, consumer, 5L);
            if (pending == null || (long) invoke(pending, "tick", new Class<?>[0]) != 11L ||
                    (long) invoke(pending, "consumedUnits", new Class<?>[0]) != 5L ||
                    !Map.of(trial.generator(), 10L, consumer, 0L).equals(projected) ||
                    !projected.equals(invoke(pending, "before", new Class<?>[0])) ||
                    !Map.of(trial.generator(), 5L, consumer, 0L).equals(invoke(pending, "after", new Class<?>[0])) ||
                    !List.of(flow).equals(invoke(pending, "movements", new Class<?>[0])) ||
                    !List.of(admission).equals(invoke(pending, "consumers", new Class<?>[0])))
                throw new AssertionError("Recovered transfer differs from the expected five-unit reservation");
        }
    }

    record Transfer(UUID consumer, Block load, Object reader, Function<Object, Optional<?>> prepare) {}

    record Trial(UUID epoch, UUID generator, Object ledger, Object submission, Object debit, Object expected,
                 Transfer transfer, Consumer<Object> owner, Consumer<Object> confirm, Runnable close) {}

    private static Object enroll(JavaPlugin plugin, Trial partial) {
        var guard = invokeStatic(type("SlimeworksEnergyFurnaceRunner"), "enroll",
                new Class<?>[]{JavaPlugin.class, partial.expected().getClass()}, plugin, partial.expected());
        if (guard == null) throw new AssertionError("Unprotected furnace enrollment");
        return guard;
    }

    static void schedule(JavaPlugin plugin, boolean restart, Completion done) {
        if (!restart) {
            var data = plugin.getDataFolder().toPath().toAbsolutePath();
            var owner = Thread.currentThread();
            var layouts = List.of(FIRST.layout(), SECOND.layout());
            storage(plugin, () -> {
                Files.createDirectories(data);
                var sites = invokeStatic(SITES, "declare", new Class<?>[]{Path.class, Thread.class, List.class},
                        data, owner, layouts);
                onOwner(plugin, () -> both(plugin, true, true, (chunks, first, second) -> {
                    FIRST.stageReceipts(plugin, chunks, false, first, null);
                    SECOND.stageReceipts(plugin, chunks, false, second, null);
                }, () -> storage(plugin, () -> {
                    invokeStatic(JOURNAL, "sealSites", new Class<?>[]{SITES, List.class},
                            sites, orders(data, owner, layouts, "RESERVED"));
                    onOwner(plugin, done);
                })));
            });
            return;
        }
        var protections = protectBeforeLoad(plugin);
        journalBeforeLoad(plugin, Boolean.getBoolean("slimeworks.native.furnaceCut") ? "SEALED" : "RESERVED",
                () -> resumeStartup(plugin, protections, done));
    }

    private static void resumeStartup(JavaPlugin plugin, Protections protections, Completion done) {
        var guard = protections.buffer();
        var furnaceGuard = protections.furnace();
        var declared = SECOND.bufferSites();
        if (Boolean.getBoolean("slimeworks.native.furnaceCut")) {
            both(plugin, false, false, (chunks, first, second) ->
                    readStartup(plugin, chunks, first, second, guard, null, furnaceGuard, glass()), done);
            return;
        }
        plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_PRELOAD_PASS");
        both(plugin, false, true, (chunks, first, second) -> {
            if (invokeStatic(type("PoweredMachineLifecycleGuard"), "beforeLoad",
                    new Class<?>[]{List.class}, declared) != null || FIRST.protectPair(plugin, false) != null)
                throw new AssertionError("Late startup guard accepted after chunk load");
            var world = Bukkit.getWorlds().getFirst();
            var furnace = world.getBlockAt(SECOND.blockX - 6, world.getMaxHeight() - 25,
                    PoweredEmptyInstallationNativeChecks.Z_RESTART);
            var furnaceHoppers = FurnaceHopperNativeChecks.resumePair(plugin, furnace);
            var source = SECOND.bufferSource();
            var hoppers = FurnaceHopperNativeChecks.resume(plugin, source, source.getRelative(-2, 0, 0));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                try {
                    furnaceHoppers.verifyAndRemove();
                    hoppers.verifyBeforeEnrollment();
                    plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_BEFORE_STORAGE_PASS");
                    readStartup(plugin, chunks, first, second, guard, hoppers, furnaceGuard, null);
                } catch (Throwable error) {
                    chunks.close();
                    plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", error);
                }
            }, 20L);
        }, done);
    }

    private record Protections(Listener buffer, Object furnace) {}

    private static Protections protectBeforeLoad(JavaPlugin plugin) {
        // These test addresses are known before reading the witness, pin or world tiles.
        SECOND.requireAbsent();
        var furnaceGuard = SECOND.protectPair(plugin, false);
        if (furnaceGuard == null || SECOND.protectPair(plugin, false) != null || SECOND.protectPair(plugin, true) != null)
            throw new AssertionError("Expected a single ordered furnace guard");
        var declared = SECOND.bufferSites();
        var guard = (Listener) invokeStatic(type("PoweredMachineLifecycleGuard"), "beforeLoad",
                new Class<?>[]{List.class}, declared);
        if (guard == null) throw new AssertionError("Missing stationary startup guard");
        Bukkit.getPluginManager().registerEvents(guard, plugin);
        SECOND.requireAbsent();
        return new Protections(guard, furnaceGuard);
    }

    private Object protectPair(JavaPlugin plugin, boolean reverse) {
        var position = type("SlimeworksEnergyTopology$Position");
        var layout = layout();
        var generator = invoke(layout, "generator", new Class<?>[0]);
        var furnace = invoke(layout, "furnace", new Class<?>[0]);
        return invokeStatic(type("SlimeworksEnergyFurnaceRunner"), "beforeLoad",
                new Class<?>[]{JavaPlugin.class, position, position}, plugin,
                reverse ? furnace : generator, reverse ? generator : furnace);
    }

    private Object layout() {
        var world = Bukkit.getWorlds().getFirst();
        var position = type("SlimeworksEnergyTopology$Position");
        var signature = new Class<?>[]{UUID.class, int.class, int.class, int.class};
        int y = world.getMaxHeight() - 25, z = PoweredEmptyInstallationNativeChecks.Z_RESTART;
        var generator = construct(position, signature, world.getUID(), blockX - 5, y, z);
        var furnace = construct(position, signature, world.getUID(), blockX - 6, y, z);
        return construct(type("SlimeworksEnergyFurnaceQueue$Layout"), new Class<?>[]{position, position},
                generator, furnace);
    }

    // One disposable order per site. The fixture declares addresses and the
    // intended cut independently. Require both owner records before chunk tickets.
    private static final Class<?> SITES = type("SlimeworksEnergyFurnaceSites");
    private static final Class<?> JOURNAL = type("SlimeworksEnergyFurnaceJournal");
    private static final Class<?> PHASE = type("SlimeworksEnergyFurnaceJournal$Phase");
    private volatile Object journal;

    private static Object phase(String name) {
        return Arrays.stream(PHASE.getEnumConstants()).filter(p -> p.toString().equals(name)).findFirst().orElseThrow();
    }

    private static void storage(JavaPlugin plugin, Completion action) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                action.run();
            } catch (Throwable failure) {
                plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
            }
        });
    }

    private Path journalRoot(Path data) {
        return this == FIRST ? data.resolve("first-order") : data;
    }

    private static List<Object> orders(Path data, Thread owner, List<?> layouts, String expected) throws IOException {
        var orders = new java.util.ArrayList<>();
        for (var site : values()) {
            var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                    data.resolve("fuel-owners" + site.suffix), owner);
            var layout = layouts.get(site.ordinal());
            var root = site.journalRoot(data);
            var witness = reservation(root);
            orders.add(construct(type("SlimeworksEnergyFurnaceJournal$Expected"),
                    new Class<?>[]{pins.getClass(), Path.class, layout.getClass(), UUID.class, String.class,
                            glass().getClass(), PHASE},
                    pins, root, layout, witness.epoch(), witness.digest(), glass(), phase(expected)));
        }
        return orders;
    }

    private static void journalBeforeLoad(JavaPlugin plugin, String expected, Completion ready) {
        var data = plugin.getDataFolder().toPath().toAbsolutePath();
        var owner = Thread.currentThread();
        var layouts = List.of(FIRST.layout(), SECOND.layout());
        storage(plugin, () -> {
            var sites = invokeStatic(SITES, "read", new Class<?>[]{Path.class, Thread.class}, data, owner);
            if (!layouts.equals(invoke(sites, "layouts", new Class<?>[0])))
                throw new AssertionError("Changed furnace site list");
            var journals = (List<?>) invokeStatic(JOURNAL, "openAll", new Class<?>[]{SITES, List.class},
                    sites, orders(data, owner, layouts, expected));
            if (journals.size() != 2) throw new AssertionError("Missing furnace owner");
            onOwner(plugin, () -> {
                SECOND.requireAbsent();
                for (var site : values()) site.journal = journals.get(site.ordinal());
                plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS " + expected + " pairs=2");
                ready.run();
            });
        });
    }

    private void advance(Trial trial, String next) {
        journal = invoke(journal, "advance",
                new Class<?>[]{trial.expected().getClass(), PHASE}, trial.expected(), phase(next));
    }

    // The west-facing cable ends on the chunk edge. Only the capacitor crosses it.
    private int bufferX() {
        return (blockX & ~15) + 1;
    }

    private List<Object> bufferSites() {
        var world = Bukkit.getWorlds().getFirst();
        var sites = new java.util.ArrayList<Object>();
        for (int offset = 0; offset <= 2; offset++) {
            sites.add(construct(type("SlimeworksEnergyTopology$Position"),
                    new Class<?>[]{UUID.class, int.class, int.class, int.class},
                    world.getUID(), bufferX() - offset, world.getMaxHeight() - 35,
                    PoweredEmptyInstallationNativeChecks.Z_RESTART));
        }
        return List.copyOf(sites);
    }

    private static void readStartup(JavaPlugin plugin, FurnaceChunkNativeChecks chunks, Completion first,
                                    Completion second, Listener guard, FurnaceHopperNativeChecks hoppers,
                                    Object furnaceGuard, Object expectedRecipe) {
        var data = plugin.getDataFolder().toPath();
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                data.resolve("buffer-owners"), Thread.currentThread());
        var furnacePins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                data.resolve("fuel-owners" + SECOND.suffix), Thread.currentThread());
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                var hold = hoppers == null ? null : bufferHold(data, pins);
                var recipe = type("ElectricFurnace$Recipe");
                var witness = reservation(data);
                var furnaceHold = invoke(furnacePins, "furnaceHold",
                        new Class<?>[]{Path.class, UUID.class, String.class, Path.class, recipe},
                        data.resolve("fuel-receipts" + SECOND.suffix),
                        witness.epoch(), witness.digest(), data, expectedRecipe);
                onOwner(plugin, () -> {
                    FIRST.stageReceipts(plugin, chunks, true, first, null);
                    SECOND.stageReceipts(plugin, chunks, true, second, new Startup(guard, hoppers, hold, furnaceGuard, furnaceHold));
                });
            } catch (Throwable error) {
                Bukkit.getScheduler().runTask(plugin, chunks::close);
                plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", error);
            }
        });
    }

    private record Reservation(UUID epoch, String digest) {}

    private static Reservation reservation(Path data) throws IOException {
        try (var in = Files.newInputStream(data.resolve("furnace-reservation"), LinkOption.NOFOLLOW_LINKS)) {
            String witness = new String(in.readNBytes(101), StandardCharsets.US_ASCII);
            if (witness.length() != 100) throw new AssertionError("Bad furnace witness length");
            return new Reservation(UUID.fromString(witness.substring(0, 36)), witness.substring(36));
        }
    }

    private static Object bufferHold(Path data, Object pins) throws IOException {
        String digest;
        try (var in = Files.newInputStream(data.resolve("buffer-witness"), LinkOption.NOFOLLOW_LINKS)) {
            digest = new String(in.readNBytes(65), StandardCharsets.US_ASCII);
        }
        return invoke(pins, "stationaryHold", new Class<?>[]{Path.class, String.class},
                data.resolve("buffer-receipts"), digest);
    }

    private static Object glass() {
        return Arrays.stream(type("ElectricFurnace$Recipe").getEnumConstants())
                .filter(value -> value.toString().equals("GLASS")).findFirst().orElseThrow();
    }

    private record Startup(Listener guard, FurnaceHopperNativeChecks hoppers, Object hold,
                           Object furnaceGuard, Object furnaceHold) {}

    private void requireAbsent() {
        var world = Bukkit.getWorlds().getFirst();
        int z = PoweredEmptyInstallationNativeChecks.Z_RESTART >> 4;
        if (world.isChunkLoaded(bufferX() >> 4, z) || world.isChunkLoaded((bufferX() - 2) >> 4, z))
            throw new AssertionError("Stationary chunk loaded before protection");
    }

    static void recoverBatch(JavaPlugin plugin, boolean replay, Completion done) {
        boolean completed = replay || Boolean.getBoolean("slimeworks.native.afterExchange");
        var protections = protectBeforeLoad(plugin);
        journalBeforeLoad(plugin, replay ? "EXHAUSTED" : completed ? "DELIVERED" : "PAID",
                () -> resumeBatch(plugin, replay, completed, protections, done));
    }

    private static void resumeBatch(JavaPlugin plugin, boolean replay, boolean completed,
                                    Protections protections, Completion done) {
        both(plugin, false, false, (chunks, first, second) -> {
            if (completed) {
                SECOND.reviewOutput(plugin, replay, protections.furnace(), () -> {
                    FIRST.recoverPair(plugin, replay, first, null, () -> {});
                    SECOND.recoverPair(plugin, replay, second, protections.furnace(), () -> {});
                });
            } else {
                var beforeMove = FIRST.interruptedPayment(plugin, chunks, null);
                var afterMove = SECOND.interruptedPayment(plugin, chunks, protections.furnace());
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        beforeMove.task().run();
                        afterMove.task().run();
                        onOwner(plugin, () -> recoverAcrossUnload(plugin, chunks, first, second,
                                beforeMove.guard(), afterMove.guard()));
                    } catch (Throwable failure) {
                        plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
                        Bukkit.getScheduler().runTask(plugin, chunks::close);
                    }
                });
            }
        }, done);
    }

    // Only the stopped-server harness knows which cut it selected. Do not
    // choose the expected output count from the observed tile or claim files.
    private void reviewOutput(JavaPlugin plugin, boolean replay, Object guard, Completion ready) {
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 4, true);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 1, true);
        var receipts = List.of(partial.expected(), empty.expected());
        var data = plugin.getDataFolder().toPath().toAbsolutePath();
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                data.resolve("fuel-owners" + suffix), Thread.currentThread());
        PoweredMachineLifecycleNativeChecks.verifyPair(guard, partial.transfer().load());
        var control = PoweredEmptyInstallationNativeChecks.debitFixture(FIRST, world, 4, true);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                var witness = reservation(data);
                var phase = type("SlimeworksEnergyPins$FurnaceRestart");
                var expected = Arrays.stream(phase.getEnumConstants())
                        .filter(v -> v.toString().equals(replay ? "EXHAUSTED" : "DELIVERED")).findFirst().orElseThrow();
                var hold = invoke(pins, "paidFurnaceHold",
                        new Class<?>[]{Path.class, UUID.class, String.class, Path.class,
                                type("ElectricFurnace$Recipe"), List.class, phase},
                        data.resolve("fuel-receipts" + suffix), witness.epoch(), witness.digest(), data, glass(),
                        receipts, expected);
                if (replay) {
                    invoke(FIRST.journal, "verify", new Class<?>[]{control.expected().getClass()}, control.expected());
                    invoke(journal, "verify", new Class<?>[]{partial.expected().getClass()}, partial.expected());
                } else {
                    FIRST.advance(control, "CONTINUING");
                    advance(partial, "CONTINUING");
                }
                onOwner(plugin, () -> {
                    resumePair(plugin, guard, hold, partial, replay ? Admission.EXHAUSTED : Admission.DELIVERED);
                    ready.run();
                });
            } catch (Throwable failure) {
                plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
            }
        });
    }

    private static Object savedOrder(Trial partial, String reservation, long revision) {
        var transfer = partial.transfer();
        return invoke(transfer.reader(), "savedOrder",
                new Class<?>[]{partial.expected().getClass(), UUID.class, String.class, LongSupplier.class, Supplier.class},
                partial.expected(), transfer.consumer(), reservation, (LongSupplier) () -> revision,
                (Supplier<Object>) partial::debit);
    }

    private static void simulateUnload(JavaPlugin plugin, Block load) {
        var unload = new ChunkUnloadEvent(load.getChunk(), true);
        int listeners = 0;
        for (var handler : unload.getHandlers().getRegisteredListeners()) {
            if (handler.getPlugin() == plugin && handler.getListener().getClass() == type("SlimeworksEnergyLifecycle")) {
                invoke(handler.getListener(), "onChunkUnload", new Class<?>[]{ChunkUnloadEvent.class}, unload);
                listeners++;
            }
        }
        if (listeners != 1) throw new AssertionError("Expected one shared owner watch, found " + listeners);
    }

    private record Restart(Object guard, Completion task) {}

    // The smoke script simulates interruption before pin creation and after roster replacement while Paper is stopped.
    // Capture only the independent world evidence here. The worker never reads tiles.
    private Restart interruptedPayment(JavaPlugin plugin, FurnaceChunkNativeChecks chunks, Object preload) {
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 4, true);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 1, true);
        var guard = preload == null ? enroll(plugin, partial) : preload;
        PoweredMachineLifecycleNativeChecks.verifyPair(guard, partial.transfer().load());
        var receipts = List.of(partial.expected(), empty.expected());
        var data = plugin.getDataFolder().toPath().toAbsolutePath();
        var authority = data.resolve("fuel-owners" + suffix);
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                authority, Thread.currentThread());
        var load = partial.transfer().load();
        Supplier<Object> capture = () -> {
            if (!world.isChunkLoaded(load.getX() >> 4, load.getZ() >> 4))
                throw new AssertionError("Missing saved reservation chunk");
            var original = load.getChunk().getPersistentDataContainer()
                    .get(key("reserved_roster_v5"), PersistentDataType.STRING);
            if (original == null) throw new AssertionError("Missing independent reservation pin");
            var fresh = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 4, true);
            if (!fresh.expected().equals(partial.expected()))
                throw new AssertionError("Generator changed across recovery attempts");
            if (savedOrder(fresh, original, 13L) != null)
                throw new AssertionError("Stale generator revision accepted");
            var order = savedOrder(fresh, original, 12L);
            if (order == null) throw new AssertionError("Saved furnace order missing");
            plugin.getLogger().info("SLIMEWORKS_NATIVE_SAVED_ORDER_PASS " + name());
            return order;
        };
        return new Restart(guard, () -> {
            if (preload == null) {
                advance(partial, "RUNNING");
            } else {
                var witness = reservation(data);
                var hold = invoke(pins, "furnaceRepairHold",
                        new Class<?>[]{Path.class, UUID.class, String.class, Path.class,
                                type("ElectricFurnace$Recipe"), List.class},
                        data.resolve("fuel-receipts" + suffix), witness.epoch(), witness.digest(), data, glass(), receipts);
                advance(partial, "RUNNING");
                onOwner(plugin, () -> resumePair(plugin, guard, hold, partial, Admission.REPAIR));
            }
            Object paid = null;
            for (boolean revoke : new boolean[]{true, false}) {
                var restored = new CompletableFuture<Object>();
                try {
                    invoke(pins, "current", new Class<?>[0]);
                    throw new AssertionError("Ordinary recovery accepted interrupted payment");
                } catch (AssertionError failure) {
                    if (!(failure.getCause() instanceof IOException)) throw failure;
                }
                // Lose the second site's reply after the storage claim. The
                // normal queued retry must confirm the clean payment from scratch.
                if (!revoke && this == SECOND) verifyRepairUnload(plugin, chunks, partial, capture, pins,
                        data.resolve("fuel-receipts" + suffix), receipts, data, authority, true);
                onOwner(plugin, () -> {
                    boolean accepted = (boolean) invokeStatic(type("SlimeworksEnergyFurnaceRunner"), "recover",
                            new Class<?>[]{JavaPlugin.class, pins.getClass(), Path.class, List.class,
                                    partial.expected().getClass(), Path.class, Supplier.class, Consumer.class},
                            plugin, pins, data.resolve("fuel-receipts" + suffix), receipts, partial.expected(), data,
                            capture, (Consumer<Object>) restored::complete);
                    if (!accepted) throw new AssertionError("Guarded payment recovery rejected");
                    PoweredMachineLifecycleNativeChecks.verifyPair(guard, load);
                    if (revoke) simulateUnload(plugin, load);
                });
                paid = restored.get(40, TimeUnit.SECONDS);
                if (revoke) {
                    if (paid != null) throw new AssertionError("Revoked repair published a pin");
                    plugin.getLogger().info("SLIMEWORKS_NATIVE_REPAIR_REVOKED_PASS " + name());
                    if (this == SECOND) verifyRepairUnload(plugin, chunks, partial, capture, pins,
                            data.resolve("fuel-receipts" + suffix), receipts, data, authority, false);
                }
            }
            if (paid == null) throw new AssertionError("Interrupted payment still fenced");
            if (!Files.readString(data.resolve("fixture-paid-pin" + suffix)).equals(invoke(paid, "sha256", new Class<?>[0]))
                    || !paid.equals(invoke(pins, "current", new Class<?>[0])))
                throw new AssertionError("Recovered furnace debit differs from original payment");
            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_PIN_PASS " + name());
        });
    }

    // Pause only the disposable test worker at the final, locked publication
    // claim. No tick thread waits on storage. The runner normally uses a single CAS.
    private static void verifyRepairUnload(JavaPlugin plugin, FurnaceChunkNativeChecks chunks, Trial partial,
            Supplier<Object> capture, Object pins, Path checkpoints, List<?> receipts, Path data, Path authority,
            boolean claimFirst) throws Exception {
        var active = Files.readAllBytes(authority.resolve("active.pin"));
        var next = Files.readAllBytes(authority.resolve("next.pin"));
        var roster = Files.readAllBytes(authority.resolve("owners.swr"));
        var index = new AtomicReference<Object>();
        var monitor = new AtomicReference<Listener>();
        var order = new AtomicReference<Object>();
        var observed = new AtomicReference<Object>();
        var gate = new AtomicReference<AtomicBoolean>();
        var absent = new CompletableFuture<Void>();
        try {
            onOwner(plugin, () -> {
                var owner = construct(type("SlimeworksEnergyIndex"), new Class<?>[0]);
                index.set(owner);
                var listener = (Listener) construct(type("SlimeworksEnergyLifecycle"),
                        new Class<?>[]{owner.getClass()}, owner);
                monitor.set(listener);
                Bukkit.getPluginManager().registerEvents(listener, plugin);
                var watch = ((Optional<?>) invoke(owner, "observe", new Class<?>[]{STATE}, partial.ledger())).orElseThrow();
                observed.set(watch);
                order.set(capture.get());
                gate.set((AtomicBoolean) invoke(watch, "armRepair", new Class<?>[0]));
            });
            BooleanSupplier claim = () -> {
                if (!gate.get().get()) throw new AssertionError("Premature repair veto");
                boolean claimed = claimFirst && gate.get().compareAndSet(true, false);
                if (claimFirst && !claimed) throw new AssertionError("Lost publication claim");
                Bukkit.getScheduler().runTask(plugin, () -> chunks.unload(() -> absent.complete(null)));
                try {
                    absent.get(20, TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new AssertionError("Missing real unload during payment review", failure);
                }
                return claimed || gate.get().compareAndSet(true, false);
            };
            try {
                invoke(pins, "finishSavedFurnace",
                        new Class<?>[]{order.get().getClass(), Path.class, List.class, Path.class, BooleanSupplier.class},
                        order.get(), checkpoints, receipts, data, claim);
                if (!claimFirst) throw new AssertionError("Unloaded furnace published its payment");
            } catch (AssertionError failure) {
                if (claimFirst || !(failure.getCause() instanceof IOException io)
                        || !"Furnace publication revoked".equals(io.getMessage())) throw failure;
            }
            onOwner(plugin, () -> {
                chunks.requireAbsent();
                if (!(boolean) invoke(observed.get(), "revoked", new Class<?>[0]))
                    throw new AssertionError("Unloaded furnace retained owner permission");
            });
            var pending = authority.resolve("next.pin");
            if (!Arrays.equals(claimFirst ? next : active, Files.readAllBytes(authority.resolve("active.pin")))
                    || !Arrays.equals(roster, Files.readAllBytes(authority.resolve("owners.swr")))
                    || !(claimFirst ? Files.notExists(pending) : Arrays.equals(next, Files.readAllBytes(pending))))
                throw new AssertionError("Payment files disagree with claim order");
        } finally {
            onOwner(plugin, () -> {
                if (monitor.get() != null) HandlerList.unregisterAll(monitor.get());
                if (index.get() != null) invoke(index.get(), "close", new Class<?>[0]);
            });
        }
        var reloaded = new CompletableFuture<Void>();
        onOwner(plugin, () -> chunks.reload(() -> reloaded.complete(null)));
        reloaded.get(30, TimeUnit.SECONDS);
        plugin.getLogger().info(claimFirst ? "SLIMEWORKS_NATIVE_REPAIR_CLAIMED_UNLOAD_PASS"
                : "SLIMEWORKS_NATIVE_REPAIR_UNLOAD_PASS");
    }

    @FunctionalInterface
    private interface Start {
        void run(FurnaceChunkNativeChecks chunks, Completion first, Completion second);
    }

    private static void both(JavaPlugin plugin, boolean seed, boolean withBuffer, Start start, Completion done) {
        PoweredEmptyInstallationNativeChecks.whenDebitChunkReady(plugin, () -> {
            var chunks = new FurnaceChunkNativeChecks(plugin, withBuffer);
            var completed = EnumSet.noneOf(FuelReceiptNativeChecks.class);
            Function<FuelReceiptNativeChecks, Completion> finish = site -> () -> {
                if (!Bukkit.isPrimaryThread() || !completed.add(site))
                    throw new AssertionError("Unexpected pair completion " + site);
                if (completed.size() == values().length) {
                    chunks.close();
                    plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_PAIRS_PASS count=" + completed.size());
                    done.run();
                }
            };
            chunks.load(seed, () -> start.run(chunks, finish.apply(FIRST), finish.apply(SECOND)));
        });
    }

    // Both paid orders still contain sand. Keep the second absent until the first
    // delivers its paid glass. Only the test harness may request the saved chunk.
    private static void recoverAcrossUnload(JavaPlugin plugin, FurnaceChunkNativeChecks chunks,
                                            Completion first, Completion second, Object firstGuard, Object guard) {
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(SECOND, world, 4, true);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(SECOND, world, 1, true);
        var input = ((Dispenser) partial.transfer().load().getState()).getSnapshotInventory();
        if (!ItemStack.of(Material.SAND).equals(input.getItem(4)))
            throw new AssertionError("Missing paid input before unload");
        var hoppers = FurnaceHopperNativeChecks.install(plugin, partial.transfer().load());
        var stale = SECOND.admission(plugin, partial, empty, result -> {
            plugin.getLogger().severe("SLIMEWORKS_NATIVE_DISPENSER_FAIL rejected furnace received a callback");
        });
        Runnable reload = () -> chunks.reload(() -> {
            var fresh = PoweredEmptyInstallationNativeChecks.debitFixture(SECOND, world, 4, true);
            var restored = ((Dispenser) fresh.transfer().load().getState()).getSnapshotInventory();
            if (!partial.expected().equals(fresh.expected())
                    || !Arrays.equals(input.getContents(), restored.getContents()))
                throw new AssertionError("Paid furnace or inventory changed during unload");
            // Allow the control hopper to tick even if the chunk left memory immediately.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                try {
                    hoppers.verifyAndRemove();
                    SECOND.recoverPair(plugin, false, second, guard, () ->
                            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_UNLOAD_PASS"));
                } catch (Throwable failure) {
                    plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
                    chunks.close();
                }
            }, 30L);
        });
        chunks.unload(() -> {
            if (savedOrder(partial, "ab".repeat(32), 12L) != null)
                throw new AssertionError("Read an order from an unloaded furnace");
            if (stale.getAsBoolean()) throw new AssertionError("Unloaded furnace admitted to storage queue");
            chunks.requireAbsent();
            FIRST.recoverPair(plugin, false, first, firstGuard, reload);
        });
    }

    // Independent fixed carrier network, entirely inside the second chunk that actually unloads.
    private record BufferTrial(Trial trial, UUID cable, Block source, String witness, Object pins,
                               FurnaceHopperNativeChecks hoppers) {}

    private Block bufferSource() {
        var world = Bukkit.getWorlds().getFirst();
        int z = PoweredEmptyInstallationNativeChecks.Z_RESTART;
        if (!world.isChunkLoaded(bufferX() >> 4, z >> 4) || !world.isChunkLoaded((bufferX() - 2) >> 4, z >> 4))
            throw new AssertionError("Missing buffer chunk");
        return world.getBlockAt(bufferX(), world.getMaxHeight() - 35, z);
    }

    private static NamespacedKey chargeKey(Trial trial) {
        return (NamespacedKey) invokeStatic(type("PoweredMachineLifecycleGuard"), "stationaryKey",
                new Class<?>[]{UUID.class}, trial.epoch());
    }

    private BufferTrial bufferTrial(JavaPlugin plugin, boolean restart, Startup startup) {
        var source = bufferSource();
        var cable = source.getRelative(-1, 0, 0);
        var buffer = source.getRelative(-2, 0, 0);
        if ((buffer.getX() >> 4) == (source.getX() >> 4)) throw new AssertionError("Expected two charge chunks");
        var data = source.getChunk().getPersistentDataContainer();
        var key = key("stationary_buffer");
        String saved = data.get(key, PersistentDataType.STRING);
        if (restart != (saved != null)) throw new AssertionError("Unexpected buffer witness");
        if (!restart) {
            var ids = new java.util.ArrayList<UUID>();
            for (var block : List.of(source, cable, buffer)) {
                if (!block.getType().isAir()) throw new AssertionError("Occupied buffer fixture");
                block.setType(Material.DISPENSER, false);
                ids.add(PoweredEmptyInstallationNativeChecks.newInstallation(block));
            }
            saved = ids.get(0) + "/" + ids.get(1) + "/" + ids.get(2) + "/" + UUID.randomUUID() + "/" + UUID.randomUUID();
        }
        var fields = saved.split("/");
        if (fields.length != (restart ? 6 : 5)) throw new AssertionError("Malformed buffer witness");
        UUID cableId = UUID.fromString(fields[1]);
        String digest = (String) invokeStatic(type("SlimeworksEnergyFuel"), "unitDigest",
                new Class<?>[]{byte[].class}, ItemStack.of(Material.COAL).serializeAsBytes());
        var trial = EnergyTileNativeChecks.prepareDebit(source, UUID.fromString(fields[0]), UUID.fromString(fields[3]),
                UUID.fromString(fields[4]), buffer, UUID.fromString(fields[2]), 4, digest, restart, !restart, () -> {}, cableId);
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                plugin.getDataFolder().toPath().resolve("buffer-owners"), Thread.currentThread());
        Listener guard;
        FurnaceHopperNativeChecks hoppers;
        if (restart) {
            guard = startup.guard();
            hoppers = startup.hoppers();
            verifyStationaryStock(plugin, startup, trial, fields[5], List.of(source, cable, buffer));
        } else {
            var plan = invoke(trial.debit(), "plan", new Class<?>[0]);
            guard = (Listener) invokeStatic(type("PoweredMachineLifecycleGuard"), "stationary",
                    new Class<?>[]{plan.getClass()}, plan);
            if (guard == null) throw new AssertionError("Unprotected stationary network");
            Bukkit.getPluginManager().registerEvents(guard, plugin);
            hoppers = FurnaceHopperNativeChecks.stationary(plugin, source, buffer);
        }
        PoweredMachineLifecycleNativeChecks.verifyCarriers(guard, List.of(source, cable, buffer));
        return new BufferTrial(trial, cableId, source, saved, pins, hoppers);
    }

    // Disposable world only. Keep exactly the same installation IDs and chunk pins
    // while introducing stock conflicts, then verify that each refusal preserved them.
    private static void verifyStationaryStock(JavaPlugin plugin, Startup startup, Trial trial,
                                              String pin, List<Block> carriers) {
        var hold = startup.hold();
        var reader = trial.transfer().reader();
        var signature = new Class<?>[]{hold.getClass(), String.class, trial.expected().getClass(),
                reader.getClass(), LongSupplier.class, Supplier.class};
        record Check(Object proof, String digest, long revision, Object acknowledged) {}
        java.util.function.Predicate<Check> matches = check -> (boolean) invoke(startup.guard(),
                "matchesStationary", signature, check.proof(), check.digest(), trial.expected(), reader,
                (LongSupplier) check::revision, (Supplier<Object>) check::acknowledged);
        var exact = new Check(hold, pin, 12L, trial.debit());
        if (matches.test(new Check(null, pin, 12L, trial.debit()))
                || matches.test(new Check(hold, "stale", 12L, trial.debit()))
                || matches.test(new Check(hold, pin, 11L, trial.debit()))
                || matches.test(new Check(hold, pin, 12L, null)) || !matches.test(exact))
            throw new AssertionError("Startup guard failed saved fuel comparison");
        for (var carrier : carriers) {
            var inventory = ((Dispenser) carrier.getState()).getInventory();
            var unexpected = ItemStack.of(Material.DIAMOND, 64);
            if (inventory.getItem(0) != null) throw new AssertionError("Occupied test slot");
            inventory.setItem(0, unexpected);
            if (matches.test(exact) || !unexpected.equals(inventory.getItem(0)))
                throw new AssertionError("Unexpected stationary stock accepted or changed");
            inventory.setItem(0, null);
        }
        var fuel = ((Dispenser) carriers.getFirst().getState()).getInventory();
        var original = ItemStack.of(Material.COAL, 3);
        if (!original.equals(fuel.getItem(4))) throw new AssertionError("Unexpected starting coal");
        var rollback = ItemStack.of(Material.COAL, 4);
        fuel.setItem(4, rollback);
        if (matches.test(exact) || !rollback.equals(fuel.getItem(4)))
            throw new AssertionError("Rolled-back coal accepted or changed");
        fuel.setItem(4, original);
        if (!matches.test(exact)) throw new AssertionError("Exact stationary stock refused");
        plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_STOCK_PASS carriers=3 coal=3");
    }

    private void checkBuffer(JavaPlugin plugin, BufferTrial fixture, boolean restart) throws Exception {
        var root = plugin.getDataFolder().toPath().resolve("buffer-receipts");
        var pins = fixture.pins();
        var trial = fixture.trial();
        var receipts = List.of(trial.expected());
        var roster = type("SlimeworksEnergyRoster");
        var review = new Class<?>[]{roster, Path.class, List.class};
        var requestType = new Class<?>[]{type("SlimeworksEnergyIndex$PostedRequest")};
        var request = new AtomicReference<Object>();
        var reservationFile = root.resolveSibling("buffer-reservation");
        var plan = invoke(trial.debit(), "plan", new Class<?>[0]);
        var operation = (UUID) invoke(plan, "operation", new Class<?>[0]);
        if (!restart) {
            // The buffer worker can start before either furnace has created the shared plugin folder.
            Files.createDirectories(root.getParent());
            Files.createDirectory(root);
            var initial = invoke(pins, "provision", new Class<?>[]{List.class}, List.of(trial.ledger()));
            stage(plugin, root, trial);
            var sealed = invoke(pins, "sealFuel", review, initial, root, receipts);
            var posted = invoke(pins, "postCredit", new Class<?>[]{roster, Path.class, List.class, UUID.class},
                    sealed, root, receipts, operation);
            var index = invoke(pins, "recoverReviewedFuel", review, posted, root, receipts);
            try {
                onOwner(plugin, () -> request.set(trial.transfer().prepare().apply(index).orElseThrow()));
                var reserved = invoke(pins, "reservePostedTransfer", requestType, request.getAndSet(null));
                // Keep the acknowledged predecessor outside both stores before issuing a charge.
                Files.writeString(reservationFile, (String) invoke(reserved, "sha256", new Class<?>[0]),
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.SYNC);
            } finally {
                onOwner(plugin, () -> invoke(index, "close", new Class<?>[0]));
            }
        }
        String reservation;
        try (var in = Files.newInputStream(reservationFile, LinkOption.NOFOLLOW_LINKS)) {
            reservation = new String(in.readNBytes(65), StandardCharsets.US_ASCII);
        }
        for (int pass = restart ? 1 : 0; pass <= 1; pass++) {
            boolean charged = pass == 1;
            var pin = invoke(pins, "current", new Class<?>[0]);
            var hash = (String) invoke(pin, "sha256", new Class<?>[0]);
            if (!charged && !reservation.equals(hash)) throw new AssertionError("Changed reservation pin");
            if (charged) {
                var confirmed = (String) invoke(pins, "confirmPublishedCharge",
                        new Class<?>[]{String.class, Path.class, List.class, UUID.class},
                        reservation, root, receipts, operation);
                if (!hash.equals(confirmed) || reservation.equals(confirmed))
                    throw new AssertionError("Failed to confirm the published charge");
                if (restart) {
                    if (!fixture.witness().endsWith("/" + confirmed)) throw new AssertionError("Changed charge pin");
                } else {
                    Files.writeString(root.resolveSibling("buffer-witness"), confirmed, StandardOpenOption.CREATE_NEW);
                }
                plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_CONFIRM_PASS restart=" + restart);
            }
            var index = invoke(pins, "recoverReviewedFuel", review, pin, root, receipts);
            try {
                onOwner(plugin, () -> {
                    var source = bufferSource();
                    var saved = invoke(trial.transfer().reader(), "savedCoal",
                            new Class<?>[]{trial.debit().getClass(), LongSupplier.class, Supplier.class},
                            trial.debit(), (LongSupplier) () -> 12L, (Supplier<Object>) trial::debit);
                    long tick = Bukkit.getCurrentTick();
                    var row = ((Optional<?>) invoke(index, "reviewSavedFuel",
                            new Class<?>[]{long.class, type("SlimeworksEnergyFuel$Evidence"),
                                    type("SlimeworksEnergyFuel$SavedOwner")}, tick, trial.expected(), saved)).orElseThrow();
                    var expected = Map.of(trial.generator(), charged ? 6L : 10L, fixture.cable(), 0L,
                            trial.transfer().consumer(), charged ? 6L : 2L);
                    if ((boolean) invoke(row, "capacitorsCharged", new Class<?>[0]) != charged
                            || !expected.equals(invoke(row, "projectedBalances", new Class<?>[0])))
                        throw new AssertionError("Incorrect fixed buffer balances");
                    var next = (Optional<?>) invoke(index, "prepareCapacitorCharge", new Class<?>[]{long.class,
                            trial.expected().getClass(), type("SlimeworksEnergyFuel$SavedOwner")}, tick, trial.expected(), saved);
                    if (next.isPresent() == charged) throw new AssertionError("Missing or repeated charge");
                    next.ifPresent(request::set);
                    if (charged && !restart) {
                        var key = chargeKey(trial);
                        for (var carrier : List.of(source, trial.transfer().load())) {
                            var data = carrier.getChunk().getPersistentDataContainer();
                            if (data.has(key)) throw new AssertionError("Existing charge pin");
                            data.set(key, PersistentDataType.STRING, hash);
                        }
                        source.getChunk().getPersistentDataContainer().set(key("stationary_buffer"),
                                PersistentDataType.STRING, fixture.witness() + "/" + hash);
                    }
                });
                if (!charged) {
                    // Simulate losing the reply. Do not retry the request or use its return value.
                    invoke(pins, "chargeCapacitors", requestType, request.getAndSet(null));
                }
            } finally {
                onOwner(plugin, () -> invoke(index, "close", new Class<?>[0]));
            }
        }
        plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_" + (restart ? "RESTART" : "CHARGE")
                + "_PASS generator=6 capacitor=6 coal=3");
    }

    private void verifyBufferHoppers(JavaPlugin plugin, BufferTrial fixture, boolean restart) throws Exception {
        var pin = invoke(fixture.pins(), "current", new Class<?>[0]);
        var hash = (String) invoke(pin, "sha256", new Class<?>[0]);
        var witness = restart ? fixture.witness() : fixture.witness() + "/" + hash;
        if (restart && !witness.endsWith("/" + hash)) throw new AssertionError("Pin moved during idle review");
        if (!restart) onOwner(plugin, fixture.hoppers()::afterReload);
        // Hold protection during idle ticks as well as the worker handoff.
        onOwner(plugin, () -> {
            var source = bufferSource();
            for (var carrier : List.of(source, fixture.trial().transfer().load())) {
                var data = carrier.getChunk().getPersistentDataContainer();
                if (!hash.equals(data.get(chargeKey(fixture.trial()), PersistentDataType.STRING)))
                    throw new AssertionError("Missing or stale chunk charge pin");
            }
            var saved = source.getChunk().getPersistentDataContainer().get(key("stationary_buffer"), PersistentDataType.STRING);
            if (!witness.equals(saved)) throw new AssertionError("Stationary witness changed during hopper test");
            fixture.hoppers().finish(restart);
            var inventory = ((Dispenser) fixture.source().getState()).getInventory();
            for (int i = 0; i < inventory.getSize(); i++) {
                var item = inventory.getItem(i);
                if (i == 4 ? !ItemStack.of(Material.COAL, 3).equals(item) : item != null && !item.isEmpty())
                    throw new AssertionError("Stationary generator changed during hopper test");
            }
        }, 20L);
        plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_CROSS_CHUNK_PASS restart=" + restart);
        if (!restart) plugin.getLogger().info("SLIMEWORKS_NATIVE_CAPACITOR_UNLOAD_PASS");
    }

    private enum Admission { RESERVED, REPAIR, DELIVERED, EXHAUSTED }

    // Negative cases run with both installation IDs intact. No failed probe
    // may consume the reservation, displace its listener or change stock.
    private void resumePair(JavaPlugin plugin, Object guard, Object hold, Trial trial, Admission admission) {
        var runner = type("SlimeworksEnergyFurnaceRunner");
        var credit = trial.expected();
        if (invokeStatic(runner, "enroll", new Class<?>[]{JavaPlugin.class, credit.getClass()}, plugin, credit) != null)
            throw new AssertionError("Fresh enrollment bypassed startup review");
        var reader = trial.transfer().reader();
        var load = trial.transfer().load();
        Supplier<String> pin = () -> {
            var world = load.getWorld();
            int x = load.getX() >> 4, z = load.getZ() >> 4;
            if (!world.isChunkLoaded(x, z)) return null;
            return world.getChunkAt(x, z, false).getPersistentDataContainer()
                    .get(key("reserved_roster_v5"), PersistentDataType.STRING);
        };
        var signature = new Class<?>[]{JavaPlugin.class, credit.getClass(), hold.getClass(),
                Supplier.class, reader.getClass(), LongSupplier.class, Supplier.class};
        record Check(Supplier<String> pin, long revision, Object saved) {}
        Function<Check, Object> resume = check -> invokeStatic(runner, "resume", signature, plugin, credit,
                hold, check.pin(), reader, (LongSupplier) check::revision, (Supplier<Object>) check::saved);
        var exact = new Check(pin, 12L, trial.debit());
        if (resume.apply(new Check(() -> "stale", 12L, trial.debit())) != null
                || resume.apply(new Check(pin, 11L, trial.debit())) != null
                || resume.apply(new Check(pin, 12L, null)) != null)
            throw new AssertionError("Inconsistent furnace save accepted");
        var furnace = ((Dispenser) load.getState()).getInventory();
        var sand = ItemStack.of(Material.SAND);
        if (admission == Admission.DELIVERED || admission == Admission.EXHAUSTED) {
            int count = admission == Admission.DELIVERED ? 1 : 8;
            var output = ItemStack.of(Material.GLASS, count);
            if (!output.equals(furnace.getItem(4)) || resume.apply(exact) != guard
                    || resume.apply(exact) != null || !output.equals(furnace.getItem(4)))
                throw new AssertionError("Expected one guarded output admission");
            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_OUTPUT_HOLD_PASS glass=" + count + " admissions=1");
            return;
        }
        if (admission == Admission.REPAIR) {
            // Never edit the paid input, even temporarily, during admission.
            if (resume.apply(exact) != guard || resume.apply(exact) != null || !sand.equals(furnace.getItem(4)))
                throw new AssertionError("Expected one guarded repair admission with sealed input");
            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_REPAIR_HOLD_PASS sand=1 admissions=1");
            return;
        }
        boolean ordered = Boolean.getBoolean("slimeworks.native.furnaceCut");
        if (ordered) {
            if (!sand.equals(furnace.getItem(4)) || furnace.getItem(0) != null)
                throw new AssertionError("Missing staged sand or occupied slot");
            furnace.setItem(4, null);
            if (resume.apply(exact) != null || !furnace.isEmpty())
                throw new AssertionError("Missing input accepted or recreated");
            furnace.setItem(4, sand);
        } else if (!furnace.isEmpty()) throw new AssertionError("Unexpected furnace inventory");
        var item = ItemStack.of(Material.DIAMOND, 64);
        furnace.setItem(0, item);
        if (resume.apply(exact) != null || !item.equals(furnace.getItem(0)))
            throw new AssertionError("Occupied furnace accepted or changed");
        furnace.setItem(0, null);
        var fuel = ((Dispenser) load.getRelative(1, 0, 0).getState()).getInventory();
        var original = ItemStack.of(Material.COAL, 3);
        if (!original.equals(fuel.getItem(4))) throw new AssertionError("Unexpected fuel");
        var rollback = ItemStack.of(Material.COAL, 4);
        fuel.setItem(4, rollback);
        if (resume.apply(exact) != null || !rollback.equals(fuel.getItem(4)))
            throw new AssertionError("Rolled-back generator accepted or changed");
        fuel.setItem(4, original);
        if (resume.apply(exact) != guard || resume.apply(exact) != null)
            throw new AssertionError("Expected one admission retaining the startup guard");
        if (ordered && !sand.equals(furnace.getItem(4))) throw new AssertionError("Lost input");
        plugin.getLogger().info(ordered ? "SLIMEWORKS_NATIVE_FURNACE_ORDER_HOLD_PASS coal=3 sand=1 admissions=1"
                : "SLIMEWORKS_NATIVE_FURNACE_HOLD_PASS coal=3 admissions=1");
    }

    private void stageReceipts(JavaPlugin plugin, FurnaceChunkNativeChecks chunks, boolean restart,
                               Completion done, Startup startup) {
        Path root = plugin.getDataFolder().toPath().resolve("fuel-receipts" + suffix);
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                root.resolveSibling("fuel-owners" + suffix), Thread.currentThread());
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 4, restart);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 1, restart);
        if (startup == null) enroll(plugin, partial);
        else resumePair(plugin, startup.furnaceGuard(), startup.furnaceHold(), partial, Admission.RESERVED);
        var buffer = this == SECOND && !Boolean.getBoolean("slimeworks.native.furnaceCut")
                ? bufferTrial(plugin, restart, startup) : null;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Throwable problem = null;
            try {
                if (Bukkit.isPrimaryThread()) throw new AssertionError("Storage work on server thread");
                if (buffer != null) {
                    checkBuffer(plugin, buffer, restart);
                    if (restart) verifyBufferHoppers(plugin, buffer, true);
                }
                if (restart) {
                    var pinned = invoke(pins, "current", new Class<?>[0]);
                    var entries = (List<?>) invoke(pinned, "read", new Class<?>[0]);
                    if (entries.size() != 2 || entries.stream().anyMatch(entry ->
                            invoke(entry, "fuelDigest", new Class<?>[0]) == null))
                        throw new AssertionError("Missing trusted generator receipts after restart");
                    String digest = (String) invoke(pinned, "sha256", new Class<?>[0]);
                    // Validate both independent expectations and capture every hold in one locked read.
                    Object index = invoke(pins, "recoverReviewedFuel",
                            new Class<?>[]{pinned.getClass(), Path.class, List.class},
                            pinned, root, List.of(partial.expected(), empty.expected()));
                    try {
                        if (!Boolean.getBoolean("slimeworks.native.furnaceCut")) {
                            onOwner(plugin, () -> {
                                PoweredEmptyInstallationNativeChecks.reservationWitness(this, world, digest, true);
                                if (partial.transfer().prepare().apply(index).isPresent())
                                    throw new AssertionError("Restart admitted a second transfer");
                            });
                            for (var trial : List.of(partial, empty)) {
                                var review = new Review(index, trial, digest);
                                onOwner(plugin, () -> {
                                    trial.owner().accept(review);
                                    var admitted = (java.util.Optional<?>) invoke(index, "observe",
                                            new Class<?>[]{STATE}, trial.ledger());
                                    if (admitted.isPresent()) throw new AssertionError("Recovered generator released");
                                });
                            }
                        }
                        // The conflict probe above deliberately revokes watches. Enroll a fresh owner.
                        Object fresh = invoke(pins, "recoverReviewedFuel",
                                new Class<?>[]{pinned.getClass(), Path.class, List.class},
                                pinned, root, List.of(partial.expected(), empty.expected()));
                        try {
                            smelt(plugin, pins, root, fresh, partial, empty,
                                    startup == null ? null : startup.furnaceHold());
                        } finally {
                            onOwner(plugin, () -> invoke(fresh, "close", new Class<?>[0]));
                        }
                    } finally {
                        onOwner(plugin, () -> invoke(index, "close", new Class<?>[0]));
                    }
                } else {
                    Files.createDirectories(root);
                    var initial = invoke(pins, "provision", new Class<?>[]{List.class},
                            List.of(partial.ledger(), empty.ledger()));
                    stage(plugin, root, partial);
                    stage(plugin, root, empty);
                    // These expectations were built on the owner before either debit.
                    // They are fixture inputs, never copies of the worker's readback.
                    var receipts = List.of(partial.expected(), empty.expected());
                    Object sealed = invoke(pins, "sealFuel", new Class<?>[]{initial.getClass(), Path.class, List.class},
                            initial, root, receipts);
                    Object plan = invoke(partial.debit(), "plan", new Class<?>[0]);
                    Object posted = invoke(pins, "postCredit", new Class<?>[]{initial.getClass(), Path.class, List.class, UUID.class},
                            sealed, root, receipts, invoke(plan, "operation", new Class<?>[0]));
                    Supplier<Object> recover = () -> invoke(pins, "recoverReviewedFuel",
                            new Class<?>[]{initial.getClass(), Path.class, List.class}, posted, root, receipts);
                    if (this == SECOND) {
                        verifyPostedUnload(plugin, chunks, pins, posted, recover, partial);
                        // The charged network shared this unload. Use the original guard and hoppers.
                        var hoppers = new AtomicReference<FurnaceHopperNativeChecks>();
                        onOwner(plugin, () -> hoppers.set(FurnaceHopperNativeChecks.install(plugin, partial.transfer().load())));
                        verifyBufferHoppers(plugin, buffer, false);
                        onOwner(plugin, () -> hoppers.get().finish(false));
                    }
                    Object index = recover.get();
                    try {
                        var request = new AtomicReference<Object>();
                        onOwner(plugin, () -> request.set(partial.transfer().prepare().apply(index).orElseThrow()));
                        Object reserved = invoke(pins, "reservePostedTransfer",
                                new Class<?>[]{type("SlimeworksEnergyIndex$PostedRequest")}, request.get());
                        String digest = (String) invoke(reserved, "sha256", new Class<?>[0]);
                        var directory = journalRoot(root.getParent());
                        if (this == FIRST) Files.createDirectory(directory);
                        journal = invokeStatic(JOURNAL, "create", new Class<?>[]{pins.getClass(), Path.class,
                                partial.expected().getClass(), String.class, glass().getClass()},
                                pins, directory, partial.expected(), digest, glass());
                        Files.writeString(directory.resolve("furnace-reservation"), partial.epoch().toString() + digest,
                                StandardCharsets.US_ASCII, StandardOpenOption.CREATE_NEW, StandardOpenOption.SYNC);
                        onOwner(plugin, () -> PoweredEmptyInstallationNativeChecks.reservationWitness(this, world, digest, false));
                    } finally {
                        onOwner(plugin, () -> invoke(index, "close", new Class<?>[0]));
                    }
                }
            } catch (Throwable failure) {
                problem = failure;
            }
            Throwable result = problem;
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    if (result != null) throw result;
                    plugin.getLogger().info(restart ? "SLIMEWORKS_NATIVE_ENERGY_RESERVATION_RESTART_PASS"
                            : "SLIMEWORKS_NATIVE_ENERGY_RESERVATION_STAGED");
                    if (restart) plugin.getLogger().info("SLIMEWORKS_NATIVE_ENERGY_ISOLATED_CREDIT_RESTART_PASS");
                    plugin.getLogger().info(restart ? "SLIMEWORKS_NATIVE_ENERGY_DEBIT_RESTART_PASS"
                            : "SLIMEWORKS_NATIVE_ENERGY_DEBIT_STAGED");
                    done.run();
                } catch (Throwable failure) {
                    plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
                }
            });
        });
    }

    // Two views of one immutable posting straddle the same real unload. One has
    // already issued a worker request. The other has yet to authorize spending.
    private static void verifyPostedUnload(JavaPlugin plugin, FurnaceChunkNativeChecks chunks, Object pins,
                                           Object posted, Supplier<Object> recover, Trial trial) throws Exception {
        var issued = recover.get();
        var waiting = recover.get();
        var lifecycle = type("SlimeworksEnergyLifecycle");
        var signature = new Class<?>[]{issued.getClass()};
        var issuedListener = (Listener) construct(lifecycle, signature, issued);
        var waitingListener = (Listener) construct(lifecycle, signature, waiting);
        var request = new AtomicReference<Object>();
        var reloaded = new CompletableFuture<Void>();
        try {
            onOwner(plugin, () -> {
                Bukkit.getPluginManager().registerEvents(issuedListener, plugin);
                Bukkit.getPluginManager().registerEvents(waitingListener, plugin);
                request.set(trial.transfer().prepare().apply(issued).orElseThrow());
                chunks.unload(() -> chunks.reload(() -> reloaded.complete(null)));
            });
            // Only this test worker waits, with no storage locks held.
            reloaded.get(30, TimeUnit.SECONDS);
            try {
                invoke(pins, "reservePostedTransfer", new Class<?>[]{request.get().getClass()}, request.get());
                throw new AssertionError("Pre-unload transfer survived reload");
            } catch (AssertionError failure) {
                if (!(failure.getCause() instanceof IOException)) throw failure;
            }
            onOwner(plugin, () -> {
                // prepare checks the saved debit and unchanged stock before trying to spend.
                if (trial.transfer().prepare().apply(waiting).isPresent())
                    throw new AssertionError("Pre-unload review authorized a new transfer");
            });
            if (!posted.equals(invoke(pins, "current", new Class<?>[0])))
                throw new AssertionError("Stale transfer changed the active pin");
            plugin.getLogger().info("SLIMEWORKS_NATIVE_POSTED_UNLOAD_PASS");
        } finally {
            onOwner(plugin, () -> {
                HandlerList.unregisterAll(issuedListener);
                HandlerList.unregisterAll(waitingListener);
                invoke(issued, "close", new Class<?>[0]);
                invoke(waiting, "close", new Class<?>[0]);
            });
        }
    }

    private void recoverPair(JavaPlugin plugin, boolean replay, Completion done,
                             Object existingGuard, Runnable afterFirstGlass) {
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 4, true);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(this, world, 1, true);
        var guard = existingGuard == null ? enroll(plugin, partial) : existingGuard;
        PoweredMachineLifecycleNativeChecks.verifyPair(guard, partial.transfer().load());
        var inventory = ((Dispenser) partial.transfer().load().getState()).getInventory();
        boolean afterExchange = Boolean.getBoolean("slimeworks.native.afterExchange");
        var original = inventory.getItem(4);
        if (!replay && !ItemStack.of(Material.SAND).equals(original)
                && !(afterExchange && ItemStack.of(Material.GLASS).equals(original)))
            throw new AssertionError("Unexpected crash inventory " + original);
        Completion finish = () -> {
            PoweredEmptyInstallationNativeChecks.completedBatch(this, world, replay);
            plugin.getLogger().info(replay ? "SLIMEWORKS_NATIVE_FURNACE_REPLAY_PASS"
                    : "SLIMEWORKS_NATIVE_FURNACE_CYCLES_PASS coal=4 produced=40 spent=40 left=0 glass=8");
            if (!replay) {
                storage(plugin, () -> {
                    advance(partial, "EXHAUSTED");
                    onOwner(plugin, done);
                });
            } else done.run();
        };
        if (replay) {
            // The first pulse dispatches one read. Revoke both the dispatched
            // pair and the waiting pair before the next pulse can publish either.
            runBatch(plugin, partial, empty, 0, () -> {
                PoweredEmptyInstallationNativeChecks.completedBatch(this, world, false);
                plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_HANDOFF_PASS");
                runBatch(plugin, partial, empty, 8, finish);
            });
            Bukkit.getScheduler().runTaskLater(plugin, () -> simulateUnload(plugin, partial.transfer().load()), 2L);
        } else {
            // A foreign slot must block even a genuine paid order. No extraction or refund.
            var foreign = ItemStack.of(Material.DIAMOND, 64);
            inventory.setItem(8, foreign);
            runBatch(plugin, partial, empty, 0, () -> {
                if (!foreign.equals(inventory.getItem(8)) || !original.equals(inventory.getItem(4)))
                    throw new AssertionError("Blocked recovery edited inventory");
                inventory.setItem(8, null);
                PoweredMachineLifecycleNativeChecks.verifyPair(guard, partial.transfer().load());
                runBatch(plugin, partial, empty, 1, () -> {
                    var pin = Files.readString(plugin.getDataFolder().toPath().resolve("fixture-paid-pin" + suffix));
                    PoweredEmptyInstallationNativeChecks.checkSmelt(this, world, pin);
                    if (afterExchange) {
                        var idle = FurnaceHopperNativeChecks.install(plugin, partial.transfer().load());
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            try {
                                idle.verifyAndRemove();
                                PoweredEmptyInstallationNativeChecks.checkSmelt(this, world, pin);
                                plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_AFTER_PASS restored="
                                        + original.getType() + " glass=1 remaining=5");
                                verifyIdleRollback(plugin, partial, empty, done);
                            } catch (Throwable error) {
                                plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", error);
                            }
                        }, 30L);
                        return;
                    }
                    afterFirstGlass.run();
                    plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_RESTART_PASS unresolved=0");
                    ((Dispenser) partial.transfer().load().getState()).getInventory().setItem(3, ItemStack.of(Material.SAND, 7));
                    var hoppers = FurnaceHopperNativeChecks.install(plugin, partial.transfer().load());
                    runBatch(plugin, partial, empty, 8, () -> {
                        hoppers.verifyAndRemove();
                        PoweredMachineLifecycleNativeChecks.verifyPair(guard, partial.transfer().load());
                        plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_GUARD_PASS");
                        finish.run();
                    });
                });
            });
        }
    }

    // Fault injection only in the disposable after-exchange fork. Keep the
    // first glass and queued sand as a valid older tile image. The generator
    // stays at three coal across this smelt. Never repair the injected state.
    private void verifyIdleRollback(JavaPlugin plugin, Trial partial, Trial empty, Completion done) {
        var load = partial.transfer().load();
        ((Dispenser) load.getState()).getInventory().setItem(3, ItemStack.of(Material.SAND));
        var earlier = (Dispenser) load.getState();
        runBatch(plugin, partial, empty, 2, () -> {
            var advanced = ((Dispenser) load.getState()).getSnapshotInventory();
            if (!ItemStack.of(Material.GLASS, 2).equals(advanced.getItem(4)) || !earlier.update(false, false))
                throw new AssertionError("Could not stage earlier idle furnace");
            runBatch(plugin, partial, empty, 0, () -> {
                var saved = (Dispenser) load.getState();
                var stock = saved.getSnapshotInventory();
                var original = earlier.getPersistentDataContainer();
                var actual = saved.getPersistentDataContainer();
                if (!ItemStack.of(Material.GLASS).equals(stock.getItem(4))
                        || !ItemStack.of(Material.SAND).equals(stock.getItem(3))
                        || !original.getKeys().equals(actual.getKeys())
                        || original.getKeys().stream().anyMatch(key -> !original.get(key, PersistentDataType.STRING)
                                .equals(actual.get(key, PersistentDataType.STRING)))
                        || admission(plugin, partial, empty, result -> {
                            throw new AssertionError("Quarantined reader received a result");
                        }).getAsBoolean())
                    throw new AssertionError("Idle rollback edited stock or admitted a fresh reader");
                plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_IDLE_ROLLBACK_PASS " + name());
                done.run();
            });
        });
    }

    private void runBatch(JavaPlugin plugin, Trial partial, Trial empty, int expected, Completion done) {
        Consumer<Object> check = result -> {
            try {
                if (!Bukkit.isPrimaryThread()) throw new AssertionError("Off-thread furnace callback");
                var action = invoke(result, "action", new Class<?>[0]).toString();
                if (expected == 0 && "BLOCKED".equals(action)) {
                    done.run();
                    return;
                }
                if (expected == 0 || !"IDLE".equals(action)
                        || (int) invoke(result, "completed", new Class<?>[0]) != expected
                        || (int) invoke(result, "burned", new Class<?>[0]) != (expected + 1) / 2
                        || (long) invoke(result, "remaining", new Class<?>[0]) != (expected == 1 ? 5L : 0L))
                    throw new AssertionError("Wrong recovered SW-EU batch " + result);
                done.run();
            } catch (Throwable error) {
                plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", error);
            }
        };
        var start = admission(plugin, partial, empty, check);
        if (!start.getAsBoolean() || start.getAsBoolean()) throw new AssertionError("Expected one exclusive runner");
    }

    private BooleanSupplier admission(JavaPlugin plugin, Trial partial, Trial empty, Consumer<Object> check) {
        Path root = plugin.getDataFolder().toPath().resolve("fuel-receipts" + suffix);
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                root.resolveSibling("fuel-owners" + suffix), Thread.currentThread());
        var owner = invoke(partial.transfer().reader(), "batchOwner",
                new Class<?>[]{partial.expected().getClass(), LongSupplier.class, Supplier.class},
                partial.expected(), (LongSupplier) () -> 12L, (Supplier<Object>) partial::debit);
        return () -> (boolean) invokeStatic(type("SlimeworksEnergyFurnaceRunner"), "start",
                new Class<?>[]{JavaPlugin.class, pins.getClass(), Path.class, List.class, partial.expected().getClass(),
                        type("PoweredFurnaceBatch$Owner"), Consumer.class},
                plugin, pins, root, List.of(partial.expected(), empty.expected()), partial.expected(), owner, check);
    }

    private void smelt(JavaPlugin plugin, Object pins, Path root, Object index, Trial partial, Trial empty,
                       Object furnaceHold) throws Exception {
        var listener = (Listener) construct(type("SlimeworksEnergyLifecycle"), new Class<?>[]{index.getClass()}, index);
        onOwner(plugin, () -> Bukkit.getPluginManager().registerEvents(listener, plugin));
        try {
            testPayment(plugin, pins, root, index, partial, empty, furnaceHold);
        } finally {
            onOwner(plugin, () -> HandlerList.unregisterAll(listener));
        }
    }

    private void testPayment(JavaPlugin plugin, Object pins, Path root, Object index, Trial partial, Trial empty,
                             Object furnaceHold) throws Exception {
        var transfer = partial.transfer();
        var request = new AtomicReference<Object>();
        var rule = type("ElectricFurnace$Recipe");
        Object glass = glass();
        Supplier<Object> owner = () -> invoke(transfer.reader(), "furnace",
                    new Class<?>[]{partial.expected().getClass(), UUID.class, rule, LongSupplier.class, Supplier.class},
                    partial.expected(), transfer.consumer(), glass, (LongSupplier) () -> 12L,
                    (Supplier<Object>) partial::debit);
        Supplier<Optional<?>> admit = () -> (Optional<?>) invoke(index, "prepareFurnace",
                    new Class<?>[]{long.class, partial.expected().getClass(), rule, type("ElectricFurnace$Owner")},
                    (long) Bukkit.getCurrentTick(), partial.expected(), glass, owner.get());
        if (!Boolean.getBoolean("slimeworks.native.furnaceCut")) {
            advance(partial, "SEALING");
            // Exercise each rejection on a fresh tick so a spent budget cannot mask a bad input.
            onOwner(plugin, () -> {
                var inventory = ((Dispenser) transfer.load().getState()).getInventory();
                if (!inventory.isEmpty()) throw new AssertionError("Furnace must start empty");
                var custom = ItemStack.of(Material.SAND);
                custom.editMeta(meta -> meta.getPersistentDataContainer().set(
                        new NamespacedKey("otheraddon", "sand"), PersistentDataType.STRING, "foreign"));
                inventory.setItem(4, custom);
                if (admit.get().isPresent() || !custom.equals(inventory.getItem(4)))
                    throw new AssertionError("Custom sand was accepted or modified");
            });
            onOwner(plugin, () -> {
                var inventory = ((Dispenser) transfer.load().getState()).getInventory();
                inventory.setItem(4, ItemStack.of(Material.SAND, 2));
                if (admit.get().isPresent()) throw new AssertionError("Stack admitted to one-slot exchange");
            });
            onOwner(plugin, () -> {
                var inventory = ((Dispenser) transfer.load().getState()).getInventory();
                inventory.setItem(4, ItemStack.of(Material.SAND));
                inventory.setItem(8, ItemStack.of(Material.DIAMOND, 64));
                if (admit.get().isPresent() || !ItemStack.of(Material.DIAMOND, 64).equals(inventory.getItem(8)))
                    throw new AssertionError("Shared furnace slot was accepted or modified");
                inventory.setItem(8, null);
            });
            if (furnaceHold != null)
                invoke(furnaceHold, "declare", new Class<?>[]{rule}, glass);
            onOwner(plugin, () -> {
                if (savedOrder(partial, "ab".repeat(32), 12L) != null)
                    throw new AssertionError("Plain sand without an order seal accepted");
                if (!(boolean) invoke(index, "stageFurnace",
                        new Class<?>[]{long.class, partial.expected().getClass(), rule, type("ElectricFurnace$Owner")},
                        (long) Bukkit.getCurrentTick(), partial.expected(), glass, owner.get()))
                    throw new AssertionError("Could not seal the pending input");
                plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_ORDER_STAGED");
            });
            advance(partial, "SEALED");
            return;
        }
        advance(partial, "PAYING");
        onOwner(plugin, () -> request.set(admit.get().orElseThrow()));

        Object payment = invoke(pins, "debitFurnace", new Class<?>[]{type("ElectricFurnace$Request"), Path.class,
                type("SlimeworksEnergyPins$FurnaceHold")}, request.get(), root.getParent(), furnaceHold);
        Object paid = invoke(payment, "pin", new Class<?>[0]);
        Object reviews = invoke(pins, "reviewFuel", new Class<?>[]{paid.getClass(), Path.class, List.class},
                paid, root, List.of(partial.expected(), empty.expected()));
        var row = ((Map<?, ?>) reviews).get(partial.epoch());
        if (!"GLASS".equals(invoke(row, "paidRecipe", new Class<?>[0]).toString())
                || !Map.of(partial.generator(), 5L, transfer.consumer(), 0L)
                        .equals(invoke(row, "projectedBalances", new Class<?>[0])))
            throw new AssertionError("Incorrect persisted SW-EU debit");
        String pin = (String) invoke(paid, "sha256", new Class<?>[0]);
        Files.writeString(root.resolveSibling("fixture-paid-pin" + suffix), pin);
        advance(partial, "PAID");
        if (Boolean.getBoolean("slimeworks.native.beforeExchange")) {
            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_PAID_UNDELIVERED");
            return;
        }
        advance(partial, "DELIVERING");
        onOwner(plugin, () -> {
            var signature = new Class<?>[]{long.class, type("SlimeworksEnergyPins$Payment")};
            long tick = Bukkit.getCurrentTick();
            if (!(boolean) invoke(index, "deliverFurnace", signature, tick, payment))
                throw new AssertionError("Missing paid glass smelt");
        });
        onOwner(plugin, () -> {
            if ((boolean) invoke(index, "deliverFurnace", new Class<?>[]{long.class, payment.getClass()},
                    (long) Bukkit.getCurrentTick(), payment))
                throw new AssertionError("Paid glass smelt repeated");
            PoweredEmptyInstallationNativeChecks.checkSmelt(this, transfer.load().getWorld(), pin);
            plugin.getLogger().info("SLIMEWORKS_NATIVE_FURNACE_PASS coal=1 produced=10 spent=5 left=5 glass=1");
        });
        advance(partial, "DELIVERED");
    }

    private static void stage(JavaPlugin plugin, Path root, Trial trial) throws Exception {
        try (var store = (AutoCloseable) invokeStatic(STORE, "create",
                new Class<?>[]{Path.class, STATE}, root, trial.ledger())) {
            Object hold = invoke(store, "reserveFuel", new Class<?>[]{PREPARED}, trial.submission());
            onOwner(plugin, () -> trial.owner().accept(hold));
            Object recorded = invoke(store, "recordFuelDebit", new Class<?>[]{HOLD}, hold);
            if (!trial.debit().equals(recorded)) throw new AssertionError("Unexpected forced debit");
            if (trial.confirm() != null) {
                onOwner(plugin, () -> trial.confirm().accept(hold));
                Object credit = invoke(store, "recordFuelCredit", new Class<?>[]{HOLD}, hold);
                if (!trial.expected().equals(credit)) throw new AssertionError("Unexpected isolated credit");
            }
        } finally {
            onOwner(plugin, trial.close()::run);
        }
        inspect(root, trial);
    }

    private static void inspect(Path root, Trial trial) {
        Object evidence = invokeStatic(STORE, "inspectFuelEvidence",
                new Class<?>[]{Path.class, UUID.class, long.class}, root, trial.epoch(), 0L);
        if (!trial.expected().equals(evidence)) throw new AssertionError("Missing or changed fuel receipt on disk");
    }

    // Only the disposable fixture worker waits. No disk monitor spans a server callback.
    static void onOwner(JavaPlugin plugin, Completion action) throws Exception {
        onOwner(plugin, action, 1L);
    }

    private static void onOwner(JavaPlugin plugin, Completion action, long delay) throws Exception {
        // FutureTask propagates AssertionError as well as Exception to the waiting worker.
        var task = new FutureTask<Void>(() -> {
            if (!Bukkit.isPrimaryThread()) throw new AssertionError("Wrong tile owner");
            action.run();
            return null;
        });
        // Each restart trial consumes the shared four-attempt budget for its tick.
        Bukkit.getScheduler().runTaskLater(plugin, task, delay);
        try {
            task.get(30, TimeUnit.SECONDS);
        } finally {
            task.cancel(false);
        }
    }
}
