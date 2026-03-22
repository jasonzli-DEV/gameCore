package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;

public class PartyManager {

    private final GameCore plugin;
    private final Map<UUID, Party> partyByMember = new HashMap<>();
    private final Map<UUID, Set<UUID>> pendingInvites = new HashMap<>();

    public PartyManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public Party getParty(UUID member) {
        return partyByMember.get(member);
    }

    public boolean isLeader(UUID member) {
        Party party = getParty(member);
        return party != null && party.leader().equals(member);
    }

    public Party createParty(Player leader) {
        Party current = getParty(leader.getUniqueId());
        if (current != null) return current;
        Party party = new Party(leader.getUniqueId());
        party.members().add(leader.getUniqueId());
        partyByMember.put(leader.getUniqueId(), party);
        return party;
    }

    public boolean invite(Player inviter, Player target) {
        if (inviter.getUniqueId().equals(target.getUniqueId())) return false;
        Party party = getParty(inviter.getUniqueId());
        if (party == null) party = createParty(inviter);
        if (!party.leader().equals(inviter.getUniqueId())) return false;
        if (partyByMember.containsKey(target.getUniqueId())) return false;
        pendingInvites.computeIfAbsent(target.getUniqueId(), k -> new HashSet<>()).add(inviter.getUniqueId());
        return true;
    }

    public boolean acceptInvite(Player target, UUID inviter) {
        Set<UUID> invites = pendingInvites.get(target.getUniqueId());
        if (invites == null || !invites.remove(inviter)) return false;
        if (invites.isEmpty()) pendingInvites.remove(target.getUniqueId());

        Player inviterPlayer = Bukkit.getPlayer(inviter);
        if (inviterPlayer == null) return false;
        Party party = getParty(inviter);
        if (party == null) party = createParty(inviterPlayer);

        if (!party.leader().equals(inviter)) return false;
        if (partyByMember.containsKey(target.getUniqueId())) return false;

        party.members().add(target.getUniqueId());
        partyByMember.put(target.getUniqueId(), party);
        broadcast(party, "&b[Party] &e" + target.getName() + " joined the party.");
        return true;
    }

    public boolean leave(UUID member) {
        Party party = getParty(member);
        if (party == null) return false;

        if (party.leader().equals(member)) {
            if (party.members().size() == 1) {
                removeParty(party);
                return true;
            }
            UUID newLeader = party.members().stream().filter(u -> !u.equals(member)).findFirst().orElse(null);
            if (newLeader == null) {
                removeParty(party);
                return true;
            }
            Party updated = new Party(newLeader);
            updated.members().addAll(party.members());
            updated.members().remove(member);
            rewriteParty(updated);
            partyByMember.remove(member);
            broadcast(updated, "&b[Party] &eLeader left. New leader: &b" + nameOf(newLeader) + "&e.");
            return true;
        }

        party.members().remove(member);
        partyByMember.remove(member);
        broadcast(party, "&b[Party] &e" + nameOf(member) + " left the party.");
        return true;
    }

    public boolean disband(UUID leader) {
        Party party = getParty(leader);
        if (party == null || !party.leader().equals(leader)) return false;
        broadcast(party, "&b[Party] &cParty disbanded.");
        removeParty(party);
        return true;
    }

    public boolean kick(UUID leader, UUID target) {
        Party party = getParty(leader);
        if (party == null || !party.leader().equals(leader) || !party.members().contains(target) || target.equals(leader)) {
            return false;
        }
        party.members().remove(target);
        partyByMember.remove(target);
        broadcast(party, "&b[Party] &e" + nameOf(target) + " was kicked.");
        Player kicked = Bukkit.getPlayer(target);
        if (kicked != null) kicked.sendMessage(Utils.colorize("&b[Party] &cYou were kicked from the party."));
        return true;
    }

    public List<Player> getOnlineMembersInParty(UUID member) {
        Party party = getParty(member);
        if (party == null) return List.of();
        return party.members().stream()
            .map(Bukkit::getPlayer)
            .filter(Objects::nonNull)
            .toList();
    }

    public Set<UUID> getPendingInvites(UUID target) {
        return new LinkedHashSet<>(pendingInvites.getOrDefault(target, Set.of()));
    }

    public void cleanupPlayer(UUID uuid) {
        pendingInvites.remove(uuid);
        pendingInvites.values().forEach(set -> set.remove(uuid));
    }

    private void removeParty(Party party) {
        for (UUID member : new HashSet<>(party.members())) {
            partyByMember.remove(member);
        }
    }

    private void rewriteParty(Party party) {
        for (UUID member : party.members()) {
            partyByMember.put(member, party);
        }
    }

    private void broadcast(Party party, String message) {
        for (UUID member : party.members()) {
            Player online = Bukkit.getPlayer(member);
            if (online != null) online.sendMessage(Utils.colorize(message));
        }
    }

    private String nameOf(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString();
    }

    public record Party(UUID leader, Set<UUID> members) {
        public Party(UUID leader) {
            this(leader, new LinkedHashSet<>());
        }
    }
}
