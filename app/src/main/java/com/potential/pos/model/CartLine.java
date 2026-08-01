package com.potential.pos.model;

import com.potential.pos.money.Qty;

/** A line in the in-progress sale. Quantity is in milli-units. */
public class CartLine {

    public final Product product;
    public long qtyMilli;

    public CartLine(Product product, long qtyMilli) {
        this.product = product;
        this.qtyMilli = qtyMilli;
    }

    public long lineTotal() {
        return Qty.lineTotal(qtyMilli, product.price);
    }
}