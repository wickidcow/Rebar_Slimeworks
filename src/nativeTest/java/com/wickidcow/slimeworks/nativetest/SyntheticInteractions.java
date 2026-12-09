package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.GoldPanListener;
import com.wickidcow.slimeworks.MetalResource;
import com.wickidcow.slimeworks.OreWasherListener;
import com.wickidcow.slimeworks.SmelteryListener;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

/**
 * CI only. Dispatches synthetic player events against REAL Paper blocks.
 * The Player is a proxy and is not a connected client. These assertions do NOT
 * prove real-user guide navigation, other plugins' claim logic, or live timing.
 */
final class SyntheticInteractions {
    private SyntheticInteractions() {}

    static void run(World world, SlimeworksItems items, JavaPlugin harness) {
        AtomicReference<Component> actionBar = new AtomicReference<>();
        AtomicReference<ItemStack> heldTool = new AtomicReference<>(ItemStack.of(Material.AIR));
        Player allowed = mockPlayer(world, true, actionBar, heldTool);
        Player forbidden = mockPlayer(world, false, new AtomicReference<>());
        int y = world.getMinHeight() + 12;

        Block table = world.getBlockAt(6, y, 6);
        Block dispenserBlock = table.getRelative(BlockFace.DOWN);
        table.setType(Material.CRAFTING_TABLE, false);
        dispenserBlock.setType(Material.DISPENSER, false);
        Inventory inventory = ((Dispenser) dispenserBlock.getState()).getInventory();
        EnhancedCraftingListener crafting = new EnhancedCraftingListener(items, harness.getLogger());
        try {
            // Invalid input must not throw from the feedback path or mutate the
            // dispenser. Check the actual user-facing first mismatch as well.
            inventory.clear();
            crafting.onInteract(clicked(allowed, table, null, EquipmentSlot.HAND));
            verify(Component.text("Recipe slot 1: expected stone, found empty. Check Slimeworks > Tools > Gold Pan.",
                    NamedTextColor.YELLOW).equals(actionBar.get()), "empty grid should explain missing slot");
            verify(Arrays.stream(inventory.getContents()).allMatch(stack -> stack == null || stack.getType().isAir()),
                    "empty grid should stay empty");

            fillRecipe(inventory);
            inventory.setItem(1, null);
            inventory.setItem(6, items.goldPan());
            ItemStack[] incomplete = inventory.getContents();
            crafting.onInteract(clicked(allowed, table, null, EquipmentSlot.HAND));
            verify(Component.text("Recipe slot 2: expected bowl, found empty. Check Slimeworks > Tools > Gold Pan.",
                    NamedTextColor.YELLOW).equals(actionBar.get()), "existing output must not hide missing input");
            verify(Arrays.equals(incomplete, inventory.getContents()), "incomplete grid consumed items");

            fillRecipe(inventory);
            ItemStack[] original = inventory.getContents();

            PlayerInteractEvent protectedClick = clicked(allowed, table, null, EquipmentSlot.HAND);
            protectedClick.setUseInteractedBlock(Event.Result.DENY);
            crafting.onInteract(protectedClick);
            verify(Arrays.equals(original, inventory.getContents()), "protected table click consumed ingredients");

            crafting.onInteract(clicked(forbidden, table, null, EquipmentSlot.HAND));
            verify(Arrays.equals(original, inventory.getContents()), "missing crafting permission consumed items");

            PlayerInteractEvent deniedItem = clicked(allowed, table, null, EquipmentSlot.HAND);
            deniedItem.setUseInteractedBlock(Event.Result.ALLOW);
            deniedItem.setUseItemInHand(Event.Result.DENY);
            crafting.onInteract(deniedItem);
            verify(Arrays.equals(original, inventory.getContents()),
                    "denied held-item use must not craft when the clicked block was allowed");

            PlayerInteractEvent cancelled = clicked(allowed, table, null, EquipmentSlot.HAND);
            cancelled.setCancelled(true);
            crafting.onInteract(cancelled);
            verify(Arrays.equals(original, inventory.getContents()),
                    "an already-cancelled event must not craft");

            crafting.onInteract(clicked(allowed, table, null, EquipmentSlot.OFF_HAND));
            verify(Arrays.equals(original, inventory.getContents()), "offhand duplicate click crafted");

            crafting.onInteract(new PlayerInteractEvent(allowed, Action.LEFT_CLICK_BLOCK, null,
                    table, BlockFace.UP, EquipmentSlot.HAND));
            verify(Arrays.equals(original, inventory.getContents()), "left click crafted unexpectedly");

            PlayerInteractEvent authorized = clicked(allowed, table, null, EquipmentSlot.HAND);
            crafting.onInteract(authorized);
            ItemStack result = inventory.getItem(0);
            verify(result != null && result.isSimilar(items.goldPan()) &&
                    RebarItem.isRebarItem(result, items.goldPanKey()),
                    "authorized mainhand click did not make native Gold Pan");
            verify(inventory.getItem(1) == null, "authorized click failed to consume Bowl");
            verify(authorized.useInteractedBlock() == Event.Result.DENY, "vanilla crafting GUI was not suppressed");

            ItemStack[] after = inventory.getContents();
            crafting.onInteract(clicked(allowed, table, null, EquipmentSlot.HAND));
            verify(Arrays.equals(after, inventory.getContents()), "rapid second click duplicated output");
        } finally {
            inventory.clear();
            table.setType(Material.AIR, false);
            dispenserBlock.setType(Material.AIR, false);
        }

        // A common human setup error is the Dispenser ABOVE the table.
        // The interaction should show an orientation hint and never craft.
        Block wrongTop = world.getBlockAt(14, y, 6);
        Block wrongBottom = wrongTop.getRelative(BlockFace.DOWN);
        wrongTop.setType(Material.DISPENSER, false);
        wrongBottom.setType(Material.CRAFTING_TABLE, false);
        Inventory upsideDown = ((Dispenser) wrongTop.getState()).getInventory();
        try {
            fillRecipe(upsideDown);
            ItemStack[] beforeUpsideDown = upsideDown.getContents();
            crafting.onInteract(clicked(allowed, wrongBottom, null, EquipmentSlot.HAND));
            verify(Arrays.equals(beforeUpsideDown, upsideDown.getContents()),
                    "Upside-down station must not craft or consume any contents");
        } finally {
            upsideDown.clear();
            wrongTop.setType(Material.AIR, false);
            wrongBottom.setType(Material.AIR, false);
        }

        Block gravel = world.getBlockAt(9, y, 9);
        gravel.setType(Material.GRAVEL, false);
        GoldPanListener pan = new GoldPanListener(items);
        heldTool.set(items.goldPan());
        BreakProtector protector = new BreakProtector(gravel);
        try {
            ItemStack fake = ItemStack.of(Material.BOWL);
            fake.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Gold Pan")));
            pan.onInteract(clicked(allowed, gravel, fake, EquipmentSlot.HAND));
            verify(gravel.getType() == Material.GRAVEL, "cosmetic fake Gold Pan harvested gravel");

            pan.onInteract(clicked(forbidden, gravel, items.goldPan(), EquipmentSlot.HAND));
            verify(gravel.getType() == Material.GRAVEL, "no-permission Gold Pan harvested gravel");

            PlayerInteractEvent denied = clicked(allowed, gravel, items.goldPan(), EquipmentSlot.HAND);
            denied.setUseInteractedBlock(Event.Result.DENY);
            pan.onInteract(denied);
            verify(gravel.getType() == Material.GRAVEL, "cancelled Gold Pan interaction harvested gravel");

            PlayerInteractEvent itemDenied = clicked(allowed, gravel, items.goldPan(), EquipmentSlot.HAND);
            itemDenied.setUseInteractedBlock(Event.Result.ALLOW);
            itemDenied.setUseItemInHand(Event.Result.DENY);
            long beforeItemDenial = nearbyItems(gravel);
            pan.onInteract(itemDenied);
            verify(gravel.getType() == Material.GRAVEL, "denied held-item use harvested gravel");
            verify(nearbyItems(gravel) == beforeItemDenial, "denied held-item use created rewards");

            pan.onInteract(clicked(allowed, gravel, items.goldPan(), EquipmentSlot.OFF_HAND));
            verify(gravel.getType() == Material.GRAVEL, "offhand Gold Pan harvested gravel");

            Bukkit.getPluginManager().registerEvents(protector, harness);
            long initialDrops = nearbyItems(gravel);
            pan.onInteract(clicked(allowed, gravel, items.goldPan(), EquipmentSlot.HAND));
            verify(protector.called, "Gold Pan failed to dispatch BlockBreakEvent");
            verify(gravel.getType() == Material.GRAVEL, "cancelled BlockBreakEvent removed gravel");
            verify(nearbyItems(gravel) == initialDrops, "cancelled BlockBreakEvent created item drops");
            HandlerList.unregisterAll(protector);

            // Real block mutation and real spawned item entities, still using a proxy Player.
            Set<UUID> existingDrops = rewardEntities(gravel).stream()
                    .map(Item::getUniqueId).collect(Collectors.toSet());
            try {
                pan.onInteract(clicked(allowed, gravel, items.goldPan(), EquipmentSlot.HAND));
                verify(gravel.getType() == Material.AIR, "authorized Gold Pan did not consume gravel");
                List<Item> rewards = newRewards(gravel, existingDrops);
                verify(rewards.size() == 1, "authorized Gold Pan must spawn exactly one reward entity");
                ItemStack reward = rewards.getFirst().getItemStack();
                verify(reward.getAmount() == 1, "Gold Pan must award exactly one item");
                verify(reward.isSimilar(items.siftedOre()) || reward.isSimilar(ItemStack.of(Material.FLINT))
                                || reward.isSimilar(ItemStack.of(Material.CLAY_BALL))
                                || reward.isSimilar(ItemStack.of(Material.IRON_NUGGET)),
                        "Gold Pan spawned an undocumented or non-native reward");
                pan.onInteract(clicked(allowed, gravel, items.goldPan(), EquipmentSlot.HAND));
                verify(newRewards(gravel, existingDrops).size() == 1,
                        "repeated Gold Pan click on consumed gravel duplicated rewards");
                harness.getLogger().info("SLIMEWORKS_NATIVE_GOLD_PAN_PASS (item denial, one reward, replay rejection)");
            } finally {
                newRewards(gravel, existingDrops).forEach(Item::remove);
            }
        } finally {
            HandlerList.unregisterAll(protector);
            gravel.setType(Material.AIR, false);
        }
        testPanAdmission(world, items, harness);
        testNetherPan(world, items, harness, allowed, forbidden, heldTool);
        heldTool.set(ItemStack.of(Material.AIR));
        testMetalInteractions(world, items, harness, allowed, forbidden);
    }


    private static void testPanAdmission(World world, SlimeworksItems items, JavaPlugin harness) {
        Block block = world.getBlockAt(9, world.getMinHeight() + 12, 9);
        Block adjacent = block.getRelative(BlockFace.EAST);
        var state = new PanPlayerState();
        var held = new AtomicReference<ItemStack>();
        Player player = mockPlayer(world, true, new AtomicReference<>(), held, state);
        var rolls = new java.util.concurrent.atomic.AtomicInteger();
        var rollCallback = new AtomicReference<Runnable>();
        var pan = new GoldPanListener(items, () -> {
            rolls.incrementAndGet();
            var callback = rollCallback.getAndSet(null);
            if (callback != null) callback.run();
            return 0;
        });
        var nested = new GoldPanListener(items, () -> { throw new AssertionError("Nested pan rolled"); });
        var protector = new BreakProtector(block);
        Bukkit.getPluginManager().registerEvents(protector, harness);
        try {
            for (Material input : List.of(Material.GRAVEL, Material.SOUL_SAND)) {
                ItemStack tool = input == Material.GRAVEL ? items.goldPan() : items.netherGoldPan();
                held.set(tool);
                block.setType(input, false);
                adjacent.setType(input, false);
                int beforeRolls = rolls.get();
                Set<UUID> existing = rewardEntities(block).stream().map(Item::getUniqueId).collect(Collectors.toSet());
                try {
                    state.online = false;
                    pan.onInteract(clicked(player, block, tool, EquipmentSlot.HAND));
                    state.online = true;
                    state.mode = GameMode.CREATIVE;
                    pan.onInteract(clicked(player, block, tool, EquipmentSlot.HAND));
                    state.mode = GameMode.SURVIVAL;
                    protector.deny = false;
                    protector.callback = () -> state.slot++;
                    pan.onInteract(clicked(player, block, tool, EquipmentSlot.HAND));
                    verify(block.getType() == input && rolls.get() == beforeRolls &&
                            newRewards(block, existing).isEmpty(), "Offline, creative or changed slot harvested");
                    state.slot = 0;
                    // The roll callback is another boundary: a changed selected slot must not consume a block.
                    rollCallback.set(() -> state.slot++);
                    pan.onInteract(clicked(player, block, tool, EquipmentSlot.HAND));
                    verify(block.getType() == input && rolls.get() == beforeRolls + 1 &&
                            newRewards(block, existing).isEmpty(), "Stale roll callback consumed a block");
                    state.slot = 0;
                    state.permissionCallback = () -> { throw new IllegalStateException("Injected permission failure"); };
                    var failed = clicked(player, block, tool, EquipmentSlot.HAND);
                    try {
                        pan.onInteract(failed);
                        throw new AssertionError("Expected permission callback failure");
                    } catch (IllegalStateException expected) {
                        verify(failed.useItemInHand() == Event.Result.DENY && block.getType() == input,
                                "Failed authorization left event open or consumed block");
                    }
                    var outer = clicked(player, block, tool, EquipmentSlot.HAND);
                    Runnable reenter = () -> {
                        var inner = clicked(player, adjacent, tool, EquipmentSlot.HAND);
                        nested.onInteract(inner);
                        verify(inner.useItemInHand() == Event.Result.DENY && adjacent.getType() == input,
                                "Nested cross-listener pan escaped guard");
                        outer.setCancelled(false);
                    };
                    state.permissionCallback = reenter;
                    protector.callback = reenter;
                    pan.onInteract(outer);
                    verify(block.getType() == Material.AIR && adjacent.getType() == input &&
                            rolls.get() == beforeRolls + 2 && newRewards(block, existing).size() == 1 &&
                            outer.useItemInHand() == Event.Result.DENY && held.get().equals(tool),
                            "Guard recovery, exact reward or cancellation failed");
                } finally {
                    newRewards(block, existing).forEach(Item::remove);
                }
            }
        } finally {
            HandlerList.unregisterAll(protector);
            block.setType(Material.AIR, false);
            adjacent.setType(Material.AIR, false);
        }
    }

    private static void testNetherPan(World world, SlimeworksItems items, JavaPlugin harness,
                                      Player allowed, Player forbidden, AtomicReference<ItemStack> held) {
        Block block = world.getBlockAt(9, world.getMinHeight() + 12, 9);
        var rolls = new java.util.concurrent.atomic.AtomicInteger();
        var next = new java.util.concurrent.atomic.AtomicInteger();
        var pan = new GoldPanListener(items, () -> { rolls.incrementAndGet(); return next.get(); });
        var rewards = java.util.Map.of(0, Material.QUARTZ, 50, Material.GOLD_NUGGET,
                75, Material.NETHER_WART, 85, Material.BLAZE_POWDER, 93, Material.GLOWSTONE_DUST, 98, Material.GHAST_TEAR);
        held.set(items.netherGoldPan());
        block.setType(Material.SOUL_SAND, false);
        var protector = new BreakProtector(block);
        try {
            pan.onInteract(clicked(allowed, block, items.goldPan(), EquipmentSlot.HAND));
            pan.onInteract(clicked(allowed, block, ItemStack.of(Material.BOWL), EquipmentSlot.HAND));
            pan.onInteract(clicked(forbidden, block, items.netherGoldPan(), EquipmentSlot.HAND));
            pan.onInteract(clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.OFF_HAND));
            var denied = clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.HAND);
            denied.setUseItemInHand(Event.Result.DENY);
            pan.onInteract(denied);
            held.set(items.goldPan());
            pan.onInteract(clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.HAND));
            held.set(items.netherGoldPan());
            Bukkit.getPluginManager().registerEvents(protector, harness);
            pan.onInteract(clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.HAND));
            verify(protector.called && block.getType() == Material.SOUL_SAND && rolls.get() == 0,
                    "Denied, wrong or stale tool rolled or consumed Soul Sand");
            HandlerList.unregisterAll(protector);

            for (var entry : rewards.entrySet()) {
                block.setType(Material.SOUL_SAND, false);
                next.set(entry.getKey());
                Set<UUID> existing = rewardEntities(block).stream().map(Item::getUniqueId).collect(Collectors.toSet());
                try {
                    pan.onInteract(clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.HAND));
                    var drops = newRewards(block, existing);
                    verify(block.getType() == Material.AIR && drops.size() == 1 &&
                            drops.getFirst().getItemStack().equals(ItemStack.of(entry.getValue())),
                            "Wrong Nether Gold Pan reward: " + entry.getKey());
                    pan.onInteract(clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.HAND));
                    verify(newRewards(block, existing).size() == 1, "Nether Gold Pan replay duplicated");
                    verify(held.get().equals(items.netherGoldPan()), "Pan tool must not be consumed");
                } finally {
                    newRewards(block, existing).forEach(Item::remove);
                }
            }
            verify(rolls.get() == 6, "One roll per successful block");
            for (Material invalid : List.of(Material.GRAVEL, Material.SOUL_SOIL)) {
                block.setType(invalid, false);
                pan.onInteract(clicked(allowed, block, items.netherGoldPan(), EquipmentSlot.HAND));
                verify(block.getType() == invalid && rolls.get() == 6, "Nether tool processed unsupported block");
            }
        } finally {
            HandlerList.unregisterAll(protector);
            block.setType(Material.AIR, false);
        }
        harness.getLogger().info("SLIMEWORKS_NATIVE_NETHER_PAN_PASS (six outcomes, stale hand, denials and replay)");
    }

    /** Test the public interaction path rather than bypassing permission checks via wash/smelt. */
    private static void testMetalInteractions(World world, SlimeworksItems items, JavaPlugin harness,
                                              Player allowed, Player forbidden) {
        for (String name : List.of("slimeworks.washer.use", "slimeworks.smeltery.use", "slimeworks.compressor.use", "slimeworks.pressure.use", "slimeworks.crusher.use", "slimeworks.grindstone.use")) {
            var permission = Bukkit.getPluginManager().getPermission(name);
            verify(permission != null && permission.getDefault().getValue(false),
                    "Survival users must have registered default permission: " + name);
        }
        int y = world.getMinHeight() + 45;
        Block washer = world.getBlockAt(10, y, 10);
        Block top = washer.getRelative(BlockFace.UP);
        Block cauldron = washer.getRelative(BlockFace.DOWN);
        washer.setType(Material.OAK_FENCE, false);
        top.setType(Material.DISPENSER, false);
        cauldron.setType(Material.CAULDRON, false);
        Inventory inv = ((Dispenser) top.getState()).getInventory();
        try {
            var listener = new OreWasherListener(items, null, harness.getLogger(), () -> MetalResource.LEAD.ordinal());
            assertMetalInteraction(inv, washer, allowed, forbidden, items.siftedOre(),
                    items.dust(MetalResource.LEAD), listener::onInteract);
        } finally {
            inv.clear();
            top.setType(Material.AIR, false);
            washer.setType(Material.AIR, false);
            cauldron.setType(Material.AIR, false);
        }

        Block fence = world.getBlockAt(10, y, 12);
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        Block east = dispenser.getRelative(BlockFace.EAST);
        Block west = dispenser.getRelative(BlockFace.WEST);
        Block fire = dispenser.getRelative(BlockFace.DOWN);
        Block base = fire.getRelative(BlockFace.DOWN);
        base.setType(Material.NETHERRACK, false);
        fire.setType(Material.FIRE, false);
        dispenser.setType(Material.DISPENSER, false);
        east.setType(Material.NETHER_BRICKS, false);
        west.setType(Material.NETHER_BRICKS, false);
        fence.setType(Material.NETHER_BRICK_FENCE, false);
        Inventory smeltInv = ((Dispenser) dispenser.getState()).getInventory();
        try {
            var listener = new SmelteryListener(items, null, harness.getLogger());
            assertMetalInteraction(smeltInv, fence, allowed, forbidden, items.dust(MetalResource.LEAD),
                    items.ingot(MetalResource.LEAD), listener::onInteract);
        } finally {
            smeltInv.clear();
            for (Block block : List.of(fence, dispenser, east, west, fire, base)) {
                block.setType(Material.AIR, false);
            }
        }
        Block compressorFence = world.getBlockAt(10, y, 14);
        Block compressorDispenser = compressorFence.getRelative(BlockFace.DOWN);
        Block pistonEast = compressorDispenser.getRelative(BlockFace.EAST);
        Block pistonWest = compressorDispenser.getRelative(BlockFace.WEST);
        compressorDispenser.setType(Material.DISPENSER, false);
        var facing = (org.bukkit.block.data.Directional) compressorDispenser.getBlockData();
        facing.setFacing(BlockFace.UP);
        compressorDispenser.setBlockData(facing, false);
        compressorFence.setType(Material.NETHER_BRICK_FENCE, false);
        pistonEast.setType(Material.PISTON, false);
        pistonWest.setType(Material.PISTON, false);
        Inventory compressorInv = ((Dispenser) compressorDispenser.getState()).getInventory();
        try {
            var listener = new com.wickidcow.slimeworks.CompressorListener(items, null, harness.getLogger());
            assertMetalInteraction(compressorInv, compressorFence, allowed, forbidden,
                    ItemStack.of(Material.COAL, 8), items.carbon(), listener::onInteract);
        } finally {
            compressorInv.clear();
            for (Block block : List.of(compressorFence, compressorDispenser, pistonEast, pistonWest)) {
                block.setType(Material.AIR, false);
            }
        }
        Block pressure = world.getBlockAt(8, y, 8);
        List<Block> structure = CarbonadoNativeChecks.buildPressure(pressure, BlockFace.EAST, BlockFace.WEST);
        Inventory pressureInv = ((Dispenser) pressure.getRelative(BlockFace.UP, 2).getState()).getInventory();
        try {
            var listener = new com.wickidcow.slimeworks.PressureChamberListener(items, null, harness.getLogger());
            assertMetalInteraction(pressureInv, pressure, allowed, forbidden,
                    items.carbonChunk(), items.syntheticDiamond(), listener::onInteract);
        } finally {
            pressureInv.clear();
            for (Block block : structure) block.setType(Material.AIR, false);
        }
        Block crusherFence = world.getBlockAt(12, y, 10);
        List<Block> crusherStructure = OreCrusherNativeChecks.buildCrusher(crusherFence, BlockFace.EAST, BlockFace.WEST);
        Inventory crusherInv = ((Dispenser) crusherFence.getRelative(BlockFace.DOWN).getState()).getInventory();
        try {
            var crusher = new com.wickidcow.slimeworks.OreCrusherListener(items, null, harness.getLogger());
            // Raw iron gives exactly one dust and cannot itself be re-crushed.
            assertMetalInteraction(crusherInv, crusherFence, allowed, forbidden,
                    ItemStack.of(Material.RAW_IRON), items.dust(MetalResource.IRON), crusher::onInteract);
        } finally {
            crusherInv.clear();
            for (Block block : crusherStructure) block.setType(Material.AIR, false);
        }
        Block grindingFence = world.getBlockAt(14, y, 12);
        Block grindingDispenser = grindingFence.getRelative(BlockFace.DOWN);
        GrindStoneNativeChecks.buildGrindStone(grindingFence);
        Inventory grindingInv = ((Dispenser) grindingDispenser.getState()).getInventory();
        try {
            var grinder = new com.wickidcow.slimeworks.GrindStoneListener(items, null, harness.getLogger());
            assertMetalInteraction(grindingInv, grindingFence, allowed, forbidden,
                    ItemStack.of(Material.WHEAT), items.wheatFlour(), grinder::onInteract);
        } finally {
            grindingInv.clear();
            grindingFence.setType(Material.AIR, false);
            grindingDispenser.setType(Material.AIR, false);
        }
        harness.getLogger().info("SLIMEWORKS_NATIVE_METAL_PERMISSIONS_PASS (defaults, denials, offhand, replay)");
    }

    private static void assertMetalInteraction(Inventory inventory, Block station, Player allowed,
                                                Player forbidden, ItemStack input, ItemStack output,
                                                java.util.function.Consumer<PlayerInteractEvent> handler) {
        inventory.clear();
        inventory.setItem(0, input.clone());
        ItemStack[] original = snapshot(inventory);

        PlayerInteractEvent deniedBlock = clicked(allowed, station, null, EquipmentSlot.HAND);
        deniedBlock.setUseInteractedBlock(Event.Result.DENY);
        handler.accept(deniedBlock);
        verify(Arrays.equals(original, snapshot(inventory)), "Denied metal machine block interaction consumed input");

        PlayerInteractEvent deniedItem = clicked(allowed, station, null, EquipmentSlot.HAND);
        deniedItem.setUseInteractedBlock(Event.Result.ALLOW);
        deniedItem.setUseItemInHand(Event.Result.DENY);
        handler.accept(deniedItem);
        verify(Arrays.equals(original, snapshot(inventory)), "Denied metal machine held-item interaction consumed input");

        handler.accept(clicked(forbidden, station, null, EquipmentSlot.HAND));
        verify(Arrays.equals(original, snapshot(inventory)), "Missing machine permission consumed input");
        handler.accept(clicked(allowed, station, null, EquipmentSlot.OFF_HAND));
        verify(Arrays.equals(original, snapshot(inventory)), "Offhand machine event consumed input");
        handler.accept(new PlayerInteractEvent(allowed, Action.LEFT_CLICK_BLOCK, null,
                station, BlockFace.UP, EquipmentSlot.HAND));
        verify(Arrays.equals(original, snapshot(inventory)), "Left-click machine event consumed input");

        PlayerInteractEvent authorized = clicked(allowed, station, null, EquipmentSlot.HAND);
        handler.accept(authorized);
        ItemStack result = inventory.getItem(0);
        verify(result != null && result.isSimilar(output) && result.getAmount() == 1,
                "Authorized mainhand click must replace one input with one authentic result");
        verify(authorized.useInteractedBlock() == Event.Result.DENY, "Authorized event must suppress vanilla interaction");
        ItemStack[] after = snapshot(inventory);
        handler.accept(clicked(allowed, station, null, EquipmentSlot.HAND));
        verify(Arrays.equals(after, snapshot(inventory)), "Repeated click duplicated a metal machine output");
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        ItemStack[] contents = inventory.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null) contents[i] = contents[i].clone();
        }
        return contents;
    }

    private static PlayerInteractEvent clicked(Player player, Block block, ItemStack item, EquipmentSlot hand) {
        return new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, item, block, BlockFace.UP, hand);
    }

    private static List<Item> rewardEntities(Block block) {
        return block.getWorld().getNearbyEntities(block.getLocation().add(0.5, 0.5, 0.5), 2, 2, 2)
                .stream().filter(Item.class::isInstance).map(Item.class::cast).toList();
    }

    private static List<Item> newRewards(Block block, Set<UUID> existing) {
        return rewardEntities(block).stream().filter(item -> !existing.contains(item.getUniqueId())).toList();
    }

    private static long nearbyItems(Block block) {
        return rewardEntities(block).size();
    }

    private static void fillRecipe(Inventory inventory) {
        inventory.clear();
        for (int i = 0; i < 6; i++) inventory.setItem(i, ItemStack.of(i == 1 ? Material.BOWL : Material.STONE));
    }

    private static Player mockPlayer(World world, boolean permitted, AtomicReference<Component> actionBar) {
        return mockPlayer(world, permitted, actionBar, new AtomicReference<>(ItemStack.of(Material.AIR)));
    }

    private static Player mockPlayer(World world, boolean permitted, AtomicReference<Component> actionBar,
                                     AtomicReference<ItemStack> held) {
        return mockPlayer(world, permitted, actionBar, held, new PanPlayerState());
    }

    private static final class PanPlayerState {
        boolean online = true;
        GameMode mode = GameMode.SURVIVAL;
        int slot;
        Runnable permissionCallback;
    }

    private static Player mockPlayer(World world, boolean permitted, AtomicReference<Component> actionBar,
                                     AtomicReference<ItemStack> held, PanPlayerState state) {
        UUID id = UUID.nameUUIDFromBytes(("slimeworks-ci-" + permitted).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        // Rebar legitimately reads Player.getInventory().getItemInMainHand()
        // when our Gold Pan sends a synthetic BlockBreakEvent. A null proxy
        // inventory creates misleading NPE spam despite assertions passing.
        PlayerInventory fakeInventory = (PlayerInventory) Proxy.newProxyInstance(
                PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getItemInMainHand" -> held.get().clone();
                    case "getHeldItemSlot" -> state.slot;
                    case "getItemInOffHand" -> ItemStack.of(Material.AIR);
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> "SlimeworksCIEmptyPlayerInventory";
                    default -> zero(method.getReturnType());
                });
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "sendActionBar" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Component component) {
                            actionBar.set(component);
                        }
                        yield null;
                    }
                    case "hasPermission" -> {
                        if (state.permissionCallback != null) {
                            var callback = state.permissionCallback;
                            state.permissionCallback = null;
                            callback.run();
                        }
                        yield permitted;
                    }
                    case "getUniqueId" -> id;
                    case "getName" -> "SlimeworksSyntheticCI";
                    case "getGameMode" -> state.mode;
                    case "getInventory" -> fakeInventory;
                    case "getWorld" -> world;
                    case "getLocation" -> world.getSpawnLocation();
                    case "getServer" -> Bukkit.getServer();
                    case "getType" -> EntityType.PLAYER;
                    case "isOnline" -> state.online;
                    case "isValid" -> true;
                    case "isDead", "isOp" -> false;
                    case "toString" -> "SlimeworksSyntheticCI";
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> zero(method.getReturnType());
                });
    }

    private static Object zero(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0d;
        if (type == float.class) return 0.0f;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        throw new IllegalArgumentException("Unsupported primitive type: " + type);
    }

    private static void verify(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static final class BreakProtector implements Listener {
        final Block target;
        boolean called;
        boolean deny = true;
        Runnable callback;

        BreakProtector(Block target) { this.target = target; }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onBreak(BlockBreakEvent event) {
            if (event.getBlock().equals(target)) {
                called = true;
                if (callback != null) {
                    var next = callback;
                    callback = null;
                    next.run();
                }
                if (deny) event.setCancelled(true);
            }
        }
    }
}
