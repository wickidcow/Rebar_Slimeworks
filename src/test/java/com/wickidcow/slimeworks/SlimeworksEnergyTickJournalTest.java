package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Tick, epoch, owner and restart safety; all pure projections, no Bukkit. */
class SlimeworksEnergyTickJournalTest {
    private static final UUID WORLD = new UUID(3, 99);
    private static final UUID EPOCH = new UUID(10, 20);
    private static SlimeworksEnergyTopology.Position at(int x) {
        return new SlimeworksEnergyTopology.Position(WORLD, x, 72, 0);
    }
    private static UUID id(int x) { return new UUID(7, x + 100); }
    private static SlimeworksEnergyNetwork.Node generator(int x, long stored) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 72, 0,
                SlimeworksEnergyNetwork.Kind.GENERATOR, stored, 20, 0, 6, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node capacitor(int x, long stored) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 72, 0,
                SlimeworksEnergyNetwork.Kind.CAPACITOR, stored, 20, 4, 3, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node load(int x, long demand) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 72, 0,
                SlimeworksEnergyNetwork.Kind.CONSUMER, 0, 0, 0, 0, demand, 0);
    }
    private static class Fixture implements SlimeworksEnergyTopology.Reader {
        long version = 7;
        final Map<SlimeworksEnergyTopology.Position, SlimeworksEnergyTopology.Probe> cells = new HashMap<>();
        public long revision() { return version; }
        public SlimeworksEnergyTopology.Probe probe(SlimeworksEnergyTopology.Position pos) {
            return cells.getOrDefault(pos, SlimeworksEnergyTopology.Probe.empty());
        }
        void put(SlimeworksEnergyNetwork.Node node) {
            cells.put(SlimeworksEnergyTopology.Position.of(node), SlimeworksEnergyTopology.Probe.node(node));
        }
        void seeded() { put(generator(0, 10)); put(load(1, 5)); }
        SlimeworksEnergyPreflight.Candidate plan(long tick) {
            var result = SlimeworksEnergyPreflight.propose(at(0), this, tick);
            assertEquals(SlimeworksEnergyPreflight.Status.PLANNED, result.status());
            return result.candidate();
        }
        SlimeworksEnergyTickJournal.State start() {
            return SlimeworksEnergyTickJournal.initialize(EPOCH,
                    SlimeworksEnergyTopology.discover(at(0), this));
        }
    }

    private static SlimeworksEnergyTickJournal.SettlementEvidence proof(
            SlimeworksEnergyTickJournal.Ticket ticket, long version) {
        var i = ticket.pending().pending();
        return new SlimeworksEnergyTickJournal.SettlementEvidence(
                ticket.pending().componentEpoch(), ticket.pending().storeRevision(),
                i.tick(), version, i.before(), i.after(), i.consumedUnits());
    }

    @Test void successfulProjectionUsesExactTickAndRejectsReplay() {
        var f = new Fixture();
        f.seeded();
        var original = f.start();
        var proposal = f.plan(23);
        var ticket = SlimeworksEnergyTickJournal.prepare(original, proposal, f).orElseThrow();
        assertEquals(SlimeworksEnergyTickJournal.Phase.PENDING, ticket.pending().phase());
        assertEquals(0, ticket.before().storeRevision());
        assertEquals(1, ticket.pending().storeRevision());
        assertEquals(10, original.nodes().get(id(0)).stored());
        var acknowledged = SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, proof(ticket, 8)).orElseThrow();
        assertEquals(SlimeworksEnergyTickJournal.Phase.READY, acknowledged.phase());
        assertEquals(2, acknowledged.storeRevision());
        assertEquals(23, acknowledged.lastSettledTick());
        assertEquals(5, acknowledged.nodes().get(id(0)).stored());
        assertTrue(SlimeworksEnergyTickJournal.prepare(acknowledged, proposal, f).isEmpty());
        assertEquals(10, original.nodes().get(id(0)).stored());
    }

    @Test void secondTickCannotUseStaleBalancesEvenWithMatchingNodeIds() {
        var f = new Fixture();
        f.seeded();
        var before = f.start();
        var first = SlimeworksEnergyTickJournal.prepare(before, f.plan(23), f).orElseThrow();
        var committed = SlimeworksEnergyTickJournal.projectAcknowledged(
                first.pending(), first, proof(first, 8)).orElseThrow();
        f.version = 8;
        f.put(generator(0, 5));
        assertTrue(SlimeworksEnergyTickJournal.prepare(committed, f.plan(24), f).isPresent());
        f.put(generator(0, 10));
        assertTrue(SlimeworksEnergyTickJournal.prepare(committed, f.plan(25), f).isEmpty());
    }

    @Test void pendingTicketStopsOnRestartWithoutRefundOrReplay() {
        var f = new Fixture(); f.seeded();
        var original = f.start();
        var ticket = SlimeworksEnergyTickJournal.prepare(original, f.plan(1), f).orElseThrow();
        var stopped = SlimeworksEnergyTickJournal.onRestart(ticket.pending());
        assertEquals(SlimeworksEnergyTickJournal.Phase.QUARANTINED, stopped.phase());
        assertEquals(ticket.pending().pending(), stopped.pending());
        assertEquals(10, stopped.nodes().get(id(0)).stored());
        assertTrue(SlimeworksEnergyTickJournal.prepare(stopped, f.plan(2), f).isEmpty());
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                stopped, ticket, proof(ticket, 8)).isEmpty());
        assertEquals(stopped, SlimeworksEnergyTickJournal.onRestart(stopped));
    }

    @Test void changedOwnerOrUnknownChunkDeniesBeforeTick() {
        var f = new Fixture(); f.seeded();
        var state = f.start(); var candidate = f.plan(5);
        f.put(new SlimeworksEnergyNetwork.Node(new UUID(55, 77), WORLD, 0, 72, 0,
                SlimeworksEnergyNetwork.Kind.GENERATOR, 10, 20, 0, 6, 0, 0));
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate, f).isEmpty());
        f.seeded();
        f.cells.put(at(2), SlimeworksEnergyTopology.Probe.unknown());
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate, f).isEmpty());
    }

    @Test void mutatedTopologyRevisionOrEpochNeverAdoptsPending() {
        var f = new Fixture(); f.seeded();
        var state = f.start(); var candidate = f.plan(8);
        f.version++;
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate, f).isEmpty());
        f.version--;
        var ticket = SlimeworksEnergyTickJournal.prepare(state, candidate, f).orElseThrow();
        var genuine = proof(ticket, 8);
        var impostor = new SlimeworksEnergyTickJournal.SettlementEvidence(
                UUID.randomUUID(), genuine.ticketRevision(), genuine.tick(),
                genuine.newTopologyRevision(), genuine.actualBefore(),
                genuine.actualAfter(), genuine.actualConsumption());
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, impostor).isEmpty());
        var sameRevision = new SlimeworksEnergyTickJournal.SettlementEvidence(
                EPOCH, genuine.ticketRevision(), genuine.tick(), 7,
                genuine.actualBefore(), genuine.actualAfter(), genuine.actualConsumption());
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, sameRevision).isEmpty());
    }

    @Test void fabricatedOrPartialEvidenceCannotConfirmEnergy() {
        var f = new Fixture(); f.seeded();
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(9), f).orElseThrow();
        var expected = proof(ticket, 8);
        var wrongAfter = new HashMap<>(expected.actualAfter());
        wrongAfter.put(id(0), wrongAfter.get(id(0)) + 1);
        var incorrect = new SlimeworksEnergyTickJournal.SettlementEvidence(EPOCH, 1, 9, 8,
                expected.actualBefore(), wrongAfter, 5);
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, incorrect).isEmpty());
        var wrongTotal = new SlimeworksEnergyTickJournal.SettlementEvidence(EPOCH, 1, 9, 8,
                expected.actualBefore(), expected.actualAfter(), 4);
        assertTrue(SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, wrongTotal).isEmpty());
        assertEquals(10, ticket.pending().nodes().get(id(0)).stored());
    }

    @Test void chargingCapacitorDoesNotCountAsConsumedPower() {
        var f = new Fixture(); f.put(generator(0, 10)); f.put(capacitor(1, 0));
        var ticket = SlimeworksEnergyTickJournal.prepare(f.start(), f.plan(12), f).orElseThrow();
        assertEquals(0, ticket.pending().pending().consumedUnits());
        var next = SlimeworksEnergyTickJournal.projectAcknowledged(
                ticket.pending(), ticket, proof(ticket, 8)).orElseThrow();
        assertEquals(6, next.nodes().get(id(0)).stored());
        assertEquals(4, next.nodes().get(id(1)).stored());
        assertEquals(10, next.nodes().get(id(0)).stored() + next.nodes().get(id(1)).stored());
    }

    @Test void noSupplyHasNoTicketAndNeverMutatesOwner() {
        var f = new Fixture(); f.put(generator(0, 0)); f.put(load(1, 5));
        var candidate = SlimeworksEnergyPreflight.propose(at(0), f, 13);
        assertEquals(SlimeworksEnergyPreflight.Status.NO_WORK, candidate.status());
        var state = f.start();
        assertTrue(SlimeworksEnergyTickJournal.prepare(state, candidate.candidate(), f).isEmpty());
        assertEquals(state, SlimeworksEnergyTickJournal.onRestart(state));
    }

    @Test void immutableOwnedStateRejectsCorruptRestartOrDuplicateOwners() {
        var f = new Fixture(); f.seeded();
        var state = f.start();
        assertThrows(UnsupportedOperationException.class, () -> state.nodes().clear());
        f.put(new SlimeworksEnergyNetwork.Node(id(0), WORLD, 2, 72, 0,
                SlimeworksEnergyNetwork.Kind.CABLE, 0, 0, 0, 0, 0, 0));
        // The extra tile copies the owner's installation at a distinct block.
        assertThrows(IllegalArgumentException.class, f::start);
        var empty = new Fixture();
        assertThrows(IllegalArgumentException.class, empty::start);
        assertThrows(IllegalArgumentException.class, () ->
                new SlimeworksEnergyTickJournal.State(EPOCH, 1, -1, 7,
                        SlimeworksEnergyTickJournal.Phase.READY, state.nodes(), null));
    }
}
