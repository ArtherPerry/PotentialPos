package com.potential.pos.model;

/**
 * How a sale was paid. v1 UI collects exactly one of these per sale — the
 * schema allows more per DESIGN.md's "why many-to-one tender" note, but
 * this shape matches what the tender screen actually sends today.
 */
public class TenderDetails {

    public static final String METHOD_CASH = "CASH";
    public static final String METHOD_KPAY = "KPAY";

    public final String method;
    /** Cash handed over, for change calculation. Null for a digital tender. */
    public final Long tenderedAmount;
    /** Null for a digital tender. */
    public final Long changeAmount;
    /** The transaction reference the cashier reads off a KPay notification. Null for cash. */
    public final String reference;

    public TenderDetails(String method, Long tenderedAmount, Long changeAmount, String reference) {
        this.method = method;
        this.tenderedAmount = tenderedAmount;
        this.changeAmount = changeAmount;
        this.reference = reference;
    }
}
