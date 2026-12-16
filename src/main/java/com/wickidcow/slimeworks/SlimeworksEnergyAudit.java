package com.wickidcow.slimeworks;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Independent, bounded review of ONE proposed SW-EU allocation. A planner
 * result is neither an energy receipt nor permission to run a machine.
 *
 * This deliberately checks transfers and final balances without trusting the
 * allocator's consumedUnits or its suggested after-state. It performs zero
 * world, Bukkit, Rebar, inventory, file or scheduler operations.
 */
final class SlimeworksEnergyAudit {
    private record Position(UUID world, int x, int y, int z) {}

    private SlimeworksEnergyAudit() {}

    /**
     * Enforce all-or-nothing consumer payment, per-source output limits,
     * per-capacitor input/storage bounds and exact conservation. Refuse any
     * partial/unknown allocation rather than audit a subset as fully funded.
     */
    static boolean accepts(List<SlimeworksEnergyNetwork.Node> nodes,
                           SlimeworksEnergyNetwork.Plan plan) {
        if (nodes == null || nodes.isEmpty() ||
                nodes.size() > SlimeworksEnergyNetwork.MAX_COMPONENT_NODES ||
                plan == null || plan.examinedNodes() != nodes.size() ||
                (plan.status() != SlimeworksEnergyNetwork.Status.PLANNED &&
                 plan.status() != SlimeworksEnergyNetwork.Status.NO_WORK))
            return false;

        try {
            var byId = new HashMap<UUID, SlimeworksEnergyNetwork.Node>(nodes.size() * 2);
            var positions = new HashSet<Position>(nodes.size() * 2);
            UUID world = null;
            for (var node : nodes) {
                if (node == null || (world != null && !world.equals(node.world())) ||
                        byId.putIfAbsent(node.installation(), node) != null ||
                        !positions.add(new Position(node.world(), node.x(), node.y(), node.z())))
                    return false;
                world = node.world();
            }

            var before = plan.before();
            var after = plan.after();
            if (!before.keySet().equals(byId.keySet()) ||
                    !after.keySet().equals(byId.keySet()))
                return false;
            if (plan.proposedFlows().size() > SlimeworksEnergyNetwork.MAX_OPERATIONS ||
                    plan.admittedConsumers().size() > nodes.size())
                return false;

            var outputs = new HashMap<UUID, Long>();
            var inputs = new HashMap<UUID, Long>();
            var consumerPayments = new HashMap<UUID, Long>();
            long allSourceDebits = 0, allCapacitorCharges = 0;

            for (var flow : plan.proposedFlows()) {
                if (flow == null) return false;
                var from = byId.get(flow.fromInstallation());
                var to = byId.get(flow.toInstallation());
                if (from == null || to == null || flow.energyUnits() <= 0 ||
                        !((from.kind() == SlimeworksEnergyNetwork.Kind.GENERATOR &&
                                (to.kind() == SlimeworksEnergyNetwork.Kind.CONSUMER ||
                                 to.kind() == SlimeworksEnergyNetwork.Kind.CAPACITOR)) ||
                          (from.kind() == SlimeworksEnergyNetwork.Kind.CAPACITOR &&
                                to.kind() == SlimeworksEnergyNetwork.Kind.CONSUMER)))
                    return false;

                outputs.merge(from.installation(), flow.energyUnits(), Math::addExact);
                allSourceDebits = Math.addExact(allSourceDebits, flow.energyUnits());
                if (to.kind() == SlimeworksEnergyNetwork.Kind.CAPACITOR) {
                    inputs.merge(to.installation(), flow.energyUnits(), Math::addExact);
                    allCapacitorCharges = Math.addExact(allCapacitorCharges, flow.energyUnits());
                } else {
                    consumerPayments.merge(to.installation(), flow.energyUnits(), Math::addExact);
                }
            }

            long totalAdmitted = 0;
            Set<UUID> admitted = new HashSet<>();
            for (var payment : plan.admittedConsumers()) {
                if (payment == null) return false;
                var consumer = byId.get(payment.consumerInstallation());
                if (consumer == null || consumer.kind() != SlimeworksEnergyNetwork.Kind.CONSUMER ||
                        payment.cost() != consumer.demand() ||
                        !admitted.add(consumer.installation()) ||
                        consumerPayments.getOrDefault(consumer.installation(), 0L) != consumer.demand())
                    return false;
                totalAdmitted = Math.addExact(totalAdmitted, payment.cost());
            }
            // No source may be billed for a rejected/unadmitted partial load.
            if (!consumerPayments.keySet().equals(admitted) ||
                    totalAdmitted != plan.consumedUnits() ||
                    Math.subtractExact(allSourceDebits, allCapacitorCharges) != totalAdmitted)
                return false;

            long beforeSum = 0, afterSum = 0;
            for (var node : nodes) {
                long sent = outputs.getOrDefault(node.installation(), 0L);
                long received = inputs.getOrDefault(node.installation(), 0L);
                Long b = before.get(node.installation());
                Long a = after.get(node.installation());
                if (b == null || a == null || b != node.stored() ||
                        a < 0 || a > node.capacity() || sent < 0 || received < 0)
                    return false;

                switch (node.kind()) {
                    case CABLE, CONSUMER -> {
                        if (sent != 0 || received != 0) return false;
                    }
                    case GENERATOR -> {
                        if (received != 0 || sent > node.maxOutput()) return false;
                    }
                    case CAPACITOR -> {
                        if (sent > node.maxOutput() || received > node.maxInput() ||
                                (sent != 0 && received != 0))
                            return false;
                    }
                }
                if (sent > node.stored()) return false;
                long expected = Math.addExact(Math.subtractExact(node.stored(), sent), received);
                if (a != expected) return false;
                beforeSum = Math.addExact(beforeSum, b);
                afterSum = Math.addExact(afterSum, a);
            }

            if (Math.subtractExact(beforeSum, afterSum) != totalAdmitted) return false;
            return plan.status() == SlimeworksEnergyNetwork.Status.PLANNED
                    ? !plan.proposedFlows().isEmpty()
                    : plan.proposedFlows().isEmpty() && plan.admittedConsumers().isEmpty()
                      && plan.consumedUnits() == 0 && before.equals(after);
        } catch (RuntimeException invalid) {
            // Overflow, malformed adversarial record, or an impossible plan:
            // never return a partially approved debit.
            return false;
        }
    }
}
