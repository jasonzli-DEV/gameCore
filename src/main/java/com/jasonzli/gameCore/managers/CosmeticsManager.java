package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.database.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class CosmeticsManager {

    private final GameCore plugin;

    // Active trail particle tasks: uuid -> task
    private final Map<UUID, BukkitTask> trailTasks = new HashMap<>();

    // Current selections (cached from DB)
    private final Map<UUID, String> chatColors = new HashMap<>();
    private final Map<UUID, String> trails     = new HashMap<>();
    private final Map<UUID, String> chatTags   = new HashMap<>();

    public CosmeticsManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public void loadPlayer(Player player) {
        DatabaseManager.PlayerData data = plugin.getDatabaseManager().getPlayerData(player.getUniqueId());
        if (data != null) {
            chatColors.put(player.getUniqueId(), data.chatColor());
            trails.put(player.getUniqueId(), data.trail());
            chatTags.put(player.getUniqueId(), data.chatTag());
        } else {
            chatColors.put(player.getUniqueId(), "WHITE");
            trails.put(player.getUniqueId(), "NONE");
            chatTags.put(player.getUniqueId(), "NONE");
        }
        startTrailTask(player);
    }

    public void unloadPlayer(UUID uuid) {
        stopTrailTask(uuid);
        chatColors.remove(uuid);
        trails.remove(uuid);
        chatTags.remove(uuid);
    }

    // ── Getters ──────────────────────────────────────────────────

    public String getChatColor(UUID uuid) {
        return chatColors.getOrDefault(uuid, "WHITE");
    }

    public TextColor getChatTextColor(UUID uuid) {
        return switch (getChatColor(uuid)) {
            case "YELLOW"       -> NamedTextColor.YELLOW;
            case "GREEN"        -> NamedTextColor.GREEN;
            case "AQUA"         -> NamedTextColor.AQUA;
            case "LIGHT_PURPLE" -> NamedTextColor.LIGHT_PURPLE;
            case "GOLD"         -> NamedTextColor.GOLD;
            case "RED"          -> NamedTextColor.RED;
            case "DARK_PURPLE"  -> NamedTextColor.DARK_PURPLE;
            case "DARK_AQUA"    -> NamedTextColor.DARK_AQUA;
            default             -> NamedTextColor.WHITE;
        };
    }

    public String getTrail(UUID uuid) {
        return trails.getOrDefault(uuid, "NONE");
    }

    public String getChatTag(UUID uuid) {
        return chatTags.getOrDefault(uuid, "NONE");
    }

    /**
     * Returns the chat tag as a colored Adventure Component (e.g. "[Flame] ")
     * or an empty Component if the player has no tag selected.
     */
    public Component formatChatTag(UUID uuid) {
        String tag = getChatTag(uuid);
        if (tag.equals("NONE")) return Component.empty();
        return switch (tag) {
            case "FLAME"   -> Utils.colorize("&c[&6Flame&c] ");
            case "STORM"   -> Utils.colorize("&9[&bStorm&9] ");
            case "SHADOW"  -> Utils.colorize("&8[Shadow] ");
            case "CRYSTAL" -> Utils.colorize("&b[&fCrystal&b] ");
            case "ELITE"   -> Utils.colorize("&4[&cElite&4] ");
            case "LEGEND"  -> Utils.colorize("&5[&dLegend&5] ");
            case "OMEGA"   -> Utils.colorize("&6[&eOmega&6] ");
            case "GALAXY"  -> Utils.colorize("&5[&dGalaxy&5] ");
            default        -> Component.empty();
        };
    }

    /** Returns the raw display string of a tag (used in GUI lore). */
    public static String tagDisplayString(String tag) {
        return switch (tag) {
            case "FLAME"   -> "&c[&6Flame&c]";
            case "STORM"   -> "&9[&bStorm&9]";
            case "SHADOW"  -> "&8[Shadow]";
            case "CRYSTAL" -> "&b[&fCrystal&b]";
            case "ELITE"   -> "&4[&cElite&4]";
            case "LEGEND"  -> "&5[&dLegend&5]";
            case "OMEGA"   -> "&6[&eOmega&6]";
            case "GALAXY"  -> "&5[&dGalaxy&5]";
            default        -> "None";
        };
    }

    // ── Setters ──────────────────────────────────────────────────

    public void setChatColor(Player player, String color) {
        chatColors.put(player.getUniqueId(), color);
        plugin.getDatabaseManager().setChatColor(player.getUniqueId(), color);
    }

    public void setTrail(Player player, String trail) {
        trails.put(player.getUniqueId(), trail);
        plugin.getDatabaseManager().setTrail(player.getUniqueId(), trail);
        stopTrailTask(player.getUniqueId());
        startTrailTask(player);
    }

    public void setChatTag(Player player, String tag) {
        chatTags.put(player.getUniqueId(), tag);
        plugin.getDatabaseManager().setChatTag(player.getUniqueId(), tag);
    }

    // ── Unlock lists (for GUI) ────────────────────────────────────

    public List<String> getUnlockedChatColors(int level) {
        List<String> unlocked = new ArrayList<>();
        var section = plugin.getConfigManager().getRaw().getConfigurationSection("cosmetics.chat-colors");
        if (section == null) return unlocked;
        for (String key : section.getKeys(false)) {
            if (level >= Integer.parseInt(key))
                unlocked.add(section.getString(key, "WHITE"));
        }
        return unlocked;
    }

    public List<String> getUnlockedTrails(int level) {
        List<String> unlocked = new ArrayList<>();
        unlocked.add("NONE");
        var section = plugin.getConfigManager().getRaw().getConfigurationSection("cosmetics.trails");
        if (section == null) return unlocked;
        for (String key : section.getKeys(false)) {
            if (level >= Integer.parseInt(key))
                unlocked.add(section.getString(key, "NONE"));
        }
        return unlocked;
    }

    public List<String> getUnlockedChatTags(int level) {
        List<String> unlocked = new ArrayList<>();
        unlocked.add("NONE");
        var section = plugin.getConfigManager().getRaw().getConfigurationSection("cosmetics.chat-tags");
        if (section == null) return unlocked;
        for (String key : section.getKeys(false)) {
            if (level >= Integer.parseInt(key))
                unlocked.add(section.getString(key, "NONE"));
        }
        return unlocked;
    }

    // ── Trail tasks ───────────────────────────────────────────────

    private void startTrailTask(Player player) {
        String trail = trails.getOrDefault(player.getUniqueId(), "NONE");
        if (trail.equals("NONE")) return;
        Location[] prevLoc = {player.getLocation().clone()};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) return;
            Location current = player.getLocation();
            if (current.getWorld() == prevLoc[0].getWorld()
                    && current.distanceSquared(prevLoc[0]) > 0.01) {
                spawnTrailParticle(prevLoc[0].clone().add(0, 0.1, 0), trail);
                prevLoc[0] = current.clone();
            }
        }, 0L, 3L);
        trailTasks.put(player.getUniqueId(), task);
    }

    private void spawnTrailParticle(Location loc, String trail) {
        switch (trail) {
            case "FLAME"     -> loc.getWorld().spawnParticle(Particle.FLAME, loc, 3, 0.15, 0.15, 0.15, 0.01);
            case "HEART"     -> loc.getWorld().spawnParticle(Particle.HEART, loc, 1, 0.3, 0.3, 0.3, 0);
            case "ENCHANT"   -> loc.getWorld().spawnParticle(Particle.ENCHANT, loc, 5, 0.5, 0.5, 0.5, 0.5);
            case "PORTAL"    -> loc.getWorld().spawnParticle(Particle.PORTAL, loc, 5, 0.3, 0.5, 0.3, 0.1);
            case "TOTEM"     -> loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc, 3, 0.2, 0.5, 0.2, 0.05);
            case "SNOWFLAKE" -> loc.getWorld().spawnParticle(Particle.SNOWFLAKE, loc, 4, 0.2, 0.2, 0.2, 0.01);
            case "NOTE"      -> loc.getWorld().spawnParticle(Particle.NOTE, loc, 2, 0.5, 0.3, 0.5, 1.0);
            case "SMOKE"     -> loc.getWorld().spawnParticle(Particle.LARGE_SMOKE, loc, 3, 0.2, 0.3, 0.2, 0.02);
            default -> {}
        }
    }

    private void stopTrailTask(UUID uuid) {
        BukkitTask t = trailTasks.remove(uuid);
        if (t != null) t.cancel();
    }

    public void stopParticleTasks(UUID uuid) {
        stopTrailTask(uuid);
    }

    public void stopAllTasks() {
        trailTasks.values().forEach(BukkitTask::cancel);
        trailTasks.clear();
    }
}
