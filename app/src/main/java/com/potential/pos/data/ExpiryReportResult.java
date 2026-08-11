package com.potential.pos.data;

import com.potential.pos.data.dao.ExpiryReportRow;
import com.potential.pos.data.dao.ExpiryReportTotals;

import java.util.List;

/** Everything ExpiryReportActivity needs for one window — rows, totals, and "today" for grouping. */
public final class ExpiryReportResult {

    public final List<ExpiryReportRow> rows;
    public final ExpiryReportTotals totals;
    /** yyyyMMdd — a row is "already expired" when its expiry date is before this. */
    public final int todayDate;

    public ExpiryReportResult(List<ExpiryReportRow> rows, ExpiryReportTotals totals, int todayDate) {
        this.rows = rows;
        this.totals = totals;
        this.todayDate = todayDate;
    }
}
