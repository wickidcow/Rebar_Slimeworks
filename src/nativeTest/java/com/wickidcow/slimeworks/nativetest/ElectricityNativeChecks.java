package com.wickidcow.slimeworks.nativetest;

import io.github.pylonmc.rebar.config.RebarConfig;
import io.github.pylonmc.rebar.electricity.ElectricityManager;
import io.github.pylonmc.rebar.electricity.nodes.ElectricAcceptorNode;
import io.github.pylonmc.rebar.electricity.nodes.ElectricConsumerNode;
import io.github.pylonmc.rebar.electricity.nodes.ElectricNode;
import io.github.pylonmc.rebar.electricity.nodes.ElectricProducerNode;
import io.github.pylonmc.rebar.util.position.BlockPosition;
import org.bukkit.Bukkit;
import org.bukkit.World;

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
            producer.getNetwork().tick();
            require(callbacks[0] == 2, "Producer delivery callback must run each funded network tick");
            near(20.0 * seconds, taken[0], "Two producer deliveries");

            producer.setPower(0.0);
            producer.getNetwork().tick();
            require(!consumer.isPowered(), "Zero supply must not power a positive load");
            near(20.0 * seconds, taken[0], "Zero supply must not debit producer");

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
            if (!conserved) logger.warning("Slimeworks storage integration blocked: Rebar acceptor/debit mismatch");
        } finally {
            remove(acceptor);
            remove(storageSource);
        }
        require(ElectricityManager.getNodeById(storageSource.getId()) == null
                && ElectricityManager.getNodeById(acceptor.getId()) == null,
                "Storage fixture nodes must not remain registered");
        logger.info("SLIMEWORKS_NATIVE_ELECTRICITY_PROBE_PASS (consumer delivery and storage diagnostic)");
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
