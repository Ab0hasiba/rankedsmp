package com.teamranks.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-Java diffing and throttling logic for promotion/demotion announcements.
 * Compares the last-announced ranks snapshot against current ranks, skips unchanged teams,
 * truncates lists exceeding maxListedTeams, and supports Points-mode batching (default 60s).
 * No Bukkit imports.
 */
public final class RankChangeAnnouncer {

    public record MovedTeam(UUID teamId, int oldRank, int newRank) {
        public boolean isPromoted() {
            return newRank < oldRank;
        }

        public boolean isDemoted() {
            return newRank > oldRank;
        }
    }

    public record BatchResult(List<MovedTeam> visible, int truncatedCount) {
        public boolean hasChanges() {
            return !visible.isEmpty();
        }

        public boolean isTruncated() {
            return truncatedCount > 0;
        }
    }

    private Map<UUID, Integer> lastAnnouncedRanks = new HashMap<>();
    private long lastAnnouncedAtMillis = 0L;

    public void resetBaseline(Map<UUID, Integer> ranks, long nowMillis) {
        this.lastAnnouncedRanks = new HashMap<>(ranks == null ? Map.of() : ranks);
        this.lastAnnouncedAtMillis = nowMillis;
    }

    public boolean canAnnounceNow(long nowMillis, long batchIntervalMillis) {
        if (lastAnnouncedAtMillis <= 0L) {
            return true;
        }
        return nowMillis - lastAnnouncedAtMillis >= Math.max(0L, batchIntervalMillis);
    }

    /**
     * Computes all teams that changed rank compared to the last announced baseline.
     * Does NOT advance the baseline until {@link #commitBaseline(Map, long)} is called.
     */
    public BatchResult computeDiff(Map<UUID, Integer> currentRanks, int maxListedTeams) {
        List<MovedTeam> moved = new ArrayList<>();
        for (Map.Entry<UUID, Integer> entry : currentRanks.entrySet()) {
            UUID teamId = entry.getKey();
            int newRank = entry.getValue();
            Integer oldRank = lastAnnouncedRanks.get(teamId);
            if (oldRank != null && oldRank != newRank) {
                moved.add(new MovedTeam(teamId, oldRank, newRank));
            }
        }
        moved.sort(Comparator.comparingInt(MovedTeam::newRank).thenComparingInt(MovedTeam::oldRank));
        int limit = Math.max(1, maxListedTeams);
        if (moved.size() > limit) {
            return new BatchResult(List.copyOf(moved.subList(0, limit)), moved.size() - limit);
        }
        return new BatchResult(List.copyOf(moved), 0);
    }

    /**
     * Commits the current ranks as the new baseline and records the announcement timestamp.
     */
    public void commitBaseline(Map<UUID, Integer> currentRanks, long nowMillis) {
        this.lastAnnouncedRanks = new HashMap<>(currentRanks);
        this.lastAnnouncedAtMillis = nowMillis;
    }

    /**
     * Helper that checks throttle interval, computes diff, and commits if any team moved.
     */
    public BatchResult flushIfReady(Map<UUID, Integer> currentRanks, long nowMillis, long batchIntervalMillis, int maxListedTeams) {
        if (!canAnnounceNow(nowMillis, batchIntervalMillis)) {
            return new BatchResult(List.of(), 0);
        }
        BatchResult diff = computeDiff(currentRanks, maxListedTeams);
        if (diff.hasChanges()) {
            commitBaseline(currentRanks, nowMillis);
        }
        return diff;
    }

    public void clear() {
        lastAnnouncedRanks.clear();
        lastAnnouncedAtMillis = 0L;
    }
}
