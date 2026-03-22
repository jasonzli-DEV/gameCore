package com.jasonzli.gameCore.gui;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class FriendGUI {

    private static final DateTimeFormatter LAST_SEEN_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());

    private final GameCore plugin;

    public FriendGUI(GameCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player viewer) {
        Inventory inv = Bukkit.createInventory(null, 54, Utils.colorize("&8✦ &b&lFriends &8✦"));
        fill(inv, Material.BLUE_STAINED_GLASS_PANE);

        inv.setItem(4, Utils.buildItem(Material.PLAYER_HEAD, "&b&lFriends",
            "&7Manage friend requests and view",
            "&7what your friends are currently playing."));

        inv.setItem(45, actionItem(Material.EMERALD, "&a&lRefresh", "refresh", null,
            "&7Refresh this menu"));
        inv.setItem(49, actionItem(Material.OAK_SIGN, "&e&lAdd Friend", "add_prompt", null,
            "&7Click, then type the player's name",
            "&7in chat to send a request."));

        Set<UUID> pending = plugin.getFriendManager().getPendingRequests(viewer.getUniqueId());
        int reqSlot = 0;
        for (UUID requester : pending) {
            if (reqSlot > 8) break;
            String name = nameOf(requester);
            inv.setItem(reqSlot++, actionHead(requester,
                "&eRequest: &b" + name,
                "accept", requester,
                "&7Left-click: accept",
                "&7Right-click: deny",
                "&8UUID: " + requester));
        }

        List<UUID> friends = new ArrayList<>(plugin.getFriendManager().getFriends(viewer.getUniqueId()));
        friends.sort((a, b) -> nameOf(a).compareToIgnoreCase(nameOf(b)));

        int slot = 18;
        for (UUID friend : friends) {
            if (slot >= 45) break;
            String activity = plugin.getFriendManager().getPlayerActivity(friend);
            Long lastSeen = plugin.getDatabaseManager().getLastSeenMillis(friend);
            String lastSeenStr = lastSeen == null ? "Unknown" : LAST_SEEN_FMT.format(Instant.ofEpochMilli(lastSeen));

            inv.setItem(slot++, actionHead(friend,
                "&b" + nameOf(friend),
                "info", friend,
                "&7Activity: &e" + activity,
                "&7Last seen: &e" + lastSeenStr,
                "&7Left-click: details",
                "&7Right-click: remove friend"));
        }

        viewer.openInventory(inv);
    }

    private void fill(Inventory inv, Material material) {
        ItemStack pane = Utils.buildItem(material, " ");
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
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
        pdc.set(new NamespacedKey(plugin, "friend_action"), PersistentDataType.STRING, action);
        if (target != null) {
            pdc.set(new NamespacedKey(plugin, "friend_target"), PersistentDataType.STRING, target.toString());
        }
        item.setItemMeta(meta);
        return item;
    }

    private String nameOf(UUID uuid) {
        String name = plugin.getDatabaseManager().findPlayerNameByUuid(uuid);
        return name != null ? name : uuid.toString();
    }
}
