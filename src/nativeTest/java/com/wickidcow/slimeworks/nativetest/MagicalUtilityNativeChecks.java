package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnderBackpackListener;
import com.wickidcow.slimeworks.PortableCrafterListener;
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
        fixture.hand = backpack.clone();
        fixture.ender.setItem(0, ItemStack.of(Material.DIAMOND, 7));
        var storageBefore = fixture.ender.getContents();
        fixture.online = false;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack));
        fixture.online = true;
        var stale = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        fixture.onPermission = () -> {
            fixture.hand = fake;
            stale.setCancelled(false);
        };
        use.onInteract(stale);
        fixture.onPermission = () -> {};
        check(fixture.opens == 1 && stale.useItemInHand() == Event.Result.DENY,
                "Offline or stale post-authorization backpack opened");
        fixture.hand = backpack.clone();

        var nested = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        var cross = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,items.portableCrafter());
        var outer = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        var nestedListener = new EnderBackpackListener(items);
        var portable = PortableCrafterListener.forValidation(items,p -> {
            throw new AssertionError("Cross-menu recursive open was not refused");
        });
        fixture.onOpen = () -> {
            nestedListener.onInteract(nested);
            fixture.hand = items.portableCrafter();
            try { portable.onInteract(cross); }
            finally { fixture.hand = backpack.clone(); }
            outer.setCancelled(false);
        };
        use.onInteract(outer);
        check(fixture.opens == 2 && nested.useItemInHand() == Event.Result.DENY &&
                cross.useItemInHand() == Event.Result.DENY && outer.useItemInHand() == Event.Result.DENY,
                "Recursive native menu dispatch or cancellation lost");

        var reverse = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        var portableOuter = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,items.portableCrafter());
        fixture.hand = items.portableCrafter();
        fixture.onOpen = () -> {};
        PortableCrafterListener.forValidation(items,p -> {
            fixture.hand = backpack.clone();
            use.onInteract(reverse);
        }).onInteract(portableOuter);
        check(fixture.opens == 2 && reverse.useItemInHand() == Event.Result.DENY &&
                portableOuter.useItemInHand() == Event.Result.DENY,
                "Portable Crafter permitted nested Ender Chest open");

        var fault = fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack);
        fixture.onOpen = () -> {
            fault.setCancelled(false);
            throw new IllegalStateException("Injected Ender Chest open failure");
        };
        boolean threw = false;
        try { use.onInteract(fault); }
        catch (IllegalStateException expected) { threw = true; }
        check(threw && fault.useItemInHand() == Event.Result.DENY,
                "Failed menu dispatch must preserve cancellation");
        fixture.onOpen = () -> {};
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR,EquipmentSlot.HAND,backpack));
        check(fixture.opens == 4 && fixture.hand.equals(backpack) &&
                Arrays.equals(storageBefore, fixture.ender.getContents()) &&
                fixture.lastOpened == fixture.ender,
                "Guard not released or native Ender Chest contents changed");
        checkWaterStaff(items);
        checkWaterBlockFallback(world, table, items);
        checkWindStaff(items);
        checkWindBlockFallback(world, table, items);
        logger.info("SLIMEWORKS_NATIVE_MAGICAL_UTILITY_PASS (native consumable data, three recipes, guarded Ender Chest, Water and Wind Staff use, real block fallback)");
    }

    private static void checkWaterStaff(SlimeworksItems items) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.staff.water.use");
        check(permission != null && permission.getDefault().getValue(false), "Water Staff permission missing");
        var use = new com.wickidcow.slimeworks.WaterStaffListener(items);
        var other = new com.wickidcow.slimeworks.WaterStaffListener(items);
        var staff = items.waterStaff();
        var fixture = new ChestAccess(staff);
        fixture.fireTicks = 80;
        var event = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        use.onInteract(event);
        check(event.useItemInHand() == Event.Result.DENY && fixture.fireTicks == 0 &&
                fixture.fireWrites == 1 && fixture.hand.equals(staff), "Water Staff changed wrong state");
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        check(fixture.fireWrites == 1, "Dry staff use mutated fire state");
        fixture.fireTicks = 60;
        fixture.permission = false;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        fixture.permission = true;
        fixture.online = false;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        fixture.online = true;
        fixture.dead = true;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        fixture.dead = false;
        fixture.mode = GameMode.SPECTATOR;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        fixture.mode = GameMode.SURVIVAL;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.OFF_HAND, staff));
        use.onInteract(fixture.event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND, staff));
        var denied = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        denied.setUseItemInHand(Event.Result.DENY);
        use.onInteract(denied);
        var fake = ItemStack.of(Material.STICK);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:staff_elemental_water"));
        fixture.hand = fake;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, fake));
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        fixture.hand = items.elementalStaff();
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, fixture.hand));
        check(fixture.fireTicks == 60 && fixture.fireWrites == 1, "Denied/stale/counterfeit staff extinguished");
        fixture.hand = staff.clone();
        var stale = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        fixture.onPermission = () -> {
            fixture.hand = fake;
            stale.setCancelled(false);
        };
        use.onInteract(stale);
        check(stale.useItemInHand() == Event.Result.DENY && fixture.fireTicks == 60,
                "Permission callback changed staff but fire cleared");
        fixture.hand = staff.clone();
        var outer = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        var nested = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        fixture.onPermission = () -> {
            other.onInteract(nested);
            outer.setCancelled(false);
        };
        use.onInteract(outer);
        fixture.onPermission = () -> {};
        check(outer.useItemInHand() == Event.Result.DENY && nested.useItemInHand() == Event.Result.DENY &&
                fixture.fireTicks == 0 && fixture.fireWrites == 2 && fixture.hand.equals(staff),
                "Reentrant staff use or cancellation failure");
        fixture.fireTicks = 90;
        fixture.mode = GameMode.ADVENTURE;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        check(fixture.fireTicks == 0 && fixture.fireWrites == 3, "Guard not released");
    }

    private static void checkWaterBlockFallback(World world, Block surface, SlimeworksItems items) {
        var staff = items.waterStaff();
        var fixture = new ChestAccess(staff);
        fixture.world = world;
        var use = new com.wickidcow.slimeworks.WaterStaffListener(items);
        var previous = surface.getState();
        try {
            for (Material type : List.of(Material.STONE, Material.COBBLESTONE, Material.DIRT, Material.GRASS_BLOCK)) {
                surface.setType(type, false);
                fixture.fireTicks = 80;
                int writes = fixture.fireWrites;
                var click = fixture.blockEvent(surface, staff);
                use.onInteract(click);
                check(click.useItemInHand() == Event.Result.DENY &&
                        click.useInteractedBlock() == Event.Result.DENY &&
                        fixture.fireTicks == 0 && fixture.fireWrites == writes + 1 &&
                        fixture.hand.equals(staff) && surface.getType() == type,
                        "Water Staff fallback did not extinguish exactly once: " + type);
                use.onInteract(fixture.blockEvent(surface, staff));
                check(fixture.fireWrites == writes + 1, "Dry Water Staff fallback mutated fire");
            }
            fixture.fireTicks = 60;
            int writes = fixture.fireWrites;
            surface.setType(Material.CHEST, false);
            var container = fixture.blockEvent(surface, staff);
            use.onInteract(container);
            check(container.useItemInHand() == Event.Result.DEFAULT &&
                    container.useInteractedBlock() == Event.Result.DEFAULT,
                    "Water Staff consumed unrelated chest interaction");
            surface.setType(Material.STONE, false);
            var blockDenied = fixture.blockEvent(surface, staff);
            blockDenied.setUseInteractedBlock(Event.Result.DENY);
            use.onInteract(blockDenied);
            var itemDenied = fixture.blockEvent(surface, staff);
            itemDenied.setUseItemInHand(Event.Result.DENY);
            use.onInteract(itemDenied);
            fixture.permission = false;
            use.onInteract(fixture.blockEvent(surface, staff));
            fixture.permission = true;
            var offhand = new PlayerInteractEvent(fixture.player, Action.RIGHT_CLICK_BLOCK,
                    staff.clone(), surface, BlockFace.UP, EquipmentSlot.OFF_HAND);
            offhand.setUseInteractedBlock(Event.Result.DEFAULT);
            offhand.setUseItemInHand(Event.Result.DEFAULT);
            use.onInteract(offhand);
            check(offhand.useItemInHand() == Event.Result.DEFAULT &&
                    fixture.fireTicks == 60 && fixture.fireWrites == writes,
                    "Denied, unrelated, or offhand Water Staff use extinguished");
            var fake = ItemStack.of(Material.STICK);
            fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:staff_elemental_water"));
            fixture.hand = fake;
            var spoofed = fixture.blockEvent(surface, fake);
            use.onInteract(spoofed);
            check(spoofed.useItemInHand() == Event.Result.DEFAULT &&
                    fixture.fireWrites == writes, "Visual-only Water Staff accepted");
            fixture.hand = staff.clone();
            fixture.onPermission = () -> surface.setType(Material.DIRT, false);
            var replaced = fixture.blockEvent(surface, staff);
            use.onInteract(replaced);
            fixture.onPermission = () -> {};
            check(replaced.useItemInHand() == Event.Result.DENY &&
                    fixture.fireTicks == 60 && fixture.fireWrites == writes,
                    "Permission callback changed Water Staff surface");
            fixture.onPermission = () -> fixture.world = null;
            use.onInteract(fixture.blockEvent(surface, staff));
            fixture.onPermission = () -> {};
            fixture.world = world;
            check(fixture.fireTicks == 60 && fixture.fireWrites == writes,
                    "Water Staff extinguished after player world changed");
            fixture.onPermission = () -> { throw new IllegalStateException("Injected permission failure"); };
            var failure = fixture.blockEvent(surface, staff);
            boolean threw = false;
            try { use.onInteract(failure); }
            catch (IllegalStateException expected) { threw = true; }
            fixture.onPermission = () -> {};
            check(threw && failure.useItemInHand() == Event.Result.DENY &&
                    fixture.fireTicks == 60 && fixture.fireWrites == writes,
                    "Water Staff authorization failure mutated fire or lost cancellation");
            use.onInteract(fixture.blockEvent(surface, staff));
            check(fixture.fireTicks == 0 && fixture.fireWrites == writes + 1 &&
                    fixture.hand.equals(staff), "Water Staff guard did not recover");
        } finally {
            check(previous.update(true, false), "Could not restore Water Staff test surface");
        }
    }

    private static void checkWindStaff(SlimeworksItems items) {
        var permission = Bukkit.getPluginManager().getPermission("slimeworks.staff.wind.use");
        check(permission != null && permission.getDefault().getValue(false), "Wind Staff permission missing");
        var staff = items.windStaff();
        var group = com.wickidcow.slimeworks.WindStaffListener.COOLDOWN_GROUP;
        var cooldown = staff.getData(DataComponentTypes.USE_COOLDOWN);
        check(RebarItem.isRebarItem(staff, new NamespacedKey("slimeworks", "staff_elemental_wind")) &&
                Key.key("slimeworks:staff_elemental_wind").equals(staff.getData(DataComponentTypes.ITEM_MODEL)) &&
                cooldown != null && group.equals(cooldown.cooldownGroup()) && cooldown.seconds() == 0.5f,
                "Wind Staff identity/cooldown mismatch");
        var fixture = new ChestAccess(staff);
        var use = new com.wickidcow.slimeworks.WindStaffListener(items, event -> true);
        var other = new com.wickidcow.slimeworks.WindStaffListener(items, event -> true);
        var event = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        use.onInteract(event);
        check(event.useItemInHand() == Event.Result.DENY && fixture.food == 19 &&
                fixture.saturation == 19 && fixture.cooldown == 10 && fixture.velocityWrites == 1 &&
                fixture.velocity.distanceSquared(new org.bukkit.util.Vector(0, 0, 2)) < 0.000001 &&
                fixture.hand.equals(staff), "Wind use did not conserve staff or apply exact cost/velocity");
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        check(fixture.food == 19 && fixture.velocityWrites == 1, "Cooldown allowed another launch");
        fixture.cooldown = 0;
        var denied = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        denied.setUseItemInHand(Event.Result.DENY);
        use.onInteract(denied);
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.OFF_HAND, staff));
        fixture.permission = false;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        fixture.permission = true;
        var cancelled = new com.wickidcow.slimeworks.WindStaffListener(items, proposal -> {
            proposal.setCancelled(true); return false;
        });
        cancelled.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        var altered = new com.wickidcow.slimeworks.WindStaffListener(items, proposal -> {
            proposal.setFoodLevel(0); return true;
        });
        altered.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        var fake = ItemStack.of(Material.STICK);
        fake.setData(DataComponentTypes.ITEM_MODEL, Key.key("slimeworks:staff_elemental_wind"));
        fixture.hand = fake;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, fake));
        fixture.hand = staff.clone();
        fixture.food = 0;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        check(fixture.food == 0 && fixture.velocityWrites == 1 && fixture.cooldown == 0,
                "Denied, altered, spoofed or hungry staff use launched");
        fixture.food = 10; fixture.saturation = 4;
        var outer = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        var nested = fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff);
        fixture.onPermission = () -> other.onInteract(nested);
        use.onInteract(outer);
        fixture.onPermission = () -> {};
        check(fixture.food == 9 && fixture.saturation == 4 && fixture.velocityWrites == 2 &&
                nested.useItemInHand() == Event.Result.DENY, "Recursive use or saturation handling failed");
        fixture.cooldown = 0;
        var stale = new com.wickidcow.slimeworks.WindStaffListener(items, proposal -> {
            fixture.food = 8; return true;
        });
        stale.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        check(fixture.food == 8 && fixture.velocityWrites == 2, "Foreign hunger edit was overwritten");
        fixture.food = 8;
        fixture.cooldown = 0;
        fixture.vehicle = true;
        use.onInteract(fixture.event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND, staff));
        check(fixture.food == 8 && fixture.velocityWrites == 2, "Vehicle use launched");
        check(com.wickidcow.slimeworks.WindStaffListener.isLaunchSurface(Material.STONE) &&
                com.wickidcow.slimeworks.WindStaffListener.isLaunchSurface(Material.GRASS_BLOCK) &&
                !com.wickidcow.slimeworks.WindStaffListener.isLaunchSurface(Material.CHEST),
                "Block fallback must exclude interactive blocks");
    }

    private static void checkWindBlockFallback(World world, Block surface, SlimeworksItems items) {
        var staff = items.windStaff();
        var fixture = new ChestAccess(staff);
        fixture.world = world;
        var use = new com.wickidcow.slimeworks.WindStaffListener(items, proposal -> true);
        var previous = surface.getState();
        try {
            for (Material type : List.of(Material.STONE, Material.COBBLESTONE, Material.DIRT, Material.GRASS_BLOCK)) {
                surface.setType(type, false);
                fixture.cooldown = 0;
                int beforeFood = fixture.food, beforeLaunch = fixture.velocityWrites;
                var click = fixture.blockEvent(surface, staff);
                use.onInteract(click);
                check(click.useItemInHand() == Event.Result.DENY &&
                        click.useInteractedBlock() == Event.Result.DENY &&
                        fixture.food == beforeFood - 1 && fixture.velocityWrites == beforeLaunch + 1 &&
                        fixture.cooldown == 10 && fixture.hand.equals(staff) &&
                        surface.getType() == type, "Allowed real block fallback failed: " + type);
            }
            fixture.cooldown = 0;
            int food = fixture.food, launches = fixture.velocityWrites;
            surface.setType(Material.CHEST, false);
            var container = fixture.blockEvent(surface, staff);
            use.onInteract(container);
            check(container.useItemInHand() == Event.Result.DEFAULT &&
                    container.useInteractedBlock() == Event.Result.DEFAULT,
                    "Unrelated container interaction consumed");
            surface.setType(Material.STONE, false);
            var blocked = fixture.blockEvent(surface, staff);
            blocked.setUseInteractedBlock(Event.Result.DENY);
            use.onInteract(blocked);
            var itemDenied = fixture.blockEvent(surface, staff);
            itemDenied.setUseItemInHand(Event.Result.DENY);
            use.onInteract(itemDenied);
            check(fixture.food == food && fixture.velocityWrites == launches && fixture.cooldown == 0,
                    "Container or denied click launched");

            fixture.onPermission = () -> surface.setType(Material.DIRT, false);
            var replaced = fixture.blockEvent(surface, staff);
            use.onInteract(replaced);
            fixture.onPermission = () -> {};
            check(replaced.useItemInHand() == Event.Result.DENY && fixture.food == food &&
                    fixture.velocityWrites == launches && fixture.cooldown == 0,
                    "Permission callback replaced launch surface");

            surface.setType(Material.STONE, false);
            var changedFood = new com.wickidcow.slimeworks.WindStaffListener(items, proposal -> {
                surface.setType(Material.CHEST, false);
                return true;
            });
            changedFood.onInteract(fixture.blockEvent(surface, staff));
            check(fixture.food == food && fixture.velocityWrites == launches && fixture.cooldown == 0,
                    "Food callback replaced launch surface");
            surface.setType(Material.STONE, false);
            fixture.onCooldown = () -> surface.setType(Material.DIRT, false);
            use.onInteract(fixture.blockEvent(surface, staff));
            fixture.onCooldown = () -> {};
            check(fixture.food == food && fixture.velocityWrites == launches,
                    "Cooldown callback replaced launch surface but cost was charged");
            fixture.cooldown = 0;

            surface.setType(Material.STONE, false);
            fixture.onFood = () -> surface.setType(Material.DIRT, false);
            use.onInteract(fixture.blockEvent(surface, staff));
            fixture.onFood = () -> {};
            check(fixture.food == food - 1 && fixture.velocityWrites == launches,
                    "Post-debit replacement should suppress movement without speculative refund");
            fixture.cooldown = 0;
            surface.setType(Material.STONE, false);
            fixture.onFood = () -> fixture.cooldown = 0;
            use.onInteract(fixture.blockEvent(surface, staff));
            fixture.onFood = () -> {};
            check(fixture.food == food - 2 && fixture.velocityWrites == launches,
                    "Post-debit cooldown removal must suppress movement");

            var failed = new com.wickidcow.slimeworks.WindStaffListener(items, proposal -> {
                throw new IllegalStateException("Injected authorization failure");
            });
            var fault = fixture.blockEvent(surface, staff);
            boolean threw = false;
            try { failed.onInteract(fault); }
            catch (IllegalStateException expected) { threw = true; }
            check(threw && fault.useItemInHand() == Event.Result.DENY &&
                    fixture.food == food - 2 && fixture.velocityWrites == launches,
                    "Authorization failure changed food or lost cancellation");
            use.onInteract(fixture.blockEvent(surface, staff));
            check(fixture.food == food - 3 && fixture.velocityWrites == launches + 1 &&
                    fixture.cooldown == 10, "Wind guard not released after failure");
        } finally {
            check(previous.update(true, false), "Could not restore disposable test surface");
        }
    }

    private static final class ChestAccess {
        ItemStack hand;
        int opens, fireTicks, fireWrites;
        int food = 20, cooldown, velocityWrites;
        float saturation = 20;
        boolean vehicle;
        World world;
        Runnable onCooldown = () -> {}, onFood = () -> {};
        org.bukkit.util.Vector velocity = new org.bukkit.util.Vector();
        boolean permission = true, online = true, dead;
        Runnable onPermission = () -> {};
        Runnable onOpen = () -> {};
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
                        case "isOnline" -> online;
                        case "isDead" -> dead;
                        case "getFireTicks" -> fireTicks;
                        case "getFoodLevel" -> food;
                        case "setFoodLevel" -> { food = (int) args[0]; onFood.run(); yield null; }
                        case "getSaturation" -> saturation;
                        case "setSaturation" -> { saturation = (float) args[0]; yield null; }
                        case "getCooldown" -> cooldown;
                        case "setCooldown" -> { cooldown = (int) args[1]; onCooldown.run(); yield null; }
                        case "isInsideVehicle" -> vehicle;
                        case "getLocation" -> new org.bukkit.Location(world, 0, 0, 0, 0, 0);
                        case "getWorld" -> world;
                        case "setVelocity" -> { velocity = ((org.bukkit.util.Vector) args[0]).clone(); velocityWrites++; yield null; }
                        case "setFireTicks" -> { fireTicks = (int) args[0]; fireWrites++; yield null; }
                        case "hasPermission" -> { onPermission.run(); yield permission; }
                        case "getEnderChest" -> ender;
                        case "openInventory" -> {
                            opens++; lastOpened=(Inventory)args[0]; onOpen.run(); yield null;
                        }
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
        }
        PlayerInteractEvent blockEvent(Block block, ItemStack item) {
            var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, item.clone(), block,
                    BlockFace.UP, EquipmentSlot.HAND);
            event.setUseInteractedBlock(Event.Result.DEFAULT);
            event.setUseItemInHand(Event.Result.DEFAULT);
            return event;
        }
        PlayerInteractEvent event(Action action, EquipmentSlot slot, ItemStack item){
            var event = new PlayerInteractEvent(player,action,item.clone(),null,BlockFace.UP,slot);
            event.setUseItemInHand(Event.Result.DEFAULT);
            return event;
        }
    }

    private static void check(boolean valid,String reason){if(!valid)throw new AssertionError(reason);}
}
