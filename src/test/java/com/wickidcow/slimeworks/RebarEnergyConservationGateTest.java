package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.wickidcow.slimeworks.RebarEnergyConservationGate.Scenario.*;
import static com.wickidcow.slimeworks.RebarEnergyConservationGate.Status.*;
import static org.junit.jupiter.api.Assertions.*;

/** Pure unit math is NOT a substitute for native Rebar callback measurements. */
class RebarEnergyConservationGateTest {
    private static RebarEnergyConservationGate.Sample sample(
            RebarEnergyConservationGate.Scenario scenario,
            double sourceWatts, double fundedWatts, double offered,
            double accepted, double debited) {
        return new RebarEnergyConservationGate.Sample(scenario, 5,
                sourceWatts, fundedWatts, offered, accepted, debited);
    }

    private static List<RebarEnergyConservationGate.Sample> conservative() {
        return new ArrayList<>(List.of(
                sample(FUNDED_CONSUMER, 20, 10, 0, 0, 2.5),
                sample(ZERO_SUPPLY, 0, 0, 0, 0, 0),
                sample(PARTIAL_STORAGE, 20, 0, 5, 1, 1),
                sample(COMPETING_FIRST_TICK, 20, 10, 0, 0, 2.5),
                sample(COMPETING_CACHED_TICK, 20, 10, 0, 0, 2.5),
                sample(FULLY_FUNDED_LOADS, 25, 25, 0, 0, 6.25),
                sample(MIXED_LOAD_AND_STORAGE, 20, 10, 2.5, 1, 3.5)));
    }

    private static List<RebarEnergyConservationGate.Sample> conservative(int ticks) {
        var cases = conservative();
        cases.replaceAll(s -> {
            double funded = s.fundedConsumerWatts() * ticks / 20.0;
            double offer = s.offeredStorageEnergy() * ticks / 5.0;
            double accepted = Math.min(1, offer);
            return new RebarEnergyConservationGate.Sample(s.scenario(), ticks, s.producerWatts(),
                    s.fundedConsumerWatts(), offer, accepted, funded + accepted);
        });
        return cases;
    }

    @Test
    void labelsAloneCannotEstablishTheNativeLoadProfile() {
        var cases = conservative();
        cases.replaceAll(s -> sample(s.scenario(), 0, 0, 0, 0, 0));
        var empty = RebarEnergyConservationGate.evaluate(cases);
        assertTrue(empty.completeCoverage());
        assertFalse(empty.numericallyConserved());
        assertEquals(6, empty.failures());
    }

    @Test
    void balancedButIncorrectProducerOrConsumerIsRejected() {
        for (var wrong : List.of(sample(ZERO_SUPPLY, 20, 10, 0, 0, 2.5),
                sample(FUNDED_CONSUMER, 21, 10, 0, 0, 2.5),
                sample(COMPETING_CACHED_TICK, 20, 0, 0, 0, 0),
                sample(FULLY_FUNDED_LOADS, 25, 10, 0, 0, 2.5))) {
            assertEquals(PROFILE_MISMATCH, RebarEnergyConservationGate.check(wrong).status());
        }
    }

    @Test
    void storageMustActuallyAcceptItsBoundedShareEvenWithABalancedDebit() {
        for (var wrong : List.of(sample(PARTIAL_STORAGE, 20, 0, 5, 0, 0),
                sample(PARTIAL_STORAGE, 20, 0, 5, 2, 2),
                sample(MIXED_LOAD_AND_STORAGE, 20, 10, 2.5, 0.5, 3))) {
            assertEquals(STORAGE_ACCEPTANCE_MISMATCH, RebarEnergyConservationGate.check(wrong).status());
        }
    }

    @Test
    void singleIntervalRequiredAcrossOtherwiseValidSamples() {
        for (int ticks : List.of(1, 5, 20, 1200))
            assertTrue(RebarEnergyConservationGate.evaluate(conservative(ticks)).numericallyConserved());
        var cases = conservative();
        cases.set(4, conservative(20).get(4));
        var report = RebarEnergyConservationGate.evaluate(cases);
        assertTrue(report.completeCoverage());
        assertFalse(report.numericallyConserved());
        assertEquals(1, report.failures());
        assertEquals(INTERVAL_MISMATCH, report.verdicts().get(4).status());
    }

    @Test
    void everyMandatoryProfileMustConserveForNumericalPrerequisite() {
        var report = RebarEnergyConservationGate.evaluate(conservative());
        assertTrue(report.completeCoverage());
        assertTrue(report.numericallyConserved());
        assertEquals(0, report.failures());
        assertEquals(7, report.verdicts().size());
        assertTrue(report.verdicts().stream().allMatch(RebarEnergyConservationGate.Verdict::conserved));
        assertEquals(3.5, report.verdicts().get(6).expectedDebitEnergy());
        assertThrows(UnsupportedOperationException.class, () -> report.verdicts().clear());
    }

    @Test
    void pinnedRebarStorageUnitsMismatchBlocksNumericalQualification() {
        var cases = conservative();
        cases.set(2, sample(PARTIAL_STORAGE, 20, 0, 5, 1, 0.25));
        var report = RebarEnergyConservationGate.evaluate(cases);
        assertTrue(report.completeCoverage());
        assertFalse(report.numericallyConserved());
        assertEquals(1, report.failures());
        assertEquals(DEBIT_MISMATCH, report.verdicts().get(2).status());
        assertEquals(1.0, report.verdicts().get(2).expectedDebitEnergy());
    }

    @Test
    void competingPartialAndCachedConsumerLossCannotBeEnergyReceipts() {
        var cases = conservative();
        cases.set(3, sample(COMPETING_FIRST_TICK, 20, 10, 0, 0, 5));
        cases.set(4, sample(COMPETING_CACHED_TICK, 20, 10, 0, 0, 5));
        var report = RebarEnergyConservationGate.evaluate(cases);
        assertFalse(report.numericallyConserved());
        assertEquals(2, report.failures());
        assertEquals(DEBIT_MISMATCH, report.verdicts().get(3).status());
        assertEquals(DEBIT_MISMATCH, report.verdicts().get(4).status());
    }

    @Test
    void mixedStorageMustAccountForFundedLoadAndAcceptedEnergyExactly() {
        var good = RebarEnergyConservationGate.check(
                sample(MIXED_LOAD_AND_STORAGE, 20, 10, 2.5, 1, 3.5));
        assertEquals(CONSERVED, good.status());
        assertEquals(3.5, good.expectedDebitEnergy());
        assertEquals(DEBIT_MISMATCH, RebarEnergyConservationGate.check(
                sample(MIXED_LOAD_AND_STORAGE, 20, 10, 2.5, 1, 1.25)).status());
    }

    @Test
    void noMissingOrDuplicateScenariosCanMarkNetworkConserved() {
        var partial = RebarEnergyConservationGate.evaluate(conservative().subList(0, 6));
        assertFalse(partial.completeCoverage());
        assertFalse(partial.numericallyConserved());
        assertEquals(0, partial.failures());
        assertFalse(RebarEnergyConservationGate.evaluate(List.of()).numericallyConserved());
        var duplicates = conservative();
        duplicates.add(duplicates.get(0));
        assertThrows(IllegalArgumentException.class,
                () -> RebarEnergyConservationGate.evaluate(duplicates));
        assertThrows(IllegalArgumentException.class,
                () -> RebarEnergyConservationGate.evaluate(null));
        assertThrows(IllegalArgumentException.class,
                () -> RebarEnergyConservationGate.evaluate(java.util.Collections.nCopies(17,
                        conservative().get(0))));
        assertThrows(IllegalArgumentException.class,
                () -> RebarEnergyConservationGate.evaluate(java.util.Arrays.asList((RebarEnergyConservationGate.Sample) null)));
    }

    @Test
    void impossiblePowerAndNonfiniteOrNegativeCallbackValuesFailClosed() {
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, 20, 10, 0, 0, Double.NaN)).status());
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, Double.POSITIVE_INFINITY, 10, 0, 0, 2.5)).status());
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, 10, 11, 0, 0, 2.5)).status());
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, -1, 0, 0, 0, 0)).status());
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                new RebarEnergyConservationGate.Sample(FUNDED_CONSUMER, 0, 20, 10, 0, 0, 2.5)).status());
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                new RebarEnergyConservationGate.Sample(FUNDED_CONSUMER, 1201, 20, 10, 0, 0, 2.5)).status());
        assertEquals(INVALID_SAMPLE, RebarEnergyConservationGate.check(
                new RebarEnergyConservationGate.Sample(FUNDED_CONSUMER, 1200,
                        Double.MAX_VALUE, Double.MAX_VALUE, 0, 0, 0)).status());
    }

    @Test
    void offersAndDebitsAreBindsNotHintsOrFlags() {
        assertEquals(UNEXPECTED_STORAGE, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, 20, 10, 1, 1, 3.5)).status());
        assertEquals(ACCEPTED_MORE_THAN_OFFERED, RebarEnergyConservationGate.check(
                sample(PARTIAL_STORAGE, 20, 0, 5, 6, 6)).status());
        assertEquals(STORAGE_OFFER_MISMATCH, RebarEnergyConservationGate.check(
                sample(PARTIAL_STORAGE, 20, 0, 4, 1, 1)).status());
        assertEquals(DEBIT_EXCEEDS_SUPPLY, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, 20, 10, 0, 0, 5.1)).status());
        assertEquals(DEBIT_MISMATCH, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, 20, 10, 0, 0, 2.75)).status());
        assertEquals(CONSERVED, RebarEnergyConservationGate.check(
                sample(FUNDED_CONSUMER, 20, 10, 0, 0, 2.50000001)).status());
    }
}
