package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ChestAndTeleportTest {

    @Test
    void chestPosRoundTripSerializationHandlesWorldNamesWithCommas() {
        ChestPos pos = new ChestPos("world,nether", -12, 64, 300);
        String raw = pos.serialize();
        assertEquals(pos, ChestPos.parse(raw));
        assertNull(ChestPos.parse("bad"));
    }

    @Test
    void teleportWarmupCompletesOrCancelsCleanly() {
        TeleportWarmupTracker tracker = new TeleportWarmupTracker();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        TeamLocation dest = new TeamLocation("world", 10, 64, 10, 0f, 0f);

        tracker.start(p1, dest, 1000L, 5000L, "home");
        tracker.start(p2, dest, 1000L, 5000L, "warp base");

        assertTrue(tracker.cancel(p2));
        assertFalse(tracker.hasPending(p2));

        assertTrue(tracker.popReady(5999L).isEmpty());
        var ready = tracker.popReady(6000L);
        assertEquals(1, ready.size());
        assertEquals(p1, ready.get(0).playerId());
    }
}
