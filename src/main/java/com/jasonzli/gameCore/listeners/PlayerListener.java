package com.jasonzli.gameCore.listeners;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.time.Duration;

public class PlayerListener implements Listener {

    private final GameCore plugin;

    public PlayerListener(GameCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // Ensure DB record and load cache
        plugin.getDatabaseManager().ensurePlayer(player.getUniqueId(), player.getName());
        plugin.getXpManager().loadPlayer(player);
        plugin.getCosmeticsManager().loadPlayer(player);

        // Set up scoreboard
        plugin.getScoreboardManager().setupPlayer(player);

        // Update tab list
        plugin.getTabListManager().updatePlayerTab(player);

        // Teleport to lobby
        plugin.getLobbyManager().sendToLobby(player);

        // Send welcome message after a short delay (let teleport settle)
        if (plugin.getConfigManager().isWelcomeEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) return;
                String titleStr = plugin.getConfigManager().getWelcomeTitle();
                String subtitleStr = plugin.getConfigManager().getWelcomeSubtitle();
                if (!titleStr.isEmpty() || !subtitleStr.isEmpty()) {
                    player.showTitle(Title.title(
                        Utils.colorize(titleStr),
                        Utils.colorize(subtitleStr),
                        Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(3), Duration.ofMillis(500))
                    ));
                }
                for (String msg : plugin.getConfigManager().getWelcomeMessages()) {
                    player.sendMessage(Utils.colorize(msg.isEmpty() ? " " : msg));
                }
            }, 3L);
        }

        event.joinMessage(Utils.colorize("&b[&bgameCore&b] &e" + player.getName() + " &7joined the server."));
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();

        plugin.getDatabaseManager().updateLastSeen(player.getUniqueId());
        plugin.getPartyManager().cleanupPlayer(player.getUniqueId());
        plugin.getPartyManager().leave(player.getUniqueId());
        plugin.getSocialInputManager().clear(player.getUniqueId());

        // Remove from any active game
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game != null) {
            if (game.isActivePlayer(player.getUniqueId())) {
                game.eliminatePlayer(player);
            } else {
                game.handleSpectatorReturnToLobby(player);
            }
        }

        // Unload caches
        plugin.getXpManager().unloadPlayer(player.getUniqueId());
        plugin.getCosmeticsManager().unloadPlayer(player.getUniqueId());
        plugin.getScoreboardManager().removePlayer(player.getUniqueId());

        event.quitMessage(Utils.colorize("&b[&bgameCore&b] &e" + player.getName() + " &7left the server."));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game != null && game.isActivePlayer(player.getUniqueId())) {
            event.setCancelled(false);
            event.setDeathMessage(null);
            event.setDroppedExp(0);
            event.getDrops().clear();
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            // Eliminate will be called in onRespawn after respawn completes
        } else {
            event.setDeathMessage(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game != null && game.isActivePlayer(player.getUniqueId())) {
            // Set respawn location to spectator spawn
            if (game.getArena().getSpectatorSpawn() != null) {
                event.setRespawnLocation(game.getArena().getSpectatorSpawn());
            }
            // Eliminate on next tick (needs to be after respawn)
            org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (game.isActivePlayer(player.getUniqueId())) {
                    game.eliminatePlayer(player);
                }
            }, 1L);
            return;
        }

        event.setRespawnLocation(plugin.getConfigManager().getLobbySpawn());
    }
}
