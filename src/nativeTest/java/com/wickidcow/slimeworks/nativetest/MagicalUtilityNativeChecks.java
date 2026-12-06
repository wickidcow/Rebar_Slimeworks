package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnderBackpackListener;
import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.MagicWorkbenchRecipes;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.consumable.ConsumeEffect;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffectType;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

final class MagicalUtilityNativeChecks {
    private MagicalUtilityNativeChecks() {}

    static void run(World world, SlimeworksItems items, Logger logger) {
        var sugar = items.magicSugar();
        var backpack = items.enderBackpack();
        var cookie = items.christmasCookie();
        check(cookie.getType() == Material.COOKIE &&
                RebarItem.isRebarItem(cookie, new NamespacedKey("slimeworks", "christmas_cookie")) &&
                Key.key("slimeworks:christmas_cookie").equals(cookie.getData(DataComponentTypes.ITEM_MODEL)),
                "Christmas Cookie model or identity missing");
        var vanillaCookie = ItemStack.of(Material.COOKIE);
        check(cookie.getData(DataComponentTypes.FOOD) != null &&
                cookie.getData(DataComponentTypes.FOOD).equals(vanillaCookie.getData(DataComponentTypes.FOOD)) &&
                cookie.getData(DataComponentTypes.CONSUMABLE).equals(vanillaCookie.getData(DataComponentTypes.CONSUMABLE)),
                "Festive cookie must retain normal vanilla food behavior");
        check(RebarItem.isRebarItem(sugar, new NamespacedKey("slimeworks", "magic_sugar")) &&
                Key.key("slimeworks:magic_sugar").equals(sugar.getData(DataComponentTypes.ITEM_MODEL)),
                "Sugar model or identity missing");
        check(RebarItem.isRebarItem(backpack, new NamespacedKey("slimeworks", "ender_backpack")) &&
                Key.key("slimeworks:ender_backpack").equals(backpack.getData(DataComponentTypes.ITEM_MODEL)),
                "Backpack model or identity missing");
        var food = sugar.getData(DataComponentTypes.FOOD);
        var consume = sugar.getData(DataComponentTypes.CONSUMABLE);
        check(food != null && food.canAlwaysEat() && food.nutrition() == 0 && food.saturation() == 0,
                "Magic Sugar food component mismatch");
        check(consume != null && consume.consumeSeconds() == 1.6f && consume.consumeEffects().size() == 1,
                "Missing native consumable effect");
        check(consume.consumeEffects().getFirst() instanceof ConsumeEffect.ApplyStatusEffects effect &&
                effect.probability() == 1f && effect.effects().size() == 1 &&
                effect.effects().getFirst().getType().equals(PotionEffectType.SPEED) &&
                effect.effects().getFirst().getDuration() == 600 && effect.effects().getFirst().getAmplifier() == 4,
                "Magic Sugar must grant Speed V for 30 seconds");
        check(ItemStack.of(Material.SUGAR).getData(DataComponentTypes.CONSUMABLE) == null,
                "Ordinary sugar must not become food");

        var sugarRecipe = MagicWorkbenchRecipes.enhanced(items).stream()
                .filter(r -> r.id().equals("craft_magic_sugar")).findFirst().orElseThrow();
        var cookieRecipe = MagicWorkbenchRecipes.enhanced(items).stream()
                .filter(r -> r.id().equals("craft_christmas_cookie")).findFirst().orElseThrow();
        var sixteenCookies = cookie.clone();
        sixteenCookies.setAmount(16);
        check(Arrays.equals(cookieRecipe.inputs(), new ItemStack[]{
                ItemStack.of(Material.COOKIE), ItemStack.of(Material.SUGAR), ItemStack.of(Material.LIME_DYE),
                null,null,null,null,null,null}) && cookieRecipe.output().equals(sixteenCookies),
                "Christmas Cookie exact grid or yield");
        var backpackRecipe = MagicWorkbenchRecipes.catalog(items).stream()
                .filter(r -> r.id().equals("craft_ender_backpack")).findFirst().orElseThrow();
        ItemStack lump = items.lump(true, 2), leather = ItemStack.of(Material.LEATHER);
        check(Arrays.equals(sugarRecipe.inputs(), new ItemStack[]{
                ItemStack.of(Material.SUGAR), ItemStack.of(Material.REDSTONE), ItemStack.of(Material.GLOWSTONE_DUST),
                null,null,null,null,null,null}) && sugarRecipe.output().equals(sugar), "Magic Sugar exact grid");
        check(Arrays.equals(backpackRecipe.inputs(), new ItemStack[]{
                lump,leather,lump,leather,ItemStack.of(Material.CHEST),leather,lump,leather,lump}) &&
                backpackRecipe.output().equals(backpack), "Ender Backpack exact grid");

        Block table = world.getBlockAt(54, world.getMinHeight()+67,54);
        Block vertical = table.getRelative(BlockFace.DOWN), input = table.getRelative(BlockFace.EAST),
                shelf = table.getRelative(BlockFace.WEST);
        table.setType(Material.CRAFTING_TABLE,false);
        vertical.setType(Material.DISPENSER,false);
        Inventory inv = ((Dispenser) vertical.getState()).getInventory();
        var machine = new EnhancedCraftingListener(items,logger);
        try {
            inv.setContents(sugarRecipe.inputs());
            check(machine.craft(table) == EnhancedCraftingListener.Outcome.CRAFTED &&
                    inv.getItem(0).equals(sugar), "Magic Sugar crafting failed");
            inv.setContents(cookieRecipe.inputs());
            check(machine.craft(table) == EnhancedCraftingListener.Outcome.CRAFTED &&
                    inv.getItem(0).equals(sixteenCookies), "Christmas Cookie crafting failed");
            check(machine.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    inv.getItem(0).equals(sixteenCookies), "Christmas Cookie replay produced extra food");
            inv.setContents(cookieRecipe.inputs());
            var counterfeit = ItemStack.of(Material.COOKIE);
            counterfeit.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Custom cookie")));
            inv.setItem(0, counterfeit);
            var cookieBefore = inv.getContents();
            check(machine.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(cookieBefore, inv.getContents()), "Modified cookie was consumed");
            inv.setContents(cookieRecipe.inputs());
            inv.setItem(0, cookie);
            cookieBefore = inv.getContents();
            check(machine.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(cookieBefore, inv.getContents()), "Native cookie recycled as vanilla input");
            inv.setContents(backpackRecipe.inputs());
            check(machine.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH,
                    "Backpack crafted at wrong station");
            inv.clear();
            vertical.setType(Material.AIR,false);
            input.setType(Material.DISPENSER,false);
            shelf.setType(Material.BOOKSHELF,false);
            inv = ((Dispenser) input.getState()).getInventory();
            inv.setContents(backpackRecipe.inputs());
            check(machine.craftMagic(table) == EnhancedCraftingListener.Outcome.CRAFTED &&
                    inv.getItem(0).equals(backpack), "Ender Backpack crafting failed");
            check(machine.craftMagic(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH,
                    "Backpack replay produced extra item");
            inv.setContents(backpackRecipe.inputs());
            inv.setItem(0, ItemStack.of(Material.GOLD_NUGGET));
            var before = inv.getContents();
            check(machine.craftMagic(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH &&
                    Arrays.equals(before,inv.getContents()), "Counterfeit lump accepted");
        } finally {
            inv.clear();
            for(Block b:List.of(table,vertical,input,shelf)) b.setType(Material.AIR,false);
        }
        var use = new EnderBackpackListener(items);
        var fixture = new ChestAccess(backpack);
        var event = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        use.onInteract(event);
        check(event.isCancelled() && fixture.opens == 1 && fixture.lastOpened == fixture.ender &&
                fixture.hand.equals(backpack), "Backpack must open own inventory without writes");
        fixture.permission = false;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack));
        fixture.permission = true;
        fixture.mode = GameMode.SPECTATOR;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack));
        fixture.mode = GameMode.SURVIVAL;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.OFF_HAND,backpack));
        event = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        event.setUseItemInHand(Event.Result.DENY);
        use.onInteract(event);
        var fake = ItemStack.of(Material.PLAYER_HEAD);
        fake.setData(DataComponentTypes.ITEM_MODEL,Key.key("slimeworks:ender_backpack"));
        fixture.hand = fake;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,fake));
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack));
        check(fixture.opens == 1,"Denied, stale, counterfeit, spectator or offhand backpack opened");
        logger.info("SLIMEWORKS_NATIVE_MAGICAL_UTILITY_PASS (native consumable data, three recipes and Ender Chest access)");
    }

    private static final class ChestAccess {
        ItemStack hand;
        int opens;
        boolean permission = true;
        GameMode mode = GameMode.SURVIVAL;
        final Inventory ender = Bukkit.createInventory(null,27);
        Inventory lastOpened;
        final Player player;
        ChestAccess(ItemStack held) {
            hand = held.clone();
            var inventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class}, (self,method,args) -> switch(method.getName()){
                        case "getItemInMainHand" -> hand.clone();
                        default -> throw new AssertionError("Unexpected player inventory access: "+method.getName());
                    });
            player = (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()){
                        case "getInventory" -> inventory;
                        case "getGameMode" -> mode;
                        case "hasPermission" -> permission;
                        case "getEnderChest" -> ender;
                        case "openInventory" -> { opens++; lastOpened=(Inventory)args[0]; yield null; }
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
        }
        PlayerInteractEvent event(Action action, EquipmentSlot slot, ItemStack item){
            var event = new PlayerInteractEvent(player,action,item.clone(),null,BlockFace.UP,slot);
            event.setUseItemInHand(Event.Result.DEFAULT);
            return event;
        }
    }

    private static void check(boolean valid,String reason){if(!valid)throw new AssertionError(reason);}
}
