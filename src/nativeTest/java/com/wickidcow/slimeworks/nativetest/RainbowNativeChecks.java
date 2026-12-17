package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.item.RebarItem;
import io.github.pylonmc.rebar.registry.RebarRegistry;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.logging.Logger;

final class RainbowNativeChecks {
    private RainbowNativeChecks() {}
    private static final int[][] RING = {{-1,-1},{0,-2},{1,-1},{-2,0},{2,0},{-1,1},{0,2},{1,1}};

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var catalog = AncientAltarRecipes.catalog(items);
        // The independent elemental fixture exercises nineteen non-rainbow rituals.
        // The family loop below exercises each of the twenty-four rainbow recipes.
        check(catalog.size() == 43, "Expected forty-three rituals");
        check(catalog.stream().map(AncientAltarRecipes.Ritual::id).distinct().count() == 43,
                "Duplicate ritual IDs in shared catalog");
        check(catalog.stream().filter(r -> r.id().startsWith("ritual_rainbow_")).count() == 24,
                "Expected exactly twenty-four rainbow rituals");
        check(catalog.stream().filter(r -> r.id().equals("ritual_trident")).count() == 1,
                "Expected exactly one ordinary Trident ritual");
        check(catalog.stream().filter(r -> r.id().equals("ritual_totem_of_undying")).count() == 1,
                "Expected exactly one ordinary Totem ritual");
        check(catalog.stream().filter(r -> r.id().equals("ritual_elytra_scale")).count() == 1,
                "Expected one Elytra Scale ritual");
        check(catalog.stream().filter(r -> r.id().equals("ritual_elytra")).count() == 1,
                "Expected one Elytra ritual");
        check(catalog.stream().filter(r -> r.id().equals("ritual_infused_elytra")).count() == 1,
                "Expected one Infused Elytra ritual");
        check(catalog.stream().filter(r -> r.id().equals("ritual_soulbound_elytra")).count() == 1,
                "Expected one Soulbound Elytra ritual");
        check(RainbowFamily.values().length == 24, "Expected all twenty-four rainbow families");
        var machine = new AncientAltarSupport(items, logger);
        Block altar = world.getBlockAt(52, world.getMinHeight()+67, 57);
        var pedestals = new ArrayList<Block>();
        Inventory storage = Bukkit.createInventory(null,36);
        PlayerInventory player = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class}, (self, method, args) -> switch(method.getName()) {
                    case "getHeldItemSlot" -> 4;
                    case "getMaxStackSize" -> storage.getMaxStackSize();
                    case "getStorageContents" -> storage.getContents();
                    case "setStorageContents" -> { storage.setContents((ItemStack[]) args[0]); yield null; }
                    default -> throw new AssertionError("Unexpected player inventory call: " + method.getName());
                });
        var blocks = new ArrayList<RainbowBlock>();
        var queue = new RainbowAnimation(addon,2,20,24,true);
        var disabled = new RainbowAnimation(addon,2,20,6,false);
        var capped = new RainbowAnimation(addon,2,20,2,true);
        try {
            altar.setType(Material.ENCHANTING_TABLE,false);
            check(machine.markPlacedBlock(altar,items.ancientAltar()),"Mark altar");
            for (int[] offset : RING) {
                Block pedestal = altar.getRelative(offset[0],0,offset[1]);
                pedestal.setType(Material.DISPENSER,false);
                check(machine.markPlacedBlock(pedestal,items.ancientPedestal()),"Mark pedestal");
                pedestals.add(pedestal);
            }
            int i=0;
            for (RainbowFamily family : RainbowFamily.values()) {
                var schema = RebarRegistry.ITEMS.get(family.key());
                check(schema != null && family.key().equals(schema.getRebarBlockKey()),
                        "Rainbow Rebar item-to-block registration missing: " + family.key());
                var ritual = catalog.stream().filter(r -> r.id().equals("ritual_"+family.key().getKey())).findFirst().orElseThrow();
                ItemStack[] exact=new ItemStack[9];
                String id = family.key().getKey();
                boolean christmas = id.endsWith("_xmas"), valentine = id.endsWith("_valentine"),
                        halloween = id.endsWith("_halloween");
                boolean seasonal = christmas || valentine || halloween;
                String basePrefix = valentine ? "PINK_" : halloween ? "ORANGE_" : "WHITE_";
                check(family.base().name().startsWith(basePrefix), "Wrong mapped base: " + family);
                String suffix = family.base().name().substring(basePrefix.length());
                Material white = Material.valueOf("WHITE_" + suffix);
                check(family.whiteBase() == white && family.christmas() == christmas,
                        "Wrong white recipe base or Christmas classification");
                Arrays.fill(exact,ItemStack.of(white));
                exact[4]=items.rainbowRune();
                if (seasonal) {
                    exact[0]=exact[8]=ItemStack.of(halloween ? Material.ORANGE_DYE : Material.RED_DYE);
                    exact[2]=exact[6]=ItemStack.of(christmas ? Material.GREEN_DYE :
                            valentine ? Material.PINK_DYE : Material.BLACK_DYE);
                    exact[1]=exact[7]=christmas ? items.christmasCookie() :
                            ItemStack.of(valentine ? Material.POPPY : Material.PUMPKIN);
                }
                ItemStack expected=items.rainbowBlock(family);expected.setAmount(seasonal?2:8);
                check(Arrays.equals(ritual.grid(),exact) && ritual.result().equals(expected),"Wrong rainbow ritual");
                check(net.kyori.adventure.key.Key.key(family.key().toString()).equals(
                        expected.getData(io.papermc.paper.datacomponent.DataComponentTypes.ITEM_MODEL)), "Wrong mapped item model");
                int[] cells={0,1,2,3,5,6,7,8};
                for(int j=0;j<cells.length;j++)
                    ((Dispenser)pedestals.get(j).getState()).getInventory().setItem(0,exact[cells[j]].clone());
                storage.clear();storage.setItem(4,ItemStack.of(Material.FIREWORK_STAR));
                check(machine.ritual(altar,player,storage.getItem(4))==AncientAltarSupport.Status.INPUT_MISSING,"Fake rune accepted");
                storage.setItem(4,items.rainbowRune());
                if (seasonal) {
                    Inventory north=((Dispenser)pedestals.get(1).getState()).getInventory();
                    ItemStack wrong = ItemStack.of(christmas ? Material.COOKIE :
                            valentine ? Material.PUMPKIN : Material.POPPY);
                    north.setItem(0,wrong);
                    check(machine.ritual(altar,player,items.rainbowRune())==AncientAltarSupport.Status.INPUT_MISSING
                            && north.getItem(0).equals(wrong)
                            && storage.getItem(4).equals(items.rainbowRune()), "Wrong seasonal ingredient accepted or consumed");
                    north.setItem(0,exact[1].clone());
                }
                check(machine.ritual(altar,player,items.rainbowRune())==AncientAltarSupport.Status.CRAFTED &&
                        expected.equals(storage.getItem(0)) && storage.getItem(4)==null,"Rainbow ritual failed");
                for(Block pedestal:pedestals)check(((Dispenser)pedestal.getState()).getInventory().isEmpty(),"Ingredient retained");
                check(RebarItem.isRebarItem(expected,family.key()),"Native item identity missing");
                // Four rows of six stay in the already loaded test chunk.
                Block physical=world.getBlockAt(50+(i%6)*2,world.getMinHeight()+65,50+(i/6)*2);
                i++;
                var placed=BlockStorage.placeBlock(physical,family.key());
                check(placed instanceof RainbowBlock,"Native block placement failed");
                var block=(RainbowBlock)placed;blocks.add(block);queue.track(block);disabled.track(block);
                check(block.getDisableBlockTextureEntity(),"Unexpected display entity");
                var seen=EnumSet.noneOf(Material.class);
                for(int phase=0;phase<family.colorCount();phase++){
                    check(block.updateColor(phase)&&physical.getType()==family.color(phase),"Wrong color");
                    seen.add(physical.getType());
                    check(items.rainbowBlock(family).equals(block.getDropItem(new BlockBreakContext.PluginBreak(physical))),"Native drop lost");
                }
                check(seen.size()==(christmas?3:seasonal?2:16),"Wrong palette size");
                if (seasonal) {
                    var expectedColors = christmas
                            ? EnumSet.of(white, Material.valueOf("RED_"+suffix), Material.valueOf("GREEN_"+suffix))
                            : valentine
                                ? EnumSet.of(Material.valueOf("PINK_"+suffix), Material.valueOf("MAGENTA_"+suffix))
                                : EnumSet.of(Material.valueOf("ORANGE_"+suffix), Material.valueOf("BLACK_"+suffix));
                    check(seen.equals(expectedColors) && !family.owns(Material.valueOf("BLUE_"+suffix)),
                            "Seasonal palette escaped: " + family);
                    check(block.updateColor(-1) && physical.getType() == family.color(family.colorCount()-1),
                            "Negative phase did not wrap");
                }
                if(suffix.equals("STAINED_GLASS_PANE")){
                    var data=physical.getBlockData();((MultipleFacing)data).setFace(BlockFace.NORTH,true);
                    ((Waterlogged)data).setWaterlogged(true);physical.setBlockData(data,false);
                    check(block.updateColor(1)&&((MultipleFacing)physical.getBlockData()).hasFace(BlockFace.NORTH)&&
                            ((Waterlogged)physical.getBlockData()).isWaterlogged(),"Pane state lost");
                }
                if(suffix.equals("GLAZED_TERRACOTTA")){
                    var data=(Directional)physical.getBlockData();data.setFacing(BlockFace.WEST);physical.setBlockData(data,false);
                    check(block.updateColor(1)&&((Directional)physical.getBlockData()).getFacing()==BlockFace.WEST,"Facing lost");
                }
            }
            check(queue.running()&&queue.trackedCount()==24&&!disabled.running(),"Task lifecycle");
            for(var block:blocks)block.updateColor(0);
            for(int batch=1;batch<=12;batch++)
                check(queue.step(1)==2&&blocks.stream().filter(b->b.getBlock().getType()==b.family().color(1)).count()==batch*2L,"Budget/fairness");
            for(var block:blocks)queue.untrack(block);
            check(!queue.running()&&queue.trackedCount()==0,"Idle task retained");
            // Overflow has no retained backlog. Repeated admission of the same position
            // must not consume another slot, and rejected blocks retain native drop identity.
            for (var block : blocks) { block.updateColor(0); capped.track(block); }
            capped.track(blocks.getFirst());
            check(capped.running() && capped.trackedCount()==2,"Animation capacity exceeded");
            check(capped.step(2)==2,"Capped batch size");
            for (int index=0;index<blocks.size();index++) {
                var block=blocks.get(index);
                check(block.getBlock().getType()==block.family().color(index<2?2:0),"Overflow animated unexpectedly");
                check(items.rainbowBlock(block.family()).equals(block.getDropItem(new BlockBreakContext.PluginBreak(block.getBlock()))),"Overflow lost native drop");
            }
            capped.untrack(blocks.get(2)); // A rejected block must not evict another entry.
            capped.untrack(blocks.getFirst());
            check(capped.trackedCount()==1 && capped.step(3)==1,"Overflow was secretly queued");
            capped.track(blocks.get(2)); // Simulate later load with newly available capacity.
            check(capped.trackedCount()==2 && capped.step(4)==2 &&
                    blocks.get(2).getBlock().getType()==blocks.get(2).family().color(4),"Readmission failed");
            capped.close();
            capped.track(blocks.getFirst());
            check(!capped.running() && capped.trackedCount()==0,"Closed queue rearmed");
            Block ordinary=world.getBlockAt(62,world.getMinHeight()+65,57);ordinary.setType(Material.WHITE_WOOL,false);
            check(BlockStorage.get(ordinary)==null,"Ordinary block registered");ordinary.setType(Material.AIR,false);
            var first=blocks.getFirst();first.getBlock().setType(Material.STONE,false);
            check(!first.updateColor(2)&&first.getBlock().getType()==Material.STONE&&
                    first.getDropItem(new BlockBreakContext.PluginBreak(first.getBlock()))==null,"Foreign block overwritten");
        } finally {
            queue.close();disabled.close();capped.close();storage.clear();
            for(var block:blocks)BlockStorage.breakBlock(block.getBlock(),new BlockBreakContext.PluginBreak(block.getBlock(),false,true));
            for(var pedestal:pedestals){((Dispenser)pedestal.getState()).getInventory().clear();pedestal.setType(Material.AIR,false);}
            altar.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_PASS (twenty-four rituals, four palettes, bounded queue)");
    }
    // Separate remote chunk: leave native blocks in the world for the second boot.
    private static final int SAVED_X = 384, SAVED_Z = 384;

    private static Block savedBlock(World world, RainbowFamily family) {
        return world.getBlockAt(SAVED_X + 2 + (family.ordinal() % 6) * 2,
                world.getMinHeight() + 69, SAVED_Z + 4 + (family.ordinal() / 6) * 2);
    }

    static void stageRestart(World world, SlimeworksItems items, Logger logger) {
        world.getChunkAt(SAVED_X >> 4, SAVED_Z >> 4);
        for (RainbowFamily family : RainbowFamily.values()) {
            Block physical = savedBlock(world, family);
            var placed = BlockStorage.placeBlock(physical, family.key());
            check(placed instanceof RainbowBlock, "Cannot stage native rainbow: " + family);
            var rainbow = (RainbowBlock) placed;
            check(rainbow.updateColor(1) && physical.getType() == family.color(1),
                    "Cannot stage non-base rainbow color: " + family);
            check(items.rainbowBlock(family).equals(rainbow.getDropItem(
                    new BlockBreakContext.PluginBreak(physical))), "Staged rainbow drop changed");
            if (family.whiteBase() == Material.WHITE_GLAZED_TERRACOTTA) {
                var data = (Directional) physical.getBlockData();
                data.setFacing(BlockFace.WEST);
                physical.setBlockData(data, false);
            }
        }
        // Same physical material without Rebar identity must remain ordinary.
        world.getBlockAt(SAVED_X + 2, world.getMinHeight() + 69, SAVED_Z + 14)
                .setType(RainbowFamily.WOOL.color(9), false);
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_STAGED (twenty-four colored native blocks)");
    }

    static void verifyRestart(World world, SlimeworksItems items, Logger logger) {
        world.getChunkAt(SAVED_X >> 4, SAVED_Z >> 4);
        Block ordinary = world.getBlockAt(SAVED_X + 2, world.getMinHeight() + 69, SAVED_Z + 14);
        try {
            for (RainbowFamily family : RainbowFamily.values()) {
                Block physical = savedBlock(world, family);
                var restored = BlockStorage.get(physical);
                check(restored instanceof RainbowBlock, "Native rainbow lost on restart: " + family);
                var rainbow = (RainbowBlock) restored;
                check(rainbow.family() == family && family.key().equals(rainbow.getKey()),
                        "Wrong restored native rainbow identity: " + family);
                // The shared animation may advance between the two boots.
                check(family.owns(physical.getType()) && rainbow.getDisableBlockTextureEntity(),
                        "Restored native block left palette or gained a display: " + family);
                check(items.rainbowBlock(family).equals(rainbow.getDropItem(
                        new BlockBreakContext.PluginBreak(physical))), "Restored native drop changed: " + family);
                if (family.whiteBase() == Material.WHITE_GLAZED_TERRACOTTA)
                    check(((Directional) physical.getBlockData()).getFacing() == BlockFace.WEST,
                            "Glazed orientation lost across restart");
                check(rainbow.updateColor(5) && physical.getType() == family.color(5),
                        "Restored rainbow cannot animate: " + family);
                if (family.whiteBase() == Material.WHITE_GLAZED_TERRACOTTA)
                    check(((Directional) physical.getBlockData()).getFacing() == BlockFace.WEST,
                            "Restored glazed orientation lost on animation");
            }
            check(BlockStorage.get(ordinary) == null && ordinary.getType() == RainbowFamily.WOOL.color(9),
                    "Ordinary colored block acquired native identity or animated");
        } finally {
            for (RainbowFamily family : RainbowFamily.values()) {
                Block physical = savedBlock(world, family);
                if (BlockStorage.get(physical) instanceof RainbowBlock)
                    BlockStorage.breakBlock(physical, new BlockBreakContext.PluginBreak(physical, false, true));
            }
            ordinary.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_RESTART_PASS (twenty-four saved native identities, palette, drops, orientation)");
    }

    private static void check(boolean valid,String reason){if(!valid)throw new AssertionError(reason);}
}
