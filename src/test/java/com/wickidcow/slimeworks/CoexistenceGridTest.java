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
            assertTrue(source.sameChunk(p));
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
}
