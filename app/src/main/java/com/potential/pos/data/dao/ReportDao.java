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

    /**
     * What the shelf is worth, valued at each product's moving average cost
     * — see {@code product.avg_cost_milli} in {@code CLAUDE.md}'s costing
     * section. {@code avgUnitCost} scales milli-kyat down to whole kyat for
     * a single unit; {@code costValue}/{@code retailValue} follow the same
     * milli-units × milli-kyat / 1,000,000 scaling as {@link #expiryReport}.
     * Negative-stock products are excluded — see {@link #lowStockReport} for
     * that data-quality problem instead.
     */
    @Query("SELECT id AS productId, name AS productName, stock_qty_milli AS stockQtyMilli, "
            + "avg_cost_milli / 1000 AS avgUnitCost, "
            + "(stock_qty_milli * avg_cost_milli) / 1000000 AS costValue, "
            + "(stock_qty_milli * price) / 1000 AS retailValue "
            + "FROM product "
            + "WHERE stock_qty_milli > 0 "
            + "ORDER BY costValue DESC")
    List<StockValuationRow> stockValuationReport();

    /** Same filter as {@link #stockValuationReport}, summed. */
    @Query("SELECT COALESCE(SUM((stock_qty_milli * avg_cost_milli) / 1000000), 0) AS totalCostValue, "
            + "COALESCE(SUM((stock_qty_milli * price) / 1000), 0) AS totalRetailValue, "
            + "COALESCE(SUM((stock_qty_milli * price) / 1000) "
            + "  - SUM((stock_qty_milli * avg_cost_milli) / 1000000), 0) AS totalMargin "
            + "FROM product "
            + "WHERE stock_qty_milli > 0")
    StockValuationTotals stockValuationTotals();

    /**
     * Net units, revenue and margin per product over a date range,
     * inclusive of both ends. Deliberately applies NO status filter: a
     * completed sale later refunded keeps {@code status = REFUNDED} but its
     * {@code sale_line} rows are never edited (append-only), and the
     * matching {@code REFUND_OF} row carries negated {@code qty_milli}/
     * {@code line_total}. Summing every row in range therefore nets a
     * refund against its original automatically. Filtering to
     * {@code status = 'COMPLETED'} only — excluding the now-{@code
     * REFUNDED} original — and then separately subtracting the refund
     * would double-subtract it; filtering out {@code REFUND_OF} rows
     * without subtracting anything would ignore the refund entirely. Cost
     * of goods sold uses the product's CURRENT {@code avg_cost_milli} —
     * {@code sale_line} has no per-line unit cost column, so a past sale's
     * margin here reflects today's cost, not the cost at the time of sale.
     */
    @Query("SELECT product.id AS productId, product.name AS productName, "
            + "COALESCE(SUM(sale_line.qty_milli), 0) AS unitsSoldMilli, "
            + "COALESCE(SUM(sale_line.line_total), 0) AS revenue, "
            + "COALESCE((SUM(sale_line.qty_milli) * product.avg_cost_milli) / 1000000, 0) AS cogs, "
            + "COALESCE(SUM(sale_line.line_total) "
            + "  - (SUM(sale_line.qty_milli) * product.avg_cost_milli) / 1000000, 0) AS marginAmount, "
            + "CASE WHEN SUM(sale_line.line_total) = 0 THEN 0.0 ELSE "
            + "  (100.0 * (SUM(sale_line.line_total) "
            + "    - (SUM(sale_line.qty_milli) * product.avg_cost_milli) / 1000000)) "
            + "  / SUM(sale_line.line_total) END AS marginPercent "
            + "FROM sale_line JOIN sale ON sale.id = sale_line.sale_id "
            + "JOIN product ON product.id = sale_line.product_id "
            + "WHERE sale.business_date BETWEEN :startDate AND :endDate "
            + "GROUP BY product.id, product.name "
            + "ORDER BY revenue DESC")
    List<ProductSalesRankingRow> salesRankingByRevenue(int startDate, int endDate);

    /** Same rows as {@link #salesRankingByRevenue}, ranked by units instead — the two disagree. */
    @Query("SELECT product.id AS productId, product.name AS productName, "
            + "COALESCE(SUM(sale_line.qty_milli), 0) AS unitsSoldMilli, "
            + "COALESCE(SUM(sale_line.line_total), 0) AS revenue, "
            + "COALESCE((SUM(sale_line.qty_milli) * product.avg_cost_milli) / 1000000, 0) AS cogs, "
            + "COALESCE(SUM(sale_line.line_total) "
            + "  - (SUM(sale_line.qty_milli) * product.avg_cost_milli) / 1000000, 0) AS marginAmount, "
            + "CASE WHEN SUM(sale_line.line_total) = 0 THEN 0.0 ELSE "
            + "  (100.0 * (SUM(sale_line.line_total) "
            + "    - (SUM(sale_line.qty_milli) * product.avg_cost_milli) / 1000000)) "
            + "  / SUM(sale_line.line_total) END AS marginPercent "
            + "FROM sale_line JOIN sale ON sale.id = sale_line.sale_id "
            + "JOIN product ON product.id = sale_line.product_id "
            + "WHERE sale.business_date BETWEEN :startDate AND :endDate "
            + "GROUP BY product.id, product.name "
            + "ORDER BY unitsSoldMilli DESC")
    List<ProductSalesRankingRow> salesRankingByUnits(int startDate, int endDate);

    /**
     * {@code SaleDao#summaryForDate} extended across a range — one row per
     * business date that had any sale activity (days with none don't
     * appear). Same reconciliation philosophy as that single-day query:
     * {@code cashTotal}/{@code digitalTotal} come from sales completed that
     * day whether or not later refunded (that money genuinely changed
     * hands); {@code refundTotal} and {@code roundingTotal} are separate,
     * real outflows, never netted into them — only {@code netTotal} does
     * that netting, explicitly.
     */
    @Query("SELECT sale.business_date AS businessDate, "
            + "(SELECT COUNT(*) FROM sale s WHERE s.business_date = sale.business_date "
            + "  AND s.status != 'REFUND_OF') AS saleCount, "
            + "(SELECT COALESCE(SUM(t.amount), 0) FROM sale_tender t JOIN sale s ON s.id = t.sale_id "
            + "  WHERE s.business_date = sale.business_date AND s.status != 'REFUND_OF' "
            + "  AND t.method = 'CASH') AS cashTotal, "
            + "(SELECT COALESCE(SUM(t.amount), 0) FROM sale_tender t JOIN sale s ON s.id = t.sale_id "
            + "  WHERE s.business_date = sale.business_date AND s.status != 'REFUND_OF' "
            + "  AND t.method = 'KPAY') AS digitalTotal, "
            + "(SELECT COALESCE(SUM(-s.total), 0) FROM sale s WHERE s.business_date = sale.business_date "
            + "  AND s.status = 'REFUND_OF') AS refundTotal, "
            + "(SELECT COALESCE(SUM(s.rounding_adjustment), 0) FROM sale s "
            + "  WHERE s.business_date = sale.business_date AND s.status != 'REFUND_OF') AS roundingTotal, "
            + "((SELECT COALESCE(SUM(t.amount), 0) FROM sale_tender t JOIN sale s ON s.id = t.sale_id "
            + "  WHERE s.business_date = sale.business_date AND s.status != 'REFUND_OF') "
            + "  - (SELECT COALESCE(SUM(-s.total), 0) FROM sale s "
            + "  WHERE s.business_date = sale.business_date AND s.status = 'REFUND_OF')) AS netTotal "
            + "FROM sale "
            + "WHERE sale.business_date BETWEEN :startDate AND :endDate "
            + "GROUP BY sale.business_date "
            + "ORDER BY sale.business_date DESC")
    List<DailySummaryRow> dailySummaryReport(int startDate, int endDate);
}
