package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.RainbowShapeBlock;
import com.wickidcow.slimeworks.RainbowShapeFamily;
import com.wickidcow.slimeworks.RainbowShapeItem;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.block.BlockStorage;
import io.github.pylonmc.rebar.block.context.BlockBreakContext;
import io.github.pylonmc.rebar.block.context.BlockCreateContext;
import io.github.pylonmc.rebar.event.PreRebarBlockPlaceEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.logging.Logger;

/** Real native placement hooks with synthetic player events; no client simulation. */
final class RainbowShapePlacementNativeChecks {
    private RainbowShapePlacementNativeChecks() {}

    private static final class Protection implements Listener {
        boolean deny;
        @EventHandler public void onPrePlace(PreRebarBlockPlaceEvent event) {
            if (deny) event.setCancelled(true);
        }
    }

    static void run(World world, JavaPlugin addon, Logger logger) {
        var items = new SlimeworksItems(addon);
        var position = world.getBlockAt(41, world.getMinHeight()+91, 44);
        var against = position.getRelative(BlockFace.DOWN);
        var protection = new Protection();
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (proxy, method, args) -> switch(method.getName()) {
                    case "getYaw", "getPitch" -> 0f;
                    case "getName" -> "SlimeworksShapeCI";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError("Unexpected synthetic player call: " + method.getName());
                });
        Bukkit.getPluginManager().registerEvents(protection, addon);
        try {
            for (var family : RainbowShapeFamily.values()) {
                var template = items.rainbowShape(family);
                var item = new RainbowShapeItem(template);
                position.setType(Material.AIR, false);
                BlockState old = position.getState();
                var data = family.carrier().createBlockData();
                if (data instanceof Slab slab) {
                    slab.setType(Slab.Type.TOP);
                    slab.setWaterlogged(true);
                } else if (data instanceof Stairs stairs) {
                    stairs.setHalf(Bisected.Half.TOP);
                    stairs.setFacing(BlockFace.WEST);
                    stairs.setShape(Stairs.Shape.INNER_LEFT);
                    stairs.setWaterlogged(true);
                }
                position.setBlockData(data, false);
                var ctx = context(position, old, against, template, player, true);
                var expected = position.getBlockData().getAsString();
                protection.deny = true;
                check(!item.prePlace(ctx) && BlockStorage.get(position) == null,
                        "Rebar protection denial ignored");
                protection.deny = false;
                check(!item.prePlace(context(position, old, against, template, player, false)),
                        "canBuild false admitted");
                ctx.getEvent().setCancelled(true);
                check(!item.prePlace(ctx) && item.place(ctx) == null,
                        "Cancelled placement admitted");
                ctx.getEvent().setCancelled(false);
                var spoof = template.clone();
                spoof.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Counterfeit")));
                check(!new RainbowShapeItem(spoof).prePlace(context(position, old, against, spoof, player, true)),
                        "Modified native template admitted");
                check(!item.prePlace(new BlockCreateContext.Default(null, position)),
                        "Unsupported non-player item placement admitted");
                check(item.prePlace(ctx) && BlockStorage.get(position) == null &&
                        expected.equals(position.getBlockData().getAsString()), "Pre-place mutated the world");
                // A late cancellation before MONITOR must not mark the block.
                ctx.getEvent().setCancelled(true);
                check(item.place(ctx) == null && BlockStorage.get(position) == null,
                        "Late cancellation registered a native block");
                ctx.getEvent().setCancelled(false);
                if (data instanceof Slab slab) {
                    var changed = (Slab) slab.clone();
                    changed.setWaterlogged(false);
                    changed.setType(Slab.Type.DOUBLE);
                    position.setBlockData(changed, false);
                    check(!item.prePlace(ctx) && item.place(ctx) == null &&
                            BlockStorage.get(position) == null, "Double carrier admitted after single snapshot");
                    position.setBlockData(data, false);
                }
                var placed = item.place(ctx);
                check(placed instanceof RainbowShapeBlock shape && shape.family()==family &&
                        BlockStorage.get(position)==shape &&
                        expected.equals(position.getBlockData().getAsString()),
                        "Single native placement lost geometry or identity");
                check(!item.prePlace(ctx) && item.place(ctx)==null,
                        "Duplicate placement replaced existing native identity");
                var drops = BlockStorage.breakBlock(position, new BlockBreakContext.PluginBreak(position, true, true));
                check(drops != null && drops.size()==1 && drops.getFirst().getItemStack().equals(template) &&
                        BlockStorage.get(position)==null, "Single placement did not return exactly one native item");
                for (var drop : drops) drop.remove();

                if (family.carrier() == Material.STONE_SLAB) {
                    // A single vanilla slab plus one native item would normally
                    // produce a double. A synthetic snapshot also exercises a
                    // late state rewrite back to a single: both must fail.
                    var vanilla = (Slab) Material.STONE_SLAB.createBlockData();
                    for (var type : new Slab.Type[]{Slab.Type.BOTTOM, Slab.Type.TOP}) {
                        vanilla.setType(type);
                        position.setBlockData(vanilla, false);
                        BlockState priorSlab = position.getState();
                        var doubled = (Slab) vanilla.clone();
                        doubled.setType(Slab.Type.DOUBLE);
                        position.setBlockData(doubled, false);
                        var merge = context(position, priorSlab, against, template, player, true);
                        check(!item.prePlace(merge) && item.place(merge)==null &&
                                BlockStorage.get(position)==null, "Vanilla-to-native double merge admitted");
                        position.setBlockData(vanilla, false);
                        check(!item.prePlace(merge) && item.place(merge)==null &&
                                BlockStorage.get(position)==null, "Replaced vanilla slab snapshot was ignored");
                    }
                }
            }
        } finally {
            HandlerList.unregisterAll(protection);
            if (BlockStorage.get(position)!=null)
                BlockStorage.breakBlock(position,new BlockBreakContext.PluginBreak(position,false,true));
            position.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_RAINBOW_SHAPE_PLACE_PASS (single native placement, late cancellation, vanilla slab merge rejection, actual break drops)");
    }

    private static BlockCreateContext.PlayerPlace context(Block position, BlockState prior, Block against,
                                                          ItemStack stack, Player player, boolean canBuild) {
        return new BlockCreateContext.PlayerPlace(stack,
                new BlockPlaceEvent(position, prior, against, stack, player, canBuild, EquipmentSlot.HAND));
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }
}
