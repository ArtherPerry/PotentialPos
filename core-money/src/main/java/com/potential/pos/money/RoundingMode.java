package com.potential.pos.money;

/**
 * Cash rounding rules. Small denominations are scarce in practice, so the
 * payable total is rounded at the till.
 *
 * <p>{@code step} is the kyat multiple to round to. {@code alwaysUp} rounds
 * away from zero regardless of remainder; otherwise the rule is half away
 * from zero.
 */
public enum RoundingMode {

    /** No rounding. Exact amounts. */
    NONE(1, false),

    /** Nearest 50 kyat, halves away from zero. */
    NEAREST_50(50, false),

    /** Nearest 100 kyat, halves away from zero. */
    NEAREST_100(100, false),

    /** Always up to the next 50 kyat. */
    UP_50(50, true),

    /** Always up to the next 100 kyat. */
    UP_100(100, true);

    private final long step;
    private final boolean alwaysUp;

    RoundingMode(long step, boolean alwaysUp) {
        this.step = step;
        this.alwaysUp = alwaysUp;
    }

    long step() {
        return step;
    }

    boolean alwaysUp() {
        return alwaysUp;
    }
}