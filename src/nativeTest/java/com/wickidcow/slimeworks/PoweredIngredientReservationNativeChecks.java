package com.wickidcow.slimeworks;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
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
        var order = PoweredWorkJournal.start(ID, "slimeworks:" + recipe.id(), 3, 7);
        // Keep the disposable fixture above the natural terrain.
        var target = world.getBlockAt(93, world.getMaxHeight() - 25, 109);
        require(target.getType().isAir(), "Powered intake fixture must not replace world blocks");
        target.setType(Material.DISPENSER, false);
        Inventory inventory = ((Dispenser) target.getState()).getInventory();

        try {
            ItemStack[] doubled = doubleInputs(recipe.inputs());
            inventory.setContents(doubled);
            ItemStack[] before = snapshot(inventory);
            var plan = PoweredIngredientReservation.prepare(order, recipe, before,
                    inventory.getMaxStackSize()).orElseThrow(
                    () -> new AssertionError("Exact authentic shaped input reservation failed"));
            require(plan.matchesWork(order) &&
                    !plan.matchesWork(PoweredWorkJournal.start(ID,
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

            require(PoweredIngredientReservation.prepare(order, recipe, snapshot(inventory), 0).isEmpty() &&
                    PoweredIngredientReservation.prepare(order, recipe, snapshot(inventory), 1).isEmpty(),
                    "Invalid or too-small inventory stack capacity admitted");
            require(PoweredIngredientReservation.prepare(order, recipe, snapshot(inventory), 2).isPresent(),
                    "Valid bounded two-item stacks rejected");
            require(PoweredIngredientReservation.prepare(PoweredWorkJournal.start(ID,
                            "slimeworks:wrong_recipe", 3, 7), recipe, snapshot(inventory), 64).isEmpty(),
                    "Unrelated work order claimed recipe inputs");
            var step = PoweredWorkJournal.prepareStep(order, 7, true).orElseThrow();
            var progressed = PoweredWorkJournal.confirmStep(step.pending(), step, 7);
            require(PoweredIngredientReservation.prepare(progressed, recipe,
                            snapshot(inventory), 64).isEmpty() &&
                    PoweredIngredientReservation.prepare(step.pending(), recipe,
                            snapshot(inventory), 64).isEmpty(),
                    "Started or pending powered work reserved ingredients twice");

            // Exercise the existing real Paper local transaction only in this
            // disposable fixture. No gameplay integration or energy accounting.
            var fresh = PoweredIngredientReservation.prepare(order, recipe,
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
        } finally {
            inventory.clear();
            target.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_POWERED_INPUT_RESERVATION_PASS (exact PDC, capacity, stale debit and no replay)");
    }

    private static void deny(PoweredWorkJournal.State state,
                             TechnicalCraftingRecipes.Recipe recipe, Inventory inventory, String label) {
        var before = snapshot(inventory);
        require(PoweredIngredientReservation.prepare(state, recipe, before,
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

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
