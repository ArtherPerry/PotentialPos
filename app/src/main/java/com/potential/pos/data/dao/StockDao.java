package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import com.potential.pos.data.MovingAverageCost;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockMovementEntity;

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
