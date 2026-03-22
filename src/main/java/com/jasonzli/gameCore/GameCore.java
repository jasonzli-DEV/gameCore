package com.jasonzli.gameCore;

import com.jasonzli.gameCore.commands.*;
import com.jasonzli.gameCore.config.ConfigManager;
import com.jasonzli.gameCore.database.DatabaseManager;
import com.jasonzli.gameCore.listeners.*;
import com.jasonzli.gameCore.managers.*;
import com.jasonzli.gameCore.minigames.ArenaManager;
import com.jasonzli.gameCore.minigames.MinigameManager;
import org.bukkit.plugin.java.JavaPlugin;

public class GameCore extends JavaPlugin {

    private static GameCore instance;

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private LobbyManager lobbyManager;
    private XPManager xpManager;
    private CosmeticsManager cosmeticsManager;
    private ScoreboardManager scoreboardManager;
    private TabListManager tabListManager;
    private FriendManager friendManager;
    private PartyManager partyManager;
    private SocialInputManager socialInputManager;
    private ArenaManager arenaManager;
    private MinigameManager minigameManager;

    @Override
    public void onEnable() {
        instance = this;
        getLogger().info("=================================");
        getLogger().info("  gameCore v" + getDescription().getVersion() + " starting...");
        getLogger().info("=================================");

        // Config
        configManager = new ConfigManager(this);

        // Database
        databaseManager = new DatabaseManager(this);
        databaseManager.initialize();

        // Managers
        lobbyManager = new LobbyManager(this);
        xpManager = new XPManager(this);
        cosmeticsManager = new CosmeticsManager(this);
        friendManager = new FriendManager(this);
        partyManager = new PartyManager(this);
        socialInputManager = new SocialInputManager(this);

        // Arenas & Minigames
        arenaManager = new ArenaManager(this);
        arenaManager.loadAll();
        minigameManager = new MinigameManager(this);

        // Scoreboard & Tab
        scoreboardManager = new ScoreboardManager(this);
        scoreboardManager.start();
        tabListManager = new TabListManager(this);
        tabListManager.start();

        // Listeners
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getServer().getPluginManager().registerEvents(new InventoryListener(this), this);
        getServer().getPluginManager().registerEvents(new BlockListener(this), this);

        // Commands
        var spawnCmd = new SpawnCommand(this);
        getCommand("spawn").setExecutor(spawnCmd);
        getCommand("spawn").setTabCompleter(spawnCmd);

        var setSpawnCmd = new SetSpawnCommand(this);
        getCommand("setspawn").setExecutor(setSpawnCmd);
        getCommand("setspawn").setTabCompleter(setSpawnCmd);

        var spleefCmd = new SpleefCommand(this);
        getCommand("spleef").setExecutor(spleefCmd);
        getCommand("spleef").setTabCompleter(spleefCmd);

        var hasCmd = new HideAndSeekCommand(this);
        getCommand("hideandseek").setExecutor(hasCmd);
        getCommand("hideandseek").setTabCompleter(hasCmd);

        var tntCmd = new TNTRunCommand(this);
        getCommand("tntrun").setExecutor(tntCmd);
        getCommand("tntrun").setTabCompleter(tntCmd);

        var friendCmd = new FriendCommand(this);
        getCommand("friend").setExecutor(friendCmd);
        getCommand("friend").setTabCompleter(friendCmd);

        var partyCmd = new PartyCommand(this);
        getCommand("party").setExecutor(partyCmd);
        getCommand("party").setTabCompleter(partyCmd);

        var levelCmd = new LevelCommand(this);
        getCommand("level").setExecutor(levelCmd);
        getCommand("level").setTabCompleter(levelCmd);

        var cosmeticsCmd = new CosmeticsCommand(this);
        getCommand("cosmetics").setExecutor(cosmeticsCmd);
        getCommand("cosmetics").setTabCompleter(cosmeticsCmd);

        var leaveQueueCmd = new LeaveQueueCommand(this);
        getCommand("leavequeue").setExecutor(leaveQueueCmd);
        getCommand("leavequeue").setTabCompleter(leaveQueueCmd);

        var setupCmd = new SetupCommand(this);
        getCommand("setup").setExecutor(setupCmd);
        getCommand("setup").setTabCompleter(setupCmd);

        var helpCmd = new HelpCommand(this);
        getCommand("help").setExecutor(helpCmd);
        getCommand("help").setTabCompleter(helpCmd);

        getLogger().info("gameCore enabled! Loaded " + arenaManager.getArenas(
            com.jasonzli.gameCore.minigames.MinigameType.SPLEEF).size() + " spleef arenas, "
            + arenaManager.getArenas(com.jasonzli.gameCore.minigames.MinigameType.TNTRUN).size() + " tntrun arenas, "
            + arenaManager.getArenas(com.jasonzli.gameCore.minigames.MinigameType.HIDEANDSEEK).size() + " h&s arenas.");
    }

    @Override
    public void onDisable() {
        getLogger().info("gameCore disabling...");

        // Shutdown minigames gracefully
        if (minigameManager != null) minigameManager.shutdown();

        // Stop managers
        if (scoreboardManager != null) scoreboardManager.stop();
        if (tabListManager != null) tabListManager.stop();
        if (cosmeticsManager != null) cosmeticsManager.stopAllTasks();

        // Close DB
        if (databaseManager != null) databaseManager.close();

        getLogger().info("gameCore disabled.");
    }

    public static GameCore getInstance() { return instance; }
    public ConfigManager getConfigManager() { return configManager; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public LobbyManager getLobbyManager() { return lobbyManager; }
    public XPManager getXpManager() { return xpManager; }
    public CosmeticsManager getCosmeticsManager() { return cosmeticsManager; }
    public ScoreboardManager getScoreboardManager() { return scoreboardManager; }
    public TabListManager getTabListManager() { return tabListManager; }
    public FriendManager getFriendManager() { return friendManager; }
    public PartyManager getPartyManager() { return partyManager; }
    public SocialInputManager getSocialInputManager() { return socialInputManager; }
    public ArenaManager getArenaManager() { return arenaManager; }
    public MinigameManager getMinigameManager() { return minigameManager; }
}
