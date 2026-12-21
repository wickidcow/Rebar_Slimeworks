package com.wickidcow.slimeworks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.wickidcow.slimeworks.CoexistenceGrid.Part;
import com.wickidcow.slimeworks.CoexistenceGrid.Point;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoexistenceGridTest {
    private final Point source = at(8, 8);
    private final Map<Point, Part> blocks = new HashMap<>(Map.of(source, Part.SOURCE));
    private static Point at(int x, int z) { return new Point(x, 64, z); }
    private CoexistenceGrid trace() {
        return CoexistenceGrid.trace(source, p -> {
            if (!source.sameChunk(p)) return null;
            return blocks.getOrDefault(p, Part.EMPTY);
        });
    }

    @Test void everyBranchMustHaveItsOwnPaidDemand() {
        var world = UUID.randomUUID();
        for (int[] d : new int[][]{{1,0}, {0,1}, {-1,0}, {0,-1}}) {
            blocks.put(at(8 + d[0], 8 + d[1]), Part.CABLE);
            blocks.put(at(8 + 2 * d[0], 8 + 2 * d[1]), Part.LOAD);
            var grid = trace();
            assertEquals((blocks.size() - 1) / 2, grid.loads());
            assertTrue(grid.funded(world));
        }
        blocks.put(at(9, 9), Part.LOAD);
        assertNull(trace());
    }

    @Test void rejectsSharedGeneratorAndNeverTreatsUnloadedChunkAsAir() {
        blocks.put(at(8, 9), Part.CABLE);
        blocks.put(at(8, 10), Part.LOAD);
        assertNotNull(trace());
        blocks.put(at(9, 9), Part.SOURCE);
        assertNull(trace());
        blocks.remove(at(9, 9));
        for (int x = 9; x <= 15; x++) blocks.put(at(x, 8), Part.CABLE);
        assertNull(trace());
        assertFalse(at(-1, 0).sameChunk(at(0, 0)));
    }

    @Test void disconnectAndRewireChangeTheSnapshotEvenWhenDemandIsIdentical() {
        blocks.put(at(10, 8), Part.LOAD);
        assertNull(trace());
        blocks.put(at(9, 8), Part.CABLE);
        var first = trace();
        blocks.remove(at(9, 8));
        assertNull(trace());
        blocks.put(at(8, 9), Part.CABLE);
        blocks.put(at(9, 9), Part.CABLE);
        blocks.put(at(10, 9), Part.CABLE);
        assertEquals(first.loads(), trace().loads());
        assertNotEquals(first, trace());
    }

    @Test void cableLoopsHaveABoundedTraversal() {
        blocks.put(at(7, 8), Part.CABLE);
        blocks.put(at(6, 8), Part.LOAD);
        for (int x = 9; x < 14; x++)
            for (int z = 8; z < 13; z++) blocks.put(at(x, z), Part.CABLE);
        assertNull(trace());
        blocks.keySet().removeIf(p -> p.x() > 10);
        assertTrue(trace().funded(UUID.randomUUID()));
    }

    @Test void crossChunkLoadsRequireCompleteReadsAndOneMachineFamily() {
        for (int x : new int[]{-17, -1, 15}) {
            Point origin = at(x, 8);
            for (Part part : Part.values()) {
                if (!part.load()) continue;
                var map = new HashMap<>(Map.of(origin, Part.SOURCE, at(x+1,8), Part.CABLE, at(x+2,8), part));
                var grid = CoexistenceGrid.trace(origin, p -> map.getOrDefault(p, Part.EMPTY));
                assertEquals(part, grid.machine());
                assertTrue(grid.funded(UUID.randomUUID()));
                assertTrue(grid.touches(x >> 4, 0));
                assertTrue(grid.touches((x+2) >> 4, 0));
                assertNull(CoexistenceGrid.trace(origin, p -> !origin.sameChunk(p) ? null : map.getOrDefault(p, Part.EMPTY)));
                map.put(at(x+1,9), part == Part.LOAD ? Part.SAW : Part.LOAD);
                assertNull(CoexistenceGrid.trace(origin, p -> map.getOrDefault(p, Part.EMPTY)));
            }
        }
    }

    @Test void everyTierConservesEnergyAcrossMixedFuelAndDischarge() {
        for (int capacity = 40; capacity <= 1280; capacity *= 2) {
            for (int stored = 0; stored <= capacity; stored += 10) {
                var bank = new GridCharge(stored, capacity);
                for (int loads = 0; loads <= 4; loads++) {
                    var plan = bank.plan(loads);
                    if (loads == 0 && stored == capacity) { assertNull(plan); continue; }
                    assertEquals(stored + 10 * plan.coal(), plan.remaining() + 10 * loads);
                    assertTrue(plan.remaining() >= 0 && plan.remaining() <= capacity);
                    assertTrue(plan.coal() >= 0);
                }
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new GridCharge(50, 40));
        assertThrows(IllegalArgumentException.class, () -> new GridCharge(-10, 40));
        assertThrows(IllegalArgumentException.class, () -> new GridCharge(9, 40));
    }
}
