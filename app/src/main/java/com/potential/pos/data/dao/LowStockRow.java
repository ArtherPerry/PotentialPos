package com.potential.pos.data.dao;

/**
 * A product needing attention. {@code stockQtyMilli < 0} means a data
 * problem (receiving lagging a sale), not a reorder signal — see {@link
 * ReportDao#lowStockReport} and render it visually distinct from a genuine
 * below-reorder-level row.
 */
public class LowStockRow {

    public long productId;

    public String productName;

    public long stockQtyMilli;

    public long reorderLevelMilli;

    /** {@code reorder_level_milli - stock_qty_milli}. How far below the line, or below zero. */
    public long shortfallMilli;
}
