package com.teamranks.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Carries fractional XP amounts across PlayerExpChangeEvent calls.
 * Positive amounts only. Pure Java with no Bukkit imports.
 */
public final class XpFractionCarry {

    private final Map<UUID, Double> remainders = new HashMap<>();

    public int apply(UUID playerId, int baseXp, double multiplier) {
        if (baseXp <= 0) {
            return baseXp;
        }
        double carry = remainders.getOrDefault(playerId, 0.0);
        double total = baseXp * Math.max(0.0, multiplier) + carry;
        int whole = (int) Math.floor(total);
        remainders.put(playerId, total - whole);
        return whole;
    }

    public void clear(UUID playerId) {
        remainders.remove(playerId);
    }

    public void clearAll() {
        remainders.clear();
    }
}
