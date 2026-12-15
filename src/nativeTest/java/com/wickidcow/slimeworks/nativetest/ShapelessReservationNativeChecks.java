package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SingleInputMachine;
import com.wickidcow.slimeworks.SingleInputMachine.Requirement;
import com.wickidcow.slimeworks.SlimeworksItems;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/**
 * Native actual-Paper nine-slot shapeless reservation regression.
 * All tests are isolated Dispensers; no recipe or tick task is registered.
 */
final class ShapelessReservationNativeChecks {
    private ShapelessReservationNativeChecks() {}

    private static final Requirement METAL = new Requirement(stack ->
            stack.getType() == Material.IRON_INGOT || stack.getType() == Material.GOLD_INGOT, 3);
    private static final Requirement IRON = new Requirement(stack ->
            stack.getType() == Material.IRON_INGOT, 2);

    static void run(World world, SlimeworksItems items, Logger logger) {
        Block source = world.getBlockAt(93, world.getMaxHeight() - 25, 150);
        require(source.getType().isAir(), "Shapeless fixture would replace a preexisting block");
        source.setType(Material.DISPENSER, false);
        var inv = ((Dispenser) source.getState()).getInventory();
        try {
            // Overlap requires reallocating previously matched IRON to GOLD.
            // Old greedy strategy rejected a valid two-input transaction.
            inv.setItem(0, ItemStack.of(Material.IRON_INGOT, 2));
            inv.setItem(1, ItemStack.of(Material.GOLD_INGOT, 3));
            ItemStack[] before = snapshot(inv.getContents());
            require(SingleInputMachine.hasIngredients(before, List.of(METAL, IRON)) &&
                    Arrays.equals(before, snapshot(inv.getContents())),
                    "Read-only overlapping reservation rejected a valid iron/gold partition");
            require(SingleInputMachine.processIngredients(source, List.of(METAL, IRON),
                            ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.CRAFTED &&
                    ItemStack.of(Material.DIAMOND).equals(inv.getItem(0)) &&
                    inv.getItem(1) == null,
                    "Overlap reassignment did not conserve exact five input items");

            // Positive bounded remainder: 3 iron + 3 gold fund 2 iron and
            // 3 interchangeable metals, leaving exactly one gold item.
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.IRON_INGOT, 3));
            inv.setItem(1, ItemStack.of(Material.GOLD_INGOT, 3));
            require(SingleInputMachine.processIngredients(source, List.of(METAL, IRON),
                            ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.CRAFTED &&
                    ItemStack.of(Material.DIAMOND).equals(inv.getItem(0)) &&
                    ItemStack.of(Material.GOLD_INGOT).equals(inv.getItem(1)),
                    "Overlapping recipe changed quantities or returned the wrong remainder");

            // A sufficient overall item count is not proof that the rare
            // ingredient has enough matches. No partial debit is permitted.
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.IRON_INGOT));
            inv.setItem(1, ItemStack.of(Material.GOLD_INGOT, 4));
            before = snapshot(inv.getContents());
            require(!SingleInputMachine.hasIngredients(before, List.of(METAL, IRON)) &&
                    SingleInputMachine.processIngredients(source, List.of(METAL, IRON),
                            ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(inv.getContents())),
                    "Infeasible exact metal allocation debited source inventory");

            // Disjoint multi-input recipes can reserve directly in slot
            // order. Count predicates on the read-only snapshot; no slot
            // may be classified twice for the same requirement.
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.IRON_INGOT, 2));
            inv.setItem(2, ItemStack.of(Material.GOLD_INGOT, 4));
            inv.setItem(5, ItemStack.of(Material.IRON_INGOT, 3));
            inv.setItem(8, ItemStack.of(Material.DIRT, 64));
            before = snapshot(inv.getContents());
            int[] calls = {0, 0};
            Requirement exactIron = new Requirement(stack -> {
                calls[0]++;
                return stack.getType() == Material.IRON_INGOT;
            }, 3);
            Requirement exactGold = new Requirement(stack -> {
                calls[1]++;
                return stack.getType() == Material.GOLD_INGOT;
            }, 2);
            var disjoint = List.of(exactIron, exactGold);
            require(SingleInputMachine.hasIngredients(before, disjoint) &&
                    calls[0] == 4 && calls[1] == 4 &&
                    Arrays.equals(before, snapshot(inv.getContents())),
                    "Disjoint reservation repeated classification or changed the snapshot");
            require(SingleInputMachine.processIngredients(source, disjoint,
                            ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.CRAFTED &&
                    ItemStack.of(Material.DIAMOND).equals(inv.getItem(0)) &&
                    ItemStack.of(Material.GOLD_INGOT, 2).equals(inv.getItem(2)) &&
                    ItemStack.of(Material.IRON_INGOT, 2).equals(inv.getItem(5)) &&
                    ItemStack.of(Material.DIRT, 64).equals(inv.getItem(8)),
                    "Disjoint direct reservation changed slot order or exact quantities");

            // Each requirement has enough matching supply individually,
            // but they share the same three iron and unrelated dirt cannot
            // fund their combined five-item demand.
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.IRON_INGOT, 3));
            inv.setItem(8, ItemStack.of(Material.DIRT, 64));
            before = snapshot(inv.getContents());
            require(!SingleInputMachine.hasIngredients(before, List.of(METAL, IRON)) &&
                    SingleInputMachine.processIngredients(source, List.of(METAL, IRON),
                            ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.INPUT_MISSING &&
                    Arrays.equals(before, snapshot(inv.getContents())),
                    "Overlapping requirements counted shared supply twice");

            // The common one-requirement path must still consume precisely
            // the declared amount across stacks without scanning a registry.
            inv.clear();
            inv.setItem(0, ItemStack.of(Material.COBBLESTONE, 4));
            inv.setItem(1, ItemStack.of(Material.COBBLESTONE, 4));
            Requirement cobble = new Requirement(stack ->
                    stack.isSimilar(ItemStack.of(Material.COBBLESTONE)), 6);
            require(SingleInputMachine.processIngredients(source, List.of(cobble),
                            ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.CRAFTED &&
                    inv.getItem(0).equals(ItemStack.of(Material.DIAMOND)) &&
                    inv.getItem(1).equals(ItemStack.of(Material.COBBLESTONE, 2)),
                    "One-input fast path failed exact split-stack consumption");

            // Bound at nine requirements, nine slots, and 576 matching
            // vanilla items. Exceeding those bounds is rejected read-only.
            var nine = new ItemStack[9];
            Arrays.fill(nine, ItemStack.of(Material.STONE, 64));
            var maximum = java.util.stream.IntStream.range(0, 9)
                    .mapToObj(i -> new Requirement(stack -> stack.getType() == Material.STONE, 64))
                    .toList();
            require(SingleInputMachine.hasIngredients(nine, maximum) &&
                    !SingleInputMachine.hasIngredients(nine,
                            java.util.stream.IntStream.range(0, 10)
                                    .mapToObj(i -> new Requirement(stack ->
                                            stack.getType() == Material.STONE, 64)).toList()),
                    "Shapeless allocation did not enforce fixed max graph dimensions");
            var insufficient = nine.clone();
            insufficient[0] = ItemStack.of(Material.STONE, 63);
            require(!SingleInputMachine.hasIngredients(insufficient, maximum),
                    "More than 575 available items were conjured into 576 reservations");
            var invalid = nine.clone();
            invalid[0] = ItemStack.of(Material.STONE, 65);
            require(!SingleInputMachine.hasIngredients(invalid, maximum) &&
                    !SingleInputMachine.hasIngredients(new ItemStack[8], maximum) &&
                    !SingleInputMachine.hasIngredients(null, maximum),
                    "Malformed source stacks or shape were admitted");

            // Native identity is still governed by the caller's predicate,
            // and a vanilla head/model cannot satisfy an authentic native
            // Slimeworks component even when similar in appearance.
            ItemStack nativeCarbon = items.compressedCarbon();
            ItemStack vanillaHead = ItemStack.of(nativeCarbon.getType());
            var oneNative = new Requirement(stack -> stack.isSimilar(nativeCarbon), 1);
            var fakeGrid = new ItemStack[9];
            fakeGrid[0] = vanillaHead;
            require(!SingleInputMachine.hasIngredients(fakeGrid, List.of(oneNative)),
                    "Unregistered lookalike satisfied a native recipe requirement");
            fakeGrid[0] = nativeCarbon;
            require(SingleInputMachine.hasIngredients(fakeGrid, List.of(oneNative)),
                    "Canonical registered native component was rejected");
        } finally {
            inv.clear();
            source.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_SHAPELESS_RESERVATION_PASS (overlap reassignment, disjoint allocation, shared supply rejection, exact conservation, rare inputs, 9x9 bound, native identity)");
    }

    private static ItemStack[] snapshot(ItemStack[] contents) {
        return Arrays.stream(contents).map(i -> i == null ? null : i.clone())
                .toArray(ItemStack[]::new);
    }

    private static void require(boolean okay, String message) {
        if (!okay) throw new AssertionError(message);
    }
}
