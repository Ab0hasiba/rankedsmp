package com.teamranks.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks active alliances and pending alliance start/end transitions with a configurable delay
 * (default 24 hours). A new or ended alliance takes effect only after the delay elapses.
 * Pure Java with no Bukkit imports.
 */
public final class AllianceState {

    /**
     * Unordered pair of team UUIDs, stored canonically (first <= second).
     */
    public record Pair(UUID first, UUID second) {
        public Pair {
            Objects.requireNonNull(first, "first");
            Objects.requireNonNull(second, "second");
            if (first.equals(second)) {
                throw new IllegalArgumentException("A team cannot ally with itself");
            }
            if (first.compareTo(second) > 0) {
                UUID tmp = first;
                first = second;
                second = tmp;
            }
        }

        public boolean contains(UUID teamId) {
            return first.equals(teamId) || second.equals(teamId);
        }

        public UUID other(UUID teamId) {
            if (first.equals(teamId)) return second;
            if (second.equals(teamId)) return first;
            throw new IllegalArgumentException("Team is not in this pair");
        }
    }

    public record Transition(Pair pair, boolean targetAllied, long effectiveAtMillis) {
    }

    private final Set<Pair> activeAllies = new HashSet<>();
    private final Map<Pair, Transition> pendingTransitions = new HashMap<>();

    /**
     * Applies any pending transitions whose effective timestamp has passed.
     */
    public List<Transition> advanceTo(long nowMillis) {
        if (pendingTransitions.isEmpty()) {
            return List.of();
        }
        List<Transition> completed = new ArrayList<>();
        pendingTransitions.entrySet().removeIf(entry -> {
            Transition t = entry.getValue();
            if (t.effectiveAtMillis() <= nowMillis) {
                if (t.targetAllied()) {
                    activeAllies.add(t.pair());
                } else {
                    activeAllies.remove(t.pair());
                }
                completed.add(t);
                return true;
            }
            return false;
        });
        return completed;
    }

    public boolean areAllied(UUID a, UUID b, long nowMillis) {
        if (a == null || b == null || a.equals(b)) {
            return false;
        }
        advanceTo(nowMillis);
        return activeAllies.contains(new Pair(a, b));
    }

    public enum ScheduleResult {
        SCHEDULED,
        ALREADY_IN_STATE,
        LIMIT_REACHED
    }

    /**
     * Counts active allies plus pending ally-forming transitions for a team.
     */
    public int countAlliesAndPending(UUID teamId, long nowMillis) {
        advanceTo(nowMillis);
        Set<UUID> allies = new HashSet<>();
        for (Pair p : activeAllies) {
            if (p.contains(teamId)) {
                allies.add(p.other(teamId));
            }
        }
        for (Transition t : pendingTransitions.values()) {
            if (t.targetAllied() && t.pair().contains(teamId)) {
                allies.add(t.pair().other(teamId));
            }
        }
        return allies.size();
    }

    /**
     * Schedules forming an alliance between a and b after delayMillis with no limit check.
     */
    public boolean scheduleAlly(UUID a, UUID b, long nowMillis, long delayMillis) {
        return scheduleAlly(a, b, nowMillis, delayMillis, Integer.MAX_VALUE) == ScheduleResult.SCHEDULED;
    }

    /**
     * Schedules forming an alliance between a and b after delayMillis, enforcing maxAllies
     * per team (counting active + pending ally transitions).
     */
    public ScheduleResult scheduleAlly(UUID a, UUID b, long nowMillis, long delayMillis, int maxAllies) {
        advanceTo(nowMillis);
        Pair pair = new Pair(a, b);
        Transition existing = pendingTransitions.get(pair);
        if (existing != null && existing.targetAllied()) {
            return ScheduleResult.ALREADY_IN_STATE;
        }
        if (activeAllies.contains(pair)) {
            // Cancel a pending neutral transition
            if (existing != null && !existing.targetAllied()) {
                pendingTransitions.remove(pair);
                return ScheduleResult.SCHEDULED;
            }
            return ScheduleResult.ALREADY_IN_STATE;
        }
        if (countAlliesAndPending(a, nowMillis) >= maxAllies || countAlliesAndPending(b, nowMillis) >= maxAllies) {
            return ScheduleResult.LIMIT_REACHED;
        }
        long effectiveAt = nowMillis + Math.max(0L, delayMillis);
        if (delayMillis <= 0L) {
            activeAllies.add(pair);
        } else {
            pendingTransitions.put(pair, new Transition(pair, true, effectiveAt));
        }
        return ScheduleResult.SCHEDULED;
    }

    /**
     * Schedules ending an alliance between a and b after delayMillis.
     * Returns false if not allied (and no pending ally to cancel).
     */
    public boolean scheduleNeutral(UUID a, UUID b, long nowMillis, long delayMillis) {
        advanceTo(nowMillis);
        Pair pair = new Pair(a, b);
        Transition existing = pendingTransitions.get(pair);
        if (existing != null && !existing.targetAllied()) {
            return false;
        }
        if (!activeAllies.contains(pair)) {
            // Cancel a pending ally transition immediately
            if (existing != null && existing.targetAllied()) {
                pendingTransitions.remove(pair);
                return true;
            }
            return false;
        }
        long effectiveAt = nowMillis + Math.max(0L, delayMillis);
        if (delayMillis <= 0L) {
            activeAllies.remove(pair);
        } else {
            pendingTransitions.put(pair, new Transition(pair, false, effectiveAt));
        }
        return true;
    }

    public Set<UUID> getAlliesOf(UUID teamId, long nowMillis) {
        advanceTo(nowMillis);
        Set<UUID> out = new HashSet<>();
        for (Pair p : activeAllies) {
            if (p.contains(teamId)) {
                out.add(p.other(teamId));
            }
        }
        return out;
    }

    public Transition getPendingTransition(UUID a, UUID b) {
        return pendingTransitions.get(new Pair(a, b));
    }

    public void removeTeam(UUID teamId) {
        activeAllies.removeIf(p -> p.contains(teamId));
        pendingTransitions.keySet().removeIf(p -> p.contains(teamId));
    }

    public void clear() {
        activeAllies.clear();
        pendingTransitions.clear();
    }

    public void loadActive(Pair pair) {
        activeAllies.add(pair);
    }

    public void loadPending(Transition transition) {
        pendingTransitions.put(transition.pair(), transition);
    }

    public Set<Pair> snapshotActive() {
        return Collections.unmodifiableSet(new HashSet<>(activeAllies));
    }

    public List<Transition> snapshotPending() {
        return List.copyOf(pendingTransitions.values());
    }
}
