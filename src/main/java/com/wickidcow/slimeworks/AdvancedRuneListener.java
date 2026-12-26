package com.wickidcow.slimeworks;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.block.Crafter;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntUnaryOperator;

/** Original event-only equipment enhancement; native swap commits both proposed hands. */
public final class AdvancedRuneListener implements Listener {
    private static final NamespacedKey SOULBOUND = new NamespacedKey("slimeworks", "soulbound_schema");
    private static final NamespacedKey ITEM_SCHEMA = new NamespacedKey("slimeworks", "item_schema_version");
    private static final NamespacedKey SOULBOUND_ELYTRA = new NamespacedKey("slimeworks", "soulbound_elytra");
    private static final Component BOUND_LORE = Component.text("Soulbound", NamedTextColor.GOLD);
    // Only entered on Paper's primary thread; shared across listener instances.
    private static boolean swapping;
    private final ItemStack soulbound, enchantment;
    private final List<Enchantment> candidates;
    private final IntUnaryOperator choose;

    public AdvancedRuneListener(SlimeworksItems items) {
        this(items, bound -> ThreadLocalRandom.current().nextInt(bound));
    }

    /** Deterministic roll injection for the native regression harness. */
    public AdvancedRuneListener(SlimeworksItems items, IntUnaryOperator choose) {
        soulbound = items.soulboundRune();
        enchantment = items.enchantmentRune();
        this.choose = Objects.requireNonNull(choose);
        var registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        candidates = registry.getTagValues(EnchantmentTagKeys.IN_ENCHANTING_TABLE).stream()
                .filter(e -> !e.isCursed())
                .filter(e -> "minecraft".equals(registry.getKeyOrThrow(e).getNamespace()))
                .sorted(java.util.Comparator.comparing(e -> registry.getKeyOrThrow(e).toString()))
                .toList();
    }

    public enum Status { APPLIED, WRONG_RUNE, INVALID_TARGET, ALREADY_BOUND, NO_ENCHANTMENT }
    public record Application(Status status, ItemStack target, ItemStack remainingRune) {}

    public static boolean isBound(ItemStack item) {
        if (!eligibleEquipment(item)) return false;
        var pdc = item.getPersistentDataContainer();
        // Unknown or incorrectly typed markers are not a current binding.
        // Check the stored primitive type before get(), which can reject it.
        return pdc.has(SOULBOUND, PersistentDataType.INTEGER) &&
                Integer.valueOf(1).equals(pdc.get(SOULBOUND, PersistentDataType.INTEGER));
    }

    private static boolean hasBindingMarker(ItemStack item) {
        return item != null && !item.getType().isAir() &&
                item.getPersistentDataContainer().has(SOULBOUND);
    }

    /**
     * Let the native anvil perform its own repair/rename/enchantment debit.
     * A binding may survive on the primary item only; never transfer one from
     * a sacrifice, overwrite unknown schema data, or manufacture a new marker.
     */
    public static boolean allowsAnvilResult(ItemStack primary, ItemStack sacrifice, ItemStack result) {
        if (StormStaffCharge.blocksTransformation(primary, sacrifice, result) ||
                !NativeEquipmentIdentity.preserves(result, primary, sacrifice) ||
                (io.github.pylonmc.rebar.item.RebarItem.isRebarItem(sacrifice) &&
                        !io.github.pylonmc.rebar.item.RebarItem.isRebarItem(primary))) return false;
        if (hasBindingMarker(sacrifice) || nativeSoulboundElytra(sacrifice) ||
                !preservesSoulboundElytra(primary, result)) return false;
        if (!hasBindingMarker(primary)) return !hasBindingMarker(result);
        return isBound(primary) && isBound(result) &&
                primary.getType() == result.getType() &&
                !result.containsEnchantment(Enchantment.VANISHING_CURSE);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvilPrepare(PrepareAnvilEvent event) {
        var inventory = event.getInventory();
        if (!allowsAnvilResult(inventory.getItem(0), inventory.getItem(1), event.getResult()))
            event.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAnvilTake(InventoryClickEvent event) {
        // Raw slot 2 is the anvil result, not slot 2 in a player's inventory.
        // Recheck on extraction so a changed preview cannot bypass admission.
        if (event.isCancelled() || event.getRawSlot() != 2 ||
                !(event.getView() instanceof AnvilView view)) return;
        var inventory = view.getTopInventory();
        if (!allowsAnvilResult(inventory.getItem(0), inventory.getItem(1), event.getCurrentItem()))
            event.setCancelled(true);
    }

    /**
     * A grindstone can disenchant or combine items in either input position.
     * Only a single marked input is eligible: never let a two-item operation
     * consume or transfer a binding, even if the proposed output looks bound.
     * The native station remains responsible for item debit and XP.
     */
    public static boolean allowsGrindstoneResult(ItemStack upper, ItemStack lower, ItemStack result) {
        if (StormStaffCharge.blocksTransformation(upper, lower, result) ||
                !NativeEquipmentIdentity.preserves(result, upper, lower)) return false;
        boolean upperMarked = hasBindingMarker(upper);
        boolean lowerMarked = hasBindingMarker(lower);
        if (nativeSoulboundElytra(upper) && !upperMarked || nativeSoulboundElytra(lower) && !lowerMarked)
            return false;
        if (!upperMarked && !lowerMarked) return !hasBindingMarker(result) && !nativeSoulboundElytra(result);
        if (upperMarked && lowerMarked) return false;
        ItemStack marked = upperMarked ? upper : lower;
        ItemStack other = upperMarked ? lower : upper;
        if (other != null && !other.getType().isAir()) return false;
        return isBound(marked) && isBound(result) && preservesSoulboundElytra(marked, result) &&
                marked.getType() == result.getType() &&
                !result.containsEnchantment(Enchantment.VANISHING_CURSE);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGrindstonePrepare(PrepareGrindstoneEvent event) {
        var inventory = event.getInventory();
        if (!allowsGrindstoneResult(inventory.getItem(0), inventory.getItem(1), event.getResult()))
            event.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGrindstoneTake(InventoryClickEvent event) {
        if (event.isCancelled() || event.getRawSlot() != 2 ||
                !(event.getView().getTopInventory() instanceof GrindstoneInventory inventory)) return;
        if (!allowsGrindstoneResult(inventory.getItem(0), inventory.getItem(1), event.getCurrentItem()))
            event.setCancelled(true);
    }

    /**
     * Vanilla grid repairs consume equipment and can discard custom metadata.
     * A crafting grid is not a binding-preserving station: refuse any recipe
     * involving a marked input or a fabricated marked output. Also reserve
     * authentic Strange Nether Goo for its magical progression instead of
     * letting material-only vanilla dye recipes consume it. Share this gate
     * across preview, result extraction and the automated native Crafter.
     */
    public static boolean allowsCraftingResult(ItemStack[] inputs, ItemStack result) {
        if (reservedCraftingItem(result)) return false;
        for (ItemStack input : inputs)
            if (reservedCraftingItem(input)) return false;
        return true;
    }

    private static boolean reservedCraftingItem(ItemStack item) {
        return hasBindingMarker(item) || StrangeNetherGooBarter.isGoo(item) || StormStaffCharge.reserved(item) || MagicEyeGuard.isEye(item);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraftPrepare(PrepareItemCraftEvent event) {
        var inventory = event.getInventory();
        if (!allowsCraftingResult(inventory.getMatrix(), inventory.getResult()))
            inventory.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraftTake(InventoryClickEvent event) {
        // Raw slot zero is the result in the native 2x2 and 3x3 grids,
        // including the Portable Crafter's server-owned workbench menu.
        if (event.isCancelled() || event.getRawSlot() != 0 ||
                !(event.getView().getTopInventory() instanceof CraftingInventory inventory)) return;
        if (!allowsCraftingResult(inventory.getMatrix(), event.getCurrentItem()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        if (event.isCancelled()) return;
        // The native redstone Crafter has no player result-slot click.
        // Inspect only its own nine slots; never change them or its output.
        if (!(event.getBlock().getState() instanceof Crafter crafter) ||
                !allowsCraftingResult(crafter.getInventory().getContents(), event.getResult()))
            event.setCancelled(true);
    }

    /**
     * Smithing is native: allow binding-preserving armor trims and the known
     * diamond-to-netherite transitions only. A custom Slimeworks item is not
     * admitted here until its native identity can be conserved across smithing.
     * No marker is copied onto an output and no inventory is debited here.
     */
    public static boolean allowsSmithingResult(ItemStack template, ItemStack equipment,
                                               ItemStack addition, ItemStack result) {
        if (StormStaffCharge.blocksTransformation(template, equipment, addition, result) ||
                io.github.pylonmc.rebar.item.RebarItem.isRebarItem(template) ||
                io.github.pylonmc.rebar.item.RebarItem.isRebarItem(addition) ||
                !NativeEquipmentIdentity.preserves(result, equipment)) return false;
        if (hasBindingMarker(template) || hasBindingMarker(addition)) return false;
        if (!hasBindingMarker(equipment)) return !hasBindingMarker(result);
        if (!isBound(equipment) || !isBound(result) ||
                result.containsEnchantment(Enchantment.VANISHING_CURSE) ||
                equipment.getPersistentDataContainer().has(ITEM_SCHEMA) ||
                result.getPersistentDataContainer().has(ITEM_SCHEMA) ||
                template == null || template.getType().isAir() ||
                addition == null || addition.getType().isAir()) return false;
        Material before = equipment.getType(), after = result.getType();
        if (template.getType() == Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE) {
            if (addition.getType() != Material.NETHERITE_INGOT) return false;
            return switch (before) {
                case DIAMOND_HELMET -> after == Material.NETHERITE_HELMET;
                case DIAMOND_CHESTPLATE -> after == Material.NETHERITE_CHESTPLATE;
                case DIAMOND_LEGGINGS -> after == Material.NETHERITE_LEGGINGS;
                case DIAMOND_BOOTS -> after == Material.NETHERITE_BOOTS;
                case DIAMOND_SWORD -> after == Material.NETHERITE_SWORD;
                case DIAMOND_PICKAXE -> after == Material.NETHERITE_PICKAXE;
                case DIAMOND_AXE -> after == Material.NETHERITE_AXE;
                case DIAMOND_SHOVEL -> after == Material.NETHERITE_SHOVEL;
                case DIAMOND_HOE -> after == Material.NETHERITE_HOE;
                default -> false;
            };
        }
        // Same-material transformations do not transfer a binding between
        // carriers; leave the native recipe engine responsible for trim validity.
        return before == after;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmithingPrepare(PrepareSmithingEvent event) {
        var inventory = event.getInventory();
        if (!allowsSmithingResult(inventory.getItem(0), inventory.getItem(1),
                inventory.getItem(2), event.getResult())) event.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSmithingTake(InventoryClickEvent event) {
        // Only raw slot three is the smithing result. Inputs remain recoverable.
        if (event.isCancelled() || event.getRawSlot() != 3 ||
                !(event.getView().getTopInventory() instanceof SmithingInventory inventory)) return;
        if (!allowsSmithingResult(inventory.getItem(0), inventory.getItem(1),
                inventory.getItem(2), event.getCurrentItem())) event.setCancelled(true);
    }

    private static boolean nativeSoulboundElytra(ItemStack item) {
        return item != null && item.getType() == Material.ELYTRA &&
                io.github.pylonmc.rebar.item.RebarItem.isRebarItem(item, SOULBOUND_ELYTRA);
    }

    // Native repair/rename/disenchant may change durability and enchantments,
    // but may never manufacture, strip or exchange the crafted wing identity.
    private static boolean preservesSoulboundElytra(ItemStack before, ItemStack after) {
        boolean input = nativeSoulboundElytra(before), output = nativeSoulboundElytra(after);
        if (!input && !output) return true;
        return input && output && canonicalWingIdentity(before) && canonicalWingIdentity(after) &&
                Objects.equals(before.getData(DataComponentTypes.EQUIPPABLE), after.getData(DataComponentTypes.EQUIPPABLE));
    }

    private static boolean canonicalWingIdentity(ItemStack item) {
        var pdc = item.getPersistentDataContainer();
        var model = net.kyori.adventure.key.Key.key(SOULBOUND_ELYTRA.toString());
        var equipment = item.getData(DataComponentTypes.EQUIPPABLE);
        return isBound(item) && pdc.has(ITEM_SCHEMA, PersistentDataType.INTEGER) &&
                Integer.valueOf(1).equals(pdc.get(ITEM_SCHEMA, PersistentDataType.INTEGER)) &&
                model.equals(item.getData(DataComponentTypes.ITEM_MODEL)) &&
                equipment != null && model.equals(equipment.assetId()) &&
                item.hasData(DataComponentTypes.GLIDER);
    }

    /**
     * Once a native item has been registered, apply a Soulbound Rune to a
     * private cloned proposal only. Never use this for pre-registration
     * template creation, because runtime identity admission must fail closed.
     */
    static boolean markSoulbound(ItemStack target) {
        if (!eligibleEquipment(target) || hasBindingMarker(target) ||
                target.containsEnchantment(Enchantment.VANISHING_CURSE)) return false;
        applySoulboundMetadata(target);
        return isBound(target);
    }

    /**
     * Bootstrap-only seed for our single trusted crafted Elytra template.
     * SlimeworksItems constructs this stack BEFORE RebarItem.register(), so
     * normal registry admission cannot be used here. The package-private
     * method is deliberately restricted to this one exact ID, material,
     * model, wearable asset and schema. It is never invoked on player items.
     */
    static boolean seedCraftedSoulboundElytra(ItemStack template) {
        var model = net.kyori.adventure.key.Key.key(SOULBOUND_ELYTRA.toString());
        if (template == null || template.getType() != Material.ELYTRA ||
                template.getAmount() != 1 || template.getMaxStackSize() != 1 ||
                !template.hasData(DataComponentTypes.GLIDER) ||
                template.getData(DataComponentTypes.MAX_DAMAGE) == null ||
                !model.equals(template.getData(DataComponentTypes.ITEM_MODEL)) ||
                template.getData(DataComponentTypes.EQUIPPABLE) == null ||
                !model.equals(template.getData(DataComponentTypes.EQUIPPABLE).assetId()) ||
                !template.getPersistentDataContainer().has(ITEM_SCHEMA, PersistentDataType.INTEGER) ||
                !Integer.valueOf(1).equals(template.getPersistentDataContainer().get(
                        ITEM_SCHEMA, PersistentDataType.INTEGER)) ||
                template.getPersistentDataContainer().getKeys().stream().noneMatch(
                        key -> "rebar_item_key".equals(key.getKey())) ||
                hasBindingMarker(template) ||
                template.containsEnchantment(Enchantment.VANISHING_CURSE)) return false;
        applySoulboundMetadata(template);
        return template.getPersistentDataContainer().has(SOULBOUND, PersistentDataType.INTEGER) &&
                Integer.valueOf(1).equals(template.getPersistentDataContainer().get(
                        SOULBOUND, PersistentDataType.INTEGER));
    }

    /**
     * Trusted bootstrap for precisely the eleven mapped Core equipment IDs.
     * Rebar registration happens after item construction. Only the fresh
     * internally constructed native template can use this pre-registration
     * marker seed; runtime Rune use and death retention still require a live
     * registered schema. All other IDs and materials are excluded by Kind.
     */
    static boolean seedCraftedSoulboundEquipment(ItemStack template, SoulboundEquipmentRecipes.Kind kind) {
        if (kind == null || template == null || template.getType() != kind.carrier() ||
                template.getAmount() != 1 || template.getMaxStackSize() != 1 ||
                template.getData(DataComponentTypes.MAX_DAMAGE) == null ||
                !template.getEnchantments().isEmpty() || hasBindingMarker(template) ||
                !io.github.pylonmc.rebar.item.RebarItem.isRebarItem(template) ||
                template.containsEnchantment(Enchantment.VANISHING_CURSE) ||
                !net.kyori.adventure.key.Key.key("slimeworks:" + kind.id())
                        .equals(template.getData(DataComponentTypes.ITEM_MODEL)) ||
                !template.getPersistentDataContainer().has(ITEM_SCHEMA, PersistentDataType.INTEGER) ||
                !Integer.valueOf(1).equals(template.getPersistentDataContainer().get(
                        ITEM_SCHEMA, PersistentDataType.INTEGER)) ||
                (kind.group() == SoulboundEquipmentRecipes.Group.ARMOR &&
                        template.getData(DataComponentTypes.EQUIPPABLE) == null))
            return false;
        applySoulboundMetadata(template);
        return template.getPersistentDataContainer().has(SOULBOUND, PersistentDataType.INTEGER) &&
                Integer.valueOf(1).equals(template.getPersistentDataContainer().get(
                        SOULBOUND, PersistentDataType.INTEGER));
    }

    private static void applySoulboundMetadata(ItemStack target) {
        target.editMeta(meta -> {
            meta.getPersistentDataContainer().set(SOULBOUND, PersistentDataType.INTEGER, 1);
            var lore = meta.lore();
            var lines = lore == null ? new ArrayList<Component>() : new ArrayList<>(lore);
            if (!lines.contains(BOUND_LORE)) lines.add(BOUND_LORE);
            meta.lore(lines);
        });
    }

    private static boolean eligibleEquipment(ItemStack item) {
        return item != null && !item.getType().isAir() && item.getAmount() == 1 &&
                item.getMaxStackSize() == 1 && item.getData(DataComponentTypes.MAX_DAMAGE) != null &&
                !StormStaffCharge.reserved(item) &&
                // Identity must be checked both when binding and at death;
                // a copied or future-schema native tag never receives
                // death retention or a fresh Rune upgrade.
                NativeEquipmentIdentity.registeredOrVanilla(item);
    }

    private boolean isRune(ItemStack rune) {
        return rune != null && rune.getAmount() > 0 && rune.getAmount() <= rune.getMaxStackSize() &&
                (soulbound.isSimilar(rune) || enchantment.isSimilar(rune));
    }

    /** Plan on private copies only; never write the player's inventory here. */
    public Application apply(ItemStack target, ItemStack rune) {
        if (!isRune(rune)) return rejected(Status.WRONG_RUNE);
        if (!eligibleEquipment(target)) return rejected(Status.INVALID_TARGET);
        ItemStack next = target.clone();
        if (soulbound.isSimilar(rune)) {
            if (isBound(target)) return rejected(Status.ALREADY_BOUND);
            // Binding is not a migration operation. Preserve even malformed
            // or future-version data for an explicit recovery/migration tool.
            if (hasBindingMarker(target))
                return rejected(Status.INVALID_TARGET);
            if (target.containsEnchantment(Enchantment.VANISHING_CURSE)) return rejected(Status.INVALID_TARGET);
            if (!markSoulbound(next)) return rejected(Status.INVALID_TARGET);
        } else {
            var choices = available(target);
            if (choices.isEmpty()) return rejected(Status.NO_ENCHANTMENT);
            int index = choose.applyAsInt(choices.size());
            if (index < 0 || index >= choices.size()) throw new IllegalStateException("Rune roll out of bounds");
            Enchantment selected = choices.get(index);
            int level = Math.max(selected.getStartLevel(), target.getEnchantmentLevel(selected) + 1);
            next.addEnchantment(selected, level);
            if (next.getEnchantmentLevel(selected) != level) return rejected(Status.NO_ENCHANTMENT);
        }
        ItemStack remaining = null;
        if (rune.getAmount() > 1) {
            remaining = rune.clone();
            remaining.setAmount(rune.getAmount() - 1);
        }
        return new Application(Status.APPLIED, next, remaining);
    }

    public List<Enchantment> available(ItemStack target) {
        if (!eligibleEquipment(target)) return List.of();
        var existing = target.getEnchantments();
        return candidates.stream().filter(e -> e.canEnchantItem(target) &&
                target.getEnchantmentLevel(e) < e.getMaxLevel() &&
                existing.keySet().stream().noneMatch(other -> !other.equals(e) &&
                        (other.conflictsWith(e) || e.conflictsWith(other)))).toList();
    }

    private static Application rejected(Status status) { return new Application(status, null, null); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (event.isCancelled() || !Bukkit.isPrimaryThread()) return;
        var player = event.getPlayer();
        if (!player.isSneaking()) return;
        var inventory = player.getInventory();
        ItemStack target = inventory.getItemInMainHand().clone();
        ItemStack rune = inventory.getItemInOffHand().clone();
        if (!isRune(rune)) return;
        if (swapping) {
            event.setCancelled(true);
            return;
        }
        swapping = true;
        boolean committed = false;
        try {
            int slot = inventory.getHeldItemSlot();
            if (!player.hasPermission("slimeworks.runes.use") ||
                    !currentSwap(event, target, rune, slot)) return;
            var application = apply(target, rune);
            if (application.status() != Status.APPLIED) {
                player.sendActionBar(Component.text(switch (application.status()) {
                    case ALREADY_BOUND -> "This item is already Soulbound";
                    case NO_ENCHANTMENT -> "No compatible enchantment can be improved";
                    default -> "Hold one eligible durable equipment item in your main hand";
                }, NamedTextColor.YELLOW));
                return;
            }
            // The roll/authorization callbacks can change the live hands or the
            // proposed event outputs. Never commit over either kind of change.
            if (!currentSwap(event, target, rune, slot)) return;
            // Event fields describe post-swap hands. No direct inventory writes;
            // subsequent cancellation still prevents the entire action.
            event.setMainHandItem(application.target());
            event.setOffHandItem(application.remainingRune());
            committed = true;
        } finally {
            if (!committed) event.setCancelled(true);
            swapping = false;
        }
    }

    private static boolean currentSwap(PlayerSwapHandItemsEvent event, ItemStack target,
                                       ItemStack rune, int slot) {
        var player = event.getPlayer();
        var inventory = player.getInventory();
        var mode = player.getGameMode();
        return player.isOnline() && !player.isDead() && player.isSneaking() &&
                (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) &&
                inventory.getHeldItemSlot() == slot &&
                Objects.equals(target, inventory.getItemInMainHand()) &&
                Objects.equals(rune, inventory.getItemInOffHand()) &&
                Objects.equals(rune, event.getMainHandItem()) &&
                Objects.equals(target, event.getOffHandItem()) && !event.isCancelled();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (event.isCancelled() || event.getKeepInventory()) return;
        retainBoundDrops(event.getDrops(), event.getItemsToKeep());
    }

    /** Transfer existing drops, never copy live inventory contents into the keep-list. */
    public static void retainBoundDrops(List<ItemStack> drops, List<ItemStack> keep) {
        if (drops == keep) return;
        // A previous death listener may have added the very same stack object
        // to the keep-list without removing its drop entry. Never append that
        // reference twice. Distinct but equal equipment must still be retained.
        var retained = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<ItemStack, Boolean>());
        retained.addAll(keep);
        var iterator = drops.iterator();
        while (iterator.hasNext()) {
            ItemStack item = iterator.next();
            if (!isBound(item)) continue;
            iterator.remove();
            if (retained.add(item)) keep.add(item);
        }
    }
}
