package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Native ore-drop proposal. No additional spawn, loot calculation, block or XP write. */
public final class MinerTalismanDrops {
    public static final int CHANCE=20;
    private static final Set<Material> PICKAXES=Set.of(Material.WOODEN_PICKAXE,Material.STONE_PICKAXE,
            Material.COPPER_PICKAXE,Material.IRON_PICKAXE,Material.GOLDEN_PICKAXE,
            Material.DIAMOND_PICKAXE,Material.NETHERITE_PICKAXE);
    private static final Map<Material,Material> ORES=Map.ofEntries(
            Map.entry(Material.COAL_ORE,Material.COAL),Map.entry(Material.DEEPSLATE_COAL_ORE,Material.COAL),
            Map.entry(Material.COPPER_ORE,Material.RAW_COPPER),Map.entry(Material.DEEPSLATE_COPPER_ORE,Material.RAW_COPPER),
            Map.entry(Material.IRON_ORE,Material.RAW_IRON),Map.entry(Material.DEEPSLATE_IRON_ORE,Material.RAW_IRON),
            Map.entry(Material.GOLD_ORE,Material.RAW_GOLD),Map.entry(Material.DEEPSLATE_GOLD_ORE,Material.RAW_GOLD),
            Map.entry(Material.REDSTONE_ORE,Material.REDSTONE),Map.entry(Material.DEEPSLATE_REDSTONE_ORE,Material.REDSTONE),
            Map.entry(Material.LAPIS_ORE,Material.LAPIS_LAZULI),Map.entry(Material.DEEPSLATE_LAPIS_ORE,Material.LAPIS_LAZULI),
            Map.entry(Material.DIAMOND_ORE,Material.DIAMOND),Map.entry(Material.DEEPSLATE_DIAMOND_ORE,Material.DIAMOND),
            Map.entry(Material.EMERALD_ORE,Material.EMERALD),Map.entry(Material.DEEPSLATE_EMERALD_ORE,Material.EMERALD),
            Map.entry(Material.NETHER_GOLD_ORE,Material.GOLD_NUGGET),Map.entry(Material.NETHER_QUARTZ_ORE,Material.QUARTZ));
    private MinerTalismanDrops() {}
    static boolean isOre(Material material) {return ORES.containsKey(material);}

    private record Snapshot(Player player,World world,Block block,BlockState state,String blockData,
                            PlayerInventory inventory,int selected,ItemStack tool,Item drop,
                            Location location,ItemStack before) {}
    public static final class Plan {
        private final BlockDropItemEvent event;
        private final Snapshot before;
        private boolean attempted;
        private Plan(BlockDropItemEvent event,Snapshot before) {this.event=event;this.before=before;}
    }

    public static Plan plan(BlockDropItemEvent event) {
        if(!Bukkit.isPrimaryThread() || event==null) return null;
        var before=snapshot(event);
        return before==null?null:new Plan(event,before);
    }
    public static boolean isCurrent(Plan plan) {
        return Bukkit.isPrimaryThread() && plan!=null && !plan.attempted && current(plan);
    }
    public static boolean apply(Plan plan,int roll) {
        if(!Bukkit.isPrimaryThread() || plan==null || plan.attempted) return false;
        plan.attempted=true;
        if(roll<0 || roll>=CHANCE || !current(plan)) return false;
        var before=plan.before;
        var doubled=before.before().asQuantity(before.before().getAmount()*2);
        // Native event owns final delivery/cancellation. Never retry an
        // uncertain write or compensate with a new drop.
        before.drop().setItemStack(doubled);
        return doubled.equals(before.drop().getItemStack());
    }
    private static boolean current(Plan plan) {
        var before=plan.before;var now=snapshot(plan.event);
        return now!=null && before.player()==now.player() && before.world()==now.world() &&
                before.block().equals(now.block()) && before.state()==now.state() &&
                before.blockData().equals(now.blockData()) && before.inventory()==now.inventory() &&
                before.selected()==now.selected() && before.tool().equals(now.tool()) &&
                before.drop()==now.drop() && before.location().equals(now.location()) &&
                before.before().equals(now.before());
    }
    private static Snapshot snapshot(BlockDropItemEvent event) {
        if(event.isCancelled() || event.getItems().size()!=1) return null;
        var player=event.getPlayer();
        if(!player.isOnline() || player.isDead() ||
                (player.getGameMode()!=GameMode.SURVIVAL && player.getGameMode()!=GameMode.ADVENTURE)) return null;
        var world=player.getWorld();
        var block=event.getBlock();var state=event.getBlockState();
        if(block==null || state==null || block.getWorld()!=world || state.getWorld()!=world ||
                !world.isChunkLoaded(block.getX()>>4,block.getZ()>>4) ||
                !state.getBlock().equals(block) || !block.getType().isAir()) return null;
        Material resource=ORES.get(state.getType());
        if(resource==null) return null;
        var inv=player.getInventory();int selected=inv.getHeldItemSlot();
        if(selected<0 || selected>8) return null;
        var tool=inv.getItem(selected);
        if(!plainPickaxe(tool)) return null;
        var drop=event.getItems().getFirst();
        // Captured native drops may not yet be spawned. Require not dead,
        // rather than isValid(), which would reject pre-spawn entities.
        if(drop==null || drop.isDead() || drop.getWorld()!=world) return null;
        var location=drop.getLocation();
        if(location==null || location.getWorld()!=world ||
                !Double.isFinite(location.getX()) || !Double.isFinite(location.getY()) ||
                !Double.isFinite(location.getZ()) ||
                Math.abs(location.getX()-(block.getX()+0.5))>1.5 ||
                Math.abs(location.getY()-(block.getY()+0.5))>1.5 ||
                Math.abs(location.getZ()-(block.getZ()+0.5))>1.5) return null;
        var item=drop.getItemStack();
        // Never multiply the actual ore block, including Ancient Debris.
        // Decline mixed or large native outputs instead of adding entities.
        if(item==null || item.getAmount()<1 || !ItemStack.of(resource).isSimilar(item) ||
                2L*item.getAmount()>item.getMaxStackSize()) return null;
        return new Snapshot(player,world,block,state,state.getBlockData().getAsString(),
                inv,selected,tool.clone(),drop,location.clone(),item.clone());
    }
    private static boolean plainPickaxe(ItemStack tool) {
        if(tool==null || tool.getAmount()!=1 || tool.getMaxStackSize()!=1 ||
                !PICKAXES.contains(tool.getType()) || RebarItem.isRebarItem(tool) ||
                StormStaffCharge.reserved(tool) || tool.hasData(DataComponentTypes.UNBREAKABLE) ||
                !tool.getPersistentDataContainer().getKeys().isEmpty() ||
                tool.getEnchantmentLevel(Enchantment.SILK_TOUCH)>0 ||
                tool.getEnchantmentLevel(Enchantment.FORTUNE)>Enchantment.FORTUNE.getMaxLevel()) return false;
        var plain=ItemStack.of(tool.getType());
        return Objects.equals(tool.getData(DataComponentTypes.MAX_DAMAGE),plain.getData(DataComponentTypes.MAX_DAMAGE)) &&
                Objects.equals(tool.getData(DataComponentTypes.ITEM_MODEL),plain.getData(DataComponentTypes.ITEM_MODEL)) &&
                Objects.equals(tool.getData(DataComponentTypes.CUSTOM_MODEL_DATA),plain.getData(DataComponentTypes.CUSTOM_MODEL_DATA));
    }
}
