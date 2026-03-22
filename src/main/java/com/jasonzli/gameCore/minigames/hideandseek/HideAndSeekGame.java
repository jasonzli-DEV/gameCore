package com.jasonzli.gameCore.minigames.hideandseek;

import com.jasonzli.gameCore.GameCore;
import com.jasonzli.gameCore.Utils;
import com.jasonzli.gameCore.minigames.Arena;
import com.jasonzli.gameCore.minigames.BaseMinigame;
import com.jasonzli.gameCore.minigames.GameState;
import com.jasonzli.gameCore.minigames.MinigameType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.FaceAttachable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hide and Seek minigame.
 *
 * Flow:
 * 1. All players become hiders except one random seeker.
 * 2. Hiders get a 20-second head start — seeker is frozen.
 * 3. Hiders receive block items; right-clicking one gives them
 *    a block-display disguise and invisibility.
 * 4. Seeker is released with Speed II.
 * 5. Seeker eliminates hiders by hitting them.
 * 6. Hiders win if the timer expires with at least one hider remaining.
 * 7. Seeker wins if all hiders are eliminated.
 */
public class HideAndSeekGame extends BaseMinigame {

    private UUID seekerUUID;
    private final Set<UUID> hiders = new LinkedHashSet<>();

    // Disguise data per hider: uuid -> BlockDisplay entity UUID
    private final Map<UUID, UUID> disguises = new HashMap<>();
    private final Map<UUID, Material> disguisedMaterials = new HashMap<>();
    private final Map<UUID, List<UUID>> disguiseHitboxes = new HashMap<>();
    private final Map<UUID, UUID> hitboxOwner = new HashMap<>();
    private BukkitTask disguiseSyncTask;

    // Head-start countdown
    private int headStartRemaining;
    private BukkitTask headStartTask;
    private boolean seekerReleased = false;

    public HideAndSeekGame(GameCore plugin, Arena arena) {
        super(plugin, arena, MinigameType.HIDEANDSEEK);
    }

    @Override
    protected void onStart() {
        List<UUID> players = new ArrayList<>(activePlayers);
        // Pick random seeker with uniform distribution
        seekerUUID = players.get(ThreadLocalRandom.current().nextInt(players.size()));
        hiders.addAll(activePlayers);
        hiders.remove(seekerUUID);

        // Choose spawn locations
        List<Location> hiderSpawns = arena.getHiderSpawns();
        Location seekerSpawnLoc = arena.getSeekerSpawn() != null
            ? arena.getSeekerSpawn() : arena.getSpectatorSpawn();

        // Teleport hiders first
        int spawnIndex = 0;
        for (UUID hider : hiders) {
            Player p = Bukkit.getPlayer(hider);
            if (p == null) continue;
            Location spawnLoc = !hiderSpawns.isEmpty()
                ? hiderSpawns.get(spawnIndex++ % hiderSpawns.size())
                : arena.getSpectatorSpawn();
            p.teleportAsync(spawnLoc);
            giveDisguiseItems(p);
            p.sendMessage(Utils.colorize("&b[Hide & Seek] &eYou are a &7HIDER&e! Hide before the seeker is released!"));
            p.sendMessage(Utils.colorize("&7Right-click a block item in your hotbar to disguise as that block."));
        }

        // Teleport seeker and freeze
        Player seeker = Bukkit.getPlayer(seekerUUID);
        if (seeker != null) {
            seeker.teleportAsync(seekerSpawnLoc).thenRun(() -> {
                seeker.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 9999, 127, false, false));
                seeker.sendMessage(Utils.colorize("&b[Hide & Seek] &cYou are the &4SEEKER&c! Wait for hiders to hide!"));
            });
        }

        // Head start countdown
        headStartRemaining = plugin.getConfigManager().getHiderHeadStart();
        seekerReleased = false;

        headStartTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (headStartRemaining <= 0) {
                headStartTask.cancel();
                releaseSeeker();
                return;
            }
            // Notify seeker of head start time — resolve each tick to handle reconnects
            Player s = Bukkit.getPlayer(seekerUUID);
            if (s != null) {
                s.sendActionBar(Component.text(
                    "Seeker released in " + headStartRemaining + "s", NamedTextColor.RED));
                if (headStartRemaining <= 5) {
                    s.showTitle(Title.title(
                        Component.text(String.valueOf(headStartRemaining), NamedTextColor.RED),
                        Component.text("Get ready to seek!", NamedTextColor.GOLD),
                        Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(200))
                    ));
                }
            }
            // Notify hiders
            for (UUID hider : hiders) {
                Player hp = Bukkit.getPlayer(hider);
                if (hp != null) {
                    hp.sendActionBar(Component.text(
                        "Seeker released in " + headStartRemaining + "s — HIDE!", NamedTextColor.YELLOW));
                }
            }
            headStartRemaining--;
        }, 0L, 20L);

        // Start disguise sync task
        startDisguiseSyncTask();
    }

    private void releaseSeeker() {
        seekerReleased = true;
        Player seeker = Bukkit.getPlayer(seekerUUID);
        if (seeker == null) return;
        seeker.removePotionEffect(PotionEffectType.SLOWNESS);
        seeker.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 1, false, false));
        seeker.showTitle(Title.title(
            Utils.colorize("&c&lGO SEEK!"),
            Utils.colorize("&eFind all hiders!"),
            Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))
        ));
        broadcastToGame("&c[Hide & Seek] &eThe seeker has been released! Run!");
    }

    private void giveDisguiseItems(Player player) {
        List<String> blocks = arena.getDisguiseBlocks();
        if (blocks.isEmpty()) {
            blocks = List.of("OAK_LOG", "GRASS_BLOCK", "STONE", "OAK_LEAVES", "DIRT");
        }
        int slot = 0;
        for (String blockName : blocks) {
            if (slot >= 9) break;
            try {
                Material mat = Material.valueOf(blockName.toUpperCase());
                ItemStack item = Utils.buildItem(mat, "&aCamouflage as &e" + formatMaterialName(mat),
                    "&7Right-click to disguise yourself as this block.",
                    "&aDisguises you with invisibility.");
                player.getInventory().setItem(slot++, item);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    /** Apply a block disguise: make player invisible and spawn a BlockDisplay at their feet */
    public void applyDisguise(Player player, Material blockMaterial) {
        if (!hiders.contains(player.getUniqueId())) return;
        // Remove old disguise
        removeDisguise(player.getUniqueId());

        // Give invisibility
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 0, false, false));

        // Spawn block display centered on player's current block
        Location displayLoc = player.getLocation().clone();
        displayLoc.setX(Math.floor(displayLoc.getX()) + 0.5);
        displayLoc.setY(Math.floor(displayLoc.getY()) + 0.02);
        displayLoc.setZ(Math.floor(displayLoc.getZ()) + 0.5);
        displayLoc.setYaw(0f);
        displayLoc.setPitch(0f);

        BlockDisplay display = player.getWorld().spawn(displayLoc, BlockDisplay.class, bd -> {
            bd.setBlock(createPropBlockData(player.getLocation(), blockMaterial));
            bd.setGravity(false);
            bd.setPersistent(false);
            bd.setTransformation(new Transformation(
                new Vector3f(-0.5f, 0.0f, -0.5f),
                new AxisAngle4f(),
                new Vector3f(1.0f, 1.0f, 1.0f),
                new AxisAngle4f()
            ));
        });
        disguises.put(player.getUniqueId(), display.getUniqueId());
        disguisedMaterials.put(player.getUniqueId(), blockMaterial);
        spawnHitboxes(player);

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(player.getUniqueId())) continue;
            viewer.hideEntity(plugin, player);
        }

        player.sendActionBar(Component.text("Disguised as " + formatMaterialName(blockMaterial) + "!", NamedTextColor.GREEN));
    }

    private void removeDisguise(UUID uuid) {
        UUID displayId = disguises.remove(uuid);
        disguisedMaterials.remove(uuid);
        if (displayId == null) return;
        // Find and remove the entity
        for (World world : Bukkit.getWorlds()) {
            world.getEntities().stream()
                .filter(e -> e.getUniqueId().equals(displayId))
                .findFirst()
                .ifPresent(e -> e.remove());
        }
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) {
            p.removePotionEffect(PotionEffectType.INVISIBILITY);
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (viewer.getUniqueId().equals(p.getUniqueId())) continue;
                viewer.showEntity(plugin, p);
            }
        }
        removeHitboxes(uuid);
    }

    private void spawnHitboxes(Player player) {
        removeHitboxes(player.getUniqueId());
        List<Location> occupiedBlocks = getOccupiedBlockCenters(player.getLocation());
        List<UUID> hitboxIds = new ArrayList<>();
        for (Location blockCenter : occupiedBlocks) {
            Interaction interaction = player.getWorld().spawn(blockCenter, Interaction.class, i -> {
                i.setInteractionWidth(1.0f);
                i.setInteractionHeight(1.0f);
                i.setResponsive(true);
                i.setPersistent(false);
            });
            hitboxIds.add(interaction.getUniqueId());
            hitboxOwner.put(interaction.getUniqueId(), player.getUniqueId());
        }
        disguiseHitboxes.put(player.getUniqueId(), hitboxIds);
    }

    private void removeHitboxes(UUID hiderUuid) {
        List<UUID> ids = disguiseHitboxes.remove(hiderUuid);
        if (ids == null) return;
        for (UUID id : ids) {
            hitboxOwner.remove(id);
            Entity e = Bukkit.getEntity(id);
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
    }

    private List<Location> getOccupiedBlockCenters(Location playerLoc) {
        List<Location> blocks = new ArrayList<>();
        World world = playerLoc.getWorld();
        if (world == null) return blocks;

        int x = (int) Math.floor(playerLoc.getX());
        int z = (int) Math.floor(playerLoc.getZ());
        int minY = (int) Math.floor(playerLoc.getY());
        int maxY = (int) Math.floor(playerLoc.getY() + 1.799);

        for (int y = minY; y <= maxY; y++) {
            blocks.add(new Location(world, x + 0.5, y + 0.5, z + 0.5, 0f, 0f));
        }
        return blocks;
    }

    private void syncHitboxes(Player player) {
        List<Location> occupiedBlocks = getOccupiedBlockCenters(player.getLocation());
        List<UUID> ids = disguiseHitboxes.get(player.getUniqueId());
        if (ids == null || ids.size() != occupiedBlocks.size()) {
            spawnHitboxes(player);
            return;
        }

        for (int index = 0; index < ids.size(); index++) {
            Entity entity = Bukkit.getEntity(ids.get(index));
            if (entity == null || !entity.isValid()) {
                spawnHitboxes(player);
                return;
            }
            entity.teleport(occupiedBlocks.get(index));
        }
    }

    /** Move all block displays to their owner's current position */
    private void startDisguiseSyncTask() {
        disguiseSyncTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Map.Entry<UUID, UUID> entry : new HashMap<>(disguises).entrySet()) {
                Player p = Bukkit.getPlayer(entry.getKey());
                if (p == null || !hiders.contains(p.getUniqueId()) || !activePlayers.contains(p.getUniqueId())) {
                    removeDisguise(entry.getKey());
                    continue;
                }
                UUID displayId = entry.getValue();
                Entity entity = Bukkit.getEntity(displayId);
                if (entity == null || !entity.isValid()) {
                    disguises.remove(entry.getKey());
                    disguisedMaterials.remove(entry.getKey());
                    removeHitboxes(entry.getKey());
                    continue;
                }
                Location newLoc = p.getLocation().clone();
                newLoc.setX(Math.floor(newLoc.getX()) + 0.5);
                newLoc.setY(Math.floor(newLoc.getY()) + 0.02);
                newLoc.setZ(Math.floor(newLoc.getZ()) + 0.5);
                newLoc.setYaw(0f);
                newLoc.setPitch(0f);
                entity.teleport(newLoc);
                if (entity instanceof BlockDisplay blockDisplay) {
                    Material material = disguisedMaterials.get(entry.getKey());
                    if (material != null) {
                        blockDisplay.setBlock(createPropBlockData(p.getLocation(), material));
                    }
                }
                syncHitboxes(p);
            }
        }, 1L, 1L);
    }

    @Override
    protected void onEnd() {
        if (headStartTask != null) headStartTask.cancel();
        if (disguiseSyncTask != null) disguiseSyncTask.cancel();
        // Remove all disguises
        for (UUID uuid : new HashSet<>(disguises.keySet())) {
            removeDisguise(uuid);
        }
        for (UUID uuid : new HashSet<>(disguiseHitboxes.keySet())) {
            removeHitboxes(uuid);
        }
        hitboxOwner.clear();
        // Remove seeker effects
        Player seeker = Bukkit.getPlayer(seekerUUID);
        if (seeker != null) {
            seeker.removePotionEffect(PotionEffectType.SPEED);
            seeker.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    @Override
    protected void onGameTick() {
        // Show time remaining to all players
        String timeStr = Utils.formatTime(gameTimeRemaining);
        for (UUID uuid : activePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || p.getUniqueId().equals(seekerUUID)) continue;
            p.sendActionBar(Component.text("Survive: " + timeStr + " | Hiders left: " + hiders.size(), NamedTextColor.GREEN));
        }
        Player seeker = Bukkit.getPlayer(seekerUUID);
        if (seeker != null) {
            seeker.sendActionBar(Component.text("Time: " + timeStr + " | Hiders left: " + hiders.size(), NamedTextColor.RED));
        }
    }

    @Override
    protected void onTimeUp() {
        // Hiders win if any hiders remain
        if (!hiders.isEmpty()) {
            // Broadcast hiders survived
            broadcastToGame("&b[Hide & Seek] &eTime's up! The hiders survived!");
            // Pick "winner" as the hider who survived (show all hiders, but endGame takes one UUID)
            UUID winner = hiders.isEmpty() ? null : hiders.iterator().next();
            endGame(winner);
        } else {
            broadcastToGame("&b[Hide & Seek] &eTime's up! The seeker found all hiders!");
            endGame(seekerUUID);
        }
    }

    @Override
    protected void onPlayerEliminated(Player player) {
        if (player.getUniqueId().equals(seekerUUID)) return;
        hiders.remove(player.getUniqueId());
        removeDisguise(player.getUniqueId());
        broadcastToGame("&c[Hide & Seek] &e" + player.getName() + " &7was found! &b("
            + hiders.size() + " hiders remaining)");
        addXPToPlayer(seekerUUID, "kill");
        // Win condition is checked by checkWinCondition() after this method returns —
        // when activePlayers.size() == 1 (only seeker left), endGame(seekerUUID) is called.
    }

    @Override
    public void buildScoreboardLines(Player player, List<String> lines) {
        lines.add("&b&lHide & Seek");
        lines.add("&7");
        if (state != GameState.IN_GAME) {
            int queued = activePlayers.size();
            int minPlayers = plugin.getConfigManager().getMinPlayers();
            int maxPlayers = plugin.getConfigManager().getMaxPlayers(type.name());

            lines.add("&e Status: &bQueue");
            lines.add("&e Players: &b" + queued + "&7/&b" + maxPlayers);
            lines.add("&e Need: &b" + Math.max(minPlayers - queued, 0));
            return;
        }
        lines.add("&e Role: " + (player.getUniqueId().equals(seekerUUID) ? "&cSeeker" : "&aHider"));
        lines.add("&e Hiders left: &b" + hiders.size());
        lines.add("&e Time: &b" + Utils.formatTime(gameTimeRemaining));
    }

    private BlockData createPropBlockData(Location playerLocation, Material material) {
        BlockData data = Bukkit.createBlockData(material);
        if (!(data instanceof FaceAttachable) && !(data instanceof Directional)) {
            return data;
        }

        Block baseBlock = playerLocation.getBlock();
        Block north = baseBlock.getRelative(BlockFace.NORTH);
        Block east = baseBlock.getRelative(BlockFace.EAST);
        Block south = baseBlock.getRelative(BlockFace.SOUTH);
        Block west = baseBlock.getRelative(BlockFace.WEST);
        Block down = baseBlock.getRelative(BlockFace.DOWN);

        BlockFace wallFace = null;
        if (north.getType().isSolid()) wallFace = BlockFace.NORTH;
        else if (east.getType().isSolid()) wallFace = BlockFace.EAST;
        else if (south.getType().isSolid()) wallFace = BlockFace.SOUTH;
        else if (west.getType().isSolid()) wallFace = BlockFace.WEST;

        if (data instanceof FaceAttachable attachable) {
            if (wallFace != null) {
                try {
                    attachable.setAttachedFace(FaceAttachable.AttachedFace.WALL);
                } catch (IllegalArgumentException ignored) {
                }
            } else if (down.getType().isSolid()) {
                try {
                    attachable.setAttachedFace(FaceAttachable.AttachedFace.FLOOR);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        if (data instanceof Directional directional) {
            Set<BlockFace> faces = directional.getFaces();
            if (wallFace != null) {
                BlockFace opposite = wallFace.getOppositeFace();
                if (faces.contains(opposite)) {
                    directional.setFacing(opposite);
                } else if (faces.contains(wallFace)) {
                    directional.setFacing(wallFace);
                }
            } else if (faces.contains(BlockFace.UP)) {
                directional.setFacing(BlockFace.UP);
            }
        }

        return data;
    }

    public boolean isSeeker(UUID uuid) {
        return uuid.equals(seekerUUID);
    }

    public boolean isHider(UUID uuid) {
        return hiders.contains(uuid);
    }

    public boolean isDisguised(UUID uuid) {
        return disguises.containsKey(uuid);
    }

    public UUID getHiderByHitbox(UUID hitboxUuid) {
        return hitboxOwner.get(hitboxUuid);
    }

    /** Check if seeker has been released (for damage handling) */
    public boolean isSeekerReleased() {
        return seekerReleased;
    }

    private String formatMaterialName(Material mat) {
        String[] words = mat.name().replace("_", " ").toLowerCase().split(" ");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (!sb.isEmpty()) sb.append(" ");
            if (!word.isEmpty()) sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }
}
