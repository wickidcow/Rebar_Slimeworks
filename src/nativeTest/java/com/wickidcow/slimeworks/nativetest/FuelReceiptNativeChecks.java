package com.wickidcow.slimeworks.nativetest;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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

    record Review(Object index, Trial trial, String rosterSha256) {
        void checkBalance(Object row, long isolated) {
            var plan = invoke(trial.debit(), "plan", new Class<?>[0]);
            if (!rosterSha256.equals(invoke(row, "rosterSha256", new Class<?>[0])) ||
                    !invoke(plan, "operation", new Class<?>[0]).equals(invoke(row, "operation", new Class<?>[0])) ||
                    !trial.generator().equals(invoke(row, "generator", new Class<?>[0])) ||
                    (long) invoke(row, "storedBefore", new Class<?>[0]) != 10L ||
                    (long) invoke(row, "isolatedUnits", new Class<?>[0]) != isolated ||
                    (long) invoke(row, "postedBalance", new Class<?>[0]) != (isolated == 0 ? 0L : 10L + isolated) ||
                    (long) invoke(row, "completedTransfers", new Class<?>[0]) != 0L ||
                    !Map.of(trial.generator(), 10L + isolated).equals(invoke(row, "projectedBalances", new Class<?>[0])))
                throw new AssertionError("Wrong pinned generator balance");
        }
    }

    record Trial(UUID epoch, UUID generator, Object ledger, Object submission, Object debit, Object expected,
                 Consumer<Object> owner, Consumer<Object> confirm, Runnable close) {}

    static void schedule(JavaPlugin plugin, boolean restart, Completion done) {
        Path root = plugin.getDataFolder().toPath().resolve("fuel-receipts");
        var pins = construct(type("SlimeworksEnergyPins"), new Class<?>[]{Path.class, Thread.class},
                root.resolveSibling("fuel-owners"), Thread.currentThread());
        var world = Bukkit.getWorlds().getFirst();
        var partial = PoweredEmptyInstallationNativeChecks.debitFixture(world, 4, restart);
        var empty = PoweredEmptyInstallationNativeChecks.debitFixture(world, 1, restart);
        Runnable release = PoweredEmptyInstallationNativeChecks.retainDebitChunk(world, plugin);
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Throwable problem = null;
                try {
                    if (Bukkit.isPrimaryThread()) throw new AssertionError("Storage work on server thread");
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
                            for (var trial : List.of(partial, empty)) {
                                var review = new Review(index, trial, digest);
                                onOwner(plugin, () -> {
                                    trial.owner().accept(review);
                                    var admitted = (java.util.Optional<?>) invoke(index, "observe",
                                            new Class<?>[]{STATE}, trial.ledger());
                                    if (admitted.isPresent()) throw new AssertionError("Recovered generator released");
                                });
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
                        invoke(pins, "postCredit", new Class<?>[]{initial.getClass(), Path.class, List.class, UUID.class},
                                sealed, root, receipts, invoke(plan, "operation", new Class<?>[0]));
                    }
                } catch (Throwable failure) {
                    problem = failure;
                }
                Throwable result = problem;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        release.run();
                        if (result != null) throw result;
                        if (restart) plugin.getLogger().info("SLIMEWORKS_NATIVE_ENERGY_ISOLATED_CREDIT_RESTART_PASS");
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
    private static void onOwner(JavaPlugin plugin, Completion action) throws Exception {
        // FutureTask propagates AssertionError as well as Exception to the waiting worker.
        var task = new FutureTask<Void>(() -> {
            if (!Bukkit.isPrimaryThread()) throw new AssertionError("Wrong tile owner");
            action.run();
            return null;
        });
        // Each restart trial consumes the shared four-attempt budget for its tick.
        Bukkit.getScheduler().runTaskLater(plugin, task, 1L);
        try {
            task.get(30, TimeUnit.SECONDS);
        } finally {
            task.cancel(false);
        }
    }
}
