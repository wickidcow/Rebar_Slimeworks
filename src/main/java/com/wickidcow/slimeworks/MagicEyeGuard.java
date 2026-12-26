package com.wickidcow.slimeworks;

import io.github.pylonmc.rebar.item.RebarItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/** Keep the mapped component from falling back to vanilla eye behavior. */
public final class MagicEyeGuard implements Listener {
    public static final NamespacedKey ID=new NamespacedKey("slimeworks","magic_eye_of_ender");
    public static boolean isEye(ItemStack item) {
        return item!=null && item.getType()==Material.ENDER_EYE &&
                (RebarItem.isRebarItem(item,ID) || Key.key(ID.toString()).equals(item.getData(DataComponentTypes.ITEM_MODEL)));
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onUse(PlayerInteractEvent event) {
        if((event.getAction()==Action.RIGHT_CLICK_AIR || event.getAction()==Action.RIGHT_CLICK_BLOCK) &&
                isEye(event.getItem())) {
            event.setUseItemInHand(Event.Result.DENY);
            event.setUseInteractedBlock(Event.Result.DENY);
        }
    }
}
