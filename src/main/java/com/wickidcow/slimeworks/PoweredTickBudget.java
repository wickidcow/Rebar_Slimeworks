package com.wickidcow.slimeworks;

/**
 * Constant-space admission gate for a future on-thread machine tick loop.
 * The caller supplies the actual server tick; no scheduler, catch-up queue,
 * per-machine map or chunk load is created by this class.
 */
final class PoweredTickBudget {
    private final int maxOperationsPerTick;
    private long observedTick = -1;
    private int used;

    PoweredTickBudget(int maxOperationsPerTick) {
        if (maxOperationsPerTick < 1 || maxOperationsPerTick > 4096)
            throw new IllegalArgumentException("Unsupported per-tick work limit");
        this.maxOperationsPerTick = maxOperationsPerTick;
    }

    /** Reject stale/replayed ticks rather than resetting the budget backwards. */
    boolean tryAcquire(long tick) {
        if (tick < 0 || tick < observedTick) return false;
        if (tick > observedTick) {
            observedTick = tick;
            used = 0;
        }
        if (used >= maxOperationsPerTick) return false;
        used++;
        return true;
    }

    int used() { return used; }
    long observedTick() { return observedTick; }
}
