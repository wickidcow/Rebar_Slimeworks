package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PoweredTickBudgetTest {
    @Test
    void boundedPerTickAndNoCatchUpOrBackwardsReset() {
        var budget = new PoweredTickBudget(3);
        assertEquals(-1, budget.observedTick());
        assertFalse(budget.tryAcquire(-1));
        for (int i=0;i<3;i++) assertTrue(budget.tryAcquire(10));
        for (int i=0;i<1000;i++) assertFalse(budget.tryAcquire(10));
        assertEquals(3, budget.used());
        assertFalse(budget.tryAcquire(9));
        assertEquals(3, budget.used());
        assertTrue(budget.tryAcquire(11));
        assertEquals(1, budget.used());
        assertEquals(11, budget.observedTick());
        assertTrue(budget.tryAcquire(100000));
        assertEquals(1, budget.used());
        assertFalse(budget.tryAcquire(1));
    }

    @Test
    void configurationIsFiniteAndWorkBudgetHasNoRetainedBacklog() {
        assertThrows(IllegalArgumentException.class, () -> new PoweredTickBudget(0));
        assertThrows(IllegalArgumentException.class, () -> new PoweredTickBudget(-1));
        assertThrows(IllegalArgumentException.class, () -> new PoweredTickBudget(4097));
        var max = new PoweredTickBudget(4096);
        for (int i = 0; i < 4096; i++) assertTrue(max.tryAcquire(0));
        assertFalse(max.tryAcquire(0));
        assertTrue(max.tryAcquire(1));
        assertEquals(1, max.used());
    }
}
