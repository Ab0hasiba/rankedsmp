package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HazardCreditTrackerTest {

    private static final long FIVE_MIN_MS = 300_000L;

    @Test
    void ownerCarriedByFlowAndExpiresAfter5Minutes() {
        HazardCreditTracker tracker = new HazardCreditTracker();
        UUID owner = UUID.randomUUID();
        ChestPos source = new ChestPos("world", 10, 64, 10);
        ChestPos flowed = new ChestPos("world", 11, 64, 10);
        long t0 = 1_000L;

        tracker.recordBlock(source, owner, t0, FIVE_MIN_MS);
        assertTrue(tracker.propagate(source, flowed, t0 + 10_000L));
        assertEquals(owner, tracker.getBlockOwner(flowed, t0 + FIVE_MIN_MS - 1L));
        assertNull(tracker.getBlockOwner(flowed, t0 + FIVE_MIN_MS));
        assertNull(tracker.getBlockOwner(source, t0 + FIVE_MIN_MS));
    }

    @Test
    void selfAndTeammateHazardsAreIgnored() {
        UUID owner = UUID.randomUUID();
        UUID teammate = UUID.randomUUID();
        UUID enemy = UUID.randomUUID();
        Team team = Team.create("Alpha", owner, 100);
        team.addMember(teammate, 5);

        assertFalse(HazardCreditTracker.shouldTagVictim(owner, owner, team));
        assertFalse(HazardCreditTracker.shouldTagVictim(teammate, owner, team));
        assertTrue(HazardCreditTracker.shouldTagVictim(enemy, owner, null));
    }

    @Test
    void combatTagExpiresAndRefreshesToLastEnemy() {
        CombatTagTracker tags = new CombatTagTracker();
        UUID victim = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        tags.tag(victim, a, 1000L, 15_000L);
        assertEquals(a, tags.getAttacker(victim, 15_999L));
        tags.tag(victim, b, 10_000L, 15_000L);
        assertEquals(b, tags.getAttacker(victim, 24_999L));
        assertNull(tags.getAttacker(victim, 25_000L));
    }
}
