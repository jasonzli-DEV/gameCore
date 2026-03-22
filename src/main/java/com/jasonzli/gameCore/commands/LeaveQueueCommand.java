package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.managers.PartyManager;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public class LeaveQueueCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;

    public LeaveQueueCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Utils.colorize("&cOnly players can use this command."));
            return true;
        }

        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game == null) {
            player.sendMessage(Utils.colorize("&c[gameCore] You are not in any queue or game."));
            return true;
        }

        switch (game.getState()) {
            case IDLE, COUNTDOWN -> {
                PartyManager.Party party = plugin.getPartyManager().getParty(player.getUniqueId());
                if (party != null && party.leader().equals(player.getUniqueId())) {
                    for (Player member : plugin.getPartyManager().getOnlineMembersInParty(player.getUniqueId())) {
                        BaseMinigame memberGame = plugin.getMinigameManager().getGameForPlayer(member);
                        if (memberGame == game) {
                            game.removeFromQueue(member);
                            plugin.getLobbyManager().sendToLobby(member);
                            member.sendMessage(Utils.colorize("&b[Party] &eParty leader left queue, so you were removed too."));
                        }
                    }
                } else {
                    game.removeFromQueue(player);
                    plugin.getLobbyManager().sendToLobby(player);
                }
            }
            case STARTING, IN_GAME -> {
                if (game.isActivePlayer(player.getUniqueId())) {
                    game.eliminatePlayer(player);
                }
                game.handleSpectatorReturnToLobby(player);
                player.sendMessage(Utils.colorize("&b[gameCore] &eYou left the match and were counted as eliminated."));
            }
            case ENDING -> {
                game.handleSpectatorReturnToLobby(player);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
