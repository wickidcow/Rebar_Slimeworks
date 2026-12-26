package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.TechnicalCraftingRecipes;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Test-only, read-only recovery audit against the installed Slimeworks JAR.
 * Native inventories are changed only as disposable fault fixtures and
 * restored immediately; the audit itself must never touch their contents.
 */
final class PoweredMachineReconciliationNativeChecks {
    private static final Class<?> AUDIT = ProductionInternals.type("PoweredMachineReconciliation");
    private static final Class<?> OWNER = ProductionInternals.type("PoweredRecoveryRecord$Owner");
    private static final NamespacedKey CLAIM = new NamespacedKey("slimeworks", "powered_intake_claim_v1");

    private PoweredMachineReconciliationNativeChecks() {}

    static void verify(Block pending, Object pendingOwner, Block escrow, Object escrowOwner,
                       TechnicalCraftingRecipes.Recipe recipe, Logger logger) {
        var pendingInventory = inventory(pending);
        var escrowInventory = inventory(escrow);
        ItemStack[] pendingBefore = snapshot(pendingInventory), escrowBefore = snapshot(escrowInventory);
        var pendingAudit = inspect(pending, pendingOwner, recipe);
        var escrowAudit = inspect(escrow, escrowOwner, recipe);

        require(phase(pendingAudit, "status").equals("STOPPED_FOR_REVIEW") &&
                phase(pendingAudit, "source").equals("BEFORE_DEBIT") &&
                phase(pendingAudit, "savedPhase").equals("DEBIT_PENDING") &&
                phase(pendingAudit, "restartPhase").equals("QUARANTINED") &&
                (int) ProductionInternals.invoke(pendingAudit, "revision", new Class<?>[0]) == 1,
                "Pending machine audit lost saved input/phase provenance");
        require(phase(escrowAudit, "status").equals("STOPPED_FOR_REVIEW") &&
                phase(escrowAudit, "source").equals("AFTER_DEBIT") &&
                phase(escrowAudit, "savedPhase").equals("ESCROWED") &&
                phase(escrowAudit, "restartPhase").equals("QUARANTINED") &&
                (int) ProductionInternals.invoke(escrowAudit, "revision", new Class<?>[0]) == 2,
                "Escrowed machine audit lost debited input/phase provenance");
        denyAutomaticActions(pendingAudit);
        denyAutomaticActions(escrowAudit);

        // Real inventories can change while the guard is still inactive.
        // Report the discrepancy without rewriting the source or its claim.
        escrowInventory.setItem(3, ItemStack.of(Material.DIRT));
        try {
            var diverged = inspect(escrow, escrowOwner, recipe);
            require(phase(diverged, "status").equals("STOPPED_FOR_REVIEW") &&
                    phase(diverged, "source").equals("DIVERGED"),
                    "Unknown input edit was misclassified as an authorized debit");
            denyAutomaticActions(diverged);
        } finally {
            escrowInventory.setContents(escrowBefore);
        }
        require(phase(inspect(escrow, escrowOwner, recipe), "source").equals("AFTER_DEBIT"),
                "Reverted test alteration did not restore source audit");

        require(phase(inspect(escrow, pendingOwner, recipe), "status").equals("UNTRUSTED"),
                "Foreign machine ownership passed the audit");
        var wrongOutput = recipe.output();
        wrongOutput.setAmount(2);
        var modifiedRecipe = new TechnicalCraftingRecipes.Recipe(
                recipe.id(), recipe.title(), recipe.grid(), wrongOutput);
        require(phase(inspect(escrow, escrowOwner, modifiedRecipe), "status").equals("UNTRUSTED"),
                "Changed canonical recipe reinterpreted stored output");

        var blank = pending.getWorld().getBlockAt(pending.getX()+6,
                pending.getY(), pending.getZ());
        var corrupt = pending.getWorld().getBlockAt(pending.getX()+7,
                pending.getY(), pending.getZ());
        require(blank.getType().isAir() && corrupt.getType().isAir(),
                "Reconciliation fixture would overwrite existing world");
        require(phase(inspect(blank, pendingOwner, recipe), "status").equals("NOT_OWNED"),
                "Unowned vanilla position was treated as a machine");
        corrupt.setType(Material.DISPENSER, false);
        try {
            var corruptState = (Dispenser) corrupt.getState();
            corruptState.getPersistentDataContainer().set(
                    CLAIM, PersistentDataType.STRING, "unsupported-owner-v99");
            require(corruptState.update(false, false), "Could not stage unknown claim type");
            var unknown = inspect(corrupt, pendingOwner, recipe);
            require(phase(unknown, "status").equals("UNTRUSTED"),
                    "Malformed claim looked like a clean inventory");
            denyAutomaticActions(unknown);
            require(((Dispenser) corrupt.getState()).getPersistentDataContainer().has(CLAIM) &&
                    "unsupported-owner-v99".equals(((Dispenser) corrupt.getState())
                            .getPersistentDataContainer().get(CLAIM, PersistentDataType.STRING)),
                    "Read-only audit removed unknown marker evidence");
        } finally {
            corrupt.setType(Material.AIR, false);
        }
        require(Arrays.equals(pendingBefore, snapshot(pendingInventory)) &&
                Arrays.equals(escrowBefore, snapshot(escrowInventory)),
                "Read-only reconciliation changed an owned source inventory");
        logger.info("SLIMEWORKS_NATIVE_POWERED_RECONCILIATION_PASS (before/after/damaged/foreign evidence, no auto-release)");
    }

    static void verifyReplaced(Block replaced, Object previousOwner,
                               TechnicalCraftingRecipes.Recipe recipe) {
        var assessment = inspect(replaced, previousOwner, recipe);
        require(phase(assessment, "status").equals("NOT_OWNED") &&
                !permit(assessment, "permitsAutomaticBreak"),
                "Replaced machine inherited a previous work reservation");
    }

    private static Object inspect(Block block, Object owner, TechnicalCraftingRecipes.Recipe recipe) {
        return ProductionInternals.invokeStatic(AUDIT, "inspect",
                new Class<?>[]{Block.class, OWNER, TechnicalCraftingRecipes.Recipe.class},
                block, owner, recipe);
    }

    private static String phase(Object report, String field) {
        Object value = ProductionInternals.invoke(report, field, new Class<?>[0]);
        return value == null ? "" : value.toString();
    }

    private static boolean permit(Object report, String action) {
        return (boolean) ProductionInternals.invoke(report, action, new Class<?>[0]);
    }

    private static void denyAutomaticActions(Object report) {
        require(!permit(report, "permitsAutomaticDebit") &&
                !permit(report, "permitsAutomaticCredit") &&
                !permit(report, "permitsAutomaticRefund") &&
                !permit(report, "permitsAutomaticBreak"),
                "Read-only audit authorized a hazardous automatic action");
    }

    private static Inventory inventory(Block block) {
        return ((Dispenser) block.getState()).getInventory();
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents())
                .map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
