package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PointsMathTest {

    private static final long THIRTY_MIN_MS = 1_800_000L;
    private static final List<Double> FACTORS = List.of(1.0, 0.5, 0.0);

    @Test
    void killAmountsAtGaps1And3And10InBothDirections() {
        // Lower kills higher: 10 + 2 * gap
        assertEquals(12, PointsMath.baseAmount(2, 1, 10, 2, 10, 2, 5));
        assertEquals(16, PointsMath.baseAmount(4, 1, 10, 2, 10, 2, 5));
        assertEquals(30, PointsMath.baseAmount(11, 1, 10, 2, 10, 2, 5));

        // Higher kills lower: max(5, 10 - 2 * gap)
        assertEquals(8, PointsMath.baseAmount(1, 2, 10, 2, 10, 2, 5));
        assertEquals(5, PointsMath.baseAmount(1, 4, 10, 2, 10, 2, 5));
        assertEquals(5, PointsMath.baseAmount(1, 11, 10, 2, 10, 2, 5));
    }

    @Test
    void repeatFactorApplies100Then50Then0AndResetsAfter30Minutes() {
        RepeatKillTracker tracker = new RepeatKillTracker();
        UUID team = UUID.randomUUID();
        UUID victim = UUID.randomUUID();
        long t0 = 10_000L;

        assertEquals(1.0, tracker.recordKillAndGetFactor(team, victim, t0, THIRTY_MIN_MS, FACTORS));
        assertEquals(0.5, tracker.recordKillAndGetFactor(team, victim, t0 + 60_000L, THIRTY_MIN_MS, FACTORS));
        assertEquals(0.0, tracker.recordKillAndGetFactor(team, victim, t0 + 120_000L, THIRTY_MIN_MS, FACTORS));
        assertEquals(0.0, tracker.recordKillAndGetFactor(team, victim, t0 + 180_000L, THIRTY_MIN_MS, FACTORS));

        // Still within 30m of first kill
        assertEquals(0.0, tracker.recordKillAndGetFactor(team, victim, t0 + THIRTY_MIN_MS - 1L, THIRTY_MIN_MS, FACTORS));
        // After 30m from first kill -> resets to 100%
        assertEquals(1.0, tracker.recordKillAndGetFactor(team, victim, t0 + THIRTY_MIN_MS, THIRTY_MIN_MS, FACTORS));
    }

    @Test
    void victimWith0Or3Or5PointsNeverDropsBelowZero() {
        // Victim with 0 points
        assertEquals(new PointsMath.KillOutcome(0, 0), PointsMath.calculateEnemyKill(0, 12, 1.0, 5));
        assertEquals(new PointsMath.KillOutcome(0, 0), PointsMath.calculateEnvironmentDeath(0, 5));

        // Victim with 3 points
        assertEquals(new PointsMath.KillOutcome(3, 3), PointsMath.calculateEnemyKill(3, 12, 1.0, 5));
        assertEquals(new PointsMath.KillOutcome(0, 3), PointsMath.calculateEnemyKill(3, 12, 0.0, 5));
        assertEquals(new PointsMath.KillOutcome(0, 3), PointsMath.calculateEnvironmentDeath(3, 5));

        // Victim with 5 points
        assertEquals(new PointsMath.KillOutcome(5, 5), PointsMath.calculateEnemyKill(5, 12, 1.0, 5));
        assertEquals(new PointsMath.KillOutcome(0, 5), PointsMath.calculateEnemyKill(5, 12, 0.0, 5));
        assertEquals(new PointsMath.KillOutcome(0, 5), PointsMath.calculateEnvironmentDeath(5, 5));
    }

    @Test
    void repeatKillFloorsDownAndStillChargesMinVictimLoss() {
        // base 15 * 0.5 = 7.5 -> floor 7
        assertEquals(new PointsMath.KillOutcome(7, 7), PointsMath.calculateEnemyKill(100, 15, 0.5, 5));
        // base 12 * 0.0 = 0 -> killer gets 0, victim still loses 5
        assertEquals(new PointsMath.KillOutcome(0, 5), PointsMath.calculateEnemyKill(100, 12, 0.0, 5));
    }
}
