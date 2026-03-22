package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.gui.FriendGUI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

public class FriendCommand implements CommandExecutor, TabCompleter {

    private static final DateTimeFormatter LAST_SEEN_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());

    private final GameCore plugin;

    public FriendCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Utils.colorize("&cOnly players can use this command."));
            return true;
        }

        if (args.length == 0) {
            new FriendGUI(plugin).open(player);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "add" -> add(player, args);
            case "accept" -> accept(player, args);
            case "deny" -> deny(player, args);
            case "remove" -> remove(player, args);
            case "list" -> list(player);
            case "info" -> info(player, args);
            default -> player.sendMessage(Utils.colorize("&cUnknown subcommand."));
        }
        return true;
    }

    private void add(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /friend add <player>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            player.sendMessage(Utils.colorize("&cThat player must be online to receive a friend request."));
            return;
        }
        boolean sent = plugin.getFriendManager().sendRequest(player, target);
        if (!sent) {
            player.sendMessage(Utils.colorize("&cCould not send friend request."));
            return;
        }
        player.sendMessage(Utils.colorize("&b[Friends] &aFriend request sent to &e" + target.getName()));
        target.sendMessage(Utils.colorize("&b[Friends] &e" + player.getName() + " &7sent you a request."));
        target.sendMessage(Component.text("[Click here to accept]")
            .color(NamedTextColor.GREEN)
            .decorate(TextDecoration.UNDERLINED)
            .clickEvent(ClickEvent.runCommand("/friend accept " + player.getName())));
    }

    private void accept(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /friend accept <player>"));
            return;
        }
        UUID requester = plugin.getDatabaseManager().findPlayerUuidByName(args[1]);
        if (requester == null) {
            player.sendMessage(Utils.colorize("&cPlayer not found."));
            return;
        }
        boolean accepted = plugin.getFriendManager().acceptRequest(player.getUniqueId(), requester);
        if (!accepted) {
            player.sendMessage(Utils.colorize("&cNo pending request from that player."));
            return;
        }
        player.sendMessage(Utils.colorize("&b[Friends] &aYou are now friends with &e" + args[1]));
        Player onlineRequester = Bukkit.getPlayer(requester);
        if (onlineRequester != null) {
            onlineRequester.sendMessage(Utils.colorize("&b[Friends] &e" + player.getName() + " &aaccepted your friend request."));
        }
    }

    private void deny(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /friend deny <player>"));
            return;
        }
        UUID requester = plugin.getDatabaseManager().findPlayerUuidByName(args[1]);
        if (requester == null || !plugin.getFriendManager().denyRequest(player.getUniqueId(), requester)) {
            player.sendMessage(Utils.colorize("&cNo pending request from that player."));
            return;
        }
        player.sendMessage(Utils.colorize("&b[Friends] &eRequest denied."));
    }

    private void remove(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /friend remove <player>"));
            return;
        }
        UUID target = plugin.getDatabaseManager().findPlayerUuidByName(args[1]);
        if (target == null || !plugin.getFriendManager().removeFriend(player.getUniqueId(), target)) {
            player.sendMessage(Utils.colorize("&cThat player is not in your friend list."));
            return;
        }
        player.sendMessage(Utils.colorize("&b[Friends] &eRemoved &c" + args[1] + " &efrom your friends."));
    }

    private void list(Player player) {
        List<UUID> friends = plugin.getFriendManager().getFriends(player.getUniqueId());
        if (friends.isEmpty()) {
            player.sendMessage(Utils.colorize("&7You have no friends yet."));
            return;
        }
        player.sendMessage(Utils.colorize("&b[Friends] &eYour friends:"));
        for (UUID friend : friends) {
            String name = plugin.getDatabaseManager().findPlayerNameByUuid(friend);
            String activity = plugin.getFriendManager().getPlayerActivity(friend);
            player.sendMessage(Utils.colorize(" &8- &b" + (name != null ? name : friend) + " &7(" + activity + ")"));
        }
    }

    private void info(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /friend info <player>"));
            return;
        }
        UUID target = plugin.getDatabaseManager().findPlayerUuidByName(args[1]);
        if (target == null) {
            player.sendMessage(Utils.colorize("&cPlayer not found."));
            return;
        }

        Player online = Bukkit.getPlayer(target);
        if (online != null) {
            var game = plugin.getMinigameManager().getGameForPlayer(online);
            String playing = (game == null) ? "In lobby" : "Playing " + game.getType().getDisplayName();
            player.sendMessage(Utils.colorize("&b[Friends] &e" + online.getName() + " &ais online &7- " + playing));
            return;
        }

        Long lastSeen = plugin.getDatabaseManager().getLastSeenMillis(target);
        if (lastSeen == null) {
            player.sendMessage(Utils.colorize("&b[Friends] &e" + args[1] + " &7is offline."));
            return;
        }
        player.sendMessage(Utils.colorize("&b[Friends] &e" + args[1] + " &7is offline. Last seen: &b"
            + LAST_SEEN_FMT.format(java.time.Instant.ofEpochMilli(lastSeen))));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        if (args.length == 1) {
            return Stream.of("add", "accept", "deny", "remove", "list", "info")
                .filter(s -> s.startsWith(args[0].toLowerCase()))
                .toList();
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("add")) {
                return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(n -> !n.equalsIgnoreCase(player.getName()))
                    .filter(n -> n.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
            }
            if (sub.equals("accept") || sub.equals("deny")) {
                return plugin.getFriendManager().getPendingRequests(player.getUniqueId()).stream()
                    .map(plugin.getDatabaseManager()::findPlayerNameByUuid)
                    .filter(n -> n != null && n.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
            }
            if (sub.equals("remove") || sub.equals("info")) {
                return plugin.getFriendManager().getFriends(player.getUniqueId()).stream()
                    .map(plugin.getDatabaseManager()::findPlayerNameByUuid)
                    .filter(n -> n != null && n.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
            }
        }
        return List.of();
    }
}
