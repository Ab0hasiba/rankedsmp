package com.teamranks.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks per-player rejoin cooldown expiration timestamps (epoch millis).
 * Pure Java with no Bukkit imports.
 */
public final class CooldownTracker {

    private final Map<UUID, Long> expiriesMillis = new HashMap<>();

    public void setCooldown(UUID playerId, long nowMillis, long durationMillis) {
        if (durationMillis <= 0) {
            expiriesMillis.remove(playerId);
            return;
        }
        expiriesMillis.put(playerId, nowMillis + durationMillis);
    }

    public void setExpiry(UUID playerId, long expiryMillis) {
        expiriesMillis.put(playerId, expiryMillis);
    }

    public long getRemainingMillis(UUID playerId, long nowMillis) {
        Long expiry = expiriesMillis.get(playerId);
        if (expiry == null) {
            return 0L;
        }
        long remaining = expiry - nowMillis;
        if (remaining <= 0L) {
            expiriesMillis.remove(playerId);
            return 0L;
        }
        return remaining;
    }

    public boolean isOnCooldown(UUID playerId, long nowMillis) {
        return getRemainingMillis(playerId, nowMillis) > 0L;
    }

    public void clear(UUID playerId) {
        expiriesMillis.remove(playerId);
    }

    public void clearAll() {
        expiriesMillis.clear();
    }

    public void pruneExpired(long nowMillis) {
        Iterator<Map.Entry<UUID, Long>> it = expiriesMillis.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() <= nowMillis) {
                it.remove();
            }
        }
    }

    public Map<UUID, Long> snapshot(long nowMillis) {
        pruneExpired(nowMillis);
        return Collections.unmodifiableMap(new HashMap<>(expiriesMillis));
    }
}
