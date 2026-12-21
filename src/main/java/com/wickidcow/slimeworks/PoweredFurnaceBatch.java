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
    enum Action { RECOVER, BURN, SMELT, IDLE, BLOCKED, UNCERTAIN }

    interface Owner {
        Result advance(PoweredFurnaceBatch batch, Visit current);

        default Result inspectDelivered(PoweredFurnaceBatch batch, BooleanSupplier current) {
            return Result.BLOCKED;
        }

        default Result inspectExhausted(PoweredFurnaceBatch batch, BooleanSupplier current) {
            return Result.BLOCKED;
        }
    }

    record Result(Action action, int burned, int completed, long remaining) {
        // BLOCKED alone may describe a clean preflight refusal. UNCERTAIN must
        // outlive this reader because a fresh one has no progress history.
        static final Result UNCERTAIN = new Result(Action.UNCERTAIN, 0, 0, -1);
        static final Result BLOCKED = new Result(Action.BLOCKED, 0, 0, -1);

        boolean advanced() {
            return action == Action.RECOVER || action == Action.BURN || action == Action.SMELT;
        }
    }

    @FunctionalInterface
    interface Update {
        boolean writeAndVerify(Result next, int queuedAfter);
    }

    // The owner can submit stock once during this visit. Retaining the visit
    // must not give an old reader access to a later enrollment step.
    static final class Visit implements BooleanSupplier {
        private final BooleanSupplier current;
        private final PoweredFurnaceBatch batch;
        private final Progress progress;
        private boolean used;

        Visit(BooleanSupplier current, PoweredFurnaceBatch batch, Progress progress) {
            this.current = current;
            this.batch = batch;
            this.progress = progress;
        }

        @Override public boolean getAsBoolean() {
            return current.getAsBoolean();
        }

        Result advance(int burned, int completed, int queued, Update update) {
            if (used || !getAsBoolean()) return Result.BLOCKED;
            used = true;
            return progress.advance(batch, burned, completed, queued, update);
        }
    }

    // One enrollment, one owner thread. A clean idle observation also
    // establishes a baseline, even if this reader made no physical edit.
    static final class Progress {
        private PoweredFurnaceBatch batch;
        private Result last;
        private int expectedQueue;
        private boolean stopped;

        // A saved first output is already an observation. Never let a rollback
        // between admission and the first worker reply look like a new input.
        void delivered(PoweredFurnaceBatch observed) {
            if (last != null || stopped) throw new IllegalStateException("Already observed furnace");
            batch = observed;
            last = observed.next(1, 1, 0);
        }

        Result advance(PoweredFurnaceBatch observed, int burned, int completed, int queued, Update update) {
            if (stopped) return Result.BLOCKED;
            if (last != null) {
                // Only the first output has no sealed queue count yet.
                boolean idle = last.action() == Action.IDLE;
                boolean fill = idle && completed == 1 && expectedQueue == 0;
                if (!batch.equals(observed) || last.burned() != burned || last.completed() != completed
                        || (!fill && queued != expectedQueue)) {
                    stopped = true;
                    // A fresh job has no steps yet. Preserve the quarantine
                    // even if the mismatch was its very first observation.
                    return idle ? Result.UNCERTAIN : Result.BLOCKED;
                }
            }
            var next = observed.next(burned, completed, queued);
            if (next.action() == Action.BLOCKED) return next;
            int remaining = next.action() == Action.SMELT ? queued - 1 : queued;
            if (next.advanced()) {
                stopped = true;
                if (!update.writeAndVerify(next, remaining)) return Result.UNCERTAIN;
            }
            batch = observed;
            last = next;
            expectedQueue = remaining;
            stopped = false;
            return next;
        }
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

    Result exhausted() {
        int supplied = credit.debit().plan().input().count();
        long total = supplied * COAL_UNITS;
        if (total % COST != 0 || total / COST > 64) return Result.BLOCKED;
        return new Result(Action.IDLE, supplied, (int) (total / COST), 0);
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
        // Only BURN can leave a full coal credit. It requires and preserves
        // queued input until a smelt spends part of that credit.
        if (available == COAL_UNITS && queued == 0) return Result.BLOCKED;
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
