package com.jasonzli.gameCore.minigames;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a minigame arena with all configuration data.
 * Backed by a YAML file in plugins/gameCore/arenas/<type>/<name>.yml
 */
public class Arena {

    private String name;
    private MinigameType type;
    private String worldName;
    private Location minBounds;
    private Location maxBounds;
    private Location spectatorSpawn;
    private List<Location> playerSpawns = new ArrayList<>();

    // Hide and seek specific
    private List<Location> hiderSpawns = new ArrayList<>();
    private Location seekerSpawn;
    private List<String> disguiseBlocks = new ArrayList<>();

    // TNT Run / Spleef specific
    private int deathY = Integer.MIN_VALUE;
    private List<Integer> floorLevels = new ArrayList<>(); // TNT Run floor Y levels

    private boolean enabled = false;
    private boolean runtimeInstance = false;
    private String templateWorldName;
    private File configFile;

    public Arena(String name, MinigameType type) {
        this.name = name;
        this.type = type;
    }

    // ---- Save/Load ----

    public void save(File file) throws IOException {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("name", name);
        cfg.set("minigame", type.name());
        cfg.set("world", worldName);
        cfg.set("enabled", enabled);

        if (minBounds != null) saveLocation(cfg, "bounds.min", minBounds);
        if (maxBounds != null) saveLocation(cfg, "bounds.max", maxBounds);
        if (spectatorSpawn != null) saveLocation(cfg, "spectator_spawn", spectatorSpawn);

        if (!playerSpawns.isEmpty()) {
            for (int i = 0; i < playerSpawns.size(); i++) {
                saveLocation(cfg, "player_spawns." + i, playerSpawns.get(i));
            }
        }

        if (type == MinigameType.HIDEANDSEEK) {
            for (int i = 0; i < hiderSpawns.size(); i++) {
                saveLocation(cfg, "hider_spawns." + i, hiderSpawns.get(i));
            }
            if (seekerSpawn != null) saveLocation(cfg, "seeker_spawn", seekerSpawn);
            cfg.set("disguise_blocks", disguiseBlocks);
        }

        if (type == MinigameType.TNTRUN) {
            cfg.set("death_y", deathY);
            cfg.set("floor_levels", floorLevels);
        }

        if (type == MinigameType.SPLEEF) {
            cfg.set("death_y", deathY);
        }

        cfg.save(file);
        this.configFile = file;
    }

    public static Arena load(File file) {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        String name = cfg.getString("name", file.getName().replace(".yml", ""));
        String typeStr = cfg.getString("minigame", "");
        MinigameType type;
        try {
            type = MinigameType.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
            return null;
        }

        Arena arena = new Arena(name, type);
        arena.configFile = file;
        arena.worldName = cfg.getString("world", "world");
        arena.enabled = cfg.getBoolean("enabled", false);

        World world = Bukkit.getWorld(arena.worldName);

        if (cfg.contains("bounds.min")) arena.minBounds = loadLocation(cfg, "bounds.min", world);
        if (cfg.contains("bounds.max")) arena.maxBounds = loadLocation(cfg, "bounds.max", world);
        if (cfg.contains("spectator_spawn")) arena.spectatorSpawn = loadLocation(cfg, "spectator_spawn", world);

        ConfigurationSection spawnsSection = cfg.getConfigurationSection("player_spawns");
        if (spawnsSection != null) {
            for (String key : spawnsSection.getKeys(false)) {
                Location loc = loadLocation(cfg, "player_spawns." + key, world);
                if (loc != null) arena.playerSpawns.add(loc);
            }
        }

        if (type == MinigameType.HIDEANDSEEK) {
            ConfigurationSection hiderSection = cfg.getConfigurationSection("hider_spawns");
            if (hiderSection != null) {
                for (String key : hiderSection.getKeys(false)) {
                    Location loc = loadLocation(cfg, "hider_spawns." + key, world);
                    if (loc != null) arena.hiderSpawns.add(loc);
                }
            }
            if (cfg.contains("seeker_spawn")) arena.seekerSpawn = loadLocation(cfg, "seeker_spawn", world);
            arena.disguiseBlocks = cfg.getStringList("disguise_blocks");
        }

        if (type == MinigameType.TNTRUN) {
            arena.deathY = cfg.getInt("death_y", Integer.MIN_VALUE);
            arena.floorLevels = cfg.getIntegerList("floor_levels");
        }

        if (type == MinigameType.SPLEEF) {
            arena.deathY = cfg.getInt("death_y", Integer.MIN_VALUE);
        }

        return arena;
    }

    private static void saveLocation(YamlConfiguration cfg, String path, Location loc) {
        cfg.set(path + ".x", loc.getX());
        cfg.set(path + ".y", loc.getY());
        cfg.set(path + ".z", loc.getZ());
        cfg.set(path + ".yaw", loc.getYaw());
        cfg.set(path + ".pitch", loc.getPitch());
    }

    private static Location loadLocation(YamlConfiguration cfg, String path, World world) {
        if (!cfg.contains(path + ".x")) return null;
        double x = cfg.getDouble(path + ".x");
        double y = cfg.getDouble(path + ".y");
        double z = cfg.getDouble(path + ".z");
        float yaw = (float) cfg.getDouble(path + ".yaw", 0);
        float pitch = (float) cfg.getDouble(path + ".pitch", 0);
        return new Location(world, x, y, z, yaw, pitch);
    }

    // ---- Validation ----

    /**
     * Returns true if the arena has all required fields set (regardless of enabled flag).
     * Used by the setup wizard to check completion.
     */
    public boolean isComplete() {
        if (worldName == null || worldName.isEmpty()) return false;
        if (minBounds == null || maxBounds == null) return false;
        if (spectatorSpawn == null) return false;
        return switch (type) {
            case HIDEANDSEEK -> !hiderSpawns.isEmpty() && seekerSpawn != null && !disguiseBlocks.isEmpty();
            case TNTRUN -> !playerSpawns.isEmpty() && !floorLevels.isEmpty() && deathY != Integer.MIN_VALUE;
            case SPLEEF -> !playerSpawns.isEmpty() && deathY != Integer.MIN_VALUE;
        };
    }

    /**
     * Returns true if the arena is enabled, complete, and its world is loaded.
     * Used by MinigameManager to decide whether the arena can host games.
     */
    public boolean isValid() {
        return enabled && worldName != null && Bukkit.getWorld(worldName) != null && isComplete();
    }

    // ---- Lazy world resolution ----

    /**
     * If a stored Location was created when the world wasn't loaded yet (world == null),
     * try to resolve it now. Returns null if the world is still not available.
     */
    private Location resolved(Location loc) {
        if (loc == null) return null;
        if (loc.getWorld() != null) return loc;
        World w = Bukkit.getWorld(worldName);
        if (w != null) loc.setWorld(w);
        return loc.getWorld() != null ? loc : null;
    }

    private List<Location> resolvedList(List<Location> locs) {
        locs.replaceAll(this::resolved);
        locs.removeIf(java.util.Objects::isNull);
        return locs;
    }

    public Arena createRuntimeCopy(String runtimeWorldName) {
        Arena copy = new Arena(name, type);
        copy.worldName = runtimeWorldName;
        copy.enabled = true;
        copy.runtimeInstance = true;
        copy.templateWorldName = this.worldName;

        copy.minBounds = cloneLocationWithWorld(this.minBounds, runtimeWorldName);
        copy.maxBounds = cloneLocationWithWorld(this.maxBounds, runtimeWorldName);
        copy.spectatorSpawn = cloneLocationWithWorld(this.spectatorSpawn, runtimeWorldName);
        copy.playerSpawns = cloneLocationListWithWorld(this.playerSpawns, runtimeWorldName);
        copy.hiderSpawns = cloneLocationListWithWorld(this.hiderSpawns, runtimeWorldName);
        copy.seekerSpawn = cloneLocationWithWorld(this.seekerSpawn, runtimeWorldName);
        copy.disguiseBlocks = new ArrayList<>(this.disguiseBlocks);
        copy.deathY = this.deathY;
        copy.floorLevels = new ArrayList<>(this.floorLevels);

        return copy;
    }

    private Location cloneLocationWithWorld(Location source, String worldName) {
        if (source == null) return null;
        World world = Bukkit.getWorld(worldName);
        return new Location(world, source.getX(), source.getY(), source.getZ(), source.getYaw(), source.getPitch());
    }

    private List<Location> cloneLocationListWithWorld(List<Location> source, String worldName) {
        List<Location> out = new ArrayList<>();
        for (Location loc : source) {
            Location cloned = cloneLocationWithWorld(loc, worldName);
            if (cloned != null) out.add(cloned);
        }
        return out;
    }

    // ---- Getters/Setters ----

    public String getName() { return name; }
    public MinigameType getType() { return type; }
    public String getWorldName() { return worldName; }
    public void setWorldName(String worldName) { this.worldName = worldName; }
    public Location getMinBounds() { return resolved(minBounds); }
    public void setMinBounds(Location minBounds) { this.minBounds = minBounds; }
    public Location getMaxBounds() { return resolved(maxBounds); }
    public void setMaxBounds(Location maxBounds) { this.maxBounds = maxBounds; }
    public Location getSpectatorSpawn() { return resolved(spectatorSpawn); }
    public void setSpectatorSpawn(Location spectatorSpawn) { this.spectatorSpawn = spectatorSpawn; }
    public List<Location> getPlayerSpawns() { return resolvedList(playerSpawns); }
    public List<Location> getHiderSpawns() { return resolvedList(hiderSpawns); }
    public Location getSeekerSpawn() { return resolved(seekerSpawn); }
    public void setSeekerSpawn(Location seekerSpawn) { this.seekerSpawn = seekerSpawn; }
    public List<String> getDisguiseBlocks() { return disguiseBlocks; }
    public int getDeathY() { return deathY; }
    public void setDeathY(int deathY) { this.deathY = deathY; }
    public List<Integer> getFloorLevels() { return floorLevels; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isRuntimeInstance() { return runtimeInstance; }
    public String getTemplateWorldName() { return templateWorldName; }
    public File getConfigFile() { return configFile; }
    public void setConfigFile(File configFile) { this.configFile = configFile; }

    public World getWorld() {
        return Bukkit.getWorld(worldName != null ? worldName : "world");
    }
}
