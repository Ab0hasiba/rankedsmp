package com.teamranks.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks pending teleport warm-ups (home/warp). Pure Java with no Bukkit imports.
 */
public final class TeleportWarmupTracker {

    public record PendingTeleport(UUID playerId, TeamLocation destination, long executeAtMillis, String label) {
    }

    private final Map<UUID, PendingTeleport> pending = new HashMap<>();

    public void start(UUID playerId, TeamLocation destination, long nowMillis, long warmupMillis, String label) {
        pending.put(playerId, new PendingTeleport(playerId, destination, nowMillis + Math.max(0L, warmupMillis), label));
    }

    public boolean hasPending(UUID playerId) {
        return pending.containsKey(playerId);
    }

    public boolean cancel(UUID playerId) {
        return pending.remove(playerId) != null;
    }

    public List<PendingTeleport> popReady(long nowMillis) {
        if (pending.isEmpty()) {
            return List.of();
        }
        List<PendingTeleport> ready = new ArrayList<>();
        pending.entrySet().removeIf(entry -> {
            if (entry.getValue().executeAtMillis() <= nowMillis) {
                ready.add(entry.getValue());
                return true;
            }
            return false;
        });
        return ready;
    }

    public void clear() {
        pending.clear();
    }
}
