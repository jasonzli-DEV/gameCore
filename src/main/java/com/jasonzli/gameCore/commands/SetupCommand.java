package com.jasonzli.gameCore.commands;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.minigames.Arena;
import com.jasonzli.gameCore.minigames.MinigameType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import org.bukkit.WorldCreator;

import java.io.File;
import java.util.*;
import java.util.stream.Stream;

/**
 * Guided setup wizard for minigame arenas.
 *
 * Quick-start:
 *   /setup new <hideandseek|tntrun|spleef> <arenaname>
 *   ➜ Follow the on-screen prompts.  Each action shows the next step automatically.
 *
 * All subcommands (usable after starting a session):
 *   world <name>            – switch which world the arena lives in
 *   pos1 / pos2             – mark the two opposite corners of the arena
 *   addspawn <type>         – add a spawn point (player / spectator / hider / seeker)
 *   clearspawns <type>      – clear all spawns of a type
 *   deathy                  – mark the Y level at which players die (TNT Run / Spleef)
 *   addfloor                – (TNT Run) register the current Y as a playable floor layer
 *   addblock <MATERIAL>     – (Hide & Seek) add a block players can disguise as
 *   clearblocks             – (Hide & Seek) clear all disguise blocks
 *   save                    – write to disk (kept disabled until you enable it)
 *   enable                  – save AND activate the arena immediately
 *   cancel                  – discard session without saving
 *   status                  – re-print the progress checklist
 *
 * Management (no active session needed):
 *   edit <game> <name>      – re-open an existing arena for editing
 *   list [game]             – list all arenas
 *   info <game> <name>      – print arena details
 *   toggle <game> <name>    – enable / disable an existing arena
 *   delete <game> <name>    – permanently delete an arena
 */
public class SetupCommand implements CommandExecutor, TabCompleter {

    private final GameCore plugin;
    // One active wizard session per admin
    private final Map<UUID, Arena> sessions = new HashMap<>();

    public SetupCommand(GameCore plugin) {
        this.plugin = plugin;
    }

    // ==================== Command dispatcher ====================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Utils.colorize("&cThis command is for players only."));
            return true;
        }
        if (!player.hasPermission("gamecore.admin")) {
            player.sendMessage(Utils.colorize("&cYou don't have permission to use /setup."));
            return true;
        }

        // /setup with no args: show progress if in session, otherwise help
        if (args.length == 0) {
            Arena session = sessions.get(player.getUniqueId());
            if (session != null) showProgress(player, session);
            else sendHelp(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            // ---- Wizard entry points ----
            case "new", "start"     -> cmdNew(player, args);
            case "edit"             -> cmdEdit(player, args);

            // ---- Session-scoped actions ----
            case "world"            -> cmdWorld(player, args);
            case "status"           -> { Arena s = requireSession(player); if (s != null) showProgress(player, s); }
            case "pos1"             -> cmdPos(player, true);
            case "pos2"             -> cmdPos(player, false);
            case "addspawn",
                 "setspawn"         -> cmdAddSpawn(player, args);
            case "clearspawns"      -> cmdClearSpawns(player, args);
            case "deathy"           -> cmdDeathY(player);
            case "addfloor"         -> cmdAddFloor(player);
            case "addblock"         -> cmdAddBlock(player, args);
            case "clearblocks"      -> cmdClearBlocks(player);
            case "save"             -> cmdSave(player, false);
            case "enable"           -> {
                // /setup enable <game> <name>: enable a saved arena
                // /setup enable:              save + enable current session
                if (args.length >= 3) cmdToggle(player, args, true);
                else { Arena s = requireSession(player); if (s != null) cmdSave(player, true); }
            }
            case "cancel"           -> cmdCancel(player);

            // ---- Management (no session) ----
            case "list"             -> cmdList(player, args);
            case "info"             -> cmdInfo(player, args);
            case "toggle"           -> cmdToggle(player, args, null);
            case "disable"          -> cmdToggle(player, args, false);
            case "delete"           -> cmdDelete(player, args);

            // ---- Legacy shorthand: /setup <game> <name> ----
            default -> {
                if (args.length >= 2) cmdNew(player, args);
                else sendHelp(player);
            }
        }
        return true;
    }

    // ==================== Wizard entry ====================

    private void cmdNew(Player player, String[] args) {
        // Accept both "/setup new <game> <name>" and legacy "/setup <game> <name>"
        int gameIdx = args[0].equalsIgnoreCase("new") || args[0].equalsIgnoreCase("start") ? 1 : 0;
        if (args.length < gameIdx + 2) {
            player.sendMessage(Utils.colorize("&cUsage: /setup new <hideandseek|tntrun|spleef> <arenaname>"));
            return;
        }
        MinigameType type = parseType(player, args[gameIdx]);
        if (type == null) return;
        String name = args[gameIdx + 1];

        // Warn if overwriting an existing session
        if (sessions.containsKey(player.getUniqueId())) {
            player.sendMessage(Utils.colorize("&e[Setup] &7Your previous unsaved session was discarded."));
        }

        Arena arena = new Arena(name, type);
        arena.setWorldName(player.getWorld().getName());
        sessions.put(player.getUniqueId(), arena);

        header(player, "New arena: " + name + " (" + type.getDisplayName() + ")");
        player.sendMessage(Utils.colorize("&7World set to: &b" + arena.getWorldName()
            + " &7(your current world)"));
        player.sendMessage(Utils.colorize("&7To use a different world, type &b/setup world <name>&7."));
        sendBlank(player);
        showWorldSelector(player);
        sendBlank(player);
        showProgress(player, arena);
    }

    private void cmdEdit(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(Utils.colorize("&cUsage: /setup edit <hideandseek|tntrun|spleef> <arenaname>"));
            return;
        }
        MinigameType type = parseType(player, args[1]);
        if (type == null) return;
        Arena arena = plugin.getArenaManager().getArena(type, args[2]);
        if (arena == null) {
            player.sendMessage(Utils.colorize("&cArena &e" + args[2] + " &cnot found. "
                + "Use &b/setup new &cto create it."));
            return;
        }
        if (sessions.containsKey(player.getUniqueId())) {
            player.sendMessage(Utils.colorize("&e[Setup] &7Your previous unsaved session was discarded."));
        }
        sessions.put(player.getUniqueId(), arena);
        header(player, "Editing: " + arena.getName() + " (" + type.getDisplayName() + ")");
        showProgress(player, arena);
    }

    // ==================== Session actions ====================

    private void cmdWorld(Player player, String[] args) {
        Arena session = requireSession(player);
        if (session == null) return;

        if (args.length < 2) {
            showWorldSelector(player);
            return;
        }
        String worldName = args[1];
        boolean loaded = Bukkit.getWorld(worldName) != null;
        boolean folderExists = new File(Bukkit.getWorldContainer(), worldName + "/level.dat").exists()
                            || new File(Bukkit.getWorldContainer(), worldName).isDirectory();

        if (!loaded && !folderExists) {
            player.sendMessage(Utils.colorize("&cNo world folder named &e" + worldName + " &cwas found."));
            showWorldSelector(player);
            return;
        }
        session.setWorldName(worldName);
        if (loaded) {
            World world = Bukkit.getWorld(worldName);
            player.teleport(world.getSpawnLocation());
            player.sendMessage(Utils.colorize("&a✓ &eWorld set to: &b" + worldName + " &7— teleported to spawn."));
        } else {
            // World folder exists but isn't loaded — load it now
            player.sendMessage(Utils.colorize("&e⚙ &eLoading world &b" + worldName + "&e, please wait..."));
            Bukkit.getScheduler().runTask(plugin, () -> {
                World world = Bukkit.createWorld(new WorldCreator(worldName));
                if (world != null) {
                    player.teleport(world.getSpawnLocation());
                    player.sendMessage(Utils.colorize("&a✓ &eWorld &b" + worldName + " &eloaded — teleported to spawn."));
                } else {
                    player.sendMessage(Utils.colorize("&c✗ &eFailed to load world &b" + worldName
                        + "&c. Check server console for errors."));
                }
            });
        }
        showProgress(player, session);
    }

    private void cmdPos(Player player, boolean isMin) {
        Arena session = requireSession(player);
        if (session == null) return;
        if (isMin) {
            session.setMinBounds(player.getLocation().getBlock().getLocation());
            player.sendMessage(Utils.colorize("&a✓ &eCorner 1 (min) set at &b" + locStr(player.getLocation())));
        } else {
            session.setMaxBounds(player.getLocation().getBlock().getLocation());
            player.sendMessage(Utils.colorize("&a✓ &eCorner 2 (max) set at &b" + locStr(player.getLocation())));
        }
        showProgress(player, session);
    }

    private void cmdAddSpawn(Player player, String[] args) {
        Arena session = requireSession(player);
        if (session == null) return;
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /setup addspawn <player|spectator|hider|seeker>"));
            showSpawnHelp(player, session);
            return;
        }
        String spawnType = args[1].toLowerCase();
        switch (spawnType) {
            case "spectator", "spec" -> {
                session.setSpectatorSpawn(player.getLocation());
                player.sendMessage(Utils.colorize("&a✓ &eSpectator spawn set at &b" + locStr(player.getLocation())));
            }
            case "player" -> {
                session.getPlayerSpawns().add(player.getLocation());
                player.sendMessage(Utils.colorize("&a✓ &ePlayer spawn #" + session.getPlayerSpawns().size()
                    + " added at &b" + locStr(player.getLocation())));
            }
            case "seeker" -> {
                if (session.getType() != MinigameType.HIDEANDSEEK) {
                    player.sendMessage(Utils.colorize("&cSeeker spawn is only for &bHide & Seek&c."));
                    return;
                }
                session.setSeekerSpawn(player.getLocation());
                player.sendMessage(Utils.colorize("&a✓ &eSeeker spawn set at &b" + locStr(player.getLocation())));
            }
            case "hider" -> {
                if (session.getType() != MinigameType.HIDEANDSEEK) {
                    player.sendMessage(Utils.colorize("&cHider spawns are only for &bHide & Seek&c."));
                    return;
                }
                session.getHiderSpawns().add(player.getLocation());
                player.sendMessage(Utils.colorize("&a✓ &eHider spawn #" + session.getHiderSpawns().size()
                    + " added at &b" + locStr(player.getLocation())));
            }
            default -> {
                player.sendMessage(Utils.colorize("&cUnknown spawn type: &e" + spawnType));
                showSpawnHelp(player, session);
                return;
            }
        }
        showProgress(player, session);
    }

    private void cmdClearSpawns(Player player, String[] args) {
        Arena session = requireSession(player);
        if (session == null) return;
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /setup clearspawns <player|spectator|hider|seeker>"));
            return;
        }
        switch (args[1].toLowerCase()) {
            case "spectator", "spec" -> { session.setSpectatorSpawn(null); player.sendMessage(Utils.colorize("&eSpectator spawn cleared.")); }
            case "player"            -> { session.getPlayerSpawns().clear(); player.sendMessage(Utils.colorize("&eAll player spawns cleared.")); }
            case "hider"             -> { session.getHiderSpawns().clear(); player.sendMessage(Utils.colorize("&eAll hider spawns cleared.")); }
            case "seeker"            -> { session.setSeekerSpawn(null); player.sendMessage(Utils.colorize("&eSeeker spawn cleared.")); }
            default -> player.sendMessage(Utils.colorize("&cUnknown spawn type: " + args[1]));
        }
        showProgress(player, session);
    }

    private void cmdDeathY(Player player) {
        Arena session = requireSession(player);
        if (session == null) return;
        int y = player.getLocation().getBlockY();
        session.setDeathY(y);
        player.sendMessage(Utils.colorize("&a✓ &eDeath Y set to &b" + y
            + " &7(players at or below this height are eliminated)"));
        showProgress(player, session);
    }

    private void cmdAddFloor(Player player) {
        Arena session = requireSession(player);
        if (session == null) return;
        if (session.getType() != MinigameType.TNTRUN) {
            player.sendMessage(Utils.colorize("&cFloor levels are only used in &bTNT Run&c."));
            return;
        }
        int y = player.getLocation().getBlockY();
        if (session.getFloorLevels().contains(y)) {
            player.sendMessage(Utils.colorize("&eFloor at Y=" + y + " is already registered."));
            return;
        }
        session.getFloorLevels().add(y);
        Collections.sort(session.getFloorLevels());
        player.sendMessage(Utils.colorize("&a✓ &eFloor layer " + session.getFloorLevels().size()
            + " registered at Y=&b" + y + " &7(sorted: " + session.getFloorLevels() + ")"));
        showProgress(player, session);
    }

    private void cmdAddBlock(Player player, String[] args) {
        Arena session = requireSession(player);
        if (session == null) return;
        if (session.getType() != MinigameType.HIDEANDSEEK) {
            player.sendMessage(Utils.colorize("&cDisguise blocks are only for &bHide & Seek&c."));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(Utils.colorize("&cUsage: /setup addblock <MATERIAL>  (e.g. OAK_LOG, STONE, DIRT)"));
            return;
        }
        String matName = args[1].toUpperCase();
        try {
            Material mat = Material.valueOf(matName);
            if (!mat.isBlock()) {
                player.sendMessage(Utils.colorize("&c" + matName + " is not a block. Only block materials can be used."));
                return;
            }
            if (session.getDisguiseBlocks().contains(matName)) {
                player.sendMessage(Utils.colorize("&e" + matName + " is already in the disguise list."));
                return;
            }
            session.getDisguiseBlocks().add(matName);
            player.sendMessage(Utils.colorize("&a✓ &eAdded disguise block: &b" + matName
                + " &7(total: " + session.getDisguiseBlocks().size() + ")"));
        } catch (IllegalArgumentException e) {
            player.sendMessage(Utils.colorize("&cUnknown material: &e" + matName
                + "&c. Use the Minecraft block ID in UPPER_SNAKE_CASE."));
        }
        showProgress(player, session);
    }

    private void cmdClearBlocks(Player player) {
        Arena session = requireSession(player);
        if (session == null) return;
        session.getDisguiseBlocks().clear();
        player.sendMessage(Utils.colorize("&eAll disguise blocks cleared."));
        showProgress(player, session);
    }

    private void cmdSave(Player player, boolean andEnable) {
        Arena session = requireSession(player);
        if (session == null) return;

        boolean valid = session.isComplete();
        if (!valid && andEnable) {
            player.sendMessage(Utils.colorize("&c[Setup] The arena is not complete. Fix the missing items before enabling:"));
            showProgress(player, session);
            return;
        }

        if (andEnable) session.setEnabled(true);
        plugin.getArenaManager().saveArena(session);
        sessions.remove(player.getUniqueId());

        sendBlank(player);
        header(player, "Arena saved!");
        if (andEnable && valid) {
            player.sendMessage(Utils.colorize("&a✓ &b" + session.getName() + " &ais saved and &aENABLED&a!"));
            player.sendMessage(Utils.colorize("&7Players can now join with &b/" + session.getType().name().toLowerCase()));
        } else if (!valid) {
            player.sendMessage(Utils.colorize("&e⚠ &b" + session.getName()
                + " &esaved but is &cINCOMPLETE&e — it won't be usable until all required fields are set."));
            player.sendMessage(Utils.colorize("&7Run &b/setup edit " + session.getType().name().toLowerCase()
                + " " + session.getName() + " &7to resume later."));
        } else {
            player.sendMessage(Utils.colorize("&a✓ &b" + session.getName() + " &asaved. &7(currently disabled)"));
            player.sendMessage(clickableCmd("Click to enable now", "/setup enable "
                + session.getType().name().toLowerCase() + " " + session.getName(), NamedTextColor.YELLOW));
        }
        sendBlank(player);
    }

    private void cmdCancel(Player player) {
        Arena session = sessions.remove(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Utils.colorize("&7You don't have an active setup session."));
        } else {
            player.sendMessage(Utils.colorize("&e[Setup] &7Session cancelled. No changes were saved."));
        }
    }

    // ==================== Management commands ====================

    private void cmdList(Player player, String[] args) {
        MinigameType filter = null;
        if (args.length >= 2) {
            filter = parseType(null, args[1]);
        }

        boolean any = false;
        header(player, "Arena List");
        for (MinigameType type : MinigameType.values()) {
            if (filter != null && filter != type) continue;
            var list = plugin.getArenaManager().getArenas(type);
            if (list.isEmpty()) continue;
            any = true;
            player.sendMessage(Utils.colorize("&b" + type.getDisplayName() + ":"));
            for (Arena a : list) {
                String icon  = a.isValid() ? "&a✓" : (a.isEnabled() ? "&e⚠" : "&c✗");
                String state = a.isValid() ? "enabled" : (a.isEnabled() ? "enabled but incomplete" : "disabled");

                // Clickable [edit] and [toggle] buttons
                Component line = Utils.colorize("  " + icon + " &f" + a.getName() + " &8[" + state + "] ");
                Component editBtn = Component.text("[edit]")
                    .color(NamedTextColor.AQUA)
                    .decorate(TextDecoration.UNDERLINED)
                    .clickEvent(ClickEvent.runCommand("/setup edit "
                        + type.name().toLowerCase() + " " + a.getName()))
                    .hoverEvent(HoverEvent.showText(Component.text("Click to edit " + a.getName())));
                Component toggleBtn = Component.text(a.isEnabled() ? " [disable]" : " [enable]")
                    .color(a.isEnabled() ? NamedTextColor.RED : NamedTextColor.GREEN)
                    .decorate(TextDecoration.UNDERLINED)
                    .clickEvent(ClickEvent.runCommand("/setup toggle "
                        + type.name().toLowerCase() + " " + a.getName()))
                    .hoverEvent(HoverEvent.showText(Component.text(
                        (a.isEnabled() ? "Disable" : "Enable") + " " + a.getName())));
                player.sendMessage(line.append(editBtn).append(toggleBtn));
            }
        }
        if (!any) player.sendMessage(Utils.colorize("&7No arenas found. Create one with &b/setup new <game> <name>&7."));
    }

    private void cmdInfo(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(Utils.colorize("&cUsage: /setup info <game> <name>"));
            return;
        }
        MinigameType type = parseType(player, args[1]);
        if (type == null) return;
        Arena arena = plugin.getArenaManager().getArena(type, args[2]);
        if (arena == null) { player.sendMessage(Utils.colorize("&cArena not found.")); return; }
        showProgress(player, arena);
    }

    private void cmdToggle(Player player, String[] args, Boolean forceTo) {
        if (args.length < 3) {
            player.sendMessage(Utils.colorize("&cUsage: /setup toggle <game> <name>"));
            return;
        }
        MinigameType type = parseType(player, args[1]);
        if (type == null) return;
        Arena arena = plugin.getArenaManager().getArena(type, args[2]);
        if (arena == null) { player.sendMessage(Utils.colorize("&cArena not found.")); return; }
        boolean newState = (forceTo != null) ? forceTo : !arena.isEnabled();
        if (newState && !arena.isComplete()) {
            player.sendMessage(Utils.colorize("&c[Setup] &eThis arena is incomplete and cannot be enabled yet."));
            showProgress(player, arena);
            return;
        }
        arena.setEnabled(newState);
        plugin.getArenaManager().saveArena(arena);
        player.sendMessage(Utils.colorize((newState ? "&a✓ " : "&c✗ ") + "&b" + arena.getName()
            + (newState ? " &aenabled." : " &cdisabled.")));
    }

    private void cmdDelete(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(Utils.colorize("&cUsage: /setup delete <game> <name>"));
            return;
        }
        MinigameType type = parseType(player, args[1]);
        if (type == null) return;
        Arena arena = plugin.getArenaManager().getArena(type, args[2]);
        if (arena == null) { player.sendMessage(Utils.colorize("&cArena not found.")); return; }
        plugin.getArenaManager().deleteArena(arena);
        // Also remove if in session
        sessions.values().remove(arena);
        player.sendMessage(Utils.colorize("&c✗ &eArena &b" + arena.getName() + " &edeleted permanently."));
    }

    // ==================== Progress display ====================

    /**
     * Prints a visual checklist of what has and hasn't been set up,
     * then suggests the next required command as a clickable link.
     */
    private void showProgress(Player player, Arena arena) {
        boolean inSession = sessions.containsKey(player.getUniqueId());

        header(player, "Setup: " + arena.getName() + " — " + arena.getType().getDisplayName());
        player.sendMessage(Utils.colorize("&7World: &b" + arena.getWorldName()
            + (inSession ? "  &8[/setup world <name>]" : "")));
        sendBlank(player);

        // Universal fields
        checkRow(player, "Arena bounds (pos1 + pos2)",
            arena.getMinBounds() != null && arena.getMaxBounds() != null,
            "Stand at one corner → /setup pos1  |  other corner → /setup pos2",
            "/setup pos1");
        checkRow(player, "Spectator spawn",
            arena.getSpectatorSpawn() != null,
            "Stand at the spectator platform → /setup addspawn spectator",
            "/setup addspawn spectator");

        // Per-game fields
        switch (arena.getType()) {
            case HIDEANDSEEK -> {
                checkRow(player, "Hider spawns (" + arena.getHiderSpawns().size() + " set)",
                    !arena.getHiderSpawns().isEmpty(),
                    "Stand at each hider start location → /setup addspawn hider",
                    "/setup addspawn hider");
                checkRow(player, "Seeker spawn",
                    arena.getSeekerSpawn() != null,
                    "Stand at the seeker cage/start → /setup addspawn seeker",
                    "/setup addspawn seeker");
                checkRow(player, "Disguise blocks (" + arena.getDisguiseBlocks().size() + " set)",
                    !arena.getDisguiseBlocks().isEmpty(),
                    "Add blocks players can hide as → /setup addblock OAK_LOG",
                    "/setup addblock OAK_LOG");
            }
            case TNTRUN -> {
                checkRow(player, "Player spawns (" + arena.getPlayerSpawns().size() + " set)",
                    !arena.getPlayerSpawns().isEmpty(),
                    "Stand at each player start location → /setup addspawn player",
                    "/setup addspawn player");
                checkRow(player, "Floor layers (" + arena.getFloorLevels().size() + " registered)",
                    !arena.getFloorLevels().isEmpty(),
                    "Stand on each TNT floor → /setup addfloor  (need to register all " + arena.getFloorLevels().size() + " floors)",
                    "/setup addfloor");
                checkRow(player, "Death Y (fall limit)",
                    arena.getDeathY() != Integer.MIN_VALUE,
                    "Stand below the lowest floor → /setup deathy",
                    "/setup deathy");
            }
            case SPLEEF -> {
                checkRow(player, "Player spawns (" + arena.getPlayerSpawns().size() + " set)",
                    !arena.getPlayerSpawns().isEmpty(),
                    "Stand at each player start location → /setup addspawn player",
                    "/setup addspawn player");
                checkRow(player, "Death Y (fall limit)",
                    arena.getDeathY() != Integer.MIN_VALUE,
                    "Stand below the spleef platform → /setup deathy",
                    "/setup deathy");
            }
        }

        sendBlank(player);

        // Next-step suggestion (first missing required item)
        String nextCmd = getNextCommand(arena);
        if (nextCmd != null && inSession) {
            player.sendMessage(
                Component.text("➜ Next: ").color(NamedTextColor.YELLOW)
                    .append(Component.text(nextCmd)
                        .color(NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(nextCmd))
                        .hoverEvent(HoverEvent.showText(Component.text("Click to fill in the command"))))
            );
        } else if (arena.isComplete() && inSession) {
            player.sendMessage(Utils.colorize("&a&l✓ Arena is complete!"));
            player.sendMessage(
                Component.text("  ").append(
                    Component.text("[Save & Enable]")
                        .color(NamedTextColor.GREEN)
                        .decorate(TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/setup enable"))
                        .hoverEvent(HoverEvent.showText(Component.text("Save and enable the arena now"))))
                .append(Component.text("  "))
                .append(
                    Component.text("[Save only]")
                        .color(NamedTextColor.YELLOW)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.runCommand("/setup save"))
                        .hoverEvent(HoverEvent.showText(Component.text("Save without enabling"))))
                .append(Component.text("  "))
                .append(
                    Component.text("[Cancel]")
                        .color(NamedTextColor.RED)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.runCommand("/setup cancel"))
                        .hoverEvent(HoverEvent.showText(Component.text("Discard session"))))
            );
        }
        sendBlank(player);
    }

    /** Sends a single check/cross row. If missing and in session, the command is clickable. */
    private void checkRow(Player player, String label, boolean done, String hint, String clickCmd) {
        if (done) {
            player.sendMessage(Component.text("  ").color(NamedTextColor.WHITE)
                .append(Component.text("✓ ").color(NamedTextColor.GREEN))
                .append(Component.text(label).color(NamedTextColor.GRAY)));
        } else {
            boolean inSession = sessions.containsKey(player.getUniqueId());
            Component row = Component.text("  ").color(NamedTextColor.WHITE)
                .append(Component.text("✗ ").color(NamedTextColor.RED))
                .append(Component.text(label).color(NamedTextColor.WHITE));
            if (inSession) {
                row = row.append(Component.text("  →  ").color(NamedTextColor.DARK_GRAY))
                    .append(Component.text(clickCmd)
                        .color(NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(clickCmd))
                        .hoverEvent(HoverEvent.showText(Component.text(hint))));
            }
            player.sendMessage(row);
        }
    }

    /** Returns the command string for the first missing required item, or null if complete. */
    private String getNextCommand(Arena arena) {
        if (arena.getMinBounds() == null) return "/setup pos1";
        if (arena.getMaxBounds() == null) return "/setup pos2";
        if (arena.getSpectatorSpawn() == null) return "/setup addspawn spectator";
        return switch (arena.getType()) {
            case HIDEANDSEEK -> {
                if (arena.getHiderSpawns().isEmpty()) yield "/setup addspawn hider";
                if (arena.getSeekerSpawn() == null) yield "/setup addspawn seeker";
                if (arena.getDisguiseBlocks().isEmpty()) yield "/setup addblock OAK_LOG";
                yield null;
            }
            case TNTRUN -> {
                if (arena.getPlayerSpawns().isEmpty()) yield "/setup addspawn player";
                if (arena.getFloorLevels().isEmpty()) yield "/setup addfloor";
                if (arena.getDeathY() == Integer.MIN_VALUE) yield "/setup deathy";
                yield null;
            }
            case SPLEEF -> {
                if (arena.getPlayerSpawns().isEmpty()) yield "/setup addspawn player";
                if (arena.getDeathY() == Integer.MIN_VALUE) yield "/setup deathy";
                yield null;
            }
        };
    }

    // ==================== World selector ====================

    private void showWorldSelector(Player player) {
        // Collect loaded worlds first, then scan the world container for unloaded ones
        Set<String> loaded = new LinkedHashSet<>();
        Bukkit.getWorlds().forEach(w -> loaded.add(w.getName()));

        Set<String> allWorlds = new LinkedHashSet<>(loaded);
        File[] entries = Bukkit.getWorldContainer().listFiles();
        if (entries != null) {
            for (File dir : entries) {
                if (dir.isDirectory() && new File(dir, "level.dat").exists()) {
                    allWorlds.add(dir.getName());
                }
            }
        }

        Arena session = sessions.get(player.getUniqueId());
        String currentWorld = session != null ? session.getWorldName() : "";

        Component line = Component.text("  Worlds: ").color(NamedTextColor.GRAY);
        for (String worldName : allWorlds) {
            boolean active   = worldName.equals(currentWorld);
            boolean isLoaded = loaded.contains(worldName);
            Component btn = Component.text("[" + worldName + "]")
                .color(active ? NamedTextColor.GREEN
                              : isLoaded ? NamedTextColor.AQUA : NamedTextColor.YELLOW)
                .decorate(active ? TextDecoration.BOLD : TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.runCommand("/setup world " + worldName))
                .hoverEvent(HoverEvent.showText(Component.text(
                    active ? "✓ Selected"
                           : isLoaded ? "Click — " + worldName
                                      : "⚠ Not loaded — " + worldName)));
            line = line.append(btn).append(Component.text(" "));
        }
        player.sendMessage(line);
        if (allWorlds.stream().anyMatch(w -> !loaded.contains(w))) {
            player.sendMessage(Utils.colorize("  &eYellow &7= world folder found but not loaded."));
        }
    }

    // ==================== Help ====================

    private void sendHelp(Player player) {
        header(player, "Arena Setup");
        player.sendMessage(Utils.colorize("&eCreate a new arena:"));
        player.sendMessage(clickableCmd("  /setup new hideandseek <name>", "/setup new hideandseek ", NamedTextColor.AQUA));
        player.sendMessage(clickableCmd("  /setup new tntrun <name>",       "/setup new tntrun ",       NamedTextColor.AQUA));
        player.sendMessage(clickableCmd("  /setup new spleef <name>",        "/setup new spleef ",        NamedTextColor.AQUA));
        sendBlank(player);
        player.sendMessage(Utils.colorize("&eManage existing arenas:"));
        player.sendMessage(clickableCmd("  /setup list",                     "/setup list",               NamedTextColor.AQUA));
        player.sendMessage(clickableCmd("  /setup edit <game> <name>",       "/setup edit ",              NamedTextColor.AQUA));
        player.sendMessage(clickableCmd("  /setup delete <game> <name>",     "/setup delete ",            NamedTextColor.RED));
        sendBlank(player);
        player.sendMessage(Utils.colorize("&7Once a session is active, type &b/setup &7to see the progress checklist."));
        sendBlank(player);
    }

    private void showSpawnHelp(Player player, Arena arena) {
        player.sendMessage(Utils.colorize("&7Valid spawn types for &b" + arena.getType().getDisplayName() + "&7:"));
        player.sendMessage(Utils.colorize("  &b- spectator &7(all games)"));
        if (arena.getType() == MinigameType.HIDEANDSEEK) {
            player.sendMessage(Utils.colorize("  &b- hider &7(start locations for hiding players)"));
            player.sendMessage(Utils.colorize("  &b- seeker &7(seeker's cage location)"));
        } else {
            player.sendMessage(Utils.colorize("  &b- player &7(start locations for all players)"));
        }
    }

    // ==================== Helpers ====================

    private Arena requireSession(Player player) {
        Arena session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Utils.colorize("&cYou don't have an active setup session."));
            player.sendMessage(Utils.colorize("&7Start one with &b/setup new <game> <arenaname>&7."));
        }
        return session;
    }

    private MinigameType parseType(Player player, String arg) {
        if (arg == null) return null;
        try {
            return MinigameType.valueOf(arg.toUpperCase());
        } catch (IllegalArgumentException e) {
            if (player != null) {
                player.sendMessage(Utils.colorize("&cUnknown minigame: &e" + arg
                    + "&c. Valid options: &bhideandseek&c, &btntrun&c, &bspleef"));
            }
            return null;
        }
    }

    private void header(Player player, String title) {
        player.sendMessage(Utils.colorize("&8&m        &r &b&l" + title + " &8&m        "));
    }

    private void sendBlank(Player player) {
        player.sendMessage(Component.empty());
    }

    private String locStr(org.bukkit.Location loc) {
        return String.format("%.0f, %.0f, %.0f", loc.getX(), loc.getY(), loc.getZ());
    }

    /** Creates a Component that looks like a command and runs/suggests it on click. */
    private Component clickableCmd(String label, String cmd, NamedTextColor color) {
        boolean suggest = cmd.endsWith(" "); // trailing space = suggest (needs completion)
        return Component.text(label).color(color)
            .decorate(TextDecoration.UNDERLINED)
            .clickEvent(suggest ? ClickEvent.suggestCommand(cmd) : ClickEvent.runCommand(cmd))
            .hoverEvent(HoverEvent.showText(Component.text(suggest ? "Click to start typing" : "Click to run: " + cmd)));
    }

    // ==================== Tab completion ====================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        if (!player.hasPermission("gamecore.admin")) return List.of();

        if (args.length == 1) {
            return Stream.of("new", "edit", "list", "info", "delete", "toggle",
                    "world", "status", "pos1", "pos2", "addspawn", "clearspawns",
                    "deathy", "addfloor", "addblock", "clearblocks",
                    "save", "enable", "cancel",
                    // legacy shorthand
                    "hideandseek", "tntrun", "spleef")
                .filter(s -> s.startsWith(args[0].toLowerCase()))
                .toList();
        }

        String sub = args[0].toLowerCase();

        if (args.length == 2) {
            return switch (sub) {
                case "new", "start", "edit", "list", "info", "delete", "toggle",
                     "enable", "disable", "hideandseek", "tntrun", "spleef" ->
                    Stream.of(MinigameType.values())
                        .map(t -> t.name().toLowerCase())
                        .filter(n -> n.startsWith(args[1].toLowerCase()))
                        .toList();
                case "addspawn", "setspawn", "clearspawns" ->
                    List.of("player", "spectator", "hider", "seeker").stream()
                        .filter(s -> s.startsWith(args[1].toLowerCase())).toList();
                case "world" -> {
                    Set<String> worlds = new LinkedHashSet<>();
                    Bukkit.getWorlds().forEach(w -> worlds.add(w.getName()));
                    File[] wDirs = Bukkit.getWorldContainer().listFiles();
                    if (wDirs != null) {
                        for (File d : wDirs) {
                            if (d.isDirectory() && new File(d, "level.dat").exists())
                                worlds.add(d.getName());
                        }
                    }
                    yield worlds.stream()
                        .filter(n -> n.startsWith(args[1].toLowerCase()))
                        .toList();
                }
                case "addblock" ->
                    Stream.of(Material.values())
                        .filter(Material::isBlock)
                        .map(Material::name)
                        .filter(n -> n.startsWith(args[1].toUpperCase()))
                        .limit(20)
                        .toList();
                default -> List.of();
            };
        }

        // /setup new/edit <game> → suggest arena name (existing for edit)
        if (args.length == 3 && (sub.equals("edit") || sub.equals("info")
                || sub.equals("delete") || sub.equals("toggle")
                || sub.equals("enable") || sub.equals("disable"))) {
            MinigameType type = parseType(null, args[1]);
            if (type != null) {
                return plugin.getArenaManager().getArenas(type).stream()
                    .map(Arena::getName)
                    .filter(n -> n.startsWith(args[2].toLowerCase()))
                    .toList();
            }
        }

        return List.of();
    }
}
