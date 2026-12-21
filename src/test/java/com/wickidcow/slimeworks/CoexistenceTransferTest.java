package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.CoexistenceTransfer.Route;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.wickidcow.slimeworks.CoexistenceTransfer.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceTransferTest {
    private final UUID operation = UUID.randomUUID(), world = UUID.randomUUID(), player = UUID.randomUUID();
    private final byte[] stock = {8, 14, 31}, bag = {1, 2}, tray = {3, 4};

    private Route route(boolean deposit) {
        return new Route(operation, world, 15, 108, 8, 1, player, 7, "dedicated", deposit);
    }

    private CoexistenceTransfer create(boolean deposit) {
        return new CoexistenceTransfer(route(deposit), stock, bag, tray);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void independentSavesAndSecondRestartUseOnlyTheConfirmedPlayerSide(boolean deposit) {
        var original = create(deposit);
        var proof = original.commitment();
        for (boolean p : new boolean[]{true, false}) {
            for (boolean t : new boolean[]{true, false}) {
                var restored = create(deposit);
                var held = p != deposit ? stock : null;
                var slot = t == deposit ? stock : null;
                var result = restored.review(proof, original.stamp(true, p), held, original.stamp(false, t), slot);
                if (p == t) assertEquals(p ? COMMITTED : UNCHANGED, result);
                else assertEquals(held == null ? RETURN_ESCROW : CLEAR_STALE_SLOT, result);
                var settled = switch (result) {
                    case RETURN_ESCROW -> stock;
                    case CLEAR_STALE_SLOT -> null;
                    default -> slot;
                };
                assertNotEquals(held == null, settled == null);
                assertEquals(p ? COMMITTED : UNCHANGED, create(deposit).review(proof,
                        original.stamp(true, p), held, restored.stamp(false, p), settled));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mismatchedOrMissingMarkersAndConflictingItemsNeverAuthorizeRepair(boolean deposit) {
        var tx = create(deposit);
        var proof = tx.commitment();
        var p = tx.stamp(true, !deposit);
        var t = tx.stamp(false, deposit);
        for (var stamp : new String[]{null, "", "older", t, tx.stamp(true, deposit)})
            assertEquals(QUARANTINE, tx.review(proof, stamp, stock, t, stock));
        for (var stamp : new String[]{null, "", "older", p, tx.stamp(false, !deposit)})
            assertEquals(QUARANTINE, tx.review(proof, p, stock, stamp, stock));
        for (var item : new byte[][]{null, {}, {7,14,31}, {8,14,32}}) {
            assertEquals(QUARANTINE, tx.review(proof, p, item, t, stock));
            assertEquals(QUARANTINE, tx.review(proof, p, stock, t, item));
        }
        // Both slots empty is not evidence of loss without two complementary, matching receipts.
        assertEquals(QUARANTINE, tx.review(proof, p, null, t, null));
        assertEquals(QUARANTINE, tx.review(null, p, stock, t, stock));
    }

    @Test
    void anotherOperationPlayerWorldAddressSlotDirectionOrProfileCannotClaimEscrow() {
        var tx = create(false);
        for (var changed : new Route[]{
                new Route(UUID.randomUUID(), world, 15, 108, 8, 1, player, 7, "dedicated", false),
                new Route(operation, UUID.randomUUID(), 15, 108, 8, 1, player, 7, "dedicated", false),
                new Route(operation, world, 16, 108, 8, 1, player, 7, "dedicated", false),
                new Route(operation, world, 15, 108, 8, 8, player, 7, "dedicated", false),
                new Route(operation, world, 15, 108, 8, 1, UUID.randomUUID(), 7, "dedicated", false),
                new Route(operation, world, 15, 108, 8, 1, player, 6, "dedicated", false),
                new Route(operation, world, 15, 108, 8, 1, player, 7, "default", false),
                route(true)}) {
            var other = new CoexistenceTransfer(changed, stock, bag, tray);
            assertEquals(QUARANTINE, other.review(tx.commitment(), tx.stamp(true, false), null,
                    tx.stamp(false, true), null));
        }
    }

    @Test
    void contextAndEscrowAreBoundByValueAndLength() {
        var tx = create(false);
        var proof = tx.commitment();
        assertNotEquals(proof, new CoexistenceTransfer(route(false), stock, new byte[]{1}, new byte[]{2,3,4}).commitment());
        bag[0]++;
        assertNotEquals(proof, create(false).commitment());
        bag[0]--;
        tray[1]++;
        assertNotEquals(proof, create(false).commitment());
        tray[1]--;
        stock[1]++;
        assertNotEquals(proof, create(false).commitment());
        assertEquals(QUARANTINE, tx.review(proof, tx.stamp(true, true), stock, tx.stamp(false, false), stock));
    }

    @Test
    void invalidImagesAndAddressesFailBeforeAdmission() {
        for (var bad : new byte[][]{null, {}, new byte[262145]}) {
            assertThrows(IllegalArgumentException.class, () -> new CoexistenceTransfer(route(true), stock, bad, tray));
            assertThrows(IllegalArgumentException.class, () -> new CoexistenceTransfer(route(true), stock, bag, bad));
            assertThrows(IllegalArgumentException.class, () -> new CoexistenceTransfer(route(true), bad, bag, tray));
        }
        assertThrows(IllegalArgumentException.class, () -> new CoexistenceTransfer(route(false), new byte[32769], bag, tray));
        assertThrows(IllegalArgumentException.class, () -> new Route(operation, world, 15, 108, 8, 9, player, 7, "x", false));
        assertThrows(IllegalArgumentException.class, () -> new Route(operation, world, 15, 108, 8, 1, player, -1, "x", false));
        assertThrows(IllegalArgumentException.class, () -> new Route(operation, world, 15, 108, 8, 1, player, 7, "", true));
    }
}
