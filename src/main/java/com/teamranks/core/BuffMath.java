package com.teamranks.core;

import java.util.List;

/**
 * Pure-Java buff formulas for TeamRanks. No Bukkit imports.
 */
public final class BuffMath {

    private BuffMath() {
    }

    /**
     * strength = max(0, 1 - (rank - 1) / divisor). Rank 1 = 1.00, rank 20 = 0.05 (for divisor = 20).
     */
    public static double strength(int rank, double divisor) {
        if (rank <= 0) {
            return 0.0;
        }
        return Math.max(0.0, 1.0 - (rank - 1) / divisor);
    }

    /**
     * sizeFactor = 1 / (1 + penalty * (rosterSize - 1)). Roster counts all members (online or offline).
     */
    public static double sizeFactor(int rosterSize, double penalty) {
        int clamped = Math.max(1, rosterSize);
        return 1.0 / (1.0 + penalty * (clamped - 1));
    }

    /**
     * Max health in hearts, rounded to the nearest half heart.
     */
    public static double maxHearts(int rank, int rosterSize, double divisor, double penalty, double baseHearts, double bonusHearts) {
        if (rank <= 0 || rosterSize <= 0) {
            return baseHearts;
        }
        double raw = baseHearts + bonusHearts * strength(rank, divisor) * sizeFactor(rosterSize, penalty);
        return Math.round(raw * 2.0) / 2.0;
    }

    /**
     * Potion duration multiplier: 1 + potionBonus * strength * sizeFactor.
     */
    public static double potionMultiplier(int rank, int rosterSize, double divisor, double penalty, double potionBonus) {
        if (rank <= 0 || rosterSize <= 0) {
            return 1.0;
        }
        return 1.0 + potionBonus * strength(rank, divisor) * sizeFactor(rosterSize, penalty);
    }

    /**
     * XP multiplier: 1 + xpBonus * strength * sizeFactor.
     */
    public static double xpMultiplier(int rank, int rosterSize, double divisor, double penalty, double xpBonus) {
        if (rank <= 0 || rosterSize <= 0) {
            return 1.0;
        }
        return 1.0 + xpBonus * strength(rank, divisor) * sizeFactor(rosterSize, penalty);
    }

    /**
     * Extra storage slots: baseSlots[rank - 1] * sizeFactor, rounded to the nearest row of 9.
     * Ranks beyond the configured list (default > 10) get 0.
     */
    public static int extraSlots(int rank, int rosterSize, double penalty, List<Integer> baseSlotsByRank) {
        if (rank <= 0 || rosterSize <= 0 || rank > baseSlotsByRank.size()) {
            return 0;
        }
        int base = Math.max(0, baseSlotsByRank.get(rank - 1));
        if (base == 0) {
            return 0;
        }
        double scaled = base * sizeFactor(rosterSize, penalty);
        return (int) (Math.round(scaled / 9.0) * 9);
    }
}
