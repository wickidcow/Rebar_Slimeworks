package com.wickidcow.slimeworks;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Pure numeric prerequisite for future native Rebar electricity.
 *
 * Producer/consumer properties are watts; producer debit callbacks and
 * storage acceptor callbacks are interval-scaled energy. Only actual native
 * test observations may populate this report. The report NEVER grants an
 * energy receipt, starts a machine, or proves inventory/crash durability.
 * Even full numeric conservation cannot authorize production electricity.
 *
 * No Bukkit, Rebar nodes, world access, scheduler, queue or retained state.
 */
public final class RebarEnergyConservationGate {
    private RebarEnergyConservationGate() {}

    private static final int MAX_SAMPLES = 16;
    private static final double ABSOLUTE_EPSILON = 0.000001;
    private static final double RELATIVE_EPSILON = 0.00000001;

    public enum Scenario {
        FUNDED_CONSUMER(20, 10), ZERO_SUPPLY(0, 0), PARTIAL_STORAGE(20, 0),
        COMPETING_FIRST_TICK(20, 10), COMPETING_CACHED_TICK(20, 10),
        FULLY_FUNDED_LOADS(25, 25), MIXED_LOAD_AND_STORAGE(20, 10);

        // Fixed inputs from ElectricityNativeChecks, independent of callback measurements.
        private final int producerWatts;
        private final int fundedWatts;

        Scenario(int producerWatts, int fundedWatts) {
            this.producerWatts = producerWatts;
            this.fundedWatts = fundedWatts;
        }
    }

    public enum Status {
        CONSERVED, INVALID_SAMPLE, UNEXPECTED_STORAGE,
        ACCEPTED_MORE_THAN_OFFERED, STORAGE_OFFER_MISMATCH,
        DEBIT_EXCEEDS_SUPPLY, DEBIT_MISMATCH,
        PROFILE_MISMATCH, STORAGE_ACCEPTANCE_MISMATCH, INTERVAL_MISMATCH
    }

    /** One known single-source native fixture. Funded load is only consumers
     * actually supplied, never a failed partial allocation. Storage offer,
     * acceptance and producer debit are all ENERGY, not watts. */
    public record Sample(Scenario scenario, int intervalTicks, double producerWatts,
                         double fundedConsumerWatts, double offeredStorageEnergy,
                         double acceptedStorageEnergy, double producerDebitedEnergy) {}

    public record Verdict(Scenario scenario, Status status,
                          double expectedDebitEnergy, double measuredDebitEnergy) {
        public Verdict {
            Objects.requireNonNull(scenario);
            Objects.requireNonNull(status);
        }
        public boolean conserved() { return status == Status.CONSERVED; }
    }

    /** Immutable diagnostic only; even true is NOT a machine-activation token. */
    public record Report(boolean completeCoverage, boolean numericallyConserved,
                         List<Verdict> verdicts) {
        public Report { verdicts = List.copyOf(verdicts); }
        public long failures() { return verdicts.stream().filter(v -> !v.conserved()).count(); }
    }

    /**
     * All seven independent cases must be present and conserve. Missing cases,
     * invalid numbers or duplicate evidence cannot be used to silently pass
     * a runtime qualification. No static state or history between invocations.
     */
    public static Report evaluate(List<Sample> observations) {
        if (observations == null || observations.size() > MAX_SAMPLES)
            throw new IllegalArgumentException("Missing or unbounded electricity observations");
        EnumSet<Scenario> seen = EnumSet.noneOf(Scenario.class);
        var verdicts = new ArrayList<Verdict>(observations.size());
        int interval = 0;
        for (Sample sample : observations) {
            if (sample == null || sample.scenario() == null || !seen.add(sample.scenario()))
                throw new IllegalArgumentException("Duplicate or malformed electricity observation");
            var verdict = check(sample);
            if (verdict.status() != Status.INVALID_SAMPLE) {
                if (interval == 0) interval = sample.intervalTicks();
                if (verdict.conserved() && interval != sample.intervalTicks())
                    verdict = reject(sample, Status.INTERVAL_MISMATCH, verdict.expectedDebitEnergy());
            }
            verdicts.add(verdict);
        }
        boolean covered = seen.equals(EnumSet.allOf(Scenario.class));
        boolean conserved = covered && verdicts.stream().allMatch(Verdict::conserved);
        return new Report(covered, conserved, verdicts);
    }

    public static Verdict check(Sample s) {
        Objects.requireNonNull(s, "sample");
        if (s.scenario() == null) throw new IllegalArgumentException("Missing electricity scenario");
        if (s.intervalTicks() < 1 || s.intervalTicks() > 1200 ||
                !nonnegative(s.producerWatts()) || !nonnegative(s.fundedConsumerWatts()) ||
                !nonnegative(s.offeredStorageEnergy()) || !nonnegative(s.acceptedStorageEnergy()) ||
                !nonnegative(s.producerDebitedEnergy()))
            return reject(s, Status.INVALID_SAMPLE, 0);
        double seconds = s.intervalTicks() / 20.0;
        double available = s.producerWatts() * seconds;
        double funded = s.fundedConsumerWatts() * seconds;
        double expected = funded + s.acceptedStorageEnergy();
        if (!Double.isFinite(available) || !Double.isFinite(funded) || !Double.isFinite(expected) ||
                s.fundedConsumerWatts() > s.producerWatts() + ABSOLUTE_EPSILON)
            return reject(s, Status.INVALID_SAMPLE, 0);
        if (s.producerWatts() != s.scenario().producerWatts ||
                s.fundedConsumerWatts() != s.scenario().fundedWatts)
            return reject(s, Status.PROFILE_MISMATCH, expected);
        boolean hasStorage = s.scenario() == Scenario.PARTIAL_STORAGE ||
                s.scenario() == Scenario.MIXED_LOAD_AND_STORAGE;
        if (!hasStorage && (!close(s.offeredStorageEnergy(), 0) ||
                !close(s.acceptedStorageEnergy(), 0)))
            return reject(s, Status.UNEXPECTED_STORAGE, expected);
        if (s.acceptedStorageEnergy() > s.offeredStorageEnergy() +
                tolerance(s.offeredStorageEnergy()))
            return reject(s, Status.ACCEPTED_MORE_THAN_OFFERED, expected);
        // Controlled native fixtures have no limiting wires. Full residual
        // supply should be offered to storage, after funded consumers.
        if (hasStorage && !close(s.offeredStorageEnergy(), available - funded))
            return reject(s, Status.STORAGE_OFFER_MISMATCH, expected);
        if (hasStorage && !close(s.acceptedStorageEnergy(), Math.min(1.0, available - funded)))
            return reject(s, Status.STORAGE_ACCEPTANCE_MISMATCH, expected);
        if (s.producerDebitedEnergy() > available + tolerance(available))
            return reject(s, Status.DEBIT_EXCEEDS_SUPPLY, expected);
        if (!close(expected, s.producerDebitedEnergy()))
            return reject(s, Status.DEBIT_MISMATCH, expected);
        return new Verdict(s.scenario(), Status.CONSERVED, expected, s.producerDebitedEnergy());
    }

    private static Verdict reject(Sample s, Status status, double expected) {
        return new Verdict(s.scenario(), status, expected, s.producerDebitedEnergy());
    }

    private static boolean nonnegative(double x) { return Double.isFinite(x) && x >= 0.0; }
    private static double tolerance(double x) {
        return ABSOLUTE_EPSILON + RELATIVE_EPSILON * Math.abs(x);
    }
    private static boolean close(double a, double b) {
        return Math.abs(a - b) <= tolerance(Math.max(Math.abs(a), Math.abs(b)));
    }
}
