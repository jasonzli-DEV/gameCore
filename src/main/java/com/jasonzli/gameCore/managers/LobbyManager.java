package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public class LobbyManager {

    private final GameCore plugin;

    public LobbyManager(GameCore plugin) {
        this.plugin = plugin;
    }

    /** Teleport a player to the main lobby spawn */
    public void sendToLobby(Player player) {
        Location spawn = plugin.getConfigManager().getLobbySpawn();
        player.teleportAsync(spawn).thenRun(() -> {
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                // Restore normal player state
                player.setGameMode(org.bukkit.GameMode.ADVENTURE);
                player.setAllowFlight(false);
                player.setFlying(false);
                player.setInvulnerable(false);
                player.setCollidable(true);
                player.setHealth(20.0);
                player.setFoodLevel(20);
                player.setSaturation(20f);
                player.clearActivePotionEffects();
                player.getInventory().clear();
            });
        });
    }
}
