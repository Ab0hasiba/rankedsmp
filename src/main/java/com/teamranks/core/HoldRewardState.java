package com.teamranks.core;

import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks a team's 24-hour real-time hold reward timer.
 * Pure Java with no Bukkit imports.
 */
public final class HoldRewardState {

    private final UUID teamId;
    private int rank;
    private long endsAtMillis;
    private long pausedRemainingMillis;
    private boolean paused;
    private boolean paid;
    private final Set<UUID> eligibleMembers;

    public HoldRewardState(
            UUID teamId,
            int rank,
            long endsAtMillis,
            long pausedRemainingMillis,
            boolean paused,
            boolean paid,
            Set<UUID> eligibleMembers
    ) {
        this.teamId = Objects.requireNonNull(teamId, "teamId");
        this.rank = rank;
        this.endsAtMillis = endsAtMillis;
        this.pausedRemainingMillis = Math.max(0L, pausedRemainingMillis);
        this.paused = paused;
        this.paid = paid;
        this.eligibleMembers = new HashSet<>(eligibleMembers == null ? Set.of() : eligibleMembers);
    }

    public static HoldRewardState start(UUID teamId, int rank, Set<UUID> initialMembers, long nowMillis, long durationMillis) {
        return new HoldRewardState(
                teamId,
                rank,
                nowMillis + Math.max(0L, durationMillis),
                0L,
                false,
                false,
                initialMembers
        );
    }

    public UUID getTeamId() {
        return teamId;
    }

    public int getRank() {
        return rank;
    }

    public long getEndsAtMillis() {
        return endsAtMillis;
    }

    public long getPausedRemainingMillis() {
        return pausedRemainingMillis;
    }

    public boolean isPaused() {
        return paused;
    }

    public boolean isPaid() {
        return paid;
    }

    public Set<UUID> getEligibleMembers() {
        return Collections.unmodifiableSet(eligibleMembers);
    }

    public long getRemainingMillis(long nowMillis) {
        if (paid) {
            return 0L;
        }
        if (paused) {
            return pausedRemainingMillis;
        }
        return Math.max(0L, endsAtMillis - nowMillis);
    }

    public void pause(long nowMillis) {
        if (paused || paid) {
            return;
        }
        this.pausedRemainingMillis = Math.max(0L, endsAtMillis - nowMillis);
        this.paused = true;
    }

    public void resume(long nowMillis) {
        if (!paused || paid) {
            return;
        }
        this.endsAtMillis = nowMillis + pausedRemainingMillis;
        this.pausedRemainingMillis = 0L;
        this.paused = false;
    }

    public boolean isReadyToPay(long nowMillis) {
        return !paid && !paused && nowMillis >= endsAtMillis;
    }

    /**
     * Marks this timer paid (idempotent). Returns the members who were present at start
     * AND are still on the team at payout time (excludes late joiners and leavers).
     */
    public Set<UUID> markPaidAndResolveRecipients(Set<UUID> currentMembers) {
        if (paid) {
            return Set.of();
        }
        this.paid = true;
        Set<UUID> recipients = new HashSet<>();
        for (UUID member : eligibleMembers) {
            if (currentMembers.contains(member)) {
                recipients.add(member);
            }
        }
        return recipients;
    }
}
