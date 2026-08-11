package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import com.potential.pos.data.FefoAllocation;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockMovementEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Dao
public abstract class SaleDao {

    @Insert
    abstract long insertSale(SaleEntity sale);

    @Insert
    abstract void insertLines(List<SaleLineEntity> lines);

    @Insert
    abstract void insertTenders(List<SaleTenderEntity> tenders);

    @Insert
    abstract long insertMovement(StockMovementEntity movement);

    @Query("SELECT COALESCE(MAX(receipt_seq), 0) FROM sale WHERE business_date = :businessDate")
    abstract int maxSequenceForBusinessDate(int businessDate);

    @Query("SELECT * FROM sale WHERE id = :id LIMIT 1")
    public abstract SaleEntity byId(long id);

    @Query("SELECT * FROM sale WHERE receipt_no = :receiptNo LIMIT 1")
    public abstract SaleEntity byReceiptNo(String receiptNo);

    @Query("SELECT * FROM sale_line WHERE sale_id = :saleId ORDER BY line_no ASC")
    public abstract List<SaleLineEntity> linesForSale(long saleId);

    @Query("SELECT * FROM sale_tender WHERE sale_id = :saleId")
    public abstract List<SaleTenderEntity> tendersForSale(long saleId);

    @Query("UPDATE sale SET status = :status WHERE id = :id")
    abstract void updateStatus(long id, String status);

    @Query("SELECT stock_qty_milli, avg_cost_milli, tracks_expiry FROM product WHERE id = :productId")
    abstract ProductStockSnapshot currentStock(long productId);

    @Query("UPDATE product SET stock_qty_milli = :qtyMilli, avg_cost_milli = :avgCostMilli "
            + "WHERE id = :productId")
    abstract void updateStockCache(long productId, long qtyMilli, long avgCostMilli);

    @Query("SELECT * FROM stock_batch WHERE product_id = :productId AND qty_remaining_milli > 0 "
            + "ORDER BY expiry_date ASC, id ASC")
    abstract List<StockBatchEntity> batchesForFefoDeduction(long productId);

    @Query("SELECT * FROM stock_batch WHERE product_id = :productId AND qty_remaining_milli > 0 "
            + "ORDER BY id ASC")
    abstract List<StockBatchEntity> batchesForFifoDeduction(long productId);

    @Query("UPDATE stock_batch SET qty_remaining_milli = qty_remaining_milli - :amount "
            + "WHERE id = :batchId")
    abstract void decrementBatchRemaining(long batchId, long amount);

    @Query("UPDATE stock_batch SET qty_remaining_milli = qty_remaining_milli + :amount "
            + "WHERE id = :batchId")
    abstract void incrementBatchRemaining(long batchId, long amount);

    @Query("SELECT * FROM stock_movement WHERE ref_table = 'sale' AND ref_id = :saleId "
            + "AND type = 'SALE' ORDER BY id ASC")
    abstract List<StockMovementEntity> saleMovementsForSale(long saleId);

    /**
     * One row per sale for the given business date, newest first, each
     * carrying its cashier's name, line count and tender method. When
     * {@code restrictToUserId} is non-null only that user's sales are
     * returned — the permission boundary between STAFF and OWNER is
     * enforced here, in the query, not left to the caller to apply.
     */
    @Query("SELECT sale.*, user.display_name AS cashierName, "
            + "(SELECT COUNT(*) FROM sale_line WHERE sale_line.sale_id = sale.id) AS itemCount, "
            + "(SELECT method FROM sale_tender WHERE sale_tender.sale_id = sale.id LIMIT 1) AS tenderMethod "
            + "FROM sale JOIN user ON user.id = sale.user_id "
            + "WHERE sale.business_date = :businessDate "
            + "AND (:restrictToUserId IS NULL OR sale.user_id = :restrictToUserId) "
            + "ORDER BY sale.completed_at DESC")
    public abstract List<SaleHistoryRow> historyForDate(int businessDate, Long restrictToUserId);

    /**
     * Reconciliation figures for one business date, subject to the same
     * permission boundary as {@link #historyForDate}. {@code saleCount},
     * {@code cashTotal} and {@code digitalTotal} come from sales that were
     * completed that day, whether or not they were later refunded — that
     * money genuinely changed hands. {@code refundTotal} is the separate,
     * later outflow, never netted into the other three.
     */
    @Query("SELECT "
            + "(SELECT COUNT(*) FROM sale WHERE business_date = :businessDate "
            + "  AND status != 'REFUND_OF' "
            + "  AND (:restrictToUserId IS NULL OR user_id = :restrictToUserId)) AS saleCount, "
            + "(SELECT COALESCE(SUM(t.amount), 0) FROM sale_tender t JOIN sale s ON s.id = t.sale_id "
            + "  WHERE s.business_date = :businessDate AND s.status != 'REFUND_OF' "
            + "  AND t.method = 'CASH' "
            + "  AND (:restrictToUserId IS NULL OR s.user_id = :restrictToUserId)) AS cashTotal, "
            + "(SELECT COALESCE(SUM(t.amount), 0) FROM sale_tender t JOIN sale s ON s.id = t.sale_id "
            + "  WHERE s.business_date = :businessDate AND s.status != 'REFUND_OF' "
            + "  AND t.method = 'KPAY' "
            + "  AND (:restrictToUserId IS NULL OR s.user_id = :restrictToUserId)) AS digitalTotal, "
            + "(SELECT COALESCE(SUM(-total), 0) FROM sale WHERE business_date = :businessDate "
            + "  AND status = 'REFUND_OF' "
            + "  AND (:restrictToUserId IS NULL OR user_id = :restrictToUserId)) AS refundTotal")
    public abstract DailySummary summaryForDate(int businessDate, Long restrictToUserId);

    /**
     * Refunds a completed sale, atomically: a new {@code REFUND_OF} row with
     * negated line and tender amounts (unit prices stay positive — only the
     * quantity and totals flip sign, so line_total = qty * unit_price still
     * holds), and the original flipped to {@code REFUNDED}. Reuses
     * {@link #recordSale} so the refund gets its own receipt number from the
     * same sequencing. Stock is returned by mirroring the original sale's
     * own {@code SALE} movements — see {@link #returnStockForRefund}.
     *
     * <p>The already-refunded check happens here, against the row as it
     * exists in this transaction — not against whatever the caller had on
     * screen — so a sale can never be refunded twice no matter how stale the
     * UI is.
     */
    @Transaction
    public SaleEntity refund(long originalSaleId, long userId, String note, long completedAt,
                              int businessDate) {
        if (note == null || note.trim().isEmpty()) {
            throw new IllegalArgumentException("A refund note is required");
        }

        SaleEntity original = byId(originalSaleId);
        if (original == null) {
            throw new IllegalArgumentException("Sale not found: " + originalSaleId);
        }
        if (!SaleEntity.STATUS_COMPLETED.equals(original.status)) {
            throw new IllegalStateException(
                    "Only a completed sale can be refunded (was " + original.status + ")");
        }

        List<SaleLineEntity> originalLines = linesForSale(originalSaleId);
        List<SaleTenderEntity> originalTenders = tendersForSale(originalSaleId);

        SaleEntity refundSale = new SaleEntity(0, UUID.randomUUID().toString(), "", 0,
                SaleEntity.STATUS_REFUND_OF, originalSaleId, userId, completedAt, businessDate,
                -original.subtotal, -original.roundingAdjustment, -original.total, note.trim());

        List<SaleLineEntity> refundLines = new ArrayList<>(originalLines.size());
        for (SaleLineEntity line : originalLines) {
            refundLines.add(new SaleLineEntity(0, 0, 0, line.productId, line.productNameSnapshot,
                    -line.qtyMilli, line.unitPrice, -line.lineTotal));
        }

        List<SaleTenderEntity> refundTenders = new ArrayList<>(originalTenders.size());
        for (SaleTenderEntity tender : originalTenders) {
            Long negatedTendered = tender.tenderedAmount == null ? null : -tender.tenderedAmount;
            Long negatedChange = tender.changeAmount == null ? null : -tender.changeAmount;
            refundTenders.add(new SaleTenderEntity(0, 0, tender.method, -tender.amount,
                    negatedTendered, negatedChange, tender.reference));
        }

        // recordSale does not deduct stock for a REFUND_OF row (only for
        // COMPLETED) — the return below is deliberate, separate logic.
        SaleEntity recorded = recordSale(refundSale, refundLines, refundTenders);
        returnStockForRefund(originalSaleId, recorded);
        updateStatus(originalSaleId, SaleEntity.STATUS_REFUNDED);
        return recorded;
    }

    /**
     * Writes a {@code SALE_RETURN} movement for every {@code SALE} movement
     * the original sale made, mirroring it exactly: same batch (when known),
     * positive quantity. Never creates a new batch — an invented expiry
     * date is worse than none — so a batch-less original sale movement
     * returns as a batch-less return movement too.
     */
    private void returnStockForRefund(long originalSaleId, SaleEntity refundSale) {
        for (StockMovementEntity original : saleMovementsForSale(originalSaleId)) {
            long returnQty = -original.qtyMilli;
            ProductStockSnapshot snapshot = currentStock(original.productId);
            long avgCost = snapshot != null ? snapshot.avgCostMilli : 0L;
            long newQty = (snapshot != null ? snapshot.stockQtyMilli : 0L) + returnQty;

            if (original.batchId != null) {
                incrementBatchRemaining(original.batchId, returnQty);
            }

            StockMovementEntity returnMovement = new StockMovementEntity(0,
                    UUID.randomUUID().toString(), original.productId, original.batchId,
                    StockMovementEntity.TYPE_SALE_RETURN, returnQty, newQty, null, "sale",
                    refundSale.id, refundSale.userId, refundSale.completedAt,
                    refundSale.businessDate, null);
            insertMovement(returnMovement);
            updateStockCache(original.productId, newQty, avgCost);
        }
    }

    /**
     * Inserts a sale with its lines and tenders as one atomic unit, deriving
     * the receipt sequence ({@code yyyyMMdd-NNN}) from the highest
     * {@code receipt_seq} already recorded for the same business date,
     * inside this same transaction. This must be {@code MAX}, not
     * {@code COUNT} — a counter derived from a row count reuses a number the
     * moment any row is missing (a deletion, an inconsistently-counted
     * refund), and reuse means a unique-constraint failure on
     * {@code receipt_no}. {@code MAX} only ever goes up.
     *
     * <p>For a {@code COMPLETED} sale only, also deducts stock per line —
     * FEFO for a tracks_expiry product, oldest-received-first otherwise,
     * spanning batches when the first does not cover the quantity. Stock
     * running out never blocks the sale: once every batch is exhausted the
     * remainder is written as one batch-less movement and
     * {@code product.stock_qty_milli} goes negative. A {@code REFUND_OF}
     * row (status is never {@code COMPLETED}) skips this — see
     * {@link #refund} for how refunds return stock instead.
     */
    @Transaction
    public SaleEntity recordSale(SaleEntity sale, List<SaleLineEntity> lines,
                                  List<SaleTenderEntity> tenders) {
        int nextSequence = maxSequenceForBusinessDate(sale.businessDate) + 1;
        sale.receiptSeq = nextSequence;
        sale.receiptNo = String.format(Locale.US, "%d-%03d", sale.businessDate, nextSequence);

        long saleId = insertSale(sale);
        sale.id = saleId;

        for (int i = 0; i < lines.size(); i++) {
            SaleLineEntity line = lines.get(i);
            line.saleId = saleId;
            line.lineNo = i + 1;
        }
        insertLines(lines);

        for (SaleTenderEntity tender : tenders) {
            tender.saleId = saleId;
        }
        insertTenders(tenders);

        if (SaleEntity.STATUS_COMPLETED.equals(sale.status)) {
            for (SaleLineEntity line : lines) {
                deductStockForSale(line, sale);
            }
        }

        return sale;
    }

    private void deductStockForSale(SaleLineEntity line, SaleEntity sale) {
        ProductStockSnapshot snapshot = currentStock(line.productId);
        long runningQty = snapshot != null ? snapshot.stockQtyMilli : 0L;
        long avgCost = snapshot != null ? snapshot.avgCostMilli : 0L;
        boolean tracksExpiry = snapshot != null && snapshot.tracksExpiry;

        List<StockBatchEntity> batches = tracksExpiry
                ? batchesForFefoDeduction(line.productId)
                : batchesForFifoDeduction(line.productId);

        for (FefoAllocation allocation : FefoAllocation.allocate(batches, line.qtyMilli)) {
            if (allocation.batchId != null) {
                decrementBatchRemaining(allocation.batchId, allocation.qtyMilli);
            }
            runningQty -= allocation.qtyMilli;
            StockMovementEntity movement = new StockMovementEntity(0, UUID.randomUUID().toString(),
                    line.productId, allocation.batchId, StockMovementEntity.TYPE_SALE,
                    -allocation.qtyMilli, runningQty, null, "sale", sale.id, sale.userId,
                    sale.completedAt, sale.businessDate, null);
            insertMovement(movement);
            updateStockCache(line.productId, runningQty, avgCost);
        }
    }
}
