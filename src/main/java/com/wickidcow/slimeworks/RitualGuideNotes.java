package com.wickidcow.slimeworks;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Shared, server-independent instruction text for bounded Ancient Altar recipe lore. */
public final class RitualGuideNotes {
    private RitualGuideNotes() {}

    public static List<String> forRecipe(String recipeId, int yield) {
        Objects.requireNonNull(recipeId, "recipeId");
        if (yield < 1) throw new IllegalArgumentException("Ritual yield must be positive");
        var notes = new ArrayList<>(List.of(
                "Build the native altar and eight pedestals as shown in the station diagram",
                "Cardinals: two blocks from center; diagonals: one block each axis",
                "Load only slot 1 of each pedestal by hand; leave the other eight empty",
                "Preserve the clockwise ring order; start at any pedestal",
                "Hold the center ingredient in your main hand and right-click the altar",
                "Consumes all nine ingredients; produces " + yield,
                "Result enters player storage; full storage blocks without debit"));
        switch (recipeId) {
            case "ritual_ancient_rune_soulbound" -> {
                notes.add("Hold one durable equipment item in main hand and this rune in offhand");
                notes.add("Sneak + Swap Hands (F by default); one rune protects that item on death");
                notes.add("Vanishing-cursed or already-bound items are rejected; protection follows the item");
            }
            case "ritual_staff_elemental_storm" -> {
                notes.add("Eight uses; main-hand right-click when allowed, aim at a hostile near a solid face within 24 blocks");
                notes.add("One hostile, nominal 5 health points of native damage; electric sparks, no lightning entity");
                notes.add("Requires explicit permission, Rebar research and one live area/victim protection provider");
                notes.add("No PvP, passive targets or vanilla recharge; native damage cancellation can still spend a charge");
            }
            case "ritual_ancient_rune_villagers" -> {
                notes.add("Main-hand right-click eligible employed adult villager; consumes one Rune on reset");
                notes.add("Requires explicit permission, Rebar research and exactly one live protection provider");
                notes.add("Cannot reset active traders, claimed/potential workstations, or managed NPCs");
            }
            case "ritual_ancient_rune_enchantment" -> {
                notes.add("Hold one durable equipment item in main hand and this rune in offhand");
                notes.add("Sneak + Swap Hands (F by default); one compatible enchantment gains a level");
                notes.add("No curses, treasure enchants, conflicts or over-level upgrades; no change means no debit");
            }
            case "ritual_synthetic_shulker_shell" -> {
                notes.add("Use as an ordinary Shulker Shell in vanilla crafting");
                notes.add("Two shells and a chest make one Shulker Box; natural and synthetic shells may be mixed");
            }
            case "ritual_elytra" -> {
                notes.add("Equip in the chest slot for ordinary Minecraft gliding");
                notes.add("Uses normal Elytra durability; no built-in enchantment or death protection");
            }
            case "ritual_infused_elytra" -> {
                notes.add("Requires an undamaged, unmodified Slimeworks Elytra as catalyst");
                notes.add("Comes with Mending I; native experience repairs durability");
                notes.add("Normal gliding; no built-in death protection");
            }
            case "ritual_soulbound_elytra" -> {
                notes.add("Requires a pristine Infused Elytra and an authentic Soulbound Rune");
                notes.add("Retains Mending I and the original Soulbound death-drop protection");
                notes.add("No extra item is created on death; native gliding and durability");
            }
            case "ritual_totem_of_undying" -> {
                notes.add("Requires an authentic Essence of Afterlife as the center catalyst");
                notes.add("Produces an ordinary Minecraft Totem of Undying; hold it in either hand");
                notes.add("Vanilla resurrection consumes the totem; no extra death protection");
            }
            case "ritual_trident" -> {
                notes.add("Requires two authentic Water Staves, two Magical Lump III and Reinforced Alloy");
                notes.add("Use a plain Nether Star catalyst and a pristine plain Diamond Sword");
                notes.add("Produces one ordinary Minecraft Trident; native combat and enchantments apply");
            }
            case "ritual_infernal_bonemeal" -> {
                notes.add("Right-click immature Nether Wart with this item in your main hand");
                notes.add("Consumes one meal for one growth stage; mature crops and denied growth cost nothing");
            }
            default -> {
                if (recipeId.startsWith("ritual_rainbow_")) {
                    if (recipeId.endsWith("_xmas"))
                        notes.add("Place to cycle through white, red and green; craftable year-round");
                    else if (recipeId.endsWith("_valentine"))
                        notes.add("Place to cycle through pink and magenta; craftable year-round");
                    else if (recipeId.endsWith("_halloween"))
                        notes.add("Place to cycle through orange and black; craftable year-round");
                    else notes.add("Place the native block to cycle through all sixteen colors");
                    notes.add("Animation is budgeted; large installations may update more slowly");
                    notes.add("Break the block to recover the native Rainbow item");
                } else notes.add("Magical crafting component");
            }
        }
        return List.copyOf(notes);
    }
}
