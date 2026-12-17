package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CoreComponentRecipes;
import com.wickidcow.slimeworks.ExternalInventoryCommit;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Test-only real Paper dispenser fixture; never packaged in the installation
 * JAR. Does not create a power consumer, schedule a task or deliver machine
 * output. It proves bounded intake preflight and local debit compatibility.
 */
final class PoweredIngredientReservationNativeChecks {
    private static final UUID ID = UUID.fromString("6c4ba18b-8174-4f46-a3ac-4245e5ed1f20");
    private static final Class<?> JOURNAL = ProductionInternals.type("PoweredWorkJournal");
    private static final Class<?> STATE = ProductionInternals.type("PoweredWorkJournal$State");
    private static final Class<?> STEP = ProductionInternals.type("PoweredWorkJournal$StepTicket");
    private static final Class<?> RESERVATION = ProductionInternals.type("PoweredIngredientReservation");
    private static final Class<?> PLAN = ProductionInternals.type("PoweredIngredientReservation$Plan");

    private PoweredIngredientReservationNativeChecks() {}

    static void run(World world, SlimeworksItems items, Logger logger) {
        var recipe = CoreComponentRecipes.electrical(items).stream()
                .filter(entry -> entry.id().equals("craft_battery")).findFirst().orElseThrow();
        var order = startWork(ID, "slimeworks:" + recipe.id(), 3, 7);
        // Keep the disposable fixture above the natural terrain.
        var target = world.getBlockAt(93, world.getMaxHeight() - 25, 109);
        require(target.getType().isAir(), "Powered intake fixture must not replace world blocks");
        target.setType(Material.DISPENSER, false);
        Inventory inventory = ((Dispenser) target.getState()).getInventory();

        try {
            ItemStack[] doubled = doubleInputs(recipe.inputs());
            inventory.setContents(doubled);
            ItemStack[] before = snapshot(inventory);
            var plan = prepare(order, recipe, before,
                    inventory.getMaxStackSize()).orElseThrow(
                    () -> new AssertionError("Exact authentic shaped input reservation failed"));
            require(plan.matchesWork(order) &&
                    !plan.matchesWork(startWork(ID,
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
            var leakedAfter = plan.after();
            leakedAfter[3].setAmount(41);
            var leakedOutput = plan.output();
            leakedOutput.setAmount(10);
            var leakedSpent = plan.consumed();
            leakedSpent[3].setAmount(42);
            require(plan.matchesBefore(before) && plan.output().equals(recipe.output()) &&
                    plan.consumed()[3].equals(recipe.inputs()[3]) &&
                    plan.matchesAfter(after),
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

            // Malformed source arrays are checked directly; an Inventory may
            // normalize air/zero stacks or reject the wrong array length itself.
            require(prepare(order, recipe, null, 64).isEmpty() &&
                    prepare(order, recipe, new ItemStack[8], 64).isEmpty() &&
                    prepare(order, recipe, new ItemStack[10], 64).isEmpty(),
                    "Malformed source shape admitted");
            var missing = recipe.inputs();
            missing[3] = null;
            require(prepare(order, recipe, missing, 64).isEmpty(),
                    "Missing required ingredient admitted");
            var overstacked = recipe.inputs();
            overstacked[3].setAmount(overstacked[3].getMaxStackSize() + 1);
            require(prepare(order, recipe, overstacked, 128).isEmpty(),
                    "Oversized native ingredient admitted");

            // Input capacity is independent from output capacity. Wire consumes
            // one item per input slot but proposes eight items for its output.
            var wire = CoreComponentRecipes.electrical(items).stream()
                    .filter(entry -> entry.id().equals("craft_copper_wire")).findFirst().orElseThrow();
            var wirePlan = prepare(startWork(ID, "slimeworks:" + wire.id(), 3, 7),
                    wire, wire.inputs(), 1).orElseThrow();
            require(wirePlan.output().getAmount() == 8,
                    "Source inventory limit incorrectly applied to proposed output");

            require(prepare(order, recipe, snapshot(inventory), 0).isEmpty() &&
                    prepare(order, recipe, snapshot(inventory), 1).isEmpty(),
                    "Invalid or too-small inventory stack capacity admitted");
            require(prepare(order, recipe, snapshot(inventory), 2).isPresent(),
                    "Valid bounded two-item stacks rejected");
            require(prepare(startWork(ID,
                            "slimeworks:wrong_recipe", 3, 7), recipe, snapshot(inventory), 64).isEmpty(),
                    "Unrelated work order claimed recipe inputs");
            var step = prepareStep(order, 7, true).orElseThrow();
            var progressed = confirmStep(pending(step), step, 7);
            require(prepare(progressed, recipe,
                            snapshot(inventory), 64).isEmpty() &&
                    prepare(pending(step), recipe,
                            snapshot(inventory), 64).isEmpty(),
                    "Started or pending powered work reserved ingredients twice");

            // Exercise the existing real Paper local transaction only in this
            // disposable fixture. No gameplay integration or energy accounting.
            var fresh = prepare(order, recipe,
                    snapshot(inventory), 64).orElseThrow();
            require(ExternalInventoryCommit.commitLocal(inventory, fresh.before(), fresh.after(),
                            logger, "CI-only powered intake") &&
                    fresh.matchesAfter(snapshot(inventory)) &&
                    !ExternalInventoryCommit.commitLocal(inventory, fresh.before(), fresh.after(),
                            logger, "CI-only duplicate powered intake") &&
                    fresh.matchesAfter(snapshot(inventory)),
                    "Exact debit or immediate stale-repeat rejection failed");
            require(inventory.getContents().length == 9 &&
                    fresh.output().equals(recipe.output()) &&
                    Arrays.equals(fresh.consumed(), recipe.inputs()),
                    "Intake fixture issued output or mutated the canonical recipe");

            // Snapshot equality is not a one-shot reservation claim: refilling
            // the original contents matches again. Do not debit that old plan.
            // Real gameplay requires durable machine ownership and CAS.
            inventory.setContents(fresh.before());
            require(fresh.matchesBefore(snapshot(inventory)),
                    "Read-only snapshot matcher unexpectedly tracks transaction ownership");

            // Exact quantities exhaust all occupied cells without leaving a
            // zero-amount stack or putting the proposed output in the source.
            inventory.setContents(recipe.inputs());
            var exactOrder = startWork(UUID.fromString("20ff3df4-8392-49c3-9320-847db7cbf2c0"),
                    "slimeworks:" + recipe.id(), 3, 7);
            var exact = prepare(exactOrder, recipe, snapshot(inventory), 64).orElseThrow();
            require(Arrays.stream(exact.after()).allMatch(stack -> stack == null) &&
                    ExternalInventoryCommit.commitLocal(inventory, exact.before(), exact.after(),
                            logger, "CI-only exact powered intake") && inventory.isEmpty() &&
                    !ExternalInventoryCommit.commitLocal(inventory, exact.before(), exact.after(),
                            logger, "CI-only stale exact powered intake") && inventory.isEmpty(),
                    "Exact ingredient exhaustion or immediate stale-repeat rejection failed");
        } finally {
            inventory.clear();
            target.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_POWERED_INPUT_RESERVATION_PASS (production classes, exact PDC, capacity, exhaustion and immediate stale repeat)");
    }

    private static void deny(Object state,
                             TechnicalCraftingRecipes.Recipe recipe, Inventory inventory, String label) {
        var before = snapshot(inventory);
        require(prepare(state, recipe, before,
                inventory.getMaxStackSize()).isEmpty() &&
                Arrays.equals(before, snapshot(inventory)), label + " accepted or mutated inventory");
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


    private static Object startWork(UUID id, String recipe, int totalSteps, long energyPerStep) {
        return ProductionInternals.invokeStatic(JOURNAL, "start",
                new Class<?>[]{UUID.class, String.class, int.class, long.class},
                id, recipe, totalSteps, energyPerStep);
    }

    private static Optional<?> prepareStep(Object state, long energy, boolean outputReady) {
        return (Optional<?>) ProductionInternals.invokeStatic(JOURNAL, "prepareStep",
                new Class<?>[]{STATE, long.class, boolean.class}, state, energy, outputReady);
    }

    private static Object pending(Object step) {
        return ProductionInternals.invoke(step, "pending", new Class<?>[0]);
    }

    private static Object confirmStep(Object state, Object step, long debit) {
        return ProductionInternals.invokeStatic(JOURNAL, "confirmStep",
                new Class<?>[]{STATE, STEP, long.class}, state, step, debit);
    }

    private static Optional<Plan> prepare(Object state, TechnicalCraftingRecipes.Recipe recipe,
                                          ItemStack[] live, int limit) {
        var result = (Optional<?>) ProductionInternals.invokeStatic(RESERVATION, "prepare",
                new Class<?>[]{STATE, TechnicalCraftingRecipes.Recipe.class, ItemStack[].class, int.class},
                state, recipe, live, limit);
        return result.map(Plan::new);
    }

    /** Typed test views only; each operation invokes the actual installed plan. */
    private record Plan(Object value) {
        private Plan {
            require(value.getClass() == PLAN, "Unexpected production reservation plan");
        }
        String reservationId() { return (String) read("reservationId"); }
        String recipeId() { return (String) read("recipeId"); }
        ItemStack[] before() { return (ItemStack[]) read("before"); }
        ItemStack[] after() { return (ItemStack[]) read("after"); }
        ItemStack[] consumed() { return (ItemStack[]) read("consumed"); }
        ItemStack output() { return (ItemStack) read("output"); }
        boolean matchesBefore(ItemStack[] live) { return matches("matchesBefore", live); }
        boolean matchesAfter(ItemStack[] live) { return matches("matchesAfter", live); }
        boolean matchesWork(Object state) {
            return (boolean) ProductionInternals.invoke(value, "matchesWork", new Class<?>[]{STATE}, state);
        }
        private Object read(String method) {
            return ProductionInternals.invoke(value, method, new Class<?>[0]);
        }
        private boolean matches(String method, ItemStack[] live) {
            return (boolean) ProductionInternals.invoke(value, method,
                    new Class<?>[]{ItemStack[].class}, (Object) live);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
