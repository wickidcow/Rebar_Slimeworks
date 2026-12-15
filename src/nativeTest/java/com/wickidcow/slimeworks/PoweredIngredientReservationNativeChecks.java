package com.wickidcow.slimeworks;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Test-only real Paper dispenser fixture; never packaged in the installation
 * JAR. Does not create a power consumer, schedule a task or deliver machine
 * output. It proves bounded intake preflight and local debit compatibility.
 */
public final class PoweredIngredientReservationNativeChecks {
    private static final UUID ID = UUID.fromString("6c4ba18b-8174-4f46-a3ac-4245e5ed1f20");

    private PoweredIngredientReservationNativeChecks() {}

    public static void run(World world, SlimeworksItems items, Logger logger) {
        var recipe = CoreComponentRecipes.electrical(items).stream()
                .filter(entry -> entry.id().equals("craft_battery")).findFirst().orElseThrow();
        var order = PlannerAccess.start(ID, "slimeworks:" + recipe.id(), 3, 7);
        // Keep the disposable fixture above the natural terrain.
        var target = world.getBlockAt(93, world.getMaxHeight() - 25, 109);
        require(target.getType().isAir(), "Powered intake fixture must not replace world blocks");
        target.setType(Material.DISPENSER, false);
        Inventory inventory = ((Dispenser) target.getState()).getInventory();

        try {
            ItemStack[] doubled = doubleInputs(recipe.inputs());
            inventory.setContents(doubled);
            ItemStack[] before = snapshot(inventory);
            var plan = PlannerAccess.prepare(order, recipe, before,
                    inventory.getMaxStackSize()).orElseThrow(
                    () -> new AssertionError("Exact authentic shaped input reservation failed"));
            require(plan.matchesWork(order) &&
                    !plan.matchesWork(PlannerAccess.start(ID,
                            "slimeworks:" + recipe.id(), 3, 8)) &&
                    plan.matchesBefore(before) &&
                    plan.reservationId().equals(ID.toString()) &&
                    plan.recipeId().equals("slimeworks:craft_battery") &&
                    recipe.output().equals(plan.output()),
                    "Reserved work ID, output or source identity incorrect");
            ItemStack[] after = plan.after();
            ItemStack[] spent = plan.consumed();
            for (int i = 0; i < 9; i++) {
                if (recipe.inputs()[i] == null) {
                    require(before[i] == null && after[i] == null && spent[i] == null,
                            "Empty recipe slot was reserved");
                } else {
                    require(spent[i].equals(recipe.inputs()[i]) &&
                            before[i].getAmount() == after[i].getAmount() + spent[i].getAmount() &&
                            before[i].isSimilar(after[i]),
                            "Reservation lost input identity or exact quantity at " + i);
                }
            }
            // Plans must be closed snapshots; no escaped writable arrays or stacks.
            var leaked = plan.before();
            leaked[3].setAmount(64);
            leaked[5] = ItemStack.of(Material.DIAMOND);
            var leakedOutput = plan.output();
            leakedOutput.setAmount(10);
            var leakedSpent = plan.consumed();
            leakedSpent[3].setAmount(42);
            require(plan.matchesBefore(before) && plan.output().equals(recipe.output()) &&
                    plan.consumed()[3].equals(recipe.inputs()[3]),
                    "Mutable reservation snapshots escaped");

            // Stale inventory changes prevent a local debit with no repair,
            // refund, output creation or loss of the unrelated change.
            ItemStack original = inventory.getItem(3);
            inventory.setItem(3, ItemStack.of(Material.DIRT));
            ItemStack[] altered = snapshot(inventory);
            require(!plan.matchesBefore(altered) &&
                    !ExternalInventoryCommit.commitLocal(inventory, plan.before(), plan.after(),
                            logger, "CI-only stale powered intake") &&
                    Arrays.equals(altered, snapshot(inventory)),
                    "Stale powered intake overwrote a changed input");
            inventory.setItem(3, original);

            var future = recipe.inputs()[3];
            future.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    PersistentDataType.INTEGER, 2));
            inventory.setItem(3, future);
            deny(order, recipe, inventory, "Future-schema native ingredient");
            var canonical = recipe.inputs()[3];
            var cosmetic = ItemStack.of(canonical.getType());
            cosmetic.setData(DataComponentTypes.ITEM_MODEL, canonical.getData(DataComponentTypes.ITEM_MODEL));
            inventory.setItem(3, cosmetic);
            deny(order, recipe, inventory, "Model-only imitation ingredient");
            inventory.setContents(doubled);

            var renamedVanilla = inventory.getItem(1).clone();
            renamedVanilla.editMeta(meta -> meta.displayName(
                    net.kyori.adventure.text.Component.text("Other plugin ingredient")));
            inventory.setItem(1, renamedVanilla);
            deny(order, recipe, inventory, "Altered vanilla ingredient");
            inventory.setContents(doubled);
            inventory.setItem(0, ItemStack.of(Material.DIRT));
            deny(order, recipe, inventory, "Unexpected ingredient in empty slot");
            inventory.setContents(doubled);

            require(PlannerAccess.prepare(order, recipe, snapshot(inventory), 0).isEmpty() &&
                    PlannerAccess.prepare(order, recipe, snapshot(inventory), 1).isEmpty(),
                    "Invalid or too-small inventory stack capacity admitted");
            require(PlannerAccess.prepare(order, recipe, snapshot(inventory), 2).isPresent(),
                    "Valid bounded two-item stacks rejected");
            require(PlannerAccess.prepare(PlannerAccess.start(ID,
                            "slimeworks:wrong_recipe", 3, 7), recipe, snapshot(inventory), 64).isEmpty(),
                    "Unrelated work order claimed recipe inputs");
            var step = PlannerAccess.prepareStep(order, 7, true);
            var progressed = PlannerAccess.confirmStep(PlannerAccess.pending(step), step, 7);
            require(PlannerAccess.prepare(progressed, recipe,
                            snapshot(inventory), 64).isEmpty() &&
                    PlannerAccess.prepare(PlannerAccess.pending(step), recipe,
                            snapshot(inventory), 64).isEmpty(),
                    "Started or pending powered work reserved ingredients twice");

            // Exercise the existing real Paper local transaction only in this
            // disposable fixture. No gameplay integration or energy accounting.
            var fresh = PlannerAccess.prepare(order, recipe,
                    snapshot(inventory), 64).orElseThrow();
            require(ExternalInventoryCommit.commitLocal(inventory, fresh.before(), fresh.after(),
                            logger, "CI-only powered intake") &&
                    fresh.matchesAfter(snapshot(inventory)) &&
                    !ExternalInventoryCommit.commitLocal(inventory, fresh.before(), fresh.after(),
                            logger, "CI-only duplicate powered intake") &&
                    fresh.matchesAfter(snapshot(inventory)),
                    "Exact intake debit was lost, duplicated or replayed");
            require(inventory.getContents().length == 9 &&
                    fresh.output().equals(recipe.output()) &&
                    Arrays.equals(fresh.consumed(), recipe.inputs()),
                    "Intake fixture issued output or mutated the canonical recipe");

            // A separate order with one recipe's exact inputs must deplete
            // every occupied slot, rather than creating an output in a freed slot.
            inventory.setContents(recipe.inputs());
            var singleOrder = PlannerAccess.start(
                    UUID.fromString("20ff3df4-8392-49c3-9320-847db7cbf2c0"),
                    "slimeworks:" + recipe.id(), 3, 7);
            var single = PlannerAccess.prepare(singleOrder, recipe,
                    snapshot(inventory), inventory.getMaxStackSize()).orElseThrow();
            require(Arrays.stream(single.after()).allMatch(item -> item == null) &&
                    ExternalInventoryCommit.commitLocal(inventory, single.before(), single.after(),
                            logger, "CI-only exact depletion") &&
                    single.matchesAfter(snapshot(inventory)) &&
                    !ExternalInventoryCommit.commitLocal(inventory, single.before(), single.after(),
                            logger, "CI-only exact depletion replay") &&
                    single.matchesAfter(snapshot(inventory)),
                    "Exact depletion inserted an output or replayed the debit");
        } finally {
            inventory.clear();
            target.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_POWERED_INPUT_RESERVATION_PASS (exact PDC, capacity, stale debit and no replay)");
    }

    private static void deny(Object state,
                             TechnicalCraftingRecipes.Recipe recipe, Inventory inventory, String label) {
        var before = snapshot(inventory);
        require(PlannerAccess.prepare(state, recipe, before,
                inventory.getMaxStackSize()).isEmpty() &&
                Arrays.equals(before, snapshot(inventory)), label + " accepted or mutated inventory");
    }

    /**
     * The native test is a separate Paper plugin with its own class loader.
     * The production planner is deliberately package-private; Java runtime
     * packages include the defining loader, not just the package name.
     * Resolve only the exact internal methods under test from the installation
     * plugin's loader. Keep all reflective access in this CI-only fixture.
     */
    private static final class PlannerAccess {
        private static final ClassLoader OWNER = SlimeworksItems.class.getClassLoader();
        private static final Class<?> JOURNAL = owned("PoweredWorkJournal");
        private static final Class<?> STATE = owned("PoweredWorkJournal$State");
        private static final Class<?> STEP = owned("PoweredWorkJournal$StepTicket");
        private static final Class<?> RESERVATION = owned("PoweredIngredientReservation");
        private static final Class<?> PLAN = owned("PoweredIngredientReservation$Plan");

        private static Class<?> owned(String name) {
            try {
                Class<?> type = Class.forName("com.wickidcow.slimeworks." + name, false, OWNER);
                if (type.getClassLoader() != OWNER)
                    throw new AssertionError("Planner was not loaded by Slimeworks: " + name);
                return type;
            } catch (ClassNotFoundException failure) {
                throw new AssertionError("Missing installed planner: " + name, failure);
            }
        }

        private static Object call(Class<?> owner, Object receiver, String name,
                                   Class<?>[] parameters, Object... arguments) {
            try {
                var method = owner.getDeclaredMethod(name, parameters);
                if (!method.trySetAccessible())
                    throw new AssertionError("Cannot access native planner fixture method: " + name);
                return method.invoke(receiver, arguments);
            } catch (InvocationTargetException failure) {
                throw new AssertionError("Installed planner failed: " + name, failure.getCause());
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError("Installed planner signature changed: " + name, failure);
            }
        }

        static Object start(UUID id, String recipe, int steps, long energy) {
            return call(JOURNAL, null, "start",
                    new Class<?>[]{UUID.class, String.class, int.class, long.class},
                    id, recipe, steps, energy);
        }

        static Optional<PlanView> prepare(Object state, TechnicalCraftingRecipes.Recipe recipe,
                                          ItemStack[] live, int limit) {
            var result = (Optional<?>) call(RESERVATION, null, "prepare",
                    new Class<?>[]{STATE, TechnicalCraftingRecipes.Recipe.class, ItemStack[].class, int.class},
                    state, recipe, live, limit);
            return result.map(PlanView::new);
        }

        static Object prepareStep(Object state, long energy, boolean outputReady) {
            return ((Optional<?>) call(JOURNAL, null, "prepareStep",
                    new Class<?>[]{STATE, long.class, boolean.class},
                    state, energy, outputReady)).orElseThrow();
        }

        static Object pending(Object step) {
            return call(STEP, step, "pending", new Class<?>[0]);
        }

        static Object confirmStep(Object pending, Object step, long energy) {
            return call(JOURNAL, null, "confirmStep", new Class<?>[]{STATE, STEP, long.class},
                    pending, step, energy);
        }

        private record PlanView(Object plan) {
            private Object read(String name) {
                return call(PLAN, plan, name, new Class<?>[0]);
            }
            String reservationId() { return (String) read("reservationId"); }
            String recipeId() { return (String) read("recipeId"); }
            ItemStack[] before() { return (ItemStack[]) read("before"); }
            ItemStack[] after() { return (ItemStack[]) read("after"); }
            ItemStack[] consumed() { return (ItemStack[]) read("consumed"); }
            ItemStack output() { return (ItemStack) read("output"); }
            boolean matchesBefore(ItemStack[] live) {
                return (boolean) call(PLAN, plan, "matchesBefore",
                        new Class<?>[]{ItemStack[].class}, (Object) live);
            }
            boolean matchesAfter(ItemStack[] live) {
                return (boolean) call(PLAN, plan, "matchesAfter",
                        new Class<?>[]{ItemStack[].class}, (Object) live);
            }
            boolean matchesWork(Object state) {
                return (boolean) call(PLAN, plan, "matchesWork", new Class<?>[]{STATE}, state);
            }
        }
    }

    private static ItemStack[] doubleInputs(ItemStack[] required) {
        var result = snapshot(required);
        for (var item : result) if (item != null) {
            require(item.getAmount() * 2 <= item.getMaxStackSize(), "Test ingredient cannot be doubled");
            item.setAmount(item.getAmount() * 2);
        }
        return result;
    }

    private static ItemStack[] snapshot(ItemStack[] items) {
        return Arrays.stream(items).map(item -> item == null ? null : item.clone())
                .toArray(ItemStack[]::new);
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return snapshot(inventory.getContents());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
