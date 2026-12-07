package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RainbowShapeFamily;
import com.wickidcow.slimeworks.RainbowSlabMergeInteraction;
import com.wickidcow.slimeworks.RainbowSlabMergeInteraction.Result;
import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.lang.reflect.Proxy;
import java.util.logging.Logger;

/** Real native block and Bukkit storage, synthetic player and authorization. */
final class RainbowSlabMergeInteractionNativeChecks {
    private RainbowSlabMergeInteractionNativeChecks() {}

    static void run(World world, Logger logger) {
        Block block = world.getBlockAt(42, world.getMinHeight() + 92, 44);
        var storage = Bukkit.createInventory(null, 9);
        int[] selected = {3};
        GameMode[] mode = {GameMode.SURVIVAL};
        PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(
                PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getHeldItemSlot" -> selected[0];
                    case "getSize" -> storage.getSize();
                    case "getItem" -> storage.getItem((int) args[0]);
                    case "setItem" -> { storage.setItem((int) args[0], (ItemStack) args[1]); yield null; }
                    default -> throw new AssertionError("Unexpected inventory method: " + method.getName());
                });
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (self, method, args) -> switch (method.getName()) {
                    case "getInventory" -> inventory;
                    case "getGameMode" -> mode[0];
                    case "getWorld" -> world;
                    case "isOnline" -> true;
                    default -> throw new AssertionError("Unexpected player method: " + method.getName());
                });
        var sentinel = ItemStack.of(Material.DIAMOND);
        try {
            for (var family : RainbowShapeFamily.values()) {
                if (family.carrier() != Material.STONE_SLAB) continue;
                BlockStorage.placeBlock(block, family.key());
                var held = RebarRegistry.ITEMS.getOrThrow(family.key()).createNewItemStack();
                held.setAmount(3);
                for (var type : new Slab.Type[]{Slab.Type.BOTTOM, Slab.Type.TOP}) {
                    var dry = (Slab) Material.STONE_SLAB.createBlockData();
                    dry.setType(type);
                    var face = type == Slab.Type.BOTTOM ? BlockFace.UP : BlockFace.DOWN;
                    block.setBlockData(dry, false);
                    storage.clear();
                    storage.setItem(3, held.clone());
                    storage.setItem(4, sentinel.clone());
                    selected[0] = 3;
                    mode[0] = GameMode.SURVIVAL;
                    var offhand = click(player, block, held, face, EquipmentSlot.OFF_HAND);
                    check(RainbowSlabMergeInteraction.attempt(offhand, (p,b,x,y) -> {
                        throw new AssertionError("Offhand authorized");
                    }, logger) == Result.IGNORED, "Offhand claimed");
                    var denied = click(player, block, held, face, EquipmentSlot.HAND);
                    denied.setUseItemInHand(Event.Result.DENY);
                    check(RainbowSlabMergeInteraction.attempt(denied, (p,b,x,y) -> {
                        throw new AssertionError("Denied click authorized");
                    }, logger) == Result.IGNORED, "Denied click claimed");
                    var refused = click(player, block, held, face, EquipmentSlot.HAND);
                    check(RainbowSlabMergeInteraction.attempt(refused, (p,b,x,y) -> false, logger)
                            == Result.DENIED && refused.useItemInHand() == Event.Result.DENY,
                            "Protection denial or vanilla suppression failed");
                    check(RainbowSlabMergeInteraction.attempt(click(player, block, held, face, EquipmentSlot.HAND),
                            (p,b,x,y) -> { selected[0] = 4; return true; }, logger) == Result.CHANGED,
                            "Authorization changed selected slot");
                    selected[0] = 3;
                    check(RainbowSlabMergeInteraction.attempt(click(player, block, held, face, EquipmentSlot.HAND),
                            (p,b,x,y) -> { mode[0] = GameMode.CREATIVE; return true; }, logger) == Result.CHANGED,
                            "Authorization changed game mode");
                    mode[0] = GameMode.SURVIVAL;
                    check(dry.equals(block.getBlockData()) && held.equals(storage.getItem(3)) &&
                            sentinel.equals(storage.getItem(4)), "Rejected route mutated storage or geometry");
                    var accepted = click(player, block, held, face, EquipmentSlot.HAND);
                    check(RainbowSlabMergeInteraction.attempt(accepted, (p,b,x,y) -> {
                        check(p == player && b.equals(block) && x.equals(dry) &&
                                y.getType() == Slab.Type.DOUBLE, "Wrong authorization proposal");
                        x.setType(Slab.Type.DOUBLE);
                        y.setType(type);
                        return true;
                    }, logger) == Result.MERGED, "Authorized survival route failed");
                    var remainder = held.clone();
                    remainder.setAmount(2);
                    check(remainder.equals(storage.getItem(3)) && sentinel.equals(storage.getItem(4)) &&
                            ((Slab) block.getBlockData()).getType() == Slab.Type.DOUBLE &&
                            accepted.useItemInHand() == Event.Result.DENY, "Survival debit/placement incorrect");
                    check(RainbowSlabMergeInteraction.attempt(accepted, (p,b,x,y) -> true, logger)
                            == Result.IGNORED, "Replayed interaction executed");
                    block.setBlockData(dry, false);
                    mode[0] = GameMode.CREATIVE;
                    check(RainbowSlabMergeInteraction.attempt(click(player, block, remainder, face, EquipmentSlot.HAND),
                            (p,b,x,y) -> true, logger) == Result.MERGED &&
                            remainder.equals(storage.getItem(3)) && sentinel.equals(storage.getItem(4)),
                            "Creative route consumed items");
                }
                BlockStorage.breakBlock(block, new BlockBreakContext.PluginBreak(block, false, true));
            }
        } finally {
            if (BlockStorage.get(block) != null)
                BlockStorage.breakBlock(block, new BlockBreakContext.PluginBreak(block, false, true));
            block.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_MERGE_INTERACTION_PASS (mainhand routing, authorization, stale selection, survival and creative)");
    }

    private static PlayerInteractEvent click(Player player, Block block, ItemStack held, BlockFace face, EquipmentSlot hand) {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, held.clone(), block, face, hand);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
