package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SlimeworksEnergyAuditTest {
    private static final UUID WORLD = new UUID(88, 99);
    private static UUID id(int x) { return new UUID(44, x + 10L); }

    private static SlimeworksEnergyNetwork.Node node(int x, SlimeworksEnergyNetwork.Kind kind,
                                                     long stored, long capacity, long input,
                                                     long output, long demand) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 70, 0,
                kind, stored, capacity, input, output, demand, 0);
    }
    private static SlimeworksEnergyNetwork.Node generator(int x, long stored, long out) {
        return node(x, SlimeworksEnergyNetwork.Kind.GENERATOR, stored, 20, 0, out, 0);
    }
    private static SlimeworksEnergyNetwork.Node capacitor(int x, long stored, long input, long out) {
        return node(x, SlimeworksEnergyNetwork.Kind.CAPACITOR, stored, 20, input, out, 0);
    }
    private static SlimeworksEnergyNetwork.Node consumer(int x, long demand) {
        return node(x, SlimeworksEnergyNetwork.Kind.CONSUMER, 0, 0, 0, 0, demand);
    }
    private static SlimeworksEnergyNetwork.Node wire(int x) {
        return node(x, SlimeworksEnergyNetwork.Kind.CABLE, 0, 0, 0, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Plan planned(List<SlimeworksEnergyNetwork.Node> nodes) {
        return SlimeworksEnergyNetwork.propose(nodes, 0, true);
    }
    private static SlimeworksEnergyNetwork.Plan fake(SlimeworksEnergyNetwork.Plan original,
                                                     Map<UUID, Long> after,
                                                     List<SlimeworksEnergyNetwork.Flow> flows,
                                                     List<SlimeworksEnergyNetwork.Admission> admitted,
                                                     long consumed) {
        return new SlimeworksEnergyNetwork.Plan(SlimeworksEnergyNetwork.Status.PLANNED,
                original.before(), after, flows, admitted, consumed, original.examinedNodes());
    }
    private static List<SlimeworksEnergyNetwork.Node> sample() {
        return List.of(generator(0, 10, 7), wire(1), capacitor(2, 3, 4, 4), consumer(3, 6));
    }

    @Test void independentlyAcceptsMultiSourceMachineDemandAndBufferCharging() {
        var nodes = sample();
        var plan = planned(nodes);
        assertEquals(SlimeworksEnergyNetwork.Status.PLANNED, plan.status());
        assertTrue(SlimeworksEnergyAudit.accepts(nodes, plan));
        var charging = List.of(generator(0, 10, 10), capacitor(1, 0, 4, 3));
        var chargePlan = planned(charging);
        assertEquals(0, chargePlan.consumedUnits());
        assertEquals(4L, chargePlan.after().get(id(1)).longValue());
        assertTrue(SlimeworksEnergyAudit.accepts(charging, chargePlan));
    }

    @Test void noWorkIsAllowedOnlyIfItChangesNothing() {
        var nodes = List.of(generator(0, 0, 4), consumer(1, 5));
        var noWork = planned(nodes);
        assertEquals(SlimeworksEnergyNetwork.Status.NO_WORK, noWork.status());
        assertTrue(SlimeworksEnergyAudit.accepts(nodes, noWork));
        assertFalse(SlimeworksEnergyAudit.accepts(nodes,
                fake(noWork, noWork.after(), List.of(), List.of(), 0)));
    }

    @Test void changedAfterBalanceCannotMintOrDestroyPower() {
        var nodes = sample();
        var plan = planned(nodes);
        var after = new HashMap<>(plan.after());
        after.put(id(0), after.get(id(0)) + 1);
        assertFalse(SlimeworksEnergyAudit.accepts(nodes,
                fake(plan, after, plan.proposedFlows(), plan.admittedConsumers(), plan.consumedUnits())));
        assertFalse(SlimeworksEnergyAudit.accepts(nodes,
                fake(plan, Map.of(), plan.proposedFlows(), plan.admittedConsumers(), plan.consumedUnits())));
    }

    @Test void paidToWrongConsumerAndPartiallyPaidLoadBothRefused() {
        var nodes = List.of(generator(0, 6, 6), consumer(1, 6), consumer(2, 7));
        var correct = planned(nodes);
        assertEquals(6, correct.consumedUnits());
        var wrongFlow = List.of(new SlimeworksEnergyNetwork.Flow(id(0), id(2), 6));
        assertFalse(SlimeworksEnergyAudit.accepts(nodes,
                fake(correct, correct.after(), wrongFlow, correct.admittedConsumers(), 6)));
        assertFalse(SlimeworksEnergyAudit.accepts(nodes,
                fake(correct, correct.after(), wrongFlow, List.of(), 0)));
    }

    @Test void duplicateAdmissionAndOverdraftBothRefused() {
        var nodes = List.of(generator(0, 6, 6), consumer(1, 6));
        var correct = planned(nodes);
        var admission = correct.admittedConsumers().get(0);
        assertFalse(SlimeworksEnergyAudit.accepts(nodes,
                fake(correct, correct.after(), correct.proposedFlows(), List.of(admission, admission), 12)));
        var weaker = List.of(generator(0, 6, 3), consumer(1, 6));
        assertFalse(SlimeworksEnergyAudit.accepts(weaker,
                fake(correct, correct.after(), correct.proposedFlows(), correct.admittedConsumers(), 6)));
    }

    @Test void capacitorCannotChargeAndDischargeWithinTheSameTick() {
        var nodes = List.of(generator(0, 4, 4), capacitor(1, 4, 4, 4), consumer(2, 4));
        var before = planned(nodes);
        var after = new HashMap<>(before.before());
        after.put(id(0), 0L);
        var fakeFlow = List.of(
                new SlimeworksEnergyNetwork.Flow(id(1), id(2), 4),
                new SlimeworksEnergyNetwork.Flow(id(0), id(1), 4));
        var fake = new SlimeworksEnergyNetwork.Plan(SlimeworksEnergyNetwork.Status.PLANNED,
                before.before(), after, fakeFlow,
                List.of(new SlimeworksEnergyNetwork.Admission(id(2), 4)), 4, nodes.size());
        assertFalse(SlimeworksEnergyAudit.accepts(nodes, fake));
    }

    @Test void newOrMissingOwnerCannotAdoptBalancesFromPriorPlan() {
        var nodes = sample();
        var plan = planned(nodes);
        var replacement = new ArrayList<>(nodes);
        replacement.set(0, new SlimeworksEnergyNetwork.Node(new UUID(44, 999),
                WORLD, 0, 70, 0, SlimeworksEnergyNetwork.Kind.GENERATOR, 10, 20, 0, 7, 0, 0));
        assertFalse(SlimeworksEnergyAudit.accepts(replacement, plan));
        assertFalse(SlimeworksEnergyAudit.accepts(nodes.subList(1, nodes.size()), plan));
        assertFalse(SlimeworksEnergyAudit.accepts(nodes, null));
    }

    @Test void forgedCandidateCannotBypassIndependentAudit() {
        var nodes = List.of(generator(0, 6, 6), consumer(1, 6));
        var plan = planned(nodes);
        var snap = new SlimeworksEnergyTopology.Snapshot(
                SlimeworksEnergyTopology.Status.COMPLETE, 3, nodes, 11);
        var valid = new SlimeworksEnergyPreflight.Candidate(
                new SlimeworksEnergyTopology.Position(WORLD, 0, 70, 0), snap, plan, 0);
        assertNotNull(valid);
        var wrong = fake(plan, plan.after(),
                List.of(new SlimeworksEnergyNetwork.Flow(id(0), id(1), 5)),
                plan.admittedConsumers(), 6);
        assertThrows(IllegalArgumentException.class, () ->
                new SlimeworksEnergyPreflight.Candidate(
                        new SlimeworksEnergyTopology.Position(WORLD, 0, 70, 0),
                        snap, wrong, 0));
    }
}
