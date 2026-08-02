package com.potential.pos.data;

import com.potential.pos.money.RoundingMode;

/**
 * Shop configuration. Backed by a settings table once the database lands;
 * the constants here are the defaults until then.
 *
 * <p>Rounding lives here and nowhere else. Two screens computing it
 * independently can disagree, which would show the cashier two different
 * totals for one basket.
 */
public final class PosSettings {

    /** Cash rounding rule. Digital payments are never rounded. */
    public static final RoundingMode CASH_ROUNDING = RoundingMode.NEAREST_50;

    /** Banknote denominations shown as quick-add buttons on the tender screen. */
    public static final long NOTE_500 = 500;
    public static final long NOTE_1000 = 1000;
    public static final long NOTE_5000 = 5000;
    public static final long NOTE_10000 = 10000;

    private PosSettings() {
    }
}