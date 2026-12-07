package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RainbowShapeFamily;
import com.wickidcow.slimeworks.RainbowSlabMergeInteraction;
import com.wickidcow.slimeworks.RainbowSlabMergeListener;
import com.wickidcow.slimeworks.RainbowSlabMergeProtection;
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
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.logging.Logger;

/** Real native block and Bukkit storage, synthetic player and authorization. */
final class RainbowSlabMergeInteractionNativeChecks {
    private RainbowSlabMergeInteractionNativeChecks() {}

    static void run(World world, JavaPlugin addon, Logger logger) {
        Block block = world.getBlockAt(42, world.getMinHeight() + 92, 44);
        var storage = Bukkit.createInventory(null, 9);
        int[] selected = {3};
        GameMode[] mode = {GameMode.SURVIVAL};
        boolean[] permission = {true};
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
                    case "hasPermission" -> permission[0];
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
                    }, logger) == Result.DENIED && offhand.useItemInHand() == Event.Result.DENY,
                            "Offhand direct merge escaped denial");
                    var denied = click(player, block, held, face, EquipmentSlot.HAND);
                    denied.setUseItemInHand(Event.Result.DENY);
                    check(RainbowSlabMergeInteraction.attempt(denied, (p,b,x,y) -> {
                        throw new AssertionError("Denied click authorized");
                    }, logger) == Result.IGNORED, "Denied click claimed");
                    var blockDenied = click(player, block, held, face, EquipmentSlot.HAND);
                    blockDenied.setUseInteractedBlock(Event.Result.DENY);
                    assertDirectRefusal(blockDenied, logger, "Block-only denial");
                    var side = click(player, block, held, BlockFace.NORTH, EquipmentSlot.HAND);
                    check(RainbowSlabMergeInteraction.attempt(side, (p,b,x,y) -> {
                        throw new AssertionError("Side click authorized");
                    }, logger) == Result.IGNORED && side.useItemInHand() != Event.Result.DENY,
                            "Side click was intercepted");
                    var wet = (Slab) dry.clone();
                    wet.setWaterlogged(true);
                    block.setBlockData(wet, false);
                    assertDirectRefusal(click(player, block, held, face, EquipmentSlot.HAND), logger,
                            "Waterlogged merge");
                    check(wet.equals(block.getBlockData()) && held.equals(storage.getItem(3)),
                            "Waterlogged refusal changed geometry or hand");
                    block.setBlockData(dry, false);
                    var vanilla = ItemStack.of(Material.STONE_SLAB, 3);
                    storage.setItem(3, vanilla);
                    assertDirectRefusal(click(player, block, vanilla, face, EquipmentSlot.HAND), logger,
                            "Vanilla carrier merge");
                    var otherFamily = java.util.Arrays.stream(RainbowShapeFamily.values())
                            .filter(f -> f.carrier() == Material.STONE_SLAB && f != family)
                            .findFirst().orElseThrow();
                    var mixed = RebarRegistry.ITEMS.getOrThrow(otherFamily.key()).createNewItemStack();
                    storage.setItem(3, mixed);
                    assertDirectRefusal(click(player, block, mixed, face, EquipmentSlot.HAND), logger,
                            "Mixed seasonal merge");
                    var stale = click(player, block, held, face, EquipmentSlot.HAND);
                    check(RainbowSlabMergeInteraction.attempt(stale, (p,b,x,y) -> {
                        throw new AssertionError("Stale stack authorized");
                    }, logger) == Result.CHANGED && stale.useItemInHand() == Event.Result.DENY,
                            "Stale stack escaped denial");
                    check(dry.equals(block.getBlockData()) && mixed.equals(storage.getItem(3)) &&
                            sentinel.equals(storage.getItem(4)), "Rejected direct merge changed inventory");
                    storage.setItem(3, held.clone());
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
                    var reset = click(player, block, held, face, EquipmentSlot.HAND);
                    check(RainbowSlabMergeInteraction.attempt(reset, (p,b,x,y) -> {
                        reset.setCancelled(false);
                        return false;
                    }, logger) == Result.DENIED && reset.useItemInHand() == Event.Result.DENY &&
                            dry.equals(block.getBlockData()) && held.equals(storage.getItem(3)),
                            "Provider reset the claimed interaction or changed storage");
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
                    verifyProtectionBridge(addon, logger, player, block, dry, face, storage, held,
                            sentinel, mode, permission);
                }
                BlockStorage.breakBlock(block, new BlockBreakContext.PluginBreak(block, false, true));
            }
        } finally {
            if (BlockStorage.get(block) != null)
                BlockStorage.breakBlock(block, new BlockBreakContext.PluginBreak(block, false, true));
            block.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_MERGE_INTERACTION_PASS (mainhand routing, authorization, stale selection, survival and creative)");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_MERGE_PROTECTION_PASS (explicit permission, live provider, ambiguity, withdrawal, denial and recursive dispatch)");
    }

    private static void verifyProtectionBridge(JavaPlugin addon, Logger logger, Player player,
                                                Block block, Slab dry, BlockFace face,
                                                org.bukkit.inventory.Inventory storage, ItemStack held,
                                                ItemStack sentinel, GameMode[] mode, boolean[] permission) {
        var services = Bukkit.getServicesManager();
        check(services.getRegistrations(RainbowSlabMergeProtection.class).isEmpty(),
                "Unexpected protection provider in isolated server");
        var listener = new RainbowSlabMergeListener(logger);
        mode[0] = GameMode.SURVIVAL;
        block.setBlockData(dry, false);
        storage.setItem(3, held.clone());
        var calls = new int[1];
        RainbowSlabMergeProtection approved = (p,b,x,y) -> {
            calls[0]++;
            check(calls[0] == 1, "Recursive protection callback invoked");
            var nested = click(player, block, held, face, EquipmentSlot.HAND);
            check(new RainbowSlabMergeListener(logger).attempt(nested) == Result.DENIED &&
                    nested.useItemInHand() == Event.Result.DENY &&
                    dry.equals(block.getBlockData()) && held.equals(storage.getItem(3)),
                    "Nested candidate was not rejected before authorization");
            check(p == player && b.equals(block) && x.equals(dry) &&
                    y.getType() == Slab.Type.DOUBLE, "Wrong service proposal");
            return true;
        };
        RainbowSlabMergeProtection denied = (p,b,x,y) -> false;
        RainbowSlabMergeProtection throwing = (p,b,x,y) -> {
            throw new IllegalStateException("Intentional provider failure");
        };
        RainbowSlabMergeProtection withdrawing = new RainbowSlabMergeProtection() {
            @Override public boolean canMerge(Player p, Block b, Slab x, Slab y) {
                services.unregister(RainbowSlabMergeProtection.class, this);
                return true;
            }
        };
        try {
            check(listener.attempt(click(player, block, held, face, EquipmentSlot.HAND))
                    == Result.DENIED, "Missing service allowed a merge");
            services.register(RainbowSlabMergeProtection.class, approved, addon, ServicePriority.Normal);
            permission[0] = false;
            check(listener.attempt(click(player, block, held, face, EquipmentSlot.HAND))
                    == Result.DENIED && calls[0] == 0, "Missing permission reached provider");
            permission[0] = true;
            services.register(RainbowSlabMergeProtection.class, denied, addon, ServicePriority.High);
            check(listener.attempt(click(player, block, held, face, EquipmentSlot.HAND))
                    == Result.DENIED && calls[0] == 0, "Ambiguous providers selected a winner");
            services.unregister(RainbowSlabMergeProtection.class, approved);
            check(listener.attempt(click(player, block, held, face, EquipmentSlot.HAND))
                    == Result.DENIED, "Explicit policy denial ignored");
            services.unregister(RainbowSlabMergeProtection.class, denied);
            services.register(RainbowSlabMergeProtection.class, throwing, addon, ServicePriority.Normal);
            check(listener.attempt(click(player, block, held, face, EquipmentSlot.HAND))
                    == Result.FAILED, "Provider exception allowed a merge");
            services.unregister(RainbowSlabMergeProtection.class, throwing);
            services.register(RainbowSlabMergeProtection.class, withdrawing, addon, ServicePriority.Normal);
            check(listener.attempt(click(player, block, held, face, EquipmentSlot.HAND))
                    == Result.DENIED, "Withdrawn provider approval accepted");
            check(dry.equals(block.getBlockData()) && held.equals(storage.getItem(3)) &&
                    sentinel.equals(storage.getItem(4)), "Rejected service changed block or inventory");

            services.register(RainbowSlabMergeProtection.class, approved, addon, ServicePriority.Normal);
            var event = click(player, block, held, face, EquipmentSlot.HAND);
            listener.onInteract(event);
            check(calls[0] == 1 && event.useItemInHand() == Event.Result.DENY &&
                    ((Slab) block.getBlockData()).getType() == Slab.Type.DOUBLE &&
                    held.asQuantity(held.getAmount()-1).equals(storage.getItem(3)) &&
                    sentinel.equals(storage.getItem(4)),
                    "Approved live service did not consume exactly one native item");
            listener.onInteract(event);
            check(calls[0] == 1 && storage.getItem(3).getAmount() == held.getAmount()-1,
                    "Cancelled interaction replayed through service");
        } finally {
            permission[0] = true;
            services.unregister(RainbowSlabMergeProtection.class, approved);
            services.unregister(RainbowSlabMergeProtection.class, denied);
            services.unregister(RainbowSlabMergeProtection.class, throwing);
            services.unregister(RainbowSlabMergeProtection.class, withdrawing);
        }
    }

    private static void assertDirectRefusal(PlayerInteractEvent event, Logger logger, String context) {
        check(RainbowSlabMergeInteraction.attempt(event, (p,b,x,y) -> {
            throw new AssertionError(context + " reached authorization");
        }, logger) == Result.DENIED && event.useItemInHand() == Event.Result.DENY,
                context + " escaped denial");
    }

    private static PlayerInteractEvent click(Player player, Block block, ItemStack held, BlockFace face, EquipmentSlot hand) {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, held.clone(), block, face, hand);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
