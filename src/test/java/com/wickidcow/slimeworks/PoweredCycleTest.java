package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PoweredCycleTest {
    @Test
    void exactEnergyAndOneStepPerPlan() {
        var cycle = new PoweredCycle(3, 0, 7);
        var first = cycle.plan(Long.MAX_VALUE, true);
        assertEquals(PoweredCycle.Status.ADVANCE, first.status());
        assertEquals(7, first.energyDebit());
        assertEquals(1, first.next().completedSteps());
        assertEquals(0, cycle.completedSteps());
        assertEquals(first, cycle.plan(7, true));
        var second = first.next().plan(7, true);
        var third = second.next().plan(7, true);
        assertTrue(third.next().complete());
        assertEquals(21, third.next().consumedEnergy());
        assertEquals(21, cycle.totalEnergy());
        assertEquals(21, first.energyDebit() + second.energyDebit() + third.energyDebit());
    }

    @Test
    void blockedOutputAndStarvationPreservePartialWork() {
        var cycle = new PoweredCycle(4, 2, 10);
        var blocked = cycle.plan(100, false);
        assertEquals(PoweredCycle.Status.OUTPUT_BLOCKED, blocked.status());
        assertSame(cycle, blocked.next());
        assertEquals(0, blocked.energyDebit());
        var starved = cycle.plan(9, true);
        assertEquals(PoweredCycle.Status.NEEDS_ENERGY, starved.status());
        assertSame(cycle, starved.next());
        assertEquals(0, starved.energyDebit());
        assertEquals(3, cycle.plan(10, true).next().completedSteps());
    }

    @Test
    void completedWorkNeverChargesAgainWhileWaitingForDelivery() {
        var done = new PoweredCycle(2, 2, 5);
        for (int attempt = 0; attempt < 100; attempt++) {
            var blocked = done.plan(0, false);
            assertEquals(PoweredCycle.Status.OUTPUT_BLOCKED, blocked.status());
            assertSame(done, blocked.next());
            assertEquals(0, blocked.energyDebit());
            var ready = done.plan(0, true);
            assertEquals(PoweredCycle.Status.READY_TO_DELIVER, ready.status());
            assertSame(done, ready.next());
            assertEquals(0, ready.energyDebit());
        }
    }

    @Test
    void rejectsMalformedStatesAndOverflow() {
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(2, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(2, 3, 1));
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(2, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(2, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(2, 0, Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> new PoweredCycle(1, 0, 1).plan(-1, true));
        var max = new PoweredCycle(1, 0, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, max.plan(Long.MAX_VALUE, true).next().consumedEnergy());
        var last = new PoweredCycle(Integer.MAX_VALUE, Integer.MAX_VALUE - 1, 1);
        assertTrue(last.plan(1, true).next().complete());
    }

    @Test
    void boundedStateSpaceConservesEnergyAcrossAllSmallTransitions() {
        for (int steps = 1; steps <= 12; steps++) {
            for (int done = 0; done <= steps; done++) {
                for (long rate = 1; rate <= 8; rate++) {
                    var cycle = new PoweredCycle(steps, done, rate);
                    for (long available = 0; available <= 10; available++) {
                        for (boolean ready : new boolean[]{false, true}) {
                            var plan = cycle.plan(available, ready);
                            assertTrue(plan.energyDebit() <= available);
                            assertEquals(plan.energyDebit(),
                                    plan.next().consumedEnergy() - cycle.consumedEnergy());
                            boolean advances = ready && done < steps && available >= rate;
                            assertEquals(done + (advances ? 1 : 0), plan.next().completedSteps());
                            assertEquals(advances ? rate : 0, plan.energyDebit());
                        }
                    }
                }
            }
        }
    }
}
