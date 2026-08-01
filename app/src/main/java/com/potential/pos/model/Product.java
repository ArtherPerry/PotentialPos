package com.potential.pos.model;

/** Placeholder product. Replaced by the Room entity in Phase 1. */
public class Product {

    public long id;
    public String name;
    public long price;
    public String barcode;
    public String unitLabel;
    public boolean archived;

    public Product() {
        this.barcode = "";
        this.unitLabel = "";
    }

    public Product(long id, String name, long price) {
        this();
        this.id = id;
        this.name = name;
        this.price = price;
    }
}