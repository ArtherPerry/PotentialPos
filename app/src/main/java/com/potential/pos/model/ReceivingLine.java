package com.potential.pos.model;

import com.potential.pos.money.Qty;

/** A line in the in-progress goods-receiving basket. Mirrors {@link CartLine}. */
public class ReceivingLine {

    /** The backing {@code receiving_draft_line} row id, so removing a line deletes the right one. */
    public long draftLineId;
    public final Product product;
    public long qtyMilli;
    /** Whole kyat, unscaled — what the owner typed. */
    public long unitCostWhole;
    /** yyyyMMdd, or null when the product does not track expiry. */
    public Integer expiryDate;

    public ReceivingLine(long draftLineId, Product product, long qtyMilli, long unitCostWhole,
                          Integer expiryDate) {
        this.draftLineId = draftLineId;
        this.product = product;
        this.qtyMilli = qtyMilli;
        this.unitCostWhole = unitCostWhole;
        this.expiryDate = expiryDate;
    }

    public long qtyWhole() {
        return qtyMilli / Qty.ONE;
    }

    /** Whole kyat. */
    public long lineCostWhole() {
        return qtyWhole() * unitCostWhole;
    }
}
