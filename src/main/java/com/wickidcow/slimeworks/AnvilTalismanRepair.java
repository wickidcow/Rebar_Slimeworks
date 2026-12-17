package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Objects;
import java.util.Set;

/**
 * Pre-break repair primitive for the future Anvil Talisman. This is not an
 * activation listener or a grant: the caller must first admit and debit one
 * authentic talisman and verify the live damage event / held equipment.
 * Never recreate a broken item, transfer an item or write an inventory slot.
 */
public final class AnvilTalismanRepair {
    public static final NamespacedKey ORDINARY = new NamespacedKey("slimeworks","anvil_talisman");
    public static final NamespacedKey ENDER = new NamespacedKey("slimeworks","ender_anvil_talisman");
    private static final NamespacedKey BINDING = new NamespacedKey("slimeworks","soulbound_schema");
    private static final Set<String> TIERS = Set.of("WOODEN","STONE","COPPER","IRON","GOLDEN","DIAMOND","NETHERITE");
    private static final Set<String> KINDS = Set.of("PICKAXE","AXE","SHOVEL","HOE","SWORD");
    private static final Set<String> OTHER_TOOLS = Set.of("SHEARS","FLINT_AND_STEEL","FISHING_ROD","BRUSH");

    private AnvilTalismanRepair() {}

    public static final class Plan {
        private final ItemStack before, after;
        private final int incoming;
        private Plan(ItemStack before,ItemStack after,int incoming) {
            this.before=before.clone();
            this.after=after.clone();
            this.incoming=incoming;
        }
        public ItemStack before() { return before.clone(); }
        public ItemStack after() { return after.clone(); }
        public int incoming() { return incoming; }
    }

    /**
     * Plan on private copies, only for a supported single vanilla tool which
     * is already worn and would break on the positive durability proposal.
     * Other custom item identities and power/charge markers are intentionally
     * outside the initial policy. Native Soulbound on a vanilla tool is allowed.
     */
    public static Plan plan(ItemStack item,int incoming) {
        if (!Bukkit.isPrimaryThread() || item==null || item.getAmount()!=1 ||
                item.getMaxStackSize()!=1 || incoming<=0 || !supported(item) ||
                RebarItem.isRebarItem(item) || StormStaffCharge.reserved(item) ||
                item.hasData(DataComponentTypes.UNBREAKABLE)) return null;
        var pdc=item.getPersistentDataContainer();
        var keys=pdc.getKeys();
        if (!keys.isEmpty() && (!keys.equals(Set.of(BINDING)) ||
                !pdc.has(BINDING,PersistentDataType.INTEGER) ||
                !Integer.valueOf(1).equals(pdc.get(BINDING,PersistentDataType.INTEGER)) ||
                !AdvancedRuneListener.isBound(item))) return null;
        ItemStack vanilla=ItemStack.of(item.getType());
        Integer max=item.getData(DataComponentTypes.MAX_DAMAGE);
        Integer current=item.getData(DataComponentTypes.DAMAGE);
        if (max==null || max<=1 || !max.equals(vanilla.getData(DataComponentTypes.MAX_DAMAGE)) ||
                !Objects.equals(item.getData(DataComponentTypes.ITEM_MODEL),vanilla.getData(DataComponentTypes.ITEM_MODEL)) ||
                !Objects.equals(item.getData(DataComponentTypes.CUSTOM_MODEL_DATA),vanilla.getData(DataComponentTypes.CUSTOM_MODEL_DATA)) ||
                current==null || current<=0 || current>=max || (long)current+incoming<max) return null;
        ItemStack before=item.clone(), after=before.clone();
        after.setData(DataComponentTypes.DAMAGE,0);
        if (after.getAmount()!=1 || !Integer.valueOf(0).equals(after.getData(DataComponentTypes.DAMAGE))) return null;
        return new Plan(before,after,incoming);
    }

    /**
     * Revalidate the exact original and incoming damage before changing only
     * its DAMAGE component. The supplied ItemStack must be the native event
     * item, not an inventory copy. Caller owns event cancellation and must
     * never retry/refund speculatively if this write fails or is uncertain.
     */
    public static boolean repairOriginal(ItemStack original,int incoming,Plan plan) {
        if (!Bukkit.isPrimaryThread() || original==null || plan==null ||
                incoming!=plan.incoming || !plan.before.equals(original)) return false;
        original.setData(DataComponentTypes.DAMAGE,0);
        return plan.after.equals(original);
    }

    private static boolean supported(ItemStack item) {
        String name=item.getType().name();
        if (OTHER_TOOLS.contains(name)) return true;
        int separator=name.indexOf('_');
        return separator>0 && TIERS.contains(name.substring(0,separator)) &&
                KINDS.contains(name.substring(separator+1));
    }
}
