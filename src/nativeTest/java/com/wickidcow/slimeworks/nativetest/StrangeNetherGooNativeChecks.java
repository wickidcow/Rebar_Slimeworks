package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.SlimeworksItems;
import com.wickidcow.slimeworks.StrangeNetherGooBarter;
import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Piglin;
import org.bukkit.event.entity.PiglinBarterEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

final class StrangeNetherGooNativeChecks {
    private StrangeNetherGooNativeChecks() {}

    static void run(SlimeworksItems items) {
        var goo = items.strangeNetherGoo();
        check(goo.getType() == Material.PURPLE_DYE && goo.getAmount() == 1 &&
                RebarItem.isRebarItem(goo, new NamespacedKey("slimeworks", "strange_nether_goo")) &&
                Key.key("slimeworks:strange_nether_goo").equals(goo.getData(DataComponentTypes.ITEM_MODEL)) &&
                Integer.valueOf(1).equals(goo.getItemMeta().getPersistentDataContainer().get(
                        new NamespacedKey("slimeworks", "item_schema_version"), PersistentDataType.INTEGER)),
                "Goo native identity or schema missing");
        var piglin = (Piglin) Proxy.newProxyInstance(Piglin.class.getClassLoader(), new Class<?>[]{Piglin.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getType" -> EntityType.PIGLIN;
                    default -> throw new AssertionError("Unexpected piglin access: " + method.getName());
                });
        var calls = new AtomicInteger();
        var listener = new StrangeNetherGooBarter(items, 5, calls::getAndIncrement);
        var gold = ItemStack.of(Material.GOLD_INGOT);
        var vanilla = ItemStack.of(Material.ENDER_PEARL, 3);
        var modified = gold.clone();
        modified.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("Not plain gold")));
        for (var invalid : List.of(modified, ItemStack.of(Material.GOLD_INGOT, 2), ItemStack.of(Material.IRON_INGOT))) {
            var event = barter(piglin, invalid, vanilla);
            listener.onBarter(event);
            check(event.getOutcome().equals(List.of(vanilla)), "Invalid input changed outcome");
        }
        var cancelled = barter(piglin, gold, vanilla);
        cancelled.setCancelled(true);
        listener.onBarter(cancelled);
        check(cancelled.isCancelled() && cancelled.getOutcome().equals(List.of(vanilla)), "Cancelled barter changed");
        var empty = barter(piglin, gold);
        listener.onBarter(empty);
        var oversized = barter(piglin, gold);
        for (int i = 0; i < 17; i++) oversized.getOutcome().add(vanilla.clone());
        var before = List.copyOf(oversized.getOutcome());
        listener.onBarter(oversized);
        check(calls.get() == 0 && empty.getOutcome().isEmpty() && oversized.getOutcome().equals(before),
                "Ineligible outcome drew RNG or mutated loot");
        ItemStack first = null;
        for (int i = 0; i < 100; i++) {
            var event = barter(piglin, gold, vanilla);
            listener.onBarter(event);
            check(event.getOutcome().size() == (i < 5 ? 2 : 1) &&
                    event.getOutcome().getFirst().equals(vanilla), "Wrong bonus boundary or lost vanilla loot");
            if (i < 5) {
                var reward = event.getOutcome().getLast();
                check(reward.equals(goo) && reward != first, "Wrong reward or reused mutable template");
                listener.onBarter(event);
                check(event.getOutcome().size() == 2 && calls.get() == i + 1, "Successful barter replay added a second Goo");
                if (first == null) first = reward;
            }
        }
        check(calls.get() == 100, "Wrong number of eligible rolls");
        first.setAmount(12);
        check(items.strangeNetherGoo().getAmount() == 1, "Reward mutated template");
        var never = new StrangeNetherGooBarter(items, -1, () -> { throw new AssertionError("Disabled rolled"); });
        var always = new StrangeNetherGooBarter(items, 101, () -> { throw new AssertionError("Certain rolled"); });
        var multi = barter(piglin, gold, vanilla, ItemStack.of(Material.GRAVEL, 8));
        var original = List.copyOf(multi.getOutcome());
        never.onBarter(multi);
        check(multi.getOutcome().equals(original), "Disabled chance changed loot");
        always.onBarter(multi);
        check(multi.getOutcome().size() == 3 && multi.getOutcome().subList(0, 2).equals(original) &&
                multi.getOutcome().getLast().equals(goo), "Certain bonus changed existing outcome");
    }

    private static PiglinBarterEvent barter(Piglin piglin, ItemStack input, ItemStack... outcome) {
        return new PiglinBarterEvent(piglin, input.clone(), new ArrayList<>(List.of(outcome)));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
