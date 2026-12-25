package com.teamranks.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks repeat kills of the same victim by the same attacking team within a configurable window
 * (default 30 minutes from the FIRST kill). Pure Java with no Bukkit imports.
 */
public final class RepeatKillTracker {

    private record Key(UUID killerTeamId, UUID victimId) {
    }

    private record Entry(long firstKillMillis, int count) {
    }

    private final Map<Key, Entry> entries = new HashMap<>();

    /**
     * Records a kill and returns the repeat factor to apply (e.g. 1.0, 0.5, 0.0).
     */
    public double recordKillAndGetFactor(
            UUID killerTeamId,
            UUID victimId,
            long nowMillis,
            long windowMillis,
            List<Double> factors
    ) {
        Key key = new Key(killerTeamId, victimId);
        Entry existing = entries.get(key);
        int killIndex;
        if (existing == null || nowMillis - existing.firstKillMillis() >= windowMillis) {
            entries.put(key, new Entry(nowMillis, 1));
            killIndex = 0;
        } else {
            int nextCount = existing.count() + 1;
            entries.put(key, new Entry(existing.firstKillMillis(), nextCount));
            killIndex = nextCount - 1;
        }
        if (factors == null || factors.isEmpty()) {
            return 1.0;
        }
        return factors.get(Math.min(killIndex, factors.size() - 1));
    }

    public void clear() {
        entries.clear();
    }
}
