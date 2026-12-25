package com.teamranks.core;

/**
 * Pure-Java Points mode scoring formulas. No Bukkit imports.
 */
public final class PointsMath {

    public record KillOutcome(int killerGain, int victimLoss) {
    }

    private PointsMath() {
    }

    public static int gap(int attackerRank, int victimRank) {
        return Math.abs(attackerRank - victimRank);
    }

    public static int baseAmount(
            int attackerRank,
            int victimRank,
            int lowerKillsHigherBase,
            int lowerKillsHigherPerGap,
            int higherKillsLowerBase,
            int higherKillsLowerPerGap,
            int higherKillsLowerMin
    ) {
        int g = gap(attackerRank, victimRank);
        if (attackerRank > victimRank) {
            // Lower-ranked team (larger rank number) kills higher-ranked team
            return lowerKillsHigherBase + lowerKillsHigherPerGap * g;
        }
        // Higher-ranked team (smaller rank number) kills lower-ranked team
        return Math.max(higherKillsLowerMin, higherKillsLowerBase - higherKillsLowerPerGap * g);
    }

    /**
     * Calculates killer gain and victim loss for an enemy kill:
     *   gain       = min(victimPoints, floor(base * repeatFactor))
     *   victimLoss = min(victimPoints, max(minLoss, gain))
     */
    public static KillOutcome calculateEnemyKill(int victimPoints, int baseAmount, double repeatFactor, int minLoss) {
        int vp = Math.max(0, victimPoints);
        int rawGain = (int) Math.floor(Math.max(0, baseAmount) * Math.max(0.0, repeatFactor));
        int gain = Math.min(vp, Math.max(0, rawGain));
        int loss = Math.min(vp, Math.max(minLoss, gain));
        return new KillOutcome(gain, loss);
    }

    /**
     * Environment, mob, teammate, unranked player, or non-enemy death:
     * victim loses min(victimPoints, envLoss), nobody gains.
     */
    public static KillOutcome calculateEnvironmentDeath(int victimPoints, int envLoss) {
        int vp = Math.max(0, victimPoints);
        int loss = Math.min(vp, Math.max(0, envLoss));
        return new KillOutcome(0, loss);
    }
}
