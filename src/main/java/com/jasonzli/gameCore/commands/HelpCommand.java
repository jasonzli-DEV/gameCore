package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.Arrays;
import java.util.List;

public class HelpCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;
    private final XPAdminCommand xpCmd;

    public HelpCommand(GameCore plugin) {
        this.plugin = plugin;
        this.xpCmd = new XPAdminCommand(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            showHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "reload" -> {
                if (!sender.hasPermission("gamecore.admin")) {
                    sender.sendMessage(Utils.colorize("&cYou don't have permission."));
                    return true;
                }
                plugin.getConfigManager().reload();
                plugin.getArenaManager().loadAll();
                sender.sendMessage(Utils.colorize("&a[gameCore] &7Config and arenas reloaded."));
            }
            case "xp" -> {
                String[] xpArgs = Arrays.copyOfRange(args, 1, args.length);
                xpCmd.onCommand(sender, command, label, xpArgs);
            }
            default -> showHelp(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> opts = sender.hasPermission("gamecore.admin")
                ? List.of("reload", "xp") : List.of();
            return opts.stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("xp") && sender.hasPermission("gamecore.admin")) {
            String[] xpArgs = Arrays.copyOfRange(args, 1, args.length);
            return xpCmd.onTabComplete(sender, command, alias, xpArgs);
        }
        return List.of();
    }

    private void showHelp(CommandSender sender) {
        String sep = "&8&m────────────────────────────────";
        sender.sendMessage(Utils.colorize(sep));
        sender.sendMessage(Utils.colorize("  &b&lgameCore &8— &7Command Help"));
        sender.sendMessage(Utils.colorize(sep));
        sender.sendMessage(Component.empty());

        sender.sendMessage(Utils.colorize("  &e&lMinigames"));
        cmdLine(sender, "/spleef",       "Open the Spleef queue menu");
        cmdLine(sender, "/tntrun",       "Open the TNT Run queue menu");
        cmdLine(sender, "/hideandseek",  "Open the Hide & Seek queue menu  &8(aliases: /has, /hns)");
        cmdLine(sender, "/leavequeue",   "Leave your current queue           &8(aliases: /lq, /leave)");
        sender.sendMessage(Component.empty());

        sender.sendMessage(Utils.colorize("  &e&lProfile"));
        cmdLine(sender, "/spawn",              "Teleport to lobby spawn");
        cmdLine(sender, "/level [player]", "View your level or another player's");
        cmdLine(sender, "/cosmetics",       "Open the cosmetics menu");
        cmdLine(sender, "/friend list",      "View friends and their activity");
        cmdLine(sender, "/party info",       "View current party members");
        sender.sendMessage(Component.empty());

        if (sender.hasPermission("gamecore.admin")) {
            sender.sendMessage(Utils.colorize("  &c&lAdmin"));
            cmdLine(sender, "/setspawn",                        "Set the main lobby spawn");
            cmdLine(sender, "/setup new <game> <name>",         "Start the arena setup wizard");
            cmdLine(sender, "/setup list",                      "List all configured arenas");
            cmdLine(sender, "/gc xp <get|add|remove|set> ...", "Manage a player's XP and levels");
            cmdLine(sender, "/gc reload",                       "Reload config.yml and arenas");
            sender.sendMessage(Component.empty());
        }

        sender.sendMessage(Utils.colorize(sep));
    }

    private void cmdLine(CommandSender sender, String cmd, String desc) {
        String baseCmd = "/" + cmd.trim().replaceFirst("^/", "").split(" ")[0];
        Component line = Component.text("  ")
            .append(Component.text(cmd)
                .color(NamedTextColor.AQUA)
                .decorate(TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.suggestCommand(baseCmd))
                .hoverEvent(HoverEvent.showText(Component.text("Click to use " + baseCmd, NamedTextColor.GRAY))))
            .append(Component.text(" — ", NamedTextColor.DARK_GRAY))
            .append(Utils.colorize("&7" + desc));
        sender.sendMessage(line);
    }
}
