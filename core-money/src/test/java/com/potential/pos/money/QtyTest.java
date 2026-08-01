package com.potential.pos.money;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class QtyTest {

    @Test
    public void formatsWholeQuantitiesWithoutDecimal() {
        assertEquals("0", Qty.format(0));
        assertEquals("1", Qty.format(1000));
        assertEquals("3", Qty.format(3000));
        assertEquals("24", Qty.format(24000));
    }

    @Test
    public void formatsFractionalQuantities() {
        assertEquals("0.75", Qty.format(750));
        assertEquals("1.5", Qty.format(1500));
        assertEquals("2.25", Qty.format(2250));
    }

    @Test
    public void parsesWholeAndFractional() {
        assertEquals(3000, Qty.parse("3"));
        assertEquals(750, Qty.parse("0.75"));
        assertEquals(1500, Qty.parse("1.5"));
        assertEquals(1500, Qty.parse(" 1.5 "));
    }

    @Test
    public void formatAndParseRoundTrip() {
        long[] samples = {0, 1, 750, 1000, 1500, 3000, 24000};
        for (long milli : samples) {
            assertEquals("milli " + milli, milli, Qty.parse(Qty.format(milli)));
        }
    }

    @Test
    public void fromWholeScales() {
        assertEquals(1000, Qty.fromWhole(1));
        assertEquals(12000, Qty.fromWhole(12));
        assertEquals(0, Qty.fromWhole(0));
    }

    @Test
    public void lineTotalForWholeUnits() {
        assertEquals(4500, Qty.lineTotal(Qty.fromWhole(3), 1500));
        assertEquals(0, Qty.lineTotal(0, 1500));
        assertEquals(1500, Qty.lineTotal(Qty.ONE, 1500));
    }

    @Test
    public void lineTotalForWeighedGoods() {
        // 0.75 kg at 2,500/kg
        assertEquals(1875, Qty.lineTotal(750, 2500));
        // 1.5 kg at 3,000/kg
        assertEquals(4500, Qty.lineTotal(1500, 3000));
    }

    @Test
    public void lineTotalRoundsToWholeKyat() {
        // 0.333 kg at 1,000/kg = 333 exactly
        assertEquals(333, Qty.lineTotal(333, 1000));
        // 0.333 kg at 1,500/kg = 499.5, rounds half away from zero
        assertEquals(500, Qty.lineTotal(333, 1500));
    }

    /** A return must refund exactly what the sale charged. */
    @Test
    public void lineTotalIsSymmetricForReturns() {
        assertEquals(-4500, Qty.lineTotal(-Qty.fromWhole(3), 1500));
        assertEquals(-500, Qty.lineTotal(-333, 1500));
        assertEquals(-1875, Qty.lineTotal(-750, 2500));
    }

    /** Whole-unit sales must never produce a fractional kyat discrepancy. */
    @Test
    public void wholeUnitTotalsAlwaysMatchSimpleMultiplication() {
        for (long units = 0; units <= 50; units++) {
            for (long price : new long[]{200, 350, 500, 1500, 3500, 6500}) {
                assertEquals(
                        "units " + units + " price " + price,
                        units * price,
                        Qty.lineTotal(Qty.fromWhole(units), price));
            }
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsGarbageQuantity() {
        Qty.parse("two");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsEmptyQuantity() {
        Qty.parse("   ");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNullQuantity() {
        Qty.parse(null);
    }
}