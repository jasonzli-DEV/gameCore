package com.jasonzli.gameCore.gui;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.managers.PartyManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class PartyGUI {

    private final GameCore plugin;

    public PartyGUI(GameCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player viewer) {
        Inventory inv = Bukkit.createInventory(null, 54, Utils.colorize("&8✦ &d&lParty &8✦"));
        fill(inv, Material.PURPLE_STAINED_GLASS_PANE);

        PartyManager.Party party = plugin.getPartyManager().getParty(viewer.getUniqueId());
        if (party == null) {
            inv.setItem(22, actionItem(Material.NETHER_STAR, "&a&lCreate Party", "create", null,
                "&7Create a party and become leader."));
            inv.setItem(31, actionItem(Material.OAK_SIGN, "&e&lAccept Invite", "accept_prompt", null,
                "&7Use &b/party accept <leader>"));

            Set<UUID> invites = plugin.getPartyManager().getPendingInvites(viewer.getUniqueId());
            int slot = 0;
            for (UUID invite : invites) {
                if (slot > 8) break;
                inv.setItem(slot++, actionHead(invite,
                    "&eInvite from &b" + nameOf(invite),
                    "accept", invite,
                    "&7Left-click: accept invite",
                    "&7Right-click: ignore"));
            }

            viewer.openInventory(inv);
            return;
        }

        boolean isLeader = party.leader().equals(viewer.getUniqueId());
        inv.setItem(4, actionHead(party.leader(), "&d&lLeader: &b" + nameOf(party.leader()), "noop", null,
            "&7Party size: &e" + party.members().size(),
            "&7Online members queue together when leader joins."));

        List<UUID> members = new ArrayList<>(party.members());
        members.sort((a, b) -> nameOf(a).compareToIgnoreCase(nameOf(b)));

        int slot = 18;
        for (UUID member : members) {
            if (slot >= 45) break;
            String role = member.equals(party.leader()) ? "Leader" : "Member";
            String online = Bukkit.getPlayer(member) != null ? "Online" : "Offline";
            String action = isLeader && !member.equals(party.leader()) ? "kick" : "noop";
            inv.setItem(slot++, actionHead(member,
                "&b" + nameOf(member),
                action, member,
                "&7Role: &e" + role,
                "&7Status: &e" + online,
                isLeader && !member.equals(party.leader()) ? "&7Right-click: kick member" : "&7"));
        }

        inv.setItem(45, actionItem(Material.EMERALD, "&a&lRefresh", "refresh", null, "&7Refresh this menu"));
        inv.setItem(46, actionItem(Material.OAK_SIGN, "&e&lInvite Player", "invite_prompt", null,
            "&7Click, then type the player's name",
            "&7in chat to invite them."));
        inv.setItem(49, actionItem(Material.RED_BED, "&c&lLeave Party", "leave", null,
            "&7Leave this party."));

        if (isLeader) {
            inv.setItem(53, actionItem(Material.BARRIER, "&4&lDisband Party", "disband", null,
                "&7Disband this party for all members."));
        }

        viewer.openInventory(inv);
    }

    private void fill(Inventory inv, Material material) {
        ItemStack pane = Utils.buildItem(material, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
    }

    private ItemStack playerHead(UUID target, String name, String... lore) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            meta.displayName(Utils.colorize(name));
            OfflinePlayer offline = Bukkit.getOfflinePlayer(target);
            meta.setOwningPlayer(offline);
            List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
            for (String line : lore) lines.add(Utils.colorize(line));
            meta.lore(lines);
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack actionItem(Material material, String name, String action, UUID target, String... lore) {
        ItemStack item = Utils.buildItem(material, name, lore);
        return stamp(item, action, target);
    }

    private ItemStack actionHead(UUID target, String name, String action, UUID actionTarget, String... lore) {
        ItemStack item = playerHead(target, name, lore);
        return stamp(item, action, actionTarget);
    }

    private ItemStack stamp(ItemStack item, String action, UUID target) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        var pdc = meta.getPersistentDataContainer();
        pdc.set(new NamespacedKey(plugin, "party_action"), PersistentDataType.STRING, action);
        if (target != null) {
            pdc.set(new NamespacedKey(plugin, "party_target"), PersistentDataType.STRING, target.toString());
        }
        item.setItemMeta(meta);
        return item;
    }

    private String nameOf(UUID uuid) {
        String name = plugin.getDatabaseManager().findPlayerNameByUuid(uuid);
        return name != null ? name : uuid.toString();
    }
}
