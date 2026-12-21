package com.wickidcow.slimeworks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Native Slimeworks Smeltery: converts one authentic Dust into its matching
 * Ingot, a complete alloy, refined gold or Raw Carbonado through the same bounded processor.
 *
 * Top fence: Nether Brick Fence directly above Dispenser.
 * Dispenser has Nether Bricks on both E/W sides OR on both N/S sides,
 * with normal fire below. Right-click fence to process one dust.
 *
 * Does not generate free ingredients or consume output capacity on failure.
 * Burning out the fire randomly is a separate later parity milestone.
 */
public final class SmelteryListener implements Listener {
    // Private snapshots are built once, never returned or mutated by processing.
    private record DustRecipe(ItemStack input, ItemStack output) {}
    private final List<DustRecipe> recipes;
    // firstMaterial is a necessary but never sufficient condition. Only the
    // existing full PDC/quantity matcher may authorize an actual craft.
    record AlloyRecipe(Material firstMaterial,
                               List<SingleInputMachine.Requirement> ingredients, ItemStack output) {}
    private final List<AlloyRecipe> alloys;
    List<AlloyRecipe> alloys() { return alloys; }
    private final OutputChestSupport outputChests;
    private final Logger logger;

    public SmelteryListener(SlimeworksItems items, OutputChestSupport outputChests, Logger logger) {
        Objects.requireNonNull(items);
        this.recipes = MetalResource.all().stream()
                .map(metal -> new DustRecipe(items.dust(metal), items.ingot(metal)))
                .toList();
        // Preserve existing recipe priority, including Damascus before Steel.
        // Complete alloy/crystal recipes precede gold refinement and single dusts.
        List<AlloyRecipe> candidates = new ArrayList<>(List.of(
                alloy(items.solder(), items.dust(MetalResource.LEAD),
                        items.dust(MetalResource.TIN), items.ingot(MetalResource.LEAD)),
                alloy(items.bronze(), items.dust(MetalResource.COPPER),
                        items.dust(MetalResource.TIN), items.ingot(MetalResource.COPPER)),
                alloy(items.brass(), items.dust(MetalResource.COPPER),
                        items.dust(MetalResource.ZINC), items.ingot(MetalResource.COPPER)),
                alloy(items.duralumin(), items.dust(MetalResource.ALUMINUM),
                        items.dust(MetalResource.COPPER), items.ingot(MetalResource.ALUMINUM)),
                alloy(items.billon(), items.dust(MetalResource.SILVER),
                        items.dust(MetalResource.COPPER), items.ingot(MetalResource.SILVER)),
                alloy(items.aluminumBrass(), items.dust(MetalResource.ALUMINUM),
                        items.brass(), items.ingot(MetalResource.ALUMINUM)),
                alloy(items.aluminumBronze(), items.dust(MetalResource.ALUMINUM),
                        items.bronze(), items.ingot(MetalResource.ALUMINUM)),
                alloy(items.corinthianBronze(), items.dust(MetalResource.SILVER),
                        items.dust(MetalResource.GOLD), items.dust(MetalResource.COPPER), items.bronze()),
                // Damascus contains every Steel ingredient: try the more specific
                // recipe first, or basic Steel would consume its inputs indefinitely.
                alloy(items.damascusSteel(), items.steel(), items.dust(MetalResource.IRON),
                        items.carbon(), items.ingot(MetalResource.IRON)),
                alloy(items.steel(), items.dust(MetalResource.IRON), items.carbon(),
                        items.ingot(MetalResource.IRON)),
                alloy(items.rawCarbonado(), items.syntheticDiamond(), items.carbonChunk(),
                        ItemStack.of(Material.GLASS_PANE)),
                alloy(items.hardenedMetal(), items.damascusSteel(), items.duralumin(),
                        items.compressedCarbon(), items.aluminumBronze()),
                alloy(items.reinforcedAlloy(), items.damascusSteel(), items.hardenedMetal(),
                        items.corinthianBronze(), items.solder(), items.billon(), items.gold(24))));
        // Shared catalog: all earlier complete recipes retain their priority.
        // Additional recipes run before gold refining or individual dust smelting.
        for (SupplementalSmelteryRecipes.Recipe recipe : SupplementalSmelteryRecipes.catalog(items)) {
            candidates.add(alloy(recipe.output(), recipe.inputs().toArray(ItemStack[]::new)));
        }
        for (int carat = 4; carat < 24; carat += 2) {
            candidates.add(alloy(items.gold(carat + 2), items.gold(carat), items.dust(MetalResource.GOLD)));
        }
        this.alloys = List.copyOf(candidates);
        this.outputChests = outputChests;
        this.logger = Objects.requireNonNull(logger);
    }

    private static AlloyRecipe alloy(ItemStack output, ItemStack... inputs) {
        if (inputs.length == 0 || inputs[0] == null || inputs[0].getType().isAir())
            throw new IllegalArgumentException("Alloy recipe must have a first ingredient");
        // The first ingredient's material must appear somewhere in the grid
        // for any match, regardless of physical slot or the presence of other
        // ingredients. This prefilter does not reorder competing recipes.
        return new AlloyRecipe(inputs[0].getType(), java.util.Arrays.stream(inputs)
                .map(input -> new SingleInputMachine.Requirement(
                        candidate -> candidate.getType() == input.getType() && input.isSimilar(candidate), 1))
                .toList(), output);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!org.bukkit.Bukkit.isPrimaryThread() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        // Denied interactions must not inspect multiblock supports.
        if (event.useInteractedBlock() == Event.Result.DENY ||
                event.useItemInHand() == Event.Result.DENY) return;
        Block fence = event.getClickedBlock();
        if (!hasStructure(fence)) return;
        Player player = event.getPlayer();
        event.setCancelled(true);
        if (!player.hasPermission("slimeworks.smeltery.use")) {
            player.sendActionBar(Component.text("Slimeworks: no Smeltery permission", NamedTextColor.RED));
            return;
        }
        SingleInputMachine.Status status = smelt(fence);
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Smeltery: one item produced";
            case INPUT_MISSING -> "Load an authentic dust or complete Smeltery recipe";
            case OUTPUT_BLOCKED -> "Smeltery output is full; no ingredients consumed";
            case CHANGED -> "Smeltery inventory changed; retry";
            case INVALID_INVENTORY -> "Smeltery needs fence, Dispenser, Nether Bricks and fire";
            case COMMIT_FAILED -> "Smeltery commit failed; inspect inventory";
        }, status == SingleInputMachine.Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    public SingleInputMachine.Status smelt(Block fence) {
        if (!hasStructure(fence)) return SingleInputMachine.Status.INVALID_INVENTORY;
        Block dispenserBlock = fence.getRelative(BlockFace.DOWN);
        if (!(dispenserBlock.getState() instanceof Dispenser dispenser)) {
            return SingleInputMachine.Status.INVALID_INVENTORY;
        }
        // Reject reserved powered tiles before cloning nine slots or walking
        // recipes. Reuse the Dispenser BlockState already read by this method.
        if (PoweredMachineLifecycleGuard.inspectState(dispenser) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY)
            return SingleInputMachine.Status.INVALID_INVENTORY;
        // A complete alloy takes priority. A missing ingredient leaves the
        // inventory unchanged; normal dust smelting then remains available.
        // A blocked complete alloy never falls back to consuming its dusts.
        // A single read-only inventory view rejects incomplete candidates
        // without repeatedly cloning item metadata or resolving block states.
        // The selected recipe still receives full transaction validation.
        ItemStack[] contents = dispenser.getInventory().getContents();
        // Building one bounded nine-slot material set is cheaper than running
        // the full PDC/quantity matcher on alloys whose first ingredient
        // material is absent. Preserve catalog order and every full matcher.
        EnumSet<Material> present = EnumSet.noneOf(Material.class);
        for (ItemStack stack : contents)
            if (stack != null && !stack.getType().isAir()) present.add(stack.getType());
        for (AlloyRecipe recipe : alloys) {
            if (!present.contains(recipe.firstMaterial()) ||
                    !SingleInputMachine.hasIngredients(contents, recipe.ingredients())) continue;
            SingleInputMachine.Status status = SingleInputMachine.processIngredients(
                    dispenserBlock, recipe.ingredients(), recipe.output(), outputChests, logger);
            return status == SingleInputMachine.Status.INPUT_MISSING
                    ? SingleInputMachine.Status.CHANGED : status;
        }
        // A mixed-input dispenser deterministically processes the first
        // matching authentic dust stack in slot order.
        for (ItemStack entry : contents) {
            if (entry == null || entry.getType().isAir()) continue;
            for (DustRecipe recipe : recipes) {
                // Cheap material check first; full metadata/PDC similarity is
                // still required. Do not clone all nine templates per slot.
                if (entry.getType() == recipe.input().getType() && entry.isSimilar(recipe.input())) {
                    return SingleInputMachine.process(dispenserBlock,
                            item -> item.isSimilar(recipe.input()),
                            recipe.output().clone(), outputChests, logger);
                }
            }
        }
        return SingleInputMachine.Status.INPUT_MISSING;
    }

    public static boolean hasStructure(Block fence) {
        if (!SingleInputMachine.available(fence) || fence.getType() != Material.NETHER_BRICK_FENCE) return false;
        Block dispenser = fence.getRelative(BlockFace.DOWN);
        if (dispenser.getType() != Material.DISPENSER) return false;
        if (dispenser.getRelative(BlockFace.DOWN).getType() != Material.FIRE) return false;
        return (isNetherBricks(dispenser.getRelative(BlockFace.EAST)) &&
                isNetherBricks(dispenser.getRelative(BlockFace.WEST))) ||
               (isNetherBricks(dispenser.getRelative(BlockFace.NORTH)) &&
                isNetherBricks(dispenser.getRelative(BlockFace.SOUTH)));
    }

    /** Called only for an admitted dispenser below a valid fence. */
    static boolean couldHaveSupports(Block dispenser) {
        return dispenser.getRelative(BlockFace.DOWN).getType() == Material.FIRE &&
                SingleInputMachine.couldHaveSupportPair(dispenser, Material.NETHER_BRICKS);
    }

    private static boolean isNetherBricks(Block block) {
        // Horizontal supports can cross a chunk boundary. Do not access a
        // block's material in an unloaded neighbor chunk during a click.
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                && block.getType() == Material.NETHER_BRICKS;
    }
}
