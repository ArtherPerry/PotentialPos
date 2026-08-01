package com.potential.pos.money;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CashRoundingTest {

    @Test
    public void none_isIdentity() {
        assertEquals(1234, CashRounding.round(1234, RoundingMode.NONE));
        assertEquals(0, CashRounding.round(0, RoundingMode.NONE));
        assertEquals(-1234, CashRounding.round(-1234, RoundingMode.NONE));
    }

    @Test
    public void nearest50_roundsToNearest() {
        assertEquals(1200, CashRounding.round(1200, RoundingMode.NEAREST_50));
        assertEquals(1200, CashRounding.round(1210, RoundingMode.NEAREST_50));
        assertEquals(1200, CashRounding.round(1224, RoundingMode.NEAREST_50));
        assertEquals(1250, CashRounding.round(1226, RoundingMode.NEAREST_50));
        assertEquals(1250, CashRounding.round(1249, RoundingMode.NEAREST_50));
        assertEquals(1250, CashRounding.round(1250, RoundingMode.NEAREST_50));
    }

    @Test
    public void nearest50_exactHalfGoesAwayFromZero() {
        assertEquals(1250, CashRounding.round(1225, RoundingMode.NEAREST_50));
    }

    @Test
    public void nearest100_roundsToNearest() {
        assertEquals(1200, CashRounding.round(1249, RoundingMode.NEAREST_100));
        assertEquals(1300, CashRounding.round(1250, RoundingMode.NEAREST_100));
        assertEquals(1300, CashRounding.round(1251, RoundingMode.NEAREST_100));
        assertEquals(1300, CashRounding.round(1300, RoundingMode.NEAREST_100));
    }

    @Test
    public void up50_alwaysRoundsUp() {
        assertEquals(1200, CashRounding.round(1200, RoundingMode.UP_50));
        assertEquals(1250, CashRounding.round(1201, RoundingMode.UP_50));
        assertEquals(1250, CashRounding.round(1249, RoundingMode.UP_50));
    }

    @Test
    public void up100_alwaysRoundsUp() {
        assertEquals(1200, CashRounding.round(1200, RoundingMode.UP_100));
        assertEquals(1300, CashRounding.round(1201, RoundingMode.UP_100));
        assertEquals(1300, CashRounding.round(1299, RoundingMode.UP_100));
    }

    @Test
    public void zeroIsUnchangedInEveryMode() {
        for (RoundingMode mode : RoundingMode.values()) {
            assertEquals("mode " + mode, 0, CashRounding.round(0, mode));
        }
    }

    /**
     * The critical property. A return must refund exactly what the sale
     * charged, so rounding magnitude must be symmetric about zero.
     */
    @Test
    public void roundingIsSymmetricAboutZero() {
        for (RoundingMode mode : RoundingMode.values()) {
            for (long amount = 0; amount <= 5000; amount++) {
                assertEquals(
                        "mode " + mode + " amount " + amount,
                        CashRounding.round(amount, mode),
                        -CashRounding.round(-amount, mode));
            }
        }
    }

    @Test
    public void roundedResultIsAlwaysAMultipleOfTheStep() {
        for (long amount = 0; amount <= 5000; amount++) {
            assertEquals(0, CashRounding.round(amount, RoundingMode.NEAREST_50) % 50);
            assertEquals(0, CashRounding.round(amount, RoundingMode.NEAREST_100) % 100);
            assertEquals(0, CashRounding.round(amount, RoundingMode.UP_50) % 50);
            assertEquals(0, CashRounding.round(amount, RoundingMode.UP_100) % 100);
        }
    }

    @Test
    public void adjustmentIsTheDifference() {
        assertEquals(25, CashRounding.adjustment(1225, RoundingMode.NEAREST_50));
        assertEquals(-10, CashRounding.adjustment(1210, RoundingMode.NEAREST_50));
        assertEquals(0, CashRounding.adjustment(1200, RoundingMode.NEAREST_50));
        assertEquals(49, CashRounding.adjustment(1201, RoundingMode.UP_50));
    }

    @Test
    public void adjustmentNeverExceedsTheStep() {
        for (long amount = 0; amount <= 5000; amount++) {
            assertTrue(Math.abs(CashRounding.adjustment(amount, RoundingMode.NEAREST_50)) < 50);
            assertTrue(Math.abs(CashRounding.adjustment(amount, RoundingMode.UP_100)) < 100);
        }
    }
}