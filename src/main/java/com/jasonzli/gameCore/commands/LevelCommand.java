package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public class LevelCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;

    public LevelCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            // Show own level
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Utils.colorize("&cUsage: /level <player>"));
                return true;
            }
            int level = plugin.getXpManager().getLevel(player.getUniqueId());
            long xp = plugin.getXpManager().getXP(player.getUniqueId());
            long toNext = plugin.getXpManager().getXPToNextLevel(player.getUniqueId());
            player.sendMessage(Utils.colorize("&b[gameCore] &eYour Level: &6&l" + level));
            player.sendMessage(Utils.colorize("&7  XP: &b" + xp));
            if (toNext > 0) {
                player.sendMessage(Utils.colorize("&7  XP to Level " + (level + 1) + ": &b" + toNext));
            } else {
                player.sendMessage(Utils.colorize("&7  &6Max level reached!"));
            }
        } else {
            // Show another player's level
            String targetName = args[0];
            Player target = Bukkit.getPlayerExact(targetName);
            if (target != null) {
                int level = plugin.getXpManager().getLevel(target.getUniqueId());
                long xp = plugin.getXpManager().getXP(target.getUniqueId());
                sender.sendMessage(Utils.colorize("&b[gameCore] &e" + target.getName() + "'s Level: &6&l" + level));
                sender.sendMessage(Utils.colorize("&7  XP: &b" + xp));
            } else {
                // Offline player
                @SuppressWarnings("deprecation")
                OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(targetName);
                if (!offlinePlayer.hasPlayedBefore()) {
                    sender.sendMessage(Utils.colorize("&cPlayer &e" + targetName + " &cwas not found."));
                    return true;
                }
                var data = plugin.getDatabaseManager().getPlayerData(offlinePlayer.getUniqueId());
                if (data == null) {
                    sender.sendMessage(Utils.colorize("&cNo data found for &e" + targetName + "&c."));
                    return true;
                }
                sender.sendMessage(Utils.colorize("&b[gameCore] &e" + targetName + "'s Level: &6&l" + data.level()));
                sender.sendMessage(Utils.colorize("&7  XP: &b" + data.xp()));
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(n -> n.toLowerCase().startsWith(args[0].toLowerCase()))
                .toList();
        }
        return List.of();
    }
}
