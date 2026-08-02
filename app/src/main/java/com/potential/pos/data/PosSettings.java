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

    private PosSettings() {
    }
}