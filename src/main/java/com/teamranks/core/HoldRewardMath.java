package com.teamranks.core;

/**
 * Pure-Java scaling math for hold rewards. No Bukkit imports.
 */
public final class HoldRewardMath {

    private HoldRewardMath() {
    }

    /**
     * Multiplies item amount by team's sizeFactor, rounded down, minimum 1.
     */
    public static int scaledAmount(int baseAmount, int rosterSize, double rosterPenalty) {
        if (baseAmount <= 0) {
            return 0;
        }
        double factor = BuffMath.sizeFactor(rosterSize, rosterPenalty);
        return Math.max(1, (int) Math.floor(baseAmount * factor));
    }
}
