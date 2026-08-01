package com.potential.pos.data;

import com.potential.pos.model.Product;

import java.util.ArrayList;
import java.util.List;

/**
 * Hardcoded products for UI prototyping. Deleted when Room lands.
 * Replace these with real shop items — long names are what break tile layouts.
 */
public final class FakeCatalog {

    private FakeCatalog() {
    }

    public static List<Product> products() {
        List<Product> list = new ArrayList<>();
        list.add(new Product(1, "ခေါက်ဆွဲခြောက်", 500));
        list.add(new Product(2, "ရေသန့်ဘူး", 500));
        list.add(new Product(3, "ကြက်ဥ", 400));
        list.add(new Product(4, "ဆပ်ပြာ", 1500));
        list.add(new Product(5, "သွားတိုက်ဆေး", 3000));
        list.add(new Product(6, "စားဆီ ၁ လီတာ", 6500));
        list.add(new Product(7, "သကြား ၁ ကီလို", 3000));
        list.add(new Product(8, "ဆန် ၁ ပြည်", 3500));
        list.add(new Product(9, "နို့ဆီ", 1800));
        list.add(new Product(10, "မီးခြစ်", 200));
        list.add(new Product(11, "ဆား", 700));
        list.add(new Product(12, "ကော်ဖီမစ်", 350));
        return list;
    }
}