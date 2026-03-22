package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.gui.FriendGUI;
import com.jasonzli.gameCore.gui.PartyGUI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SocialInputManager {

    private final GameCore plugin;
    private final Map<UUID, PendingInput> pendingInput = new HashMap<>();
    private static final String TEMP_INPUT_KEY = "social_input_temp";

    public SocialInputManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public void startFriendAddInput(Player player) {
        openInputAnvil(player, InputMode.FRIEND_ADD);
    }

    public void startPartyInviteInput(Player player) {
        openInputAnvil(player, InputMode.PARTY_INVITE);
    }

    public boolean hasPendingInput(UUID uuid) {
        return pendingInput.containsKey(uuid);
    }

    public void handleAnvilPrepare(PrepareAnvilEvent event) {
        if (!(event.getView() instanceof AnvilView anvilView)) return;
        if (!(anvilView.getPlayer() instanceof Player player)) return;

        PendingInput pending = pendingInput.get(player.getUniqueId());
        if (pending == null) return;

        // Keep lastTypedName fresh on every keystroke (including clearing stale values)
        String sanitized = sanitizePlayerName(anvilView.getRenameText());
        pending.setLastTypedName(sanitized);
    }

    public void clear(UUID uuid) {
        pendingInput.remove(uuid);
    }

    public boolean handleAnvilClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player actor)) return false;
        PendingInput pending = pendingInput.get(actor.getUniqueId());
        if (pending == null) return false;
        if (event.getView().getTopInventory().getType() != InventoryType.ANVIL) return false;

        event.setCancelled(true);

        // Only act on the result slot (slot 2)
        if (event.getRawSlot() != 2) return true;

        // Mark as confirmed so handleAnvilClose doesn't reopen
        pending.setConfirmed(true);
        pendingInput.remove(actor.getUniqueId());

        String inputName = resolveInputName(event.getView(), pending);

        if (inputName == null || inputName.isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                actor.closeInventory();
                removeTemporaryInputPaper(actor);
                actor.sendMessage(Utils.colorize("&cPlease type a valid player name in the anvil text box."));
                reopen(actor, pending.mode());
            });
            return true;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            actor.closeInventory();
            removeTemporaryInputPaper(actor);
        });
        submitInput(actor, pending.mode(), inputName);
        return true;
    }

    public void handleAnvilClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (event.getInventory().getType() != InventoryType.ANVIL) return;

        Bukkit.getScheduler().runTask(plugin, () -> removeTemporaryInputPaper(player));

        PendingInput pending = pendingInput.remove(player.getUniqueId());
        if (pending == null) return;

        // Click handler already processed this — do nothing
        if (pending.isConfirmed()) return;

        // Player pressed ESC (or closed without clicking result).
        // If they typed something, submit it; otherwise reopen.
        String inputName = resolveInputName(event.getView(), pending);
        if (inputName != null && !inputName.isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> submitInput(player, pending.mode(), inputName));
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> reopen(player, pending.mode()));
        }
    }

    private void submitInput(Player actor, InputMode mode, String inputName) {
        switch (mode) {
            case FRIEND_ADD -> handleFriendAdd(actor, inputName);
            case PARTY_INVITE -> handlePartyInvite(actor, inputName);
        }
    }

    private void openInputAnvil(Player player, InputMode mode) {
        clear(player.getUniqueId());
        player.closeInventory();

        org.bukkit.inventory.InventoryView anvilView = player.openAnvil(player.getLocation(), true);
        if (anvilView == null) {
            reopen(player, mode);
            return;
        }

        org.bukkit.inventory.Inventory inventory = anvilView.getTopInventory();
        ItemStack input = new ItemStack(Material.PAPER);
        input.editMeta(meta -> meta.displayName(
            Component.text("Enter Player Name", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)
        ));
        input.editMeta(meta -> meta.getPersistentDataContainer().set(
            new NamespacedKey(plugin, TEMP_INPUT_KEY),
            PersistentDataType.BYTE,
            (byte) 1
        ));
        inventory.setItem(0, input);

        pendingInput.put(player.getUniqueId(), new PendingInput(mode));
    }

    private void handleFriendAdd(Player actor, String targetName) {
        Player target = findOnlinePlayer(targetName);
        if (target == null) {
            actor.sendMessage(Utils.colorize("&cThat player must be online to receive a friend request."));
            new FriendGUI(plugin).open(actor);
            return;
        }

        boolean sent = plugin.getFriendManager().sendRequest(actor, target);
        if (!sent) {
            actor.sendMessage(Utils.colorize("&cCould not send friend request."));
            new FriendGUI(plugin).open(actor);
            return;
        }

        actor.sendMessage(Utils.colorize("&b[Friends] &aFriend request sent to &e" + target.getName()));

        Component clickAccept = Component.text("[Click here to accept]")
            .color(NamedTextColor.GREEN)
            .decorate(TextDecoration.UNDERLINED)
            .clickEvent(ClickEvent.runCommand("/friend accept " + actor.getName()));
        target.sendMessage(Utils.colorize("&b[Friends] &e" + actor.getName() + " &7sent you a request."));
        target.sendMessage(clickAccept);

        new FriendGUI(plugin).open(actor);
    }

    private void handlePartyInvite(Player actor, String targetName) {
        Player target = findOnlinePlayer(targetName);
        if (target == null) {
            actor.sendMessage(Utils.colorize("&cThat player is not online."));
            new PartyGUI(plugin).open(actor);
            return;
        }

        boolean invited = plugin.getPartyManager().invite(actor, target);
        if (!invited) {
            actor.sendMessage(Utils.colorize("&cCould not invite that player. Make sure they are not already in a party."));
            new PartyGUI(plugin).open(actor);
            return;
        }

        actor.sendMessage(Utils.colorize("&b[Party] &aInvited &e" + target.getName()));

        Component clickAccept = Component.text("[Click here to accept]")
            .color(NamedTextColor.GREEN)
            .decorate(TextDecoration.UNDERLINED)
            .clickEvent(ClickEvent.runCommand("/party accept " + actor.getName()));
        target.sendMessage(Utils.colorize("&b[Party] &e" + actor.getName() + " &7invited you to their party."));
        target.sendMessage(clickAccept);

        new PartyGUI(plugin).open(actor);
    }

    private void reopen(Player player, InputMode mode) {
        switch (mode) {
            case FRIEND_ADD -> new FriendGUI(plugin).open(player);
            case PARTY_INVITE -> new PartyGUI(plugin).open(player);
        }
    }

    private String sanitizePlayerName(String input) {
        if (input == null) return "";
        String sanitized = input.trim().replaceAll("[^A-Za-z0-9_]", "");
        if (sanitized.equalsIgnoreCase("EnterPlayerName")
            || sanitized.equalsIgnoreCase("TypePlayerNameHere")
            || sanitized.equalsIgnoreCase("Paper")) {
            return "";
        }
        if (sanitized.length() > 16) sanitized = sanitized.substring(0, 16);
        return sanitized;
    }

    private String resolveInputName(org.bukkit.inventory.InventoryView view, PendingInput pending) {
        String fromView = "";
        if (view instanceof AnvilView anvilView) {
            fromView = sanitizePlayerName(anvilView.getRenameText());
        }

        if (fromView.isEmpty()) {
            fromView = extractSanitizedNameFromItem(view.getItem(2));
        }

        if (fromView.isEmpty()) {
            fromView = extractSanitizedNameFromItem(view.getItem(0));
        }

        if (!fromView.isEmpty()) {
            pending.setLastTypedName(fromView);
            return fromView;
        }

        String cached = pending.lastTypedName();
        return cached == null ? "" : sanitizePlayerName(cached);
    }

    private String extractSanitizedNameFromItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return "";
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return "";

        if (meta.hasItemName()) {
            String fromItemName = sanitizePlayerName(meta.getItemName());
            if (!fromItemName.isEmpty()) return fromItemName;
        }

        if (meta.displayName() != null) {
            String fromDisplayName = sanitizePlayerName(
                PlainTextComponentSerializer.plainText().serialize(meta.displayName())
            );
            if (!fromDisplayName.isEmpty()) return fromDisplayName;
        }

        return "";
    }

    private Player findOnlinePlayer(String name) {
        if (name == null || name.isEmpty()) return null;

        String normalized = sanitizePlayerName(name);
        if (normalized.isEmpty()) return null;

        Player exact = Bukkit.getPlayerExact(normalized);
        if (exact != null) return exact;

        Player caseInsensitive = Bukkit.getOnlinePlayers().stream()
            .filter(p -> p.getName().equalsIgnoreCase(normalized))
            .findFirst()
            .orElse(null);
        if (caseInsensitive != null) return caseInsensitive;

        Player prefixMatch = null;
        String lower = normalized.toLowerCase();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getName().toLowerCase().startsWith(lower)) continue;
            if (prefixMatch != null) return null;
            prefixMatch = online;
        }
        return prefixMatch;
    }

    private void removeTemporaryInputPaper(Player player) {
        NamespacedKey key = new NamespacedKey(plugin, TEMP_INPUT_KEY);
        var inventory = player.getInventory();

        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!isTemporaryInputPaper(item, key)) continue;
            inventory.setItem(slot, null);
        }

        if (isTemporaryInputPaper(player.getItemOnCursor(), key)) {
            player.setItemOnCursor(null);
        }
    }

    private boolean isTemporaryInputPaper(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() != Material.PAPER) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        Byte marker = meta.getPersistentDataContainer().get(key, PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }

    private enum InputMode {
        FRIEND_ADD,
        PARTY_INVITE
    }

    private static final class PendingInput {
        private final InputMode mode;
        private String lastTypedName;
        private boolean confirmed = false;

        private PendingInput(InputMode mode) {
            this.mode = mode;
        }

        private InputMode mode() { return mode; }
        private String lastTypedName() { return lastTypedName; }
        private boolean isConfirmed() { return confirmed; }
        private void setLastTypedName(String name) { this.lastTypedName = name; }
        private void setConfirmed(boolean confirmed) { this.confirmed = confirmed; }
    }
}