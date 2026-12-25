package com.teamranks.service;

import com.teamranks.config.PluginConfig;
import com.teamranks.core.BuffMath;
import com.teamranks.core.Team;
import com.teamranks.core.XpFractionCarry;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.UUID;

/**
 * Applies rank- and roster-scaled health, potion duration, and XP buffs.
 * Uses a single AttributeModifier on Attribute.MAX_HEALTH with the plugin's NamespacedKey.
 */
public final class BuffService {

    private final NamespacedKey healthModifierKey;
    private final TeamService teams;
    private final XpFractionCarry xpCarry = new XpFractionCarry();
    private volatile PluginConfig config;

    public BuffService(Plugin plugin, TeamService teams, PluginConfig config) {
        this.healthModifierKey = new NamespacedKey(plugin, "rank_health_bonus");
        this.teams = teams;
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
    }

    public boolean areBuffsActive() {
        return teams.isRunning();
    }

    public void applyHealth(Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) {
            return;
        }
        removeHealthModifier(attr);
        if (!areBuffsActive()) {
            clampHealth(player, attr.getValue());
            return;
        }
        Optional<Team> opt = teams.getTeamOf(player.getUniqueId());
        if (opt.isEmpty()) {
            clampHealth(player, attr.getValue());
            return;
        }
        Team team = opt.get();
        int rank = teams.getRank(team.getId());
        if (rank <= 0) {
            clampHealth(player, attr.getValue());
            return;
        }
        double targetHearts = BuffMath.maxHearts(
                rank,
                team.getRosterSize(),
                config.strengthRankDivisor(),
                config.rosterSizePenalty(),
                config.baseHearts(),
                config.bonusHearts()
        );
        double bonusHealthPoints = (targetHearts - config.baseHearts()) * 2.0;
        if (bonusHealthPoints > 0.0) {
            AttributeModifier modifier = new AttributeModifier(
                    healthModifierKey,
                    bonusHealthPoints,
                    AttributeModifier.Operation.ADD_NUMBER
            );
            attr.addModifier(modifier);
        }
        clampHealth(player, attr.getValue());
    }

    public void removeHealthModifier(Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) {
            removeHealthModifier(attr);
            clampHealth(player, attr.getValue());
        }
    }

    public void removeAllHealthModifiers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeHealthModifier(player);
        }
    }

    public void recalculateAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            applyHealth(player);
        }
    }

    public void recalculateTeam(Team team) {
        if (team == null) return;
        for (UUID memberId : team.getMembers()) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null && player.isOnline()) {
                applyHealth(player);
            }
        }
    }

    public double getPotionMultiplier(Player player) {
        if (!areBuffsActive()) {
            return 1.0;
        }
        Optional<Team> opt = teams.getTeamOf(player.getUniqueId());
        if (opt.isEmpty()) {
            return 1.0;
        }
        Team team = opt.get();
        int rank = teams.getRank(team.getId());
        return BuffMath.potionMultiplier(
                rank,
                team.getRosterSize(),
                config.strengthRankDivisor(),
                config.rosterSizePenalty(),
                config.potionBonus()
        );
    }

    public int applyXp(Player player, int amount) {
        if (!areBuffsActive() || amount <= 0) {
            return amount;
        }
        Optional<Team> opt = teams.getTeamOf(player.getUniqueId());
        if (opt.isEmpty()) {
            return amount;
        }
        Team team = opt.get();
        int rank = teams.getRank(team.getId());
        double mult = BuffMath.xpMultiplier(
                rank,
                team.getRosterSize(),
                config.strengthRankDivisor(),
                config.rosterSizePenalty(),
                config.xpBonus()
        );
        return xpCarry.apply(player.getUniqueId(), amount, mult);
    }

    public int getAllowedExtraSlots(UUID playerId) {
        if (!areBuffsActive()) {
            return 0;
        }
        Optional<Team> opt = teams.getTeamOf(playerId);
        if (opt.isEmpty()) {
            return 0;
        }
        Team team = opt.get();
        int rank = teams.getRank(team.getId());
        return BuffMath.extraSlots(
                rank,
                team.getRosterSize(),
                config.rosterSizePenalty(),
                config.extraSlotsByRank()
        );
    }

    public void clearXpCarry(UUID playerId) {
        xpCarry.clear(playerId);
    }

    private void removeHealthModifier(AttributeInstance attr) {
        for (AttributeModifier mod : attr.getModifiers()) {
            if (healthModifierKey.equals(mod.getKey())) {
                attr.removeModifier(mod);
            }
        }
    }

    private static void clampHealth(Player player, double max) {
        if (player.getHealth() > max && max > 0.0) {
            player.setHealth(max);
        }
    }
}
