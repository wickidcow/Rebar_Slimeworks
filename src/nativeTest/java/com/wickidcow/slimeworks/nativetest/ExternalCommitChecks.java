package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.ExternalInventoryCommit;
import com.wickidcow.slimeworks.OutputChestSupport;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.logging.Logger;

/** Fault-injected inventory writes, isolated from actual player inventories. */
final class ExternalCommitChecks {
    private enum Write { OK, THROW_BEFORE, THROW_AFTER, IGNORE, PARTIAL }

    static void run(Logger logger) {
        check(logger, "normal", new Write[]{Write.OK}, new Write[]{Write.OK},
                true, false, true, 1);
        check(logger, "debit threw after write", new Write[]{Write.THROW_AFTER, Write.OK},
                new Write[]{Write.OK}, false, true, false, 0);
        check(logger, "debit silently ignored", new Write[]{Write.IGNORE},
                new Write[]{Write.OK}, false, true, false, 0);
        check(logger, "credit threw before write", new Write[]{Write.OK, Write.OK},
                new Write[]{Write.THROW_BEFORE}, false, true, false, 1);
        check(logger, "credit threw after write, rollback succeeds", new Write[]{Write.OK, Write.OK},
                new Write[]{Write.THROW_AFTER, Write.OK}, false, true, false, 2);
        check(logger, "rollback applied but threw", new Write[]{Write.OK, Write.OK},
                new Write[]{Write.THROW_AFTER, Write.THROW_AFTER}, false, true, false, 2);
        check(logger, "credit silently ignored", new Write[]{Write.OK, Write.OK},
                new Write[]{Write.IGNORE}, false, true, false, 1);
        check(logger, "credit applied, rollback rejected", new Write[]{Write.OK},
                new Write[]{Write.THROW_AFTER, Write.THROW_BEFORE}, false, false, true, 2);
        check(logger, "credit applied, rollback silently ignored", new Write[]{Write.OK},
                new Write[]{Write.THROW_AFTER, Write.IGNORE}, false, false, true, 2);
        logger.info("SLIMEWORKS_EXTERNAL_COMMIT_PASS (9 injected write scenarios)");
        checkLocal(logger, "normal", new Write[]{Write.OK}, true, LocalState.AFTER, 1);
        checkLocal(logger, "throw before write", new Write[]{Write.THROW_BEFORE}, false, LocalState.BEFORE, 1);
        checkLocal(logger, "ignored write", new Write[]{Write.IGNORE}, false, LocalState.BEFORE, 1);
        checkLocal(logger, "throw after write", new Write[]{Write.THROW_AFTER, Write.OK}, false, LocalState.BEFORE, 2);
        checkLocal(logger, "partial write", new Write[]{Write.PARTIAL, Write.OK}, false, LocalState.BEFORE, 2);
        checkLocal(logger, "rollback applied but threw", new Write[]{Write.THROW_AFTER, Write.THROW_AFTER}, false, LocalState.BEFORE, 2);
        checkLocal(logger, "rollback ignored", new Write[]{Write.THROW_AFTER, Write.IGNORE}, false, LocalState.AFTER, 2);
        checkLocal(logger, "partial write and rejected rollback", new Write[]{Write.PARTIAL, Write.THROW_BEFORE}, false, LocalState.PARTIAL, 2);
        logger.info("SLIMEWORKS_LOCAL_COMMIT_PASS (8 injected write scenarios)");
        checkStalePlans(logger);
        logger.info("SLIMEWORKS_STALE_COMMIT_PASS (5 stale/alias scenarios)");
        checkDeliverySnapshots(logger);
        logger.info("SLIMEWORKS_DELIVERY_SNAPSHOT_PASS");
        checkSourceSnapshots(logger);
        checkCreditSourceChanges(logger);
        checkForeignRollbackChanges(logger);
        logger.info("SLIMEWORKS_SOURCE_SNAPSHOT_PASS");
    }

    private static void check(Logger logger, String label, Write[] sourceWrites, Write[] destinationWrites,
                              boolean success, boolean refunded, boolean credited, int creditWrites) {
        ItemStack[] before = new ItemStack[9];
        before[0] = ItemStack.of(Material.STONE, 2);
        ItemStack[] after = new ItemStack[9];
        after[0] = ItemStack.of(Material.STONE, 1);
        ItemStack[] destinationBefore = new ItemStack[27];
        destinationBefore[4] = ItemStack.of(Material.DIRT, 3);
        ItemStack[] destinationAfter = copy(destinationBefore);
        destinationAfter[0] = ItemStack.of(Material.BOWL);
        ScriptedInventory source = new ScriptedInventory(before, sourceWrites);
        ScriptedInventory destination = new ScriptedInventory(destinationBefore, destinationWrites);
        boolean result = ExternalInventoryCommit.commit(source.inventory, before, after,
                new OutputChestSupport.Delivery(destination.inventory, destinationBefore, destinationAfter),
                logger, "intentional native-test fault: " + label);
        require(result == success, label + ": reported status");
        require(Arrays.equals(source.contents, refunded ? before : after), label + ": exact source state");
        require(Arrays.equals(destination.contents, credited ? destinationAfter : destinationBefore),
                label + ": exact destination state");
        require(destination.writes == creditWrites, label + ": credit/rollback write count");
        require(!(refunded && credited), label + ": cannot both refund and credit");
        require(before[0].getAmount() == 2 && after[0].getAmount() == 1,
                label + ": immutable transaction snapshots");
    }

    private static void checkStalePlans(Logger logger) {
        ItemStack[] before = new ItemStack[9];
        before[0] = ItemStack.of(Material.STONE, 2);
        ItemStack[] after = copy(before);
        after[0].setAmount(1);
        ItemStack[] changed = copy(before);
        changed[0].setAmount(3);
        ItemStack[] outputBefore = new ItemStack[27];
        ItemStack[] outputAfter = copy(outputBefore);
        outputAfter[0] = ItemStack.of(Material.BOWL);
        ItemStack[] outputChanged = copy(outputBefore);
        outputChanged[4] = ItemStack.of(Material.DIRT, 3);

        var staleSource = new ScriptedInventory(changed, new Write[0]);
        var freshOutput = new ScriptedInventory(outputBefore, new Write[0]);
        require(!ExternalInventoryCommit.commit(staleSource.inventory, before, after,
                new OutputChestSupport.Delivery(freshOutput.inventory, outputBefore, outputAfter),
                logger, "stale source"), "Stale source accepted");
        require(staleSource.writes == 0 && freshOutput.writes == 0 &&
                Arrays.equals(staleSource.contents, changed), "Stale source changed");

        var freshSource = new ScriptedInventory(before, new Write[0]);
        var staleOutput = new ScriptedInventory(outputChanged, new Write[0]);
        require(!ExternalInventoryCommit.commit(freshSource.inventory, before, after,
                new OutputChestSupport.Delivery(staleOutput.inventory, outputBefore, outputAfter),
                logger, "stale destination"), "Stale destination accepted");
        require(freshSource.writes == 0 && staleOutput.writes == 0 &&
                Arrays.equals(staleOutput.contents, outputChanged), "Stale destination changed");

        require(!ExternalInventoryCommit.commitLocal(staleSource.inventory, before, after,
                logger, "stale local"), "Stale local snapshot accepted");
        require(staleSource.writes == 0 && Arrays.equals(staleSource.contents, changed),
                "Stale local inventory changed");

        require(!ExternalInventoryCommit.commit(freshSource.inventory, before, after,
                new OutputChestSupport.Delivery(freshSource.inventory, before, after),
                logger, "aliased inventory"), "Same inventory accepted as source and destination");
        require(freshSource.writes == 0, "Aliased inventory written");

        var changingOutput = new ScriptedInventory(outputBefore, new Write[0]);
        var debitingSource = new ScriptedInventory(before, new Write[]{Write.OK, Write.OK});
        debitingSource.afterFirstWrite = () -> changingOutput.contents = copy(outputChanged);
        require(!ExternalInventoryCommit.commit(debitingSource.inventory, before, after,
                new OutputChestSupport.Delivery(changingOutput.inventory, outputBefore, outputAfter),
                logger, "destination changed during debit"), "Changed destination accepted");
        require(debitingSource.writes == 2 && Arrays.equals(debitingSource.contents, before) &&
                changingOutput.writes == 0 && Arrays.equals(changingOutput.contents, outputChanged),
                "Concurrent destination change overwritten or source not restored");
    }

    private static void checkDeliverySnapshots(Logger logger) {
        ItemStack[] sourceBefore = new ItemStack[9];
        sourceBefore[0] = ItemStack.of(Material.STONE, 2);
        ItemStack[] sourceAfter = copy(sourceBefore);
        sourceAfter[0].setAmount(1);
        ItemStack[] outputBefore = new ItemStack[27];
        outputBefore[4] = ItemStack.of(Material.DIRT, 3);
        ItemStack[] outputAfter = copy(outputBefore);
        outputAfter[0] = ItemStack.of(Material.BOWL);
        var source = new ScriptedInventory(sourceBefore, new Write[]{Write.OK});
        var output = new ScriptedInventory(outputBefore, new Write[]{Write.OK});
        var delivery = new OutputChestSupport.Delivery(output.inventory, outputBefore, outputAfter);
        // Mutate original arrays and stacks after construction.
        outputBefore[4].setAmount(9);
        outputBefore[5] = ItemStack.of(Material.STONE);
        outputAfter[0].setAmount(12);
        outputAfter[4] = null;
        // Mutate arrays and stacks returned by both accessors.
        ItemStack[] exposedBefore = delivery.before();
        exposedBefore[4].setAmount(15);
        exposedBefore[6] = ItemStack.of(Material.STONE);
        ItemStack[] exposedAfter = delivery.after();
        exposedAfter[0].setAmount(20);
        exposedAfter[7] = ItemStack.of(Material.STONE);
        require(OutputChestSupport.stillMatches(delivery), "Delivery preflight snapshot escaped");
        require(ExternalInventoryCommit.commit(source.inventory, sourceBefore, sourceAfter,
                delivery, logger, "immutable delivery"), "Valid immutable delivery rejected");
        require(source.contents[0].getAmount() == 1 && source.writes == 1,
                "Immutable delivery debit incorrect");
        ItemStack[] expected = new ItemStack[27];
        expected[0] = ItemStack.of(Material.BOWL);
        expected[4] = ItemStack.of(Material.DIRT, 3);
        require(Arrays.equals(output.contents, expected) && output.writes == 1,
                "Mutated proposal changed output quantities or slots");
        require(Arrays.equals(delivery.after(), expected), "Commit mutated stored proposal");
        try {
            new OutputChestSupport.Delivery(output.inventory, new ItemStack[9], new ItemStack[27]);
            throw new AssertionError("Mismatched delivery snapshot sizes accepted");
        } catch (IllegalArgumentException expectedFailure) {
            // Rejected before any inventory mutation.
        }
    }

    private static void checkSourceSnapshots(Logger logger) {
        ItemStack[] original = new ItemStack[9];
        original[0] = ItemStack.of(Material.STONE, 2);
        ItemStack[] before = copy(original);
        ItemStack[] after = copy(original);
        after[0].setAmount(1);
        ItemStack[] outputBefore = new ItemStack[27];
        ItemStack[] outputAfter = copy(outputBefore);
        outputAfter[0] = ItemStack.of(Material.BOWL);
        var source = new ScriptedInventory(original, new Write[]{Write.OK, Write.OK});
        var output = new ScriptedInventory(outputBefore, new Write[]{Write.THROW_BEFORE});
        // A synchronous callback must not change the expected debit or
        // inflate the refund if credit subsequently fails.
        source.afterFirstWrite = () -> {
            before[0].setAmount(64);
            before[4] = ItemStack.of(Material.DIAMOND);
            after[0].setAmount(32);
        };
        require(!ExternalInventoryCommit.commit(source.inventory, before, after,
                new OutputChestSupport.Delivery(output.inventory, outputBefore, outputAfter),
                logger, "mutable source rollback"), "Failed credit reported success");
        require(source.writes == 2 && Arrays.equals(source.contents, original) &&
                output.writes == 1 && Arrays.equals(output.contents, outputBefore),
                "Caller mutation changed refund or debit verification");

        ItemStack[] localBefore = copy(original);
        ItemStack[] localAfter = copy(original);
        localAfter[0].setAmount(1);
        localAfter[1] = ItemStack.of(Material.BOWL);
        ItemStack[] expected = copy(localAfter);
        var local = new ScriptedInventory(original, new Write[]{Write.OK});
        local.afterFirstWrite = () -> {
            localBefore[0].setAmount(64);
            localAfter[1].setAmount(64);
            localAfter[0] = null;
        };
        require(ExternalInventoryCommit.commitLocal(local.inventory, localBefore, localAfter,
                logger, "mutable local success"), "Valid local write rejected after caller mutation");
        require(local.writes == 1 && Arrays.equals(local.contents, expected),
                "Caller mutation altered local transaction");

        var untouched = new ScriptedInventory(original, new Write[0]);
        var untouchedOutput = new ScriptedInventory(outputBefore, new Write[0]);
        var delivery = new OutputChestSupport.Delivery(untouchedOutput.inventory, outputBefore, outputAfter);
        require(!ExternalInventoryCommit.commit(untouched.inventory, original, new ItemStack[1],
                delivery, logger, "short source plan"), "Short source plan accepted");
        require(!ExternalInventoryCommit.commitLocal(untouched.inventory, original, new ItemStack[10],
                logger, "long local plan"), "Long local plan accepted");
        require(!ExternalInventoryCommit.commitLocal(untouched.inventory, original, null,
                logger, "null local plan"), "Null local plan accepted");
        require(untouched.writes == 0 && untouchedOutput.writes == 0 &&
                Arrays.equals(untouched.contents, original) &&
                Arrays.equals(untouchedOutput.contents, outputBefore),
                "Malformed source plans wrote inventory");
    }

    /** The existing source-snapshot CI marker also requires these credit callback cases. */
    private static void checkCreditSourceChanges(Logger logger) {
        ItemStack[] before = new ItemStack[9];
        before[0] = ItemStack.of(Material.STONE, 2);
        ItemStack[] after = copy(before);
        after[0].setAmount(1);
        ItemStack[] changed = copy(after);
        changed[4] = ItemStack.of(Material.DIRT, 3);
        ItemStack[] outputBefore = new ItemStack[27];
        ItemStack[] outputAfter = copy(outputBefore);
        outputAfter[0] = ItemStack.of(Material.BOWL);

        // Both apparently successful and throwing credit callbacks can change
        // the source. Neither may overwrite the unrelated edit with a refund.
        for (Write credit : new Write[]{Write.OK, Write.THROW_AFTER}) {
            var source = new ScriptedInventory(before, new Write[]{Write.OK});
            var output = new ScriptedInventory(outputBefore, new Write[]{credit, Write.OK});
            output.afterFirstWrite = () -> source.contents = copy(changed);
            require(!ExternalInventoryCommit.commit(source.inventory, before, after,
                    new OutputChestSupport.Delivery(output.inventory, outputBefore, outputAfter),
                    logger, "credit changed source: " + credit), "Changed debit reported successful");
            require(source.writes == 1 && Arrays.equals(source.contents, changed),
                    "Unexpected source contents overwritten by refund");
            require(output.writes == 2 && Arrays.equals(output.contents, outputBefore),
                    "Output not rolled back after changed debit");
        }

        // A callback can also undo the entire debit. Never retain the credit
        // in this case or issue another source write.
        var restoredSource = new ScriptedInventory(before, new Write[]{Write.OK});
        var output = new ScriptedInventory(outputBefore, new Write[]{Write.OK, Write.OK});
        output.afterFirstWrite = () -> restoredSource.contents = copy(before);
        require(!ExternalInventoryCommit.commit(restoredSource.inventory, before, after,
                new OutputChestSupport.Delivery(output.inventory, outputBefore, outputAfter),
                logger, "credit restored source"), "Undone debit reported successful");
        require(restoredSource.writes == 1 && Arrays.equals(restoredSource.contents, before)
                && output.writes == 2 && Arrays.equals(output.contents, outputBefore),
                "Restored source retained credit or was rewritten");
    }

    /** Unknown slot changes must survive failed debit, credit and local writes. */
    private static void checkForeignRollbackChanges(Logger logger) {
        ItemStack[] before = new ItemStack[9];
        before[0] = ItemStack.of(Material.STONE, 2);
        ItemStack[] after = copy(before);
        after[0].setAmount(1);
        ItemStack[] foreignSource = copy(after);
        foreignSource[4] = ItemStack.of(Material.DIRT, 3);
        ItemStack[] outputBefore = new ItemStack[27];
        ItemStack[] outputAfter = copy(outputBefore);
        outputAfter[0] = ItemStack.of(Material.BOWL);
        ItemStack[] foreignOutput = copy(outputAfter);
        foreignOutput[4] = ItemStack.of(Material.DIAMOND, 2);

        for (Write write : new Write[]{Write.OK, Write.THROW_AFTER}) {
            var source = new ScriptedInventory(before, new Write[]{write});
            source.afterFirstWrite = () -> source.contents = copy(foreignSource);
            var output = new ScriptedInventory(outputBefore, new Write[0]);
            require(!ExternalInventoryCommit.commit(source.inventory, before, after,
                    new OutputChestSupport.Delivery(output.inventory, outputBefore, outputAfter),
                    logger, "foreign debit change: " + write), "Unexpected debit reported success");
            require(source.writes == 1 && Arrays.equals(source.contents, foreignSource) &&
                    output.writes == 0 && Arrays.equals(output.contents, outputBefore),
                    "Failed debit erased foreign edit or credited output");

            var cleanSource = new ScriptedInventory(before, new Write[]{Write.OK});
            var changedOutput = new ScriptedInventory(outputBefore, new Write[]{write});
            changedOutput.afterFirstWrite = () -> changedOutput.contents = copy(foreignOutput);
            require(!ExternalInventoryCommit.commit(cleanSource.inventory, before, after,
                    new OutputChestSupport.Delivery(changedOutput.inventory, outputBefore, outputAfter),
                    logger, "foreign credit change: " + write), "Unexpected credit reported success");
            require(cleanSource.writes == 1 && Arrays.equals(cleanSource.contents, after) &&
                    changedOutput.writes == 1 && Arrays.equals(changedOutput.contents, foreignOutput),
                    "Uncertain output rollback erased foreign edit or refunded debit");

            var local = new ScriptedInventory(before, new Write[]{write});
            local.afterFirstWrite = () -> local.contents = copy(foreignSource);
            require(!ExternalInventoryCommit.commitLocal(local.inventory, before, after,
                    logger, "foreign local change: " + write), "Unexpected local write reported success");
            require(local.writes == 1 && Arrays.equals(local.contents, foreignSource),
                    "Local rollback erased unrelated edit");
        }
    }

    private enum LocalState { BEFORE, AFTER, PARTIAL }

    private static void checkLocal(Logger logger, String label, Write[] writes,
                                   boolean success, LocalState state, int count) {
        ItemStack[] before = new ItemStack[9];
        before[0] = ItemStack.of(Material.STONE, 2);
        before[4] = ItemStack.of(Material.DIRT, 3);
        ItemStack[] after = copy(before);
        after[0].setAmount(1);
        after[1] = ItemStack.of(Material.BOWL);
        ScriptedInventory local = new ScriptedInventory(before, writes);
        boolean result = ExternalInventoryCommit.commitLocal(local.inventory, before, after,
                logger, "intentional local native-test fault: " + label);
        ItemStack[] expected = switch (state) {
            case BEFORE -> before;
            case AFTER -> after;
            case PARTIAL -> {
                ItemStack[] partial = copy(before);
                partial[0] = after[0].clone();
                yield partial;
            }
        };
        require(result == success, label + ": local reported status");
        require(Arrays.equals(local.contents, expected), label + ": exact local state");
        require(local.writes == count, label + ": local write count");
        require(before[0].getAmount() == 2 && before[1] == null &&
                after[0].getAmount() == 1 && after[1].getType() == Material.BOWL,
                label + ": immutable local snapshots");
    }

    private static final class ScriptedInventory {
        private ItemStack[] contents;
        private int writes;
        private Runnable afterFirstWrite = () -> {};
        private final Inventory inventory;

        ScriptedInventory(ItemStack[] initial, Write[] script) {
            contents = copy(initial);
            inventory = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                    new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                        return switch (method.getName()) {
                            case "getHolder" -> null;
                            case "getContents" -> copy(contents);
                            case "getMaxStackSize" -> 64; // Standard capacity for this scripted fixture.
                            case "setContents" -> {
                                if (writes >= script.length) throw new AssertionError("Unexpected write");
                                Write write = script[writes++];
                                if (write == Write.THROW_BEFORE) throw new IllegalStateException("Injected before write");
                                if (write == Write.PARTIAL) {
                                    ItemStack first = ((ItemStack[]) args[0])[0];
                                    contents[0] = first == null ? null : first.clone();
                                } else if (write != Write.IGNORE) {
                                    contents = copy((ItemStack[]) args[0]);
                                }
                                if (writes == 1) afterFirstWrite.run();
                                if (write == Write.THROW_AFTER) throw new IllegalStateException("Injected after write");
                                yield null;
                            }
                            default -> throw new AssertionError("Unexpected Inventory method: " + method.getName());
                        };
                    });
        }
    }

    private static ItemStack[] copy(ItemStack[] source) {
        ItemStack[] result = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            result[i] = source[i] == null ? null : source[i].clone();
        }
        return result;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
