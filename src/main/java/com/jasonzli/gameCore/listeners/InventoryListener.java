package com.jasonzli.gameCore.listeners;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.gui.CosmeticsGUI;
import com.jasonzli.gameCore.gui.FriendGUI;
import com.jasonzli.gameCore.gui.MinigameGUI;
import com.jasonzli.gameCore.gui.PartyGUI;
import com.jasonzli.gameCore.managers.CosmeticsManager;
import com.jasonzli.gameCore.managers.PartyManager;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import com.jasonzli.gameCore.minigames.GameState;
import com.jasonzli.gameCore.minigames.MinigameType;
import com.jasonzli.gameCore.minigames.hideandseek.HideAndSeekGame;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/**
 * Handles clicks in plugin-created GUIs.
 */
public class InventoryListener implements Listener {

    private final GameCore plugin;

    public InventoryListener(GameCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        if (plugin.getSocialInputManager().handleAnvilClick(event)) return;

        BaseMinigame activeGame = plugin.getMinigameManager().getGameForPlayer(player);
        if (activeGame instanceof HideAndSeekGame hasGame
            && hasGame.isHider(player.getUniqueId())
            && activeGame.getState() == GameState.IN_GAME) {
            event.setCancelled(true);
            return;
        }

        if (event.getClickedInventory() == null) return;
        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

        String rawTitle = PlainTextComponentSerializer.plainText()
            .serialize(event.getView().title());

        // --- Minigame GUI ---
        if (rawTitle.contains("Hide & Seek") || rawTitle.contains("TNT Run") || rawTitle.contains("Spleef")) {
            event.setCancelled(true);

            ItemStack item = event.getCurrentItem();
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;

            // Check if this is the join button (Lime Wool)
            if (item.getType() == Material.LIME_WOOL) {
                MinigameType type = null;
                if (rawTitle.contains("Hide & Seek")) type = MinigameType.HIDEANDSEEK;
                else if (rawTitle.contains("TNT Run")) type = MinigameType.TNTRUN;
                else if (rawTitle.contains("Spleef")) type = MinigameType.SPLEEF;

                if (type != null) {
                    player.closeInventory();
                    plugin.getMinigameManager().joinGame(player, type);
                }
            }
            return;
        }

        // --- Cosmetics GUI ---
        if (rawTitle.contains("Cosmetics")) {
            event.setCancelled(true);

            ItemStack item = event.getCurrentItem();
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;

            NamespacedKey typeKey = new NamespacedKey(plugin, "cosmetic_type");
            NamespacedKey valueKey = new NamespacedKey(plugin, "cosmetic_value");

            var pdc = meta.getPersistentDataContainer();
            if (!pdc.has(typeKey, PersistentDataType.STRING)) return;

            String cosmeticType = pdc.get(typeKey, PersistentDataType.STRING);
            String cosmeticValue = pdc.get(valueKey, PersistentDataType.STRING);
            if (cosmeticType == null || cosmeticValue == null) return;

            int level = plugin.getXpManager().getLevel(player.getUniqueId());

            switch (cosmeticType) {
                case "color" -> {
                    if (!plugin.getCosmeticsManager().getUnlockedChatColors(level).contains(cosmeticValue)) {
                        player.sendMessage(Utils.colorize("&cThis chat color is not yet unlocked!"));
                        return;
                    }
                    plugin.getCosmeticsManager().setChatColor(player, cosmeticValue);
                    player.sendMessage(Utils.colorize("&b[gameCore] &eChat color set to &b" + cosmeticValue + "&e!"));
                }
                case "trail" -> {
                    if (!plugin.getCosmeticsManager().getUnlockedTrails(level).contains(cosmeticValue)) {
                        player.sendMessage(Utils.colorize("&cThis trail is not yet unlocked!"));
                        return;
                    }
                    plugin.getCosmeticsManager().setTrail(player, cosmeticValue);
                    player.sendMessage(Utils.colorize("&b[gameCore] &eTrail set to &b" + cosmeticValue + "&e!"));
                }
                case "tag" -> {
                    if (!plugin.getCosmeticsManager().getUnlockedChatTags(level).contains(cosmeticValue)) {
                        player.sendMessage(Utils.colorize("&cThis chat tag is not yet unlocked!"));
                        return;
                    }
                    plugin.getCosmeticsManager().setChatTag(player, cosmeticValue);
                    String display = CosmeticsManager.tagDisplayString(cosmeticValue);
                    player.sendMessage(Utils.colorize("&b[gameCore] &eChat tag set to " + display + "&e!"));
                }
            }
            // Refresh GUI
            player.closeInventory();
            new CosmeticsGUI(plugin).open(player);
        }

        // --- Friends GUI ---
        if (rawTitle.contains("Friends")) {
            event.setCancelled(true);
            ItemStack item = event.getCurrentItem();
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;

            String action = meta.getPersistentDataContainer().get(
                new NamespacedKey(plugin, "friend_action"), PersistentDataType.STRING);
            String targetRaw = meta.getPersistentDataContainer().get(
                new NamespacedKey(plugin, "friend_target"), PersistentDataType.STRING);

            if (action == null) {
                if (item.getType() == Material.PLAYER_HEAD && targetRaw == null && meta.displayName() != null) {
                    player.sendMessage(Utils.colorize("&7Use left-click to accept, right-click to deny pending requests."));
                }
                return;
            }

            switch (action) {
                case "refresh" -> new FriendGUI(plugin).open(player);
                case "add_prompt" -> plugin.getSocialInputManager().startFriendAddInput(player);
                case "info" -> {
                    if (targetRaw == null) return;
                    UUID target = UUID.fromString(targetRaw);
                    String name = plugin.getDatabaseManager().findPlayerNameByUuid(target);
                    Player online = org.bukkit.Bukkit.getPlayer(target);
                    if (online != null) {
                        var game = plugin.getMinigameManager().getGameForPlayer(online);
                        String playing = (game == null) ? "In lobby" : "Playing " + game.getType().getDisplayName();
                        player.sendMessage(Utils.colorize("&b[Friends] &e" + online.getName() + " &ais online &7- " + playing));
                    } else {
                        Long lastSeen = plugin.getDatabaseManager().getLastSeenMillis(target);
                        player.sendMessage(Utils.colorize("&b[Friends] &e" + (name != null ? name : target)
                            + " &7is offline. Last seen: &b"
                            + (lastSeen == null ? "Unknown" : java.time.Instant.ofEpochMilli(lastSeen).toString())));
                    }
                    if (event.isRightClick()) {
                        if (plugin.getFriendManager().removeFriend(player.getUniqueId(), target)) {
                            player.sendMessage(Utils.colorize("&b[Friends] &eFriend removed."));
                            new FriendGUI(plugin).open(player);
                        }
                    }
                }
                case "accept" -> {
                    if (targetRaw == null) return;
                    UUID requester = UUID.fromString(targetRaw);
                    if (event.isRightClick()) {
                        plugin.getFriendManager().denyRequest(player.getUniqueId(), requester);
                        player.sendMessage(Utils.colorize("&b[Friends] &eRequest denied."));
                    } else {
                        if (plugin.getFriendManager().acceptRequest(player.getUniqueId(), requester)) {
                            player.sendMessage(Utils.colorize("&b[Friends] &aFriend request accepted."));
                        }
                    }
                    new FriendGUI(plugin).open(player);
                }
            }
            return;
        }

        // --- Party GUI ---
        if (rawTitle.contains("Party")) {
            event.setCancelled(true);
            ItemStack item = event.getCurrentItem();
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;

            String action = meta.getPersistentDataContainer().get(
                new NamespacedKey(plugin, "party_action"), PersistentDataType.STRING);
            String targetRaw = meta.getPersistentDataContainer().get(
                new NamespacedKey(plugin, "party_target"), PersistentDataType.STRING);
            if (action == null) return;

            PartyManager partyManager = plugin.getPartyManager();
            switch (action) {
                case "refresh", "noop" -> new PartyGUI(plugin).open(player);
                case "create" -> {
                    partyManager.createParty(player);
                    player.sendMessage(Utils.colorize("&b[Party] &aParty created."));
                    new PartyGUI(plugin).open(player);
                }
                case "leave" -> {
                    if (partyManager.leave(player.getUniqueId())) {
                        player.sendMessage(Utils.colorize("&b[Party] &eYou left the party."));
                    }
                    new PartyGUI(plugin).open(player);
                }
                case "disband" -> {
                    if (partyManager.disband(player.getUniqueId())) {
                        player.sendMessage(Utils.colorize("&b[Party] &cParty disbanded."));
                    }
                    new PartyGUI(plugin).open(player);
                }
                case "accept" -> {
                    if (targetRaw == null) return;
                    UUID inviter = UUID.fromString(targetRaw);
                    if (event.isRightClick()) {
                        player.sendMessage(Utils.colorize("&eInvite ignored."));
                    } else if (partyManager.acceptInvite(player, inviter)) {
                        player.sendMessage(Utils.colorize("&b[Party] &aInvite accepted."));
                    }
                    new PartyGUI(plugin).open(player);
                }
                case "kick" -> {
                    if (targetRaw == null || !event.isRightClick()) return;
                    UUID target = UUID.fromString(targetRaw);
                    if (partyManager.kick(player.getUniqueId(), target)) {
                        player.sendMessage(Utils.colorize("&b[Party] &eMember kicked."));
                    }
                    new PartyGUI(plugin).open(player);
                }
                case "invite_prompt" -> plugin.getSocialInputManager().startPartyInviteInput(player);
                case "accept_prompt" -> player.sendMessage(Utils.colorize("&eClick an invite head in this menu, or use &b/party accept <leader>&e."));
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        BaseMinigame activeGame = plugin.getMinigameManager().getGameForPlayer(player);
        if (activeGame instanceof HideAndSeekGame hasGame
            && hasGame.isHider(player.getUniqueId())
            && activeGame.getState() == GameState.IN_GAME) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        plugin.getSocialInputManager().handleAnvilClose(event);
    }

    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        plugin.getSocialInputManager().handleAnvilPrepare(event);
    }
}
