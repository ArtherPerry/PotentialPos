package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Query;

import java.util.List;

/**
 * Read-only aggregate queries for the reports module. Every aggregation —
 * sorting, summing — happens in SQL, not by loading rows into Java and
 * looping, so these stay fast as sale and stock history grow. Reports are
 * OWNER ONLY; see each screen for the guard, not this DAO.
 */
@Dao
public interface ReportDao {

    /**
     * Batches still on hand whose expiry falls on or before
     * {@code windowEndDate} — this naturally includes already-expired
     * batches too, since their expiry date is always earlier. Ranked
     * already-expired-first (regardless of value — that's a write-off, not
     * a discount opportunity), then by cost value descending within each
     * group. {@code costValue}/{@code retailValue} are whole kyat: a
     * batch's {@code qty_remaining_milli} (milli-units) times its own
     * {@code unit_cost_milli} (milli-kyat/unit) needs dividing by 1,000,000
     * to land on whole kyat; qty times the product's current (unscaled)
     * price needs dividing by 1,000 — same scaling {@code MovingAverageCost}
     * and {@code Qty.lineTotal} use elsewhere.
     */
    @Query("SELECT product.id AS productId, product.name AS productName, "
            + "stock_batch.expiry_date AS expiryDate, "
            + "stock_batch.qty_remaining_milli AS qtyRemainingMilli, "
            + "(stock_batch.qty_remaining_milli * stock_batch.unit_cost_milli) / 1000000 AS costValue, "
            + "(stock_batch.qty_remaining_milli * product.price) / 1000 AS retailValue "
            + "FROM stock_batch JOIN product ON product.id = stock_batch.product_id "
            + "WHERE stock_batch.qty_remaining_milli > 0 "
            + "AND stock_batch.expiry_date IS NOT NULL "
            + "AND stock_batch.expiry_date <= :windowEndDate "
            + "ORDER BY (CASE WHEN stock_batch.expiry_date < :todayDate THEN 0 ELSE 1 END) ASC, "
            + "costValue DESC")
    List<ExpiryReportRow> expiryReport(int windowEndDate, int todayDate);

    /** Same filter as {@link #expiryReport}, summed. */
    @Query("SELECT COALESCE(SUM(stock_batch.qty_remaining_milli), 0) AS totalQtyMilli, "
            + "COALESCE(SUM((stock_batch.qty_remaining_milli * stock_batch.unit_cost_milli) "
            + "  / 1000000), 0) AS totalCostValue, "
            + "COALESCE(SUM((stock_batch.qty_remaining_milli * product.price) / 1000), 0) "
            + "  AS totalRetailValue "
            + "FROM stock_batch JOIN product ON product.id = stock_batch.product_id "
            + "WHERE stock_batch.qty_remaining_milli > 0 "
            + "AND stock_batch.expiry_date IS NOT NULL "
            + "AND stock_batch.expiry_date <= :windowEndDate")
    ExpiryReportTotals expiryReportTotals(int windowEndDate);

    /**
     * Products needing attention: everything at or below its reorder level
     * ({@code reorder_level_milli > 0} is required — 0 means "no threshold
     * set"), plus every product with negative stock regardless of reorder
     * level. Negative stock is a data problem (receiving lagging a sale),
     * not a reorder signal, so it sorts first as its own group rather than
     * being interleaved by shortfall size. Archived products are excluded
     * — nothing to reorder for something not being sold.
     */
    @Query("SELECT id AS productId, name AS productName, stock_qty_milli AS stockQtyMilli, "
            + "reorder_level_milli AS reorderLevelMilli, "
            + "(reorder_level_milli - stock_qty_milli) AS shortfallMilli "
            + "FROM product "
            + "WHERE archived = 0 "
            + "AND (stock_qty_milli < 0 "
            + "     OR (reorder_level_milli > 0 AND stock_qty_milli <= reorder_level_milli)) "
            + "ORDER BY (CASE WHEN stock_qty_milli < 0 THEN 0 ELSE 1 END) ASC, shortfallMilli DESC")
    List<LowStockRow> lowStockReport();
}
