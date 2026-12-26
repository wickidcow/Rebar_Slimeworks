package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Original Slimeworks energy allocation; no Rebar electrical node involved. */
class SlimeworksEnergyNetworkTest {
    private static final UUID WORLD = UUID.fromString("f087ec28-6801-4e24-a943-82a8f51de436");
    private static UUID id(int x) {
        return UUID.nameUUIDFromBytes(("slimeworks-energy-" + x).getBytes(StandardCharsets.UTF_8));
    }
    private static SlimeworksEnergyNetwork.Node generator(int x, long stored, long cap, long output) {
        return node(x, SlimeworksEnergyNetwork.Kind.GENERATOR, stored, cap, 0, output, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node capacitor(int x, long stored, long cap, long input, long output) {
        return node(x, SlimeworksEnergyNetwork.Kind.CAPACITOR, stored, cap, input, output, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node consumer(int x, long cost, int priority) {
        return node(x, SlimeworksEnergyNetwork.Kind.CONSUMER, 0, 0, 0, 0, cost, priority);
    }
    private static SlimeworksEnergyNetwork.Node cable(int x) {
        return node(x, SlimeworksEnergyNetwork.Kind.CABLE, 0, 0, 0, 0, 0, 0);
    }
    private static SlimeworksEnergyNetwork.Node node(int x, SlimeworksEnergyNetwork.Kind kind,
                  long stored, long cap, long input, long output, long demand, int priority) {
        return new SlimeworksEnergyNetwork.Node(id(x), WORLD, x, 64, 0,
                kind, stored, cap, input, output, demand, priority);
    }
    private static SlimeworksEnergyNetwork.Plan plan(long tick, SlimeworksEnergyNetwork.Node... nodes) {
        return SlimeworksEnergyNetwork.propose(List.of(nodes), tick, true);
    }
    private static long remaining(SlimeworksEnergyNetwork.Plan p, int x) {
        return p.after().get(id(x));
    }

    @Test void allOrNothingAcrossMultipleSourcesConservesAndHasNoExternalSideEffects() {
        var g1=generator(0,3,10,3); var wire=cable(1);
        var g2=generator(2,4,10,4);var load=consumer(3,7,0);
        var first=plan(5,g1,wire,g2,load);
        assertEquals(SlimeworksEnergyNetwork.Status.PLANNED, first.status());
        assertEquals(7,first.consumedUnits());
        assertEquals(2,first.proposedFlows().size());
        assertEquals(1,first.admittedConsumers().size());
        assertEquals(7,first.admittedConsumers().get(0).cost());
        assertEquals(0,remaining(first,0));
        assertEquals(0,remaining(first,2));
        assertEquals(3,g1.stored());assertEquals(4,g2.stored());
        assertEquals(first,plan(5,g1,wire,g2,load));
    }

    @Test void rejectedPriorityLoadCannotChargeGeneratorOrStarveLaterSmallLoad() {
        var p=plan(7,generator(0,5,10,5),consumer(1,7,0),consumer(2,5,1));
        assertEquals(SlimeworksEnergyNetwork.Status.PLANNED,p.status());
        assertEquals(5,p.consumedUnits());
        assertEquals(id(2),p.admittedConsumers().get(0).consumerInstallation());
        assertEquals(0,remaining(p,0));
        assertEquals(1,p.proposedFlows().size());
        assertEquals(id(2),p.proposedFlows().get(0).toInstallation());
    }

    @Test void stableEqualPriorityConsumersRotateByMonotonicOwnerTick() {
        var args=new SlimeworksEnergyNetwork.Node[]{generator(0,5,5,5),consumer(1,5,0),consumer(2,5,0)};
        var first=plan(0,args);var next=plan(1,args);
        assertEquals(1,first.admittedConsumers().size());
        assertEquals(1,next.admittedConsumers().size());
        assertNotEquals(first.admittedConsumers().get(0).consumerInstallation(),
                next.admittedConsumers().get(0).consumerInstallation());
        assertEquals(5,first.consumedUnits());assertEquals(5,next.consumedUnits());
        assertEquals(0,remaining(first,0));
    }

    @Test void spareGeneratedBufferChargesCapacitorWithoutMintingPower() {
        var p=plan(1,generator(0,10,10,5),capacitor(1,2,10,3,2),consumer(2,4,0));
        assertEquals(SlimeworksEnergyNetwork.Status.PLANNED,p.status());
        assertEquals(5,remaining(p,0)); // 4 consumption + 1 capacitor intake
        assertEquals(3,remaining(p,1));
        assertEquals(4,p.consumedUnits());
        assertEquals(2,p.proposedFlows().size());
        assertEquals(12, p.before().get(id(0)) + p.before().get(id(1)));
        assertEquals(8, remaining(p,0)+remaining(p,1));
        assertEquals(id(1),p.proposedFlows().get(1).toInstallation());
    }

    @Test void capacitorDischargeIsNotRechargedInSamePlan() {
        var p=plan(0,generator(0,5,10,3),capacitor(1,5,10,4,2),consumer(2,5,0));
        assertEquals(SlimeworksEnergyNetwork.Status.PLANNED,p.status());
        assertEquals(2,remaining(p,0));
        assertEquals(3,remaining(p,1));
        assertEquals(5,p.consumedUnits());
        assertEquals(2,p.proposedFlows().size());
        assertFalse(p.proposedFlows().stream().anyMatch(f->f.toInstallation().equals(id(1))));
    }

    @Test void noSupplyNeverAdmitsConsumerOrCreatesEnergy() {
        var p=plan(0,generator(0,0,10,5),consumer(1,5,0));
        assertEquals(SlimeworksEnergyNetwork.Status.NO_WORK,p.status());
        assertEquals(p.before(),p.after());
        assertEquals(List.of(),p.proposedFlows());
        assertEquals(List.of(),p.admittedConsumers());
    }

    @Test void rateLimitsAndBackpressurePreserveExactSupply() {
        var p=plan(0,generator(0,40,40,4),capacitor(1,9,10,2,1),consumer(2,6,0));
        // Generator maxOut 4 plus capacitor maxOut 1 cannot fully fund 6.
        // The rejected consumer spends zero; one buffered unit can still
        // move into the capacitor because that transfer is independent.
        assertEquals(SlimeworksEnergyNetwork.Status.PLANNED,p.status());
        assertEquals(0,p.consumedUnits());
        assertEquals(39,remaining(p,0));
        assertEquals(10,remaining(p,1));
    }

    @Test void disconnectedOrUnknownTopologyNeverProducesAnAdmission() {
        var src=generator(0,5,5,5);var distant=consumer(10,5,0);
        assertEquals(SlimeworksEnergyNetwork.Status.UNKNOWN_TOPOLOGY,
                SlimeworksEnergyNetwork.propose(List.of(src,distant),0,false).status());
        assertEquals(SlimeworksEnergyNetwork.Status.INVALID_TOPOLOGY,plan(0,src,distant).status());
        assertEquals(SlimeworksEnergyNetwork.Status.INVALID_TOPOLOGY,plan(0,src,src).status());
        assertEquals(SlimeworksEnergyNetwork.Status.INVALID_TOPOLOGY,
                SlimeworksEnergyNetwork.propose(List.of(src,consumer(0,5,0)),0,true).status());
        assertEquals(SlimeworksEnergyNetwork.Status.INVALID_TOPOLOGY,
                SlimeworksEnergyNetwork.propose(null,0,true).status());
        assertEquals(SlimeworksEnergyNetwork.Status.INVALID_TOPOLOGY,
                SlimeworksEnergyNetwork.propose(List.of(src),-1,true).status());
        assertEquals(SlimeworksEnergyNetwork.Status.INVALID_TOPOLOGY,
                SlimeworksEnergyNetwork.propose(List.of(src, new SlimeworksEnergyNetwork.Node(
                        id(10),UUID.randomUUID(),1,64,0,SlimeworksEnergyNetwork.Kind.CABLE,0,0,0,0,0,0)),0,true).status());
    }

    @Test void budgetsRejectOversizedOrTooManyCandidateAllocationsWithNoPartialPlan() {
        var oversized=new ArrayList<SlimeworksEnergyNetwork.Node>();
        for(int x=0;x<257;x++)oversized.add(cable(x));
        assertEquals(SlimeworksEnergyNetwork.Status.TOO_LARGE,
                SlimeworksEnergyNetwork.propose(oversized,0,true).status());
        var expensive=new ArrayList<SlimeworksEnergyNetwork.Node>();
        for(int x=0;x<128;x++)expensive.add(generator(x,0,1,1));
        for(int x=128;x<256;x++)expensive.add(consumer(x,1,0));
        var result=SlimeworksEnergyNetwork.propose(expensive,0,true);
        assertEquals(SlimeworksEnergyNetwork.Status.BUDGET_EXCEEDED,result.status());
        assertEquals(0,result.consumedUnits());
        assertTrue(result.before().isEmpty());assertTrue(result.proposedFlows().isEmpty());
    }

    @Test void malformedRoleAndOverflowStateIsRefusedAtConstruction() {
        assertThrows(IllegalArgumentException.class,()->node(0,SlimeworksEnergyNetwork.Kind.CABLE,1,1,0,0,0,0));
        assertThrows(IllegalArgumentException.class,()->generator(0,11,10,5));
        assertThrows(IllegalArgumentException.class,()->capacitor(0,5,4,1,1));
        assertThrows(IllegalArgumentException.class,()->consumer(0,0,0));
        assertThrows(IllegalArgumentException.class,()->consumer(0,1,-1));
        assertThrows(IllegalArgumentException.class,()->generator(0,1,Long.MAX_VALUE,Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class,()->new SlimeworksEnergyNetwork.Node(id(0),WORLD,30_000_001,64,0,
                SlimeworksEnergyNetwork.Kind.CABLE,0,0,0,0,0,0));
    }

    @Test void purePlansDoNotExposeMutableSnapshotsOrReservePowerTwice() {
        var gen=generator(0,6,6,6);var load=consumer(1,5,0);
        var plan=plan(0,gen,load);
        assertThrows(UnsupportedOperationException.class,()->plan.after().put(id(0),999L));
        assertThrows(UnsupportedOperationException.class,()->plan.admittedConsumers().clear());
        assertThrows(UnsupportedOperationException.class,()->plan.proposedFlows().clear());
        assertEquals(1,remaining(plan,0));
        assertEquals(plan,plan(0,gen,load));
        // A future owner must write and read an exact revision; this no-I/O
        // proposal is reusable and cannot act as an energy-spend receipt.
        assertEquals(6,gen.stored());
    }

    @Test void allFiniteSmallSupplyAndDemandCombinationsConserve() {
        for(long available=0;available<=20;available++) {
            for(long demand=1;demand<=20;demand++) {
                var gen=generator(0,available,20,20);var consumer=consumer(1,demand,0);
                var proposed=plan(0,gen,consumer);
                assertEquals(available>=demand?SlimeworksEnergyNetwork.Status.PLANNED:SlimeworksEnergyNetwork.Status.NO_WORK,
                        proposed.status());
                assertEquals(available-(available>=demand?demand:0),remaining(proposed,0));
                assertEquals(available>=demand?demand:0,proposed.consumedUnits());
            }
        }
    }
}
