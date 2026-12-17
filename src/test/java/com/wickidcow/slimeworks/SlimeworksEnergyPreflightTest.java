package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyPreflightTest {
    private static final UUID WORLD = new UUID(11L, 29L);
    private static SlimeworksEnergyTopology.Position at(int x) {
        return new SlimeworksEnergyTopology.Position(WORLD, x, 64, 0);
    }
    private static SlimeworksEnergyNetwork.Node generator(int x, long stored, long identity) {
        return new SlimeworksEnergyNetwork.Node(new UUID(23L, identity), WORLD, x, 64, 0,
                SlimeworksEnergyNetwork.Kind.GENERATOR, stored, 20, 0, 10, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node consumer(int x, long identity) {
        return new SlimeworksEnergyNetwork.Node(new UUID(23L, identity), WORLD, x, 64, 0,
                SlimeworksEnergyNetwork.Kind.CONSUMER, 0, 0, 0, 0, 5, 0);
    }
    private static class Reader implements SlimeworksEnergyTopology.Reader {
        final Map<SlimeworksEnergyTopology.Position, SlimeworksEnergyTopology.Probe> cells = new HashMap<>();
        long version = 42;
        int probeCount;
        int revisionCalls;
        boolean changeRevisionAfterDiscovery;
        public long revision() {
            if (changeRevisionAfterDiscovery && ++revisionCalls == 3) version++;
            return version;
        }
        public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position p) {
            probeCount++;
            return cells.getOrDefault(p, SlimeworksEnergyTopology.Probe.empty());
        }
        void put(SlimeworksEnergyNetwork.Node node) {
            cells.put(SlimeworksEnergyTopology.Position.of(node),
                    SlimeworksEnergyTopology.Probe.node(node));
        }
        void initialized() {
            put(generator(0, 10, 1));
            put(consumer(1, 2));
        }
    }

    @Test void proposesOnlyFromBoundedDiscoveredComponent() {
        var reader = new Reader();
        reader.initialized();
        var result = SlimeworksEnergyPreflight.propose(at(0), reader, 7);
        assertEquals(SlimeworksEnergyPreflight.Status.PLANNED, result.status());
        var candidate = result.candidate();
        assertNotNull(candidate);
        assertEquals(2, candidate.snapshot().nodes().size());
        assertEquals(5, candidate.plan().consumedUnits());
        assertEquals(5L, candidate.plan().after().get(new UUID(23L, 1)).longValue());
        assertEquals(SlimeworksEnergyPreflight.Freshness.CURRENT,
                SlimeworksEnergyPreflight.revalidate(candidate, reader));
        assertTrue(reader.probeCount <= SlimeworksEnergyTopology.MAX_PROBES * 2);
        assertEquals(10, generator(0, 10, 1).stored());
        assertThrows(UnsupportedOperationException.class, () -> candidate.snapshot().nodes().clear());
    }

    @Test void unknownBoundaryWithholdsWholePlanWithoutAnyPartialEnergy() {
        var reader = new Reader();
        reader.initialized();
        reader.cells.put(at(2), SlimeworksEnergyTopology.Probe.unknown());
        var result = SlimeworksEnergyPreflight.propose(at(0), reader, 0);
        assertEquals(SlimeworksEnergyPreflight.Status.UNKNOWN, result.status());
        assertNull(result.candidate());
        assertTrue(reader.probeCount <= SlimeworksEnergyTopology.MAX_PROBES);
    }

    @Test void allocatorRevisionChangeWithholdsCandidate() {
        var reader = new Reader();
        reader.initialized();
        reader.changeRevisionAfterDiscovery = true;
        var result = SlimeworksEnergyPreflight.propose(at(0), reader, 9);
        assertEquals(SlimeworksEnergyPreflight.Status.STALE, result.status());
        assertNull(result.candidate());
    }

    @Test void replacementAtSamePositionCannotAdoptPreviousPlan() {
        var reader = new Reader();
        reader.initialized();
        var result = SlimeworksEnergyPreflight.propose(at(0), reader, 4);
        assertEquals(SlimeworksEnergyPreflight.Status.PLANNED, result.status());
        // Intentionally leave version unchanged to test full readback rather
        // than trusting a best-effort revision counter alone.
        reader.put(generator(0, 10, 99));
        assertEquals(SlimeworksEnergyPreflight.Freshness.STALE,
                SlimeworksEnergyPreflight.revalidate(result.candidate(), reader));
    }

    @Test void changedBalanceAndChunkUnavailabilityBothStopRevalidation() {
        var reader = new Reader();
        reader.initialized();
        var candidate = SlimeworksEnergyPreflight.propose(at(0), reader, 4).candidate();
        reader.put(generator(0, 9, 1));
        assertEquals(SlimeworksEnergyPreflight.Freshness.STALE,
                SlimeworksEnergyPreflight.revalidate(candidate, reader));
        reader.put(generator(0, 10, 1));
        reader.cells.put(at(2), SlimeworksEnergyTopology.Probe.unknown());
        assertEquals(SlimeworksEnergyPreflight.Freshness.UNKNOWN,
                SlimeworksEnergyPreflight.revalidate(candidate, reader));
    }

    @Test void newRevisionRejectsReplayedCandidateEvenWithSameContent() {
        var reader = new Reader();
        reader.initialized();
        var candidate = SlimeworksEnergyPreflight.propose(at(0), reader, 5).candidate();
        reader.version++;
        assertEquals(SlimeworksEnergyPreflight.Freshness.STALE,
                SlimeworksEnergyPreflight.revalidate(candidate, reader));
    }

    @Test void emptyInvalidDuplicateAndOversizedSnapshotsCannotBeUsed() {
        var reader = new Reader();
        assertEquals(SlimeworksEnergyPreflight.Status.EMPTY,
                SlimeworksEnergyPreflight.propose(at(0), reader, 0).status());
        assertEquals(SlimeworksEnergyPreflight.Status.INVALID,
                SlimeworksEnergyPreflight.propose(at(0), null, 0).status());
        assertEquals(SlimeworksEnergyPreflight.Status.INVALID,
                SlimeworksEnergyPreflight.propose(null, reader, 0).status());
        assertEquals(SlimeworksEnergyPreflight.Status.INVALID,
                SlimeworksEnergyPreflight.propose(at(0), reader, -1).status());
        reader.put(generator(0, 10, 1));
        // A copied owner UUID, even on a different occupied position, is
        // inconsistent with native installation identity.
        reader.put(consumer(1, 1));
        assertEquals(SlimeworksEnergyPreflight.Status.INVALID,
                SlimeworksEnergyPreflight.propose(at(0), reader, 0).status());
        reader.cells.clear();
        for (int i = 0; i < 257; i++) {
            reader.put(new SlimeworksEnergyNetwork.Node(new UUID(99L, i), WORLD, i, 64, 0,
                    SlimeworksEnergyNetwork.Kind.CABLE, 0, 0, 0, 0, 0, 0));
        }
        assertEquals(SlimeworksEnergyPreflight.Status.TOO_LARGE,
                SlimeworksEnergyPreflight.propose(at(0), reader, 0).status());
    }

    @Test void unloadedOrFailedReadsNeverBecomeVerifiedPower() {
        var reader = new Reader();
        reader.initialized();
        var candidate = SlimeworksEnergyPreflight.propose(at(0), reader, 0).candidate();
        assertNotNull(candidate);
        var failed = new Reader() {
            @Override public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position p) {
                throw new IllegalStateException("Simulated chunk unload");
            }
        };
        assertEquals(SlimeworksEnergyPreflight.Freshness.UNKNOWN,
                SlimeworksEnergyPreflight.revalidate(candidate, failed));
        assertEquals(SlimeworksEnergyPreflight.Freshness.INVALID,
                SlimeworksEnergyPreflight.revalidate(null, reader));
    }
}
