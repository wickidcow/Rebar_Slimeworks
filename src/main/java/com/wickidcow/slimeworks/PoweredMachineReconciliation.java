package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * Read-only, single-machine audit for future administrator-assisted recovery.
 *
 * Never grants an automatic debit, refund, output, item drop, or machine
 * release. Even exact inventory snapshots are NOT evidence of a durable
 * cross-inventory transaction. No scheduler, chunk loading, or world scan.
 */
final class PoweredMachineReconciliation {
    private PoweredMachineReconciliation() {}

    enum Status { NOT_OWNED, UNAVAILABLE, UNTRUSTED, STOPPED_FOR_REVIEW }
    enum Source { NOT_INSPECTED, BEFORE_DEBIT, AFTER_DEBIT, AMBIGUOUS, DIVERGED }

    record Assessment(Status status, Source source, String reservationId,
                      UUID installationId, int revision,
                      PoweredIntakeOwnership.Phase savedPhase,
                      PoweredIntakeOwnership.Phase restartPhase) {
        Assessment {
            Objects.requireNonNull(status);
            Objects.requireNonNull(source);
            if (status == Status.STOPPED_FOR_REVIEW) {
                if (reservationId == null || installationId == null || revision < 0 ||
                        savedPhase == null || restartPhase != PoweredIntakeOwnership.Phase.QUARANTINED)
                    throw new IllegalArgumentException("Incomplete stopped-work evidence");
            } else if (reservationId != null || installationId != null || revision != -1 ||
                    savedPhase != null || restartPhase != null || source != Source.NOT_INSPECTED) {
                throw new IllegalArgumentException("Unverified owner must not expose a work claim");
            }
        }

        /** Even matching inputs cannot authorize implicit rerun or restitution. */
        boolean permitsAutomaticDebit() { return false; }
        boolean permitsAutomaticCredit() { return false; }
        boolean permitsAutomaticRefund() { return false; }
        boolean permitsAutomaticBreak() { return false; }
    }

    private static Assessment stopped(Status status) {
        return new Assessment(status, Source.NOT_INSPECTED, null, null, -1, null, null);
    }

    static Assessment inspect(Block block, PoweredRecoveryRecord.Owner expectedOwner,
                              TechnicalCraftingRecipes.Recipe canonical) {
        Objects.requireNonNull(expectedOwner, "expectedOwner");
        Objects.requireNonNull(canonical, "canonical");
        if (block == null || !Bukkit.isPrimaryThread()) return stopped(Status.UNAVAILABLE);
        var disposition = PoweredMachineLifecycleGuard.inspect(block);
        if (disposition == PoweredMachineLifecycleGuard.Disposition.UNAVAILABLE)
            return stopped(Status.UNAVAILABLE);
        if (disposition == PoweredMachineLifecycleGuard.Disposition.ORDINARY)
            return stopped(Status.NOT_OWNED);

        PoweredIntakeOwnership.Claim claim;
        try {
            claim = PoweredTileOwnershipStore.read(block, expectedOwner, canonical).claim();
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            // Unknown marker types, changed catalog, replaced installation,
            // malformed bytes or missing owner must NOT be silently cleared.
            return stopped(Status.UNTRUSTED);
        }

        var source = Source.NOT_INSPECTED;
        try {
            // Store.read already checked the loaded tile and owner. Read the
            // inventory once without opening a GUI or mutating any stack.
            if (block.getState() instanceof Dispenser dispenser) {
                var inventory = dispenser.getInventory();
                ItemStack[] live = inventory.getContents();
                if (live != null && live.length == 9 &&
                        inventory.getMaxStackSize() == claim.sourceStackLimit()) {
                    boolean before = Arrays.equals(live, claim.sourceBefore());
                    boolean after = Arrays.equals(live, claim.sourceAfter());
                    source = before && after ? Source.AMBIGUOUS : before
                            ? Source.BEFORE_DEBIT : after ? Source.AFTER_DEBIT : Source.DIVERGED;
                } else source = Source.DIVERGED;
            }
        } catch (RuntimeException unreadable) {
            source = Source.NOT_INSPECTED;
        }

        return new Assessment(Status.STOPPED_FOR_REVIEW, source,
                claim.reservationId(), claim.owner().installation(),
                claim.revision(), claim.phase(), claim.onRestart().phase());
    }
}
