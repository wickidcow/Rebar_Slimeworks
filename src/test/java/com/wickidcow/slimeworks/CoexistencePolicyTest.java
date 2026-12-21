package com.wickidcow.slimeworks;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoexistencePolicyTest {
    private final UUID id = UUID.randomUUID();
    private final CoexistencePolicy policy = new CoexistencePolicy("Slimeworks_Test", id);

    @Test void rejectsBeforeConsultingLegacy() {
        assertFalse(policy.admits("survival", id, true, ignored -> fail()));
        assertFalse(policy.admits("Slimeworks_Test", UUID.randomUUID(), true, ignored -> fail()));
        assertFalse(policy.admits("Slimeworks_Test", id, false, ignored -> fail()));
        assertThrows(IllegalArgumentException.class, () -> new CoexistencePolicy("", id));
        assertThrows(IllegalArgumentException.class, () -> new CoexistencePolicy("test", null));
    }

    @Test void rechecksLegacyEveryTime() {
        assertFalse(policy.admits("Slimeworks_Test", id, true, ignored -> false));
        assertTrue(policy.admits("Slimeworks_Test", id, true, id::equals));
        assertFalse(policy.admits("Slimeworks_Test", id, true, ignored -> false));
    }

    @Test void repeatedPreviewsPreserveInputAndRejectForeignStacks() {
        var slots = new CraftingTransaction.Slot[9];
        for (int i = 0; i < 9; i++) {
            String type = i >= 6 ? null : i == 1 ? "minecraft:bowl" : "minecraft:stone";
            slots[i] = new CraftingTransaction.Slot(type, type == null ? 0 : 2, 64, false);
        }
        var original = slots.clone();
        for (int i = 0; i < 1000; i++)
            assertEquals(CraftingTransaction.Status.READY, CoexistencePolicy.preview(slots));
        assertArrayEquals(original, slots);
        slots[1] = new CraftingTransaction.Slot("foreign", 1, 64, false);
        assertEquals(CraftingTransaction.Status.PATTERN_MISMATCH, CoexistencePolicy.preview(slots));
    }

    @Test void onlySingleWorldGroupWithEveryInventoryFieldIsAdmitted() {
        var world = Set.of("slimeworks");
        var mixed = Set.of("slimeworks", "survival");
        var fields = Set.of("storage", "armor", "offhand", "ender");
        assertTrue(CoexistencePolicy.isolated("slimeworks", "lab", world, world, fields, fields));
        assertFalse(CoexistencePolicy.isolated("slimeworks", "default", world, world, fields, fields));
        assertFalse(CoexistencePolicy.isolated("slimeworks", "lab", mixed, world, fields, fields));
        assertFalse(CoexistencePolicy.isolated("slimeworks", "lab", world, mixed, fields, fields));
        for (var missing : fields) {
            var partial = new java.util.HashSet<>(fields);
            partial.remove(missing);
            assertFalse(CoexistencePolicy.isolated("slimeworks", "lab", world, world, partial, fields));
        }
    }

    @Test void singleCoalMustPayExactlyTwoSmeltsWithNoResidualCredit() {
        assertEquals(ElectricFurnace.COAL_UNITS, ElectricFurnace.COST * CoexistencePower.BATCH);
        for (long charge = 0; charge <= 20; charge++) {
            assertEquals(charge == ElectricFurnace.COAL_UNITS, CoexistencePower.funded(id, 1, -64, 1, charge));
        }
    }

    @Test void reconnectRequiresTheSameTesterWorldAndDedicatedGroup() {
        UUID player = UUID.randomUUID();
        String saved = policy.receipt(player, "isolated");
        assertTrue(policy.canExit(player, id, policy.name(), "isolated", "isolated", saved));
        assertTrue(policy.canExit(player, id, policy.name(), "isolated", null, saved));
        assertFalse(policy.canExit(player, id, policy.name(), "isolated", null, null));
        assertFalse(policy.canExit(player, id, policy.name(), null, null, saved));
        assertFalse(policy.canExit(player, id, policy.name(), "other", null, saved));
        assertFalse(policy.canExit(player, id, policy.name(), "isolated", "other", saved));
        assertFalse(policy.canExit(player, id, "renamed", "isolated", null, saved));
        assertFalse(policy.canExit(player, UUID.randomUUID(), policy.name(), "isolated", null, saved));
        assertFalse(policy.canExit(UUID.randomUUID(), id, policy.name(), "isolated", null, saved));
    }

    @Test void onlyCrossBoundaryReplayIntoRestoredWorldQualifies() {
        UUID other = UUID.randomUUID();
        assertTrue(policy.loginReplay("other", policy.name(), policy.name(), id));
        assertTrue(policy.loginReplay(policy.name(), "other", "other", other));
        assertFalse(policy.loginReplay("other", "spawn", "spawn", other));
        assertFalse(policy.loginReplay("other", policy.name(), policy.name(), other));
        assertFalse(policy.loginReplay(policy.name(), "other", "other", id));
        assertFalse(policy.loginReplay(policy.name(), policy.name(), policy.name(), id));
        assertFalse(policy.loginReplay("other", policy.name(), "spawn", id));
        assertFalse(policy.loginReplay(null, policy.name(), policy.name(), id));
    }
}
