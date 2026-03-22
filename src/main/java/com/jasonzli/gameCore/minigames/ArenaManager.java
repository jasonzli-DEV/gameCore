package com.jasonzli.gameCore.minigames;

import com.jasonzli.gameCore.GameCore;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Loads and stores all arena configurations from disk.
 */
public class ArenaManager {

    private final GameCore plugin;
    // type -> list of arenas
    private final Map<MinigameType, List<Arena>> arenas = new HashMap<>();

    public ArenaManager(GameCore plugin) {
        this.plugin = plugin;
        for (MinigameType type : MinigameType.values()) {
            arenas.put(type, new ArrayList<>());
        }
    }

    public void loadAll() {
        for (MinigameType type : MinigameType.values()) {
            arenas.get(type).clear();
            File dir = getArenaDir(type);
            if (!dir.exists()) {
                dir.mkdirs();
                continue;
            }
            File[] files = dir.listFiles((d, name) -> name.endsWith(".yml"));
            if (files == null) continue;
            for (File file : files) {
                Arena arena = Arena.load(file);
                if (arena != null) {
                    arenas.get(type).add(arena);
                    plugin.getLogger().info("Loaded arena: " + arena.getName() + " [" + type.name() + "]");
                    // Auto-load the arena world if the arena is enabled and the world isn't loaded yet
                    if (arena.isEnabled() && arena.isComplete()
                            && arena.getWorldName() != null
                            && Bukkit.getWorld(arena.getWorldName()) == null) {
                        plugin.getLogger().info("Auto-loading world '" + arena.getWorldName()
                                + "' for arena " + arena.getName());
                        Bukkit.createWorld(new WorldCreator(arena.getWorldName()));
                    }
                } else {
                    plugin.getLogger().warning("Failed to load arena from: " + file.getName());
                }
            }
        }
    }

    public void saveArena(Arena arena) {
        File dir = getArenaDir(arena.getType());
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, arena.getName() + ".yml");
        arena.setConfigFile(file);
        try {
            arena.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save arena: " + arena.getName(), e);
        }
        // Add to list if not already present
        List<Arena> list = arenas.get(arena.getType());
        list.removeIf(a -> a.getName().equalsIgnoreCase(arena.getName()));
        list.add(arena);
    }

    public void deleteArena(Arena arena) {
        arenas.get(arena.getType()).remove(arena);
        File file = arena.getConfigFile();
        if (file != null && file.exists()) file.delete();
    }

    public List<Arena> getArenas(MinigameType type) {
        return arenas.getOrDefault(type, new ArrayList<>());
    }

    /** Returns only enabled and valid arenas */
    public List<Arena> getValidArenas(MinigameType type) {
        return arenas.getOrDefault(type, new ArrayList<>()).stream()
            .filter(Arena::isValid)
            .toList();
    }

    public Arena getArena(MinigameType type, String name) {
        return arenas.getOrDefault(type, new ArrayList<>()).stream()
            .filter(a -> a.getName().equalsIgnoreCase(name))
            .findFirst()
            .orElse(null);
    }

    public Arena createRuntimeArena(Arena template) {
        if (template == null || template.getWorldName() == null || template.getWorldName().isEmpty()) {
            return template;
        }

        String runtimeWorldName = "gc_" + template.getWorldName() + "_" + UUID.randomUUID().toString().substring(0, 8);
        File worldContainer = Bukkit.getWorldContainer();
        File sourceDir = new File(worldContainer, template.getWorldName());
        File targetDir = new File(worldContainer, runtimeWorldName);

        if (!sourceDir.exists()) {
            plugin.getLogger().warning("Template world folder not found for arena " + template.getName() + ": " + sourceDir.getAbsolutePath());
            return template;
        }

        try {
            copyWorldDirectory(sourceDir.toPath(), targetDir.toPath());
            World runtimeWorld = Bukkit.createWorld(new WorldCreator(runtimeWorldName));
            if (runtimeWorld == null) {
                plugin.getLogger().warning("Failed to create runtime world: " + runtimeWorldName);
                deleteDirectory(targetDir.toPath());
                return template;
            }
            runtimeWorld.setAutoSave(false);
            return template.createRuntimeCopy(runtimeWorldName);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to create runtime arena world for " + template.getName(), e);
            try {
                deleteDirectory(targetDir.toPath());
            } catch (IOException ignored) {
            }
            return template;
        }
    }

    public void releaseRuntimeArena(Arena arena) {
        if (arena == null || !arena.isRuntimeInstance()) return;
        String worldName = arena.getWorldName();
        scheduleRuntimeWorldDelete(worldName, 0);
    }

    private void scheduleRuntimeWorldDelete(String worldName, int attempt) {
        final int maxAttempts = 20;
        final long retryDelayTicks = 40L;

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                world.setAutoSave(false);
                boolean unloaded = Bukkit.unloadWorld(world, false);
                if (!unloaded) {
                    plugin.getLogger().warning("Runtime world unload attempt failed (" + (attempt + 1)
                        + "/" + maxAttempts + "): " + worldName);
                }
            }

            if (Bukkit.getWorld(worldName) != null) {
                if (attempt + 1 < maxAttempts) {
                    scheduleRuntimeWorldDelete(worldName, attempt + 1);
                } else {
                    plugin.getLogger().warning("Giving up runtime world cleanup after retries: " + worldName);
                }
                return;
            }

            File worldFolder = new File(Bukkit.getWorldContainer(), worldName);
            if (!worldFolder.exists()) return;
            try {
                deleteDirectory(worldFolder.toPath());
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "Failed to delete runtime world folder: " + worldFolder.getAbsolutePath(), e);
            }
        }, attempt == 0 ? 200L : retryDelayTicks);
    }

    private void copyWorldDirectory(Path source, Path target) throws IOException {
        Files.walk(source).forEach(path -> {
            try {
                Path rel = source.relativize(path);
                String relPath = rel.toString();
                if (relPath.equals("uid.dat") || relPath.equals("session.lock") || relPath.startsWith("playerdata")) {
                    return;
                }
                Path destination = target.resolve(rel);
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    private void deleteDirectory(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                .forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
        }
    }

    private File getArenaDir(MinigameType type) {
        return new File(plugin.getDataFolder(), "arenas/" + type.name().toLowerCase());
    }
}
