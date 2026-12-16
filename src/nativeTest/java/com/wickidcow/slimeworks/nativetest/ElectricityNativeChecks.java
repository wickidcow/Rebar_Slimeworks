package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RebarEnergyConservationGate;

import io.github.pylonmc.rebar.config.RebarConfig;
import io.github.pylonmc.rebar.electricity.ElectricityManager;
import io.github.pylonmc.rebar.electricity.nodes.ElectricAcceptorNode;
import io.github.pylonmc.rebar.electricity.nodes.ElectricConsumerNode;
import io.github.pylonmc.rebar.electricity.nodes.ElectricNode;
import io.github.pylonmc.rebar.electricity.nodes.ElectricProducerNode;
import io.github.pylonmc.rebar.util.position.BlockPosition;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * CI-only characterization of the pinned Rebar API. No real machine, item,
 * custom block, global scheduler override or production energy state.
 */
final class ElectricityNativeChecks {
    private ElectricityNativeChecks() {}

    static void run(World world, Logger logger) {
        require(Bukkit.isPrimaryThread(), "Electricity fixture requires Paper main thread");
        int interval = RebarConfig.ELECTRICITY_TICK_INTERVAL;
        require(interval > 0, "Rebar electricity interval must be positive");
        double seconds = interval / 20.0;
        // Preserve independent native node-callback observations. Do not
        // unlock power from a cached consumer isPowered flag.
        List<RebarEnergyConservationGate.Sample> evidence = new ArrayList<>(7);
        var origin = new BlockPosition(world, 0, world.getMinHeight() + 40, 0);
        var producer = new ElectricProducerNode("slimeworks_native_probe_source", origin, 20.0);
        var consumer = new ElectricConsumerNode("slimeworks_native_probe_load",
                origin.addScalar(1, 0, 0), 10.0);
        double[] taken = {0.0};
        int[] callbacks = {0};
        producer.onPowerTake(amount -> {
            taken[0] += amount;
            callbacks[0]++;
        });
        try {
            ElectricityManager.addNode(producer);
            ElectricityManager.addNode(consumer);
            producer.connect(consumer);
            // Tick only the disposable network. No deprecated global tick or
            // changes to Rebar's production scheduler/configuration.
            producer.getNetwork().tick();
            require(consumer.isPowered(), "Connected consumer must be powered");
            near(10.0 * seconds, taken[0], "First producer delivery");
            evidence.add(new RebarEnergyConservationGate.Sample(
                    RebarEnergyConservationGate.Scenario.FUNDED_CONSUMER,
                    interval, 20, 10, 0, 0, taken[0]));
            producer.getNetwork().tick();
            require(callbacks[0] == 2, "Producer delivery callback must run each funded network tick");
            near(20.0 * seconds, taken[0], "Two producer deliveries");

            double beforeNoSupply = taken[0];
            producer.setPower(0.0);
            producer.getNetwork().tick();
            require(!consumer.isPowered(), "Zero supply must not power a positive load");
            near(20.0 * seconds, taken[0], "Zero supply must not debit producer");
            evidence.add(new RebarEnergyConservationGate.Sample(
                    RebarEnergyConservationGate.Scenario.ZERO_SUPPLY,
                    interval, 0, 0, 0, 0, taken[0] - beforeNoSupply));

            producer.setPower(20.0);
            producer.getNetwork().tick();
            require(consumer.isPowered(), "Restored supply must power load");
            near(30.0 * seconds, taken[0], "Restored supply delivers one quantum");
            producer.disconnectFrom(consumer);
            consumer.getNetwork().tick();
            producer.getNetwork().tick();
            require(!consumer.isPowered(), "Disconnected load must become unpowered after network tick");
            near(30.0 * seconds, taken[0], "Disconnected producer must not debit");
        } finally {
            remove(consumer);
            remove(producer);
        }
        require(ElectricityManager.getNodeById(producer.getId()) == null
                && ElectricityManager.getNodeById(consumer.getId()) == null,
                "Fixture nodes must not remain registered");

        // Acceptor callback units are not assumed equivalent to producer
        // debit. Offer only one bounded partial acceptance and then zero,
        // so this diagnostic cannot continually accept power in one tick.
        var storageSource = new ElectricProducerNode("slimeworks_native_probe_storage_source",
                origin, 20.0);
        var acceptor = new ElectricAcceptorNode("slimeworks_native_probe_storage",
                origin.addScalar(1, 0, 0));
        double[] offered = {0.0}, accepted = {0.0}, debited = {0.0};
        boolean[] sampled = {false};
        storageSource.onPowerTake(amount -> debited[0] += amount);
        acceptor.onAccept(amount -> {
            if (sampled[0]) return 0.0;
            sampled[0] = true;
            offered[0] = amount;
            accepted[0] = Math.min(1.0, amount);
            return accepted[0];
        });
        try {
            ElectricityManager.addNode(storageSource);
            ElectricityManager.addNode(acceptor);
            storageSource.connect(acceptor);
            storageSource.getNetwork().tick();
            require(sampled[0] && Double.isFinite(offered[0]) && offered[0] > 0.0,
                    "Expected a finite positive storage offer");
            near(20.0 * seconds, offered[0], "Acceptor offer scales with interval");
            require(Double.isFinite(debited[0]) && debited[0] >= 0.0,
                    "Producer debit must be finite and nonnegative");
            // A mismatch is an upstream integration blocker, not a reason
            // to pretend storage works. Retain the observation in CI logs.
            boolean conserved = Math.abs(accepted[0] - debited[0]) < 1e-6;
            logger.info("SLIMEWORKS_REBAR_STORAGE_PROBE interval=" + interval
                    + " offered=" + offered[0] + " accepted=" + accepted[0]
                    + " producerDebit=" + debited[0] + " conserved=" + conserved);
            evidence.add(new RebarEnergyConservationGate.Sample(
                    RebarEnergyConservationGate.Scenario.PARTIAL_STORAGE,
                    interval, 20, 0, offered[0], accepted[0], debited[0]));
            if (!conserved) logger.warning("Slimeworks storage integration blocked: Rebar acceptor/debit mismatch");
        } finally {
            remove(acceptor);
            remove(storageSource);
        }
        require(ElectricityManager.getNodeById(storageSource.getId()) == null
                && ElectricityManager.getNodeById(acceptor.getId()) == null,
                "Storage fixture nodes must not remain registered");
        characterizeCompetingConsumers(origin, seconds, interval, evidence, logger);
        characterizeMixedStorage(origin, seconds, interval, evidence, logger);
        var report = RebarEnergyConservationGate.evaluate(evidence);
        require(report.completeCoverage() && report.verdicts().size() == 7,
                "Rebar electricity gate requires seven independent native cases");
        logger.info("SLIMEWORKS_REBAR_POWER_CONSERVATION_GATE status=" +
                (report.numericallyConserved() ? "NUMERIC_ONLY_NOT_ENABLED" : "BLOCKED") +
                " failedCases=" + report.failures());
        for (var verdict : report.verdicts()) {
            if (!verdict.conserved()) logger.warning(
                    "SLIMEWORKS_REBAR_POWER_BLOCKER case=" + verdict.scenario() +
                    " reason=" + verdict.status() + " expected=" + verdict.expectedDebitEnergy() +
                    " measured=" + verdict.measuredDebitEnergy());
        }
        // A fully conserved native numeric report is still not a production
        // energy receipt or a crash-durable step commit. Electricity remains off.
        logger.info("SLIMEWORKS_NATIVE_REBAR_POWER_GATE_RECORDED");
        logger.info("SLIMEWORKS_NATIVE_ELECTRICITY_PROBE_PASS (consumer delivery, storage and competing-load diagnostics)");
    }

    /**
     * A smaller fully funded load and a larger partially funded load share a
     * source. A rejected allocation must not silently become recipe energy.
     * The diagnostic records upstream behavior without asserting a known bug
     * as the desired behavior; a later fixed Rebar can conserve energy here.
     */
    private static void characterizeCompetingConsumers(BlockPosition origin, double seconds,
                                                        int interval,
                                                        List<RebarEnergyConservationGate.Sample> evidence,
                                                        Logger logger) {
        var source = new ElectricProducerNode("slimeworks_native_competing_source", origin, 20.0);
        var small = new ElectricConsumerNode("slimeworks_native_competing_small",
                origin.addScalar(1, 0, 0), 10.0);
        var large = new ElectricConsumerNode("slimeworks_native_competing_large",
                origin.addScalar(2, 0, 0), 15.0);
        double[] debit = {0.0};
        source.onPowerTake(amount -> debit[0] += amount);
        try {
            ElectricityManager.addNode(source);
            ElectricityManager.addNode(small);
            ElectricityManager.addNode(large);
            source.connect(small);
            source.connect(large);
            for (int tick = 1; tick <= 2; tick++) {
                debit[0] = 0.0;
                source.getNetwork().tick();
                require(small.isPowered() && !large.isPowered(),
                        "20 W cannot fully fund both 10 W and 15 W loads");
                double expected = 10.0 * seconds;
                require(Double.isFinite(debit[0]) && debit[0] >= 0.0
                        && debit[0] <= 20.0 * seconds + 1e-6,
                        "Producer debit outside available supply");
                boolean conserved = Math.abs(debit[0] - expected) < 1e-6;
                logger.info("SLIMEWORKS_REBAR_COMPETING_LOAD_PROBE tick=" + tick
                        + " expected=" + expected + " producerDebit=" + debit[0]
                        + " conserved=" + conserved);
                evidence.add(new RebarEnergyConservationGate.Sample(
                        tick == 1 ? RebarEnergyConservationGate.Scenario.COMPETING_FIRST_TICK :
                                RebarEnergyConservationGate.Scenario.COMPETING_CACHED_TICK,
                        interval, 20, 10, 0, 0, debit[0]));
                if (!conserved) logger.warning("Slimeworks competing-load integration blocked: rejected allocation accounting mismatch");
            }

            debit[0] = 0.0;
            source.setPower(25.0);
            source.getNetwork().tick();
            require(small.isPowered() && large.isPowered(), "25 W must fund both loads");
            near(25.0 * seconds, debit[0], "Fully funded competing loads");
            evidence.add(new RebarEnergyConservationGate.Sample(
                    RebarEnergyConservationGate.Scenario.FULLY_FUNDED_LOADS,
                    interval, 25, 25, 0, 0, debit[0]));

            debit[0] = 0.0;
            source.setPower(0.0);
            source.getNetwork().tick();
            require(!small.isPowered() && !large.isPowered(), "Neither load may remain powered without supply");
            near(0.0, debit[0], "No-supply competing loads");
        } finally {
            remove(large);
            remove(small);
            remove(source);
        }
        require(ElectricityManager.getNodeById(source.getId()) == null
                && ElectricityManager.getNodeById(small.getId()) == null
                && ElectricityManager.getNodeById(large.getId()) == null,
                "Competing-load fixture nodes must not remain registered");
        logger.info("SLIMEWORKS_REBAR_COMPETING_LOAD_PROBE_PASS (diagnostic, funded and no-supply transitions)");
    }


    /**
     * A funded load and storage share one supply. Storage may accept only
     * the residual offer; its accepted energy plus the funded load's
     * interval energy should equal the producer debit.
     */
    private static void characterizeMixedStorage(BlockPosition origin, double seconds,
                                                  int interval,
                                                  List<RebarEnergyConservationGate.Sample> evidence,
                                                  Logger logger) {
        var source = new ElectricProducerNode("slimeworks_native_mixed_source", origin, 20.0);
        var load = new ElectricConsumerNode("slimeworks_native_mixed_load",
                origin.addScalar(1, 0, 0), 10.0);
        var storage = new ElectricAcceptorNode("slimeworks_native_mixed_storage",
                origin.addScalar(2, 0, 0));
        double[] debit = {0.0}, offered = {0.0}, accepted = {0.0};
        boolean[] sampled = {false};
        source.onPowerTake(amount -> debit[0] += amount);
        storage.onAccept(amount -> {
            if (sampled[0]) return 0.0;
            sampled[0] = true;
            offered[0] = amount;
            accepted[0] = Math.min(1.0, amount);
            return accepted[0];
        });
        try {
            ElectricityManager.addNode(source);
            ElectricityManager.addNode(load);
            ElectricityManager.addNode(storage);
            source.connect(load);
            source.connect(storage);
            source.getNetwork().tick();
            require(load.isPowered(), "Mixed fixture load must be funded");
            require(sampled[0] && Double.isFinite(offered[0]) && offered[0] > 0.0,
                    "Mixed fixture must receive a finite residual offer");
            double expected = 10.0 * seconds + accepted[0];
            require(Double.isFinite(debit[0]) && debit[0] >= 0.0
                    && debit[0] <= 20.0 * seconds + 1e-6,
                    "Mixed fixture debit outside available supply");
            boolean conserved = Math.abs(expected - debit[0]) < 1e-6;
            boolean residual = Math.abs(offered[0] - 10.0 * seconds) < 1e-6;
            logger.info("SLIMEWORKS_REBAR_MIXED_STORAGE_PROBE offered=" + offered[0]
                    + " accepted=" + accepted[0] + " expected=" + expected
                    + " producerDebit=" + debit[0] + " residual=" + residual
                    + " conserved=" + conserved);
            evidence.add(new RebarEnergyConservationGate.Sample(
                    RebarEnergyConservationGate.Scenario.MIXED_LOAD_AND_STORAGE,
                    interval, 20, 10, offered[0], accepted[0], debit[0]));
            if (!conserved || !residual) {
                logger.warning("Slimeworks mixed storage integration blocked: residual or debit mismatch");
            }
        } finally {
            remove(storage);
            remove(load);
            remove(source);
        }
        require(ElectricityManager.getNodeById(source.getId()) == null
                && ElectricityManager.getNodeById(load.getId()) == null
                && ElectricityManager.getNodeById(storage.getId()) == null,
                "Mixed fixture nodes must not remain registered");
    }

    private static void remove(ElectricNode node) {
        if (ElectricityManager.getNodeById(node.getId()) == node) {
            node.disconnectAll();
            ElectricityManager.removeNode(node, false);
        }
    }

    private static void near(double expected, double actual, String message) {
        require(Double.isFinite(actual) && Math.abs(expected - actual) < 1e-6,
                message + ": expected " + expected + ", actual " + actual);
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
