package com.wickidcow.slimeworks;

import com.wickidcow.slimeworks.SlimeworksEnergyFuel.Credit;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Admission;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Flow;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Kind;
import com.wickidcow.slimeworks.SlimeworksEnergyNetwork.Node;
import com.wickidcow.slimeworks.SlimeworksEnergyTickJournal.Intent;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** One paid, in-place smelt on an exclusively owned two-tile component. */
final class ElectricFurnace {
    static final long COAL_UNITS = 10;
    static final long COST = 5;
    static final int SLOT = 4;

    private ElectricFurnace() {}

    // Stable SWR v6 codes. Changing a recipe or its cost requires a new code.
    enum Recipe {
        GLASS(1, "slimeworks:smelt_glass"), STONE(2, "slimeworks:smelt_stone");
        final int code;
        final String id;

        Recipe(int code, String id) {
            this.code = code;
            this.id = id;
        }

        static Recipe decode(int code) throws IOException {
            return switch (code) {
                case 0 -> null;
                case 1 -> GLASS;
                case 2 -> STONE;
                default -> throw new IOException("Unknown electric furnace recipe");
            };
        }
    }

    enum Evidence { INPUT_PRESENT, OUTPUT_PRESENT, UNKNOWN }

    // A diagnostic only. Even a matching input may have been replaced since the debit.
    record Review(UUID operation, UUID installation, Recipe recipe, long chargedUnits, Evidence evidence) {
        long unresolvedUnits() { return evidence == Evidence.OUTPUT_PRESENT ? 0 : chargedUnits; }
    }

    interface Owner extends SlimeworksEnergyFuel.SavedOwner {
        boolean ready(Node consumer, Recipe recipe);
        boolean seal(Node consumer, Recipe recipe);
        boolean sealed(Node consumer, Recipe recipe);
        boolean exchange(Permit permit);
        Evidence inspect(Node consumer, Recipe recipe, String marker);
    }

    @FunctionalInterface
    interface OrderReader {
        Owner forRecipe(Recipe recipe) throws IOException;
    }

    /** Immutable restart evidence only. No tile, callback or delivery permit travels to storage. */
    static final class SavedOrder {
        final Credit credit;
        final Recipe recipe;
        final String reservation;

        private SavedOrder(Credit credit, Recipe recipe, String reservation) {
            this.credit = credit;
            this.recipe = recipe;
            this.reservation = reservation;
        }
    }

    // Quiescent restart only. The owner supplies the saved reservation independently of
    // the worker files. Neither plain input nor the proposed payment selects a recipe.
    static SavedOrder capture(Credit credit, UUID consumer, String reservation, OrderReader reader) {
        if (credit == null || consumer == null || reservation == null || reservation.length() != 64
                || !reservation.matches("[0-9a-f]{64}")) return null;
        var plan = credit.debit().plan();
        var nodes = plan.before().nodes();
        var load = nodes.get(consumer);
        if (nodes.size() != 2 || load == null || load.kind() != Kind.CONSUMER
                || !PoweredFurnaceBatch.pair(credit, nodes.get(plan.input().generator()), load)) return null;
        try {
            Recipe selected = null;
            Owner owner = null;
            for (var recipe : Recipe.values()) {
                var view = reader.forRecipe(recipe);
                if (!view.sealed(load, recipe)) continue;
                if (selected != null) return null;
                selected = recipe;
                owner = view;
            }
            if (owner == null || !plan.matchesSaved(credit.debit(), owner, owner, () -> true)
                    || !owner.sealed(load, selected) || owner.revision() != plan.before().topologyRevision())
                return null;
            return new SavedOrder(credit, selected, reservation);
        } catch (IOException | RuntimeException unavailable) {
            return null;
        }
    }

    // A reservation for another consumer, capacitor or mixed load cannot pay for a smelt.
    static Node consumer(Credit credit, Intent intent) {
        var plan = credit.debit().plan();
        var source = plan.input().generator();
        var nodes = plan.before().nodes();
        if (intent == null || nodes.size() != 2 || !"slimeworks:coal".equals(plan.input().rule())
                || credit.units() != COAL_UNITS || intent.tick() <= plan.tick()
                || intent.consumedUnits() != COST || intent.consumers().size() != 1) return null;
        var id = intent.consumers().getFirst().consumerInstallation();
        var load = nodes.get(id);
        if (load == null || load.kind() != Kind.CONSUMER || load.demand() != COST
                || !intent.consumers().equals(List.of(new Admission(id, COST)))
                || !intent.movements().equals(List.of(new Flow(source, id, COST)))
                || !intent.before().equals(Map.of(source, credit.after(), id, 0L))
                || !intent.after().equals(Map.of(source, credit.after() - COST, id, 0L))) return null;
        return load;
    }

    /** No live reader, inventory or world reference crosses the worker boundary. */
    static final class Request {
        private enum Phase { OPEN, CHECKING, COMMITTING, CHECKING_TILE, WRITING, CLOSED }
        private final AtomicReference<Phase> phase = new AtomicReference<>(Phase.OPEN);
        private final Object ownerKey;
        final SlimeworksEnergyPins.FuelSnapshot snapshot;
        final Credit credit;
        final Node load;
        final Recipe recipe;
        final PoweredWorkJournal.StepTicket step;

        Request(Object ownerKey, SlimeworksEnergyPins.FuelSnapshot snapshot, Credit credit, Node load, Recipe recipe) {
            this.ownerKey = ownerKey;
            this.snapshot = snapshot;
            this.credit = credit;
            this.load = load;
            this.recipe = recipe;
            var work = PoweredWorkJournal.start(credit.debit().plan().operation(), recipe.id, 1, COST);
            step = PoweredWorkJournal.prepareStep(work, COST, true).orElseThrow();
        }

        boolean open() { return phase.get() == Phase.OPEN; }
        boolean begin() { return phase.compareAndSet(Phase.OPEN, Phase.CHECKING); }
        boolean commit() { return phase.compareAndSet(Phase.CHECKING, Phase.COMMITTING); }
        void cancel() { phase.set(Phase.CLOSED); }

        // Cancellation during a force cannot undo the debit. It still vetoes the tile write.
        boolean deliver(Object key, SlimeworksEnergyPins.Payment payment, Owner owner) {
            if (key != ownerKey || Thread.currentThread() != snapshot.authority.owner()
                    || payment.request() != this || !phase.compareAndSet(Phase.COMMITTING, Phase.CHECKING_TILE))
                return false;
            try {
                var plan = credit.debit().plan();
                if (!plan.matchesSaved(credit.debit(), owner, owner, () -> phase.get() == Phase.CHECKING_TILE)
                        || !owner.ready(load, recipe) || phase.get() != Phase.CHECKING_TILE) return false;
                var paid = PoweredWorkJournal.confirmStep(step.pending(), step, payment.units());
                var delivery = PoweredWorkJournal.prepareDelivery(paid, true).orElseThrow();
                var permit = new Permit(this, payment.pin().sha256());
                boolean exchanged = owner.exchange(permit) && phase.get() == Phase.WRITING;
                return PoweredWorkJournal.confirmDelivery(delivery.pending(), delivery, exchanged).phase()
                        == PoweredWorkJournal.Phase.DELIVERED;
            } catch (RuntimeException uncertain) {
                return false;
            } finally {
                cancel();
            }
        }
    }

    static String pending(Credit credit, Node load, Recipe recipe) {
        var plan = credit.debit().plan();
        return plan.operation() + "/" + recipe.code + "/" + plan.before().componentEpoch()
                + "/" + plan.input().generator() + "/" + load.installation();
    }

    static String marker(UUID operation, Recipe recipe, String pin) {
        return operation + "/" + recipe.code + "/" + pin;
    }

    /** Valid only within the one owner callback and only immediately before the tile edit. */
    static final class Permit {
        private final Request request;
        private final String pin;
        private final Thread owner = Thread.currentThread();

        private Permit(Request request, String pin) {
            this.request = request;
            this.pin = pin;
        }

        Node load() { return request.load; }
        Recipe recipe() { return request.recipe; }
        String pending() { return ElectricFurnace.pending(request.credit, load(), recipe()); }
        String marker() { return ElectricFurnace.marker(request.credit.debit().plan().operation(), recipe(), pin); }

        boolean claim() {
            return Thread.currentThread() == owner
                    && request.phase.compareAndSet(Request.Phase.CHECKING_TILE, Request.Phase.WRITING);
        }
    }
}
