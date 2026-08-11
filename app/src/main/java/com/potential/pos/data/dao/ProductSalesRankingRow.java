package com.potential.pos.data.dao;

/** One product's net activity over a date range — see {@link ReportDao#salesRankingByRevenue}. */
public class ProductSalesRankingRow {

    public long productId;

    public String productName;

    /** Net of any refunds in the range — can be negative if a refund outweighs sales in-window. */
    public long unitsSoldMilli;

    /** Net revenue, whole kyat. */
    public long revenue;

    /** Units sold at the product's CURRENT average cost — sale_line does not store a per-line cost. */
    public long cogs;

    public long marginAmount;

    /** {@code 0} when revenue is {@code 0}, rather than dividing by zero. */
    public double marginPercent;
}
