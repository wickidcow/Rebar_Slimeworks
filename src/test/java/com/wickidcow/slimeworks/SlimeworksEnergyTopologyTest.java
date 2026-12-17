package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyTopologyTest {
    private static final UUID WORLD = new UUID(0, 1);
    private static SlimeworksEnergyTopology.Position pos(int x, int y, int z) {
        return new SlimeworksEnergyTopology.Position(WORLD, x, y, z);
    }
    private static SlimeworksEnergyNetwork.Node cable(int x, int y, int z, long id) {
        return new SlimeworksEnergyNetwork.Node(new UUID(1, id), WORLD, x, y, z,
                SlimeworksEnergyNetwork.Kind.CABLE, 0, 0, 0, 0, 0, 0);
    }
    private static class Fixture implements SlimeworksEnergyTopology.Reader {
        final HashMap<SlimeworksEnergyTopology.Position, SlimeworksEnergyTopology.Probe> cells = new HashMap<>();
        final HashSet<SlimeworksEnergyTopology.Position> seen = new HashSet<>();
        long revision = 12;
        public long revision() { return revision; }
        public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position position) {
            assertTrue(seen.add(position), "Duplicate probe");
            return cells.getOrDefault(position, SlimeworksEnergyTopology.Probe.empty());
        }
        void put(SlimeworksEnergyNetwork.Node node) {
            cells.put(SlimeworksEnergyTopology.Position.of(node), SlimeworksEnergyTopology.Probe.node(node));
        }
        SlimeworksEnergyTopology.Snapshot discover() {
            return SlimeworksEnergyTopology.discover(pos(0,64,0), this);
        }
    }

    @Test void connectedFacesOnlyAndUniqueBoundaryProbes() {
        var f = new Fixture();
        f.put(cable(0,64,0,0)); f.put(cable(1,64,0,1)); f.put(cable(1,65,0,2));
        f.put(cable(0,63,1,3)); // diagonal only
        var s = f.discover();
        assertEquals(SlimeworksEnergyTopology.Status.COMPLETE, s.status());
        assertEquals(3, s.nodes().size());
        assertEquals(12, s.revision());
        assertEquals(f.seen.size(), s.probes());
        assertFalse(f.seen.contains(pos(0,63,1)));
        assertThrows(UnsupportedOperationException.class, () -> s.nodes().clear());
        assertEquals(SlimeworksEnergyNetwork.Status.NO_WORK,
                SlimeworksEnergyNetwork.propose(s.nodes(), 1, true).status());
    }

    @Test void unknownBoundaryWithholdsEntireComponent() {
        var f = new Fixture();
        f.put(cable(0,64,0,0)); f.put(cable(1,64,0,1));
        f.cells.put(pos(2,64,0), SlimeworksEnergyTopology.Probe.unknown());
        var s = f.discover();
        assertEquals(SlimeworksEnergyTopology.Status.UNKNOWN, s.status());
        assertTrue(s.nodes().isEmpty());
    }

    @Test void rejectsCopiedInstallationAndWrongPosition() {
        var f = new Fixture();
        f.put(cable(0,64,0,0)); f.put(cable(1,64,0,0));
        assertEquals(SlimeworksEnergyTopology.Status.INVALID, f.discover().status());
        var g = new Fixture();
        g.cells.put(pos(0,64,0), SlimeworksEnergyTopology.Probe.node(cable(1,64,0,1)));
        assertEquals(SlimeworksEnergyTopology.Status.INVALID, g.discover().status());
    }

    @Test void changedRevisionNeverReturnsUsableTopology() {
        var f = new Fixture() {
            @Override public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position p) {
                revision++;
                return super.probe(p);
            }
        };
        f.put(cable(0,64,0,0));
        var s = f.discover();
        assertEquals(SlimeworksEnergyTopology.Status.STALE, s.status());
        assertTrue(s.nodes().isEmpty());
    }

    @Test void exactComponentLimitWorksAndOversizeIsRefused() {
        for (int count : new int[]{256, 257}) {
            var f = new Fixture();
            for (int x=0; x<count; x++) f.put(cable(x,64,0,x));
            var s = f.discover();
            assertTrue(s.probes() <= SlimeworksEnergyTopology.MAX_PROBES);
            assertEquals(count == 256 ? SlimeworksEnergyTopology.Status.COMPLETE :
                    SlimeworksEnergyTopology.Status.TOO_LARGE, s.status());
            assertEquals(count == 256 ? 256 : 0, s.nodes().size());
        }
    }

    @Test void emptyOrUnavailableSeedDoesNotExpand() {
        var f = new Fixture();
        assertEquals(SlimeworksEnergyTopology.Status.EMPTY, f.discover().status());
        assertEquals(1, f.seen.size());
        var g = new Fixture();
        g.cells.put(pos(0,64,0), SlimeworksEnergyTopology.Probe.unknown());
        assertEquals(SlimeworksEnergyTopology.Status.UNKNOWN, g.discover().status());
        assertEquals(1, g.seen.size());
    }

    @Test void adapterFailureAndInvalidSeedFailClosed() {
        var f = new Fixture() {
            @Override public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position p) {
                throw new IllegalStateException("Unload during read");
            }
        };
        assertEquals(SlimeworksEnergyTopology.Status.UNKNOWN, f.discover().status());
        var g = new Fixture();
        assertEquals(SlimeworksEnergyTopology.Status.INVALID,
                SlimeworksEnergyTopology.discover(pos(Integer.MAX_VALUE,64,0), g).status());
        assertTrue(g.seen.isEmpty());
    }
}
