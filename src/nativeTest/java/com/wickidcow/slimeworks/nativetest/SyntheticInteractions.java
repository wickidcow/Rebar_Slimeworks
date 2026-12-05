package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.GoldPanListener;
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
        Player allowed = mockPlayer(world, true, actionBar);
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
        UUID id = UUID.nameUUIDFromBytes(("slimeworks-ci-" + permitted).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        // Rebar legitimately reads Player.getInventory().getItemInMainHand()
        // when our Gold Pan sends a synthetic BlockBreakEvent. A null proxy
        // inventory creates misleading NPE spam despite assertions passing.
        PlayerInventory fakeInventory = (PlayerInventory) Proxy.newProxyInstance(
                PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getItemInMainHand", "getItemInOffHand" -> ItemStack.of(Material.AIR);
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
                    case "hasPermission" -> permitted;
                    case "getUniqueId" -> id;
                    case "getName" -> "SlimeworksSyntheticCI";
                    case "getGameMode" -> GameMode.SURVIVAL;
                    case "getInventory" -> fakeInventory;
                    case "getWorld" -> world;
                    case "getLocation" -> world.getSpawnLocation();
                    case "getServer" -> Bukkit.getServer();
                    case "getType" -> EntityType.PLAYER;
                    case "isOnline", "isValid" -> true;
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

        BreakProtector(Block target) { this.target = target; }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onBreak(BlockBreakEvent event) {
            if (event.getBlock().equals(target)) {
                called = true;
                event.setCancelled(true);
            }
        }
    }
}
