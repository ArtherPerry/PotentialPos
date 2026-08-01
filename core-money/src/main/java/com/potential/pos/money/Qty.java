package com.potential.pos.money;

import java.math.BigDecimal;

/**
 * Quantities in milli-units, i.e. quantity multiplied by 1000.
 *
 * <p>Three items is {@code 3000}; 0.75 kg is {@code 750}. Everything sells as
 * whole units today, but weighed goods are planned, and this avoids migrating
 * every stock and sale table later. The scaling never reaches the UI.
 */
public final class Qty {

    /** One whole unit. */
    public static final long ONE = 1000L;

    private static final BigDecimal SCALE = BigDecimal.valueOf(ONE);

    private Qty() {
    }

    /** Converts a whole-unit count to milli-units. */
    public static long fromWhole(long units) {
        return Math.multiplyExact(units, ONE);
    }

    /**
     * Formats for display, dropping the decimal on whole quantities:
     * {@code 3000} becomes {@code "3"}, {@code 750} becomes {@code "0.75"}.
     */
    public static String format(long milli) {
        if (milli % ONE == 0) {
            return String.valueOf(milli / ONE);
        }
        return BigDecimal.valueOf(milli)
                .divide(SCALE)
                .stripTrailingZeros()
                .toPlainString();
    }

    /**
     * Parses a user-entered quantity into milli-units.
     *
     * @throws IllegalArgumentException if the input is not a valid quantity
     */
    public static long parse(String input) {
        if (input == null) {
            throw new IllegalArgumentException("input must not be null");
        }
        String cleaned = input.trim().replace(",", "");
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("input must not be empty");
        }
        try {
            return new BigDecimal(cleaned)
                    .multiply(SCALE)
                    .setScale(0, java.math.RoundingMode.HALF_UP)
                    .longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("not a valid quantity: " + input, e);
        }
    }

    /**
     * Computes a line total in whole kyat from a milli-unit quantity and a
     * unit price, rounding half away from zero.
     *
     * <p>{@code BigDecimal} is used for the intermediate division only. It is
     * never stored — storage stays {@code long} throughout.
     */
    public static long lineTotal(long qtyMilli, long unitPrice) {
        return BigDecimal.valueOf(qtyMilli)
                .multiply(BigDecimal.valueOf(unitPrice))
                .divide(SCALE)
                .setScale(0, java.math.RoundingMode.HALF_UP)
                .longValueExact();
    }
}