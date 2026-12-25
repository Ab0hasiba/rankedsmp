package com.teamranks.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks Points-mode team wipes: when every online member of a defending team
 * (with at least minOnline online) dies to the SAME enemy team within windowMillis
 * (default 10 minutes), triggers an immediate wipe announcement with NO extra points.
 * Pure Java with no Bukkit imports.
 */
public final class PointsWipeTracker {

    private record Key(UUID defenderTeamId, UUID attackerTeamId) {
    }

    private record Progress(long firstKillMillis, Set<UUID> killedDefenders) {
    }

    private final Map<Key, Progress> progressMap = new HashMap<>();

    /**
     * Records an enemy kill in Points mode.
     *
     * @param attackerTeamId attacking team UUID
     * @param defenderTeamId defending team UUID
     * @param victimId       defender player who just died
     * @param onlineDefenders snapshot of defending team members currently online (must include victimId if online)
     * @param minOnline      minimum online defending members required (default 2)
     * @param nowMillis      current epoch millis
     * @param windowMillis   wipe window in millis (default 10 min = 600_000)
     * @return true if this kill completes a team wipe announcement trigger
     */
    public boolean recordKill(
            UUID attackerTeamId,
            UUID defenderTeamId,
            UUID victimId,
            Set<UUID> onlineDefenders,
            int minOnline,
            long nowMillis,
            long windowMillis
    ) {
        if (attackerTeamId == null || defenderTeamId == null || victimId == null
                || attackerTeamId.equals(defenderTeamId) || onlineDefenders == null) {
            return false;
        }
        if (onlineDefenders.size() < Math.max(1, minOnline)) {
            return false;
        }
        Key key = new Key(defenderTeamId, attackerTeamId);
        Progress existing = progressMap.get(key);
        Progress current;
        if (existing == null || nowMillis - existing.firstKillMillis() >= windowMillis) {
            Set<UUID> killed = new HashSet<>();
            killed.add(victimId);
            current = new Progress(nowMillis, killed);
        } else {
            existing.killedDefenders().add(victimId);
            current = existing;
        }
        progressMap.put(key, current);

        if (current.killedDefenders().containsAll(onlineDefenders)) {
            progressMap.remove(key);
            return true;
        }
        return false;
    }

    public Set<UUID> getKilledDefenders(UUID attackerTeamId, UUID defenderTeamId, long nowMillis, long windowMillis) {
        Progress p = progressMap.get(new Key(defenderTeamId, attackerTeamId));
        if (p == null || nowMillis - p.firstKillMillis() >= windowMillis) {
            return Set.of();
        }
        return Collections.unmodifiableSet(p.killedDefenders());
    }

    public void clearTeam(UUID teamId) {
        progressMap.keySet().removeIf(k -> k.defenderTeamId().equals(teamId) || k.attackerTeamId().equals(teamId));
    }

    public void clearAll() {
        progressMap.clear();
    }
}
