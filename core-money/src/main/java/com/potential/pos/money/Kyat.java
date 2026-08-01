package com.potential.pos.money;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Formatting and parsing for MMK amounts.
 *
 * <p>Amounts are whole kyat held in a {@code long}. MMK has no functioning
 * subunit, so no scaling is applied and no decimal is ever displayed.
 */
public final class Kyat {

    /**
     * Grouping symbols are pinned to {@link Locale#US} deliberately. Asking
     * {@code NumberFormat} for a Myanmar locale can yield Myanmar digits
     * (၁၂၃), which is not what retail prices use. Digits stay Arabic
     * regardless of the app's display language.
     */
    private static final DecimalFormatSymbols SYMBOLS =
            DecimalFormatSymbols.getInstance(Locale.US);

    private static final String PATTERN = "#,##0";

    private Kyat() {
    }

    /** Formats with thousands separators: {@code 1500} becomes {@code "1,500"}. */
    public static String format(long kyat) {
        return new DecimalFormat(PATTERN, SYMBOLS).format(kyat);
    }

    /** Formats with the currency suffix: {@code 1500} becomes {@code "1,500 Ks"}. */
    public static String formatWithSymbol(long kyat) {
        return format(kyat) + " Ks";
    }

    /**
     * Parses user input, tolerating separators, spaces and a "Ks" suffix.
     *
     * @throws IllegalArgumentException if the input is not a whole kyat amount
     */
    public static long parse(String input) {
        if (input == null) {
            throw new IllegalArgumentException("input must not be null");
        }
        String cleaned = input.trim()
                .replace(",", "")
                .replace(" ", "")
                .replaceAll("(?i)ks$", "");
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("input must not be empty");
        }
        try {
            return new BigDecimal(cleaned).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("not a whole kyat amount: " + input, e);
        }
    }
}