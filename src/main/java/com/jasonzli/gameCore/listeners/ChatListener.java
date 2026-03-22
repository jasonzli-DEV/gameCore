package com.jasonzli.gameCore.listeners;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Formats outgoing chat messages with the player's level prefix and chat color.
 * Format: [Level] PlayerName: message
 */
public class ChatListener implements Listener {

    private final GameCore plugin;

    public ChatListener(GameCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();

        int level = plugin.getXpManager().getLevel(player.getUniqueId());
        TextColor chatColor = plugin.getCosmeticsManager().getChatTextColor(player.getUniqueId());
        String levelColor = getLevelColor(level);

        // Build [Level] prefix
        Component levelPrefix = Utils.colorize(levelColor + "[" + level + "] ");
        // Chat tag (empty if NONE)
        Component tagPart = plugin.getCosmeticsManager().formatChatTag(player.getUniqueId());
        // Player name
        Component namePart = Component.text(player.getName()).color(chatColor);
        // Colon separator
        Component colonPart = Utils.colorize("&8: ");
        // The message (preserve original formatting)
        Component messagePart = event.message().colorIfAbsent(chatColor);

        Component formatted = levelPrefix.append(tagPart).append(namePart).append(colonPart).append(messagePart);
        event.renderer((source, sourceDisplayName, message, viewer) -> formatted);
    }

    private String getLevelColor(int level) {
        if (level >= 30) return "&5";
        if (level >= 20) return "&c";
        if (level >= 15) return "&6";
        if (level >= 10) return "&b";
        if (level >= 5) return "&a";
        if (level >= 3) return "&e";
        return "&f";
    }
}
