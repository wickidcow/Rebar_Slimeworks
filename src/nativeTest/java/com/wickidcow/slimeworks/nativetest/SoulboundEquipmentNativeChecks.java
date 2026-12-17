package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.*;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.logging.Logger;

/**
 * Disposable native Paper/Rebar transaction fixture, not in the installable
 * jar. No fake player is used to invent a real death/respawn observation.
 */
final class SoulboundEquipmentNativeChecks {
    private SoulboundEquipmentNativeChecks() {}

    static void run(World world, SlimeworksItems items, JavaPlugin addon, Logger logger) {
        var family = SoulboundEquipmentRecipes.catalog(items);
        var kinds = SoulboundEquipmentRecipes.Kind.values();
        require(family.size() == kinds.length && family.size() == 11,
                "Missing Soulbound Core weapon/tool/armor recipe");
        var seen = new HashSet<String>();
        var essence = items.essenceOfAfterlife();
        var soulbound = new AdvancedRuneListener(items, maximum -> 0);
        var marker = new NamespacedKey("slimeworks", "soulbound_schema");
        var version = new NamespacedKey("slimeworks", "item_schema_version");

        for (int i=0;i<kinds.length;i++) {
            var kind = kinds[i];
            var crafted = items.soulbound(kind);
            var id = new NamespacedKey("slimeworks", kind.id());
            require(seen.add(kind.id()) && crafted.getType() == kind.carrier() &&
                    crafted.getAmount() == 1 && crafted.getMaxStackSize() == 1 &&
                    RebarItem.isRebarItem(crafted,id) &&
                    Key.key(id.toString()).equals(crafted.getData(DataComponentTypes.ITEM_MODEL)) &&
                    crafted.getEnchantments().isEmpty() &&
                    Integer.valueOf(1).equals(crafted.getPersistentDataContainer().get(
                            version,PersistentDataType.INTEGER)) &&
                    Integer.valueOf(1).equals(crafted.getPersistentDataContainer().get(
                            marker,PersistentDataType.INTEGER)) &&
                    AdvancedRuneListener.isBound(crafted) &&
                    soulbound.apply(crafted,items.soulboundRune()).status()
                            == AdvancedRuneListener.Status.ALREADY_BOUND,
                    "Missing genuine Soulbound marker/model or accepted repeated Rune: "+kind.id());
            if(kind.group() == SoulboundEquipmentRecipes.Group.ARMOR)
                require(crafted.getData(DataComponentTypes.EQUIPPABLE) != null,
                        "Soulbound diamond armor lost its wearable component");
            var recipe = family.get(i);
            var plain = ItemStack.of(kind.carrier());
            require(recipe.id().equals("craft_" + kind.id()) &&
                    recipe.output().equals(crafted) &&
                    Arrays.equals(recipe.inputs(),new ItemStack[]{
                            null, essence, null,
                            null, plain, null,
                            null, essence, null
                    }),"Exact Magic Workbench recipe changed: "+kind.id());

            // Distinct equal items must remain distinct, but repeated *same
            // object references* in the native death-drop list are retained
            // once. An unbound ordinary item must continue to drop.
            var drops = new ArrayList<>(List.of(crafted,crafted,crafted.clone(),plain));
            var keep = new ArrayList<ItemStack>();
            AdvancedRuneListener.retainBoundDrops(drops,keep);
            AdvancedRuneListener.retainBoundDrops(drops,keep);
            require(keep.size()==2 && drops.size()==1 && drops.getFirst()==plain &&
                    keep.getFirst()==crafted && keep.stream().allMatch(AdvancedRuneListener::isBound),
                    "Soulbound Core death-drop replay lost/duplicated gear: "+kind.id());
        }

        Block table = world.getBlockAt(83,world.getMinHeight()+99,105);
        Block source = table.getRelative(BlockFace.EAST);
        Block shelf = table.getRelative(BlockFace.WEST);
        Block outputBlock = source.getRelative(BlockFace.NORTH);
        Block below = table.getRelative(BlockFace.DOWN);
        require(table.getType().isAir() && source.getType().isAir() &&
                shelf.getType().isAir() && outputBlock.getType().isAir() &&
                below.getType().isAir(), "Soulbound native fixture would overwrite a block");
        table.setType(Material.CRAFTING_TABLE,false);
        source.setType(Material.DISPENSER,false);
        shelf.setType(Material.BOOKSHELF,false);
        Inventory input = ((Dispenser) source.getState()).getInventory();
        var local = new EnhancedCraftingListener(items,logger);
        try {
            for (int i=0;i<kinds.length;i++) {
                var kind=kinds[i];
                var recipe=family.get(i);
                input.setContents(recipe.inputs());
                require(local.craftMagic(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                        count(input,recipe.output())==1 && used(input)==1,
                        "Magic Workbench failed to consume and create one Soulbound item: "+kind.id());
                var after=snapshot(input);
                require(local.craftMagic(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                        Arrays.equals(after,snapshot(input)),
                        "Soulbound exhausted recipe replay created another output: "+kind.id());

                var worn=ItemStack.of(kind.carrier());
                worn.editMeta(meta->((Damageable)meta).setDamage(1));
                input.setContents(recipe.inputs());
                input.setItem(4,worn);
                reject(local,table,input,"Worn center "+kind.id());
                var renamed=ItemStack.of(kind.carrier());
                renamed.editMeta(meta->meta.displayName(Component.text("Customized vanilla base")));
                input.setContents(recipe.inputs());
                input.setItem(4,renamed);
                reject(local,table,input,"Renamed vanilla center "+kind.id());

                input.setContents(recipe.inputs());
                input.setItem(1,ItemStack.of(Material.GUNPOWDER));
                reject(local,table,input,"Vanilla gunpowder instead of Essence "+kind.id());
                var cosmetic=ItemStack.of(essence.getType());
                cosmetic.setData(DataComponentTypes.ITEM_MODEL,
                        Key.key("slimeworks:essence_of_afterlife"));
                input.setContents(recipe.inputs());
                input.setItem(7,cosmetic);
                reject(local,table,input,"Model-only Essence "+kind.id());
                var unsupported=essence.clone();
                unsupported.editMeta(meta->meta.getPersistentDataContainer().set(
                        version,PersistentDataType.INTEGER,2));
                input.setContents(recipe.inputs());
                input.setItem(1,unsupported);
                reject(local,table,input,"Future-schema Essence "+kind.id());
                input.setContents(recipe.inputs());
                input.setItem(0,ItemStack.of(Material.DIRT));
                reject(local,table,input,"Nonempty unused slot "+kind.id());
            }

            outputBlock.setType(Material.CHEST,false);
            Inventory output=((Chest)outputBlock.getState()).getInventory();
            try {
                var support=new OutputChestSupport(addon,items);
                require(support.markPlacedBlock(outputBlock,items.outputChest()),
                        "Soulbound fixture failed native Output Chest marking");
                var routed=new EnhancedCraftingListener(items,logger,support);
                for (var recipe:family) {
                    input.setContents(recipe.inputs());
                    for(int i=0;i<output.getSize();i++)
                        output.setItem(i,ItemStack.of(Material.DIRT,64));
                    var before=snapshot(input);
                    var destination=snapshot(output);
                    require(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.OUTPUT_BLOCKED &&
                            Arrays.equals(before,snapshot(input)) &&
                            Arrays.equals(destination,snapshot(output)),
                            "Full Output Chest debited or delivered a Soulbound item: "+recipe.id());
                    output.clear();
                    require(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                            input.isEmpty() && count(output,recipe.output())==1,
                            "Routed Soulbound item failed exact single output: "+recipe.id());
                    input.setContents(recipe.inputs());
                    require(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.CRAFTED &&
                            input.isEmpty() && count(output,recipe.output())==2 &&
                            used(output)==2,
                            "Two separately supplied unstackable Soulbound crafts failed: "+recipe.id());
                    require(routed.craftMagic(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                            count(output,recipe.output())==2,
                            "Routed Soulbound replay without base item: "+recipe.id());
                    output.clear();
                }
            } finally {output.clear();outputBlock.setType(Material.AIR,false);}
        } finally {
            input.clear();source.setType(Material.AIR,false);
            shelf.setType(Material.AIR,false);table.setType(Material.AIR,false);
        }
        logger.info("SLIMEWORKS_NATIVE_SOULBOUND_EQUIPMENT_PASS (11 registered models, exact Magic Workbench recipes, Soulbound death replay, spoof refusal, blocked routing and two separate unstackable crafts)");
    }

    private static void reject(EnhancedCraftingListener station,Block table,
                               Inventory inv,String reason) {
        var before=snapshot(inv);
        require(station.craftMagic(table)==EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                Arrays.equals(before,snapshot(inv)),reason+" bypassed exact recipe admission");
    }
    private static int count(Inventory inv,ItemStack desired) {
        return Arrays.stream(inv.getContents())
                .filter(item->item!=null&&item.isSimilar(desired))
                .mapToInt(ItemStack::getAmount).sum();
    }
    private static long used(Inventory inv) {
        return Arrays.stream(inv.getContents()).filter(s->s!=null&&!s.getType().isAir()).count();
    }
    private static ItemStack[] snapshot(Inventory inv) {
        return Arrays.stream(inv.getContents()).map(s->s==null?null:s.clone())
                .toArray(ItemStack[]::new);
    }
    private static void require(boolean ok,String why) {
        if(!ok) throw new AssertionError(why);
    }
}
