package com.teamranks.core;

import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Represents an active Wipe mode attempt opened when a lower-ranked team kills
 * a member of a higher-ranked team (with at least half the defending roster online).
 * Pure Java with no Bukkit imports.
 */
public final class WipeAttempt {

    private final UUID attackerTeamId;
    private final UUID defenderTeamId;
    private final Set<UUID> requiredDefenders;
    private final Set<UUID> killedDefenders = new HashSet<>();
    private final long expiresAtMillis;

    public WipeAttempt(
            UUID attackerTeamId,
            UUID defenderTeamId,
            Set<UUID> requiredDefenders,
            long expiresAtMillis
    ) {
        this.attackerTeamId = Objects.requireNonNull(attackerTeamId, "attackerTeamId");
        this.defenderTeamId = Objects.requireNonNull(defenderTeamId, "defenderTeamId");
        if (requiredDefenders == null || requiredDefenders.isEmpty()) {
            throw new IllegalArgumentException("requiredDefenders must be non-empty");
        }
        this.requiredDefenders = Collections.unmodifiableSet(new HashSet<>(requiredDefenders));
        this.expiresAtMillis = expiresAtMillis;
    }

    /**
     * Checks whether enough defending members are online to open a wipe attempt.
     */
    public static boolean canOpen(int onlineDefenders, int totalDefenders, double minOnlineFraction) {
        if (totalDefenders <= 0 || onlineDefenders <= 0) {
            return false;
        }
        return onlineDefenders + 1e-9 >= totalDefenders * minOnlineFraction;
    }

    public UUID getAttackerTeamId() {
        return attackerTeamId;
    }

    public UUID getDefenderTeamId() {
        return defenderTeamId;
    }

    public Set<UUID> getRequiredDefenders() {
        return requiredDefenders;
    }

    public Set<UUID> getKilledDefenders() {
        return Collections.unmodifiableSet(killedDefenders);
    }

    public long getExpiresAtMillis() {
        return expiresAtMillis;
    }

    public boolean involvesTeam(UUID teamId) {
        return attackerTeamId.equals(teamId) || defenderTeamId.equals(teamId);
    }

    public boolean isRequiredDefender(UUID playerId) {
        return requiredDefenders.contains(playerId);
    }

    public boolean isExpired(long nowMillis) {
        return nowMillis >= expiresAtMillis;
    }

    /**
     * Records a kill/logout death of a required defender.
     * Returns true only if this death newly counted toward completion (ignores repeat deaths).
     */
    public boolean recordDeath(UUID defenderId, long nowMillis) {
        if (isExpired(nowMillis) || !requiredDefenders.contains(defenderId)) {
            return false;
        }
        return killedDefenders.add(defenderId);
    }

    public boolean isComplete() {
        return killedDefenders.size() >= requiredDefenders.size();
    }

    public int getRemainingCount() {
        return Math.max(0, requiredDefenders.size() - killedDefenders.size());
    }

    public long getRemainingMillis(long nowMillis) {
        return Math.max(0L, expiresAtMillis - nowMillis);
    }

    public void loadKilled(UUID defenderId) {
        if (requiredDefenders.contains(defenderId)) {
            killedDefenders.add(defenderId);
        }
    }
}
