package com.potential.pos.data.dao;

/** Header totals for the stock valuation report — see {@link ReportDao#stockValuationTotals}. */
public class StockValuationTotals {

    public long totalCostValue;

    public long totalRetailValue;

    /** {@code totalRetailValue - totalCostValue}. Potential margin if everything on the shelf sold today. */
    public long totalMargin;
}
