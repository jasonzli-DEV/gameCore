package com.jasonzli.gameCore.config;

import com.jasonzli.gameCore.GameCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public class ConfigManager {

    private final GameCore plugin;
    private FileConfiguration config;

    public ConfigManager(GameCore plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        this.config = plugin.getConfig();
    }

    public String getServerName() {
        return config.getString("server-name", "gameCore");
    }

    public String getPrefix() {
        return config.getString("prefix", "&8[&bgameCore&8]&r");
    }

    public Location getLobbySpawn() {
        String worldName = config.getString("lobby.spawn.world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) world = Bukkit.getWorlds().get(0);
        double x = config.getDouble("lobby.spawn.x", 0.5);
        double y = config.getDouble("lobby.spawn.y", 64.0);
        double z = config.getDouble("lobby.spawn.z", 0.5);
        float yaw = (float) config.getDouble("lobby.spawn.yaw", 0.0);
        float pitch = (float) config.getDouble("lobby.spawn.pitch", 0.0);
        return new Location(world, x, y, z, yaw, pitch);
    }

    public void setLobbySpawn(Location location) {
        config.set("lobby.spawn.world", location.getWorld().getName());
        config.set("lobby.spawn.x", location.getX());
        config.set("lobby.spawn.y", location.getY());
        config.set("lobby.spawn.z", location.getZ());
        config.set("lobby.spawn.yaw", location.getYaw());
        config.set("lobby.spawn.pitch", location.getPitch());
        plugin.saveConfig();
    }

    public int getQueueCountdown() {
        return config.getInt("queue.countdown", 15);
    }

    public int getMinPlayers() {
        return config.getInt("queue.min-players", 2);
    }

    public int getMaxPlayers(String game) {
        return config.getInt("queue.max-players." + game.toLowerCase(), 8);
    }

    public String getFullGameBehavior() {
        return config.getString("queue.full-game-behavior", "NEW_ARENA");
    }

    public int getHiderHeadStart() {
        return config.getInt("games.hideandseek.hider-head-start", 20);
    }

    public int getSeekerCount() {
        return config.getInt("games.hideandseek.seeker-count", 1);
    }

    public int getGameTimeLimit(String game) {
        return config.getInt("games." + game.toLowerCase() + ".time-limit", 300);
    }

    public int getXPReward(String game, String type) {
        return config.getInt("games." + game.toLowerCase() + ".xp." + type, 0);
    }

    public int getTNTBlockFallDelay() {
        return config.getInt("games.tntrun.block-fall-delay", 5);
    }

    public int getTNTSpeedAmplifier() {
        return config.getInt("games.tntrun.speed-amplifier", 0);
    }

    public int getTNTJumpAmplifier() {
        return config.getInt("games.tntrun.jump-amplifier", 0);
    }

    public long getXPBase() {
        return config.getLong("xp.base", 50L);
    }

    public int getMaxLevel() {
        return config.getInt("xp.max-level", 50);
    }

    /**
     * Returns total XP required to be at the given level.
     * Formula: base * level * (level - 1)
     */
    public long getXPForLevel(int level) {
        if (level <= 1) return 0;
        long base = getXPBase();
        return base * level * (level - 1);
    }

    public boolean isScoreboardEnabled() {
        return config.getBoolean("scoreboard.enabled", true);
    }

    public String getScoreboardTitle() {
        return config.getString("scoreboard.title", "&b&lgameCore");
    }

    public int getScoreboardUpdateInterval() {
        return config.getInt("scoreboard.update-interval", 10);
    }

    public boolean isScoreboardShowNumbers() {
        return config.getBoolean("scoreboard.show-numbers", false);
    }

    public boolean isTablistEnabled() {
        return config.getBoolean("tablist.enabled", true);
    }

    public String getTabHeader() {
        return config.getString("tablist.header", "\n&b&lgameCore\n");
    }

    public String getTabFooter() {
        return config.getString("tablist.footer", "\n&7Play minigames and earn XP!\n");
    }

    public FileConfiguration getRaw() {
        return config;
    }

    // ---- Welcome message ----

    public boolean isWelcomeEnabled() {
        return config.getBoolean("welcome.enabled", true);
    }

    public String getWelcomeTitle() {
        return config.getString("welcome.title", "&b&lWelcome!");
    }

    public String getWelcomeSubtitle() {
        return config.getString("welcome.subtitle", "");
    }

    public List<String> getWelcomeMessages() {
        return config.getStringList("welcome.messages");
    }

    /**
     * Returns the level required to unlock a given cosmetic value.
     * Category is e.g. "chat-colors", "trails", "auras".
     */
    public int getUnlockLevel(String category, String value) {
        var section = config.getConfigurationSection("cosmetics." + category);
        if (section == null) {
            var defaults = config.getDefaults();
            if (defaults != null) section = defaults.getConfigurationSection("cosmetics." + category);
        }
        if (section == null) return 99;
        for (String key : section.getKeys(false)) {
            if (value.equalsIgnoreCase(section.getString(key))) {
                try { return Integer.parseInt(key); } catch (NumberFormatException e) { return 99; }
            }
        }
        return 99;
    }
}
