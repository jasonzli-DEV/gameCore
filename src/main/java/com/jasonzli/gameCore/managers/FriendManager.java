package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;

public class FriendManager {

    private final GameCore plugin;
    private final Map<UUID, Set<UUID>> pendingRequests = new HashMap<>();

    public FriendManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public boolean sendRequest(Player from, Player to) {
        if (from.getUniqueId().equals(to.getUniqueId())) return false;
        if (plugin.getDatabaseManager().areFriends(from.getUniqueId(), to.getUniqueId())) return false;
        pendingRequests.computeIfAbsent(to.getUniqueId(), k -> new HashSet<>()).add(from.getUniqueId());
        return true;
    }

    public boolean hasPendingRequest(UUID target, UUID requester) {
        return pendingRequests.getOrDefault(target, Set.of()).contains(requester);
    }

    public boolean acceptRequest(UUID target, UUID requester) {
        Set<UUID> reqs = pendingRequests.get(target);
        if (reqs == null || !reqs.remove(requester)) return false;
        if (reqs.isEmpty()) pendingRequests.remove(target);
        return plugin.getDatabaseManager().addFriend(target, requester);
    }

    public boolean denyRequest(UUID target, UUID requester) {
        Set<UUID> reqs = pendingRequests.get(target);
        if (reqs == null || !reqs.remove(requester)) return false;
        if (reqs.isEmpty()) pendingRequests.remove(target);
        return true;
    }

    public Set<UUID> getPendingRequests(UUID target) {
        return new LinkedHashSet<>(pendingRequests.getOrDefault(target, Set.of()));
    }

    public List<UUID> getFriends(UUID uuid) {
        return plugin.getDatabaseManager().getFriends(uuid);
    }

    public boolean removeFriend(UUID uuid, UUID other) {
        return plugin.getDatabaseManager().removeFriend(uuid, other);
    }

    public String getPlayerActivity(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online == null) return "Offline";
        var game = plugin.getMinigameManager().getGameForPlayer(online);
        if (game == null) return "In lobby";
        return "Playing " + game.getType().getDisplayName();
    }
}
