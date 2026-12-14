package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Native enchanting proposal only. No item replacement, enchantment write,
 * cost changes, XP/lapis debit, new item or separate enchanting event.
 */
public final class MagicianTalismanEnchantment {
    public static final int CHANCE=80;
    private static final int MAX_PROPOSAL=32;
    private final List<Enchantment> tableEnchantments;
    private final Set<Enchantment> permitted;

    public MagicianTalismanEnchantment() {
        var registry=RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        tableEnchantments=registry.getTagValues(EnchantmentTagKeys.IN_ENCHANTING_TABLE).stream()
                .filter(e->!e.isCursed() && "minecraft".equals(registry.getKeyOrThrow(e).getNamespace()))
                .sorted(Comparator.comparing(e->registry.getKeyOrThrow(e).toString())).toList();
        permitted=Set.copyOf(tableEnchantments);
    }

    private record Snapshot(Player player,World world,Block table,InventoryView view,Inventory inventory,
                            ItemStack target,ItemStack lapis,int cost,int button,int level,
                            Enchantment hint,int hintLevel,Map<Enchantment,Integer> proposal) {}
    public static final class Plan {
        private final MagicianTalismanEnchantment owner;
        private final EnchantItemEvent event;
        private final Snapshot before;
        private final List<Enchantment> choices;
        private boolean attempted;
        private Plan(MagicianTalismanEnchantment owner,EnchantItemEvent event,Snapshot before,List<Enchantment> choices) {
            this.owner=owner; this.event=event; this.before=before; this.choices=List.copyOf(choices);
        }
        public List<Enchantment> choices() {return choices;}
    }

    public Plan plan(EnchantItemEvent event) {
        if(!Bukkit.isPrimaryThread() || event==null) return null;
        var before=snapshot(event);
        if(before==null) return null;
        var choices=tableEnchantments.stream()
                .filter(e->!before.proposal().containsKey(e) && e.canEnchantItem(before.target()) &&
                        e.getStartLevel()>0 && e.getStartLevel()<=e.getMaxLevel() &&
                        before.proposal().keySet().stream().noneMatch(other->conflict(e,other)))
                .toList();
        return choices.isEmpty()?null:new Plan(this,event,before,choices);
    }

    /** Wizard reuses the exact native offer checks, independently of Magician. */
    public Plan planWizard(EnchantItemEvent event) {
        if(!Bukkit.isPrimaryThread() || event==null) return null;
        var before=snapshot(event);
        if(before==null || !before.target().getType().name().endsWith("_PICKAXE") ||
                !permitted.contains(Enchantment.FORTUNE) || !Enchantment.FORTUNE.canEnchantItem(before.target()) ||
                before.proposal().keySet().stream().anyMatch(e->!e.equals(Enchantment.FORTUNE) &&
                        conflict(e,Enchantment.FORTUNE))) return null;
        return new Plan(this,event,before,List.of());
    }

    /** Independent Fortune IV/V balance, occasional single-level drawback. */
    public boolean applyWizard(Plan plan,int roll) {
        if(!Bukkit.isPrimaryThread() || plan==null || plan.owner!=this ||
                plan.attempted || !plan.choices.isEmpty()) return false;
        plan.attempted=true;
        if(roll<0 || roll>=100 || !current(plan)) return false;
        var proposal=plan.event.getEnchantsToAdd();
        if(!plan.before.proposal().equals(proposal)) return false;
        int fortune=4+(roll&1);
        Enchantment drawback=null;
        if(roll<40) {
            for(var enchant:tableEnchantments) {
                Integer level=plan.before.proposal().get(enchant);
                if(!enchant.equals(Enchantment.FORTUNE) && !enchant.equals(plan.before.hint()) &&
                        level!=null && level>enchant.getStartLevel()) {drawback=enchant;break;}
            }
        }
        // Only native event proposal: never mutate the actual tool or costs.
        proposal.put(Enchantment.FORTUNE,fortune);
        if(!Integer.valueOf(fortune).equals(proposal.get(Enchantment.FORTUNE))) return false;
        if(drawback!=null) {
            int old=plan.before.proposal().get(drawback);
            if(Integer.valueOf(old).equals(proposal.get(drawback))) proposal.put(drawback,old-1);
        }
        return true;
    }

    public boolean isCurrent(Plan plan) {
        return Bukkit.isPrimaryThread() && plan!=null && plan.owner==this &&
                !plan.attempted && current(plan);
    }

    /** One attempt, even for a miss or stale proposal. Add at most one normal level. */
    public boolean apply(Plan plan,int chance,int choice) {
        if(!Bukkit.isPrimaryThread() || plan==null || plan.owner!=this || plan.attempted) return false;
        plan.attempted=true;
        if(chance<0 || chance>=CHANCE || choice<0 || choice>=plan.choices.size() || !current(plan)) return false;
        Enchantment extra=plan.choices.get(choice);
        int level=extra.getStartLevel();
        if(level<=0 || level>extra.getMaxLevel()) return false;
        var proposal=plan.event.getEnchantsToAdd();
        if(!plan.before.proposal().equals(proposal)) return false;
        // Never clear, replace, upgrade, or downgrade an existing proposal.
        if(proposal.putIfAbsent(extra,level)!=null) return false;
        return proposal.size()==plan.before.proposal().size()+1 &&
                Integer.valueOf(level).equals(proposal.get(extra)) &&
                plan.before.proposal().entrySet().stream().allMatch(e->e.getValue().equals(proposal.get(e.getKey())));
    }

    private boolean current(Plan plan) {
        var now=snapshot(plan.event);
        var before=plan.before;
        return now!=null && now.player()==before.player() && now.world()==before.world() &&
                now.table().equals(before.table()) && now.view()==before.view() && now.inventory()==before.inventory() &&
                now.target().equals(before.target()) && now.lapis().equals(before.lapis()) &&
                now.cost()==before.cost() && now.button()==before.button() && now.level()==before.level() &&
                now.hint().equals(before.hint()) && now.hintLevel()==before.hintLevel() &&
                now.proposal().equals(before.proposal());
    }

    private Snapshot snapshot(EnchantItemEvent event) {
        if(event.isCancelled()) return null;
        Player player=event.getEnchanter();
        if(!player.isOnline() || player.isDead() ||
                (player.getGameMode()!=GameMode.SURVIVAL && player.getGameMode()!=GameMode.ADVENTURE)) return null;
        World world=player.getWorld();
        Block table=event.getEnchantBlock();
        if(table==null || table.getWorld()!=world ||
                !world.isChunkLoaded(table.getX()>>4,table.getZ()>>4) ||
                table.getType()!=Material.ENCHANTING_TABLE) return null;
        int cost=event.getExpLevelCost(), button=event.whichButton(), level=player.getLevel();
        if(cost<1 || cost>30 || button<0 || button>2 || level<cost) return null;
        InventoryView view=event.getView();
        if(view==null || view.getPlayer()!=player || view.getType()!=InventoryType.ENCHANTING) return null;
        Inventory inventory=view.getTopInventory();
        if(inventory==null || inventory.getType()!=InventoryType.ENCHANTING || inventory.getSize()!=2) return null;
        ItemStack target=event.getItem(), lapis=inventory.getItem(1);
        if(!eligibleTarget(target) || !target.equals(inventory.getItem(0)) || lapis==null ||
                !ItemStack.of(Material.LAPIS_LAZULI).isSimilar(lapis) ||
                lapis.getAmount()<button+1 || lapis.getAmount()>lapis.getMaxStackSize()) return null;
        Map<Enchantment,Integer> proposal=event.getEnchantsToAdd();
        if(proposal==null || proposal.isEmpty() || proposal.size()>MAX_PROPOSAL) return null;
        // Native unenchanted equipment only; refuse custom/invalid proposals
        // instead of legitimizing conflicts or overlevel enchantments.
        for(var entry:proposal.entrySet()) {
            var enchant=entry.getKey(); var proposed=entry.getValue();
            if(enchant==null || proposed==null || !permitted.contains(enchant) ||
                    !enchant.canEnchantItem(target) || proposed<enchant.getStartLevel() ||
                    proposed>enchant.getMaxLevel()) return null;
            for(var other:proposal.keySet())
                if(other!=null && !other.equals(enchant) && conflict(enchant,other)) return null;
        }
        Enchantment hint=event.getEnchantmentHint();
        int hintLevel=event.getLevelHint();
        if(hint==null || !permitted.contains(hint) ||
                !Integer.valueOf(hintLevel).equals(proposal.get(hint))) return null;
        return new Snapshot(player,world,table,view,inventory,target.clone(),lapis.clone(),
                cost,button,level,hint,hintLevel,Map.copyOf(proposal));
    }

    private static boolean eligibleTarget(ItemStack item) {
        if(item==null || item.getAmount()!=1 || item.getMaxStackSize()!=1 ||
                RebarItem.isRebarItem(item) || StormStaffCharge.reserved(item) ||
                !item.getPersistentDataContainer().getKeys().isEmpty() || !item.getEnchantments().isEmpty() ||
                item.hasData(DataComponentTypes.UNBREAKABLE)) return false;
        var plain=ItemStack.of(item.getType());
        Integer max=item.getData(DataComponentTypes.MAX_DAMAGE);
        return max!=null && max>0 && max.equals(plain.getData(DataComponentTypes.MAX_DAMAGE)) &&
                Objects.equals(item.getData(DataComponentTypes.ITEM_MODEL),plain.getData(DataComponentTypes.ITEM_MODEL)) &&
                Objects.equals(item.getData(DataComponentTypes.CUSTOM_MODEL_DATA),plain.getData(DataComponentTypes.CUSTOM_MODEL_DATA));
    }

    private static boolean conflict(Enchantment a,Enchantment b) {
        return a.conflictsWith(b) || b.conflictsWith(a);
    }
}
