package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Dispenser;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

/** Persistent native ritual tiles and bounded click-only eight-inventory processing. */
public final class AncientAltarSupport implements Listener {
    private static final NamespacedKey MARKER = new NamespacedKey("slimeworks", "ritual_tile_schema");
    private static final NamespacedKey INSTALLATION = new NamespacedKey("slimeworks", "ritual_installation_v1");
    private static final NamespacedKey ALTAR_ITEM = new NamespacedKey("slimeworks", "ancient_altar");
    private static final NamespacedKey PEDESTAL_ITEM = new NamespacedKey("slimeworks", "ancient_pedestal");
    private static final int ALTAR = 1, PEDESTAL = 2;
    // Row-major positions in the recipe grid, excluding the central catalyst.
    private static final int[][] OFFSETS = {{-1,-1},{0,-2},{1,-1},{-2,0},{2,0},{-1,1},{0,2},{1,1}};
    private static final int[] CELLS = {0,1,2,3,5,6,7,8};

    private final ItemStack altarItem, pedestalItem;
    private final java.util.Map<Material, List<AncientAltarRecipes.Ritual>> recipes;
    private final Logger logger;

    public enum Status { CRAFTED, INVALID_STRUCTURE, INVALID_INVENTORY, INPUT_MISSING, OUTPUT_BLOCKED, CHANGED, COMMIT_FAILED }
    private record Debit(Block block, String installation, int limit, ItemStack[] before, ItemStack[] after) {}

    public AncientAltarSupport(SlimeworksItems items, Logger logger) {
        this(items, logger, false);
    }

    AncientAltarSupport(SlimeworksItems items, Logger logger, boolean isolated) {
        this.altarItem = items.ancientAltar();
        this.pedestalItem = items.ancientPedestal();
        var index = new java.util.EnumMap<Material, List<AncientAltarRecipes.Ritual>>(Material.class);
        for (var recipe : AncientAltarRecipes.catalog(items)) {
            if (isolated && java.util.Arrays.stream(RainbowFamily.values())
                    .anyMatch(family -> family.key().getKey().equals(recipe.id()))) continue;
            index.computeIfAbsent(recipe.catalystMaterial(), ignored -> new ArrayList<>()).add(recipe);
        }
        index.replaceAll((material, candidates) -> List.copyOf(candidates));
        this.recipes = java.util.Map.copyOf(index);
        this.logger = Objects.requireNonNull(logger);
    }

    private static boolean marked(BlockState state, Material material, int role) {
        if (!(state instanceof TileState tile) || state.getType() != material) return false;
        var pdc = tile.getPersistentDataContainer();
        // Unknown primitive types are not valid ritual roles.
        return pdc.has(MARKER, PersistentDataType.INTEGER)
                && Integer.valueOf(role).equals(pdc.get(MARKER, PersistentDataType.INTEGER));
    }
    public static boolean isPedestal(BlockState state) { return marked(state, Material.DISPENSER, PEDESTAL); }
    public static boolean isAltar(BlockState state) { return marked(state, Material.ENCHANTING_TABLE, ALTAR); }

    /**
     * Missing IDs are pre-existing native role-only tiles, not Slimefun
     * items. Keep them readable without silently rewriting saved blocks.
     * An empty string denotes malformed installation evidence.
     */
    private static String installation(BlockState state) {
        if (!(state instanceof TileState tile)) return "";
        var pdc = tile.getPersistentDataContainer();
        if (!pdc.has(INSTALLATION)) return null;
        if (!pdc.has(INSTALLATION, PersistentDataType.STRING)) return "";
        String value = pdc.get(INSTALLATION, PersistentDataType.STRING);
        if (value == null || value.length() != 36) return "";
        try {
            return java.util.UUID.fromString(value).toString().equals(value) ? value : "";
        } catch (IllegalArgumentException invalid) { return ""; }
    }

    private static boolean matchesAltar(Block block, String expectedInstallation) {
        if (!loaded(block) || PoweredMachineLifecycleGuard.inspect(block) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY) return false;
        BlockState state = block.getState();
        return isAltar(state) && Objects.equals(expectedInstallation, installation(state));
    }

    public boolean markPlacedBlock(Block block, ItemStack item) {
        // Reject unavailable blocks before inspecting material, PDC or items.
        if (!loaded(block) || PoweredMachineLifecycleGuard.inspect(block) !=
                PoweredMachineLifecycleGuard.Disposition.ORDINARY) return false;
        int role;
        if (block.getType() == Material.ENCHANTING_TABLE &&
                NativePlacementIdentity.matches(item, ALTAR_ITEM, altarItem)) role = ALTAR;
        else if (block.getType() == Material.DISPENSER &&
                NativePlacementIdentity.matches(item, PEDESTAL_ITEM, pedestalItem)) role = PEDESTAL;
        else return false;
        if (!(block.getState() instanceof TileState tile)) return false;
        var pdc = tile.getPersistentDataContainer();
        // Never replace an existing installation ID or silently backfill a
        // previously saved role-only tile. A stray ID is not a new tile.
        if (pdc.has(MARKER))
            return marked(tile, block.getType(), role) && !"".equals(installation(tile));
        if (pdc.has(INSTALLATION)) return false;
        String id = java.util.UUID.randomUUID().toString();
        pdc.set(MARKER, PersistentDataType.INTEGER, role);
        pdc.set(INSTALLATION, PersistentDataType.STRING, id);
        if (!tile.update(false, false)) return false;
        BlockState live = block.getState();
        return marked(live, block.getType(), role) && id.equals(installation(live));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (!event.canBuild() || event.isCancelled()) return;
        // Recognized but altered/old-schema items must not be consumed as
        // ordinary vanilla blocks. Never accept model/name alone as identity.
        if (!RebarItem.isRebarItem(item, ALTAR_ITEM) && !RebarItem.isRebarItem(item, PEDESTAL_ITEM)) return;
        if (!markPlacedBlock(event.getBlockPlaced(), item)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        ItemStack replacement = isAltar(event.getBlockState()) ? altarItem :
                isPedestal(event.getBlockState()) ? pedestalItem : null;
        if (replacement == null) return;
        for (var entity : event.getItems()) {
            ItemStack stack = entity.getItemStack();
            if (stack.getAmount() == 1 && stack.isSimilar(ItemStack.of(replacement.getType()))) {
                entity.setItemStack(replacement.clone());
                return; // replace a single actual drop; never spawn an extra one
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getBlock().getType() == Material.DISPENSER && isPedestal(event.getBlock().getState()))
            event.setCancelled(true);
    }

    /** Native ritual ingredients are manually placed; never force-load a tile. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (isPedestalInventory(event.getSource()) || isPedestalInventory(event.getDestination()))
            event.setCancelled(true);
    }

    private static boolean isPedestalInventory(Inventory inventory) {
        if (inventory.getType() != InventoryType.DISPENSER) return false;
        var location = inventory.getLocation();
        if (location == null || location.getWorld() == null ||
                !location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4))
            return false;
        Block block = location.getBlock();
        return block.getType() == Material.DISPENSER && isPedestal(block.getState());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block altar = event.getClickedBlock();
        if (!loaded(altar) || altar.getType() != Material.ENCHANTING_TABLE || !isAltar(altar.getState())) return;
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.hasPermission("slimeworks.ancientaltar.use") ||
                (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE)) return;
        Status status = ritual(altar, player.getInventory(), event.getItem());
        player.sendActionBar(Component.text(switch (status) {
            case CRAFTED -> "Ancient Altar: ritual completed. Check your inventory";
            case INVALID_STRUCTURE -> "Ancient Altar needs all eight native pedestals";
            case INVALID_INVENTORY -> "Ancient Altar: use only the first pedestal slot";
            case INPUT_MISSING -> "Ancient Altar: check the exact ingredient positions and catalyst in the guide";
            case OUTPUT_BLOCKED -> "Ancient Altar: your inventory is full";
            case CHANGED -> "Ancient Altar: inventory or structure changed; retry";
            case COMMIT_FAILED -> "Ancient Altar: commit failed; inspect ingredients";
        }, status == Status.CRAFTED ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    private static boolean loaded(Block block) {
        return block != null && Bukkit.isPrimaryThread() &&
                block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    /** Snapshot-only preflight; debit all eight pedestals, then credit the player. */
    public Status ritual(Block altar, PlayerInventory player, ItemStack expectedHand) {
        if (!Bukkit.isPrimaryThread()) return Status.INVALID_STRUCTURE;
        if (!ExternalInventoryCommit.tryEnter()) return Status.CHANGED;
        try {
            return executeRitual(altar, player, expectedHand);
        } finally {
            ExternalInventoryCommit.leave();
        }
    }

    private Status executeRitual(Block altar, PlayerInventory player, ItemStack expectedHand) {
        if (!loaded(altar)) return Status.INVALID_STRUCTURE;
        BlockState altarState = altar.getState();
        String altarInstallation = installation(altarState);
        if ("".equals(altarInstallation) || !matchesAltar(altar, altarInstallation))
            return Status.INVALID_STRUCTURE;
        if (expectedHand == null) return Status.INPUT_MISSING;
        var candidates = recipes.getOrDefault(expectedHand.getType(), List.of());
        if (candidates.stream().noneMatch(recipe -> recipe.matchesCatalyst(expectedHand))) return Status.INPUT_MISSING;
        int held = player.getHeldItemSlot(), limit = player.getMaxStackSize();
        ItemStack[] before = copy(player.getStorageContents());
        if (before.length != 36 || held < 0 || held > 8 || !valid(before, limit)) return Status.INVALID_INVENTORY;
        if (!Objects.equals(before[held], expectedHand)) return Status.CHANGED;
        // Snapshot the eight pedestals once regardless of candidate count.
        // Match full identity and position before choosing an output quantity.
        ItemStack[] observed = new ItemStack[9];
        observed[4] = before[held];
        var debits = new ArrayList<Debit>(8);
        for (int i = 0; i < OFFSETS.length; i++) {
            Block block = altar.getRelative(OFFSETS[i][0], 0, OFFSETS[i][1]);
            if (!loaded(block) || block.getType() != Material.DISPENSER ||
                    !PoweredMachineLifecycleGuard.permitsManualDispenser(block) ||
                    !(block.getState() instanceof Dispenser dispenser) || !isPedestal(dispenser))
                return Status.INVALID_STRUCTURE;
            String pedestalInstallation = installation(dispenser);
            if ("".equals(pedestalInstallation)) return Status.INVALID_STRUCTURE;
            Inventory inv = dispenser.getInventory();
            ItemStack[] old = copy(inv.getContents());
            int pedestalLimit = inv.getMaxStackSize();
            if (old.length != 9 || !valid(old, pedestalLimit)) return Status.INVALID_INVENTORY;
            for (int j = 1; j < old.length; j++) if (old[j] != null && !old[j].getType().isAir())
                return Status.INVALID_INVENTORY;
            if (WorldItems.blocked(altar.getWorld(), old)) return Status.OUTPUT_BLOCKED;
            if (old[0] == null || old[0].getType().isAir()) return Status.INPUT_MISSING;
            observed[CELLS[i]] = old[0];
            ItemStack[] next = copy(old);
            consume(next, 0);
            debits.add(new Debit(block, pedestalInstallation, pedestalLimit, old, next));
        }
        AncientAltarRecipes.Ritual selected = null;
        for (var candidate : candidates) {
            if (candidate.matches(observed)) {
                selected = candidate;
                break;
            }
        }
        if (selected == null) return Status.INPUT_MISSING;
        if (WorldItems.blocked(altar.getWorld(), expectedHand, selected.result())) return Status.OUTPUT_BLOCKED;
        ItemStack[] after = copy(before);
        consume(after, held);
        // Capacity is checked for the selected recipe only. Never fall through
        // to a cheaper ritual when a complete recipe cannot fit.
        if (!OutputChestSupport.insertResult(after, selected.result(), limit, true)) return Status.OUTPUT_BLOCKED;

        if (!matchesAltar(altar, altarInstallation) ||
                !matchesPlayerPlan(player, held, limit, before)) return Status.CHANGED;
        for (Debit debit : debits)
            if (!matchesPedestal(debit, debit.before())) return Status.CHANGED;

        // Count an attempted write even when its setter throws after mutation.
        int attempted = 0;
        boolean playerWriteAttempted = false;
        try {
            for (Debit debit : debits) {
                // Earlier setters may have synchronously changed a later source.
                Inventory live = matchingPedestal(debit, debit.before());
                if (live == null)
                    throw new IllegalStateException("Altar input changed before its debit");
                attempted++;
                live.setContents(copy(debit.after()));
                if (!matchesPedestal(debit, debit.after()))
                    throw new IllegalStateException("Pedestal debit not confirmed");
            }
            if (!matchesAltar(altar, altarInstallation) ||
                    !matchesPlayerPlan(player, held, limit, before))
                throw new IllegalStateException("Altar or player changed during ritual");
            for (Debit debit : debits)
                if (!matchesPedestal(debit, debit.after()))
                    throw new IllegalStateException("Pedestal changed during ritual");
            playerWriteAttempted = true;
            player.setStorageContents(copy(after));
            if (!matchesPlayerPlan(player, held, limit, after))
                throw new IllegalStateException("Player result or capacity not confirmed");
            // A setter may return normally while a synchronous callback edits
            // an already-debited source. A valid player credit alone does not
            // prove the entire ritual committed. Reuse the conservative
            // rollback path; never overwrite a divergent source.
            if (!matchesAltar(altar, altarInstallation))
                throw new IllegalStateException("Altar changed during player credit");
            for (Debit debit : debits)
                if (!matchesPedestal(debit, debit.after()))
                    throw new IllegalStateException("Pedestal changed during player credit");
            return Status.CRAFTED;
        } catch (RuntimeException failure) {
            logger.severe("SLIMEWORKS altar ritual commit failed at " + altar.getLocation() + ": " + failure);
            // Output already issued, a foreign player write, or an unreadable
            // destination is ambiguous: never refund potentially consumed
            // inputs into a world where the output may already exist.
            if ((playerWriteAttempted && !restorePlayer(player, before, after)) ||
                    (!playerWriteAttempted && !matchesPlayer(player, before))) {
                logger.severe("SLIMEWORKS RECONCILIATION REQUIRED: altar player state is ambiguous; " +
                        "pedestal refunds withheld to prevent duplication");
                return Status.COMMIT_FAILED;
            }

            // Inspect EVERY attempted pedestal before making any refund.
            // A third-party inventory edit or owner change means partial
            // recovery cannot safely infer ownership of the inputs; leave
            // every other debited pedestal unchanged for reconciliation.
            for (int i = 0; i < attempted; i++) {
                Debit debit = debits.get(i);
                if (!safeToRefund(debit)) {
                    logger.severe("SLIMEWORKS RECONCILIATION REQUIRED: unexpected pedestal state at " +
                            debit.block().getLocation() + "; all remaining refunds withheld");
                    return Status.COMMIT_FAILED;
                }
            }
            boolean restored = true;
            for (int i = attempted - 1; i >= 0; i--) {
                Debit debit = debits.get(i);
                if (!restore(debit)) {
                    logger.severe("SLIMEWORKS RECONCILIATION REQUIRED: pedestal rollback unconfirmed at " +
                            debit.block().getLocation());
                    restored = false;
                }
            }
            if (!restored) logger.severe("SLIMEWORKS RECONCILIATION REQUIRED: " +
                    "partial altar refund; preserve inventories and inspect receipts");
            return Status.COMMIT_FAILED;
        }
    }

    private static boolean matchesPlayerPlan(PlayerInventory player, int held, int limit, ItemStack[] expected) {
        return player.getHeldItemSlot() == held &&
                Arrays.equals(expected, player.getStorageContents()) &&
                player.getMaxStackSize() == limit;
    }

    private boolean matchesPlayer(PlayerInventory player, ItemStack[] expected) {
        try {
            return Arrays.equals(expected, player.getStorageContents());
        } catch (RuntimeException unknown) {
            logger.severe("Altar player inventory could not be inspected: " + unknown);
            return false;
        }
    }

    /**
     * A caller may only undo the specific output write it attempted; another
     * plugin's change, even in a different player storage slot, is not ours
     * to overwrite. A failed read is not permission to refund inputs.
     */
    private boolean restorePlayer(PlayerInventory player, ItemStack[] before, ItemStack[] after) {
        try {
            ItemStack[] live = player.getStorageContents();
            if (Arrays.equals(before, live)) return true;
            if (!Arrays.equals(after, live) || !valid(before, player.getMaxStackSize())) return false;
            player.setStorageContents(copy(before));
        } catch (RuntimeException failure) { logger.severe("Altar player rollback write failed: " + failure); }
        return matchesPlayer(player, before);
    }

    // Resolve the live physical inventory again, rather than trusting an
    // inventory wrapper retained before a block replacement or chunk reload.
    private static Inventory currentPedestal(Debit debit) {
        if (!loaded(debit.block()) ||
                !PoweredMachineLifecycleGuard.permitsManualDispenser(debit.block()) ||
                !(debit.block().getState() instanceof Dispenser dispenser) ||
                !isPedestal(dispenser) ||
                !Objects.equals(debit.installation(), installation(dispenser))) return null;
        return dispenser.getInventory();
    }

    private static Inventory matchingPedestal(Debit debit, ItemStack[] expected) {
        Inventory live = currentPedestal(debit);
        return live != null && Arrays.equals(expected, live.getContents()) &&
                live.getMaxStackSize() == debit.limit() ? live : null;
    }

    private static boolean matchesPedestal(Debit debit, ItemStack[] expected) {
        return matchingPedestal(debit, expected) != null;
    }

    private boolean safeToRefund(Debit debit) {
        try {
            Inventory live = currentPedestal(debit);
            if (live == null) return false;
            ItemStack[] current = live.getContents();
            return live.getMaxStackSize() == debit.limit() &&
                    (Arrays.equals(debit.before(), current) || Arrays.equals(debit.after(), current));
        } catch (RuntimeException unknown) {
            logger.severe("Altar pedestal inventory could not be inspected: " + unknown);
            return false;
        }
    }

    private boolean restore(Debit debit) {
        try {
            if (!safeToRefund(debit)) return false;
            if (matchesPedestal(debit, debit.before())) return true;
            // Re-resolve AGAIN immediately before writing; callback-driven
            // changes are not a license to reset a replacement inventory.
            Inventory live = matchingPedestal(debit, debit.after());
            if (live == null) return false;
            live.setContents(copy(debit.before()));
        } catch (RuntimeException failure) { logger.severe("Altar pedestal rollback write failed: " + failure); }
        try {
            return matchesPedestal(debit, debit.before());
        } catch (RuntimeException failure) { logger.severe("Altar pedestal rollback verification failed: " + failure); return false; }
    }

    private static void consume(ItemStack[] items, int i) {
        if (items[i].getAmount() == 1) items[i] = null;
        else items[i].setAmount(items[i].getAmount() - 1);
    }
    private static boolean valid(ItemStack[] contents, int limit) {
        if (limit <= 0) return false;
        for (ItemStack item : contents)
            if (item != null && !item.getType().isAir() &&
                    (item.getAmount() < 1 || item.getAmount() > Math.min(limit, item.getMaxStackSize()))) return false;
        return true;
    }
    private static ItemStack[] copy(ItemStack[] source) {
        return Arrays.stream(source).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }
}
