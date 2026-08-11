package com.potential.pos.data.dao;

/** One product's stock valued at its moving average cost — see {@link ReportDao#stockValuationReport}. */
public class StockValuationRow {

    public long productId;

    public String productName;

    public long stockQtyMilli;

    /** Whole kyat per unit — {@code avg_cost_milli} scaled down from milli-kyat. */
    public long avgUnitCost;

    public long costValue;

    public long retailValue;
}
