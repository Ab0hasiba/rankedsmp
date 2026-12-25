package com.teamranks.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuffMathTest {

    private static final List<Integer> DEFAULT_SLOTS = List.of(54, 54, 54, 45, 45, 36, 27, 27, 18, 18);

    @Test
    void rank1HeartsMatchSpecForRosterSizes1Through5() {
        assertEquals(20.0, BuffMath.maxHearts(1, 1, 20.0, 0.25, 10.0, 10.0), 1e-9);
        assertEquals(18.0, BuffMath.maxHearts(1, 2, 20.0, 0.25, 10.0, 10.0), 1e-9);
        assertEquals(16.5, BuffMath.maxHearts(1, 3, 20.0, 0.25, 10.0, 10.0), 1e-9);
        assertEquals(15.5, BuffMath.maxHearts(1, 4, 20.0, 0.25, 10.0, 10.0), 1e-9);
        assertEquals(15.0, BuffMath.maxHearts(1, 5, 20.0, 0.25, 10.0, 10.0), 1e-9);
    }

    @Test
    void strengthMatchesRank1AndRank20AndClampsAbove20() {
        assertEquals(1.00, BuffMath.strength(1, 20.0), 1e-9);
        assertEquals(0.05, BuffMath.strength(20, 20.0), 1e-9);
        assertEquals(0.00, BuffMath.strength(21, 20.0), 1e-9);
        assertEquals(0.00, BuffMath.strength(0, 20.0), 1e-9);
    }

    @Test
    void extraSlotsScaleToNearestRowOf9AndRankAbove10GetsNone() {
        assertEquals(54, BuffMath.extraSlots(1, 1, 0.25, DEFAULT_SLOTS));
        assertEquals(27, BuffMath.extraSlots(1, 5, 0.25, DEFAULT_SLOTS)); // 54 * 0.5 = 27
        assertEquals(0, BuffMath.extraSlots(11, 1, 0.25, DEFAULT_SLOTS));
    }

    @Test
    void xpFractionCarryAccumulatesAcrossEvents() {
        XpFractionCarry carry = new XpFractionCarry();
        UUID p = UUID.randomUUID();
        assertEquals(1, carry.apply(p, 1, 1.5));
        assertEquals(2, carry.apply(p, 1, 1.5));
        assertEquals(0, carry.apply(p, 0, 2.0));
        assertEquals(-1, carry.apply(p, -1, 2.0));
    }
}
