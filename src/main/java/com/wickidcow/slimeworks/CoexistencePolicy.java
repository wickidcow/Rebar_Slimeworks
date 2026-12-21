package com.wickidcow.slimeworks;

import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Pure, single-world routing. A loaded Legacy plugin never implies consent. */
record CoexistencePolicy(String name, UUID id) {
    CoexistencePolicy {
        if (name == null || name.isBlank() || !name.equals(name.strip()) || id == null)
            throw new IllegalArgumentException("Set the exact coexistence world name and UUID");
    }

    boolean admits(String worldName, UUID worldId, boolean permitted, Predicate<UUID> released) {
        return permitted && name.equals(worldName) && id.equals(worldId) && released.test(worldId);
    }

    // A receipt is saved with the player, never with an item. It only authorizes a checked exit.
    String receipt(UUID player, String group) {
        return "v1/" + id + "/" + player + "/" + group;
    }

    boolean canExit(UUID player, UUID currentWorld, String worldName, String currentGroup,
                    String liveGroup, String savedReceipt) {
        return id.equals(currentWorld) && name.equals(worldName) && currentGroup != null && !currentGroup.isBlank()
                && (liveGroup == null || currentGroup.equals(liveGroup))
                && receipt(player, currentGroup).equals(savedReceipt);
    }

    boolean loginReplay(String from, String to, String restoredName, UUID restoredId) {
        if (from == null || from.isBlank() || !restoredName.equals(to) || from.equals(to)) return false;
        if (name.equals(to)) return id.equals(restoredId);
        return name.equals(from) && !id.equals(restoredId) && !name.equalsIgnoreCase(to);
    }

    static boolean isolated(String world, String group, Set<?> configured, Set<?> applicable,
                            Set<?> shares, Set<?> required) {
        return !group.isBlank() && !"default".equalsIgnoreCase(group)
                && configured.equals(Set.of(world)) && applicable.equals(Set.of(world))
                && required.size() == 4 && shares.containsAll(required);
    }

    static final GridPattern GOLD_PAN = new GridPattern(
            "minecraft:stone", "minecraft:bowl", "minecraft:stone",
            "minecraft:stone", "minecraft:stone", "minecraft:stone",
            null, null, null
    );

    static CraftingTransaction.Status preview(CraftingTransaction.Slot[] slots) {
        return CraftingTransaction.plan(GOLD_PAN, slots, 1, 1, 0).status();
    }
}
