package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

import static com.wickidcow.slimeworks.nativetest.ProductionInternals.*;

/** CI only. Use the installed storage worker API for two disposable generator owners. */
final class FuelReceiptNativeChecks {
    private static final Class<?> STORE = type("SlimeworksEnergyStore");
    private static final Class<?> STATE = type("SlimeworksEnergyTickJournal$State");
    private static final Class<?> PREPARED = type("SlimeworksEnergyFuel$Prepared");
    private static final Class<?> HOLD = type("SlimeworksEnergyStore$FuelReservation");

    private FuelReceiptNativeChecks() {}

    @FunctionalInterface
    interface Completion {
        void run() throws Exception;
    }

    record Trial(UUID epoch, Object ledger, Object submission, Object expected, Consumer<Object> owner) {}

    static void schedule(JavaPlugin plugin, boolean restart, Completion done) {
        Path root = plugin.getDataFolder().toPath().resolve("fuel-receipts");
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(world, 4, restart);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(world, 1, restart);
        Runnable release = PoweredEmptyInstallationNativeChecks.retainDebitChunk(world, plugin);
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Throwable problem = null;
                try {
                    if (Bukkit.isPrimaryThread()) throw new AssertionError("Storage work on server thread");
                    if (!restart) Files.createDirectories(root);
                    for (var trial : new Trial[]{partial, empty}) {
                        if (restart) {
                            Object receipt = inspect(root, trial);
                            onOwner(plugin, () -> trial.owner().accept(receipt));
                        } else {
                            stage(plugin, root, trial);
                        }
                    }
                } catch (Throwable failure) {
                    problem = failure;
                }
                Throwable result = problem;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        release.run();
                        if (result != null) throw result;
                        plugin.getLogger().info(restart ? "SLIMEWORKS_NATIVE_ENERGY_DEBIT_RESTART_PASS"
                                : "SLIMEWORKS_NATIVE_ENERGY_DEBIT_STAGED");
                        done.run();
                    } catch (Throwable failure) {
                        plugin.getLogger().log(Level.SEVERE, "SLIMEWORKS_NATIVE_DISPENSER_FAIL", failure);
                    }
                });
            });
        } catch (RuntimeException | Error rejected) {
            release.run();
            throw rejected;
        }
    }

    private static void stage(JavaPlugin plugin, Path root, Trial trial) throws Exception {
        try (var store = (AutoCloseable) invokeStatic(STORE, "create",
                new Class<?>[]{Path.class, STATE}, root, trial.ledger())) {
            Object hold = invoke(store, "reserveFuel", new Class<?>[]{PREPARED}, trial.submission());
            onOwner(plugin, () -> trial.owner().accept(hold));
            Object recorded = invoke(store, "recordFuelDebit", new Class<?>[]{HOLD}, hold);
            if (!trial.expected().equals(recorded)) throw new AssertionError("Unexpected forced debit");
        }
        inspect(root, trial);
    }

    private static Object inspect(Path root, Trial trial) {
        Object evidence = invokeStatic(STORE, "inspectFuelEvidence",
                new Class<?>[]{Path.class, UUID.class, long.class}, root, trial.epoch(), 0L);
        if (!trial.expected().equals(evidence)) throw new AssertionError("Missing or changed debit on disk");
        return evidence;
    }

    // Only the disposable fixture worker waits. No disk monitor spans a server callback.
    private static void onOwner(JavaPlugin plugin, Completion action) throws Exception {
        // FutureTask propagates AssertionError as well as Exception to the waiting worker.
        var task = new FutureTask<Void>(() -> {
            if (!Bukkit.isPrimaryThread()) throw new AssertionError("Wrong tile owner");
            action.run();
            return null;
        });
        Bukkit.getScheduler().runTask(plugin, task);
        try {
            task.get(30, TimeUnit.SECONDS);
        } finally {
            task.cancel(false);
        }
    }
}
