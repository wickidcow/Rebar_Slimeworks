package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.ElectricFurnace.Recipe;
import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Intent;

import java.util.List;
import java.util.function.BooleanSupplier;

import static com.wickidcow.slimeworks.ElectricFurnace.COAL_UNITS;
import static com.wickidcow.slimeworks.ElectricFurnace.COST;

/** Closed two-carrier continuation of one permanently fenced SWR v6 payment. */
record PoweredFurnaceBatch(Credit credit, Node source, Node load, Recipe recipe, String receipt) {
    enum Action { RECOVER, BURN, SMELT, IDLE, BLOCKED }

    interface Owner {
        Result advance(PoweredFurnaceBatch batch, BooleanSupplier current);
    }

    record Result(Action action, int burned, int completed, long remaining) {
        static final Result BLOCKED = new Result(Action.BLOCKED, 0, 0, -1);
    }

    static PoweredFurnaceBatch paid(Credit credit, SlimeworksEnergyPins.FuelReview row) {
        if (row == null || row.paidRecipe() == null) return null;
        var plan = credit.debit().plan();
        var source = plan.before().nodes().get(plan.input().generator());
        var load = recoverableConsumer(credit, row.reservation());
        if (load == null || !row.operation().equals(plan.operation())) return null;
        return new PoweredFurnaceBatch(credit, source, load, row.paidRecipe(),
                ElectricFurnace.marker(row.operation(), row.paidRecipe(), row.rosterSha256()));
    }

    /** New orders and payments must qualify for the same recovery path.
     * Keep ElectricFurnace.consumer available for inspecting older v6 debits. */
    static Node recoverableConsumer(Credit credit, Intent reservation) {
        var plan = credit.debit().plan();
        var source = plan.before().nodes().get(plan.input().generator());
        var load = ElectricFurnace.consumer(credit, reservation);
        return pair(credit, source, load) ? load : null;
    }

    static boolean pair(Credit credit, Node source, Node load) {
        return credit.before() == 0 && credit.units() == COAL_UNITS
                && "slimeworks:coal".equals(credit.debit().plan().input().rule())
                && load != null && load.demand() == COST && source.world().equals(load.world())
                && (source.x() >> 4) == (load.x() >> 4) && (source.z() >> 4) == (load.z() >> 4)
                && Math.abs(source.x() - load.x()) + Math.abs(source.y() - load.y())
                   + Math.abs(source.z() - load.z()) == 1;
    }

    /** Counts include the original coal and the prepaid job. Never debit that job again. */
    Result next(int burned, int completed, int queued) {
        int supplied = credit.debit().plan().input().count();
        if (burned < 1 || burned > supplied || completed < 0 || completed > 64
                || queued < 0 || queued > 64 - completed) return Result.BLOCKED;
        if (completed == 0) {
            return burned == 1 && queued == 0
                    ? new Result(Action.RECOVER, 1, 1, credit.after() - COST) : Result.BLOCKED;
        }
        long available = burned * COAL_UNITS - completed * COST;
        if (available < 0 || available > COAL_UNITS || available > source.capacity()) return Result.BLOCKED;
        if (queued == 0 || (available == 0 && burned == supplied))
            return new Result(Action.IDLE, burned, completed, available);
        if (available == 0) {
            // Confirm the next full demand before committing fuel.
            if (!admits(COAL_UNITS, completed)) return Result.BLOCKED;
            return new Result(Action.BURN, burned + 1, completed, COAL_UNITS);
        }
        if (!admits(available, completed)) return Result.BLOCKED;
        return new Result(Action.SMELT, burned, completed + 1, available - COST);
    }

    private boolean admits(long stored, int turn) {
        if (stored > source.capacity()) return false;
        var charged = new Node(source.installation(), source.world(), source.x(), source.y(), source.z(),
                source.kind(), stored, source.capacity(), source.maxInput(), source.maxOutput(),
                source.demand(), source.priority());
        var nodes = List.of(charged, load);
        var proposal = SlimeworksEnergyNetwork.propose(nodes, turn, true);
        return SlimeworksEnergyAudit.accepts(nodes, proposal) && proposal.consumedUnits() == COST
                && proposal.after().get(source.installation()) == stored - COST;
    }
}
