package com.potential.pos.data;

import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;

import java.util.List;

/** Everything {@link com.potential.pos.SaleDetailActivity} needs to render one receipt. */
public final class SaleDetail {

    public final SaleEntity sale;
    public final List<SaleLineEntity> lines;
    public final List<SaleTenderEntity> tenders;
    public final String cashierName;

    public SaleDetail(SaleEntity sale, List<SaleLineEntity> lines,
                       List<SaleTenderEntity> tenders, String cashierName) {
        this.sale = sale;
        this.lines = lines;
        this.tenders = tenders;
        this.cashierName = cashierName;
    }
}
