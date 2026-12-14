package com.wickidcow.slimeworks;

import org.bukkit.NamespacedKey;

/** Future Infernal Expansion ownership, not playable items or asset allocations. */
public final class AddonTalismanReservations {
    private AddonTalismanReservations(){}
    // Source donor names are PIGLIN_TALISMAN and ENDER_PIGLIN_TALISMAN.
    // The reviewed donor model mapping is zero for both. Do not invent CMDs
    // or register an item until textures and addon progression are admitted.
    public static final TalismanAdmission.Spec INFERNAL_PIGLIN=new TalismanAdmission.Spec(
            new NamespacedKey("slimeworks","piglin_talisman"),
            new NamespacedKey("slimeworks","ender_piglin_talisman"),
            "slimeworks.talismans.piglin.use",100);
}
