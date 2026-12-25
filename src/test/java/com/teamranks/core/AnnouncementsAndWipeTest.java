package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AnnouncementsAndWipeTest {

    private static final long TEN_MIN_MS = 600_000L;
    private static final long ONE_MIN_MS = 60_000L;

    @Test
    void pointsWipeRequiresAtLeast2OnlineAnd10MinWindow() {
        PointsWipeTracker tracker = new PointsWipeTracker();
        UUID atk = UUID.randomUUID();
        UUID def = UUID.randomUUID();
        UUID d1 = UUID.randomUUID();
        UUID d2 = UUID.randomUUID();
        long t0 = 1_000L;

        // Only 1 online -> never triggers wipe announcement
        assertFalse(tracker.recordKill(atk, def, d1, Set.of(d1), 2, t0, TEN_MIN_MS));

        // 2 online -> first kill doesn't complete, repeat kill of d1 doesn't complete, d2 completes!
        assertFalse(tracker.recordKill(atk, def, d1, Set.of(d1, d2), 2, t0, TEN_MIN_MS));
        assertFalse(tracker.recordKill(atk, def, d1, Set.of(d1, d2), 2, t0 + 10_000L, TEN_MIN_MS));
        assertTrue(tracker.recordKill(atk, def, d2, Set.of(d1, d2), 2, t0 + TEN_MIN_MS - 1L, TEN_MIN_MS));

        // After 10 minutes window expires and resets
        assertFalse(tracker.recordKill(atk, def, d1, Set.of(d1, d2), 2, t0 + TEN_MIN_MS, TEN_MIN_MS));
        assertFalse(tracker.recordKill(atk, def, d2, Set.of(d1, d2), 2, t0 + 2 * TEN_MIN_MS, TEN_MIN_MS));
    }

    @Test
    void rankChangeAnnouncerBatchesSkipsUnchangedAndTruncatesAbove10() {
        RankChangeAnnouncer announcer = new RankChangeAnnouncer();
        Map<UUID, Integer> baseline = new HashMap<>();
        Map<UUID, Integer> swapped = new HashMap<>();
        UUID[] ids = new UUID[12];
        for (int i = 0; i < 12; i++) {
            ids[i] = UUID.randomUUID();
            baseline.put(ids[i], i + 1);
            swapped.put(ids[i], i + 1);
        }
        // Swap all 12 in pairs so every team moves
        for (int i = 0; i < 12; i += 2) {
            swapped.put(ids[i], i + 2);
            swapped.put(ids[i + 1], i + 1);
        }

        long t0 = 100_000L;
        announcer.resetBaseline(baseline, t0);

        // Throttled within 60 seconds
        assertFalse(announcer.flushIfReady(swapped, t0 + ONE_MIN_MS - 1L, ONE_MIN_MS, 10).hasChanges());

        // Ready at 60s -> lists 10 and truncates 2
        var batch = announcer.flushIfReady(swapped, t0 + ONE_MIN_MS, ONE_MIN_MS, 10);
        assertEquals(10, batch.visible().size());
        assertEquals(2, batch.truncatedCount());
        assertTrue(batch.isTruncated());

        // First visible entry moved to rank 1 (promoted from 2)
        var first = batch.visible().get(0);
        assertEquals(1, first.newRank());
        assertEquals(2, first.oldRank());
        assertTrue(first.isPromoted());

        // Returning to same ranks after baseline skips unchanged teams
        assertFalse(announcer.flushIfReady(swapped, t0 + 2 * ONE_MIN_MS, ONE_MIN_MS, 10).hasChanges());
    }

    @Test
    void rankChangeSkipsTeamThatReturnedToStartingRank() {
        RankChangeAnnouncer announcer = new RankChangeAnnouncer();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        long t0 = 1_000L;

        announcer.resetBaseline(Map.of(a, 1, b, 2), t0);
        // Team moved during interval but ended back where it started
        var batch = announcer.flushIfReady(Map.of(a, 1, b, 2), t0 + ONE_MIN_MS, ONE_MIN_MS, 10);
        assertFalse(batch.hasChanges());
    }
}
