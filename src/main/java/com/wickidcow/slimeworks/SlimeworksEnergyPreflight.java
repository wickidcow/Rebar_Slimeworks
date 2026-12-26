package com.wickidcow.slimeworks;

import java.util.Objects;

/**
 * Read-only bridge from a physically observed, bounded Slimeworks component
 * to its independent integer-energy allocator.
 *
 * Neither a successful proposal nor revalidation is permission to debit:
 * durable owner/tick CAS, inventory and fuel receipts, and final same-owner
 * world admission are not implemented by this class.
 *
 * No Bukkit, Rebar electricity, filesystem, scheduler or chunk loads here.
 * The future Reader must authenticate installations and loaded boundaries.
 */
final class SlimeworksEnergyPreflight {
    enum Status {
        PLANNED, NO_WORK, EMPTY, UNKNOWN, INVALID, TOO_LARGE, STALE, BUDGET_EXCEEDED
    }

    enum Freshness { CURRENT, STALE, UNKNOWN, INVALID, TOO_LARGE }

    /**
     * A reproducible candidate, NOT an energy receipt. Retaining it and
     * calling preflight/revalidate again must never confer debit authority.
     */
    record Candidate(SlimeworksEnergyTopology.Position seed,
                     SlimeworksEnergyTopology.Snapshot snapshot,
                     SlimeworksEnergyNetwork.Plan plan, long tick) {
        Candidate {
            Objects.requireNonNull(seed);
            Objects.requireNonNull(snapshot);
            Objects.requireNonNull(plan);
            if (tick < 0 || snapshot.status() != SlimeworksEnergyTopology.Status.COMPLETE ||
                    (plan.status() != SlimeworksEnergyNetwork.Status.PLANNED &&
                     plan.status() != SlimeworksEnergyNetwork.Status.NO_WORK) ||
                    plan.examinedNodes() != snapshot.nodes().size() ||
                    plan.before().size() != snapshot.nodes().size() ||
                    !plan.before().keySet().equals(plan.after().keySet())) {
                throw new IllegalArgumentException("Inconsistent energy preflight candidate");
            }
            for (var node : snapshot.nodes()) {
                if (!Objects.equals(plan.before().get(node.installation()), node.stored()))
                    throw new IllegalArgumentException("Energy plan does not match observed owner balances");
            }
            if (!SlimeworksEnergyAudit.accepts(snapshot.nodes(), plan))
                throw new IllegalArgumentException("Energy plan failed independent conservation audit");
        }
    }

    record Result(Status status, Candidate candidate) {
        Result {
            Objects.requireNonNull(status);
            boolean accepted = status == Status.PLANNED || status == Status.NO_WORK;
            if (accepted != (candidate != null))
                throw new IllegalArgumentException("Refused energy plan must not expose a candidate");
        }
    }

    private SlimeworksEnergyPreflight() {}

    /**
     * One discovery and one immutable allocation on the caller's owner thread.
     * Only the Reader can establish that all neighboring chunks/tiles were
     * positively observed; a caller cannot pass a forged "complete" boolean.
     */
    static Result propose(SlimeworksEnergyTopology.Position seed,
                          SlimeworksEnergyTopology.Reader reader, long tick) {
        // Standalone previews have no durable owner. Retain their tick-based ordering.
        return propose(seed, reader, tick, tick);
    }

    static Result propose(SlimeworksEnergyTopology.Position seed,
                          SlimeworksEnergyTopology.Reader reader, long tick, long turn) {
        if (seed == null || reader == null || tick < 0 || turn < 0)
            return rejected(Status.INVALID);
        var snapshot = SlimeworksEnergyTopology.discover(seed, reader);
        if (snapshot.status() != SlimeworksEnergyTopology.Status.COMPLETE)
            return rejected(topologyStatus(snapshot.status()));
        try {
            var plan = SlimeworksEnergyNetwork.propose(snapshot.nodes(), turn, true);
            // Discovery checks revision at both ends, but the allocator may
            // also have run while the source snapshot changed.
            if (reader.revision() != snapshot.revision())
                return rejected(Status.STALE);
            Status status = planStatus(plan.status());
            if (status != Status.PLANNED && status != Status.NO_WORK)
                return rejected(status);
            if (!SlimeworksEnergyAudit.accepts(snapshot.nodes(), plan))
                return rejected(Status.INVALID);
            return new Result(status, new Candidate(seed, snapshot, plan, tick));
        } catch (RuntimeException uncertain) {
            // A failed read or internal inconsistency may never authorize
            // a partial allocation. The production adapter must log it.
            return rejected(Status.UNKNOWN);
        }
    }

    /**
     * Bounded second observation at the prospective commit boundary. Detects
     * replacement owners, changed balances, topology changes and stale
     * revisions, even if a faulty Reader forgot to increase its revision.
     *
     * CURRENT is *still not a commit*, one-use receipt or durability proof.
     * The future owning store must atomically compare-and-set its durable
     * revision and complete debit state after this check.
     */
    static Freshness revalidate(Candidate candidate, SlimeworksEnergyTopology.Reader reader) {
        if (candidate == null || reader == null) return Freshness.INVALID;
        try {
            if (reader.revision() != candidate.snapshot().revision())
                return Freshness.STALE;
            var observed = SlimeworksEnergyTopology.discover(candidate.seed(), reader);
            return switch (observed.status()) {
                case COMPLETE -> observed.revision() == candidate.snapshot().revision() &&
                        observed.nodes().equals(candidate.snapshot().nodes())
                        ? Freshness.CURRENT : Freshness.STALE;
                case STALE -> Freshness.STALE;
                case UNKNOWN -> Freshness.UNKNOWN;
                case INVALID, EMPTY -> Freshness.INVALID;
                case TOO_LARGE -> Freshness.TOO_LARGE;
            };
        } catch (RuntimeException uncertain) {
            return Freshness.UNKNOWN;
        }
    }

    private static Result rejected(Status status) {
        return new Result(status, null);
    }

    private static Status topologyStatus(SlimeworksEnergyTopology.Status status) {
        return switch (status) {
            case COMPLETE, INVALID -> Status.INVALID;
            case EMPTY -> Status.EMPTY;
            case UNKNOWN -> Status.UNKNOWN;
            case TOO_LARGE -> Status.TOO_LARGE;
            case STALE -> Status.STALE;
        };
    }

    private static Status planStatus(SlimeworksEnergyNetwork.Status status) {
        return switch (status) {
            case PLANNED -> Status.PLANNED;
            case NO_WORK -> Status.NO_WORK;
            case UNKNOWN_TOPOLOGY -> Status.UNKNOWN;
            case INVALID_TOPOLOGY -> Status.INVALID;
            case TOO_LARGE -> Status.TOO_LARGE;
            case BUDGET_EXCEEDED -> Status.BUDGET_EXCEEDED;
        };
    }
}
