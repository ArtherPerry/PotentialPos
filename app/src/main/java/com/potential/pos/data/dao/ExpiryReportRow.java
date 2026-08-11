package com.potential.pos.data.dao;

/**
 * One batch at risk. {@code costValue}/{@code retailValue} are whole kyat,
 * computed in SQL from the batch's own cost and the product's current
 * price — see {@link ReportDao#expiryReport}.
 */
public class ExpiryReportRow {

    public long productId;

    public String productName;

    /** yyyyMMdd. */
    public int expiryDate;

    public long qtyRemainingMilli;

    public long costValue;

    public long retailValue;
}
