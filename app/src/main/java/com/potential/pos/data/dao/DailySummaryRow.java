package com.potential.pos.data.dao;

/**
 * One business date's reconciliation figures — see {@link
 * ReportDao#dailySummaryReport}. Kept separate deliberately, same as {@link
 * DailySummary}: {@code refundTotal} and {@code roundingTotal} are real
 * outflows/costs, never silently folded into {@code cashTotal}/{@code
 * digitalTotal}.
 */
public class DailySummaryRow {

    /** yyyyMMdd */
    public int businessDate;

    public int saleCount;

    public long cashTotal;

    public long digitalTotal;

    public long refundTotal;

    public long roundingTotal;

    /** {@code cashTotal + digitalTotal - refundTotal} — what the drawer/account should net to. */
    public long netTotal;
}
