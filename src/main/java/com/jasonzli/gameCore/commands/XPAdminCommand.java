package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.stream.Stream;

/**
 * /gcxp — admin command for managing player XP and levels.
 *
 *   /gcxp get    <player>
 *   /gcxp add    <player> <amount> [xp|levels]
 *   /gcxp remove <player> <amount> [xp|levels]
 *   /gcxp set    <player> <amount> [xp|levels]
 */
public class XPAdminCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;

    public XPAdminCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("gamecore.admin")) {
            sender.sendMessage(Utils.colorize("&cYou don't have permission."));
            return true;
        }
        if (args.length < 2) {
            sendUsage(sender);
            return true;
        }

        String op = args[0].toLowerCase();
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Utils.colorize("&cPlayer &e" + args[1] + " &cis not online."));
            return true;
        }

        switch (op) {
            case "get" -> {
                long xp    = plugin.getXpManager().getXP(target.getUniqueId());
                int level  = plugin.getXpManager().getLevel(target.getUniqueId());
                long toNext = plugin.getXpManager().getXPToNextLevel(target.getUniqueId());
                sender.sendMessage(Utils.colorize(
                    "&b" + target.getName() + " &8— &eLevel &6" + level
                    + " &8| &eTotal XP: &b" + xp
                    + (toNext > 0 ? " &8| &eNext level: &b" + toNext + " XP away" : " &8| &aMAX LEVEL")));
            }
            case "add", "give" -> {
                if (args.length < 3) { sendUsage(sender); return true; }
                long amount = parseAmount(sender, args[2]); if (amount < 0) return true;
                boolean levels = args.length >= 4 && args[3].equalsIgnoreCase("levels");
                if (levels) {
                    int newLevel = plugin.getXpManager().getLevel(target.getUniqueId()) + (int) amount;
                    plugin.getXpManager().setLevel(target, newLevel);
                    sender.sendMessage(Utils.colorize("&a+&6" + amount + " &elevel(s) &7→ &b"
                        + target.getName() + " &7is now Level &6"
                        + plugin.getXpManager().getLevel(target.getUniqueId())));
                } else {
                    plugin.getXpManager().addXP(target, amount);
                    sender.sendMessage(Utils.colorize("&a+&b" + amount + " &eXP &7→ &b" + target.getName()));
                }
            }
            case "remove", "subtract", "take" -> {
                if (args.length < 3) { sendUsage(sender); return true; }
                long amount = parseAmount(sender, args[2]); if (amount < 0) return true;
                boolean levels = args.length >= 4 && args[3].equalsIgnoreCase("levels");
                if (levels) {
                    int newLevel = Math.max(1,
                        plugin.getXpManager().getLevel(target.getUniqueId()) - (int) amount);
                    plugin.getXpManager().setLevel(target, newLevel);
                    sender.sendMessage(Utils.colorize("&c-&6" + amount + " &elevel(s) &7→ &b"
                        + target.getName() + " &7is now Level &6"
                        + plugin.getXpManager().getLevel(target.getUniqueId())));
                } else {
                    plugin.getXpManager().removeXP(target, amount);
                    sender.sendMessage(Utils.colorize("&c-&b" + amount + " &eXP &7→ &b" + target.getName()));
                }
            }
            case "set" -> {
                if (args.length < 3) { sendUsage(sender); return true; }
                long amount = parseAmount(sender, args[2]); if (amount < 0) return true;
                boolean levels = args.length >= 4 && args[3].equalsIgnoreCase("levels");
                if (levels) {
                    plugin.getXpManager().setLevel(target, (int) amount);
                    sender.sendMessage(Utils.colorize("&eSet &b" + target.getName()
                        + " &eto Level &6" + plugin.getXpManager().getLevel(target.getUniqueId())));
                } else {
                    plugin.getXpManager().setXP(target, amount);
                    sender.sendMessage(Utils.colorize("&eSet &b" + target.getName()
                        + " &eto &b" + amount + " &eXP (Level &6"
                        + plugin.getXpManager().getLevel(target.getUniqueId()) + "&e)"));
                }
            }
            default -> sendUsage(sender);
        }
        return true;
    }

    private long parseAmount(CommandSender sender, String raw) {
        try {
            long val = Long.parseLong(raw);
            if (val < 0) {
                sender.sendMessage(Utils.colorize("&cAmount must be non-negative."));
                return -1;
            }
            return val;
        } catch (NumberFormatException e) {
            sender.sendMessage(Utils.colorize("&cInvalid number: &e" + raw));
            return -1;
        }
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(Utils.colorize("&eUsage:"));
        sender.sendMessage(Utils.colorize("  &b/gc xp get <player>"));
        sender.sendMessage(Utils.colorize("  &b/gc xp add <player> <amount> [xp|levels]"));
        sender.sendMessage(Utils.colorize("  &b/gc xp remove <player> <amount> [xp|levels]"));
        sender.sendMessage(Utils.colorize("  &b/gc xp set <player> <amount> [xp|levels]"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("gamecore.admin")) return List.of();
        if (args.length == 1)
            return Stream.of("get", "add", "remove", "set")
                .filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        if (args.length == 2)
            return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(n -> n.toLowerCase().startsWith(args[1].toLowerCase()))
                .toList();
        if (args.length == 4)
            return Stream.of("xp", "levels")
                .filter(s -> s.startsWith(args[3].toLowerCase())).toList();
        return List.of();
    }
}
