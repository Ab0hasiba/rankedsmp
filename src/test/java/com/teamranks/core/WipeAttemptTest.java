package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WipeAttemptTest {

    @Test
    void requiresAtLeastHalfDefendingRosterOnline() {
        assertFalse(WipeAttempt.canOpen(0, 4, 0.5));
        assertFalse(WipeAttempt.canOpen(1, 4, 0.5));
        assertTrue(WipeAttempt.canOpen(2, 4, 0.5));
        assertFalse(WipeAttempt.canOpen(2, 5, 0.5));
        assertTrue(WipeAttempt.canOpen(3, 5, 0.5));
    }

    @Test
    void successIgnoresRepeatDeathOfSameMember() {
        UUID d1 = UUID.randomUUID();
        UUID d2 = UUID.randomUUID();
        WipeAttempt attempt = new WipeAttempt(UUID.randomUUID(), UUID.randomUUID(), Set.of(d1, d2), 600_000L);

        assertTrue(attempt.recordDeath(d1, 10_000L));
        assertFalse(attempt.recordDeath(d1, 20_000L)); // repeat death ignored
        assertFalse(attempt.isComplete());

        assertTrue(attempt.recordDeath(d2, 30_000L));
        assertTrue(attempt.isComplete());
    }

    @Test
    void timeoutRejectsDeathsAfterDeadline() {
        UUID d1 = UUID.randomUUID();
        WipeAttempt attempt = new WipeAttempt(UUID.randomUUID(), UUID.randomUUID(), Set.of(d1), 600_000L);

        assertFalse(attempt.recordDeath(d1, 600_000L));
        assertTrue(attempt.isExpired(600_000L));
        assertFalse(attempt.isComplete());
    }
}
