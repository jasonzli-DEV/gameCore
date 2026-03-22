package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.gui.PartyGUI;
import com.jasonzli.gameCore.managers.PartyManager;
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

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

public class PartyCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;

    public PartyCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Utils.colorize("&cOnly players can use this command."));
            return true;
        }

        if (args.length == 0) {
            new PartyGUI(plugin).open(player);
            return true;
        }

        PartyManager parties = plugin.getPartyManager();
        switch (args[0].toLowerCase()) {
            case "create" -> {
                PartyManager.Party party = parties.createParty(player);
                if (party.members().size() == 1 && party.leader().equals(player.getUniqueId())) {
                    player.sendMessage(Utils.colorize("&b[Party] &aParty created. You are the leader."));
                } else {
                    player.sendMessage(Utils.colorize("&eYou are already in a party."));
                }
            }
            case "invite" -> {
                if (args.length < 2) {
                    player.sendMessage(Utils.colorize("&cUsage: /party invite <player>"));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    player.sendMessage(Utils.colorize("&cThat player is not online."));
                    return true;
                }
                boolean ok = parties.invite(player, target);
                if (!ok) {
                    player.sendMessage(Utils.colorize("&cCould not invite that player."));
                    return true;
                }
                player.sendMessage(Utils.colorize("&b[Party] &aInvited &e" + target.getName()));
                target.sendMessage(Utils.colorize("&b[Party] &e" + player.getName() + " invited you to their party."));
                target.sendMessage(Component.text("[Click here to accept]")
                    .color(NamedTextColor.GREEN)
                    .decorate(TextDecoration.UNDERLINED)
                    .clickEvent(ClickEvent.runCommand("/party accept " + player.getName())));
            }
            case "accept" -> {
                if (args.length < 2) {
                    player.sendMessage(Utils.colorize("&cUsage: /party accept <leader>"));
                    return true;
                }
                UUID leader = plugin.getDatabaseManager().findPlayerUuidByName(args[1]);
                if (leader == null || !parties.acceptInvite(player, leader)) {
                    player.sendMessage(Utils.colorize("&cNo invite from that leader."));
                    return true;
                }
                player.sendMessage(Utils.colorize("&b[Party] &aYou joined the party."));
            }
            case "leave" -> {
                if (!parties.leave(player.getUniqueId())) {
                    player.sendMessage(Utils.colorize("&cYou are not in a party."));
                    return true;
                }
                player.sendMessage(Utils.colorize("&b[Party] &eYou left the party."));
            }
            case "kick" -> {
                if (args.length < 2) {
                    player.sendMessage(Utils.colorize("&cUsage: /party kick <player>"));
                    return true;
                }
                UUID target = plugin.getDatabaseManager().findPlayerUuidByName(args[1]);
                if (target == null || !parties.kick(player.getUniqueId(), target)) {
                    player.sendMessage(Utils.colorize("&cCould not kick that player."));
                    return true;
                }
                player.sendMessage(Utils.colorize("&b[Party] &eKicked &c" + args[1]));
            }
            case "disband" -> {
                if (!parties.disband(player.getUniqueId())) {
                    player.sendMessage(Utils.colorize("&cOnly the party leader can disband."));
                    return true;
                }
                player.sendMessage(Utils.colorize("&b[Party] &cParty disbanded."));
            }
            case "info", "list" -> {
                PartyManager.Party party = parties.getParty(player.getUniqueId());
                if (party == null) {
                    player.sendMessage(Utils.colorize("&7You are not in a party."));
                    return true;
                }
                player.sendMessage(Utils.colorize("&b[Party] &eLeader: &b" + nameOf(party.leader())));
                String members = party.members().stream()
                    .map(this::nameOf)
                    .sorted(String::compareToIgnoreCase)
                    .reduce((a, b) -> a + "&7, &b" + b)
                    .orElse("none");
                player.sendMessage(Utils.colorize("&b[Party] &eMembers: &b" + members));
                if (party.leader().equals(player.getUniqueId())) {
                    player.sendMessage(Utils.colorize("&7Queueing for a minigame as leader auto-queues online party members."));
                }
            }
            default -> player.sendMessage(Utils.colorize("&cUnknown subcommand."));
        }

        return true;
    }

    private String nameOf(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        PartyManager parties = plugin.getPartyManager();

        if (args.length == 1) {
            return Stream.of("create", "invite", "accept", "leave", "kick", "disband", "info", "list")
                .filter(s -> s.startsWith(args[0].toLowerCase()))
                .toList();
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("invite")) {
                return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(n -> !n.equalsIgnoreCase(player.getName()))
                    .filter(n -> n.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
            }
            if (sub.equals("accept")) {
                return parties.getPendingInvites(player.getUniqueId()).stream()
                    .map(plugin.getDatabaseManager()::findPlayerNameByUuid)
                    .filter(n -> n != null && n.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
            }
            if (sub.equals("kick")) {
                PartyManager.Party party = parties.getParty(player.getUniqueId());
                if (party == null || !party.leader().equals(player.getUniqueId())) return List.of();
                return party.members().stream()
                    .filter(uuid -> !uuid.equals(player.getUniqueId()))
                    .map(plugin.getDatabaseManager()::findPlayerNameByUuid)
                    .filter(n -> n != null && n.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
            }
        }

        return List.of();
    }
}
