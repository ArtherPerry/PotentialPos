package com.potential.pos.data;

import com.potential.pos.data.entity.StockBatchEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * The FEFO/FIFO batch-consumption algorithm, shared by every place that
 * draws stock out of batches (sale deduction, non-batch-picked stock
 * adjustments, negative stock-count corrections) so the "spill into the
 * next batch, go batch-less rather than block" behaviour lives in exactly
 * one place. See DESIGN.md §3.4.
 *
 * <p>Whether this is FEFO or FIFO is entirely up to how the caller ordered
 * {@code orderedBatches} — soonest-expiry-first for a tracks_expiry
 * product, id-ascending (received-first) otherwise.
 */
public final class FefoAllocation {

    /** {@code batchId == null} means batch-less — the shortfall once every batch is exhausted. */
    public final Long batchId;
    /** Positive: the amount drawn from this batch, or the batch-less shortfall. */
    public final long qtyMilli;

    private FefoAllocation(Long batchId, long qtyMilli) {
        this.batchId = batchId;
        this.qtyMilli = qtyMilli;
    }

    /**
     * Allocates {@code qtyToConsume} (positive) across {@code orderedBatches}
     * in the order given. Stock going negative must never block anything
     * that calls this, so any amount left over after every batch is
     * exhausted becomes one final batch-less entry rather than an error.
     */
    public static List<FefoAllocation> allocate(List<StockBatchEntity> orderedBatches,
                                                  long qtyToConsume) {
        List<FefoAllocation> allocations = new ArrayList<>();
        long remaining = qtyToConsume;
        for (StockBatchEntity batch : orderedBatches) {
            if (remaining <= 0) {
                break;
            }
            if (batch.qtyRemainingMilli <= 0) {
                continue;
            }
            long draw = Math.min(remaining, batch.qtyRemainingMilli);
            allocations.add(new FefoAllocation(batch.id, draw));
            remaining -= draw;
        }
        if (remaining > 0) {
            allocations.add(new FefoAllocation(null, remaining));
        }
        return allocations;
    }
}
