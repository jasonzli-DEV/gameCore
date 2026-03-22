package com.jasonzli.gameCore.minigames.spleef;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.minigames.Arena;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import com.jasonzli.gameCore.minigames.GameState;
import com.jasonzli.gameCore.minigames.MinigameType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Spleef minigame.
 *
 * Rules:
 * - Players are given diamond shovels with Efficiency.
 * - They dig snow/grass/other breakable floor blocks beneath opponents.
 * - When a player falls below death_y they are eliminated.
 * - Last player standing wins.
 * - Players earn XP for each elimination they cause.
 */
public class SpleefGame extends BaseMinigame {

    // Track who broke which block (for kill attribution)
    private final Map<String, UUID> lastBreakerByBlock = new HashMap<>();
    // Track original block material to restore arena floor
    private final Map<String, Material> originalBlocks = new HashMap<>();

    // Death check task
    private BukkitTask deathCheckTask;

    public SpleefGame(GameCore plugin, Arena arena) {
        super(plugin, arena, MinigameType.SPLEEF);
    }

    @Override
    public void addToQueue(Player player) {
        super.addToQueue(player);
        if ((state == GameState.IDLE || state == GameState.COUNTDOWN) && activePlayers.contains(player.getUniqueId())) {
            setSpectatorMode(player, true);
        }
    }

    @Override
    protected void onStart() {
        List<Location> spawnPoints = arena.getPlayerSpawns();
        if (spawnPoints.isEmpty()) {
            plugin.getLogger().severe("[Spleef] Arena " + arena.getName() + " has no player spawns! Aborting.");
            endGame(null);
            return;
        }
        int idx = 0;
        for (UUID uuid : new HashSet<>(activePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            Location spawn = spawnPoints.get(idx++ % spawnPoints.size());
            p.teleportAsync(spawn);
            giveSpleefShovel(p);
            p.sendMessage(Utils.colorize("&b[Spleef] &eDig blocks from under other players to eliminate them!"));
            p.sendMessage(Utils.colorize("&7Fall below the arena floor to be eliminated. Last one standing wins!"));
        }

        // Death check: y <= death_y
        int deathY = arena.getDeathY();
        deathCheckTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != com.jasonzli.gameCore.minigames.GameState.IN_GAME) return;
            for (UUID uuid : new HashSet<>(activePlayers)) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null) continue;
                if (deathY != Integer.MIN_VALUE && p.getLocation().getY() <= deathY) {
                    eliminatePlayer(p);
                }
            }
        }, 5L, 5L);
    }

    private void giveSpleefShovel(Player player) {
        ItemStack shovel = new ItemStack(Material.DIAMOND_SHOVEL);
        ItemMeta meta = shovel.getItemMeta();
        if (meta != null) {
            meta.displayName(Utils.colorize("&b&lSpleef Shovel"));
            meta.lore(List.of(Utils.colorize("&7Use this to break blocks beneath your opponents!")));
            meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
            meta.setUnbreakable(true);
            shovel.setItemMeta(meta);
        }
        player.getInventory().setItem(0, shovel);
    }

    @Override
    protected void onEnd() {
        if (deathCheckTask != null) deathCheckTask.cancel();
        lastBreakerByBlock.clear();
        restoreBlocks();
    }

    @Override
    protected void onGameTick() {
        int remaining = activePlayers.size();
        String timeStr = Utils.formatTime(gameTimeRemaining);
        for (UUID uuid : activePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.sendActionBar(Component.text(
                    "Players: " + remaining + " | Time: " + timeStr, NamedTextColor.AQUA));
            }
        }
    }

    @Override
    protected void onTimeUp() {
        broadcastToGame("&b[Spleef] &eTime's up! No winner this round.");
        endGame(null);
    }

    @Override
    protected void onPlayerEliminated(Player player) {
        awardKillerXP(player);
        broadcastToGame("&c[Spleef] &e" + player.getName() + " &7fell out! &b("
            + activePlayers.size() + " left)");
    }

    @Override
    public void buildScoreboardLines(Player player, List<String> lines) {
        lines.add("&b&lSpleef");
        lines.add("&7");
        lines.add("&e Players: &b" + activePlayers.size());
        lines.add("&e Time: &b" + Utils.formatTime(gameTimeRemaining));
    }

    /**
     * Called by the BlockListener when a player breaks a block inside the arena.
     * Records the breaker for kill attribution and eliminates breaker's
     * shovel-target logic. Returns true if the break is allowed.
     */
    public boolean handleBlockBreak(Player player, Block block) {
        if (!activePlayers.contains(player.getUniqueId())) return false;
        if (!isSpleefBlock(block)) return false;
        if (!isArenaBlock(block)) return false;

        String key = locationKey(block.getLocation());
        lastBreakerByBlock.put(key, player.getUniqueId());
        originalBlocks.putIfAbsent(key, block.getType());
        return true;
    }

    /** Awards elimination XP to whoever last broke a block the eliminated player was standing on. */
    public void awardKillerXP(Player eliminated) {
        // Best-effort: find who last broke a block directly beneath the eliminated player
        Block beneath = eliminated.getLocation().getBlock().getRelative(0, -1, 0);
        String key = locationKey(beneath.getLocation());
        UUID killerUUID = lastBreakerByBlock.get(key);
        if (killerUUID != null && !killerUUID.equals(eliminated.getUniqueId())) {
            addXPToPlayer(killerUUID, "elimination");
        }
    }

    private boolean isSpleefBlock(Block block) {
        return switch (block.getType()) {
            case SNOW_BLOCK, GRASS_BLOCK, DIRT, COARSE_DIRT, PODZOL,
                 SHORT_GRASS, SNOW -> true;
            default -> false;
        };
    }

    public boolean isArenaBlock(Block block) {
        Location loc = block.getLocation();
        Location min = arena.getMinBounds();
        Location max = arena.getMaxBounds();
        if (min == null || max == null) return false; // no bounds = deny breaks outside known region
        if (loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase(arena.getWorldName())) return false;

        double minX = Math.min(min.getX(), max.getX());
        double maxX = Math.max(min.getX(), max.getX());
        double minY = Math.min(min.getY(), max.getY());
        double maxY = Math.max(min.getY(), max.getY());
        double minZ = Math.min(min.getZ(), max.getZ());
        double maxZ = Math.max(min.getZ(), max.getZ());

        return loc.getX() >= minX && loc.getX() <= maxX
            && loc.getY() >= minY && loc.getY() <= maxY
            && loc.getZ() >= minZ && loc.getZ() <= maxZ;
    }

    private String locationKey(Location loc) {
        return loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    private void restoreBlocks() {
        for (Map.Entry<String, Material> entry : originalBlocks.entrySet()) {
            String[] parts = entry.getKey().split(",");
            if (parts.length < 4) continue;
            World world = Bukkit.getWorld(parts[0]);
            if (world == null) continue;

            int x = Integer.parseInt(parts[1]);
            int y = Integer.parseInt(parts[2]);
            int z = Integer.parseInt(parts[3]);

            Block block = world.getBlockAt(x, y, z);
            if (block.getType() == Material.AIR) {
                block.setType(entry.getValue());
            }
        }
        originalBlocks.clear();
    }
}
