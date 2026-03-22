package com.jasonzli.gameCore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class Utils {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private Utils() {}

    /** Convert &x color-coded string to an Adventure Component */
    public static Component colorize(String text) {
        return LEGACY.deserialize(text);
    }

    /** Build an ItemStack with a display name and lore (supports & color codes) */
    public static ItemStack buildItem(Material material, String name, String... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorize(name));
            List<Component> lore = new ArrayList<>();
            for (String line : loreLines) {
                lore.add(colorize(line));
            }
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Format a duration (seconds) as MM:SS */
    public static String formatTime(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }
}
