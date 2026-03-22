package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public class SetSpawnCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;

    public SetSpawnCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Utils.colorize("&cOnly players can use this command."));
            return true;
        }
        if (!player.hasPermission("gamecore.admin")) {
            player.sendMessage(Utils.colorize("&cYou don't have permission to use this command."));
            return true;
        }
        plugin.getConfigManager().setLobbySpawn(player.getLocation());
        player.sendMessage(Utils.colorize("&b[gameCore] &aLobby spawn set to your current location!"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
