package com.wickidcow.slimeworks;

import org.bukkit.Bukkit;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;

import java.util.List;

/**
 * Conservative career-reset primitive for the future Villagers Rune.
 * Not an interaction listener or authorization decision. Callers must establish
 * player/entity protection and an item transaction before exposing gameplay.
 */
public final class VillagerCareerReset {
    private VillagerCareerReset() {}

    public enum Status {
        ELIGIBLE, RESET, INVALID_TARGET, WRONG_THREAD, CHILD, AI_DISABLED,
        ACTIVE_TRADER, JOB_SITE, CUSTOM_ENTITY, NITWIT, NO_PROFESSION
    }

    /** Read-only admission; never erase memories or open/generate trade offers. */
    public static Status inspect(Villager villager) {
        if (villager == null) return Status.INVALID_TARGET;
        if (!Bukkit.isOwnedByCurrentRegion(villager)) return Status.WRONG_THREAD;
        if (!villager.isValid() || villager.isDead()) return Status.INVALID_TARGET;
        if (!villager.isAdult()) return Status.CHILD;
        if (!villager.hasAI()) return Status.AI_DISABLED;
        if (villager.isTrading() || villager.getTrader() != null) return Status.ACTIVE_TRADER;
        // Memory deletion is not a supported way to release a POI reservation.
        if (villager.getMemory(MemoryKey.JOB_SITE) != null ||
                villager.getMemory(MemoryKey.POTENTIAL_JOB_SITE) != null) return Status.JOB_SITE;
        // Fail closed for common markers of managed entities; this is not a
        // universal NPC or claim detector. External authorization is still needed.
        if (villager.customName() != null ||
                !villager.getPersistentDataContainer().isEmpty() ||
                !villager.getScoreboardTags().isEmpty()) return Status.CUSTOM_ENTITY;
        if (villager.getProfession() == Villager.Profession.NITWIT) return Status.NITWIT;
        if (villager.getProfession() == Villager.Profession.NONE) return Status.NO_PROFESSION;
        return Status.ELIGIBLE;
    }

    /**
     * Recheck admission immediately before the public API reset. No world scans,
     * schedules, POI mutation, entity replacement or item debit. The individual
     * setters are not an atomic transaction; exceptions propagate to the caller.
     */
    public static Status reset(Villager villager) {
        Status admission = inspect(villager);
        if (admission != Status.ELIGIBLE) return admission;
        villager.setVillagerExperience(0);
        villager.setVillagerLevel(1);
        villager.setRestocksToday(0);
        villager.setProfession(Villager.Profession.NONE);
        villager.setRecipes(List.of());
        return Status.RESET;
    }
}
