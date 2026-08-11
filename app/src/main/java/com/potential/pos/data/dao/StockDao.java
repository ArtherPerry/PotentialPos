package com.potential.pos.data.dao;

import androidx.annotation.Nullable;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import com.potential.pos.data.FefoAllocation;
import com.potential.pos.data.MovingAverageCost;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockCountEntity;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.data.entity.StockMovementEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Dao
public abstract class StockDao {

    @Insert
    abstract long insertGoodsReceipt(GoodsReceiptEntity receipt);

    @Insert
    abstract long insertBatch(StockBatchEntity batch);

    @Insert
    abstract long insertMovement(StockMovementEntity movement);

    @Query("SELECT stock_qty_milli, avg_cost_milli, tracks_expiry FROM product WHERE id = :productId")
    abstract ProductStockSnapshot currentStock(long productId);

    @Query("UPDATE product SET stock_qty_milli = :qtyMilli, avg_cost_milli = :avgCostMilli "
            + "WHERE id = :productId")
    abstract void updateStockCache(long productId, long qtyMilli, long avgCostMilli);

    @Query("SELECT id FROM product")
    abstract List<Long> allProductIds();

    @Query("SELECT * FROM stock_movement ORDER BY product_id ASC, id ASC")
    abstract List<StockMovementEntity> allMovementsOrderedByProductThenId();

    @Query("SELECT * FROM stock_movement WHERE product_id = :productId ORDER BY id ASC")
    public abstract List<StockMovementEntity> movementsForProduct(long productId);

    @Query("SELECT * FROM stock_batch WHERE product_id = :productId ORDER BY id ASC")
    public abstract List<StockBatchEntity> batchesForProduct(long productId);

    @Query("SELECT * FROM goods_receipt")
    public abstract List<GoodsReceiptEntity> allReceipts();

    @Query("SELECT * FROM stock_batch WHERE id = :id LIMIT 1")
    abstract StockBatchEntity batchById(long id);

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

    @Query("SELECT * FROM stock_batch WHERE product_id = :productId "
            + "ORDER BY expiry_date ASC, id ASC LIMIT 1")
    abstract StockBatchEntity soonestExpiringBatch(long productId);

    @Query("SELECT * FROM stock_batch WHERE product_id = :productId ORDER BY id ASC LIMIT 1")
    abstract StockBatchEntity earliestReceivedBatch(long productId);

    @Query("SELECT movement.*, user.display_name AS userName FROM stock_movement movement "
            + "JOIN user ON user.id = movement.user_id "
            + "WHERE movement.product_id = :productId ORDER BY movement.id DESC")
    public abstract List<StockMovementHistoryRow> historyForProduct(long productId);

    @Insert
    abstract long insertCount(StockCountEntity count);

    @Insert
    abstract void insertCountLines(List<StockCountLineEntity> lines);

    @Query("SELECT id, stock_qty_milli FROM product WHERE archived = 0")
    abstract List<ProductIdAndQty> activeProductsWithQty();

    @Query("SELECT * FROM stock_count WHERE status = 'OPEN' LIMIT 1")
    public abstract StockCountEntity currentOpenCount();

    @Query("SELECT * FROM stock_count WHERE id = :id LIMIT 1")
    public abstract StockCountEntity countById(long id);

    @Query("SELECT * FROM stock_count_line WHERE stock_count_id = :countId ORDER BY id ASC")
    public abstract List<StockCountLineEntity> linesForCount(long countId);

    @Query("SELECT * FROM stock_count_line WHERE id = :id LIMIT 1")
    abstract StockCountLineEntity countLineById(long id);

    @Query("UPDATE stock_count_line SET counted_qty_milli = :countedQtyMilli, "
            + "variance_milli = :varianceMilli, counted_at = :countedAt WHERE id = :lineId")
    abstract void updateCountedQty(long lineId, long countedQtyMilli, long varianceMilli,
                                    long countedAt);

    @Query("UPDATE stock_count SET status = :status, completed_at = :completedAt WHERE id = :id")
    abstract void updateCountStatus(long id, String status, Long completedAt);

    /**
     * Opens a new count and snapshots every active product's current
     * quantity into its lines right now — not when the count is posted —
     * so a sale made while the owner is walking the shelves is never
     * double-counted as shrinkage. Only one count may be open at a time.
     */
    @Transaction
    public StockCountEntity startCount(long userId, long startedAt, int businessDate) {
        StockCountEntity existing = currentOpenCount();
        if (existing != null) {
            throw new IllegalStateException("A stock count is already open (id " + existing.id + ")");
        }

        StockCountEntity count = new StockCountEntity(0, UUID.randomUUID().toString(), startedAt,
                null, businessDate, userId, StockCountEntity.STATUS_OPEN,
                StockCountEntity.SCOPE_ALL, null);
        count.id = insertCount(count);

        List<ProductIdAndQty> products = activeProductsWithQty();
        List<StockCountLineEntity> lines = new ArrayList<>(products.size());
        for (ProductIdAndQty product : products) {
            lines.add(new StockCountLineEntity(0, count.id, product.id, product.stockQtyMilli,
                    null, null, null));
        }
        insertCountLines(lines);

        return count;
    }

    /** Saves one counted line, deriving its variance from the quantity snapshotted at start. */
    @Transaction
    public void recordCount(long lineId, long countedQtyMilli, long countedAt) {
        StockCountLineEntity line = countLineById(lineId);
        if (line == null) {
            throw new IllegalArgumentException("Stock count line not found: " + lineId);
        }
        updateCountedQty(lineId, countedQtyMilli, countedQtyMilli - line.systemQtyMilli, countedAt);
    }

    public void abandonCount(long countId) {
        updateCountStatus(countId, StockCountEntity.STATUS_ABANDONED, null);
    }

    /**
     * Posts one {@code COUNT_CORRECTION} movement per line whose counted
     * quantity actually disagrees with reality, and updates the cache —
     * lines left uncounted are simply skipped, not treated as zero.
     *
     * <p>The correction reconciles against the product's <em>current</em>
     * live {@code stock_qty_milli}, not {@code line.systemQtyMilli} (the
     * count's start-of-session snapshot). Sales recorded while the count
     * was open — whether before or after the owner physically counted this
     * product — already moved stock correctly on their own via their own
     * {@code SALE} movements; comparing the physical count against the
     * stale start-of-count baseline instead of current reality would
     * re-apply that same movement a second time as spurious shrinkage or
     * a spurious find. {@code line.variance_milli} (stored against the
     * start snapshot, for the owner's "review variances" step) is
     * deliberately not what gets posted here.
     *
     * <p>Counting is at product level, not batch level: a positive
     * correction credits the soonest-expiring batch (oldest-received for a
     * non-tracking product), a negative one is drawn FEFO/FIFO across
     * batches the same way a sale would be. Batch-level counting — letting
     * the owner attribute a variance to a specific delivery — is a later
     * refinement.
     */
    @Transaction
    public StockCountEntity postCount(long countId, long userId, long completedAt, int businessDate) {
        StockCountEntity count = countById(countId);
        if (count == null) {
            throw new IllegalArgumentException("Stock count not found: " + countId);
        }
        if (!StockCountEntity.STATUS_OPEN.equals(count.status)) {
            throw new IllegalStateException("Only an open count can be posted (was " + count.status + ")");
        }

        for (StockCountLineEntity line : linesForCount(countId)) {
            if (line.countedQtyMilli == null) {
                continue;
            }

            ProductStockSnapshot snapshot = currentStock(line.productId);
            long avgCost = snapshot != null ? snapshot.avgCostMilli : 0L;
            boolean tracksExpiry = snapshot != null && snapshot.tracksExpiry;
            long runningQty = snapshot != null ? snapshot.stockQtyMilli : 0L;

            long variance = line.countedQtyMilli - runningQty;
            if (variance == 0) {
                continue;
            }

            if (variance > 0) {
                StockBatchEntity target = tracksExpiry
                        ? soonestExpiringBatch(line.productId) : earliestReceivedBatch(line.productId);
                Long batchId = target != null ? target.id : null;
                if (batchId != null) {
                    incrementBatchRemaining(batchId, variance);
                }
                runningQty += variance;
                insertMovement(new StockMovementEntity(0, UUID.randomUUID().toString(),
                        line.productId, batchId, StockMovementEntity.TYPE_COUNT_CORRECTION, variance,
                        runningQty, null, "stock_count", countId, userId, completedAt, businessDate,
                        null));
                updateStockCache(line.productId, runningQty, avgCost);
            } else {
                List<StockBatchEntity> batches = tracksExpiry
                        ? batchesForFefoDeduction(line.productId) : batchesForFifoDeduction(line.productId);
                for (FefoAllocation allocation : FefoAllocation.allocate(batches, -variance)) {
                    if (allocation.batchId != null) {
                        decrementBatchRemaining(allocation.batchId, allocation.qtyMilli);
                    }
                    runningQty -= allocation.qtyMilli;
                    insertMovement(new StockMovementEntity(0, UUID.randomUUID().toString(),
                            line.productId, allocation.batchId, StockMovementEntity.TYPE_COUNT_CORRECTION,
                            -allocation.qtyMilli, runningQty, null, "stock_count", countId, userId,
                            completedAt, businessDate, null));
                    updateStockCache(line.productId, runningQty, avgCost);
                }
            }
        }

        updateCountStatus(countId, StockCountEntity.STATUS_POSTED, completedAt);
        return countById(countId);
    }

    /**
     * Posts a goods receipt: the receipt row, one {@code stock_batch} and
     * one {@code RECEIVE stock_movement} per line (balance computed in
     * sequence), and each product's cache — all in one transaction, or
     * none of it. Each line is validated against the product it names
     * before anything is written for it, so a bad line partway through a
     * basket fails the whole post rather than leaving it half-applied.
     *
     * <p>{@code lines} are {@link StockBatchEntity} with {@code id} and
     * {@code receiptId} left as placeholders (0 / null) — this method fills
     * them in, the same way {@code SaleDao.recordSale} fills in line
     * numbers and the sale id.
     */
    @Transaction
    public GoodsReceiptEntity postReceipt(GoodsReceiptEntity receipt, List<StockBatchEntity> lines) {
        long receiptId = insertGoodsReceipt(receipt);
        receipt.id = receiptId;

        for (StockBatchEntity line : lines) {
            if (line.qtyReceivedMilli <= 0) {
                throw new IllegalArgumentException("Quantity must be positive");
            }
            if (line.unitCostMilli < 0) {
                throw new IllegalArgumentException("Unit cost cannot be negative");
            }
            ProductStockSnapshot snapshot = currentStock(line.productId);
            if (snapshot == null) {
                throw new IllegalArgumentException("Product not found: " + line.productId);
            }
            if (snapshot.tracksExpiry && line.expiryDate == null) {
                throw new IllegalArgumentException(
                        "Product " + line.productId + " tracks expiry but no date was given");
            }

            line.receiptId = receiptId;
            line.qtyRemainingMilli = line.qtyReceivedMilli;
            line.id = insertBatch(line);

            MovingAverageCost result = MovingAverageCost.inbound(snapshot.stockQtyMilli,
                    snapshot.avgCostMilli, line.qtyReceivedMilli, line.unitCostMilli);

            StockMovementEntity movement = new StockMovementEntity(0, UUID.randomUUID().toString(),
                    line.productId, line.id, StockMovementEntity.TYPE_RECEIVE, line.qtyReceivedMilli,
                    result.qtyMilli, line.unitCostMilli, "goods_receipt", receiptId,
                    receipt.userId, receipt.receivedAt, receipt.businessDate, null);
            insertMovement(movement);

            updateStockCache(line.productId, result.qtyMilli, result.avgCostMilli);
        }

        return receipt;
    }

    /**
     * A manual stock correction: one movement, one batch decrement (if
     * applicable), one cache update — all or nothing. {@code reasonType} is
     * stored as the movement's {@code type}, never buried in the note — see
     * DESIGN.md §3.4 on why reason codes matter.
     *
     * <p>{@code batchId} is non-null only when the owner explicitly picked
     * one (a tracks_expiry product, where "expired" means a specific
     * batch). When it's null:
     * <ul>
     *   <li>an increase (FOUND) just bumps the cache — there is no natural
     *       batch to credit for a product that doesn't track expiry;</li>
     *   <li>a decrease auto-consumes across batches oldest-received-first,
     *       via the same {@link FefoAllocation} spill-to-batch-less logic
     *       sale deduction uses, so it can never be blocked by insufficient
     *       batch quantity either.</li>
     * </ul>
     */
    @Transaction
    public void postAdjustment(long productId, @Nullable Long batchId, long qtyMilliSigned,
                                String reasonType, @Nullable String note, long userId,
                                long createdAt, int businessDate) {
        if (qtyMilliSigned == 0) {
            throw new IllegalArgumentException("Quantity must not be zero");
        }
        ProductStockSnapshot snapshot = currentStock(productId);
        if (snapshot == null) {
            throw new IllegalArgumentException("Product not found: " + productId);
        }

        if (batchId != null) {
            StockBatchEntity batch = batchById(batchId);
            if (batch == null || batch.productId != productId) {
                throw new IllegalArgumentException("Batch " + batchId + " does not belong to product "
                        + productId);
            }
            incrementBatchRemaining(batchId, qtyMilliSigned);

            long newQty = snapshot.stockQtyMilli + qtyMilliSigned;
            insertMovement(new StockMovementEntity(0, UUID.randomUUID().toString(), productId,
                    batchId, reasonType, qtyMilliSigned, newQty, null, null, null, userId,
                    createdAt, businessDate, note));
            updateStockCache(productId, newQty, snapshot.avgCostMilli);
        } else if (qtyMilliSigned > 0) {
            long newQty = snapshot.stockQtyMilli + qtyMilliSigned;
            insertMovement(new StockMovementEntity(0, UUID.randomUUID().toString(), productId,
                    null, reasonType, qtyMilliSigned, newQty, null, null, null, userId,
                    createdAt, businessDate, note));
            updateStockCache(productId, newQty, snapshot.avgCostMilli);
        } else {
            long runningQty = snapshot.stockQtyMilli;
            List<StockBatchEntity> batches = snapshot.tracksExpiry
                    ? batchesForFefoDeduction(productId)
                    : batchesForFifoDeduction(productId);
            for (FefoAllocation allocation : FefoAllocation.allocate(batches, -qtyMilliSigned)) {
                if (allocation.batchId != null) {
                    decrementBatchRemaining(allocation.batchId, allocation.qtyMilli);
                }
                runningQty -= allocation.qtyMilli;
                insertMovement(new StockMovementEntity(0, UUID.randomUUID().toString(), productId,
                        allocation.batchId, reasonType, -allocation.qtyMilli, runningQty, null,
                        null, null, userId, createdAt, businessDate, note));
                updateStockCache(productId, runningQty, snapshot.avgCostMilli);
            }
        }
    }

    /**
     * Re-derives every product's {@code stock_qty_milli} and {@code
     * avg_cost_milli} by replaying {@code stock_movement} from the start —
     * the ledger is the truth. Products with no movements are reset to
     * zero. Never touches the ledger itself, only the cache.
     */
    @Transaction
    public void recalculateAllProducts() {
        Map<Long, long[]> state = new HashMap<>();
        for (Long productId : allProductIds()) {
            state.put(productId, new long[] {0L, 0L});
        }

        for (StockMovementEntity movement : allMovementsOrderedByProductThenId()) {
            long[] current = state.computeIfAbsent(movement.productId, id -> new long[] {0L, 0L});
            if (movement.qtyMilli > 0 && movement.unitCostMilli != null) {
                MovingAverageCost result = MovingAverageCost.inbound(
                        current[0], current[1], movement.qtyMilli, movement.unitCostMilli);
                current[0] = result.qtyMilli;
                current[1] = result.avgCostMilli;
            } else {
                current[0] = current[0] + movement.qtyMilli;
            }
        }

        for (Map.Entry<Long, long[]> entry : state.entrySet()) {
            updateStockCache(entry.getKey(), entry.getValue()[0], entry.getValue()[1]);
        }
    }
}
