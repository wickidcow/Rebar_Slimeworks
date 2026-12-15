package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.SingleInputMachine;
import com.wickidcow.slimeworks.SlimeworksItems;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/**
 * Native Paper test of live manual-machine exclusion for any Dispenser with
 * powered ownership evidence, including foreign/future marker types.
 * Test blocks are disposable and no powered machine is made playable.
 */
final class PoweredManualIsolationNativeChecks {
    private static final NamespacedKey CLAIM =
            new NamespacedKey("slimeworks", "powered_intake_claim_v1");
    private static final NamespacedKey INSTALLATION =
            new NamespacedKey("slimeworks", "powered_installation_v1");

    private PoweredManualIsolationNativeChecks() {}

    static void verify(World world, SlimeworksItems items, Block claimed, Logger logger) {
        require(claimed.getType() == Material.DISPENSER,
                "Ownership source was replaced before manual isolation");
        ItemStack[] protectedBefore = copy(((Dispenser) claimed.getState()).getInventory().getContents());
        var pdc = ((Dispenser) claimed.getState()).getPersistentDataContainer();
        require(pdc.has(INSTALLATION) && pdc.has(CLAIM),
                "Expected saved installation and work claim evidence");
        byte[] saved = pdc.get(CLAIM, PersistentDataType.BYTE_ARRAY);

        var enhanced = new EnhancedCraftingListener(items, logger);
        var top = claimed.getRelative(BlockFace.UP);
        var magicTable = claimed.getRelative(BlockFace.EAST);
        var shelf = magicTable.getRelative(BlockFace.EAST);
        require(top.getType().isAir() && magicTable.getType().isAir() &&
                shelf.getType().isAir(),
                "Manual isolation fixture must not replace other blocks");
        top.setType(Material.CRAFTING_TABLE, false);
        magicTable.setType(Material.CRAFTING_TABLE, false);
        shelf.setType(Material.BOOKSHELF, false);
        try {
            require(SingleInputMachine.process(claimed, stack -> true,
                    ItemStack.of(Material.DIAMOND), null, logger)
                            == SingleInputMachine.Status.INVALID_INVENTORY,
                    "Ordinary machine consumed a powered-owned Dispenser");
            require(enhanced.craft(top) == EnhancedCraftingListener.Outcome.INVALID_STRUCTURE,
                    "Enhanced Crafting Table accessed reserved source");
            require(EnhancedCraftingListener.findMagicDispenser(magicTable) == null &&
                    enhanced.craftMagic(magicTable) == EnhancedCraftingListener.Outcome.INVALID_STRUCTURE,
                    "Magic Workbench accessed reserved source");
            require(Arrays.equals(protectedBefore,
                    ((Dispenser) claimed.getState()).getInventory().getContents()) &&
                    Arrays.equals(saved, ((Dispenser) claimed.getState())
                            .getPersistentDataContainer().get(CLAIM, PersistentDataType.BYTE_ARRAY)),
                    "Manual station changed reserved inputs or ownership evidence");
        } finally {
            top.setType(Material.AIR, false);
            magicTable.setType(Material.AIR, false);
            shelf.setType(Material.AIR, false);
        }

        // A genuine Armor Forge orientation must not bypass the shared source
        // gate even when the PDC marker has an unknown primitive type.
        Block forgeSource = world.getBlockAt(98, world.getMaxHeight() - 25, 134);
        Block forgeTop = forgeSource.getRelative(BlockFace.UP);
        Block late = world.getBlockAt(98, world.getMaxHeight() - 25, 135);
        require(forgeSource.getType().isAir() && forgeTop.getType().isAir() &&
                late.getType().isAir(), "Manual isolation negative fixture would overwrite blocks");
        forgeSource.setType(Material.DISPENSER, false);
        var facing = (Directional) forgeSource.getBlockData();
        facing.setFacing(BlockFace.UP);
        forgeSource.setBlockData(facing, false);
        forgeTop.setType(Material.ANVIL, false);
        late.setType(Material.DISPENSER, false);
        try {
            var forgedTile = (Dispenser) forgeSource.getState();
            forgedTile.getPersistentDataContainer().set(CLAIM,
                    PersistentDataType.STRING, "unknown-future-claim");
            require(forgedTile.update(false, false), "Failed to stage unknown future claim");
            require(EnhancedCraftingListener.hasArmorForgeStructure(forgeTop),
                    "Armor Forge physical shape was not valid");
            require(enhanced.forge(forgeTop) == EnhancedCraftingListener.Outcome.INVALID_STRUCTURE,
                    "Armor Forge accepted a reserved/future-schema tile");
            require("unknown-future-claim".equals(((Dispenser) forgeSource.getState())
                            .getPersistentDataContainer().get(CLAIM, PersistentDataType.STRING)),
                    "Armor Forge changed or erased foreign ownership evidence");

            // The random-outcome callback runs after source preflight. If a
            // synchronous plugin claims this tile during the callback, the
            // late commit gate MUST refuse before any inventory debit/credit.
            var storage = ((Dispenser) late.getState()).getInventory();
            storage.setItem(0, ItemStack.of(Material.STONE, 2));
            ItemStack[] before = copy(storage.getContents());
            var status = SingleInputMachine.processRandom(late,
                    stack -> stack != null && stack.getType() == Material.STONE,
                    List.of(ItemStack.of(Material.DIAMOND)), () -> {
                        var tile = (Dispenser) late.getState();
                        tile.getPersistentDataContainer().set(INSTALLATION,
                                PersistentDataType.INTEGER, 5);
                        require(tile.update(false, false),
                                "Failed to stage a late malformed installation marker");
                        return 0;
                    }, null, logger);
            require(status == SingleInputMachine.Status.CHANGED &&
                    Arrays.equals(before, ((Dispenser) late.getState()).getInventory().getContents()) &&
                    Integer.valueOf(5).equals(((Dispenser) late.getState())
                            .getPersistentDataContainer().get(INSTALLATION, PersistentDataType.INTEGER)),
                    "Late powered ownership during manual roll was consumed or overwritten");
        } finally {
            ((Dispenser) late.getState()).getInventory().clear();
            forgeTop.setType(Material.AIR, false);
            forgeSource.setType(Material.AIR, false);
            late.setType(Material.AIR, false);
        }
        logger.info("SLIMEWORKS_NATIVE_POWERED_MANUAL_ISOLATION_PASS (manual, Enhanced, Magic, Armor Forge, late marker)");
    }

    private static ItemStack[] copy(ItemStack[] contents) {
        return Arrays.stream(contents).map(stack -> stack == null ? null : stack.clone())
                .toArray(ItemStack[]::new);
    }

    private static void require(boolean okay, String message) {
        if (!okay) throw new AssertionError(message);
    }
}
