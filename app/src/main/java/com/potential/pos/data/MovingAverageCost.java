package com.potential.pos.data;

/**
 * Moving weighted average cost, shared by {@code StockDao.postReceipt} and
 * {@code RecalculateStockUseCase} so the two can never drift apart. See
 * DESIGN.md §3.4.
 *
 * <p>{@code qtyMilli} is quantity × 1000; {@code costMilli} values are
 * kyat × 1000 per whole selling unit. A movement's total value in milli-kyat
 * is therefore {@code qtyMilli * costMilli / 1000} — dividing once cancels
 * the extra factor of 1000 that multiplying two already-scaled quantities
 * introduces.
 */
public final class MovingAverageCost {

    public final long qtyMilli;
    public final long avgCostMilli;

    private MovingAverageCost(long qtyMilli, long avgCostMilli) {
        this.qtyMilli = qtyMilli;
        this.avgCostMilli = avgCostMilli;
    }

    /**
     * Applies an inbound movement (a receipt). {@code inQtyMilli} must be
     * positive and {@code inUnitCostMilli} must be known — see DESIGN.md's
     * {@code new_avg_cost = new_total_value / new_qty}.
     */
    public static MovingAverageCost inbound(long oldQtyMilli, long oldAvgCostMilli,
                                             long inQtyMilli, long inUnitCostMilli) {
        long oldTotalValueMilli = oldQtyMilli * oldAvgCostMilli / 1000;
        long inTotalValueMilli = inQtyMilli * inUnitCostMilli / 1000;
        long newTotalValueMilli = oldTotalValueMilli + inTotalValueMilli;
        long newQtyMilli = oldQtyMilli + inQtyMilli;
        long newAvgCostMilli = newQtyMilli == 0 ? 0 : newTotalValueMilli * 1000 / newQtyMilli;
        return new MovingAverageCost(newQtyMilli, newAvgCostMilli);
    }

    /**
     * Applies an outbound movement (a sale, a write-off — none exist yet).
     * Consumes at the current average; the average itself does not change.
     * {@code outQtyMilliSigned} is negative.
     */
    public static MovingAverageCost outbound(long oldQtyMilli, long oldAvgCostMilli,
                                              long outQtyMilliSigned) {
        return new MovingAverageCost(oldQtyMilli + outQtyMilliSigned, oldAvgCostMilli);
    }
}
