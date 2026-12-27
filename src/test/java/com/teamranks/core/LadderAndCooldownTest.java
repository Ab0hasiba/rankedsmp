package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.Random;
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
    void ladderMoveToRankAndShuffleWork() {
        Ladder ladder = new Ladder();
        Team a = Team.create("Alpha", UUID.randomUUID(), 100);
        Team b = Team.create("Beta", UUID.randomUUID(), 100);
        Team c = Team.create("Gamma", UUID.randomUUID(), 100);
        ladder.addTeam(a);
        ladder.addTeam(b);
        ladder.addTeam(c);

        assertTrue(ladder.moveToRank(c.getId(), 1));
        assertEquals(1, ladder.getRank(c.getId()));
        assertEquals(2, ladder.getRank(a.getId()));
        assertEquals(3, ladder.getRank(b.getId()));

        ladder.shuffle(new Random(42L), null);
        assertEquals(3, ladder.size());
        assertTrue(ladder.getRank(a.getId()) >= 1 && ladder.getRank(a.getId()) <= 3);
        assertTrue(ladder.getRank(b.getId()) >= 1 && ladder.getRank(b.getId()) <= 3);
        assertTrue(ladder.getRank(c.getId()) >= 1 && ladder.getRank(c.getId()) <= 3);
    }

    @Test
    void teamRespectsMaxRosterSizeAndTransfersOwnerToAdminFirst() {
        Team team = Team.create("Alpha", UUID.randomUUID(), 100);
        UUID m2 = UUID.randomUUID();
        UUID m3 = UUID.randomUUID();
        UUID m4 = UUID.randomUUID();
        assertTrue(team.addMember(m2, 3));
        assertTrue(team.addMember(m3, 3));
        assertFalse(team.addMember(m4, 3));

        team.setRole(m3, TeamRole.ADMIN);
        UUID oldOwner = team.getOwnerId();
        assertTrue(team.removeMember(oldOwner));
        assertEquals(m3, team.getOwnerId());
        assertEquals(TeamRole.OWNER, team.getRole(m3));
        assertEquals(2, team.getRosterSize());
    }

    @Test
    void roleHierarchyAllowsManagingOnlyLowerRoles() {
        assertTrue(TeamRole.OWNER.canKick(TeamRole.ADMIN));
        assertTrue(TeamRole.OWNER.canKick(TeamRole.MEMBER));
        assertFalse(TeamRole.OWNER.canKick(TeamRole.OWNER));

        assertTrue(TeamRole.ADMIN.canKick(TeamRole.MEMBER));
        assertFalse(TeamRole.ADMIN.canKick(TeamRole.ADMIN));
        assertFalse(TeamRole.ADMIN.canKick(TeamRole.OWNER));

        assertFalse(TeamRole.MEMBER.canKick(TeamRole.MEMBER));
        assertTrue(TeamRole.OWNER.canPromoteTo(TeamRole.MEMBER, TeamRole.ADMIN));
        assertFalse(TeamRole.ADMIN.canPromoteTo(TeamRole.MEMBER, TeamRole.ADMIN));
        assertTrue(TeamRole.OWNER.canDemoteFrom(TeamRole.ADMIN));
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

    @Test
    void tabListOrderSortsHigherRanksFirstAndUnrankedLast() {
        assertTrue(Ladder.tabListOrder(1) > Ladder.tabListOrder(2));
        assertTrue(Ladder.tabListOrder(2) > Ladder.tabListOrder(10));
        assertTrue(Ladder.tabListOrder(10) > Ladder.tabListOrder(0));
        assertEquals(0, Ladder.tabListOrder(0));
        assertEquals(0, Ladder.tabListOrder(-1));
        assertEquals(1, Ladder.tabListOrder(99999));
    }
}
