package com.teamranks.integration;

import com.teamranks.service.RewardService;
import com.teamranks.service.TeamService;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Optional soft-dependency integration coordinator for PlaceholderAPI and DecentHolograms.
 * Gracefully no-ops when optional plugins are not installed.
 */
public final class IntegrationService {

    private final boolean placeholderApi;
    private final boolean decentHolograms;

    public IntegrationService(Plugin plugin, TeamService teams, RewardService rewards) {
        this.placeholderApi = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        this.decentHolograms = Bukkit.getPluginManager().isPluginEnabled("DecentHolograms");

        if (placeholderApi) {
            plugin.getLogger().info("PlaceholderAPI detected (optional placeholders ready).");
        }
        if (decentHolograms) {
            plugin.getLogger().info("DecentHolograms detected (optional leaderboard holograms ready).");
        }
    }

    public boolean hasPlaceholderApi() {
        return placeholderApi;
    }

    public boolean hasDecentHolograms() {
        return decentHolograms;
    }
}
