package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public class SpawnCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;

    public SpawnCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Utils.colorize("&cOnly players can use this command."));
            return true;
        }
        if (plugin.getMinigameManager().getGameForPlayer(player) != null) {
            player.sendMessage(Utils.colorize("&c[gameCore] You cannot use /spawn while queued or in a game."));
            return true;
        }
        plugin.getLobbyManager().sendToLobby(player);
        player.sendMessage(Utils.colorize("&b[gameCore] &aTeleported to spawn."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
