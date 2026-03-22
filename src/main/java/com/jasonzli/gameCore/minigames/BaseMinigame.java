package com.jasonzli.gameCore.minigames;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;

/**
 * Abstract base class for all minigames.
 * Handles queue, spectator, lifecycle, and common UI.
 */
public abstract class BaseMinigame {

    protected final GameCore plugin;
    protected final Arena arena;
    protected final MinigameType type;

    // Players actively in the game
    protected final Set<UUID> activePlayers = new LinkedHashSet<>();
    // Players spectating this game (eliminated or late-joiners)
    protected final Set<UUID> spectators = new LinkedHashSet<>();
    // Players waiting to auto-join next round
    protected final Set<UUID> waitingForNext = new LinkedHashSet<>();

    protected GameState state = GameState.IDLE;

    // Queue countdown task
    private BukkitTask countdownTask;
    private int countdownSeconds;

    // In-game timer
    protected BukkitTask gameTimerTask;
    protected int gameTimeRemaining;

    // Per-game task (custom logic per tick)
    protected BukkitTask gameTask;

    public BaseMinigame(GameCore plugin, Arena arena, MinigameType type) {
        this.plugin = plugin;
        this.arena = arena;
        this.type = type;
    }

    // ---- Queue ----

    public void addToQueue(Player player) {
        if (activePlayers.contains(player.getUniqueId()) || spectators.contains(player.getUniqueId())) {
            player.sendMessage(Utils.colorize("&cYou are already in this game."));
            return;
        }
        activePlayers.add(player.getUniqueId());
        player.sendMessage(Utils.colorize(
            "&b[gameCore] &eYou joined the queue for &b" + type.getDisplayName() + "&e!"));
        for (UUID uid : activePlayers) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) p.sendMessage(Utils.colorize(
                "&8[&bgameCore&8] &e" + player.getName() + " &7joined the queue! &b("
                    + activePlayers.size() + "/" + plugin.getConfigManager().getMaxPlayers(type.name()) + ")"));
        }

        // Teleport to arena spectator area while waiting
        if (arena.getSpectatorSpawn() != null) {
            player.teleportAsync(arena.getSpectatorSpawn());
        }
        setSpectatorMode(player, true);

        if (state == GameState.IDLE) {
            startCountdown();
        }
    }

    public void removeFromQueue(Player player) {
        boolean removed = activePlayers.remove(player.getUniqueId());
        waitingForNext.remove(player.getUniqueId());
        if (removed && state == GameState.COUNTDOWN) {
            player.sendMessage(Utils.colorize("&b[gameCore] &eYou left the queue."));
            if (activePlayers.isEmpty()) {
                cancelCountdown();
            }
        }
    }

    private void startCountdown() {
        state = GameState.COUNTDOWN;
        countdownSeconds = plugin.getConfigManager().getQueueCountdown();
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (countdownSeconds <= 0) {
                countdownTask.cancel();
                checkStart();
                return;
            }
            // Notify queued players
            for (UUID uuid : activePlayers) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) {
                    p.sendActionBar(Component.text(
                        "Game starting in " + countdownSeconds + "s", NamedTextColor.YELLOW));
                    if (countdownSeconds <= 5) {
                        p.showTitle(Title.title(
                            Component.text(String.valueOf(countdownSeconds), NamedTextColor.GOLD),
                            Component.text("Get ready!", NamedTextColor.YELLOW),
                            Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(200))
                        ));
                    }
                }
            }
            countdownSeconds--;
        }, 0L, 20L);
    }

    private void cancelCountdown() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        state = GameState.IDLE;
        for (UUID uuid : new HashSet<>(activePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.sendMessage(Utils.colorize("&c[gameCore] &eNot enough players. Queue cancelled."));
                plugin.getLobbyManager().sendToLobby(p);
            }
        }
        cleanup();
    }

    private void checkStart() {
        int minPlayers = plugin.getConfigManager().getMinPlayers();
        if (activePlayers.size() < minPlayers) {
            cancelCountdown();
        } else {
            startGame();
        }
    }

    // ---- Game Lifecycle ----

    protected void startGame() {
        state = GameState.STARTING;

        // Lock down the arena world: no mobs, no daylight cycle, no weather, no fire
        World arenaWorld = Bukkit.getWorld(arena.getWorldName());
        if (arenaWorld != null) {
            arenaWorld.setGameRule(GameRule.DO_MOB_SPAWNING,   false);
            arenaWorld.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            arenaWorld.setGameRule(GameRule.DO_WEATHER_CYCLE,  false);
            arenaWorld.setGameRule(GameRule.DO_FIRE_TICK,      false);
            arenaWorld.setGameRule(GameRule.MOB_GRIEFING,      false);
            arenaWorld.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        }

        // Record game played for all participants
        for (UUID uuid : new HashSet<>(activePlayers)) {
            plugin.getDatabaseManager().addGamePlayed(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                int reward = plugin.getConfigManager().getXPReward(type.name(), "play");
                if (reward > 0) plugin.getXpManager().addXP(p, reward);
            }
        }

        // Show "Starting!" title to all queued players
        for (UUID uuid : new HashSet<>(activePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) { activePlayers.remove(uuid); continue; }
            p.showTitle(Title.title(
                Utils.colorize("&a&lSTARTING!"),
                Utils.colorize("&eGet ready to play " + type.getDisplayName() + "!"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))
            ));
            setSpectatorMode(p, false);
            p.getInventory().clear();
            p.clearActivePotionEffects();
            p.setHealth(20.0);
            p.setFoodLevel(20);
        }

        // Delegate to subclass
        onStart();

        state = GameState.IN_GAME;

        // Start game timer
        gameTimeRemaining = hasTimeLimit() ? plugin.getConfigManager().getGameTimeLimit(type.name()) : 0;
        if (gameTimeRemaining > 0) {
            gameTimerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (state != GameState.IN_GAME) { gameTimerTask.cancel(); return; }
                gameTimeRemaining--;
                onGameTick();
                if (gameTimeRemaining <= 0) { gameTimerTask.cancel(); onTimeUp(); }
            }, 20L, 20L);
        } else {
            // No time limit: still tick every second for action bar / scoreboard updates
            gameTimerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (state != GameState.IN_GAME) { gameTimerTask.cancel(); return; }
                onGameTick();
            }, 20L, 20L);
        }
    }

    protected void endGame(UUID winner) {
        if (state == GameState.ENDING || state == GameState.IDLE) return;
        state = GameState.ENDING;

        if (gameTimerTask != null) gameTimerTask.cancel();
        if (gameTask != null) gameTask.cancel();

        onEnd();

        // Announce winner
        String winnerName = "Nobody";
        if (winner != null) {
            String n = Bukkit.getOfflinePlayer(winner).getName();
            winnerName = (n != null) ? n : "Unknown";
        }
        for (UUID uuid : getAllInGame()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            if (uuid.equals(winner)) {
                p.showTitle(Title.title(
                    Utils.colorize("&6&lWINNER!"),
                    Utils.colorize("&eYou won " + type.getDisplayName() + "!"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))
                ));
                plugin.getXpManager().addXP(p, plugin.getConfigManager().getXPReward(type.name(), "win"));
                plugin.getDatabaseManager().addWin(uuid, type.name());
                giveSpectatorItems(p);
            } else {
                p.showTitle(Title.title(
                    Utils.colorize("&c&lGAME OVER"),
                    Utils.colorize("&7Winner: &e" + winnerName),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))
                ));
                giveSpectatorItems(p);
            }
        }

        // 5 second hold then send everyone back
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (UUID uuid : new HashSet<>(activePlayers)) {
                if (waitingForNext.contains(uuid)) continue; // player chose to re-queue
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) plugin.getLobbyManager().sendToLobby(p);
            }
            for (UUID uuid : new HashSet<>(spectators)) {
                if (waitingForNext.contains(uuid)) continue;
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) plugin.getLobbyManager().sendToLobby(p);
            }
            // Capture requeue list before cleanup wipes it
            Set<UUID> toRequeue = new HashSet<>(waitingForNext);
            MinigameType requeueType = type;
            cleanup();
            // Re-queue on the next tick so the game is fully removed first
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (UUID uuid : toRequeue) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) plugin.getMinigameManager().joinGame(p, requeueType);
                }
            });
        }, 100L); // 5 seconds
    }

    protected void cleanup() {
        activePlayers.clear();
        spectators.clear();
        waitingForNext.clear();
        state = GameState.IDLE;
        plugin.getArenaManager().releaseRuntimeArena(arena);
        plugin.getMinigameManager().removeGame(this);
    }

    // ---- Elimination / Spectator ----

    public void eliminatePlayer(Player player) {
        if (!activePlayers.remove(player.getUniqueId())) return;

        // Move to spectators BEFORE calling onPlayerEliminated so that
        // checkWinCondition (which reads activePlayers+spectators) sees the correct state,
        // and getAllInGame() includes this player for the end-game announcements.
        spectators.add(player.getUniqueId());

        onPlayerEliminated(player);

        if (player.isOnline()) {
            player.showTitle(Title.title(
                Utils.colorize("&c&lYOU DIED"),
                Utils.colorize("&7You are now spectating."),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))
            ));
            setSpectatorMode(player, true);
            if (arena.getSpectatorSpawn() != null) {
                player.teleportAsync(arena.getSpectatorSpawn());
            }
            giveSpectatorItems(player);
        }

        checkWinCondition();
    }

    protected void checkWinCondition() {
        if (state != GameState.IN_GAME) return;
        if (activePlayers.size() == 1) {
            UUID winner = activePlayers.iterator().next();
            endGame(winner);
        } else if (activePlayers.isEmpty()) {
            endGame(null);
        }
    }

    // ---- Spectator Items ----

    public void giveSpectatorItems(Player player) {
        NamespacedKey actionKey = new NamespacedKey(plugin, "spectator_action");
        setSpectatorMode(player, true);
        player.getInventory().clear();

        ItemStack returnItem = Utils.buildItem(
            org.bukkit.Material.RED_BED, "&c&lReturn to Lobby", "&7Right-click to return to the lobby");
        returnItem.editMeta(meta ->
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "return_lobby"));

        ItemStack requeueItem = Utils.buildItem(
            org.bukkit.Material.COMPASS, "&a&lRe-queue", "&7Right-click to re-queue for the next game");
        requeueItem.editMeta(meta ->
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "requeue"));

        player.getInventory().setItem(0, returnItem);
        player.getInventory().setItem(8, requeueItem);
    }

    public void handleSpectatorReturnToLobby(Player player) {
        spectators.remove(player.getUniqueId());
        activePlayers.remove(player.getUniqueId());
        waitingForNext.remove(player.getUniqueId());
        plugin.getLobbyManager().sendToLobby(player);
    }

    public void handleSpectatorRequeue(Player player) {
        spectators.remove(player.getUniqueId());
        waitingForNext.add(player.getUniqueId());
        player.sendMessage(Utils.colorize("&b[gameCore] &eYou will automatically join the next game!"));
        player.getInventory().clear();
    }

    // ---- Utilities ----

    public void setSpectatorMode(Player player, boolean spectator) {
        if (spectator) {
            player.setGameMode(GameMode.ADVENTURE);
            player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 0, false, false));
            player.setAllowFlight(true);
            player.setFlying(true);
            player.setInvulnerable(true);
            player.setCollidable(false);
        } else {
            player.setGameMode(GameMode.SURVIVAL);
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
            player.setAllowFlight(false);
            player.setFlying(false);
            player.setInvulnerable(false);
            player.setCollidable(true);
        }
    }

    protected void broadcastToGame(String message) {
        Component comp = Utils.colorize(message);
        getAllInGame().forEach(uuid -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(comp);
        });
    }

    protected void actionBarToGame(String message) {
        Component comp = Utils.colorize(message);
        getAllInGame().forEach(uuid -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendActionBar(comp);
        });
    }

    protected void addXPToPlayer(UUID uuid, String rewardKey) {
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return;
        long amount = plugin.getConfigManager().getXPReward(type.name(), rewardKey);
        if (amount > 0) plugin.getXpManager().addXP(p, amount);
    }

    public Set<UUID> getAllInGame() {
        Set<UUID> all = new LinkedHashSet<>(activePlayers);
        all.addAll(spectators);
        return all;
    }

    public boolean containsPlayer(UUID uuid) {
        return activePlayers.contains(uuid) || spectators.contains(uuid) || waitingForNext.contains(uuid);
    }

    public boolean isActivePlayer(UUID uuid) {
        return activePlayers.contains(uuid);
    }

    public boolean isSpectator(UUID uuid) {
        return spectators.contains(uuid);
    }

    // ---- Abstract Methods ----

    /** Called when the game starts. Teleport players, apply effects, set up arena. */
    protected abstract void onStart();

    /** Called when the game ends (before winner announcement). Clean up world changes etc. */
    protected abstract void onEnd();

    /** Called every second during the game. */
    protected abstract void onGameTick();

    /** Called when the time limit runs out. Determine winner. */
    protected abstract void onTimeUp();

    /** Called when a player is eliminated. Give them death effects/messages. */
    protected abstract void onPlayerEliminated(Player player);

    /** Called to build scoreboard lines for a player in this game. */
    public abstract void buildScoreboardLines(Player player, List<String> lines);

    /**
     * Override to return false for games that have no time limit and end purely
     * by win condition (e.g. TNT Run).
     */
    protected boolean hasTimeLimit() {
        return true;
    }

    // ---- Getters ----

    public Arena getArena() { return arena; }
    public MinigameType getType() { return type; }
    public GameState getState() { return state; }
    public Set<UUID> getActivePlayers() { return activePlayers; }
    public Set<UUID> getSpectators() { return spectators; }
    public Set<UUID> getWaitingForNext() { return waitingForNext; }
    public int getGameTimeRemaining() { return gameTimeRemaining; }
}
