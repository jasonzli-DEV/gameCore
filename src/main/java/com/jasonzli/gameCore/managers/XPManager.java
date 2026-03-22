package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.database.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class XPManager {

    private final GameCore plugin;
    // In-memory cache: uuid -> [xp, level]
    private final Map<UUID, long[]> cache = new HashMap<>();

    public XPManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public void loadPlayer(Player player) {
        DatabaseManager.PlayerData data = plugin.getDatabaseManager().getPlayerData(player.getUniqueId());
        if (data != null) {
            cache.put(player.getUniqueId(), new long[]{data.xp(), data.level()});
        } else {
            cache.put(player.getUniqueId(), new long[]{0, 1});
        }
    }

    public void unloadPlayer(UUID uuid) {
        cache.remove(uuid);
    }

    public long getXP(UUID uuid) {
        long[] entry = cache.get(uuid);
        return entry != null ? entry[0] : 0;
    }

    public int getLevel(UUID uuid) {
        long[] entry = cache.get(uuid);
        return entry != null ? (int) entry[1] : 1;
    }

    /** Award XP and check for level up. Notifies the player. */
    public void addXP(Player player, long amount) {
        UUID uuid = player.getUniqueId();
        long[] entry = cache.computeIfAbsent(uuid, k -> new long[]{0, 1});
        entry[0] += amount;
        plugin.getDatabaseManager().setXP(uuid, entry[0]);

        // Notify player via action bar
        player.sendActionBar(Component.text("+" + amount + " XP", NamedTextColor.YELLOW));

        // Check for level up
        checkLevelUp(player, entry);
    }

    /** Subtract XP and recalculate level down if needed. */
    public void removeXP(Player player, long amount) {
        UUID uuid = player.getUniqueId();
        long[] entry = cache.computeIfAbsent(uuid, k -> new long[]{0, 1});
        entry[0] = Math.max(0, entry[0] - amount);
        recalcLevel(entry);
        plugin.getDatabaseManager().setXP(uuid, entry[0]);
        plugin.getDatabaseManager().setLevel(uuid, (int) entry[1]);
    }

    /** Set total XP to an exact value and recalculate level. */
    public void setXP(Player player, long amount) {
        UUID uuid = player.getUniqueId();
        long[] entry = cache.computeIfAbsent(uuid, k -> new long[]{0, 1});
        entry[0] = Math.max(0, amount);
        recalcLevel(entry);
        plugin.getDatabaseManager().setXP(uuid, entry[0]);
        plugin.getDatabaseManager().setLevel(uuid, (int) entry[1]);
    }

    /** Set the player's level exactly, adjusting XP to the start of that level. */
    public void setLevel(Player player, int level) {
        int maxLevel = plugin.getConfigManager().getMaxLevel();
        level = Math.max(1, Math.min(level, maxLevel));
        UUID uuid = player.getUniqueId();
        long[] entry = cache.computeIfAbsent(uuid, k -> new long[]{0, 1});
        entry[1] = level;
        entry[0] = plugin.getConfigManager().getXPForLevel(level);
        plugin.getDatabaseManager().setXP(uuid, entry[0]);
        plugin.getDatabaseManager().setLevel(uuid, level);
    }

    /** Recalculate level from current XP. */
    private void recalcLevel(long[] entry) {
        int maxLevel = plugin.getConfigManager().getMaxLevel();
        int level = 1;
        while (level < maxLevel
                && entry[0] >= plugin.getConfigManager().getXPForLevel(level + 1)) {
            level++;
        }
        entry[1] = level;
    }

    private void checkLevelUp(Player player, long[] entry) {
        int maxLevel = plugin.getConfigManager().getMaxLevel();
        boolean leveledUp = false;

        while (entry[1] < maxLevel) {
            long nextLevelXP = plugin.getConfigManager().getXPForLevel((int) entry[1] + 1);
            if (entry[0] >= nextLevelXP) {
                entry[1]++;
                leveledUp = true;
            } else {
                break;
            }
        }

        if (leveledUp) {
            plugin.getDatabaseManager().setLevel(player.getUniqueId(), (int) entry[1]);
            // Show level up title
            Title title = Title.title(
                Utils.colorize("&6&lLEVEL UP!"),
                Utils.colorize("&eYou are now level &6&l" + (int) entry[1] + "&e!"),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(2), Duration.ofMillis(500))
            );
            player.showTitle(title);
            player.sendMessage(Utils.colorize("&6[gameCore] &eCongratulations! You reached &6Level " + (int) entry[1] + "&e!"));
        }
    }

    /** Returns XP needed to reach next level from current level */
    public long getXPToNextLevel(UUID uuid) {
        int level = getLevel(uuid);
        int maxLevel = plugin.getConfigManager().getMaxLevel();
        if (level >= maxLevel) return 0;
        long nextLevelXP = plugin.getConfigManager().getXPForLevel(level + 1);
        long currentXP = getXP(uuid);
        return Math.max(0, nextLevelXP - currentXP);
    }

    /** Returns XP progress toward next level (0.0 to 1.0) */
    public double getLevelProgress(UUID uuid) {
        int level = getLevel(uuid);
        int maxLevel = plugin.getConfigManager().getMaxLevel();
        if (level >= maxLevel) return 1.0;
        long currentLevelXP = plugin.getConfigManager().getXPForLevel(level);
        long nextLevelXP = plugin.getConfigManager().getXPForLevel(level + 1);
        long currentXP = getXP(uuid);
        if (nextLevelXP == currentLevelXP) return 1.0;
        return (double) (currentXP - currentLevelXP) / (nextLevelXP - currentLevelXP);
    }
}
