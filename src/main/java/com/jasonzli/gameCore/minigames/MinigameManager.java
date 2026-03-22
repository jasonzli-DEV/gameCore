package com.jasonzli.gameCore.minigames;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.managers.PartyManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * Top-level manager that routes players to game instances.
 */
public class MinigameManager {

    private final GameCore plugin;
    private final List<BaseMinigame> activeGames = new ArrayList<>();

    public MinigameManager(GameCore plugin) {
        this.plugin = plugin;
    }

    /** Called by /spleef, /tntrun, /hideandseek join button. */
    public void joinGame(Player player, MinigameType type) {
        PartyManager.Party party = plugin.getPartyManager().getParty(player.getUniqueId());
        if (party != null) {
            if (!party.leader().equals(player.getUniqueId())) {
                String leaderName = Bukkit.getOfflinePlayer(party.leader()).getName();
                player.sendMessage(Utils.colorize("&e[Party] Only the party leader can queue. Ask &b"
                    + (leaderName != null ? leaderName : "your leader") + " &eto queue."));
                return;
            }
            List<Player> onlineMembers = plugin.getPartyManager().getOnlineMembersInParty(player.getUniqueId());
            if (onlineMembers.size() > 1) {
                joinPlayersAsGroup(onlineMembers, type, true);
                return;
            }
        }

        joinPlayersAsGroup(List.of(player), type, false);
    }

    private void joinPlayersAsGroup(List<Player> players, MinigameType type, boolean partyQueue) {
        if (players.isEmpty()) return;

        for (Player player : players) {
            if (getGameForPlayer(player) != null) {
                players.getFirst().sendMessage(Utils.colorize("&c[gameCore] " + player.getName()
                    + " is already in a game/queue."));
                return;
            }
        }

        // If player is already in a game, deny
        List<Arena> validArenas = plugin.getArenaManager().getValidArenas(type);
        if (validArenas.isEmpty()) {
            players.getFirst().sendMessage(Utils.colorize("&c[gameCore] No valid arenas available for " + type.getDisplayName() + "!"));
            players.getFirst().sendMessage(Utils.colorize("&7Ask an admin to set up an arena with /setup."));
            return;
        }

        // Find a game in COUNTDOWN or IDLE state with space
        int maxPlayers = plugin.getConfigManager().getMaxPlayers(type.name());
        int groupSize = players.size();
        BaseMinigame target = activeGames.stream()
            .filter(g -> g.getType() == type
                && (g.getState() == GameState.IDLE || g.getState() == GameState.COUNTDOWN)
                && g.getActivePlayers().size() + groupSize <= maxPlayers)
            .findFirst()
            .orElse(null);

        if (target == null) {
            // All existing games are full/in-progress
            String behavior = plugin.getConfigManager().getFullGameBehavior();
            if (behavior.equals("SPECTATE") && groupSize == 1) {
                // Spectate the most recently started game
                BaseMinigame running = activeGames.stream()
                    .filter(g -> g.getType() == type && g.getState() == GameState.IN_GAME)
                    .findFirst().orElse(null);
                if (running != null) {
                    makeSpectate(players.getFirst(), running);
                    return;
                }
            }
            // NEW_ARENA (default): create a new game instance on a random valid arena
            Arena template = validArenas.get(new Random().nextInt(validArenas.size()));
            Arena arena = plugin.getArenaManager().createRuntimeArena(template);
            target = createGame(type, arena);
            activeGames.add(target);
        }

        for (Player member : players) {
            target.addToQueue(member);
        }
        if (partyQueue) {
            String memberWord = players.size() == 1 ? "member" : "members";
            players.forEach(member -> member.sendMessage(Utils.colorize(
                "&b[Party] &eQueued for &b" + type.getDisplayName() + " &ewith party (&b"
                    + players.size() + "&e online " + memberWord + ").")));
        }
    }

    private void makeSpectate(Player player, BaseMinigame game) {
        game.getSpectators().add(player.getUniqueId());
        game.getWaitingForNext().add(player.getUniqueId());
        if (game.getArena().getSpectatorSpawn() != null) {
            player.teleportAsync(game.getArena().getSpectatorSpawn());
        }
        game.setSpectatorMode(player, true);
        game.giveSpectatorItems(player);
        player.sendMessage(Utils.colorize("&b[gameCore] &eA game is already running. You will spectate and auto-join the next round!"));
    }

    private BaseMinigame createGame(MinigameType type, Arena arena) {
        return switch (type) {
            case HIDEANDSEEK -> new com.jasonzli.gameCore.minigames.hideandseek.HideAndSeekGame(plugin, arena);
            case TNTRUN -> new com.jasonzli.gameCore.minigames.tntrun.TNTRunGame(plugin, arena);
            case SPLEEF -> new com.jasonzli.gameCore.minigames.spleef.SpleefGame(plugin, arena);
        };
    }

    public void removeGame(BaseMinigame game) {
        activeGames.remove(game);
    }

    /** Returns the game a player is currently in (any role), or null. */
    public BaseMinigame getGameForPlayer(Player player) {
        return activeGames.stream()
            .filter(g -> g.containsPlayer(player.getUniqueId()))
            .findFirst()
            .orElse(null);
    }

    public List<BaseMinigame> getActiveGames() {
        return activeGames;
    }

    public void shutdown() {
        for (BaseMinigame game : new ArrayList<>(activeGames)) {
            game.cleanup();
        }
        activeGames.clear();
    }
}
