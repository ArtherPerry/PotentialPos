package com.potential.pos.money;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class KyatTest {

    @Test
    public void formatsThousandsSeparators() {
        assertEquals("0", Kyat.format(0));
        assertEquals("500", Kyat.format(500));
        assertEquals("1,500", Kyat.format(1500));
        assertEquals("12,000", Kyat.format(12000));
        assertEquals("1,234,567", Kyat.format(1234567));
    }

    @Test
    public void formatsNegativeAmounts() {
        assertEquals("-1,500", Kyat.format(-1500));
    }

    @Test
    public void formatsWithSymbol() {
        assertEquals("1,500 Ks", Kyat.formatWithSymbol(1500));
    }

    /**
     * Digits must stay Arabic even if the device or app language is Burmese.
     * Retail prices are not written in Myanmar numerals.
     */
    @Test
    public void usesArabicDigitsRegardlessOfDefaultLocale() {
        java.util.Locale original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(new java.util.Locale("my", "MM"));
            assertEquals("1,500", Kyat.format(1500));
        } finally {
            java.util.Locale.setDefault(original);
        }
    }

    @Test
    public void parsesPlainAndFormattedInput() {
        assertEquals(1500, Kyat.parse("1500"));
        assertEquals(1500, Kyat.parse("1,500"));
        assertEquals(1500, Kyat.parse(" 1,500 "));
        assertEquals(1500, Kyat.parse("1,500 Ks"));
        assertEquals(1500, Kyat.parse("1500Ks"));
        assertEquals(1500, Kyat.parse("1500 KS"));
        assertEquals(-1500, Kyat.parse("-1,500"));
        assertEquals(0, Kyat.parse("0"));
    }

    @Test
    public void formatAndParseRoundTrip() {
        long[] samples = {0, 50, 500, 1225, 12000, 999999, 1234567, -1500};
        for (long amount : samples) {
            assertEquals("amount " + amount, amount, Kyat.parse(Kyat.format(amount)));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsFractionalAmounts() {
        Kyat.parse("1500.50");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsGarbage() {
        Kyat.parse("abc");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsEmpty() {
        Kyat.parse("   ");
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNull() {
        Kyat.parse(null);
    }
}