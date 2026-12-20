package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;

import static com.wickidcow.slimeworks.nativetest.FuelReceiptNativeChecks.onOwner;
import static com.wickidcow.slimeworks.nativetest.ProductionInternals.*;

/** Separate disposable pair in the existing two crash branches. No extra server boots. */
final class FuelCrashNativeChecks {
    private static final Class<?> STORE = type("SlimeworksEnergyStore");

    private FuelCrashNativeChecks() {}

    static void test(JavaPlugin plugin, String phase, Runnable done) {
        var world = Bukkit.getWorlds().getFirst();
        var release = PoweredEmptyInstallationNativeChecks.retainDebitChunk(world, plugin);
        var source = world.getBlockAt(84, world.getMaxHeight() - 25, 137);
        var load = source.getRelative(-1, 0, 0);
        var data = plugin.getDataFolder().toPath();
        var identity = data.resolve("fixture-fuel-source");
        var root = data.resolve("crash-components");
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                data.resolve("crash-owners"), Thread.currentThread());
        String seed = phase.equals("seed") ? install(source, load) : null;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                if (seed != null) {
                    Files.createDirectories(data);
                    Files.writeString(identity, seed, StandardOpenOption.CREATE_NEW);
                } else {
                    String expected = Files.readString(identity);
                    String[] ids = expected.split("/");
                    var proof = data.resolve("fixture-fuel-flushed");
                    if (phase.equals("saved") ? !expected.equals(Files.readString(proof)) : !Files.notExists(proof))
                        throw new AssertionError("Missing or unexpected fixture save acknowledgement");
                    boolean restart = phase.equals("saved") || phase.equals("unconfirmed");
                    var ref = new AtomicReference<FuelReceiptNativeChecks.Trial>();
                    onOwner(plugin, () -> {
                        String digest = (String) invokeStatic(type("SlimeworksEnergyFuel"), "unitDigest",
                                new Class<?>[]{byte[].class}, ItemStack.of(Material.COAL).serializeAsBytes());
                        ref.set(EnergyTileNativeChecks.prepareDebit(source, UUID.fromString(ids[0]),
                                UUID.fromString(ids[1]), UUID.fromString(ids[2]), load, UUID.fromString(ids[3]),
                                4, digest, restart, false, () -> {}));
                    });
                    var trial = ref.get();
                    if (restart) recover(plugin, pins, root, trial, phase.equals("saved"), source);
                    else debit(plugin, pins, root, trial, phase.equals("logged"));
                }
                onOwner(plugin, () -> {
                    release.run();
                    plugin.getLogger().info("SLIMEWORKS_NATIVE_FUEL_CRASH_PASS " + phase);
                    done.run();
                });
            } catch (Throwable error) {
                plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", error);
            }
        });
    }

    // Persist the identity independently before making either stopped-world copy.
    private static String install(Block source, Block load) {
        if (!source.getType().isAir() || !load.getType().isAir())
            throw new AssertionError("Occupied fuel crash test location");
        source.setType(Material.DISPENSER, false);
        load.setType(Material.DISPENSER, false);
        var id = PoweredEmptyInstallationNativeChecks.newInstallation(source);
        var consumer = PoweredEmptyInstallationNativeChecks.newInstallation(load);
        ((Dispenser) source.getState()).getInventory().setItem(4, ItemStack.of(Material.COAL, 4));
        return id + "/" + UUID.randomUUID() + "/" + UUID.randomUUID() + "/" + consumer;
    }

    private static void debit(JavaPlugin plugin, Object pins, Path root, FuelReceiptNativeChecks.Trial trial,
                              boolean logged) throws Exception {
        Files.createDirectory(root);
        invoke(pins, "provision", new Class<?>[]{List.class}, List.of(trial.ledger()));
        try (var store = (AutoCloseable) invokeStatic(STORE, "create",
                new Class<?>[]{Path.class, trial.ledger().getClass()}, root, trial.ledger())) {
            var hold = invoke(store, "reserveFuel", new Class<?>[]{trial.submission().getClass()}, trial.submission());
            onOwner(plugin, () -> trial.owner().accept(hold));
            if (logged && !trial.debit().equals(invoke(store, "recordFuelDebit", new Class<?>[]{hold.getClass()}, hold)))
                throw new AssertionError("Wrong forced debit");
        } finally {
            onOwner(plugin, trial.close()::run);
        }
    }

    private static void recover(JavaPlugin plugin, Object pins, Path root, FuelReceiptNativeChecks.Trial trial,
                                boolean confirmed, Block source) throws Exception {
        var debit = trial.debit();
        var prefix = confirmed ? invoke(debit, "plan", new Class<?>[0]) : debit;
        var signature = new Class<?>[]{Path.class, UUID.class, long.class};
        Supplier<Object> evidence = () -> invokeStatic(STORE, "inspectFuelEvidence", signature, root, trial.epoch(), 0L);
        if (!prefix.equals(evidence.get())) throw new AssertionError("Unexpected crash receipt");
        var index = invoke(pins, "recover", new Class<?>[]{Path.class}, root);
        var listener = (Listener) construct(type("SlimeworksEnergyLifecycle"), new Class<?>[]{index.getClass()}, index);
        var result = new AtomicReference<Object>();
        var restored = new AtomicReference<ItemStack>();
        try {
            onOwner(plugin, () -> {
                Bukkit.getPluginManager().registerEvents(listener, plugin);
                var item = ((Dispenser) source.getState()).getSnapshotInventory().getItem(4);
                if (!ItemStack.of(Material.COAL, 3).equals(item)
                        && (confirmed || !ItemStack.of(Material.COAL, 4).equals(item)))
                    throw new AssertionError("Unexpected restored stock " + item);
                restored.set(item.clone());
                // Only the branch explicitly flushed by the harness has an independent save acknowledgement.
                var saved = invoke(trial.transfer().reader(), "savedCoal",
                        new Class<?>[]{debit.getClass(), LongSupplier.class, Supplier.class},
                        debit, (LongSupplier) () -> 12L, (Supplier<Object>) () -> confirmed ? debit : null);
                var request = (Optional<?>) invoke(index, "prepareFuelRecovery",
                        new Class<?>[]{long.class, debit.getClass(), type("SlimeworksEnergyFuel$SavedOwner")},
                        (long) Bukkit.getCurrentTick(), debit, saved);
                if (request.isPresent() != confirmed) throw new AssertionError("Incorrect saved-debit admission");
                result.set(request.orElse(null));
            });
            if (confirmed && !trial.expected().equals(invoke(pins, "finishFuelRecovery",
                    new Class<?>[]{result.get().getClass()}, result.get())))
                throw new AssertionError("Missing isolated credit");
            if (!(confirmed ? trial.expected() : prefix).equals(evidence.get()))
                throw new AssertionError("Recovered receipt mismatch");
            onOwner(plugin, () -> {
                if (!restored.get().equals(((Dispenser) source.getState()).getSnapshotInventory().getItem(4))
                        || !((Dispenser) trial.transfer().load().getState()).getInventory().isEmpty())
                    throw new AssertionError("Recovery modified physical inventory");
                plugin.getLogger().info("SLIMEWORKS_NATIVE_FUEL_RESTORED coal=" + restored.get().getAmount()
                        + " isolated=" + (confirmed ? 10 : 0));
            });
        } finally {
            onOwner(plugin, () -> {
                HandlerList.unregisterAll(listener);
                invoke(index, "close", new Class<?>[0]);
            });
        }
    }
}
