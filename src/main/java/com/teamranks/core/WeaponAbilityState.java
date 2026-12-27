package com.teamranks.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-Java state machine and math for Phase 9.5 weapon abilities.
 * Covers access checks, shared ultimate cooldowns, sword combos, axe crit counters,
 * bow shot counters, stuns, active ultimates, and non-stacking forced crits.
 * Zero Bukkit/Paper/Kyori imports.
 */
public final class WeaponAbilityState {

    public enum WeaponType {
        SWORD,
        AXE,
        TRIDENT,
        SHIELD,
        BOW,
        CROSSBOW,
        MACE,
        SPEAR
    }

    public record ActiveUltimate(WeaponType weapon, long expiresAtMillis) {
    }

    private record Combo(long lastHitMillis, int hits) {
    }

    private final Map<UUID, Long> ultimateCooldowns = new HashMap<>();
    private final Map<UUID, ActiveUltimate> activeUltimates = new HashMap<>();
    private final Map<UUID, Combo> swordCombos = new HashMap<>();
    private final Map<UUID, Integer> axeCritCounts = new HashMap<>();
    private final Map<UUID, Integer> bowShotCounts = new HashMap<>();
    private final Map<UUID, Long> stuns = new HashMap<>();

    public static boolean hasUltimateAccess(int rank, List<Integer> ultimateRanks) {
        return rank > 0 && ultimateRanks != null && ultimateRanks.contains(rank);
    }

    /**
     * Teams with ultimates keep passives too. Unranked players (rank <= 0) get neither.
     */
    public static boolean hasPassiveAccess(int rank, List<Integer> passiveRanks, List<Integer> ultimateRanks) {
        if (rank <= 0) {
            return false;
        }
        return (passiveRanks != null && passiveRanks.contains(rank))
                || (ultimateRanks != null && ultimateRanks.contains(rank));
    }

    /**
     * Checks whether a team owner can choose or change their team's weapon.
     * Always allows picking the very first weapon (currentWeapon == null).
     * If cooldownSeconds < 0, changing after first pick is locked (admin-only).
     */
    public static boolean canChangeTeamWeapon(
            WeaponType currentWeapon,
            long lastChangedAtMillis,
            long nowMillis,
            long cooldownSeconds
    ) {
        if (currentWeapon == null) {
            return true;
        }
        if (cooldownSeconds < 0) {
            return false;
        }
        if (cooldownSeconds == 0) {
            return true;
        }
        return nowMillis - lastChangedAtMillis >= cooldownSeconds * 1000L;
    }

    /**
     * Shared ultimate cooldown: baseSeconds * (1 + penalty * (rosterSize - 1)).
     */
    public static long computeCooldownMillis(double baseSeconds, int rosterSize, double penalty) {
        int clamped = Math.max(1, rosterSize);
        double seconds = Math.max(0.0, baseSeconds) * (1.0 + Math.max(0.0, penalty) * (clamped - 1));
        return Math.round(seconds * 1000.0);
    }

    /**
     * Applies crit multiplier (default 1.5x) without EVER stacking a natural crit with a forced crit.
     */
    public static double applyCritMultiplier(double damage, boolean naturalCrit, boolean forcedCrit, double critMultiplier) {
        if (naturalCrit) {
            // Vanilla already applied the 1.5x natural crit multiplier -> never stack
            return damage;
        }
        if (forcedCrit) {
            return damage * critMultiplier;
        }
        return damage;
    }

    public boolean isOnCooldown(UUID playerId, long nowMillis) {
        return getCooldownRemainingMillis(playerId, nowMillis) > 0L;
    }

    public long getCooldownRemainingMillis(UUID playerId, long nowMillis) {
        Long exp = ultimateCooldowns.get(playerId);
        if (exp == null) return 0L;
        long rem = exp - nowMillis;
        if (rem <= 0L) {
            ultimateCooldowns.remove(playerId);
            return 0L;
        }
        return rem;
    }

    public void startCooldown(UUID playerId, long nowMillis, long durationMillis) {
        if (durationMillis <= 0L) {
            ultimateCooldowns.remove(playerId);
        } else {
            ultimateCooldowns.put(playerId, nowMillis + durationMillis);
        }
    }

    public void activateUltimate(UUID playerId, WeaponType weapon, long nowMillis, long durationMillis) {
        if (durationMillis > 0L) {
            activeUltimates.put(playerId, new ActiveUltimate(weapon, nowMillis + durationMillis));
        }
    }

    public ActiveUltimate getActiveUltimate(UUID playerId, long nowMillis) {
        ActiveUltimate active = activeUltimates.get(playerId);
        if (active == null) return null;
        if (nowMillis >= active.expiresAtMillis()) {
            activeUltimates.remove(playerId);
            return null;
        }
        return active;
    }

    public boolean isUltimateActive(UUID playerId, WeaponType weapon, long nowMillis) {
        ActiveUltimate active = getActiveUltimate(playerId, nowMillis);
        return active != null && active.weapon() == weapon;
    }

    public void clearUltimate(UUID playerId) {
        activeUltimates.remove(playerId);
    }

    /**
     * Records a sword hit. Returns true if this hit should be a forced crit
     * (after hitting comboRequired times in a row, each at most maxGapMillis apart).
     */
    public boolean recordSwordHitAndShouldForceCrit(UUID playerId, long nowMillis, int comboRequired, long maxGapMillis) {
        Combo prev = swordCombos.get(playerId);
        int hits;
        if (prev == null || nowMillis - prev.lastHitMillis() > maxGapMillis) {
            hits = 1;
        } else {
            hits = prev.hits() + 1;
        }
        swordCombos.put(playerId, new Combo(nowMillis, hits));
        return hits >= Math.max(1, comboRequired);
    }

    public void breakSwordCombo(UUID playerId) {
        swordCombos.remove(playerId);
    }

    /**
     * Records an axe crit. Returns true every Nth crit (default 5).
     */
    public boolean recordAxeCritAndShouldStun(UUID playerId, int critsRequired) {
        int next = axeCritCounts.getOrDefault(playerId, 0) + 1;
        if (next >= Math.max(1, critsRequired)) {
            axeCritCounts.put(playerId, 0);
            return true;
        }
        axeCritCounts.put(playerId, next);
        return false;
    }

    /**
     * Records a bow shot. Returns true every Nth shot (default 3).
     */
    public boolean recordBowShotAndShouldDebuff(UUID playerId, int shotsRequired) {
        int next = bowShotCounts.getOrDefault(playerId, 0) + 1;
        if (next >= Math.max(1, shotsRequired)) {
            bowShotCounts.put(playerId, 0);
            return true;
        }
        bowShotCounts.put(playerId, next);
        return false;
    }

    public void stun(UUID targetId, long nowMillis, long durationMillis) {
        if (durationMillis > 0L) {
            stuns.put(targetId, nowMillis + durationMillis);
        }
    }

    public boolean isStunned(UUID playerId, long nowMillis) {
        Long exp = stuns.get(playerId);
        if (exp == null) return false;
        if (nowMillis >= exp) {
            stuns.remove(playerId);
            return false;
        }
        return true;
    }

    public void clearPlayer(UUID playerId) {
        activeUltimates.remove(playerId);
        swordCombos.remove(playerId);
        axeCritCounts.remove(playerId);
        bowShotCounts.remove(playerId);
        stuns.remove(playerId);
    }

    public void clearAll() {
        ultimateCooldowns.clear();
        activeUltimates.clear();
        swordCombos.clear();
        axeCritCounts.clear();
        bowShotCounts.clear();
        stuns.clear();
    }
}
