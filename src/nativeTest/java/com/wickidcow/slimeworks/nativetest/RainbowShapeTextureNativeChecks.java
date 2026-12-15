package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RainbowShapeBlock;
import com.wickidcow.slimeworks.RainbowAnimation;
import com.wickidcow.slimeworks.RainbowBlock;
import com.wickidcow.slimeworks.RainbowShapeItem;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder;
import com.wickidcow.slimeworks.RainbowFamily;
import com.wickidcow.slimeworks.RainbowShapeFamily;
import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.RebarBlock;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Test-only registration exercises actual Rebar packet texture objects, not
 * connected clients. No fixture IDs are registered in the production plugin.
 */
final class RainbowShapeTextureNativeChecks {
    private RainbowShapeTextureNativeChecks() {}

    static void run(World world, JavaPlugin addon, Logger logger) {
        var registered = new ArrayList<RainbowShapeFamily>();
        var registeredItems = new ArrayList<RainbowShapeFamily>();
        var position = world.getBlockAt(45, world.getMinHeight() + 86, 45);
        try {
            var items = new com.wickidcow.slimeworks.SlimeworksItems(addon);
            expectRejectedCatalog(items, RainbowShapeFamily.SLAB.key());
            for (var family : RainbowShapeFamily.values()) {
                check(!RebarRegistry.BLOCKS.getKeys().contains(family.key()) &&
                        !RebarRegistry.ITEMS.getKeys().contains(family.key()),
                        "Prototype unexpectedly enabled for production: " + family);
                // Test-only native item identity; no production mapping or asset change.
                var template = new com.wickidcow.slimeworks.SlimeworksItems(addon).rainbowShape(family);
                RebarItem.register(RainbowShapeItem.class, template).withBlock(family.key());
                registeredItems.add(family);
                RebarBlock.register(RainbowShapeBlock.class, family.carrier(), family.key());
                registered.add(family);
                var itemSchema = RebarRegistry.ITEMS.get(family.key());
                check(itemSchema != null && family.key().equals(itemSchema.getRebarBlockKey()),
                        "Rainbow shape item lost Rebar block association: " + family.key());
                var placed = BlockStorage.placeBlock(position, family.key());
                check(placed instanceof RainbowShapeBlock, "Native shape creation failed");
                var shape = (RainbowShapeBlock) placed;
                check(shape.family() == family && position.getType() == family.carrier(),
                        "Wrong native shape carrier");
                check(family.stateCount() == (family.carrier() == Material.STONE_SLAB ? 3 : 40),
                        "Incorrect cached state count");

                // A phase advance before first view must not initialize an entity.
                check(!shape.textureInitialized() && shape.advanceColor(1) && !shape.textureInitialized(),
                        "Unseen shape eagerly created a texture entity");
                var texture = shape.getBlockTextureEntity();
                check(texture != null && texture.isSpawned() && shape.textureInitialized() &&
                        texture.getItemDisplayTransform() == ItemDisplay.ItemDisplayTransform.FIXED,
                        "Rebar packet texture candidate was not initialized");
                check(texture.getViewers().isEmpty(), "Unexpected viewer in isolated CI world");

                if (family.carrier() == Material.STONE_SLAB) {
                    for (var type : Slab.Type.values()) {
                        var slab = (Slab) family.carrier().createBlockData();
                        slab.setType(type);
                        slab.setWaterlogged(type != Slab.Type.DOUBLE);
                        position.setBlockData(slab, false);
                        verify(shape, "slab", lower(type));
                        verifyDrop(shape, type == Slab.Type.DOUBLE ? 2 : 1);
                        verifyMergePreview(shape, type);
                        verifyDryMergePlan(shape, type);
                        verifyDryMergeCommit(shape, type, logger);
                    }
                } else {
                    for (var half : Bisected.Half.values())
                        for (var facing : java.util.List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST))
                            for (var corner : Stairs.Shape.values()) {
                                var stairs = (Stairs) family.carrier().createBlockData();
                                stairs.setHalf(half); stairs.setFacing(facing); stairs.setShape(corner);
                                stairs.setWaterlogged(true);
                                position.setBlockData(stairs, false);
                                verify(shape, "stairs", lower(half) + "/" + lower(facing) + "/" + lower(corner));
                                verifyDrop(shape, 1);
                                check(shape.previewDirectMerge(template, BlockFace.UP) == null,
                                        "Stair accepted a slab merge");
                            }
                }
                position.setType(Material.DIRT, false);
                check(shape.getDropItem(new BlockBreakContext.PluginBreak(position)) == null,
                        "Foreign carrier returned a native shape drop");
                check(!shape.advanceColor(2) && position.getType() == Material.DIRT &&
                        routeMatches(shape.getBlockTextureItem(), null, family) &&
                        routeMatches(texture.getItemStack(), null, family),
                        "Foreign block overwritten or retained a stale packet overlay");
                // Recovery on the same palette phase must restore the model,
                // without rewriting the replacement carrier's native state.
                position.setBlockData(family.carrier().createBlockData(), false);
                String restored = position.getBlockData().getAsString();
                check(shape.advanceColor(0) &&
                        routeMatches(texture.getItemStack(), family.model(position.getBlockData(), 0), family) &&
                        restored.equals(position.getBlockData().getAsString()),
                        "Same-phase carrier recovery did not restore the packet model");
                BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, false, true));
            }
            verifySharedAnimation(world, addon, logger);
            // No live shape remains at this position. Temporarily substitute
            // an incompatible schema, then restore the exact test registration.
            var family = RainbowShapeFamily.SLAB;
            RebarRegistry.BLOCKS.unregister(family.key());
            try {
                expectRejectedCatalog(items, family.key());
                RebarBlock.register(RainbowShapeBlock.class, Material.STONE_STAIRS, family.key());
                expectRejectedCatalog(items, family.key());
            } finally {
                if (RebarRegistry.BLOCKS.get(family.key()) != null)
                    RebarRegistry.BLOCKS.unregister(family.key());
                RebarBlock.register(RainbowShapeBlock.class, family.carrier(), family.key());
            }
            RainbowShapeCraftingNativeChecks.run(world, addon, logger);
            RainbowShapeGuideNativeChecks.run(addon, items, logger);
            RainbowShapePlacementNativeChecks.run(world, addon, logger);
            RainbowSlabMergeInteractionNativeChecks.run(world, addon, logger);
            logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_REGISTRY_PASS (missing and incompatible shape schemas rejected)");
        } finally {
            if (BlockStorage.get(position) != null)
                BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, false, true));
            position.setType(Material.AIR, false);
            for (var family : registered) RebarRegistry.BLOCKS.unregister(family.key());
            for (var family : registeredItems) RebarRegistry.ITEMS.unregister(family.key());
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_DRY_MERGE_POSTWRITE_PASS (reentry, mode change, foreign slot and carrier)");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_DRY_MERGE_COMMIT_PASS (exact debit, creative, stale plan, injected debit faults)");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_DRY_MERGE_PLAN_PASS (collision, exact hand debit, stale plan and water rejection)");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SLAB_PREVIEW_PASS (matching family, exposed face, detached geometry, no debit)");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_DROPS_PASS (native item identity, one/two units, no-drop and foreign carrier)");
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_TEXTURE_PASS (eight schemas, cached state models, same-phase geometry refresh, foreign overlay cleanup)");
    }

    /**
     * Real Rebar lifecycle callbacks feed both block kinds into one test
     * queue. Run bounded batches synchronously inside this fixture; no timing
     * or connected-client claim is made.
     */
    private static void expectRejectedCatalog(com.wickidcow.slimeworks.SlimeworksItems items,
                                              org.bukkit.NamespacedKey key) {
        try {
            com.wickidcow.slimeworks.RainbowShapeRecipes.catalog(items);
        } catch (IllegalStateException expected) {
            check(expected.getMessage().equals("Shape registry is not ready: " + key),
                    "Unexpected shape registry rejection: " + expected);
            return;
        }
        throw new AssertionError("Incomplete shape registry accepted: " + key);
    }

    private static void verifySharedAnimation(World world, JavaPlugin addon, Logger logger) {
        var positions = new ArrayList<org.bukkit.block.Block>();
        for (int x=40; x<45; x++)
            positions.add(world.getBlockAt(x, world.getMinHeight()+87, 44));
        var mixed = new RainbowAnimation(addon, 2, 20, 4, true);
        var disabled = new RainbowAnimation(addon, 2, 20, 4, false);
        Bukkit.getPluginManager().registerEvents(mixed, addon);
        try {
            var first = (RainbowBlock) BlockStorage.placeBlock(positions.get(0), RainbowFamily.WOOL.key());
            var slab = (RainbowShapeBlock) BlockStorage.placeBlock(positions.get(1), RainbowShapeFamily.SLAB.key());
            var second = (RainbowBlock) BlockStorage.placeBlock(positions.get(2), RainbowFamily.GLASS.key());
            var stair = (RainbowShapeBlock) BlockStorage.placeBlock(positions.get(3), RainbowShapeFamily.STAIRS.key());
            var overflow = (RainbowShapeBlock) BlockStorage.placeBlock(positions.get(4), RainbowShapeFamily.SLAB_XMAS.key());
            check(first != null && slab != null && second != null && stair != null && overflow != null,
                    "Could not place mixed rainbow fixture");
            check(mixed.running() && mixed.trackedCount() == 4, "Mixed lifecycle admission exceeded cap");
            mixed.track(slab); // Duplicate admission at capacity is idempotent.
            disabled.track(first); disabled.track(slab);
            check(mixed.trackedCount() == 4 && !disabled.running() && disabled.trackedCount() == 0,
                    "Duplicate admission or disabled mixed queue failed");

            var slabData = (Slab) slab.getBlock().getBlockData();
            slabData.setType(Slab.Type.TOP);
            slabData.setWaterlogged(true);
            slab.getBlock().setBlockData(slabData, false);
            var stairsData = (Stairs) stair.getBlock().getBlockData();
            stairsData.setFacing(BlockFace.WEST);
            stairsData.setHalf(Bisected.Half.TOP);
            stairsData.setShape(Stairs.Shape.INNER_LEFT);
            stair.getBlock().setBlockData(stairsData, false);
            String slabBefore = slab.getBlock().getBlockData().getAsString();
            String stairsBefore = stair.getBlock().getBlockData().getAsString();
            var stairTexture = stair.getBlockTextureEntity();
            check(stairTexture != null && !slab.textureInitialized() && !overflow.textureInitialized(),
                    "Unexpected eager texture initialization");

            check(mixed.step(1) == 2 &&
                    first.getBlock().getType() == first.family().color(1) &&
                    modelMatches(slab, 1) &&
                    second.getBlock().getType() == second.family().color(0) &&
                    modelMatches(stair, 0) && modelMatches(overflow, 0),
                    "First mixed update exceeded budget or lost FIFO order");
            check(mixed.step(1) == 2 &&
                    second.getBlock().getType() == second.family().color(1) &&
                    modelMatches(stair, 1) && modelMatches(overflow, 0),
                    "Second mixed update was not fair");
            check(slabBefore.equals(slab.getBlock().getBlockData().getAsString()) &&
                    stairsBefore.equals(stair.getBlock().getBlockData().getAsString()) &&
                    !slab.textureInitialized() && !overflow.textureInitialized(),
                    "Shared phase update changed physical state or initialized an unseen texture");
            check(routeMatches(stairTexture.getItemStack(),
                    stair.family().model(stair.getBlock().getBlockData(), 1), stair.family()),
                    "Shared queue did not refresh initialized packet model");

            BlockStorage.breakBlock(first.getBlock(), new BlockBreakContext.PluginBreak(first.getBlock(), false, true));
            check(mixed.trackedCount() == 3 && modelMatches(overflow, 0),
                    "Break did not release slot or secretly admit overflow");
            mixed.track(overflow); // Model a later lifecycle admission with room.
            check(mixed.trackedCount() == 4, "Shape readmission failed");
            stair.getBlock().setType(Material.DIRT, false);
            check(mixed.step(2) == 2 && mixed.step(2) == 2 &&
                    mixed.trackedCount() == 3 && modelMatches(overflow, 2) &&
                    stair.getBlock().getType() == Material.DIRT &&
                    routeMatches(stairTexture.getItemStack(), null, stair.family()),
                    "Foreign carrier was not evicted and its overlay cleared");
            for (var position : positions)
                if (BlockStorage.get(position) != null)
                    BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, false, true));
            check(mixed.trackedCount() == 0 && !mixed.running(), "Mixed queue failed idle shutdown");
            mixed.close();
            mixed.track(slab);
            check(!mixed.running() && mixed.trackedCount() == 0, "Closed mixed queue rearmed");
        } finally {
            mixed.close(); disabled.close();
            HandlerList.unregisterAll(mixed);
            for (var position : positions) {
                if (BlockStorage.get(position) != null)
                    BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, false, true));
                position.setType(Material.AIR, false);
            }
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_MIXED_QUEUE_PASS (shared budget, cap, real place/break callbacks, lazy overlays)");
    }

    private static void verifyMergePreview(RainbowShapeBlock shape, Slab.Type type) {
        var position = shape.getBlock();
        var before = position.getBlockData().getAsString();
        var held = RebarRegistry.ITEMS.getOrThrow(shape.family().key()).createNewItemStack();
        held.setAmount(3);
        var snapshot = held.clone();
        var other = shape.family() == RainbowShapeFamily.SLAB ?
                RainbowShapeFamily.SLAB_XMAS : RainbowShapeFamily.SLAB;
        var foreign = ItemStackBuilder.rebar(Material.STONE_SLAB, other.key()).build();
        var exposed = type == Slab.Type.TOP ? BlockFace.DOWN : BlockFace.UP;
        for (var face : BlockFace.values()) {
            var proposal = shape.previewDirectMerge(held, face);
            boolean valid = type != Slab.Type.DOUBLE && face == exposed;
            check((proposal != null) == valid, "Wrong direct merge face or double-slab admission");
            if (valid) {
                check(proposal.getType() == Slab.Type.DOUBLE && !proposal.isWaterlogged() &&
                        proposal.getMaterial() == Material.STONE_SLAB, "Invalid proposed double slab");
                proposal.setType(Slab.Type.BOTTOM);
                check(shape.previewDirectMerge(held, face).getType() == Slab.Type.DOUBLE,
                        "A caller modified a later merge proposal");
            }
        }
        check(shape.previewDirectMerge(foreign, exposed) == null &&
                shape.previewDirectMerge(new org.bukkit.inventory.ItemStack(Material.STONE_SLAB), exposed) == null &&
                shape.previewDirectMerge(null, exposed) == null &&
                shape.previewDirectMerge(held, null) == null,
                "Foreign item, empty hand or absent face admitted");
        var oversized = held.clone();
        oversized.setAmount(held.getMaxStackSize() + 1);
        check(shape.previewDirectMerge(oversized, exposed) == null,
                "Oversized stack admitted");
        check(before.equals(position.getBlockData().getAsString()) && held.equals(snapshot),
                "Preview modified world state or item count");
    }

    private static void verifyDryMergePlan(RainbowShapeBlock shape, Slab.Type type) {
        var position = shape.getBlock();
        var originalData = position.getBlockData();
        var held = RebarRegistry.ITEMS.getOrThrow(shape.family().key()).createNewItemStack();
        held.setAmount(3);
        var face = type == Slab.Type.TOP ? BlockFace.DOWN : BlockFace.UP;
        check(shape.prepareDryDirectMerge(held, face, false) == null,
                "Waterlogged or double slab admitted to dry commit planning");
        if (type == Slab.Type.DOUBLE) return;
        var dry = (Slab) originalData.clone();
        dry.setWaterlogged(false);
        position.setBlockData(dry, false);
        try {
            var plan = shape.prepareDryDirectMerge(held, face, false);
            check(plan != null && plan.isCurrent(held, false), "Dry slab plan rejected");
            check(plan.remainder().getAmount() == 2 && plan.remainder().isSimilar(held) &&
                    plan.after().getType() == Slab.Type.DOUBLE &&
                    plan.before().getType() == type, "Incorrect proposed survival debit");
            plan.original().setAmount(1);
            plan.remainder().setAmount(1);
            plan.after().setType(Slab.Type.BOTTOM);
            check(plan.original().getAmount() == 3 && plan.remainder().getAmount() == 2 &&
                    plan.after().getType() == Slab.Type.DOUBLE, "Mutable plan snapshot escaped");
            var changed = held.clone();
            changed.setAmount(1);
            check(!plan.isCurrent(changed, false) && !plan.isCurrent(held, true),
                    "Stale hand quantity or mode admitted");
            var single = shape.prepareDryDirectMerge(changed, face, false);
            var creative = shape.prepareDryDirectMerge(changed, face, true);
            check(single != null && single.remainder() == null && creative != null &&
                    creative.remainder().equals(changed), "Single-item or creative debit incorrect");
            var location = position.getLocation().add(0.5,
                    type == Slab.Type.BOTTOM ? 0.6 : 0.1, 0.5);
            var occupant = position.getWorld().spawn(location, org.bukkit.entity.ArmorStand.class);
            try {
                check(shape.prepareDryDirectMerge(held, face, false) == null &&
                        !plan.isCurrent(held, false), "Occupied new half admitted");
            } finally {
                occupant.remove();
            }
            position.setBlockData(originalData, false);
            check(!plan.isCurrent(held, false) && held.getAmount() == 3,
                    "Water state changed but plan remained current");
        } finally {
            position.setBlockData(originalData, false);
        }
    }

    private static void verifyDryMergeCommit(RainbowShapeBlock shape, Slab.Type type, Logger logger) {
        if (type == Slab.Type.DOUBLE) return;
        var position = shape.getBlock();
        var saved = position.getBlockData();
        var dry = (Slab) saved.clone();
        dry.setWaterlogged(false);
        var face = type == Slab.Type.TOP ? BlockFace.DOWN : BlockFace.UP;
        var held = RebarRegistry.ITEMS.getOrThrow(shape.family().key()).createNewItemStack();
        held.setAmount(3);
        var inventory = Bukkit.createInventory(null, 9);
        var sentinel = new org.bukkit.inventory.ItemStack(Material.DIRT, 7);
        inventory.setItem(4, sentinel.clone());
        try {
            for (boolean creative : new boolean[]{false, true}) {
                for (int count : new int[]{1, 3}) {
                    position.setBlockData(dry, false);
                    var stack = held.clone();
                    stack.setAmount(count);
                    inventory.setItem(0, stack);
                    var plan = shape.prepareDryDirectMerge(stack, face, creative);
                    check(plan != null && plan.commitAuthorized(inventory, 0, () -> creative, logger),
                            "Authorized fixture merge failed");
                    var remaining = inventory.getItem(0);
                    int expected = creative ? count : count - 1;
                    check(expected == 0 ? remaining == null || remaining.getType().isAir() :
                            remaining != null && remaining.isSimilar(stack) && remaining.getAmount() == expected,
                            "Incorrect actual slot debit");
                    check(((Slab) position.getBlockData()).getType() == Slab.Type.DOUBLE &&
                            BlockStorage.get(position) == shape && sentinel.equals(inventory.getItem(4)),
                            "Merge changed native identity or unrelated slot");
                    verifyDrop(shape, 2);
                    check(!plan.commitAuthorized(inventory, 0, () -> creative, logger),
                            "Committed plan replayed");
                }
            }
            position.setBlockData(dry, false);
            inventory.setItem(0, held.clone());
            var stale = shape.prepareDryDirectMerge(held, face, false);
            check(stale != null, "Missing stale fixture plan");
            var changed = held.clone();
            changed.setAmount(2);
            inventory.setItem(0, changed);
            check(!stale.commitAuthorized(inventory, 0, () -> false, logger) &&
                    changed.equals(inventory.getItem(0)) && dry.equals(position.getBlockData()),
                    "Stale commit overwrote inventory or block");

            // A real Bukkit inventory backs a proxy whose first setter can
            // apply the debit and then throw, ignore it, or replace the slot.
            for (int fault = 0; fault < 3; fault++) {
                inventory.setItem(0, held.clone());
                final int mode = fault;
                var writes = new int[1];
                var proxy = (org.bukkit.inventory.Inventory) java.lang.reflect.Proxy.newProxyInstance(
                        org.bukkit.inventory.Inventory.class.getClassLoader(),
                        new Class<?>[]{org.bukkit.inventory.Inventory.class}, (object, method, args) -> {
                            if (method.getName().equals("setItem") && ++writes[0] == 1) {
                                if (mode == 0) {
                                    inventory.setItem((int) args[0], (org.bukkit.inventory.ItemStack) args[1]);
                                    throw new IllegalStateException("intentional throw after debit");
                                }
                                if (mode == 2)
                                    inventory.setItem((int) args[0], sentinel.clone());
                                return null;
                            }
                            try {
                                return method.invoke(inventory, args);
                            } catch (java.lang.reflect.InvocationTargetException exception) {
                                throw exception.getCause();
                            }
                        });
                var plan = shape.prepareDryDirectMerge(held, face, false);
                check(plan != null && !plan.commitAuthorized(proxy, 0, () -> false, logger),
                        "Faulty debit reported success");
                check(dry.equals(position.getBlockData()) && BlockStorage.get(position) == shape &&
                        (mode == 2 ? sentinel : held).equals(inventory.getItem(0)) &&
                        sentinel.equals(inventory.getItem(4)), "Faulty debit corrupted fixture state");
                check(writes[0] == (mode == 0 ? 2 : 1), "Unexpected refund write");
            }

            // Exercise a nested call before the first debit. The same plan
            // must already be claimed, even while reading the initial mode.
            position.setBlockData(dry, false);
            inventory.setItem(0, held.clone());
            var reentrant = shape.prepareDryDirectMerge(held, face, false);
            check(reentrant != null, "Missing reentry fixture plan");
            var nested = new boolean[1];
            check(reentrant.commitAuthorized(inventory, 0, () -> {
                if (!nested[0]) {
                    nested[0] = true;
                    check(!reentrant.commitAuthorized(inventory, 0, () -> false, logger),
                            "Reentrant plan committed");
                }
                return false;
            }, logger), "Outer reentry fixture failed");
            check(nested[0] && inventory.getItem(0).getAmount() == 2 &&
                    ((Slab) position.getBlockData()).getType() == Slab.Type.DOUBLE,
                    "Reentrant attempt charged or placed twice");

            // Inject changes after the actual Bukkit block write, at the
            // final mode read. No fake block setter or player event is used.
            for (int fault = 0; fault < 3; fault++) {
                position.setBlockData(dry, false);
                inventory.setItem(0, held.clone());
                var plan = shape.prepareDryDirectMerge(held, face, false);
                check(plan != null, "Missing post-write fixture plan");
                final int mode = fault;
                var injected = new boolean[1];
                check(!plan.commitAuthorized(inventory, 0, () -> {
                    if (position.getBlockData() instanceof Slab slab &&
                            slab.getType() == Slab.Type.DOUBLE) {
                        injected[0] = true;
                        if (mode == 1) inventory.setItem(0, sentinel.clone());
                        if (mode == 2) position.setType(Material.DIRT, false);
                        return mode == 0;
                    }
                    return false;
                }, logger), "Post-write change incorrectly reported success");
                check(injected[0] && sentinel.equals(inventory.getItem(4)),
                        "Post-write injection did not execute or touched unrelated slot");
                var paid = held.clone();
                paid.setAmount(2);
                check((mode == 2 ? position.getType() == Material.DIRT :
                        dry.equals(position.getBlockData())) &&
                        (mode == 0 ? held : mode == 1 ? sentinel : paid).equals(inventory.getItem(0)) &&
                        BlockStorage.get(position) == shape,
                        "Post-write rollback overwrote foreign state or issued unsafe refund");
                check(!plan.commitAuthorized(inventory, 0, () -> false, logger),
                        "Failed post-write plan replayed");
            }
        } finally {
            position.setBlockData(saved, false);
        }
    }

    private static void verifyDrop(RainbowShapeBlock shape, int count) {
        var position = shape.getBlock();
        var before = position.getBlockData().getAsString();
        var expected = RebarRegistry.ITEMS.getOrThrow(shape.family().key()).createNewItemStack();
        var drop = shape.getDropItem(new BlockBreakContext.PluginBreak(position));
        check(drop != null && drop.isSimilar(expected) && drop.getAmount() == count,
                "Incorrect native shape drop: " + shape.family() + " / " + before);
        drop.setAmount(1);
        var next = shape.getDropItem(new BlockBreakContext.PluginBreak(position));
        check(next != null && next.isSimilar(expected) && next.getAmount() == count &&
                before.equals(position.getBlockData().getAsString()),
                "Drop calculation mutated the template or carrier");
        var noDrop = new BlockBreakContext.PluginBreak(position, false, true);
        check(!noDrop.normallyDrops() && shape.getDropItem(noDrop) == null,
                "No-drop context returned a shape item");
    }

    private static boolean modelMatches(RainbowShapeBlock shape, int phase) {
        return routeMatches(shape.getBlockTextureItem(),
                shape.family().model(shape.getBlock().getBlockData(), phase), shape.family());
    }

    private static void verify(RainbowShapeBlock shape, String kind, String suffix) {
        var position = shape.getBlock();
        var before = position.getBlockData().getAsString();
        var palette = shape.family().concrete();
        // Do not manually refresh after changing the native geometry. Each
        // preceding loop finishes at phase zero, so the next state's first
        // update must repair the overlay even if the phase has not changed.
        for (int phase = 0; phase <= palette.colorCount(); phase++) {
            String color = palette.color(phase).getKey().getKey().replaceFirst("_concrete$", "");
            Key expected = Key.key("slimeworks:prototype/rainbow_shapes/" + kind + "/" + color + "/" + suffix);
            check(shape.advanceColor(phase) &&
                    routeMatches(shape.getBlockTextureItem(), expected, shape.family()) &&
                    routeMatches(shape.getBlockTextureEntity().getItemStack(), expected, shape.family()),
                    "Packet model did not update: " + expected);
            check(before.equals(position.getBlockData().getAsString()), "Color update modified collision/state");
        }
    }

    static boolean routeMatches(org.bukkit.inventory.ItemStack item, Key expected, RainbowShapeFamily family) {
        if (item == null || !Key.key("minecraft:air").equals(item.getData(DataComponentTypes.ITEM_MODEL)))
            return false;
        var data = item.getData(DataComponentTypes.CUSTOM_MODEL_DATA);
        String route = expected == null ? "slimeworks:rainbow_shape_hidden" : expected.toString();
        return data != null && data.strings().size() >= 2 &&
                route.equals(data.strings().getFirst()) &&
                family.key().toString().equals(data.strings().get(1));
    }

    private static String lower(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
