package com.teamranks;

import com.teamranks.command.TeamRanksCommand;
import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.CooldownTracker;
import com.teamranks.core.Ladder;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.AsyncSaveQueue;
import com.teamranks.service.TeamService;
import com.teamranks.storage.CooldownDataStore;
import com.teamranks.storage.TeamDataStore;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;

/**
 * Main entry point for the TeamRanks Paper plugin.
 */
public final class TeamRanksPlugin extends JavaPlugin {

    private PluginConfig pluginConfig;
    private Messages messages;
    private AsyncSaveQueue saveQueue;
    private TeamService teamService;
    private AnnouncementService announcementService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResourceIfMissing("rewards.yml");

        reloadPluginConfig();

        Path dataDir = getDataFolder().toPath();
        this.saveQueue = new AsyncSaveQueue(getLogger());
        this.announcementService = new AnnouncementService();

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

        PluginCommand tr = getCommand("tr");
        if (tr != null) {
            TeamRanksCommand executor = new TeamRanksCommand(this, teamService, announcementService);
            tr.setExecutor(executor);
            tr.setTabCompleter(executor);
        } else {
            getLogger().severe("Command 'tr' is missing from plugin.yml!");
        }

        getLogger().info("TeamRanks enabled with " + teamService.getLadder().size() + " team(s) loaded.");
    }

    @Override
    public void onDisable() {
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
        this.messages = new Messages(getConfig());
        if (teamService != null) {
            teamService.setConfig(pluginConfig);
        }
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

    private void saveResourceIfMissing(String resourcePath) {
        if (!getDataFolder().toPath().resolve(resourcePath).toFile().exists()) {
            saveResource(resourcePath, false);
        }
    }
}
