package com.potential.pos.data;

import com.potential.pos.data.dao.StockValuationRow;
import com.potential.pos.data.dao.StockValuationTotals;

import java.util.List;

/** Everything StockValuationReportActivity needs — rows and header totals. */
public final class StockValuationResult {

    public final List<StockValuationRow> rows;
    public final StockValuationTotals totals;

    public StockValuationResult(List<StockValuationRow> rows, StockValuationTotals totals) {
        this.rows = rows;
        this.totals = totals;
    }
}
