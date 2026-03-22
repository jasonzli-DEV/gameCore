package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;

import java.util.*;

/**
 * Manages per-player scoreboards (sidebar).
 * Uses Score.customName(Component) so &color codes and all formatting work correctly,
 * and score numbers can be hidden via the show-numbers config option.
 */
public class ScoreboardManager {

    private final GameCore plugin;
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private int taskId = -1;

    // Pool of unique invisible entry keys — only used as internal IDs, never shown
    private static final String[] ENTRY_KEYS = buildEntryKeys(28);

    private static String[] buildEntryKeys(int count) {
        String[] keys = new String[count];
        String hex = "0123456789abcdef";
        int idx = 0;
        outer:
        for (int a = 0; a < hex.length() && idx < count; a++) {
            for (int b = 0; b < hex.length() && idx < count; b++) {
                keys[idx++] = "§" + hex.charAt(a) + "§" + hex.charAt(b) + "§r";
            }
        }
        return keys;
    }

    public ScoreboardManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.getConfigManager().isScoreboardEnabled()) return;
        int interval = plugin.getConfigManager().getScoreboardUpdateInterval();
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 0L, interval).getTaskId();
    }

    public void stop() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }

    public void setupPlayer(Player player) {
        org.bukkit.scoreboard.ScoreboardManager sbm = Bukkit.getScoreboardManager();
        if (sbm == null) return;
        Scoreboard sb = sbm.getNewScoreboard();
        Objective obj = sb.registerNewObjective("sidebar", Criteria.DUMMY,
            Utils.colorize(plugin.getConfigManager().getScoreboardTitle()));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        if (!plugin.getConfigManager().isScoreboardShowNumbers()) {
            obj.numberFormat(NumberFormat.blank());
        }
        scoreboards.put(player.getUniqueId(), sb);
        player.setScoreboard(sb);
        updatePlayer(player);
    }

    public void removePlayer(UUID uuid) {
        scoreboards.remove(uuid);
        Player p = Bukkit.getPlayer(uuid);
        org.bukkit.scoreboard.ScoreboardManager sbm = Bukkit.getScoreboardManager();
        if (p != null && p.isOnline() && sbm != null) {
            p.setScoreboard(sbm.getMainScoreboard());
        }
    }

    public void updateAll() {
        for (Player p : Bukkit.getOnlinePlayers()) updatePlayer(p);
    }

    public void updatePlayer(Player player) {
        Scoreboard sb = scoreboards.get(player.getUniqueId());
        if (sb == null) return;
        Objective obj = sb.getObjective("sidebar");
        if (obj == null) return;

        // Clear existing entries
        new ArrayList<>(sb.getEntries()).forEach(sb::resetScores);

        List<String> lines = buildLines(player);
        int scoreVal = lines.size();

        for (int i = 0; i < Math.min(lines.size(), ENTRY_KEYS.length); i++) {
            Score entry = obj.getScore(ENTRY_KEYS[i]);
            entry.setScore(scoreVal--);
            // customName renders the actual text — supports all & color codes
            entry.customName(Utils.colorize(lines.get(i)));
        }
    }

    /** Build scoreboard lines for this player. Lines use & color codes. */
    public List<String> buildLines(Player player) {
        List<String> lines = new ArrayList<>();

        var game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game != null) {
            lines.add("&f&m──────────────────");
            game.buildScoreboardLines(player, lines);
            lines.add("&8&m──────────────────");
        } else {
            String serverName = plugin.getConfigManager().getServerName();
            int online   = Bukkit.getOnlinePlayers().size();
            int level    = plugin.getXpManager().getLevel(player.getUniqueId());
            long toNext  = plugin.getXpManager().getXPToNextLevel(player.getUniqueId());
            double prog  = plugin.getXpManager().getLevelProgress(player.getUniqueId());

            lines.add("&b&m──────────────────");
            lines.add(" ");
            lines.add("&7 Server  &f" + serverName);
            lines.add("&7 Online  &b" + online);
            lines.add("  ");
            lines.add("&7 Level   &b" + level);
            lines.add(toNext > 0
                ? xpBar(prog, 8) + " &7" + toNext + " xp"
                : "&a &lMAX LEVEL");
            lines.add("   ");
            lines.add("&3&m──────────────────");
        }
        return lines;
    }

    private String xpBar(double progress, int width) {
        int filled = Math.max(0, Math.min((int) Math.round(progress * width), width));
        return " &a" + "█".repeat(filled) + "&8" + "█".repeat(width - filled);
    }
}
