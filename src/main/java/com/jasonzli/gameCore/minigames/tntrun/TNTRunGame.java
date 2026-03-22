package com.jasonzli.gameCore.minigames.tntrun;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.minigames.Arena;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import com.jasonzli.gameCore.minigames.MinigameType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * TNT Run minigame.
 *
 * Rules:
 * - Floors of blocks (pre-built in the world).
 * - When a player steps on a block, it is removed after a short delay.
 * - Players falling below death_y are eliminated.
 * - Last player standing wins.
 * - No time limit — game ends naturally.
 * - Players receive Speed I and 10 double-jump charges on start.
 */
public class TNTRunGame extends BaseMinigame {

    private static final int DOUBLE_JUMPS = 10;

    // Tracks blocks scheduled for removal: Location -> task
    private final Map<String, BukkitTask> scheduledRemovals = new HashMap<>();
    // Tracks original block materials so we can restore them after the game
    private final Map<String, Material> originalBlocks = new HashMap<>();
    // Remaining double jumps per player
    private final Map<UUID, Integer> doubleJumps = new HashMap<>();

    // Death check task
    private BukkitTask deathCheckTask;
    // Periodic task to remove blocks under standing players
    private BukkitTask standingCheckTask;

    public TNTRunGame(GameCore plugin, Arena arena) {
        super(plugin, arena, MinigameType.TNTRUN);
    }

    /** TNT Run has no time limit — rounds end when the last player falls. */
    @Override
    protected boolean hasTimeLimit() {
        return false;
    }

    @Override
    protected void onStart() {
        List<Location> spawnPoints = arena.getPlayerSpawns();
        if (spawnPoints.isEmpty()) {
            plugin.getLogger().severe("[TNT Run] Arena " + arena.getName() + " has no player spawns! Aborting.");
            endGame(null);
            return;
        }
        int idx = 0;
        for (UUID uuid : new HashSet<>(activePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            Location spawn = spawnPoints.get(idx++ % spawnPoints.size());
            p.teleportAsync(spawn);

            int speedAmp = plugin.getConfigManager().getTNTSpeedAmplifier();
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, speedAmp, false, false));

            // Give double-jump charges
            doubleJumps.put(uuid, DOUBLE_JUMPS);
            p.setAllowFlight(true);
            p.setFlying(false);

            p.sendMessage(Utils.colorize("&b[TNT Run] &eRun! Blocks disappear beneath your feet!"));
            p.sendMessage(Utils.colorize("&7Last player standing wins! &b(" + DOUBLE_JUMPS + " double jumps available)"));
        }

        // Start death check: if player y <= death_y they are eliminated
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

        // Every 2 ticks: remove all blocks under any player who is standing still
        standingCheckTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != com.jasonzli.gameCore.minigames.GameState.IN_GAME) return;
            for (UUID uuid : new HashSet<>(activePlayers)) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) removeFeetBlocks(p);
            }
        }, 2L, 2L);
    }

    @Override
    protected void onEnd() {
        if (deathCheckTask != null) deathCheckTask.cancel();
        if (standingCheckTask != null) standingCheckTask.cancel();
        // Cancel all scheduled block removals
        scheduledRemovals.values().forEach(BukkitTask::cancel);
        scheduledRemovals.clear();

        // Restore all modified blocks
        restoreBlocks();

        // Remove effects and reset flight from remaining players
        for (UUID uuid : activePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.removePotionEffect(PotionEffectType.SPEED);
            p.setAllowFlight(false);
            p.setFlying(false);
        }
        doubleJumps.clear();
    }

    @Override
    protected void onGameTick() {
        for (UUID uuid : activePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            int jumpsLeft = doubleJumps.getOrDefault(uuid, 0);
            p.sendActionBar(Component.text(
                "Players: " + activePlayers.size() + " | Jumps: " + jumpsLeft,
                NamedTextColor.YELLOW));
        }
    }

    @Override
    protected void onTimeUp() {
        // Never called — hasTimeLimit() returns false
    }

    @Override
    protected void onPlayerEliminated(Player player) {
        doubleJumps.remove(player.getUniqueId());
        player.setAllowFlight(false);
        player.setFlying(false);
        player.removePotionEffect(PotionEffectType.SPEED);
        broadcastToGame("&c[TNT Run] &e" + player.getName() + " &7fell! &b(" + activePlayers.size() + " left)");
    }

    @Override
    public void buildScoreboardLines(Player player, List<String> lines) {
        int jumpsLeft = doubleJumps.getOrDefault(player.getUniqueId(), 0);
        lines.add("&e&lTNT Run");
        lines.add("&7");
        lines.add("&e Players: &b" + activePlayers.size());
        lines.add("&e Jumps:   &b" + jumpsLeft);
    }

    /**
     * Called by BlockListener (PlayerToggleFlightEvent) when a player double-jumps.
     * Consumes one charge and launches the player upward.
     * Returns false if the player has no jumps remaining.
     */
    public boolean handleDoubleJump(Player player) {
        int left = doubleJumps.getOrDefault(player.getUniqueId(), 0);
        if (left <= 0) return false;
        doubleJumps.put(player.getUniqueId(), left - 1);
        // Launch upward and boost horizontally in the direction the player is facing
        Vector facing = player.getLocation().getDirection().setY(0).normalize();
        Vector vel = player.getVelocity();
        vel.setY(0.65);
        vel.setX(vel.getX() * 1.5 + facing.getX() * 0.5);
        vel.setZ(vel.getZ() * 1.5 + facing.getZ() * 0.5);
        player.setVelocity(vel);
        player.setFlying(false);
        return true;
    }

    /** Schedules removal for all arena blocks under a player's full 0.6-wide hitbox footprint. */
    public void removeFeetBlocks(Player p) {
        Location loc = p.getLocation();
        int floorY = (int) Math.floor(loc.getY() - 0.1);

        double x = loc.getX();
        double z = loc.getZ();
        double halfWidth = 0.3001;

        Set<String> seen = new HashSet<>();
        double[] sampleX = {x - halfWidth, x + halfWidth, x};
        double[] sampleZ = {z - halfWidth, z + halfWidth, z};

        for (double sx : sampleX) {
            for (double sz : sampleZ) {
                int bx = (int) Math.floor(sx);
                int bz = (int) Math.floor(sz);
                String key = bx + "," + floorY + "," + bz;
                if (!seen.add(key)) continue;

                Block block = p.getWorld().getBlockAt(bx, floorY, bz);
                if (block.getType() != Material.AIR && isArenaBlock(block)) {
                    scheduleBlockRemoval(block);
                }
            }
        }
    }

    /**
     * Called by BlockListener when a player walks over a block.
     * Removes the stepped block and the block directly beneath it.
     */
    public void scheduleBlockRemoval(Block topBlock) {
        scheduleOne(topBlock, 0);
        Block below = topBlock.getRelative(0, -1, 0);
        if (below.getType() != Material.AIR && isArenaBlock(below)) {
            scheduleOne(below, 2);
        }
    }

    private void scheduleOne(Block block, long extraDelay) {
        String key = locationKey(block.getLocation());
        if (scheduledRemovals.containsKey(key)) return;

        originalBlocks.putIfAbsent(key, block.getType());

        int delay = plugin.getConfigManager().getTNTBlockFallDelay();
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            scheduledRemovals.remove(key);
            if (block.getType() != Material.AIR) {
                block.setType(Material.AIR);
            }
        }, delay + extraDelay);
        scheduledRemovals.put(key, task);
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

    public boolean isArenaBlock(Block block) {
        Location loc = block.getLocation();
        Location min = arena.getMinBounds();
        Location max = arena.getMaxBounds();
        if (min == null || max == null) return false;
        // World check
        if (!block.getWorld().getName().equals(arena.getWorldName())) return false;
        // Normalize: admin may set pos1 at any corner, not necessarily the min corner
        double minX = Math.min(min.getX(), max.getX());
        double maxX = Math.max(min.getX(), max.getX());
        double minZ = Math.min(min.getZ(), max.getZ());
        double maxZ = Math.max(min.getZ(), max.getZ());
        return loc.getX() >= minX && loc.getX() <= maxX
            && loc.getZ() >= minZ && loc.getZ() <= maxZ;
    }

    private String locationKey(Location loc) {
        return loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }
}
