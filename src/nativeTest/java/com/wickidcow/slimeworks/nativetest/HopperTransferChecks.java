package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.EnhancedCraftingListener;
import com.wickidcow.slimeworks.AncientAltarSupport;
import com.wickidcow.slimeworks.SlimeworksItems;
import io.github.pylonmc.rebar.item.RebarItem;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.Directional;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Consumer;

/**
 * Isolated native CI probe: a force-loaded, disposable chunk lets a real vanilla
 * Hopper pull one crafted Slimeworks item from a dispenser into a Chest.
 * Production code DOES NOT keep any chunks loaded. Native ritual pedestals
 * reject automated ingress and egress; ordinary dispensers do not.
 *
 * Only checks one transfer, not concurrent connected players or arbitrary plugins.
 */
final class HopperTransferChecks {
    private HopperTransferChecks() {}

    static void schedule(JavaPlugin harness, SlimeworksItems items,
                         Runnable onPass, Consumer<Throwable> onFailure) {
        Fixture fixture = null;
        try {
            fixture = new Fixture(harness, items);
            fixture.stage();
            Fixture staged = fixture;
            Bukkit.getScheduler().runTaskLater(harness, () -> {
                try {
                    staged.verify();
                    harness.getLogger().info("SLIMEWORKS_NATIVE_HOPPER_PASS (one vanilla transfer)");
                    harness.getLogger().info("SLIMEWORKS_NATIVE_PEDESTAL_HOPPER_PASS (real hopper ingress and egress blocked)");
                    staged.cleanup();
                    onPass.run();
                } catch (Throwable failure) {
                    try {
                        staged.cleanup();
                    } catch (Throwable cleanupFailure) {
                        failure.addSuppressed(cleanupFailure);
                    }
                    onFailure.accept(failure);
                }
            }, 50L);
        } catch (Throwable failure) {
            if (fixture != null) {
                try { fixture.cleanup(); }
                catch (Throwable cleanupFailure) { failure.addSuppressed(cleanupFailure); }
            }
            onFailure.accept(failure);
        }
    }

    private static final class Fixture {
        final JavaPlugin owner;
        final SlimeworksItems items;
        final World world;
        final int x = 10, z = 10, chunkX = x >> 4, chunkZ = z >> 4;
        final boolean wasForced;
        final Block table;
        final Block dispenser;
        final Block hopper;
        final Block chest;
        final Block pedestal, inputHopper, outputHopper, pedestalSink;

        Fixture(JavaPlugin owner, SlimeworksItems items) {
            this.owner = owner;
            this.items = items;
            this.world = Bukkit.getWorlds().getFirst();
            this.wasForced = world.isChunkForceLoaded(chunkX, chunkZ);
            int y = world.getMinHeight() + 28;
            table = world.getBlockAt(x, y, z);
            dispenser = table.getRelative(BlockFace.DOWN);
            hopper = dispenser.getRelative(BlockFace.DOWN);
            chest = hopper.getRelative(BlockFace.DOWN);
            pedestal = world.getBlockAt(x + 4, y + 4, z);
            inputHopper = pedestal.getRelative(BlockFace.UP);
            outputHopper = pedestal.getRelative(BlockFace.DOWN);
            pedestalSink = outputHopper.getRelative(BlockFace.DOWN);
        }

        void stage() {
            if (!wasForced) {
                world.setChunkForceLoaded(chunkX, chunkZ, true);
            }
            table.setType(Material.CRAFTING_TABLE, false);
            dispenser.setType(Material.DISPENSER, false);
            Inventory input = inventory(dispenser);
            input.clear();
            for (int slot = 0; slot < 6; slot++) {
                input.setItem(slot, ItemStack.of(slot == 1 ? Material.BOWL : Material.STONE, 1));
            }
            EnhancedCraftingListener station = new EnhancedCraftingListener(items, owner.getLogger());
            require(station.craft(table) == EnhancedCraftingListener.Outcome.CRAFTED,
                    "Gold Pan recipe must craft before hopper extraction");
            require(station.craft(table) == EnhancedCraftingListener.Outcome.PATTERN_MISMATCH,
                    "Immediate repeated use must not craft a free second Gold Pan");

            chest.setType(Material.CHEST, false);
            hopper.setType(Material.HOPPER, false);
            // Avoid relying on default hopper facing.
            Directional facing = (Directional) hopper.getBlockData();
            facing.setFacing(BlockFace.DOWN);
            hopper.setBlockData(facing, false);
            require(count(input) == 1, "Exactly one genuine output must exist before transfer");

            pedestal.setType(Material.DISPENSER, false);
            require(new AncientAltarSupport(items, owner.getLogger()).markPlacedBlock(pedestal, items.ancientPedestal()),
                    "Could not mark hopper-test pedestal");
            ItemStack lump = items.lump(false, 1);
            lump.setAmount(3);
            inventory(pedestal).setItem(0, lump);
            pedestalSink.setType(Material.CHEST, false);
            for (Block block : new Block[]{inputHopper, outputHopper}) {
                block.setType(Material.HOPPER, false);
                Directional down = (Directional) block.getBlockData();
                down.setFacing(BlockFace.DOWN);
                block.setBlockData(down, false);
            }
            inventory(inputHopper).setItem(0, ItemStack.of(Material.STONE, 3));
        }

        void verify() {
            int insideDispenser = count(inventory(dispenser));
            int insideHopper = count(inventory(hopper));
            int insideChest = count(inventory(chest));
            require(insideDispenser + insideHopper + insideChest == 1,
                    "One hopper transfer must neither duplicate nor lose native output");
            require(insideChest == 1,
                    "A vanilla hopper must move the native Gold Pan into the receiving chest");
            ItemStack expected = items.lump(false, 1);
            expected.setAmount(3);
            Inventory ritual = inventory(pedestal);
            require(expected.equals(ritual.getItem(0)), "Hopper extracted or altered a pedestal ingredient");
            for (int i = 1; i < ritual.getSize(); i++)
                require(ritual.getItem(i) == null, "Hopper inserted into a pedestal");
            require(ItemStack.of(Material.STONE, 3).equals(inventory(inputHopper).getItem(0)),
                    "Hopper ingress lost source items");
            require(inventory(outputHopper).isEmpty() && inventory(pedestalSink).isEmpty(),
                    "Hopper egress duplicated or moved a native ingredient");
        }

        int count(Inventory inventory) {
            int sum = 0;
            for (ItemStack stack : inventory.getContents()) {
                if (stack == null || stack.getType().isAir()) continue;
                require(RebarItem.isRebarItem(stack, items.goldPanKey())
                                && stack.isSimilar(items.goldPan()),
                        "Hopper/dispenser/chest contained an unexpected or altered item");
                sum += stack.getAmount();
            }
            return sum;
        }

        void cleanup() {
            for (Block block : new Block[]{table, dispenser, hopper, chest, inputHopper, outputHopper, pedestal, pedestalSink}) {
                if (block.getState() instanceof Container container) {
                    container.getInventory().clear();
                }
                block.setType(Material.AIR, false);
            }
            if (!wasForced && world.isChunkForceLoaded(chunkX, chunkZ)) {
                world.setChunkForceLoaded(chunkX, chunkZ, false);
            }
        }

        private static Inventory inventory(Block block) {
            if (!(block.getState() instanceof Container container)) {
                throw new AssertionError("Expected real container block: " + block.getType());
            }
            return container.getInventory();
        }

        private static void require(boolean passed, String explanation) {
            if (!passed) throw new AssertionError(explanation);
        }
    }
}
