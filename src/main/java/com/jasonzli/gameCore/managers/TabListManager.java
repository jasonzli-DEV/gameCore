package com.jasonzli.gameCore.managers;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.UUID;

/**
 * Manages the custom tab list (header/footer + team-based level prefix).
 *
 * Each online player's prefix is pushed into ALL other online players'
 * scoreboards so every viewer sees every other player's tag.
 */
public class TabListManager {

    private final GameCore plugin;
    private int taskId = -1;

    public TabListManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.getConfigManager().isTablistEnabled()) return;
        updateAll();
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 40L, 40L).getTaskId();
    }

    public void stop() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }

    public void updateAll() {
        Component header = Utils.colorize(plugin.getConfigManager().getTabHeader());
        Component footer = Utils.colorize(plugin.getConfigManager().getTabFooter());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendPlayerListHeaderAndFooter(header, footer);
        }
        // Rebuild every player's prefix in every viewer's scoreboard
        for (Player target : Bukkit.getOnlinePlayers()) {
            updatePlayerTab(target);
        }
    }

    /**
     * Pushes the target player's level+tag prefix into ALL online players'
     * scoreboards so the prefix is visible to everyone in the tab list.
     */
    public void updatePlayerTab(Player target) {
        UUID uuid = target.getUniqueId();
        int level = plugin.getXpManager().getLevel(uuid);

        String teamName = "gcp_" + uuid.toString().replace("-", "").substring(0, 16);
        Component levelComp = Utils.colorize(getLevelColor(level) + "[" + level + "] ");
        Component tagComp   = plugin.getCosmeticsManager().formatChatTag(uuid);
        Component prefix    = levelComp.append(tagComp);

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Scoreboard sb = viewer.getScoreboard();
            Team team = sb.getTeam(teamName);
            if (team == null) {
                team = sb.registerNewTeam(teamName);
            }
            team.addEntry(target.getName());
            team.prefix(prefix);
        }
    }

    private String getLevelColor(int level) {
        if (level >= 30) return "&5";
        if (level >= 20) return "&c";
        if (level >= 15) return "&6";
        if (level >= 10) return "&b";
        if (level >= 5)  return "&a";
        if (level >= 3)  return "&e";
        return "&f";
    }
}
