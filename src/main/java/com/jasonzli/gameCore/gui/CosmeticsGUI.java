package com.jasonzli.gameCore.gui;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.managers.CosmeticsManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Cosmetics GUI — 54-slot chest:
 *
 *  Row 0  ── Chat Colors header (light-blue glass, header at slot 4 with current color shown)
 *  Row 1  ── 9 chat color items (slots 9–17)
 *  Row 2  ── Trails header (yellow glass, header at slot 22 with current trail shown)
 *  Row 3  ── 9 trail items (slots 27–35)
 *  Row 4  ── Chat Tags header (green glass, header at slot 40 with current tag shown) + level info at 44
 *  Row 5  ── 9 chat tag items (slots 45–53)
 */
public class CosmeticsGUI {

    private final GameCore plugin;

    // ── Chat Colors ──────────────────────────────────────────────
    private static final String[]   COLOR_IDS  = {
        "WHITE", "YELLOW", "GREEN", "AQUA", "LIGHT_PURPLE", "GOLD", "RED", "DARK_PURPLE", "DARK_AQUA"
    };
    private static final Material[] COLOR_MATS = {
        Material.WHITE_DYE,      Material.YELLOW_DYE,  Material.LIME_DYE,
        Material.CYAN_DYE,       Material.PINK_DYE,    Material.ORANGE_DYE,
        Material.RED_DYE,        Material.PURPLE_DYE,  Material.LIGHT_BLUE_DYE
    };

    // ── Trails ───────────────────────────────────────────────────
    private static final String[]   TRAIL_IDS  = {
        "NONE", "FLAME", "HEART", "ENCHANT", "PORTAL", "TOTEM", "SNOWFLAKE", "NOTE", "SMOKE"
    };
    private static final Material[] TRAIL_MATS = {
        Material.BARRIER,        Material.BLAZE_POWDER,   Material.PINK_DYE,
        Material.ENCHANTED_BOOK, Material.ENDER_PEARL,    Material.TOTEM_OF_UNDYING,
        Material.SNOWBALL,       Material.NOTE_BLOCK,     Material.COAL
    };

    // ── Chat Tags ────────────────────────────────────────────────
    private static final String[]   TAG_IDS   = {
        "NONE", "FLAME", "STORM", "SHADOW", "CRYSTAL", "ELITE", "LEGEND", "OMEGA", "GALAXY"
    };
    private static final Material[] TAG_MATS  = {
        Material.BARRIER,        Material.BLAZE_POWDER,   Material.LIGHTNING_ROD,
        Material.INK_SAC,        Material.AMETHYST_SHARD, Material.DIAMOND_SWORD,
        Material.GOLDEN_APPLE,   Material.NETHER_STAR,    Material.ENDER_EYE
    };

    public CosmeticsGUI(GameCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        UUID uuid  = player.getUniqueId();
        int  level = plugin.getXpManager().getLevel(uuid);

        Inventory inv = Bukkit.createInventory(null, 54, Utils.colorize("&8✦ &d&lCosmetics &8✦"));

        String activeColor = plugin.getCosmeticsManager().getChatColor(uuid);
        String activeTrail = plugin.getCosmeticsManager().getTrail(uuid);
        String activeTag   = plugin.getCosmeticsManager().getChatTag(uuid);

        // ── Row 0: Chat Colors header ────────────────────────────
        fillRow(inv, 0, Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        inv.setItem(4, Utils.buildItem(Material.NAME_TAG, "&b&lChat Colors",
            "&7Choose a color for your chat messages.",
            "&7Unlocked colors are shown in their color.",
            "&8Currently: " + colorCodeFor(activeColor) + prettyName(activeColor)));

        // ── Row 1: Chat color items (slots 9–17) ─────────────────
        List<String> unlockedColors = plugin.getCosmeticsManager().getUnlockedChatColors(level);
        for (int i = 0; i < COLOR_IDS.length; i++) {
            inv.setItem(9 + i, buildCosmeticItem(
                "color", COLOR_IDS[i], COLOR_MATS[i],
                unlockedColors.contains(COLOR_IDS[i]),
                COLOR_IDS[i].equals(activeColor), level));
        }

        // ── Row 2: Trails header ─────────────────────────────────
        fillRow(inv, 2, Material.YELLOW_STAINED_GLASS_PANE);
        String trailDisplay = activeTrail.equals("NONE") ? "&7None" : "&e" + prettyName(activeTrail);
        inv.setItem(22, Utils.buildItem(Material.BLAZE_ROD, "&e&lTrails",
            "&7Particle trails follow you as you &nwalk&7.",
            "&7Pick &eNone &7to disable.",
            "&8Currently: " + trailDisplay));

        // ── Row 3: Trail items (slots 27–35) ─────────────────────
        List<String> unlockedTrails = plugin.getCosmeticsManager().getUnlockedTrails(level);
        for (int i = 0; i < TRAIL_IDS.length; i++) {
            inv.setItem(27 + i, buildCosmeticItem(
                "trail", TRAIL_IDS[i], TRAIL_MATS[i],
                unlockedTrails.contains(TRAIL_IDS[i]),
                TRAIL_IDS[i].equals(activeTrail), level));
        }

        // ── Row 4: Chat Tags header + level info ─────────────────
        fillRow(inv, 4, Material.GREEN_STAINED_GLASS_PANE);
        String tagDisplay = activeTag.equals("NONE") ? "&7None" : CosmeticsManager.tagDisplayString(activeTag);
        inv.setItem(40, Utils.buildItem(Material.PAPER, "&a&lChat Tags",
            "&7A colored tag shown before your name in chat.",
            "&7Example: &r" + CosmeticsManager.tagDisplayString("FLAME") + " &7YourName: Hello",
            "&8Currently: " + tagDisplay));
        long toNext = plugin.getXpManager().getXPToNextLevel(uuid);
        inv.setItem(44, Utils.buildItem(Material.EXPERIENCE_BOTTLE,
            "&6&lLevel &e" + level,
            toNext > 0 ? "&7XP to next level: &b" + toNext : "&a&lMAX LEVEL!"));

        // ── Row 5: Chat tag items (slots 45–53) ───────────────────
        List<String> unlockedTags = plugin.getCosmeticsManager().getUnlockedChatTags(level);
        for (int i = 0; i < TAG_IDS.length; i++) {
            inv.setItem(45 + i, buildTagItem(TAG_IDS[i], TAG_MATS[i],
                unlockedTags.contains(TAG_IDS[i]),
                TAG_IDS[i].equals(activeTag), level));
        }

        player.openInventory(inv);
    }

    // ── Cosmetic item builder ─────────────────────────────────────

    private ItemStack buildCosmeticItem(String category, String id,
                                         Material mat, boolean unlocked,
                                         boolean active, int playerLevel) {
        String displayColor = category.equals("color") ? colorCodeFor(id) : "";
        String prettyName   = prettyName(id);

        String displayName;
        String[] lore;

        if (active) {
            displayName = "&a✔ " + displayColor + prettyName + " &a✔";
            lore = new String[]{ "&aCurrently active", "&7Click to keep selected." };
        } else if (unlocked) {
            displayName = displayColor + prettyName;
            lore = new String[]{ "&7Click to select." };
        } else {
            int required = plugin.getConfigManager().getUnlockLevel(
                category.equals("color") ? "chat-colors" : category + "s", id);
            displayName = "&8✗ " + prettyName;
            lore = new String[]{ "&cLocked!", "&7Reach &bLevel " + required + " &7to unlock." };
            mat = Material.GRAY_DYE;
        }

        ItemStack item = Utils.buildItem(mat, displayName, lore);
        if (active) setGlint(item, true);
        stampPDC(item, category, id);
        return item;
    }

    /** Special item builder for tags — display name shows the actual colored tag format. */
    private ItemStack buildTagItem(String id, Material mat, boolean unlocked, boolean active, int playerLevel) {
        String tagStr    = CosmeticsManager.tagDisplayString(id);
        String displayName;
        String[] lore;

        if (id.equals("NONE")) {
            // "None" is always unlocked
            displayName = active ? "&a✔ &7None &a✔" : "&7None";
            lore = active
                ? new String[]{ "&aCurrently active", "&7Click to keep selected." }
                : new String[]{ "&7No chat tag.", "&7Click to select." };
        } else if (active) {
            displayName = "&a✔ " + tagStr + " &a✔";
            lore = new String[]{ "&aCurrently active", "&7Shown before your name in chat.", "&7Click to keep selected." };
        } else if (unlocked) {
            displayName = tagStr;
            lore = new String[]{ "&7Shown before your name in chat.", "&7Click to select." };
        } else {
            int required = plugin.getConfigManager().getUnlockLevel("chat-tags", id);
            displayName = "&8✗ " + tagStr;
            lore = new String[]{ "&cLocked!", "&7Reach &bLevel " + required + " &7to unlock." };
            mat = Material.GRAY_DYE;
        }

        ItemStack item = Utils.buildItem(mat, displayName, lore);
        if (active) setGlint(item, true);
        stampPDC(item, "tag", id);
        return item;
    }

    // ── Helpers ───────────────────────────────────────────────────

    private void fillRow(Inventory inv, int row, Material mat) {
        ItemStack pane = Utils.buildItem(mat, " ");
        for (int col = 0; col < 9; col++) inv.setItem(row * 9 + col, pane);
    }

    private void setGlint(ItemStack item, boolean glint) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(glint);
            item.setItemMeta(meta);
        }
    }

    private void stampPDC(ItemStack item, String type, String value) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        var pdc = meta.getPersistentDataContainer();
        pdc.set(new org.bukkit.NamespacedKey(plugin, "cosmetic_type"),
            org.bukkit.persistence.PersistentDataType.STRING, type);
        pdc.set(new org.bukkit.NamespacedKey(plugin, "cosmetic_value"),
            org.bukkit.persistence.PersistentDataType.STRING, value);
        item.setItemMeta(meta);
    }

    private String colorCodeFor(String colorId) {
        return switch (colorId) {
            case "YELLOW"       -> "&e";
            case "GREEN"        -> "&a";
            case "AQUA"         -> "&b";
            case "LIGHT_PURPLE" -> "&d";
            case "GOLD"         -> "&6";
            case "RED"          -> "&c";
            case "DARK_PURPLE"  -> "&5";
            case "DARK_AQUA"    -> "&3";
            default             -> "&f";
        };
    }

    private String prettyName(String raw) {
        if (raw.isEmpty()) return raw;
        StringBuilder sb = new StringBuilder();
        for (String word : raw.toLowerCase().replace('_', ' ').split(" ")) {
            if (!word.isEmpty())
                sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
        }
        return sb.toString().trim();
    }
}
