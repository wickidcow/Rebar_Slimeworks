package com.wickidcow.slimeworks.nativetest;

import io.papermc.paper.event.block.BlockPreDispenseEvent;
import io.papermc.paper.event.player.PlayerPickBlockEvent;
import org.bukkit.ExplosionResult;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.HopperInventorySearchEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Native test-only event probes against the installed production class.
 * The guard is NOT registered on production servers before the powered
 * machine release gate. These synthetic events cannot prove real plugin
 * event ordering or protection-plugin compatibility.
 */
final class PoweredMachineLifecycleNativeChecks {
    private static final Class<?> GUARD = ProductionInternals.type("PoweredMachineLifecycleGuard");
    private static final NamespacedKey CLAIM = new NamespacedKey("slimeworks", "powered_intake_claim_v1");

    private PoweredMachineLifecycleNativeChecks() {}

    static void verify(World world, Block pending, Block escrow, Logger logger) {
        var guard = ProductionInternals.construct(GUARD, new Class<?>[0]);
        var player = player();
        require(inspect(pending).equals("PROTECTED") && inspect(escrow).equals("PROTECTED"),
                "Native ownership markers were not identified as protected");

        var pendingInv = inventory(pending);
        var escrowInv = inventory(escrow);
        ItemStack[] beforePending = snapshot(pendingInv), beforeEscrow = snapshot(escrowInv);
        var breakPending = new BlockBreakEvent(pending, player);
        invoke(guard, "onBreak", BlockBreakEvent.class, breakPending);
        require(breakPending.isCancelled() && !breakPending.isDropItems(),
                "Breaking the pending machine could drop or destroy reserved inputs");

        var breakEscrow = new BlockBreakEvent(escrow, player);
        invoke(guard, "onBreak", BlockBreakEvent.class, breakEscrow);
        require(breakEscrow.isCancelled() && !breakEscrow.isDropItems(),
                "Escrowed machine could be broken and drop its stored inventory");

        var dispense = new BlockDispenseEvent(pending, ItemStack.of(Material.COBBLESTONE), new Vector());
        invoke(guard, "onDispense", BlockDispenseEvent.class, dispense);
        require(dispense.isCancelled(), "Redstone dispenser escaped with reserved input");

        var interact = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK,
                null, pending, BlockFace.UP);
        invoke(guard, "onInteract", PlayerInteractEvent.class, interact);
        require(interact.useInteractedBlock() == Event.Result.DENY &&
                interact.useItemInHand() == Event.Result.DENY,
                "Native GUI could open before machine reconciliation");

        var view = view(pendingInv, player);
        var click = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 0,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        invoke(guard, "onClick", InventoryClickEvent.class, click);
        require(click.isCancelled(), "Player could take a reserved ingredient in the native GUI");
        var drag = new InventoryDragEvent(view, null,
                ItemStack.of(Material.STONE), false, Map.of(0, ItemStack.of(Material.STONE)));
        invoke(guard, "onDrag", InventoryDragEvent.class, drag);
        require(drag.isCancelled(), "Player drag could replace an escrow input");

        var vanillaInventory = org.bukkit.Bukkit.createInventory(null, 9);
        var extract = new InventoryMoveItemEvent(pendingInv, ItemStack.of(Material.STONE),
                vanillaInventory, true);
        invoke(guard, "onMove", InventoryMoveItemEvent.class, extract);
        require(extract.isCancelled(), "Hopper extracted pending reserved input");
        var insert = new InventoryMoveItemEvent(vanillaInventory, ItemStack.of(Material.STONE),
                escrowInv, false);
        invoke(guard, "onMove", InventoryMoveItemEvent.class, insert);
        require(insert.isCancelled(), "Hopper inserted into escrowed machine");
        var unrelated = new InventoryMoveItemEvent(vanillaInventory, ItemStack.of(Material.STONE),
                org.bukkit.Bukkit.createInventory(null, 9), true);
        invoke(guard, "onMove", InventoryMoveItemEvent.class, unrelated);
        require(!unrelated.isCancelled(), "Unowned virtual inventories were blocked");

        var place = new BlockPlaceEvent(pending, pending.getState(), escrow,
                ItemStack.of(Material.DISPENSER), player, true, EquipmentSlot.HAND);
        invoke(guard, "onPlace", BlockPlaceEvent.class, place);
        require(place.isCancelled(), "Replacement placement discarded owned tile");

        var ordinary = world.getBlockAt(pending.getX()+1, pending.getY(), pending.getZ());
        var damaged = world.getBlockAt(pending.getX()+2, pending.getY(), pending.getZ());
        require(ordinary.getType().isAir() && damaged.getType().isAir(),
                "Lifecycle fixture would overwrite existing world blocks");
        ordinary.setType(Material.DISPENSER, false);
        damaged.setType(Material.DISPENSER, false);
        try {
            require(inspect(ordinary).equals("ORDINARY"),
                    "Unowned vanilla dispenser was misclassified");
            var state = (Dispenser) damaged.getState();
            state.getPersistentDataContainer().set(CLAIM, PersistentDataType.STRING, "unknown-schema");
            require(state.update(false, false), "Could not stage deliberately damaged ownership marker");
            require(inspect(damaged).equals("PROTECTED"),
                    "Corrupted or one-sided marker was treated as unowned");

            var damagedBreak = new BlockBreakEvent(damaged, player);
            invoke(guard, "onBreak", BlockBreakEvent.class, damagedBreak);
            require(damagedBreak.isCancelled(), "Unknown claim was dropped as a vanilla tile");

            var ordinaryBreak = new BlockBreakEvent(ordinary, player);
            invoke(guard, "onBreak", BlockBreakEvent.class, ordinaryBreak);
            require(!ordinaryBreak.isCancelled(), "Guard blocked ordinary dispenser break");

            for (String suffix : List.of("fuel_debit", "order", "smelt", "batch")) {
                var orphan = (Dispenser) ordinary.getState();
                var key = new NamespacedKey("slimeworks", "powered_" + suffix + "_v1");
                orphan.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, -1);
                require(orphan.update(false, false) && inspect(ordinary).equals("PROTECTED"),
                        "Unknown energy receipt was available to manual crafting");
                orphan.getPersistentDataContainer().remove(key);
                require(orphan.update(false, false), "Unable to reset disposable receipt");
            }

            var ordinaryDispense = new BlockDispenseEvent(ordinary,
                    ItemStack.of(Material.STONE), new Vector());
            invoke(guard, "onDispense", BlockDispenseEvent.class, ordinaryDispense);
            require(!ordinaryDispense.isCancelled(), "Guard blocked ordinary dispenser redstone");

            var explosionTargets = new ArrayList<>(List.of(ordinary, pending, escrow, damaged));
            var explosion = new BlockExplodeEvent(ordinary, ordinary.getState(),
                    explosionTargets, 1.0f, ExplosionResult.DESTROY);
            invoke(guard, "onBlockExplosion", BlockExplodeEvent.class, explosion);
            require(!explosion.isCancelled() && explosionTargets.equals(List.of(ordinary)),
                    "Explosion list did not preserve only ordinary blocks");

            var extending = new BlockPistonExtendEvent(ordinary,
                    List.of(pending, ordinary), BlockFace.EAST);
            invoke(guard, "onPistonExtend", BlockPistonExtendEvent.class, extending);
            require(extending.isCancelled(), "Piston could move a reserved machine tile");
            var retracting = new BlockPistonRetractEvent(ordinary,
                    List.of(escrow), BlockFace.WEST);
            invoke(guard, "onPistonRetract", BlockPistonRetractEvent.class, retracting);
            require(retracting.isCancelled(), "Sticky piston could relocate escrow");
        } finally {
            vanillaInventory.clear();
            ordinary.setType(Material.AIR, false);
            damaged.setType(Material.AIR, false);
        }

        require(Arrays.equals(beforePending, snapshot(pendingInv)) &&
                Arrays.equals(beforeEscrow, snapshot(escrowInv)),
                "Lifecycle guard altered reserved ingredients");
        logger.info("SLIMEWORKS_NATIVE_POWERED_LIFECYCLE_GUARD_PASS (break, redstone, hopper, GUI, explosion, piston and corrupt marker)");
    }

    // Exercise the actual enrolled guard on both participants. Do not broadcast
    // synthetic player events to unrelated server listeners.
    static void verifyPair(Object guard, Block furnace) {
        verifyCarriers(guard, List.of(furnace, furnace.getRelative(BlockFace.EAST)));
    }

    static void verifyCarriers(Object guard, List<Block> carriers) {
        var who = player();
        var external = org.bukkit.Bukkit.createInventory(null, 9);
        for (var block : carriers) {
            var carrier = inventory(block);
            var before = snapshot(carrier);
            var screen = view(carrier, who);
            var open = new InventoryOpenEvent(screen);
            invoke(guard, "onOpen", InventoryOpenEvent.class, open);
            var shift = new InventoryClickEvent(screen, InventoryType.SlotType.CONTAINER, 10,
                    ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
            invoke(guard, "onClick", InventoryClickEvent.class, shift);
            var swap = new InventoryClickEvent(screen, InventoryType.SlotType.CONTAINER, 4,
                    ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 2);
            invoke(guard, "onClick", InventoryClickEvent.class, swap);
            var drag = new InventoryDragEvent(screen, null, ItemStack.of(Material.STONE), false,
                    Map.of(4, ItemStack.of(Material.STONE)));
            invoke(guard, "onDrag", InventoryDragEvent.class, drag);
            var pick = new PlayerPickBlockEvent(who, block, ItemStack.of(Material.DISPENSER), true, 0, 0);
            invoke(guard, "onPick", PlayerPickBlockEvent.class, pick);
            require(open.isCancelled() && shift.isCancelled() && swap.isCancelled()
                    && drag.isCancelled() && pick.isCancelled(), "Protected machine access was allowed");

            var redstone = new BlockPreDispenseEvent(block, ItemStack.of(Material.COAL), 4);
            invoke(guard, "onPreDispense", BlockPreDispenseEvent.class, redstone);
            var broken = new BlockBreakEvent(block, who);
            invoke(guard, "onBreak", BlockBreakEvent.class, broken);
            var other = block.getRelative(BlockFace.NORTH);
            var multi = new BlockMultiPlaceEvent(List.of(other.getState(), block.getState()),
                    other, ItemStack.of(Material.DISPENSER), who, true, EquipmentSlot.HAND);
            invoke(guard, "onPlace", BlockPlaceEvent.class, multi);
            require(redstone.isCancelled() && broken.isCancelled() && !broken.isDropItems()
                    && multi.isCancelled(), "Protected block change escaped");

            var push = new InventoryMoveItemEvent(external, ItemStack.of(Material.COAL), carrier, true);
            var pull = new InventoryMoveItemEvent(carrier, ItemStack.of(Material.COAL), external, false);
            invoke(guard, "onMove", InventoryMoveItemEvent.class, push);
            invoke(guard, "onMove", InventoryMoveItemEvent.class, pull);
            var redirect = new HopperInventorySearchEvent(carrier,
                    HopperInventorySearchEvent.ContainerType.SOURCE, other, other);
            invoke(guard, "onSearch", HopperInventorySearchEvent.class, redirect);
            require(push.isCancelled() && pull.isCancelled() && redirect.getInventory() == null
                    && Arrays.equals(before, snapshot(carrier)), "Automation changed a protected carrier");
        }
    }

    private static String inspect(Block block) {
        return ProductionInternals.invokeStatic(GUARD, "inspect", new Class<?>[]{Block.class},
                block).toString();
    }

    private static void invoke(Object guard, String name, Class<?> eventClass, Object event) {
        ProductionInternals.invoke(guard, name, new Class<?>[]{eventClass}, event);
    }

    private static Inventory inventory(Block block) { return ((Dispenser) block.getState()).getInventory(); }
    private static ItemStack[] snapshot(Inventory inventory) {
        return Arrays.stream(inventory.getContents())
                .map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
    }

    static Player player() {
        var id = UUID.fromString("9559a159-1cf8-4f4c-89d0-e2c9820648ca");
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> "SlimeworksLifecyclePlayer";
                    default -> throw new AssertionError("Unexpected lifecycle fixture player method: " + method.getName());
                });
    }

    private static InventoryView view(Inventory top, Player player) {
        return (InventoryView) Proxy.newProxyInstance(InventoryView.class.getClassLoader(),
                new Class<?>[]{InventoryView.class}, (self, method, args) -> switch (method.getName()) {
                    case "getTopInventory" -> top;
                    case "getPlayer" -> player;
                    case "getType" -> InventoryType.DISPENSER;
                    case "convertSlot" -> args[0];
                    case "toString" -> "SlimeworksLifecycleInventoryView";
                    default -> throw new AssertionError("Unexpected lifecycle inventory-view call: " + method.getName());
                });
    }

    private static void require(boolean success, String message) {
        if (!success) throw new AssertionError(message);
    }
}
