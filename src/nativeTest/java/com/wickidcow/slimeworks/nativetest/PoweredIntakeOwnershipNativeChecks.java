package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.CoreComponentRecipes;
import com.wickidcow.slimeworks.ExternalInventoryCommit;
import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.TechnicalCraftingRecipes;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.block.TileState;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * CI-only tests of the actual installed internal classes and two real Paper
 * dispenser tile PDCs, across the existing clean two-JVM restart. No machine
 * item, power node, ticking task or client-player substitute is registered.
 */
final class PoweredIntakeOwnershipNativeChecks {
    private static final Class<?> WORK = ProductionInternals.type("PoweredWorkJournal");
    private static final Class<?> STATE = ProductionInternals.type("PoweredWorkJournal$State");
    private static final Class<?> RESERVATION = ProductionInternals.type("PoweredIngredientReservation");
    private static final Class<?> PLAN = ProductionInternals.type("PoweredIngredientReservation$Plan");
    private static final Class<?> RECOVERY = ProductionInternals.type("PoweredRecoveryRecord");
    private static final Class<?> OWNER = ProductionInternals.type("PoweredRecoveryRecord$Owner");
    private static final Class<?> LEDGER = ProductionInternals.type("PoweredIntakeOwnership");
    private static final Class<?> CLAIM = ProductionInternals.type("PoweredIntakeOwnership$Claim");
    private static final Class<?> STORE = ProductionInternals.type("PoweredTileOwnershipStore");
    private static final Class<?> OBSERVED = ProductionInternals.type("PoweredTileOwnershipStore$Observed");

    private static final UUID PENDING_MACHINE = UUID.fromString("e114e3a2-2403-4337-b14f-d736bc03eeca");
    private static final UUID ESCROW_MACHINE = UUID.fromString("3930e75e-8150-416a-a366-f23ddfaba3c7");
    private static final UUID PENDING_JOB = UUID.fromString("115737e1-95b5-4521-bc6f-037a8e5d9c78");
    private static final UUID ESCROW_JOB = UUID.fromString("51e01d27-fbb6-4276-9528-d463e3a97b5d");
    private static final int X = 93, Z_PENDING = 126, Z_ESCROW = 127;

    private PoweredIntakeOwnershipNativeChecks() {}

    static void stage(World world, SlimeworksItems items, Logger logger) {
        var canonical = battery(items);
        var pendingBlock = target(world, Z_PENDING);
        var escrowBlock = target(world, Z_ESCROW);
        require(pendingBlock.getType().isAir() && escrowBlock.getType().isAir(),
                "Ownership fixtures must not overwrite existing blocks");
        pendingBlock.setType(Material.DISPENSER, false);
        escrowBlock.setType(Material.DISPENSER, false);
        var pendingInventory = inventory(pendingBlock);
        var escrowInventory = inventory(escrowBlock);
        pendingInventory.setContents(doubled(canonical.inputs()));
        escrowInventory.setContents(doubled(canonical.inputs()));
        var pendingBefore = snapshot(pendingInventory);
        var escrowBefore = snapshot(escrowInventory);
        var pendingOwner = owner(world, pendingBlock, PENDING_MACHINE);
        var escrowOwner = owner(world, escrowBlock, ESCROW_MACHINE);

        var prepared = prepareClaim(canonical, pendingBefore, pendingInventory.getMaxStackSize(),
                pendingOwner, PENDING_JOB);
        var escrowPrepared = prepareClaim(canonical, escrowBefore, escrowInventory.getMaxStackSize(),
                escrowOwner, ESCROW_JOB);
        byte[] baseline = bytes(prepared);
        // A stored PREPARED claim is not a crash-safe replay permit. Reading
        // identical ingredients after restart cannot prove no debit occurred.
        Object parked = onRestart(prepared);
        require(phase(parked).equals("QUARANTINED") &&
                begin(parked, pendingBefore).isEmpty() &&
                phase(onRestart(parked)).equals("QUARANTINED"),
                "An initial persisted intake could be retried on restart");

        require(outcome(install(pendingBlock, prepared)).equals("APPLIED") &&
                outcome(install(escrowBlock, escrowPrepared)).equals("APPLIED"),
                "Could not bind fresh ownership claims to physical dispenser tiles");
        require(outcome(install(pendingBlock, prepared)).equals("STALE"),
                "A second installation reused the same tile ownership");
        require(Arrays.equals(baseline, bytes(prepared)) &&
                Arrays.equals(pendingBefore, snapshot(pendingInventory)) &&
                Arrays.equals(escrowBefore, snapshot(escrowInventory)),
                "Initial ownership staging changed ingredients or escaped claim bytes");

        Object observed = read(pendingBlock, pendingOwner, canonical);
        var beginning = begin(claim(observed), snapshot(pendingInventory)).orElseThrow();
        require(outcome(cas(pendingBlock, observed, beginning, canonical)).equals("APPLIED"),
                "Pending intent was not persisted to its owner tile");
        require(outcome(cas(pendingBlock, observed, beginning, canonical)).equals("STALE"),
                "Replaying stale tile CAS advanced same intake twice");
        require(phase(claim(read(pendingBlock, pendingOwner, canonical))).equals("DEBIT_PENDING") &&
                Arrays.equals(pendingBefore, snapshot(pendingInventory)),
                "Intake pending state changed the source before an approved debit");

        Object observedEscrow = read(escrowBlock, escrowOwner, canonical);
        Object escrowPending = begin(claim(observedEscrow), snapshot(escrowInventory)).orElseThrow();
        require(outcome(cas(escrowBlock, observedEscrow, escrowPending, canonical)).equals("APPLIED"),
                "Second tile could not persist its pending intent");
        Object pendingSnapshot = read(escrowBlock, escrowOwner, canonical);
        // Only this isolated fixture performs a synchronous debit. The new
        // ownership layer itself never mutates any inventory.
        ItemStack[] debitBefore = sourceBefore(claim(pendingSnapshot));
        ItemStack[] debitAfter = sourceAfter(claim(pendingSnapshot));
        require(ExternalInventoryCommit.commitLocal(escrowInventory, debitBefore, debitAfter,
                logger, "CI-only owned intake debit") &&
                Arrays.equals(debitAfter, snapshot(escrowInventory)),
                "Exact real Paper ingredient debit failed or was not observed");
        require(begin(claim(pendingSnapshot), snapshot(escrowInventory)).isEmpty() &&
                acknowledge(claim(pendingSnapshot), false, snapshot(escrowInventory)).isEmpty(),
                "Pending claim replayed or accepted a missing debit receipt");
        Object escrowed = acknowledge(claim(pendingSnapshot), true, snapshot(escrowInventory)).orElseThrow();
        require(outcome(cas(escrowBlock, pendingSnapshot, escrowed, canonical)).equals("APPLIED"),
                "Debited claim could not transition into the escrow evidence state");
        require(outcome(cas(escrowBlock, pendingSnapshot, escrowed, canonical)).equals("STALE"),
                "Old pending receipt was replayed against escrowed source");
        Object savedEscrow = claim(read(escrowBlock, escrowOwner, canonical));
        require(phase(savedEscrow).equals("ESCROWED") &&
                Arrays.equals(debitAfter, snapshot(escrowInventory)) &&
                !Arrays.stream(snapshot(escrowInventory)).anyMatch(s ->
                        s != null && s.isSimilar(canonical.output())),
                "Escrow transition produced an item, restored sources or erased a debit");
        // Reading the record does not mutate the PDC or authorize a resume.
        var live = (TileState) escrowBlock.getState();
        require(live.getPersistentDataContainer().getKeys().stream()
                        .anyMatch(k -> k.getKey().equals("powered_intake_claim_v1")),
                "Live tile did not retain the ownership PDC key");
        PoweredMachineLifecycleNativeChecks.verify(world, pendingBlock, escrowBlock, logger);
        PoweredMachineReconciliationNativeChecks.verify(
                pendingBlock, pendingOwner, escrowBlock, escrowOwner, canonical, logger);
        logger.info("SLIMEWORKS_NATIVE_POWERED_INTAKE_OWNERSHIP_STAGED (physical tile CAS, stale replay and exact debit)");
    }

    static void verifyRestart(World world, SlimeworksItems items, Logger logger) {
        var canonical = battery(items);
        var pendingBlock = target(world, Z_PENDING);
        var escrowBlock = target(world, Z_ESCROW);
        require(pendingBlock.getType() == Material.DISPENSER &&
                escrowBlock.getType() == Material.DISPENSER,
                "Saved machine-owned source tiles were replaced on restart");

        var pendingOwner = owner(world, pendingBlock, PENDING_MACHINE);
        var escrowOwner = owner(world, escrowBlock, ESCROW_MACHINE);
        Object observedPending = read(pendingBlock, pendingOwner, canonical);
        Object observedEscrow = read(escrowBlock, escrowOwner, canonical);
        byte[] pendingRaw = bytes(observedPending), escrowRaw = bytes(observedEscrow);
        Object pending = claim(observedPending), escrow = claim(observedEscrow);
        require(phase(pending).equals("DEBIT_PENDING") && phase(escrow).equals("ESCROWED"),
                "Saved input ownership phase or revision did not survive restart");
        require(phase(onRestart(pending)).equals("QUARANTINED") &&
                phase(onRestart(escrow)).equals("QUARANTINED"),
                "Restart resumed an uncertain input debit or escrow");
        require(Arrays.equals(sourceBefore(pending), snapshot(inventory(pendingBlock))) &&
                Arrays.equals(sourceAfter(escrow), snapshot(inventory(escrowBlock))),
                "Restart invented input, credited output or lost escrowed source counts");
        require(begin(pending, snapshot(inventory(pendingBlock))).isEmpty() &&
                acknowledge(escrow, true, snapshot(inventory(escrowBlock))).isEmpty(),
                "Restarted work could begin or confirm the debit a second time");
        require(Arrays.equals(pendingRaw, bytes(read(pendingBlock, pendingOwner, canonical))) &&
                Arrays.equals(escrowRaw, bytes(read(escrowBlock, escrowOwner, canonical))),
                "Recovery silently rewrote original ownership evidence");
        // The old block must remain protected even on the second JVM,
        // before any future repair or explicit release process runs.
        PoweredMachineLifecycleNativeChecks.verify(world, pendingBlock, escrowBlock, logger);
        PoweredMachineReconciliationNativeChecks.verify(
                pendingBlock, pendingOwner, escrowBlock, escrowOwner, canonical, logger);

        // A replacement tile cannot inherit the previous installation key or
        // advance the pending job using its old expected snapshot.
        require(outcome(cas(pendingBlock, observedPending, pending, canonical)).equals("INVALID"),
                "No-op or backwards CAS was allowed");
        pendingBlock.setType(Material.AIR, false);
        pendingBlock.setType(Material.DISPENSER, false);
        require(outcome(cas(pendingBlock, observedPending, onRestart(pending), canonical))
                        .equals("STALE"),
                "Replaced tile inherited a previous machine's intake claim");
        refuseRead(pendingBlock, pendingOwner, canonical);
        PoweredMachineReconciliationNativeChecks.verifyReplaced(
                pendingBlock, pendingOwner, canonical);
        require(Arrays.equals(escrowRaw, bytes(read(escrowBlock, escrowOwner, canonical))) &&
                Arrays.equals(sourceAfter(escrow), snapshot(inventory(escrowBlock))),
                "Replacement changed a different machine's saved state");

        // A new recipe/item-model or an edited owner may not reinterpret the
        // original escrowed work. The original record stays available.
        refuseRead(escrowBlock, pendingOwner, canonical);
        var changed = canonical.output();
        changed.setAmount(2);
        var changedRecipe = new TechnicalCraftingRecipes.Recipe(canonical.id(), canonical.title(),
                canonical.grid(), changed);
        refuseRead(escrowBlock, escrowOwner, changedRecipe);
        require(Arrays.equals(escrowRaw, bytes(read(escrowBlock, escrowOwner, canonical))),
                "Refused recovery changed original escrow evidence");

        // Cleanup only after every assertion: a failure retains both tiles
        // for diagnosis in this disposable native-test world.
        inventory(escrowBlock).clear();
        escrowBlock.setType(Material.AIR, false);
        pendingBlock.setType(Material.AIR, false);
        logger.info("SLIMEWORKS_NATIVE_POWERED_INTAKE_OWNERSHIP_RESTART_PASS (quarantine, old owner refusal, no output)");
    }

    private static Object prepareClaim(TechnicalCraftingRecipes.Recipe recipe, ItemStack[] source,
                                       int limit, Object owner, UUID reservation) {
        Object work = ProductionInternals.invokeStatic(WORK, "start",
                new Class<?>[]{UUID.class, String.class, int.class, long.class},
                reservation, "slimeworks:" + recipe.id(), 3, 7L);
        Object plan = ((Optional<?>) ProductionInternals.invokeStatic(RESERVATION, "prepare",
                new Class<?>[]{STATE, TechnicalCraftingRecipes.Recipe.class, ItemStack[].class, int.class},
                work, recipe, source, limit)).orElseThrow();
        Object recovery = ProductionInternals.invokeStatic(RECOVERY, "capture",
                new Class<?>[]{OWNER, STATE, PLAN, int.class}, owner, work, plan, limit);
        return ProductionInternals.invokeStatic(LEDGER, "prepare", new Class<?>[]{RECOVERY}, recovery);
    }

    private static Object owner(World world, Block block, UUID installation) {
        return ProductionInternals.construct(OWNER,
                new Class<?>[]{UUID.class, int.class, int.class, int.class, UUID.class},
                world.getUID(), block.getX(), block.getY(), block.getZ(), installation);
    }

    private static TechnicalCraftingRecipes.Recipe battery(SlimeworksItems items) {
        return CoreComponentRecipes.electrical(items).stream()
                .filter(r -> r.id().equals("craft_battery")).findFirst().orElseThrow();
    }

    private static Block target(World world, int z) {
        return world.getBlockAt(X, world.getMaxHeight() - 25, z);
    }

    private static Inventory inventory(Block block) {
        return ((Dispenser) block.getState()).getInventory();
    }

    private static Object install(Block block, Object claim) {
        return ProductionInternals.invokeStatic(STORE, "install",
                new Class<?>[]{Block.class, CLAIM}, block, claim);
    }

    private static Object read(Block block, Object owner, TechnicalCraftingRecipes.Recipe canonical) {
        return ProductionInternals.invokeStatic(STORE, "read",
                new Class<?>[]{Block.class, OWNER, TechnicalCraftingRecipes.Recipe.class},
                block, owner, canonical);
    }

    private static Object cas(Block block, Object observed, Object next,
                              TechnicalCraftingRecipes.Recipe canonical) {
        return ProductionInternals.invokeStatic(STORE, "compareAndSet",
                new Class<?>[]{Block.class, OBSERVED, CLAIM, TechnicalCraftingRecipes.Recipe.class},
                block, observed, next, canonical);
    }

    private static Object claim(Object observed) {
        return ProductionInternals.invoke(observed, "claim", new Class<?>[0]);
    }

    private static byte[] bytes(Object claimOrObserved) {
        return (byte[]) ProductionInternals.invoke(claimOrObserved,
                claimOrObserved.getClass() == OBSERVED ? "bytes" : "encode", new Class<?>[0]);
    }

    private static String outcome(Object status) { return status.toString(); }

    private static String phase(Object claim) {
        return ProductionInternals.invoke(claim, "phase", new Class<?>[0]).toString();
    }

    private static Object onRestart(Object claim) {
        return ProductionInternals.invoke(claim, "onRestart", new Class<?>[0]);
    }

    private static Optional<?> begin(Object claim, ItemStack[] source) {
        return (Optional<?>) ProductionInternals.invoke(claim, "begin",
                new Class<?>[]{ItemStack[].class}, (Object) source);
    }

    private static Optional<?> acknowledge(Object claim, boolean committed, ItemStack[] source) {
        return (Optional<?>) ProductionInternals.invoke(claim, "acknowledgeDebit",
                new Class<?>[]{boolean.class, ItemStack[].class}, committed, source);
    }

    private static ItemStack[] sourceBefore(Object claim) {
        return (ItemStack[]) ProductionInternals.invoke(claim, "sourceBefore", new Class<?>[0]);
    }

    private static ItemStack[] sourceAfter(Object claim) {
        return (ItemStack[]) ProductionInternals.invoke(claim, "sourceAfter", new Class<?>[0]);
    }

    private static ItemStack[] doubled(ItemStack[] inputs) {
        for (var item : inputs) if (item != null) item.setAmount(item.getAmount() * 2);
        return inputs;
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents()).map(i -> i == null ? null : i.clone())
                .toArray(ItemStack[]::new);
    }

    private static void refuseRead(Block block, Object owner, TechnicalCraftingRecipes.Recipe canonical) {
        try {
            read(block, owner, canonical);
        } catch (IllegalStateException rejected) {
            return;
        }
        throw new AssertionError("Foreign or changed ownership unexpectedly restored");
    }

    private static void require(boolean actual, String reason) {
        if (!actual) throw new AssertionError(reason);
    }
}
