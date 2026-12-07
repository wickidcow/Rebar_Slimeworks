package com.wickidcow.slimeworks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Original cosmetic notification; Minecraft owns the actual food consumption. */
public final class FortuneCookieListener implements Listener {
    private static final List<String> FORTUNES = List.of(
            "A patient miner finds more than ore.",
            "The next small invention may solve a large problem.",
            "An empty chest is an invitation to adventure.",
            "A misplaced block can become a new doorway.",
            "Good company makes even a long journey short.",
            "A spare torch may brighten an unexpected path.",
            "Rest before the next great construction.",
            "A little curiosity can uncover a remarkable recipe.");
    private final ItemStack cookie;

    public FortuneCookieListener(SlimeworksItems items) {
        cookie = items.fortuneCookie();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (event.isCancelled()) return;
        ItemStack item = event.getItem();
        if (item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize() ||
                !cookie.isSimilar(item)) return;
        // No debit, cancellation or delayed action: later plugins and vanilla
        // still own the transaction. This message is the only side effect.
        String fortune = FORTUNES.get(ThreadLocalRandom.current().nextInt(FORTUNES.size()));
        event.getPlayer().sendMessage(Component.text("Fortune: " + fortune, NamedTextColor.GOLD));
    }
}
