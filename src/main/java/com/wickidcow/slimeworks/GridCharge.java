package com.wickidcow.slimeworks;

/** Energy is always a whole number of coal units. Never issue partial work or bank an unpaid remainder. */
record GridCharge(int stored, int capacity) {
    static final int UNIT = Math.toIntExact(ElectricFurnace.COAL_UNITS);

    GridCharge {
        if (capacity < 0 || stored < 0 || stored > capacity || stored % UNIT != 0 || capacity % UNIT != 0)
            throw new IllegalArgumentException("Invalid capacitor state");
    }

    record Payment(int coal, int remaining) {}

    Payment plan(int loads) {
        if (loads < 0 || loads > CoexistenceGrid.MAX_LOADS) throw new IllegalArgumentException();
        if (loads == 0) return capacity - stored >= UNIT ? new Payment(1, stored + UNIT) : null;
        int discharge = Math.min(loads, stored / UNIT);
        return new Payment(loads - discharge, stored - discharge * UNIT);
    }
}
