package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WeaponAbilityStateTest {

    @Test
    void ultimateCooldownScalesWithRosterSize() {
        assertEquals(120_000L, WeaponAbilityState.computeCooldownMillis(120.0, 1, 0.25));
        assertEquals(150_000L, WeaponAbilityState.computeCooldownMillis(120.0, 2, 0.25));
        assertEquals(180_000L, WeaponAbilityState.computeCooldownMillis(120.0, 3, 0.25));
        assertEquals(210_000L, WeaponAbilityState.computeCooldownMillis(120.0, 4, 0.25));
        assertEquals(240_000L, WeaponAbilityState.computeCooldownMillis(120.0, 5, 0.25));
    }

    @Test
    void rankAccessGrantsUltimatesToRank1AndPassivesToBoth() {
        assertTrue(WeaponAbilityState.hasUltimateAccess(1, List.of(1)));
        assertFalse(WeaponAbilityState.hasUltimateAccess(2, List.of(1)));
        assertFalse(WeaponAbilityState.hasUltimateAccess(0, List.of(1)));

        assertTrue(WeaponAbilityState.hasPassiveAccess(1, List.of(2, 3), List.of(1)));
        assertTrue(WeaponAbilityState.hasPassiveAccess(2, List.of(2, 3), List.of(1)));
        assertFalse(WeaponAbilityState.hasPassiveAccess(4, List.of(2, 3), List.of(1)));
        assertFalse(WeaponAbilityState.hasPassiveAccess(0, List.of(2, 3), List.of(1)));
    }

    @Test
    void forcedCritNeverStacksWithNaturalCrit() {
        assertEquals(15.0, WeaponAbilityState.applyCritMultiplier(10.0, false, true, 1.5), 1e-9);
        // Natural crit already applied 1.5x -> must NOT multiply again
        assertEquals(15.0, WeaponAbilityState.applyCritMultiplier(15.0, true, true, 1.5), 1e-9);
        assertEquals(10.0, WeaponAbilityState.applyCritMultiplier(10.0, false, false, 1.5), 1e-9);
    }

    @Test
    void swordComboForcesCritAfter3HitsAndResetsAfter3sGap() {
        WeaponAbilityState state = new WeaponAbilityState();
        UUID p = UUID.randomUUID();
        long t0 = 10_000L;

        assertFalse(state.recordSwordHitAndShouldForceCrit(p, t0, 3, 3000L));
        assertFalse(state.recordSwordHitAndShouldForceCrit(p, t0 + 1000L, 3, 3000L));
        assertTrue(state.recordSwordHitAndShouldForceCrit(p, t0 + 2000L, 3, 3000L));
        assertTrue(state.recordSwordHitAndShouldForceCrit(p, t0 + 4999L, 3, 3000L));

        // Gap > 3s breaks combo
        assertFalse(state.recordSwordHitAndShouldForceCrit(p, t0 + 8000L, 3, 3000L));
    }

    @Test
    void axeCritCounterAndBowShotCounterTriggerOnNth() {
        WeaponAbilityState state = new WeaponAbilityState();
        UUID p = UUID.randomUUID();

        for (int i = 0; i < 4; i++) {
            assertFalse(state.recordAxeCritAndShouldStun(p, 5));
        }
        assertTrue(state.recordAxeCritAndShouldStun(p, 5));
        assertFalse(state.recordAxeCritAndShouldStun(p, 5));

        assertFalse(state.recordBowShotAndShouldDebuff(p, 3));
        assertFalse(state.recordBowShotAndShouldDebuff(p, 3));
        assertTrue(state.recordBowShotAndShouldDebuff(p, 3));
    }

    @Test
    void stunAndActiveUltimateExpireAndClearCleanly() {
        WeaponAbilityState state = new WeaponAbilityState();
        UUID p = UUID.randomUUID();

        state.stun(p, 1000L, 1000L);
        assertTrue(state.isStunned(p, 1999L));
        assertFalse(state.isStunned(p, 2000L));

        state.activateUltimate(p, WeaponAbilityState.WeaponType.SHIELD, 1000L, 15_000L);
        assertTrue(state.isUltimateActive(p, WeaponAbilityState.WeaponType.SHIELD, 15_999L));
        assertFalse(state.isUltimateActive(p, WeaponAbilityState.WeaponType.SHIELD, 16_000L));
    }

    @Test
    void teamWeaponChoiceCooldownAndLockingWork() {
        // First pick is always allowed regardless of cooldown/lock
        assertTrue(WeaponAbilityState.canChangeTeamWeapon(null, 0L, 1000L, -1L));
        assertTrue(WeaponAbilityState.canChangeTeamWeapon(null, 0L, 1000L, 86400L));

        // Locked (-1) blocks changes after first pick
        assertFalse(WeaponAbilityState.canChangeTeamWeapon(WeaponAbilityState.WeaponType.SWORD, 1000L, 999_999_999L, -1L));

        // Cooldown 0 allows anytime
        assertTrue(WeaponAbilityState.canChangeTeamWeapon(WeaponAbilityState.WeaponType.SWORD, 1000L, 1001L, 0L));

        // 24h cooldown blocks before elapsed and allows at/after
        long t0 = 5_000L;
        assertFalse(WeaponAbilityState.canChangeTeamWeapon(WeaponAbilityState.WeaponType.AXE, t0, t0 + 86_399_999L, 86400L));
        assertTrue(WeaponAbilityState.canChangeTeamWeapon(WeaponAbilityState.WeaponType.AXE, t0, t0 + 86_400_000L, 86400L));
    }

    @Test
    void teamCopyPreservesChosenWeaponAndTimestamp() {
        Team team = Team.create("Alpha", UUID.randomUUID(), 100);
        team.setChosenWeapon(WeaponAbilityState.WeaponType.TRIDENT);
        team.setWeaponChangedAtMillis(123456L);

        Team copy = team.copy();
        assertEquals(WeaponAbilityState.WeaponType.TRIDENT, copy.getChosenWeapon());
        assertEquals(123456L, copy.getWeaponChangedAtMillis());
    }
}
