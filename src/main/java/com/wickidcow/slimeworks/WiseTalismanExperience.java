package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerExpChangeEvent;

/**
 * Unregistered Wise Talisman preflight. Changes only a single native XP
 * proposal, never the player's balance or the orb itself. An eventual
 * listener must independently authorize possession/research and make at
 * most one plan per event, before calling apply with its one chance roll.
 */
public final class WiseTalismanExperience {
    public static final int CHANCE = 20;
    private static final int MAX_INPUT = 1024;
    private WiseTalismanExperience() {}

    private record Snapshot(Player player, World world, ExperienceOrb orb,
                            ExperienceOrb.SpawnReason reason, int amount, int balance, int orbAmount) {}

    public static final class Plan {
        private final PlayerExpChangeEvent event;
        private final Snapshot snapshot;
        private boolean attempted;

        private Plan(PlayerExpChangeEvent event, Snapshot snapshot) {
            this.event=event;
            this.snapshot=snapshot;
        }
    }

    public static Plan plan(PlayerExpChangeEvent event) {
        if (!Bukkit.isPrimaryThread() || event==null) return null;
        var snapshot=snapshot(event);
        return snapshot==null?null:new Plan(event,snapshot);
    }

    /** Recheck after external admission callbacks, without spending a roll. */
    public static boolean isCurrent(Plan plan) {
        return Bukkit.isPrimaryThread() && plan!=null && !plan.attempted && current(plan);
    }

    private static boolean current(Plan plan) {
        var before=plan.snapshot;
        var now=snapshot(plan.event);
        return now!=null && before.player()==now.player() && before.world()==now.world() &&
                before.orb()==now.orb() && before.reason()==now.reason() &&
                before.amount()==now.amount() && before.balance()==now.balance() &&
                before.orbAmount()==now.orbAmount();
    }

    /** One attempt, including a missed roll or a stale proposal. */
    public static boolean apply(Plan plan,int roll) {
        if (!Bukkit.isPrimaryThread() || plan==null || plan.attempted) return false;
        plan.attempted=true;
        if (roll<0 || roll>=CHANCE) return false;
        var before=plan.snapshot;
        if (!current(plan)) return false;
        // Bounded amount, verified current balance and exact source. No
        // separate XP grant, no recursion through giveExp, no orb edits.
        plan.event.setAmount(before.amount()*2);
        return plan.event.getAmount()==before.amount()*2;
    }

    private static Snapshot snapshot(PlayerExpChangeEvent event) {
        int amount=event.getAmount();
        if (amount<=0 || amount>MAX_INPUT || !(event.getSource() instanceof ExperienceOrb orb)) return null;
        var player=event.getPlayer();
        if (!player.isOnline() || player.isDead() ||
                (player.getGameMode()!=GameMode.SURVIVAL && player.getGameMode()!=GameMode.ADVENTURE)) return null;
        var world=player.getWorld();
        var reason=orb.getSpawnReason();
        if (orb.getWorld()!=world || !orb.isValid() || !natural(reason) ||
                !player.getUniqueId().equals(orb.getTriggerEntityId()) ||
                orb.getCount()!=1) return null;
        int orbAmount=orb.getExperience();
        if (orbAmount<amount) return null;
        int balance=player.calculateTotalExperiencePoints();
        // Check before addition as well as before doubling. A conservative
        // refusal is preferable to overflowing a native experience balance.
        if (balance<0 || (long)balance+2L*amount>Integer.MAX_VALUE) return null;
        return new Snapshot(player,world,orb,reason,amount,balance,orbAmount);
    }

    private static boolean natural(ExperienceOrb.SpawnReason reason) {
        if (reason==null) return false;
        return switch (reason) {
            case BLOCK_BREAK, ENTITY_DEATH, BREED, FISHING, FURNACE, VILLAGER_TRADE -> true;
            default -> false;
        };
    }
}
