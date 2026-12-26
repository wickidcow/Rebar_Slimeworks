package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CoreComponentRecipes;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/** Data-only recovery evidence in the existing two-JVM native smoke; no powered gameplay. */
final class PoweredRecoveryNativeChecks {
    private static final Class<?> RECORD = ProductionInternals.type("PoweredRecoveryRecord");
    private static final Class<?> OWNER = ProductionInternals.type("PoweredRecoveryRecord$Owner");
    private static final Class<?> JOURNAL = ProductionInternals.type("PoweredWorkJournal");
    private static final Class<?> STATE = ProductionInternals.type("PoweredWorkJournal$State");
    private static final Class<?> STEP = ProductionInternals.type("PoweredWorkJournal$StepTicket");
    private static final Class<?> INTAKE = ProductionInternals.type("PoweredIngredientReservation");
    private static final Class<?> PLAN = ProductionInternals.type("PoweredIngredientReservation$Plan");
    private static final UUID INSTALLATION = UUID.fromString("4d7e2320-3757-4820-a8b6-75ac44f74f00");
    private static final UUID WORK_ID = UUID.fromString("1fb07eb2-fd02-4179-869b-654f7ac89c78");
    private static final NamespacedKey INITIAL = key("powered_recovery_initial_v1");
    private static final NamespacedKey PENDING = key("powered_recovery_pending_v1");

    private PoweredRecoveryNativeChecks() {}

    static void stage(World world, SlimeworksItems items, Logger logger) {
        Block block = target(world);
        var data = block.getChunk().getPersistentDataContainer();
        require(block.getType().isAir() && !data.has(INITIAL) && !data.has(PENDING),
                "Recovery fixture must not replace blocks or existing evidence");
        block.setType(Material.DISPENSER, false);
        Inventory inventory = ((Dispenser) block.getState()).getInventory();
        var recipe = battery(items);
        inventory.setContents(doubled(recipe.inputs()));
        var before = snapshot(inventory);
        var owner = owner(world.getUID(), block.getX(), block.getY(), block.getZ(), INSTALLATION);
        var work = start(recipe);
        var plan = prepare(work, recipe, before, inventory.getMaxStackSize());
        var record = capture(owner, work, plan, inventory.getMaxStackSize());
        byte[] encoded = encode(record);
        // Rebuild templates rather than reusing the original Recipe instance.
        var restored = decode(encoded, owner, battery(items));
        require(work.equals(read(restored, "work")) && owner.equals(read(restored, "owner")) &&
                ((int) read(restored, "sourceStackLimit")) == inventory.getMaxStackSize() &&
                Arrays.equals(encoded, encode(restored)),
                "Stable recovery evidence did not round-trip exactly");
        require(Arrays.equals(before, stacks(restored, "before")) &&
                Arrays.equals(recipe.inputs(), stacks(restored, "consumed")) &&
                recipe.output().equals(read(restored, "output")),
                "Recovery changed exact recipe, quantities or source evidence");

        byte[] callerBuffer = encoded.clone();
        var detached = decode(callerBuffer, owner, recipe);
        callerBuffer[0] ^= 1;
        stacks(detached, "before")[3].setAmount(41);
        stacks(detached, "after")[3].setAmount(42);
        stacks(detached, "consumed")[3].setAmount(43);
        ((ItemStack) read(detached, "output")).setAmount(2);
        byte[] escaped = encode(detached);
        escaped[0] ^= 1;
        require(Arrays.equals(encoded, encode(detached)), "Mutable recovery evidence escaped");

        var longest = new TechnicalCraftingRecipes.Recipe("a".repeat(96), recipe.title(),
                recipe.grid(), recipe.output());
        var longestWork = start(longest);
        byte[] boundary = encode(capture(owner, longestWork,
                prepare(longestWork, longest, before, inventory.getMaxStackSize()), inventory.getMaxStackSize()));
        require(Arrays.equals(boundary, encode(decode(boundary, owner, longest))),
                "Longest valid journal recipe ID did not round-trip");

        var wrongCost = ProductionInternals.invokeStatic(JOURNAL, "start",
                new Class<?>[]{UUID.class, String.class, int.class, long.class},
                WORK_ID, "slimeworks:" + recipe.id(), 3, 8L);
        refuseCapture(owner, wrongCost, plan, inventory.getMaxStackSize(), "Changed work cost");
        refuseCapture(owner, work, plan, 0, "Invalid source capacity");
        refuseCapture(owner, work, plan, 1, "Source capacity below reserved quantities");
        verifyRefusals(encoded, owner, recipe, block);
        var step = prepareStep(work);
        var pending = read(step, "pending");
        byte[] uncertain = encode(capture(owner, pending, plan, inventory.getMaxStackSize()));
        requireQuarantined(uncertain, owner, recipe, 0);

        // Simulate only the pure protocol, not real energy debit or item credit.
        Object complete = work;
        for (int i = 0; i < 3; i++) {
            var next = prepareStep(complete);
            complete = ProductionInternals.invokeStatic(JOURNAL, "confirmStep",
                    new Class<?>[]{STATE, STEP, long.class}, read(next, "pending"), next, 7L);
        }
        var delivery = ((Optional<?>) ProductionInternals.invokeStatic(JOURNAL, "prepareDelivery",
                new Class<?>[]{STATE, boolean.class}, complete, true)).orElseThrow();
        requireQuarantined(encode(capture(owner, read(delivery, "pending"), plan,
                inventory.getMaxStackSize())), owner, recipe, 3);
        require(Arrays.equals(before, snapshot(inventory)),
                "Capturing, restoring or refusing evidence changed the source inventory");

        data.set(INITIAL, PersistentDataType.BYTE_ARRAY, encoded);
        data.set(PENDING, PersistentDataType.BYTE_ARRAY, uncertain);
        refuseSaved(data, INITIAL, owner(world.getUID(), block.getX(), block.getY(), block.getZ(),
                WORK_ID), recipe, inventory);
        require(Arrays.equals(encoded, saved(data, INITIAL)) &&
                Arrays.equals(uncertain, saved(data, PENDING)),
                "Staged recovery evidence changed");
        // Leave source and only these two chunk keys for the existing orderly restart.
        logger.info("SLIMEWORKS_NATIVE_POWERED_RECOVERY_STAGED (bounded evidence, refusals and pending quarantine)");
    }

    static void verifyRestart(World world, SlimeworksItems items, Logger logger) {
        Block block = target(world);
        require(block.getType() == Material.DISPENSER, "Recovery source did not survive restart");
        Inventory inventory = ((Dispenser) block.getState()).getInventory();
        var data = block.getChunk().getPersistentDataContainer();
        byte[] initial = saved(data, INITIAL), uncertain = saved(data, PENDING);
        var recipe = battery(items); // Fresh authoritative catalog in the second JVM.
        var owner = owner(world.getUID(), block.getX(), block.getY(), block.getZ(), INSTALLATION);
        var before = snapshot(inventory);
        require(Arrays.equals(before, doubled(recipe.inputs())),
                "Restart changed the staged ingredients or credited an output");
        var restored = decode(initial, owner, recipe);
        require(start(recipe).equals(read(restored, "work")) &&
                Arrays.equals(before, stacks(restored, "before")) &&
                Arrays.equals(initial, encode(restored)),
                "Saved initial evidence did not match the fresh runtime/catalog");
        requireQuarantined(uncertain, owner, recipe, 0);
        refuseSaved(data, INITIAL, owner(world.getUID(), block.getX() + 1,
                block.getY(), block.getZ(), INSTALLATION), recipe, inventory);
        refuseSaved(data, INITIAL, owner, changedOutput(recipe), inventory);
        require(Arrays.equals(initial, saved(data, INITIAL)) &&
                Arrays.equals(uncertain, saved(data, PENDING)) &&
                Arrays.equals(before, snapshot(inventory)),
                "Restart recovery replaced evidence, resumed work or changed items");

        // Cleanup only after every assertion succeeds; failures retain raw evidence.
        data.remove(INITIAL);
        data.remove(PENDING);
        inventory.clear();
        block.setType(Material.AIR, false);
        logger.info("SLIMEWORKS_NATIVE_POWERED_RECOVERY_RESTART_PASS (saved chunk PDC, fresh catalog, no item side effects)");
    }

    private static void verifyRefusals(byte[] encoded, Object owner,
                                       TechnicalCraftingRecipes.Recipe recipe, Block block) {
        refuse(null, owner, recipe, "Null record");
        refuse(new byte[32], owner, recipe, "Missing body");
        refuse(new byte[1024 * 1024 + 1], owner, recipe, "Oversized record");
        var corrupt = encoded.clone();
        corrupt[24] ^= 1;
        refuse(corrupt, owner, recipe, "Checksum mismatch");
        refuse(withInt(encoded, 0, 0), owner, recipe, "Unknown magic");
        refuse(withInt(encoded, 4, 2), owner, recipe, "Future record schema");
        refuse(withInt(encoded, 52, 0), owner, recipe, "Invalid source capacity");
        refuse(withInt(encoded, 56, 2), owner, recipe, "Future work schema");
        var nonAscii = body(encoded);
        nonAscii[78] = (byte) 0x80;
        refuse(framed(nonAscii), owner, recipe, "Non-ASCII recipe identity");
        var textLength = body(encoded);
        ByteBuffer.wrap(textLength).putShort(76, (short) 0xffff);
        refuse(framed(textLength), owner, recipe, "Oversized text length");
        int[] empty = slotOffsets(encoded, 0), filled = slotOffsets(encoded, 3);
        refuse(withInt(encoded, filled[0], -1), owner, recipe, "Negative item length");
        refuse(withInt(encoded, filled[0], 64 * 1024 + 1), owner, recipe, "Oversized item evidence");
        var alteredEvidence = body(encoded);
        alteredEvidence[filled[0] + 4] ^= (byte) 0xff;
        refuse(framed(alteredEvidence), owner, recipe, "Altered opaque item evidence");
        refuse(withInt(encoded, filled[1], 0), owner, recipe, "Missing consumed quantity");
        refuse(withInt(encoded, filled[1], 65), owner, recipe, "Overstacked saved input");
        refuse(withInt(encoded, filled[2], -1), owner, recipe, "Negative remainder");
        refuse(withInt(encoded, filled[2], 2), owner, recipe, "Nonconserving remainder");
        refuse(withInt(encoded, empty[1], 1), owner, recipe, "Item in required-empty cell");
        refuse(framed(Arrays.copyOf(body(encoded), filled[0] + 5)), owner, recipe, "Truncated item evidence");
        refuse(framed(Arrays.copyOf(body(encoded), body(encoded).length + 1)),
                owner, recipe, "Trailing body data");
        UUID world = block.getWorld().getUID();
        for (Object wrongOwner : new Object[]{
                owner(WORK_ID, block.getX(), block.getY(), block.getZ(), INSTALLATION),
                owner(world, block.getX() + 1, block.getY(), block.getZ(), INSTALLATION),
                owner(world, block.getX(), block.getY() + 1, block.getZ(), INSTALLATION),
                owner(world, block.getX(), block.getY(), block.getZ() + 1, INSTALLATION),
                owner(world, block.getX(), block.getY(), block.getZ(), WORK_ID)})
            refuse(encoded, wrongOwner, recipe, "Different machine ownership");
        var ingredients = recipe.grid();
        var changed = ingredients[3].stack();
        changed.setAmount(2);
        ingredients[3] = new TechnicalCraftingRecipes.Ingredient(ingredients[3].id(), changed);
        refuse(encoded, owner, new TechnicalCraftingRecipes.Recipe(recipe.id(),
                recipe.title(), ingredients, recipe.output()), "Changed canonical input");
        refuse(encoded, owner, changedOutput(recipe), "Changed canonical output");
        refuse(encoded, owner, new TechnicalCraftingRecipes.Recipe("other_recipe",
                recipe.title(), recipe.grid(), recipe.output()), "Changed canonical recipe ID");
    }

    private static void refuseSaved(PersistentDataContainer data, NamespacedKey key, Object owner,
                                    TechnicalCraftingRecipes.Recipe recipe, Inventory inventory) {
        byte[] original = saved(data, key);
        var before = snapshot(inventory);
        refuse(original, owner, recipe, "Persisted evidence refusal");
        require(Arrays.equals(original, saved(data, key)) && Arrays.equals(before, snapshot(inventory)),
                "Refused saved evidence was removed, replaced or changed inventory");
    }

    private static void refuse(byte[] bytes, Object owner, TechnicalCraftingRecipes.Recipe recipe, String label) {
        byte[] original = bytes == null ? null : bytes.clone();
        try {
            decode(bytes, owner, recipe);
        } catch (IllegalArgumentException expected) {
            require(Arrays.equals(original, bytes), label + " modified caller evidence");
            return;
        }
        throw new AssertionError(label + " was accepted");
    }

    private static void refuseCapture(Object owner, Object work, Object plan, int limit, String label) {
        try {
            capture(owner, work, plan, limit);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(label + " was accepted for capture");
    }

    /** Locate v1 framing fields to mutate semantics while keeping a valid checksum. */
    private static int[] slotOffsets(byte[] encoded, int slot) {
        var buffer = ByteBuffer.wrap(body(encoded));
        buffer.position(76);
        int recipeLength = Short.toUnsignedInt(buffer.getShort());
        buffer.position(buffer.position() + recipeLength + 24);
        int phaseLength = Short.toUnsignedInt(buffer.getShort());
        buffer.position(buffer.position() + phaseLength);
        for (int i = 0; i <= slot; i++) {
            int evidence = buffer.position();
            int length = buffer.getInt();
            buffer.position(buffer.position() + length);
            int before = buffer.position(), after = before + 4;
            if (i == slot) return new int[]{evidence, before, after};
            buffer.position(after + 4);
        }
        throw new AssertionError("Invalid fixture slot");
    }

    private static byte[] withInt(byte[] encoded, int offset, int value) {
        byte[] body = body(encoded);
        ByteBuffer.wrap(body).putInt(offset, value);
        return framed(body);
    }
    private static byte[] body(byte[] encoded) { return Arrays.copyOf(encoded, encoded.length - 32); }
    private static byte[] framed(byte[] body) {
        try {
            byte[] framed = Arrays.copyOf(body, body.length + 32);
            System.arraycopy(MessageDigest.getInstance("SHA-256").digest(body), 0, framed, body.length, 32);
            return framed;
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static Object owner(UUID world, int x, int y, int z, UUID installation) {
        return ProductionInternals.construct(OWNER,
                new Class<?>[]{UUID.class, int.class, int.class, int.class, UUID.class},
                world, x, y, z, installation);
    }
    private static Object start(TechnicalCraftingRecipes.Recipe recipe) {
        return ProductionInternals.invokeStatic(JOURNAL, "start",
                new Class<?>[]{UUID.class, String.class, int.class, long.class},
                WORK_ID, "slimeworks:" + recipe.id(), 3, 7L);
    }
    private static Object prepareStep(Object work) {
        return ((Optional<?>) ProductionInternals.invokeStatic(JOURNAL, "prepareStep",
                new Class<?>[]{STATE, long.class, boolean.class}, work, 7L, true)).orElseThrow();
    }
    private static Object prepare(Object work, TechnicalCraftingRecipes.Recipe recipe,
                                  ItemStack[] before, int limit) {
        return ((Optional<?>) ProductionInternals.invokeStatic(INTAKE, "prepare",
                new Class<?>[]{STATE, TechnicalCraftingRecipes.Recipe.class, ItemStack[].class, int.class},
                work, recipe, before, limit)).orElseThrow();
    }
    private static Object capture(Object owner, Object work, Object plan, int limit) {
        return ProductionInternals.invokeStatic(RECORD, "capture",
                new Class<?>[]{OWNER, STATE, PLAN, int.class}, owner, work, plan, limit);
    }
    private static Object decode(byte[] bytes, Object owner, TechnicalCraftingRecipes.Recipe recipe) {
        return ProductionInternals.invokeStatic(RECORD, "decode",
                new Class<?>[]{byte[].class, OWNER, TechnicalCraftingRecipes.Recipe.class}, bytes, owner, recipe);
    }
    private static Object read(Object target, String name) {
        return ProductionInternals.invoke(target, name, new Class<?>[0]);
    }
    private static byte[] encode(Object record) { return (byte[]) read(record, "encode"); }
    private static ItemStack[] stacks(Object record, String name) { return (ItemStack[]) read(record, name); }
    private static void requireQuarantined(byte[] pending, Object owner,
                                           TechnicalCraftingRecipes.Recipe recipe, int completed) {
        var record = decode(pending, owner, recipe);
        var work = read(record, "work");
        require(read(work, "phase").toString().equals("QUARANTINED") &&
                ((int) read(read(work, "cycle"), "completedSteps")) == completed,
                "Uncertain record restored active work or changed progress");
        byte[] normalized = encode(record);
        require(!Arrays.equals(pending, normalized) &&
                Arrays.equals(normalized, encode(decode(normalized, owner, recipe))),
                "Pending normalization was lost or quarantined evidence was not stable");
    }
    private static NamespacedKey key(String value) { return new NamespacedKey("slimeworksnativechecks", value); }
    private static Block target(World world) { return world.getBlockAt(93, world.getMaxHeight() - 25, 125); }
    private static TechnicalCraftingRecipes.Recipe battery(SlimeworksItems items) {
        return CoreComponentRecipes.electrical(items).stream()
                .filter(recipe -> recipe.id().equals("craft_battery")).findFirst().orElseThrow();
    }
    private static TechnicalCraftingRecipes.Recipe changedOutput(TechnicalCraftingRecipes.Recipe recipe) {
        var output = recipe.output();
        output.setAmount(2);
        return new TechnicalCraftingRecipes.Recipe(recipe.id(), recipe.title(), recipe.grid(), output);
    }
    private static byte[] saved(PersistentDataContainer data, NamespacedKey key) {
        byte[] bytes = data.get(key, PersistentDataType.BYTE_ARRAY);
        require(bytes != null, "Missing saved recovery record: " + key);
        return bytes;
    }
    private static ItemStack[] doubled(ItemStack[] inputs) {
        for (var stack : inputs) if (stack != null) stack.setAmount(stack.getAmount() * 2);
        return inputs;
    }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(stack -> stack == null ? null : stack.clone())
                .toArray(ItemStack[]::new);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
