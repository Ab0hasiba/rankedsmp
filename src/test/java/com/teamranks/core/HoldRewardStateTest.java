package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HoldRewardStateTest {

    private static final long DAY_MS = 86_400_000L;

    @Test
    void paysOnceExcludesLateJoinersAndLeavers() {
        UUID teamId = UUID.randomUUID();
        UUID m1 = UUID.randomUUID();
        UUID m2 = UUID.randomUUID();
        UUID lateJoiner = UUID.randomUUID();

        HoldRewardState state = HoldRewardState.start(teamId, 1, Set.of(m1, m2), 0L, DAY_MS);
        assertFalse(state.isReadyToPay(DAY_MS - 1L));
        assertTrue(state.isReadyToPay(DAY_MS));

        // m2 left, lateJoiner joined before payout -> only m1 gets paid
        Set<UUID> recipients = state.markPaidAndResolveRecipients(Set.of(m1, lateJoiner));
        assertEquals(Set.of(m1), recipients);

        // Second payout attempt must yield empty set (once-only)
        assertTrue(state.markPaidAndResolveRecipients(Set.of(m1, lateJoiner)).isEmpty());
        assertFalse(state.isReadyToPay(DAY_MS + 10_000L));
    }

    @Test
    void rankChangeRestartsTimerAndPausePreservesRemainingTime() {
        UUID teamId = UUID.randomUUID();
        UUID m1 = UUID.randomUUID();
        HoldRewardState state = HoldRewardState.start(teamId, 1, Set.of(m1), 0L, DAY_MS);

        state.pause(10_000L);
        assertTrue(state.isPaused());
        assertEquals(DAY_MS - 10_000L, state.getRemainingMillis(50_000L));

        state.resume(50_000L);
        assertFalse(state.isPaused());
        assertEquals(50_000L + (DAY_MS - 10_000L), state.getEndsAtMillis());

        // Simulating a rank change creates a fresh 24h timer
        HoldRewardState restarted = HoldRewardState.start(teamId, 2, Set.of(m1), 60_000L, DAY_MS);
        assertEquals(60_000L + DAY_MS, restarted.getEndsAtMillis());
    }

    @Test
    void scaledAmountRoundsDownWithMinimumOfOne() {
        assertEquals(16, HoldRewardMath.scaledAmount(16, 1, 0.25));
        assertEquals(8, HoldRewardMath.scaledAmount(16, 5, 0.25));
        assertEquals(1, HoldRewardMath.scaledAmount(1, 5, 0.25));
    }
}
