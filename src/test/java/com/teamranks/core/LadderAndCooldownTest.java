package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LadderAndCooldownTest {

    @Test
    void ladderAddDisbandAndCloseGap() {
        Ladder ladder = new Ladder();
        UUID aLeader = UUID.randomUUID();
        UUID bLeader = UUID.randomUUID();
        UUID cLeader = UUID.randomUUID();

        Team a = Team.create("Alpha", aLeader, 100);
        Team b = Team.create("Beta", bLeader, 100);
        Team c = Team.create("Gamma", cLeader, 100);

        ladder.addTeam(a);
        ladder.addTeam(b);
        ladder.addTeam(c);

        assertEquals(1, ladder.getRank(a.getId()));
        assertEquals(2, ladder.getRank(b.getId()));
        assertEquals(3, ladder.getRank(c.getId()));

        ladder.removeTeam(b.getId());
        assertEquals(1, ladder.getRank(a.getId()));
        assertEquals(2, ladder.getRank(c.getId()));
        assertTrue(ladder.getTeamOfPlayer(bLeader).isEmpty());
    }

    @Test
    void teamRespectsMaxRosterSizeAndTransfersLeader() {
        Team team = Team.create("Alpha", UUID.randomUUID(), 100);
        UUID m2 = UUID.randomUUID();
        UUID m3 = UUID.randomUUID();
        assertTrue(team.addMember(m2, 2));
        assertFalse(team.addMember(m3, 2));

        UUID oldLeader = team.getLeaderId();
        assertTrue(team.removeMember(oldLeader));
        assertEquals(m2, team.getLeaderId());
        assertEquals(1, team.getRosterSize());
    }

    @Test
    void cooldownExpiresAfterDuration() {
        CooldownTracker tracker = new CooldownTracker();
        UUID p = UUID.randomUUID();
        tracker.setCooldown(p, 1000L, 5000L);

        assertTrue(tracker.isOnCooldown(p, 5999L));
        assertEquals(1L, tracker.getRemainingMillis(p, 5999L));
        assertFalse(tracker.isOnCooldown(p, 6000L));
        assertEquals(0L, tracker.getRemainingMillis(p, 6000L));
    }
}
