package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.PoweredMachinePlacementProtection;
import com.wickidcow.slimeworks.SlimeworksItems;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * CI-only Paper permission + Bukkit ServicesManager regression fixture.
 *
 * Authenticated-machine item registration is intentionally unavailable:
 * positive provider tests invoke the PRIVATE policy portion via the native
 * production-class reflection bridge, while the complete production method
 * is asserted to reject every existing Output Chest token on a dispenser.
 * No provider/listener is left installed on the server.
 */
final class PoweredPlacementAuthorizationNativeChecks {
    private static final Class<?> AUTH =
            ProductionInternals.type("PoweredMachinePlacementAuthorization");
    private static final Class<?> PROTECTION =
            ProductionInternals.type("PoweredMachinePlacementProtection");
    private static final NamespacedKey TEST_MACHINE =
            new NamespacedKey("slimeworks", "future_generator_policy_probe");

    private PoweredPlacementAuthorizationNativeChecks() {}

    static void run(World world, JavaPlugin nativeTestPlugin, SlimeworksItems items, Logger logger) {
        require(PROTECTION == PoweredMachinePlacementProtection.class,
                "Placement bridge class was copied into the native test plugin");
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.machine.place");
        require(permission != null && permission.getDefault() == PermissionDefault.FALSE,
                "Future machine placement must remain default-denied");
        require(Bukkit.getServicesManager()
                        .getRegistrations(PoweredMachinePlacementProtection.class).isEmpty(),
                "Unexpected real machine provider before test fixture");

        var block = world.getBlockAt(95, world.getMaxHeight() - 25, 133);
        require(block.getType().isAir(), "Placement policy fixture must not overwrite a block");
        var old = block.getState();
        block.setType(Material.DISPENSER, false);
        var against = block.getRelative(BlockFace.NORTH);
        var hand = new ItemStack[]{items.outputChest()};
        boolean[] permitted = {true};
        GameMode[] mode = {GameMode.SURVIVAL};
        var player = player(world, hand, permitted, mode);
        var event = new BlockPlaceEvent(block, old, against, hand[0], player, true);

        try {
            require(!policy(event, logger),
                    "Absence of a protection provider allowed powered placement");
            require(!complete(event, items, logger),
                    "Output Chest was accepted as an unfinished Dispenser machine");
            require(Bukkit.getServicesManager()
                    .getRegistrations(PoweredMachinePlacementProtection.class).isEmpty(),
                    "Missing-provider preflight changed service registrations");

            int[] calls = {0};
            boolean[] providerAllows = {true};
            Runnable[] effect = {() -> {}};
            PoweredMachinePlacementProtection approving = (who, target, supporting, machineKey) -> {
                require(who == player && target == block && supporting == against &&
                        TEST_MACHINE.equals(machineKey),
                        "Protection bridge was not given exact actor/target/support block");
                calls[0]++;
                effect[0].run();
                return providerAllows[0];
            };
            var services = Bukkit.getServicesManager();
            services.register(PoweredMachinePlacementProtection.class, approving,
                    nativeTestPlugin, ServicePriority.Normal);
            try {
                require(policy(event, logger) && calls[0] == 1,
                        "One live approving bridge did not authorize the clean test-only policy");
                require(!policy(event, new NamespacedKey("other", "future_generator"), logger),
                        "A foreign-namespace machine key entered privileged placement");

                permitted[0] = false;
                require(!policy(event, logger) && calls[0] == 1,
                        "Missing user permission reached protection or was admitted");
                permitted[0] = true;

                mode[0] = GameMode.CREATIVE;
                require(!policy(event, logger),
                        "Creative inventory could create a machine installation");
                mode[0] = GameMode.SURVIVAL;

                var offhand = new BlockPlaceEvent(block, old, against, hand[0],
                        player, true, EquipmentSlot.OFF_HAND);
                require(!policy(offhand, logger),
                        "Offhand placement entered privileged machine admission");
                var denied = new BlockPlaceEvent(block, old, against,
                        hand[0], player, false);
                require(!policy(denied, logger),
                        "Paper build denial was overridden by the provider");

                providerAllows[0] = false;
                require(!policy(event, logger), "Refusing provider still authorized a placement");
                providerAllows[0] = true;

                PoweredMachinePlacementProtection duplicate = (who, target, supporting, machineKey) -> true;
                services.register(PoweredMachinePlacementProtection.class, duplicate,
                        nativeTestPlugin, ServicePriority.High);
                try {
                    require(!policy(event, logger) &&
                            Bukkit.getServicesManager()
                                    .getRegistrations(PoweredMachinePlacementProtection.class).size() == 2,
                            "Multiple providers were treated as a single authority");
                } finally {
                    services.unregister(PoweredMachinePlacementProtection.class, duplicate);
                }
                require(policy(event, logger),
                        "One remaining valid provider could not authorize after duplicate removed");

                effect[0] = () -> permitted[0] = false;
                require(!policy(event, logger),
                        "Provider-time permission revocation was not rechecked");
                permitted[0] = true;

                effect[0] = () -> hand[0] = ItemStack.of(Material.DIRT);
                require(!policy(event, logger),
                        "Provider-time main-hand item switch was not rechecked");
                hand[0] = items.outputChest();

                effect[0] = () -> event.setCancelled(true);
                require(!policy(event, logger), "Provider-time event cancellation was ignored");
                event.setCancelled(false);

                // Even a violating provider that edits the real tile during
                // its callback may not authorize a provision based on stale
                // empty-carrier preflight. Restore the disposable test tile.
                var foreignPdc = new NamespacedKey("otherplugin", "modified_during_policy");
                effect[0] = () -> {
                    var tile = (org.bukkit.block.Dispenser) block.getState();
                    tile.getPersistentDataContainer().set(foreignPdc,
                            org.bukkit.persistence.PersistentDataType.INTEGER, 1);
                    require(tile.update(false, false),
                            "Could not simulate provider-time tile mutation");
                };
                require(!policy(event, logger),
                        "Provider-time tile modification bypassed physical revalidation");
                var restored = (org.bukkit.block.Dispenser) block.getState();
                restored.getPersistentDataContainer().remove(foreignPdc);
                require(restored.update(false, false),
                        "Could not restore clean policy-test tile");

                boolean[] reentered = {true};
                effect[0] = () -> reentered[0] = policy(event, logger);
                require(policy(event, logger) && !reentered[0],
                        "Recursive protection callback bypassed the admission lock");

                effect[0] = () -> { throw new IllegalStateException("intentional policy probe"); };
                require(!policy(event, logger),
                        "Thrown protection callback enabled machine placement");
                effect[0] = () -> {};
                require(policy(event, logger),
                        "Failed provider callback permanently locked future policy checks");
                require(!complete(event, items, logger),
                        "Provider consent laundered Output Chest identity into a machine token");

                require(block.getType() == Material.DISPENSER &&
                        ((org.bukkit.block.Dispenser) block.getState()).getInventory().isEmpty() &&
                        ((org.bukkit.block.Dispenser) block.getState())
                                .getPersistentDataContainer().getKeys().isEmpty() &&
                        hand[0].isSimilar(items.outputChest()),
                        "Read-only provider policy changed world or item identity");
            } finally {
                services.unregister(PoweredMachinePlacementProtection.class, approving);
            }
            require(Bukkit.getServicesManager()
                    .getRegistrations(PoweredMachinePlacementProtection.class).isEmpty(),
                    "Native test leaked a placement protection provider");
        } finally {
            block.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_POWERED_PLACEMENT_POLICY_PASS (default-deny permission, one live provider, revocation, duplicate, reentry, spoof refusal)");
    }

    private static boolean policy(BlockPlaceEvent event, Logger logger) {
        return policy(event, TEST_MACHINE, logger);
    }

    private static boolean policy(BlockPlaceEvent event, NamespacedKey machineKey, Logger logger) {
        return (boolean) ProductionInternals.invokeStatic(AUTH,
                "policyAllowsAuthenticatedCandidate",
                new Class<?>[]{BlockPlaceEvent.class, NamespacedKey.class, Logger.class},
                event, machineKey, logger);
    }

    private static boolean complete(BlockPlaceEvent event, SlimeworksItems items, Logger logger) {
        return (boolean) ProductionInternals.invokeStatic(AUTH, "allows",
                new Class<?>[]{BlockPlaceEvent.class, NamespacedKey.class, ItemStack.class, Logger.class},
                event, items.outputChestKey(), items.outputChest(), logger);
    }

    private static Player player(World world, ItemStack[] hand,
                                 boolean[] permission, GameMode[] mode) {
        PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(
                PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getItemInMainHand" -> hand[0];
                    case "toString" -> "SlimeworksPlacementPolicyInventory";
                    default -> throw new AssertionError("Unexpected inventory access: " + method.getName());
                });
        UUID id = UUID.fromString("e592e83a-cafc-4f62-8bc8-af3aaee04d32");
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "isOnline" -> true;
                    case "isDead" -> false;
                    case "getGameMode" -> mode[0];
                    case "getWorld" -> world;
                    case "getLocation" -> new Location(world, 95, world.getMaxHeight() - 24, 133);
                    case "hasPermission" -> permission[0];
                    case "getInventory" -> inventory;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> "SlimeworksPlacementPolicyPlayer";
                    default -> throw new AssertionError("Unexpected player access: " + method.getName());
                });
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
