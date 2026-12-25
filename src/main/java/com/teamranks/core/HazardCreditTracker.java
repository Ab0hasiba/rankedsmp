package com.teamranks.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks player-caused hazards:
 *   - Placed lava/fire blocks (keep owner across flow/spread for 5 minutes)
 *   - Explosive entities (TNT, end crystal) and block triggers (respawn anchor, bed)
 * Pure Java with no Bukkit imports.
 */
public final class HazardCreditTracker {

    private record Credit(UUID ownerId, long expiresAtMillis) {
    }

    private final Map<ChestPos, Credit> blockCredits = new HashMap<>();
    private final Map<UUID, Credit> entityCredits = new HashMap<>();

    public void recordBlock(ChestPos pos, UUID ownerId, long nowMillis, long durationMillis) {
        if (pos == null || ownerId == null) return;
        blockCredits.put(pos, new Credit(ownerId, nowMillis + Math.max(0L, durationMillis)));
    }

    public UUID getBlockOwner(ChestPos pos, long nowMillis) {
        Credit credit = blockCredits.get(pos);
        if (credit == null) return null;
        if (nowMillis >= credit.expiresAtMillis()) {
            blockCredits.remove(pos);
            return null;
        }
        return credit.ownerId();
    }

    /**
     * Carries the original owner and expiration timestamp when lava flows or fire spreads.
     */
    public boolean propagate(ChestPos from, ChestPos to, long nowMillis) {
        Credit credit = blockCredits.get(from);
        if (credit == null) return false;
        if (nowMillis >= credit.expiresAtMillis()) {
            blockCredits.remove(from);
            return false;
        }
        blockCredits.put(to, credit);
        return true;
    }

    public void clearBlock(ChestPos pos) {
        blockCredits.remove(pos);
    }

    public void recordEntity(UUID entityId, UUID ownerId, long nowMillis, long durationMillis) {
        if (entityId == null || ownerId == null) return;
        entityCredits.put(entityId, new Credit(ownerId, nowMillis + Math.max(0L, durationMillis)));
    }

    public UUID getEntityOwner(UUID entityId, long nowMillis) {
        Credit credit = entityCredits.get(entityId);
        if (credit == null) return null;
        if (nowMillis >= credit.expiresAtMillis()) {
            entityCredits.remove(entityId);
            return null;
        }
        return credit.ownerId();
    }

    public void clearEntity(UUID entityId) {
        entityCredits.remove(entityId);
    }

    /**
     * Evaluates whether damage from a hazard owner should combat-tag the victim:
     * self or teammate hazards are ignored and must NOT clear an existing tag.
     */
    public static boolean shouldTagVictim(UUID victimId, UUID hazardOwnerId, Team victimTeam) {
        if (victimId == null || hazardOwnerId == null) return false;
        if (victimId.equals(hazardOwnerId)) return false;
        if (victimTeam != null && victimTeam.hasMember(hazardOwnerId)) return false;
        return true;
    }

    public void pruneExpired(long nowMillis) {
        blockCredits.entrySet().removeIf(e -> nowMillis >= e.getValue().expiresAtMillis());
        entityCredits.entrySet().removeIf(e -> nowMillis >= e.getValue().expiresAtMillis());
    }

    public void clearAll() {
        blockCredits.clear();
        entityCredits.clear();
    }
}
