package com.potential.pos.data.backup;

/**
 * What restore shows the owner before they commit to it — enough to recognise the file without
 * touching the live database. See DESIGN.md §5.3.
 */
public final class RestoreCounts {

    public final int salesCount;
    public final int productsCount;
    public final int stockMovementsCount;

    public RestoreCounts(int salesCount, int productsCount, int stockMovementsCount) {
        this.salesCount = salesCount;
        this.productsCount = productsCount;
        this.stockMovementsCount = stockMovementsCount;
    }
}
