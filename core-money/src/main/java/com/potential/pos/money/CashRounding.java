package com.potential.pos.money;

/**
 * Applies cash rounding to a payable total.
 *
 * <p>All amounts are whole kyat. Rounding is applied to the magnitude and the
 * sign is reapplied, so rounding is symmetric about zero. This matters: a sale
 * of 1,225 that rounds up to 1,250 must refund exactly 1,250 when returned. An
 * asymmetric rule would leak money on every return.
 */
public final class CashRounding {

    private CashRounding() {
    }

    /** Returns {@code amount} rounded according to {@code mode}. */
    public static long round(long amount, RoundingMode mode) {
        if (mode == null) {
            throw new IllegalArgumentException("mode must not be null");
        }
        long step = mode.step();
        if (step <= 1 || amount == 0) {
            return amount;
        }

        long sign = amount < 0 ? -1L : 1L;
        long magnitude = Math.abs(amount);
        long remainder = magnitude % step;

        if (remainder == 0) {
            return amount;
        }

        long rounded;
        if (mode.alwaysUp() || remainder * 2 >= step) {
            rounded = magnitude - remainder + step;
        } else {
            rounded = magnitude - remainder;
        }
        return sign * rounded;
    }

    /**
     * Returns the signed rounding adjustment, i.e. {@code round(amount) - amount}.
     *
     * <p>This is stored on the sale and printed as its own receipt line. Folding
     * it silently into the total would make the cash drawer impossible to
     * reconcile at end of shift.
     */
    public static long adjustment(long amount, RoundingMode mode) {
        return round(amount, mode) - amount;
    }
}