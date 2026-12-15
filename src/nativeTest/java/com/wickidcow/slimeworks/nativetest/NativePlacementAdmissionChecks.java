package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Actual installed identity policy and real Paper BlockPlaceEvent snapshots,
 * without registering a nonfunctional machine or generating a second output.
 */
final class NativePlacementAdmissionChecks {
    private static final Class<?> IDENTITY = ProductionInternals.type("NativePlacementIdentity");
    private static final Class<?> MACHINE = ProductionInternals.type("PoweredMachinePlacementAdmission");

    private NativePlacementAdmissionChecks() {}

    static void run(World world, SlimeworksItems items, Logger logger) {
        ItemStack outputChest = items.outputChest();
        NamespacedKey key = items.outputChestKey();
        require(authentic(outputChest, key, outputChest),
                "Canonical native Output Chest failed its registered placement identity");
        ItemStack many = outputChest.clone();
        if (many.getMaxStackSize() > 1) {
            many.setAmount(Math.min(2, many.getMaxStackSize()));
            require(authentic(many, key, outputChest),
                    "Authentic stack size should not change the actual item identity");
        }
        ItemStack vanilla = ItemStack.of(Material.CHEST);
        vanilla.editMeta(meta -> meta.displayName(Component.text("Output Chest")));
        require(!authentic(vanilla, key, outputChest), "Renamed vanilla item bypassed native registry");
        ItemStack model = ItemStack.of(Material.CHEST);
        model.setData(DataComponentTypes.ITEM_MODEL, Key.key(key.toString()));
        require(!authentic(model, key, outputChest), "Model-only copy acquired native placement permission");
        model.editMeta(meta -> meta.getPersistentDataContainer().set(
                new NamespacedKey("slimeworks", "item_schema_version"), PersistentDataType.INTEGER, 1));
        require(!authentic(model, key, outputChest),
                "Schema marker and visual model without Rebar registration were accepted");

        ItemStack altered = outputChest.clone();
        altered.editMeta(meta -> meta.displayName(Component.text("Copied label")));
        require(!authentic(altered, key, outputChest),
                "Foreign metadata changes passed canonical native placement");
        for (int version : new int[]{0, 2}) {
            ItemStack variant = outputChest.clone();
            variant.editMeta(meta -> meta.getPersistentDataContainer().set(
                    new NamespacedKey("slimeworks", "item_schema_version"),
                    PersistentDataType.INTEGER, version));
            require(!authentic(variant, key, outputChest),
                    "Unsupported native item schema granted placement: " + version);
        }
        require(!authentic(items.goldPan(), key, outputChest),
                "Different registered native item acquired Output Chest authority");
        require(!authentic(outputChest, new NamespacedKey("other", "output_chest"), outputChest),
                "Foreign namespace was accepted as a Slimeworks registered item");

        // The machine-specific gate remains dormant: an authentic native
        // CHEST must not become a hypothetical DISPENSER-based electric machine.
        var block = world.getBlockAt(95, world.getMaxHeight() - 25, 132);
        require(block.getType().isAir(),
                "Placement fixture cannot overwrite preexisting world blocks");
        var oldState = block.getState();
        block.setType(Material.DISPENSER, false);
        try {
            var placement = new BlockPlaceEvent(block, oldState,
                    block.getRelative(BlockFace.NORTH), outputChest, player(), true);
            require(carrier(placement), "Empty clean dispenser was not identified as a possible carrier");
            require(!machine(placement, key, outputChest),
                    "Output Chest token was incorrectly admitted as a powered machine");
            var forgedDispenserToken = outputChest.clone();
            forgedDispenserToken.setType(Material.DISPENSER);
            var forgedPlace = new BlockPlaceEvent(block, oldState,
                    block.getRelative(BlockFace.NORTH), forgedDispenserToken, player(), true);
            require(!machine(forgedPlace, key, forgedDispenserToken),
                    "Rebar Chest identity was laundered into a Dispenser machine token");

            var refused = new BlockPlaceEvent(block, oldState,
                    block.getRelative(BlockFace.NORTH), outputChest, player(), false);
            require(!carrier(refused), "Permission-denied placement passed machine carrier preflight");
            placement.setCancelled(true);
            require(!carrier(placement), "Cancelled placement passed machine carrier preflight");
            placement.setCancelled(false);

            var inv = ((Dispenser) block.getState()).getInventory();
            inv.setItem(0, ItemStack.of(Material.DIAMOND));
            require(!carrier(placement), "Prefilled machine carrier would adopt another inventory");
            inv.clear();
            var tile = (Dispenser) block.getState();
            var foreignKey = new NamespacedKey("otherplugin", "custom_storage");
            tile.getPersistentDataContainer().set(foreignKey, PersistentDataType.STRING, "preserve");
            require(tile.update(false, false), "Could not stage foreign PDC for placement admission");
            require(!carrier(placement) &&
                    "preserve".equals(((Dispenser) block.getState())
                            .getPersistentDataContainer().get(foreignKey, PersistentDataType.STRING)),
                    "Foreign tile PDC was adopted or overwritten");
        } finally {
            ((Dispenser) block.getState()).getInventory().clear();
            block.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_PLACEMENT_ADMISSION_PASS (registered Output Chest, spoofed models, stale schemas, unclaimed carrier)");
    }

    private static boolean authentic(ItemStack item, NamespacedKey key, ItemStack template) {
        return (boolean) ProductionInternals.invokeStatic(IDENTITY, "matches",
                new Class<?>[]{ItemStack.class, NamespacedKey.class, ItemStack.class},
                item, key, template);
    }

    private static boolean carrier(BlockPlaceEvent event) {
        return (boolean) ProductionInternals.invokeStatic(MACHINE, "emptyUnclaimedCarrier",
                new Class<?>[]{BlockPlaceEvent.class}, event);
    }

    private static boolean machine(BlockPlaceEvent event, NamespacedKey key, ItemStack template) {
        return (boolean) ProductionInternals.invokeStatic(MACHINE, "eligible",
                new Class<?>[]{BlockPlaceEvent.class, NamespacedKey.class, ItemStack.class},
                event, key, template);
    }

    private static Player player() {
        UUID id = UUID.fromString("f34f14f4-4d4a-459f-9fd3-3e8d9475e6ac");
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> "SlimeworksPlacementIdentityPlayer";
                    default -> throw new AssertionError("Unexpected placement player access: " + method.getName());
                });
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
