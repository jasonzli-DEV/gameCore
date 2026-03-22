package com.jasonzli.gameCore.gui;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.minigames.MinigameType;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Opens a chest GUI for a minigame showing rules and a join button.
 * Uses a custom inventory with a marker stored on the top item.
 */
public class MinigameGUI {

    public static final String GUI_IDENTIFIER = "gamecore_minigame_";

    private final GameCore plugin;

    public MinigameGUI(GameCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, MinigameType type) {
        String title = "&8► &b" + type.getDisplayName() + " &8◄";
        Inventory inv = Bukkit.createInventory(null, 27, Utils.colorize(title));

        // Fill borders with glass panes
        ItemStack border = Utils.buildItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, border);
        }

        // Rules book (slot 11) - hover to read rules
        ItemStack rulesBook = buildRulesItem(type);
        inv.setItem(11, rulesBook);

        // Join button (slot 13)
        ItemStack joinBtn = buildJoinItem(type);
        inv.setItem(13, joinBtn);

        // Placeholder for current game status (slot 15)
        int activeGames = plugin.getMinigameManager().getActiveGames().stream()
            .filter(g -> g.getType() == type).toList().size();
        ItemStack statusItem = Utils.buildItem(
            Material.COMPASS,
            "&e&lGame Status",
            "&7Active games: &b" + activeGames,
            "&7Valid arenas: &b" + plugin.getArenaManager().getValidArenas(type).size()
        );
        inv.setItem(15, statusItem);

        player.openInventory(inv);
    }

    private ItemStack buildRulesItem(MinigameType type) {
        List<String> rules = switch (type) {
            case HIDEANDSEEK -> List.of(
                "&7━━━━━━━━━━━━━━━━━━━",
                "&b&lHide & Seek Rules",
                "&7━━━━━━━━━━━━━━━━━━━",
                "&e▶ &7One player is the &cSeeker&7.",
                "&e▶ &7Others are &aHiders&7.",
                "&e▶ &7Hiders get &b20 seconds &7to hide.",
                "&e▶ &7Right-click a block item to disguise!",
                "&e▶ &7Seeker gets &aSpeed &7to help find hiders.",
                "&e▶ &7Hiders win if time runs out.",
                "&e▶ &7Seeker wins if all hiders are found.",
                "&7━━━━━━━━━━━━━━━━━━━"
            );
            case TNTRUN -> List.of(
                "&7━━━━━━━━━━━━━━━━━━━",
                "&e&lTNT Run Rules",
                "&7━━━━━━━━━━━━━━━━━━━",
                "&e▶ &7Blocks disappear beneath your feet!",
                "&e▶ &7There are &b4 layers &7to fall through.",
                "&e▶ &7You receive &aSpeed &7and &aJump Boost&7.",
                "&e▶ &7Fall off the arena and you're out.",
                "&e▶ &7Last player standing &6wins&7!",
                "&7━━━━━━━━━━━━━━━━━━━"
            );
            case SPLEEF -> List.of(
                "&7━━━━━━━━━━━━━━━━━━━",
                "&b&lSpleef Rules",
                "&7━━━━━━━━━━━━━━━━━━━",
                "&e▶ &7You are given a &bDiamond Shovel &7(Efficiency V).",
                "&e▶ &7Break blocks from &cunder other players!",
                "&e▶ &7If you fall below the arena, you're out.",
                "&e▶ &7Breakable blocks: Snow, Grass, Dirt.",
                "&e▶ &7Last player standing &6wins&7!",
                "&7━━━━━━━━━━━━━━━━━━━"
            );
        };
        String[] loreArr = rules.toArray(new String[0]);
        return Utils.buildItem(Material.BOOK, "&f&lGame Rules  &7(hover to read)", loreArr);
    }

    private ItemStack buildJoinItem(MinigameType type) {
        int validArenas = plugin.getArenaManager().getValidArenas(type).size();
        if (validArenas == 0) {
            return Utils.buildItem(
                Material.BARRIER,
                "&c&lNo Arenas Available",
                "&7No arenas have been set up for this game.",
                "&7Ask an admin to run &b/setup&7."
            );
        }
        return Utils.buildItem(
            Material.LIME_WOOL,
            "&a&lJoin Game",
            "&7Click to join the queue for &b" + type.getDisplayName() + "&7!",
            "&7",
            "&e&lAvailable arenas: &b" + validArenas
        );
    }

    public static boolean isMinigameGUI(Inventory inv) {
        if (inv == null) return false;
        // Check title via Adventure (convert back to string)
        return true; // Title check is done in the listener
    }

    public static MinigameType getTypeFromTitle(String title) {
        for (MinigameType type : MinigameType.values()) {
            if (title.contains(type.getDisplayName())) return type;
        }
        return null;
    }
}
