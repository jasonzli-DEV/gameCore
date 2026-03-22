package com.jasonzli.gameCore.listeners;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.managers.PartyManager;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import com.jasonzli.gameCore.minigames.hideandseek.HideAndSeekGame;
import com.jasonzli.gameCore.minigames.spleef.SpleefGame;
import com.jasonzli.gameCore.minigames.tntrun.TNTRunGame;
import com.jasonzli.gameCore.minigames.MinigameType;
import com.jasonzli.gameCore.Utils;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Interaction;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.Event.Result;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/**
 * Handles game-specific block/entity events:
 * - TNT Run: removes blocks when stepped on
 * - Spleef: allows shovel to break floor blocks
 * - Hide & Seek: block disguise on right-click, hit detection
 * - Spectator hotbar item right-click handling
 */
public class BlockListener implements Listener {

    private final GameCore plugin;

    public BlockListener(GameCore plugin) {
        this.plugin = plugin;
    }

    // ---- TNT Run: track player movement over blocks ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (event.isCancelled()) return;
        // Only care about horizontal block changes (player stepped onto new X/Z block)
        Location from = event.getFrom();
        Location to   = event.getTo();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) return;

        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game != null) {
            enforceArenaBoundary(game, player, from, to, false, event);
        }

        if (game instanceof TNTRunGame tntGame
            && tntGame.isActivePlayer(player.getUniqueId())
            && game.getState() == com.jasonzli.gameCore.minigames.GameState.IN_GAME) {
            tntGame.removeFeetBlocks(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game == null) return;
        enforceArenaBoundary(game, player, event.getFrom(), event.getTo(), true, event);
    }

    // ---- TNT Run: double jump (space bar in air) ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        if (!event.isFlying()) return; // only intercept the "start flying" press
        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (!(game instanceof TNTRunGame tntGame)) return;
        if (!tntGame.isActivePlayer(player.getUniqueId())) return;
        if (game.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME) return;
        event.setCancelled(true);
        tntGame.handleDoubleJump(player);
    }

    // ---- Spleef: allow break only for spleef blocks with shovel ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);

        if (game == null) return;

        if (game instanceof SpleefGame spleefGame) {
            if (!spleefGame.isActivePlayer(player.getUniqueId())) {
                event.setCancelled(true);
                return;
            }
            // Only allow breaking valid spleef blocks with a shovel
            ItemStack held = player.getInventory().getItemInMainHand();
            boolean hasShovel = held.getType().name().endsWith("_SHOVEL");
            if (!hasShovel || !spleefGame.handleBlockBreak(player, event.getBlock())) {
                event.setCancelled(true);
                return;
            }
            event.setDropItems(false);
            event.setExpToDrop(0);
            return;
        }

        // In any other game, block breaking is not allowed
        if (game.isActivePlayer(player.getUniqueId()) || game.isSpectator(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // ---- Hide & Seek: right-click block item to disguise ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();

        // Handle spectator hotbar items
        handleSpectatorHotbarClick(player, event);
        if (!event.getAction().isRightClick()) return;

        // Handle H&S disguise
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (!(game instanceof HideAndSeekGame hasGame)) return;
        if (game.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME) return;
        if (!hasGame.isHider(player.getUniqueId())) return;

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held == null || held.getType() == Material.AIR) return;

        // Check if item is a block type (used as disguise)
        if (!held.getType().isBlock()) return;

        event.setCancelled(true);
        event.setUseInteractedBlock(Result.DENY);
        event.setUseItemInHand(Result.DENY);
        hasGame.applyDisguise(player, held.getType());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (!(game instanceof HideAndSeekGame hasGame)) return;
        if (game.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME) return;
        if (!hasGame.isHider(player.getUniqueId())) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPropHitboxInteract(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction interaction)) return;
        Player player = event.getPlayer();

        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (!(game instanceof HideAndSeekGame hasGame)) return;
        if (game.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME) return;
        if (!hasGame.isHider(player.getUniqueId())) return;

        UUID owner = hasGame.getHiderByHitbox(interaction.getUniqueId());
        if (owner == null || !owner.equals(player.getUniqueId())) return;

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held == null || held.getType() == Material.AIR || !held.getType().isBlock()) return;

        event.setCancelled(true);
        hasGame.applyDisguise(player, held.getType());
    }

    // ---- Hide & Seek: seeker hits hider to eliminate ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;

        if (event.getEntity() instanceof Interaction interaction) {
            BaseMinigame attackerGame = plugin.getMinigameManager().getGameForPlayer(attacker);
            if (!(attackerGame instanceof HideAndSeekGame hasGame)) {
                event.setCancelled(true);
                return;
            }
            if (attackerGame.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME) {
                event.setCancelled(true);
                return;
            }

            UUID owner = hasGame.getHiderByHitbox(interaction.getUniqueId());
            if (owner == null) return;
            if (!hasGame.isSeeker(attacker.getUniqueId())) {
                event.setCancelled(true);
                return;
            }
            if (!hasGame.isSeekerReleased()) {
                event.setCancelled(true);
                attacker.sendMessage(Utils.colorize("&cWait for hiders to hide first!"));
                return;
            }

            Player victim = org.bukkit.Bukkit.getPlayer(owner);
            event.setCancelled(true);
            if (victim != null && hasGame.isActivePlayer(victim.getUniqueId())) {
                hasGame.eliminatePlayer(victim);
            }
            return;
        }

        if (!(event.getEntity() instanceof Player victim)) return;

        BaseMinigame attackerGame = plugin.getMinigameManager().getGameForPlayer(attacker);
        BaseMinigame victimGame = plugin.getMinigameManager().getGameForPlayer(victim);

        if (attackerGame == null && victimGame == null) {
            event.setCancelled(true);
            return;
        }

        if (attackerGame == null || victimGame == null || attackerGame != victimGame) {
            event.setCancelled(true);
            return;
        }

        BaseMinigame game = attackerGame;
        if (game.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME) {
            event.setCancelled(true);
            return;
        }

        // H&S: seeker can eliminate hiders once released
        if (game instanceof HideAndSeekGame hasGame) {
            if (hasGame.isSeeker(attacker.getUniqueId()) && hasGame.isHider(victim.getUniqueId())) {
                if (!hasGame.isSeekerReleased()) {
                    event.setCancelled(true);
                    attacker.sendMessage(Utils.colorize("&cWait for hiders to hide first!"));
                } else {
                    event.setCancelled(true);
                    hasGame.eliminatePlayer(victim);
                }
                return;
            }
        }

        // All other PvP in any minigame is cancelled
        event.setCancelled(true);
    }

    // ---- Cancel all environmental/structural damage for in-game players ----
    // (PvP is handled separately in onEntityDamageByEntity above)

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnvironmentalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event instanceof EntityDamageByEntityEvent) return; // handled above
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game == null || game.isActivePlayer(player.getUniqueId()) || game.isSpectator(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // ---- Prevent hunger depletion in arenas ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game == null) return;
        if (game.isActivePlayer(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    private void handleSpectatorHotbarClick(Player player, PlayerInteractEvent event) {
        if (!event.getAction().isRightClick()) return;
        BaseMinigame game = plugin.getMinigameManager().getGameForPlayer(player);
        if (game == null) return;

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held == null || held.getType() == Material.AIR) return;
        ItemMeta heldMeta = held.getItemMeta();
        if (heldMeta == null) return;

        NamespacedKey actionKey = new NamespacedKey(plugin, "spectator_action");
        String action = heldMeta.getPersistentDataContainer()
            .get(actionKey, PersistentDataType.STRING);
        if (action == null) return;

        event.setCancelled(true);
        PartyManager.Party party = plugin.getPartyManager().getParty(player.getUniqueId());
        if (party != null) {
            if (!party.leader().equals(player.getUniqueId())) {
                player.sendMessage(Utils.colorize("&e[Party] Only the party leader can use this end-of-game action."));
                return;
            }

            for (Player member : plugin.getPartyManager().getOnlineMembersInParty(player.getUniqueId())) {
                BaseMinigame memberGame = plugin.getMinigameManager().getGameForPlayer(member);
                if (memberGame != game) continue;
                executeSpectatorAction(game, member, action);
            }
            return;
        }

        executeSpectatorAction(game, player, action);
    }

    private void executeSpectatorAction(BaseMinigame game, Player actor, String action) {
        if ("return_lobby".equals(action)) {
            if (game.getState() == com.jasonzli.gameCore.minigames.GameState.ENDING || game.getState() == com.jasonzli.gameCore.minigames.GameState.IDLE) {
                game.handleSpectatorReturnToLobby(actor);
            } else if (game.getArena().getSpectatorSpawn() != null) {
                actor.teleportAsync(game.getArena().getSpectatorSpawn());
                actor.sendMessage(Utils.colorize("&eYou cannot leave the arena while spectating this match."));
            }
        } else if ("requeue".equals(action)) {
            game.handleSpectatorRequeue(actor);
        }
    }

    private void enforceArenaBoundary(BaseMinigame game, Player player, Location from, Location to,
                                      boolean teleportEvent, org.bukkit.event.Cancellable cancellable) {
        if (to == null || from == null) return;

        if (!game.containsPlayer(player.getUniqueId())) return;
        if (game.getState() == com.jasonzli.gameCore.minigames.GameState.ENDING || game.getState() == com.jasonzli.gameCore.minigames.GameState.IDLE) return;

        if (isInsideArena(game, to)) return;

        cancellable.setCancelled(true);
        if (game.isSpectator(player.getUniqueId()) || (!game.isActivePlayer(player.getUniqueId()) && game.getState() != com.jasonzli.gameCore.minigames.GameState.IN_GAME)) {
            Location spect = game.getArena().getSpectatorSpawn();
            if (spect != null) {
                if (teleportEvent) {
                    player.teleportAsync(spect);
                } else {
                    ((PlayerMoveEvent) cancellable).setTo(spect);
                }
            } else if (!teleportEvent) {
                ((PlayerMoveEvent) cancellable).setTo(from);
            }
            player.sendActionBar(Utils.colorize("&eYou must stay inside the arena while spectating."));
            return;
        }

        if (!teleportEvent) {
            ((PlayerMoveEvent) cancellable).setTo(from);
        }
        player.sendActionBar(Utils.colorize("&cYou cannot leave the arena during the game."));
    }

    private boolean isInsideArena(BaseMinigame game, Location loc) {
        if (loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(game.getArena().getWorldName())) return false;

        Location spectatorSpawn = game.getArena().getSpectatorSpawn();
        if (spectatorSpawn != null
            && spectatorSpawn.getWorld() != null
            && spectatorSpawn.getWorld().getName().equalsIgnoreCase(loc.getWorld().getName())
            && spectatorSpawn.distanceSquared(loc) <= 4.0) {
            return true;
        }

        Location min = game.getArena().getMinBounds();
        Location max = game.getArena().getMaxBounds();
        if (min == null || max == null) return true;

        double minX = Math.min(min.getX(), max.getX());
        double maxX = Math.max(min.getX(), max.getX()) + 1.0;
        double minY = Math.min(min.getY(), max.getY()) - 3.0;
        double maxY = Math.max(min.getY(), max.getY()) + 30.0;
        double minZ = Math.min(min.getZ(), max.getZ());
        double maxZ = Math.max(min.getZ(), max.getZ()) + 1.0;

        return loc.getX() >= minX && loc.getX() <= maxX
            && loc.getY() >= minY && loc.getY() <= maxY
            && loc.getZ() >= minZ && loc.getZ() <= maxZ;
    }
}
