package com.wickidcow.slimeworks;

import java.util.List;
import java.util.UUID;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;

/** One click, one local inventory, no persistent charge or restart delivery ticket. */
final class CoexistencePower {
    static final int BATCH = 2;

    private CoexistencePower() {}

    // IDs are transient in this single transaction. No node enters the persistent installation ledger.
    static boolean funded(UUID world, int x, int y, int z, long units) {
        UUID generator = new UUID(0, 1);
        UUID furnace = new UUID(0, 2);
        long cost = ElectricFurnace.COST * BATCH;
        if (units != ElectricFurnace.COAL_UNITS || cost != units) return false;
        var source = new Node(generator, world, x, y, z, Kind.GENERATOR, units, units, 0, units, 0, 0);
        var load = new Node(furnace, world, x, y + 1, z, Kind.CONSUMER, 0, 0, 0, 0, cost, 0);
        var plan = SlimeworksEnergyNetwork.propose(List.of(source, load), 0, true);
        return plan.status() == SlimeworksEnergyNetwork.Status.PLANNED
                && plan.consumedUnits() == units && plan.after().get(generator) == 0L
                && plan.admittedConsumers().equals(List.of(new SlimeworksEnergyNetwork.Admission(furnace, cost)));
    }
}
