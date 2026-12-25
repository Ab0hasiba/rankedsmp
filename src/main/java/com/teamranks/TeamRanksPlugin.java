package com.teamranks;

import com.teamranks.command.RankCommand;
import com.teamranks.command.TeamRanksCommand;
import com.teamranks.config.Messages;
import com.teamranks.config.PluginConfig;
import com.teamranks.core.CooldownTracker;
import com.teamranks.core.Ladder;
import com.teamranks.listener.ChatListener;
import com.teamranks.listener.TeamPvpListener;
import com.teamranks.service.AnnouncementService;
import com.teamranks.service.AsyncSaveQueue;
import com.teamranks.service.ChatService;
import com.teamranks.service.CommandPolicyService;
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
    private CommandPolicyService policyService;
    private ChatService chatService;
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
            TeamRanksCommand executor = new TeamRanksCommand(this, teamService, chatService, announcementService, policyService);
            tr.setExecutor(executor);
            tr.setTabCompleter(executor);
        } else {
            getLogger().severe("Command 'tr' is missing from plugin.yml!");
        }

        getServer().getPluginManager().registerEvents(
                new ChatListener(this, teamService, chatService, announcementService, messages), this);
        getServer().getPluginManager().registerEvents(new TeamPvpListener(teamService), this);

        PluginCommand rank = getCommand("rank");
        if (rank != null) {
            RankCommand rankExecutor = new RankCommand(this, teamService, announcementService);
            rank.setExecutor(rankExecutor);
            rank.setTabCompleter(rankExecutor);
        } else {
            getLogger().severe("Command 'rank' is missing from plugin.yml!");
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
        this.messages = new Messages(getDataFolder().toPath().resolve("messages.yml"));
        if (teamService != null) {
            teamService.setConfig(pluginConfig);
        }
        if (policyService != null) {
            policyService.setConfig(pluginConfig);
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

    public CommandPolicyService getPolicyService() {
        return policyService;
    }

    private void saveResourceIfMissing(String resourcePath) {
        if (!getDataFolder().toPath().resolve(resourcePath).toFile().exists()) {
            saveResource(resourcePath, false);
        }
    }
}
