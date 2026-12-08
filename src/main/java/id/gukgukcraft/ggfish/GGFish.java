package id.gukgukcraft.ggfish;

import id.gukgukcraft.ggfish.api.GGFishAPI;
import id.gukgukcraft.ggfish.command.FishCommand;
import id.gukgukcraft.ggfish.command.GGFishCommand;
import id.gukgukcraft.ggfish.config.ConfigManager;
import id.gukgukcraft.ggfish.database.DatabaseManager;
import id.gukgukcraft.ggfish.database.PlayerDataAdminService;
import id.gukgukcraft.ggfish.database.PlayerDataCache;
import id.gukgukcraft.ggfish.database.PlayerSessionListener;
import id.gukgukcraft.ggfish.engine.event.EventManager;
import id.gukgukcraft.ggfish.engine.forecast.ForecastService;
import id.gukgukcraft.ggfish.engine.forecast.ServerFishingClock;
import id.gukgukcraft.ggfish.engine.loot.DepthSelector;
import id.gukgukcraft.ggfish.engine.loot.LootEngine;
import id.gukgukcraft.ggfish.engine.minigame.MinigameListener;
import id.gukgukcraft.ggfish.engine.minigame.MinigameManager;
import id.gukgukcraft.ggfish.engine.visual.CatchRevealAnimator;
import id.gukgukcraft.ggfish.engine.zone.ZoneActionBarTask;
import id.gukgukcraft.ggfish.engine.zone.ZoneCastGuardListener;
import id.gukgukcraft.ggfish.engine.zone.ZoneEngine;
import id.gukgukcraft.ggfish.hook.HookManager;
import id.gukgukcraft.ggfish.hook.discord.DiscordWebhookService;
import id.gukgukcraft.ggfish.mechanics.antimacro.AntiMacroService;
import id.gukgukcraft.ggfish.mechanics.npc.DailyHarbourDemandService;
import id.gukgukcraft.ggfish.mechanics.npc.TrophyItemService;
import id.gukgukcraft.ggfish.mechanics.progression.LeaderboardService;
import id.gukgukcraft.ggfish.mechanics.progression.LevelService;
import id.gukgukcraft.ggfish.mechanics.progression.ProgressionService;
import id.gukgukcraft.ggfish.mechanics.rig.DurabilityService;
import id.gukgukcraft.ggfish.mechanics.rig.GGFishKeys;
import id.gukgukcraft.ggfish.mechanics.rig.RigItemService;
import id.gukgukcraft.ggfish.mechanics.rig.SoulboundGuardListener;
import id.gukgukcraft.ggfish.mechanics.storage.BaitBagService;
import id.gukgukcraft.ggfish.mechanics.storage.FishNetService;
import id.gukgukcraft.ggfish.mechanics.storage.HoldFishService;
import id.gukgukcraft.ggfish.mechanics.storage.PhysicalFishService;
import id.gukgukcraft.ggfish.ui.MenuListener;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

public final class GGFish extends JavaPlugin {

    private static final long AUTO_SAVE_INTERVAL_TICKS = 20L * 60L * 5L; // 5 menit
    private static final long ACTION_BAR_INTERVAL_TICKS = 10L;          // 0.5 detik

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private HookManager hookManager;
    private PlayerDataCache playerDataCache;
    private GGFishKeys keys;
    private RigItemService rigItemService;
    private DurabilityService durabilityService;
    private LevelService levelService;
    private ProgressionService progressionService;
    private LeaderboardService leaderboardService;
    private PlayerDataAdminService playerDataAdminService;
    private HoldFishService holdFishService;
    private PhysicalFishService physicalFishService;
    private FishNetService fishNetService;
    private BaitBagService baitBagService;
    private DailyHarbourDemandService harbourDemandService;
    private TrophyItemService trophyItemService;
    private ServerFishingClock fishingClock;
    private ForecastService forecastService;
    private DiscordWebhookService discordWebhookService;
    private EventManager eventManager;
    private AntiMacroService antiMacroService;
    private ZoneEngine zoneEngine;
    private DepthSelector depthSelector;
    private LootEngine lootEngine;
    private CatchRevealAnimator catchRevealAnimator;
    private MinigameManager minigameManager;
    private ZoneActionBarTask zoneActionBarTask;
    private BukkitTask autoSaveTask;
    private BukkitTask actionBarTask;
    private BukkitTask minigameTickTask;
    private BukkitTask clockTickTask;
    private BukkitTask vortexTickTask;
    private int clockSecondsCounter;

    @Override
    public void onEnable() {
        long startTime = System.currentTimeMillis();

        this.configManager = new ConfigManager(this);
        try {
            this.configManager.loadAll();
        } catch (IOException e) {
            getSLF4JLogger().error("Failed to load configuration files. Disabling GukGukCraft-CustomFishing.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.databaseManager = new DatabaseManager(getSLF4JLogger());
        try {
            this.databaseManager.initialize(this.configManager.settings().database());
        } catch (SQLException e) {
            getSLF4JLogger().error("Failed to initialize MySQL database connection. Disabling GukGukCraft-CustomFishing.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.hookManager = new HookManager(this);
        this.hookManager.initialize();

        this.playerDataCache = new PlayerDataCache(this.databaseManager, this.configManager, getSLF4JLogger());
        this.keys = new GGFishKeys(this);
        this.rigItemService = new RigItemService(this.keys, this.configManager, this.hookManager.items());
        this.baitBagService = new BaitBagService(this.configManager);
        this.durabilityService = new DurabilityService(this.configManager, this.rigItemService);
        this.durabilityService.setBaitBagService(this.baitBagService);
        this.levelService = new LevelService(this.configManager);
        this.progressionService = new ProgressionService(this, this.databaseManager);
        this.progressionService.loadGlobalRecordsAsync();
        this.leaderboardService = new LeaderboardService(this, this.databaseManager);
        this.leaderboardService.refreshAsync();
        this.playerDataAdminService = new PlayerDataAdminService(this, this.databaseManager);
        this.holdFishService = new HoldFishService(this.keys, this.rigItemService, this.configManager, this.hookManager.items());
        this.physicalFishService = new PhysicalFishService(this.keys, this.configManager, this.hookManager.items());
        this.fishNetService = new FishNetService(this, this.databaseManager, this.playerDataCache, this.holdFishService, this.physicalFishService);
        this.harbourDemandService = new DailyHarbourDemandService(this.configManager, this.databaseManager, getSLF4JLogger());
        this.harbourDemandService.initializeAsync();
        this.trophyItemService = new TrophyItemService(this, this.keys, this.configManager, this.hookManager.items());
        this.fishingClock = new ServerFishingClock(this.databaseManager, getSLF4JLogger());
        this.fishingClock.loadSync();
        this.forecastService = new ForecastService(this.fishingClock);
        this.discordWebhookService = new DiscordWebhookService(this.configManager, getSLF4JLogger());
        this.eventManager = new EventManager(this);
        this.eventManager.initializeSchedules();
        this.antiMacroService = new AntiMacroService(this);
        this.zoneEngine = new ZoneEngine(this.configManager, this.hookManager.regions());
        this.depthSelector = new DepthSelector(this.rigItemService, this.configManager);
        this.lootEngine = new LootEngine(this.configManager);
        this.catchRevealAnimator = new CatchRevealAnimator(this, this.hookManager.items());
        this.minigameManager = new MinigameManager(this, this.catchRevealAnimator);
        this.minigameManager.setCatchCompletionHandler(this.fishNetService::handleCatch);

        this.depthSelector.setMinigameActiveCheck(this.minigameManager::hasActiveSession);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new PlayerSessionListener(this.playerDataCache), this);
        pm.registerEvents(new SoulboundGuardListener(this, this.rigItemService, this.playerDataCache, this.configManager), this);
        pm.registerEvents(new ZoneCastGuardListener(
            this.zoneEngine, this.rigItemService, this.playerDataCache, this.configManager, this.antiMacroService, this.eventManager
        ), this);
        pm.registerEvents(new MinigameListener(this, this.minigameManager), this);
        pm.registerEvents(this.depthSelector, this);
        pm.registerEvents(this.antiMacroService, this);
        pm.registerEvents(new MenuListener(), this);

        for (Player online : getServer().getOnlinePlayers()) {
            this.playerDataCache.loadAsync(online.getUniqueId(), online.getName());
        }

        this.zoneActionBarTask = new ZoneActionBarTask(
            this.zoneEngine, this.depthSelector, this.forecastService, this.rigItemService, this.playerDataCache, this.configManager
        );
        this.zoneActionBarTask.setEventManager(this.eventManager);
        this.zoneActionBarTask.setSuppressCheck(this.minigameManager::hasActiveSession);
        this.actionBarTask = getServer().getScheduler().runTaskTimer(
            this,
            this.zoneActionBarTask,
            20L,
            ACTION_BAR_INTERVAL_TICKS
        );
        this.minigameTickTask = getServer().getScheduler().runTaskTimer(
            this,
            this.minigameManager::tickAll,
            1L,
            1L
        );
        this.clockTickTask = getServer().getScheduler().runTaskTimer(
            this,
            () -> {
                this.fishingClock.advanceTicks(20);
                this.eventManager.tickSecond();
                this.clockSecondsCounter++;
                if (this.clockSecondsCounter >= 60) {
                    this.clockSecondsCounter = 0;
                    this.fishingClock.saveAsync();
                    this.harbourDemandService.checkDayRollover();
                    this.leaderboardService.refreshAsync();
                }
            },
            20L,
            20L
        );
        this.vortexTickTask = getServer().getScheduler().runTaskTimer(
            this,
            this.eventManager::tickVortexVisuals,
            4L,
            4L
        );

        this.autoSaveTask = getServer().getScheduler().runTaskTimerAsynchronously(
            this,
            () -> this.playerDataCache.saveAllDirtyAsync().thenAccept(saved -> {
                if (saved > 0) {
                    getSLF4JLogger().debug("Auto-saved {} dirty player profile(s).", saved);
                }
            }),
            AUTO_SAVE_INTERVAL_TICKS,
            AUTO_SAVE_INTERVAL_TICKS
        );

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(GGFishCommand.build(this), "GGFish administration commands", List.of("ggf"));
            event.registrar().register(FishCommand.build(this), "Open GGFish Rig Workbench & menu", List.of("fishing", "pancing"));
        });

        this.hookManager.registerPlaceholders(this);
        GGFishAPI.bind(this);

        long elapsed = System.currentTimeMillis() - startTime;
        printStartupBanner(elapsed);
    }

    @Override
    public void onDisable() {
        GGFishAPI.unbind();
        if (this.hookManager != null) {
            this.hookManager.unregisterPlaceholders();
        }
        if (this.vortexTickTask != null) {
            this.vortexTickTask.cancel();
            this.vortexTickTask = null;
        }
        if (this.clockTickTask != null) {
            this.clockTickTask.cancel();
            this.clockTickTask = null;
        }
        if (this.minigameTickTask != null) {
            this.minigameTickTask.cancel();
            this.minigameTickTask = null;
        }
        if (this.minigameManager != null) {
            this.minigameManager.shutdownAll();
        }
        if (this.eventManager != null) {
            this.eventManager.stopAll();
        }
        if (this.holdFishService != null) {
            for (Player online : getServer().getOnlinePlayers()) {
                this.holdFishService.clearHoldFish(online);
            }
        }
        if (this.actionBarTask != null) {
            this.actionBarTask.cancel();
            this.actionBarTask = null;
        }
        if (this.autoSaveTask != null) {
            this.autoSaveTask.cancel();
            this.autoSaveTask = null;
        }
        if (this.playerDataCache != null) {
            this.playerDataCache.saveAllSync();
        }
        if (this.fishingClock != null) {
            this.fishingClock.saveSync();
        }
        if (this.databaseManager != null) {
            this.databaseManager.shutdown();
        }
        getSLF4JLogger().info("GukGukCraft-CustomFishing disabled cleanly.");
    }

    private void printStartupBanner(long elapsedMs) {
        MiniMessage mm = MiniMessage.miniMessage();
        ConsoleCommandSender console = getServer().getConsoleSender();
        DatabaseManager.Config db = this.configManager.settings().database();

        String[] art = {
            "   ____  ____ _____ _     _     ",
            "  / ___|/ ___|  ___(_)___| |__  ",
            " | |  _| |  _| |_  | / __| '_ \\ ",
            " | |_| | |_| |  _| | \\__ \\ | | |",
            "  \\____|\\____|_|   |_|___/_| |_|"
        };

        console.sendMessage(mm.deserialize(""));
        for (String line : art) {
            console.sendMessage(mm.deserialize(
                "<gradient:#00d2ff:#3a7bd5><bold><art></bold></gradient>",
                Placeholder.unparsed("art", line)
            ));
        }
        console.sendMessage(mm.deserialize(
            "  <aqua><bold>GukGukCraft-CustomFishing</bold></aqua> <dark_gray>|</dark_gray> <white>v<ver></white>",
            Placeholder.unparsed("ver", getPluginMeta().getVersion())
        ));
        console.sendMessage(mm.deserialize("  <gray>Author   :</gray> <yellow>Ardgin</yellow> <dark_gray>(GukGukCraft)</dark_gray>"));
        console.sendMessage(mm.deserialize(
            "  <gray>Server   :</gray> <white><server></white> <dark_gray>(Java & Bedrock)</dark_gray>",
            Placeholder.unparsed("server", getServer().getName() + " " + getServer().getMinecraftVersion())
        ));
        console.sendMessage(mm.deserialize(
            "  <gray>Hooks    :</gray> <white><hooks></white>",
            Placeholder.unparsed("hooks", this.hookManager.summary())
        ));
        console.sendMessage(mm.deserialize(
            "  <gray>Database :</gray> <white><host>:<port>/<db></white> <green>(Connected)</green>",
            Placeholder.unparsed("host", db.host()),
            Placeholder.unparsed("port", String.valueOf(db.port())),
            Placeholder.unparsed("db", db.database())
        ));
        console.sendMessage(mm.deserialize(
            "  <gray>Content  :</gray> <white><summary></white>",
            Placeholder.unparsed("summary", this.configManager.registry().summary())
        ));
        console.sendMessage(mm.deserialize(
            "  <gray>Status   :</gray> <green>Enabled in <ms>ms</green>",
            Placeholder.unparsed("ms", String.valueOf(elapsedMs))
        ));
        console.sendMessage(mm.deserialize(""));
    }

    public ConfigManager getConfigManager() { return configManager; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public HookManager getHookManager() { return hookManager; }
    public PlayerDataCache getPlayerDataCache() { return playerDataCache; }
    public GGFishKeys getKeys() { return keys; }
    public RigItemService getRigItemService() { return rigItemService; }
    public DurabilityService getDurabilityService() { return durabilityService; }
    public LevelService getLevelService() { return levelService; }
    public ProgressionService getProgressionService() { return progressionService; }
    public LeaderboardService getLeaderboardService() { return leaderboardService; }
    public PlayerDataAdminService getPlayerDataAdminService() { return playerDataAdminService; }
    public HoldFishService getHoldFishService() { return holdFishService; }
    public PhysicalFishService getPhysicalFishService() { return physicalFishService; }
    public FishNetService getFishNetService() { return fishNetService; }
    public BaitBagService getBaitBagService() { return baitBagService; }
    public DailyHarbourDemandService getHarbourDemandService() { return harbourDemandService; }
    public TrophyItemService getTrophyItemService() { return trophyItemService; }
    public ServerFishingClock getFishingClock() { return fishingClock; }
    public ForecastService getForecastService() { return forecastService; }
    public DiscordWebhookService getDiscordWebhookService() { return discordWebhookService; }
    public EventManager getEventManager() { return eventManager; }
    public AntiMacroService getAntiMacroService() { return antiMacroService; }
    public ZoneEngine getZoneEngine() { return zoneEngine; }
    public DepthSelector getDepthSelector() { return depthSelector; }
    public LootEngine getLootEngine() { return lootEngine; }
    public MinigameManager getMinigameManager() { return minigameManager; }
    public ZoneActionBarTask getZoneActionBarTask() { return zoneActionBarTask; }
}
