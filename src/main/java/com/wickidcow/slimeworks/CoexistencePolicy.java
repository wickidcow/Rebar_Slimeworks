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
