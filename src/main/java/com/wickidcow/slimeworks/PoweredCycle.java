package com.wickidcow.slimeworks;

/**
 * Pure, immutable planning state for one future powered-machine recipe.
 * No server access, item mutation, scheduler or network ownership.
 * One call proposes at most one work step; the caller must commit the
 * exact energy debit before adopting the returned state.
 */
record PoweredCycle(int totalSteps, int completedSteps, long energyPerStep) {
    PoweredCycle {
        if (totalSteps <= 0 || completedSteps < 0 || completedSteps > totalSteps
                || energyPerStep <= 0 || energyPerStep > Long.MAX_VALUE / totalSteps) {
            throw new IllegalArgumentException("Invalid powered recipe state");
        }
    }

    enum Status { OUTPUT_BLOCKED, NEEDS_ENERGY, ADVANCE, READY_TO_DELIVER }

    record Plan(Status status, PoweredCycle next, long energyDebit) {}

    long totalEnergy() {
        return totalSteps * energyPerStep;
    }

    long consumedEnergy() {
        return completedSteps * energyPerStep;
    }

    boolean complete() {
        return completedSteps == totalSteps;
    }

    /**
     * A blocked output pauses all work. Completion is not delivery: the
     * finished state remains unchanged until the inventory transaction
     * succeeds. Repeated planning never performs work or spends energy.
     */
    Plan plan(long availableEnergy, boolean outputReady) {
        if (availableEnergy < 0) {
            throw new IllegalArgumentException("Negative available energy");
        }
        if (!outputReady) {
            return new Plan(Status.OUTPUT_BLOCKED, this, 0);
        }
        if (complete()) {
            return new Plan(Status.READY_TO_DELIVER, this, 0);
        }
        if (availableEnergy < energyPerStep) {
            return new Plan(Status.NEEDS_ENERGY, this, 0);
        }
        return new Plan(Status.ADVANCE,
                new PoweredCycle(totalSteps, completedSteps + 1, energyPerStep),
                energyPerStep);
    }
}
