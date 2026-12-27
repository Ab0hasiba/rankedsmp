package com.teamranks.service;

import com.teamranks.config.PluginConfig;
import com.teamranks.core.ChestPos;
import com.teamranks.core.CombatTagTracker;
import com.teamranks.core.HazardCreditTracker;
import com.teamranks.core.Team;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

/**
 * Manages 15-second combat tags and player-caused hazard attribution (lava, fire, TNT,
 * end crystal, respawn anchor, bed). Teammate/self hazards never tag or clear existing tags.
 */
public final class CombatService {

    private final TeamService teams;
    private final CombatTagTracker tags = new CombatTagTracker();
    private final HazardCreditTracker hazards = new HazardCreditTracker();
    private volatile PluginConfig config;

    public CombatService(TeamService teams, PluginConfig config) {
        this.teams = teams;
        this.config = config;
    }

    public void setConfig(PluginConfig config) {
        this.config = config;
    }

    public boolean isTagged(UUID playerId) {
        return tags.isTagged(playerId, System.currentTimeMillis());
    }

    public long getTagRemainingSeconds(UUID playerId) {
        long ms = tags.getRemainingMillis(playerId, System.currentTimeMillis());
        return ms <= 0L ? 0L : (ms + 999L) / 1000L;
    }

    public UUID getLastAttacker(UUID victimId) {
        return tags.getAttacker(victimId, System.currentTimeMillis());
    }

    public void clearTag(UUID playerId) {
        tags.clear(playerId);
    }

    public void clearAll() {
        tags.clearAll();
        hazards.clearAll();
    }

    /**
     * Tags victim with attacker if attacker is an enemy (not self, not teammate).
     * Does NOT clear an existing tag if attacker is self or teammate.
     */
    public void recordEnemyHit(UUID victimId, UUID attackerId) {
        if (victimId == null || attackerId == null || victimId.equals(attackerId)) {
            return;
        }
        Optional<Team> victimTeam = teams.getTeamOf(victimId);
        if (victimTeam.isPresent() && victimTeam.get().hasMember(attackerId)) {
            return;
        }
        long now = System.currentTimeMillis();
        tags.tag(victimId, attackerId, now, config.combatTagDurationSeconds() * 1000L);
    }

    public void recordHazardDamage(UUID victimId, UUID hazardOwnerId) {
        if (victimId == null || hazardOwnerId == null) {
            return;
        }
        Team victimTeam = teams.getTeamOf(victimId).orElse(null);
        if (!HazardCreditTracker.shouldTagVictim(victimId, hazardOwnerId, victimTeam)) {
            return;
        }
        recordEnemyHit(victimId, hazardOwnerId);
    }

    public void recordBlockHazard(ChestPos pos, UUID ownerId) {
        long now = System.currentTimeMillis();
        hazards.recordBlock(pos, ownerId, now, config.hazardCreditSeconds() * 1000L);
    }

    public void propagateBlockHazard(ChestPos from, ChestPos to) {
        hazards.propagate(from, to, System.currentTimeMillis());
    }

    public UUID getBlockHazardOwner(ChestPos pos) {
        return hazards.getBlockOwner(pos, System.currentTimeMillis());
    }

    public void clearBlockHazard(ChestPos pos) {
        hazards.clearBlock(pos);
    }

    public void recordEntityHazard(UUID entityId, UUID ownerId) {
        long now = System.currentTimeMillis();
        hazards.recordEntity(entityId, ownerId, now, config.hazardCreditSeconds() * 1000L);
    }

    public UUID getEntityHazardOwner(UUID entityId) {
        return hazards.getEntityOwner(entityId, System.currentTimeMillis());
    }

    public void clearEntityHazard(UUID entityId) {
        hazards.clearEntity(entityId);
    }

    /**
     * Resolves the credited enemy player for a death (explicit killer if enemy, else combat tag attacker).
     */
    public UUID resolveCreditedKiller(Player victim) {
        UUID victimId = victim.getUniqueId();
        UUID tagged = getLastAttacker(victimId);
        if (tagged != null) {
            return tagged;
        }
        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victimId)) {
            Optional<Team> victimTeam = teams.getTeamOf(victimId);
            if (victimTeam.isEmpty() || !victimTeam.get().hasMember(killer.getUniqueId())) {
                return killer.getUniqueId();
            }
        }
        return null;
    }

    public Player getOnline(UUID id) {
        return id == null ? null : Bukkit.getPlayer(id);
    }

    public void pruneExpired() {
        hazards.pruneExpired(System.currentTimeMillis());
    }
}
