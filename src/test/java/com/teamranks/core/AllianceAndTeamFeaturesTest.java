package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AllianceAndTeamFeaturesTest {

    private static final long DAY_MS = 86_400_000L;

    @Test
    void allianceFormationAndBreakRespect24HourDelay() {
        AllianceState state = new AllianceState();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        long t0 = 1_000_000L;

        assertTrue(state.scheduleAlly(a, b, t0, DAY_MS));
        assertFalse(state.areAllied(a, b, t0));
        assertFalse(state.areAllied(a, b, t0 + DAY_MS - 1L));
        assertTrue(state.areAllied(a, b, t0 + DAY_MS));

        // Ending the alliance also takes 24 hours
        long t1 = t0 + DAY_MS;
        assertTrue(state.scheduleNeutral(b, a, t1, DAY_MS));
        assertTrue(state.areAllied(a, b, t1 + DAY_MS - 1L));
        assertFalse(state.areAllied(a, b, t1 + DAY_MS));
    }

    @Test
    void neutralCancelsPendingAllyAndRemoveTeamClearsAlliances() {
        AllianceState state = new AllianceState();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        long t0 = 5_000L;

        assertTrue(state.scheduleAlly(a, b, t0, DAY_MS));
        assertTrue(state.scheduleNeutral(a, b, t0 + 1_000L, DAY_MS));
        assertFalse(state.areAllied(a, b, t0 + DAY_MS + 10_000L));

        assertTrue(state.scheduleAlly(a, b, t0, 0L));
        assertTrue(state.areAllied(a, b, t0));
        state.removeTeam(a);
        assertFalse(state.areAllied(a, b, t0));
    }

    @Test
    void maxAlliesLimitCountsActiveAndPendingAllies() {
        AllianceState state = new AllianceState();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        long t0 = 10_000L;

        assertEquals(AllianceState.ScheduleResult.SCHEDULED, state.scheduleAlly(a, b, t0, DAY_MS, 1));
        assertEquals(1, state.countAlliesAndPending(a, t0));
        assertEquals(1, state.countAlliesAndPending(b, t0));
        assertEquals(AllianceState.ScheduleResult.LIMIT_REACHED, state.scheduleAlly(a, c, t0 + 1000L, DAY_MS, 1));
        assertEquals(AllianceState.ScheduleResult.LIMIT_REACHED, state.scheduleAlly(c, b, t0 + 1000L, DAY_MS, 1));

        // After 24h, active ally still blocks adding a second ally
        assertEquals(AllianceState.ScheduleResult.LIMIT_REACHED, state.scheduleAlly(a, c, t0 + DAY_MS, DAY_MS, 1));
    }

    @Test
    void teamBanIdentityAndOwnerTransferWork() {
        UUID owner = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        UUID banned = UUID.randomUUID();
        Team team = Team.create("Alpha", owner, 100);
        team.addMember(admin, 5);
        team.setRole(admin, TeamRole.ADMIN);

        team.setDescription("Competitive squad");
        team.setTag("ALP");
        team.setColor("aqua");
        team.setOpen(true);
        team.setPvpEnabled(true);
        team.setTitle(admin, "Strategist");
        team.ban(banned);

        assertEquals("Competitive squad", team.getDescription());
        assertEquals("ALP", team.getTag());
        assertEquals("aqua", team.getColor());
        assertTrue(team.isOpen());
        assertTrue(team.isPvpEnabled());
        assertEquals("Strategist", team.getTitle(admin));
        assertTrue(team.isBanned(banned));
        assertTrue(team.unban(banned));
        assertFalse(team.isBanned(banned));

        team.setOwnerId(admin);
        assertEquals(admin, team.getOwnerId());
        assertEquals(TeamRole.OWNER, team.getRole(admin));
        assertEquals(TeamRole.ADMIN, team.getRole(owner));
    }
}
