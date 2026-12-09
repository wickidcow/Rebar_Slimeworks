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
import org.bukkit.block.BrewingStand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BrewingStartEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.block.Orientation;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import com.wickidcow.slimeworks.JuiceRecipes;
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
                    staged.brewing.verify();
                    staged.crafters.verify();
                    harness.getLogger().info("SLIMEWORKS_NATIVE_GOO_CRAFTER_PASS (real redstone control, cancelled native Goo craft, exact conservation)");
                    harness.getLogger().info("SLIMEWORKS_NATIVE_JUICER_BREW_PASS (real vanilla brew, mixed-batch refusal and ingredient conservation)");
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
        final BrewingProbe brewing;
        final CrafterProbe crafters;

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
            brewing = new BrewingProbe(owner, items, world.getBlockAt(x + 1, y + 6, z),
                    world.getBlockAt(x + 2, y + 6, z));
            crafters = new CrafterProbe(owner, items, world.getBlockAt(x, y + 8, z + 3),
                    world.getBlockAt(x + 3, y + 8, z + 3));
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
            brewing.stage();
            crafters.stage();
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
            crafters.cleanup();
            brewing.cleanup();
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

    /** Observe actual server-generated CrafterCraftEvents, not direct listener calls.
     * Two isolated real Crafters share the existing disposable ticking chunk.
     * A powered vanilla control is required so a missing redstone tick cannot
     * masquerade as successful protection. */
    public static final class CrafterProbe implements Listener {
        private final JavaPlugin owner;
        private final Block control, guarded;
        private final ItemStack goo;
        private int ordinaryCrafts, guardedAttempts;
        private boolean unexpected;

        CrafterProbe(JavaPlugin owner, SlimeworksItems items, Block control, Block guarded) {
            this.owner = owner;
            this.control = control;
            this.guarded = guarded;
            this.goo = items.strangeNetherGoo();
            goo.setAmount(2);
        }

        void stage() {
            Bukkit.getPluginManager().registerEvents(this, owner);
            prepare(control, ItemStack.of(Material.PURPLE_DYE, 2));
            prepare(guarded, goo);
            // Actual vanilla neighbor updates schedule the crafting tick.
            power(control).setType(Material.REDSTONE_BLOCK, true);
            power(guarded).setType(Material.REDSTONE_BLOCK, true);
        }

        private static Block sink(Block block) { return block.getRelative(BlockFace.NORTH); }
        private static Block power(Block block) { return block.getRelative(BlockFace.SOUTH); }

        private static void prepare(Block block, ItemStack dye) {
            power(block).setType(Material.AIR, false);
            sink(block).setType(Material.CHEST, false);
            Fixture.inventory(sink(block)).clear();
            block.setType(Material.CRAFTER, false);
            var data = (org.bukkit.block.data.type.Crafter) block.getBlockData();
            data.setOrientation(Orientation.NORTH_UP);
            data.setTriggered(false);
            data.setCrafting(false);
            block.setBlockData(data, false);
            var input = Fixture.inventory(block);
            input.clear();
            input.setItem(0, ItemStack.of(Material.WHITE_WOOL, 2));
            input.setItem(1, dye.clone());
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
        public void observe(CrafterCraftEvent event) {
            if (!event.getBlock().equals(control) && !event.getBlock().equals(guarded)) return;
            boolean isControl = event.getBlock().equals(control);
            var recipeKey = event.getRecipe().getKey();
            var result = event.getResult();
            // Cancellation and recipe identity are what matter for the protected
            // proposal: other listeners may change its proposed result even when
            // nothing is delivered. Test the actual destination separately.
            boolean expectedRecipe = org.bukkit.NamespacedKey.minecraft("dye_purple_wool").equals(recipeKey);
            boolean expectedResult = result.getType() == Material.PURPLE_WOOL && result.getAmount() == 1;
            owner.getLogger().info("SLIMEWORKS_NATIVE_GOO_CRAFTER_EVENT side=" +
                    (isControl ? "control" : "guarded") + " recipe=" + recipeKey +
                    " result=" + result.getType() + " amount=" + result.getAmount() +
                    " cancelled=" + event.isCancelled());
            if (!expectedRecipe) unexpected = true;
            if (isControl) {
                if (event.isCancelled() || !expectedResult) unexpected = true;
                if (!event.isCancelled()) ordinaryCrafts++;
            } else {
                if (!event.isCancelled()) unexpected = true;
                else guardedAttempts++;
            }
        }

        void verify() {
            Fixture.require(!unexpected && ordinaryCrafts == 1 && guardedAttempts == 1,
                    "Expected one actual vanilla craft and one cancelled Goo craft; observed "
                            + ordinaryCrafts + "/" + guardedAttempts + " unexpected=" + unexpected +
                            " (see SLIMEWORKS_NATIVE_GOO_CRAFTER_EVENT diagnostics)");
            var plain = Fixture.inventory(control);
            var protectedGrid = Fixture.inventory(guarded);
            Fixture.require(ItemStack.of(Material.WHITE_WOOL).equals(plain.getItem(0)) &&
                    ItemStack.of(Material.PURPLE_DYE).equals(plain.getItem(1)),
                    "Vanilla Crafter did not debit exactly one of each ingredient");
            Fixture.require(ItemStack.of(Material.WHITE_WOOL, 2).equals(protectedGrid.getItem(0)) &&
                    goo.equals(protectedGrid.getItem(1)),
                    "Cancelled Crafter altered authentic Goo or wool");
            for (int i = 2; i < 9; i++) {
                Fixture.require(plain.getItem(i) == null && protectedGrid.getItem(i) == null,
                        "Unexpected Crafter grid remainder");
            }
            int purpleWool = 0;
            for (ItemStack stack : Fixture.inventory(sink(control)).getContents()) {
                if (stack == null || stack.getType().isAir()) continue;
                Fixture.require(stack.isSimilar(ItemStack.of(Material.PURPLE_WOOL)),
                        "Unexpected vanilla Crafter output");
                purpleWool += stack.getAmount();
            }
            Fixture.require(purpleWool == 1 && Fixture.inventory(sink(guarded)).isEmpty(),
                    "Native Crafter output duplicated, lost, or bypassed Goo protection");
        }

        void cleanup() {
            HandlerList.unregisterAll(this);
            for (Block block : new Block[]{control, guarded}) {
                power(block).setType(Material.AIR, false);
                for (Block tile : new Block[]{block, sink(block)}) {
                    if (tile.getState() instanceof Container container)
                        container.getInventory().clear();
                    tile.setType(Material.AIR, false);
                }
            }
        }
    }

    /** Actual ticking brewing stands, sharing the existing disposable forced chunk.
     * Only these two fixture coordinates get a shortened brew duration; production
     * listeners and ordinary world timing are never modified. */
    public static final class BrewingProbe implements Listener {
        private final JavaPlugin owner;
        private final Block control, protectedStand;
        private final ItemStack juice;
        private int controlCompleted, protectedCancelled;
        private boolean unexpectedResult;

        BrewingProbe(JavaPlugin owner, SlimeworksItems items, Block control, Block protectedStand) {
            this.owner = owner;
            this.control = control;
            this.protectedStand = protectedStand;
            this.juice = items.juice(JuiceRecipes.APPLE);
        }

        void stage() {
            Bukkit.getPluginManager().registerEvents(this, owner);
            prepare(control, false);
            prepare(protectedStand, true);
        }

        private void prepare(Block block, boolean withJuice) {
            block.setType(Material.BREWING_STAND, false);
            BrewingStand stand = (BrewingStand) block.getState();
            var snapshot = stand.getSnapshotInventory();
            snapshot.clear();
            // The WATER + nether wart combination is brewable regardless of
            // whether the other slot's native food carrier can itself be brewed.
            snapshot.setItem(0, potion(PotionType.WATER));
            if (withJuice) snapshot.setItem(2, juice.clone());
            snapshot.setIngredient(ItemStack.of(Material.NETHER_WART));
            stand.setFuelLevel(1);
            Fixture.require(stand.update(false, false), "Cannot stage actual brewing stand");
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void shortenFixtureOnly(BrewingStartEvent event) {
            if (!event.getBlock().equals(control) && !event.getBlock().equals(protectedStand)) return;
            event.setBrewingTime(5);
            event.setRecipeBrewTime(5);
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
        public void observeCompletion(BrewEvent event) {
            if (event.getBlock().equals(control)) {
                if (event.isCancelled()) unexpectedResult = true;
                else controlCompleted++;
            } else if (event.getBlock().equals(protectedStand)) {
                if (event.isCancelled()) protectedCancelled++;
                else unexpectedResult = true;
            }
        }

        void verify() {
            Fixture.require(!unexpectedResult && controlCompleted == 1 && protectedCancelled == 1,
                    "Expected one actual uncancelled control brew and one cancelled mixed brew; observed "
                            + controlCompleted + "/" + protectedCancelled);
            var ordinary = ((BrewingStand) control.getState()).getInventory();
            var guarded = ((BrewingStand) protectedStand.getState()).getInventory();
            Fixture.require(potion(PotionType.AWKWARD).equals(ordinary.getItem(0)) &&
                    empty(ordinary.getIngredient()), "Vanilla control did not actually brew");
            Fixture.require(potion(PotionType.WATER).equals(guarded.getItem(0)) &&
                    empty(guarded.getItem(1)) && juice.equals(guarded.getItem(2)) &&
                    ItemStack.of(Material.NETHER_WART).equals(guarded.getIngredient()),
                    "Cancelled mixed brew altered bottles, native juice or ingredient");
            // Fuel was spent when brewing started; completion cancellation
            // does not imply that vanilla refunds that fuel.
        }

        private static boolean empty(ItemStack stack) {
            return stack == null || stack.getType().isAir();
        }

        private static ItemStack potion(PotionType type) {
            ItemStack result = ItemStack.of(Material.POTION);
            result.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(type));
            return result;
        }

        void cleanup() {
            HandlerList.unregisterAll(this);
            for (Block block : new Block[]{control, protectedStand}) {
                if (block.getState() instanceof BrewingStand stand) {
                    stand.getInventory().clear();
                    block.setType(Material.AIR, false);
                }
            }
        }
    }

}
