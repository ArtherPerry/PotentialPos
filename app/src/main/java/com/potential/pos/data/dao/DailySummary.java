package com.potential.pos.data.dao;

/**
 * The reconciliation summary for one business date. The four figures are
 * kept separate deliberately — see {@link com.potential.pos.SalesHistoryActivity}.
 */
public class DailySummary {

    public int saleCount;

    public long cashTotal;

    public long digitalTotal;

    public long refundTotal;
}
