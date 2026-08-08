package com.potential.pos.data.dao;

import androidx.room.Embedded;

import com.potential.pos.data.entity.SaleEntity;

/**
 * A row of {@link com.potential.pos.SalesHistoryActivity}'s list — the sale
 * itself plus the joined fields the list needs to render without further
 * queries: the cashier's name, how many lines the sale has, and its tender
 * method.
 */
public class SaleHistoryRow {

    @Embedded
    public SaleEntity sale;

    public String cashierName;

    public int itemCount;

    public String tenderMethod;
}
