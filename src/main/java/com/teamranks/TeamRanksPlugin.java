package com.teamranks;

import com.teamranks.command.RankCommand;
import com.teamranks.command.TeamRanksCommand;
import com.teamranks.config.AbilitiesConfig;
import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.config.RewardsConfig;
import com.teamranks.core.CooldownTracker;
import com.teamranks.core.Ladder;
import com.teamranks.integration.IntegrationService;
import com.teamranks.listener.AdminGuiListener;
import com.teamranks.listener.BuffListener;
import com.teamranks.listener.ChatListener;
import com.teamranks.listener.ChestClaimListener;
import com.teamranks.listener.DamageListener;
import com.teamranks.listener.DeathListener;
import com.teamranks.listener.HazardListener;
import com.teamranks.listener.StorageListener;
import com.teamranks.listener.TeamEnderChestListener;
import com.teamranks.listener.TeamPvpListener;
import com.teamranks.listener.TeleportCancelListener;
import com.teamranks.listener.WeaponAbilityListener;
import com.teamranks.listener.WeaponChoiceGuiListener;
import com.teamranks.service.AdminGuiService;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.AsyncSaveQueue;
import com.teamranks.service.BuffService;
import com.teamranks.service.ChatService;
import com.teamranks.service.ChestClaimService;
import com.teamranks.service.CombatService;
import com.teamranks.service.CommandPolicyService;
import com.teamranks.service.DashboardService;
import com.teamranks.service.EconomyService;
import com.teamranks.service.ModeService;
import com.teamranks.service.RewardService;
import com.teamranks.service.StorageService;
import com.teamranks.service.TabListService;
import com.teamranks.service.TeamEnderChestService;
import com.teamranks.service.TeamService;
import com.teamranks.service.TeleportService;
import com.teamranks.service.WeaponAbilityService;
import com.teamranks.service.WeaponChoiceGuiService;
import com.teamranks.storage.ChestClaimDataStore;
import com.teamranks.storage.CooldownDataStore;
import com.teamranks.storage.EnderChestDataStore;
import com.teamranks.storage.RewardDataStore;
import com.teamranks.storage.StorageDataStore;
import com.teamranks.storage.TeamDataStore;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;

/**
 * Main entry point for the TeamRanks Paper plugin.
 */
public final class TeamRanksPlugin extends JavaPlugin {

    private PluginConfig pluginConfig;
    private AbilitiesConfig abilitiesConfig;
    private RewardsConfig rewardsConfig;
    private Messages messages;
    private AsyncSaveQueue saveQueue;
    private CommandPolicyService policyService;
    private ChatService chatService;
    private TeleportService teleportService;
    private TeamEnderChestService enderChestService;
    private ChestClaimService chestClaimService;
    private EconomyService economyService;
    private BuffService buffService;
    private StorageService storageService;
    private CombatService combatService;
    private ModeService modeService;
    private RewardService rewardService;
    private WeaponAbilityService abilityService;
    private TabListService tabListService;
    private DashboardService dashboardService;
    private AdminGuiService adminGuiService;
    private WeaponChoiceGuiService weaponChoiceGuiService;
    private IntegrationService integrationService;
    private TeamService teamService;
    private AnnouncementService announcementService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResourceIfMissing("messages.yml");
        saveResourceIfMissing("rewards.yml");

        reloadPluginConfig();

        Path dataDir = getDataFolder().toPath();
        this.saveQueue = new AsyncSaveQueue(getLogger());
        this.announcementService = new AnnouncementService();
        this.policyService = new CommandPolicyService(pluginConfig);
        this.chatService = new ChatService();
        this.teleportService = new TeleportService(this, pluginConfig, messages);
        this.teleportService.start();
        this.economyService = new EconomyService(this);

        EnderChestDataStore echestStore = new EnderChestDataStore(dataDir, getLogger());
        this.enderChestService = new TeamEnderChestService(echestStore, saveQueue, pluginConfig, messages);
        this.enderChestService.loadAll();

        ChestClaimDataStore claimStore = new ChestClaimDataStore(dataDir, getLogger());
        this.chestClaimService = new ChestClaimService(claimStore, saveQueue, pluginConfig);
        this.chestClaimService.loadAll();

        TeamDataStore teamStore = new TeamDataStore(dataDir, getLogger());
        CooldownDataStore cooldownStore = new CooldownDataStore(dataDir, getLogger());
        this.teamService = new TeamService(
                new Ladder(),
                new CooldownTracker(),
                teamStore,
                cooldownStore,
                saveQueue,
                pluginConfig
        );
        this.teamService.loadAll();

        this.buffService = new BuffService(this, teamService, pluginConfig);
        this.teamService.setOnRosterOrRankChange(() -> buffService.recalculateAll());
        this.buffService.recalculateAll();

        StorageDataStore storageStore = new StorageDataStore(dataDir, getLogger());
        this.storageService = new StorageService(this, storageStore, saveQueue, buffService, pluginConfig, messages);
        this.storageService.loadAll();

        this.combatService = new CombatService(teamService, pluginConfig);
        this.teleportService.setCombatTagCheck(combatService::isTagged);
        this.modeService = new ModeService(this, teamService, buffService, combatService, announcementService, pluginConfig, messages);

        RewardDataStore rewardStore = new RewardDataStore(dataDir, getLogger());
        this.rewardService = new RewardService(this, teamService, rewardStore, saveQueue, pluginConfig, rewardsConfig, messages);
        this.rewardService.loadAll();
        this.modeService.setRewardService(rewardService);
        this.abilityService = new WeaponAbilityService(this, teamService, combatService, pluginConfig, abilitiesConfig, messages);
        this.abilityService.startScheduler();
        this.tabListService = new TabListService(teamService, pluginConfig);
        this.modeService.setTabListService(tabListService);
        this.dashboardService = new DashboardService(this, teamService, combatService, rewardService, pluginConfig);
        this.dashboardService.startScheduler();
        this.teamService.setOnRosterOrRankChange(() -> {
            buffService.recalculateAll();
            rewardService.syncTimersWithCurrentRanks();
            abilityService.recalculateAllModifiers();
            tabListService.refreshAll();
        });
        this.tabListService.refreshAll();
        this.rewardService.syncTimersWithCurrentRanks();
        this.rewardService.startScheduler();

        this.teamService.setRosterLockCheck(modeService::isTeamRosterLocked);
        this.modeService.startScheduler();
        this.integrationService = new IntegrationService(this, teamService, rewardService);
        this.adminGuiService = new AdminGuiService(
                this, teamService, modeService, enderChestService, rewardService, announcementService
        );
        this.weaponChoiceGuiService = new WeaponChoiceGuiService(
                this, teamService, abilityService, announcementService
        );

        PluginCommand tr = getCommand("tr");
        if (tr != null) {
            TeamRanksCommand executor = new TeamRanksCommand(
                    this, teamService, chatService, teleportService,
                    enderChestService, chestClaimService, economyService,
                    storageService, modeService, rewardService, integrationService,
                    adminGuiService, weaponChoiceGuiService, dashboardService,
                    announcementService, policyService
            );
            tr.setExecutor(executor);
            tr.setTabCompleter(executor);
        } else {
            getLogger().severe("Command 'tr' is missing from plugin.yml!");
        }

        getServer().getPluginManager().registerEvents(
                new ChatListener(this, teamService, chatService, announcementService, messages), this);
        getServer().getPluginManager().registerEvents(new TeamPvpListener(teamService), this);
        getServer().getPluginManager().registerEvents(
                new ChestClaimListener(chestClaimService, teamService, messages), this);
        getServer().getPluginManager().registerEvents(new TeleportCancelListener(teleportService), this);
        getServer().getPluginManager().registerEvents(new TeamEnderChestListener(enderChestService), this);
        BuffListener buffListener = new BuffListener(this, buffService, rewardService);
        buffListener.setTabListService(tabListService);
        getServer().getPluginManager().registerEvents(buffListener, this);
        getServer().getPluginManager().registerEvents(new StorageListener(this, storageService), this);
        getServer().getPluginManager().registerEvents(new HazardListener(combatService), this);
        getServer().getPluginManager().registerEvents(new DamageListener(combatService), this);
        getServer().getPluginManager().registerEvents(new DeathListener(combatService, modeService), this);
        getServer().getPluginManager().registerEvents(new WeaponAbilityListener(this, abilityService), this);
        getServer().getPluginManager().registerEvents(new AdminGuiListener(adminGuiService), this);
        getServer().getPluginManager().registerEvents(new WeaponChoiceGuiListener(weaponChoiceGuiService), this);
        getServer().getPluginManager().registerEvents(dashboardService, this);

        PluginCommand rank = getCommand("rank");
        if (rank != null) {
            RankCommand rankExecutor = new RankCommand(this, teamService, modeService, announcementService);
            rank.setExecutor(rankExecutor);
            rank.setTabCompleter(rankExecutor);
        } else {
            getLogger().severe("Command 'rank' is missing from plugin.yml!");
        }

        getLogger().info("TeamRanks enabled with " + teamService.getLadder().size() + " team(s) loaded.");
    }

    @Override
    public void onDisable() {
        if (dashboardService != null) {
            dashboardService.stopScheduler();
            dashboardService.clearAll();
        }
        if (tabListService != null) {
            tabListService.resetAll();
        }
        if (abilityService != null) {
            abilityService.stopScheduler();
        }
        if (rewardService != null) {
            rewardService.stopScheduler();
            rewardService.saveNow();
        }
        if (modeService != null) {
            modeService.stopScheduler();
        }
        if (buffService != null) {
            buffService.removeAllHealthModifiers();
        }
        if (teleportService != null) {
            teleportService.stop();
        }
        if (storageService != null) {
            storageService.saveNow();
        }
        if (enderChestService != null) {
            enderChestService.saveNow();
        }
        if (chestClaimService != null) {
            chestClaimService.saveNow();
        }
        if (teamService != null) {
            teamService.saveNow();
        }
        if (saveQueue != null) {
            saveQueue.shutdownAndAwait();
        }
        getLogger().info("TeamRanks disabled.");
    }

    public void reloadPluginConfig() {
        reloadConfig();
        this.pluginConfig = PluginConfig.load(getConfig(), getLogger());
        this.abilitiesConfig = AbilitiesConfig.load(getConfig());
        this.rewardsConfig = RewardsConfig.load(getDataFolder().toPath().resolve("rewards.yml"), getLogger());
        this.messages = new Messages(getDataFolder().toPath().resolve("messages.yml"));
        if (teamService != null) {
            teamService.setConfig(pluginConfig);
        }
        if (policyService != null) {
            policyService.setConfig(pluginConfig);
        }
        if (teleportService != null) {
            teleportService.setConfig(pluginConfig, messages);
        }
        if (storageService != null) {
            storageService.saveNow();
        }
        if (enderChestService != null) {
            enderChestService.setConfig(pluginConfig, messages);
        }
        if (chestClaimService != null) {
            chestClaimService.setConfig(pluginConfig);
        }
        if (buffService != null) {
            buffService.setConfig(pluginConfig);
            buffService.recalculateAll();
        }
        if (storageService != null) {
            storageService.setConfig(pluginConfig, messages);
        }
        if (combatService != null) {
            combatService.setConfig(pluginConfig);
        }
        if (modeService != null) {
            modeService.setConfig(pluginConfig, messages);
        }
        if (rewardService != null) {
            rewardService.setConfig(pluginConfig, rewardsConfig, messages);
        }
        if (abilityService != null) {
            abilityService.setConfig(pluginConfig, abilitiesConfig, messages);
        }
        if (tabListService != null) {
            tabListService.setConfig(pluginConfig);
        }
        if (dashboardService != null) {
            dashboardService.setConfig(pluginConfig);
        }
    }

    public TabListService getTabListService() {
        return tabListService;
    }

    public WeaponAbilityService getAbilityService() {
        return abilityService;
    }

    public RewardService getRewardService() {
        return rewardService;
    }

    public ModeService getModeService() {
        return modeService;
    }

    public CombatService getCombatService() {
        return combatService;
    }

    public BuffService getBuffService() {
        return buffService;
    }

    public PluginConfig getPluginConfig() {
        return pluginConfig;
    }

    public Messages getMessages() {
        return messages;
    }

    public TeamService getTeamService() {
        return teamService;
    }

    public AnnouncementService getAnnouncementService() {
        return announcementService;
    }

    public CommandPolicyService getPolicyService() {
        return policyService;
    }

    private void saveResourceIfMissing(String resourcePath) {
        if (!getDataFolder().toPath().resolve(resourcePath).toFile().exists()) {
            saveResource(resourcePath, false);
        }
    }
}
