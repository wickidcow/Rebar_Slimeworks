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
        private final Inventory inventory;

        ScriptedInventory(ItemStack[] initial, Write[] script) {
            contents = copy(initial);
            inventory = (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(),
                    new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
                        return switch (method.getName()) {
                            case "getContents" -> copy(contents);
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
