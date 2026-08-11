package com.potential.pos.model;

/** App-wide product model. {@link com.potential.pos.data.ProductRepository} maps to/from the Room entity. */
public class Product {

    public long id;
    public String name;
    public long price;
    public String barcode;
    public String unitLabel;
    public boolean archived;
    /** Defaults on — see DESIGN.md §3.2. */
    public boolean tracksExpiry;
    public long reorderLevelMilli;
    /** Cache. Set by the stock subsystem only — never by ProductEditActivity. */
    public long stockQtyMilli;
    /** Cache. Set by the stock subsystem only — never by ProductEditActivity. */
    public long avgCostMilli;

    public Product() {
        this.barcode = "";
        this.unitLabel = "";
        this.tracksExpiry = true;
    }

    public Product(long id, String name, long price) {
        this();
        this.id = id;
        this.name = name;
        this.price = price;
    }
}