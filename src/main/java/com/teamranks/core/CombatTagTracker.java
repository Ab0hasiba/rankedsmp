package com.teamranks.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks active combat tags: victimUuid -> (lastEnemyAttackerUuid, expiresAtMillis).
 * Pure Java with no Bukkit imports.
 */
public final class CombatTagTracker {

    public record Tag(UUID attackerId, long expiresAtMillis) {
    }

    private final Map<UUID, Tag> tags = new HashMap<>();

    public void tag(UUID victimId, UUID attackerId, long nowMillis, long durationMillis) {
        if (victimId == null || attackerId == null || victimId.equals(attackerId)) {
            return;
        }
        tags.put(victimId, new Tag(attackerId, nowMillis + Math.max(0L, durationMillis)));
    }

    public UUID getAttacker(UUID victimId, long nowMillis) {
        Tag tag = tags.get(victimId);
        if (tag == null) {
            return null;
        }
        if (nowMillis >= tag.expiresAtMillis()) {
            tags.remove(victimId);
            return null;
        }
        return tag.attackerId();
    }

    public boolean isTagged(UUID victimId, long nowMillis) {
        return getAttacker(victimId, nowMillis) != null;
    }

    public long getRemainingMillis(UUID victimId, long nowMillis) {
        Tag tag = tags.get(victimId);
        if (tag == null) {
            return 0L;
        }
        long rem = tag.expiresAtMillis() - nowMillis;
        if (rem <= 0L) {
            tags.remove(victimId);
            return 0L;
        }
        return rem;
    }

    public void clear(UUID victimId) {
        tags.remove(victimId);
    }

    public void clearAll() {
        tags.clear();
    }
}
