package com.potential.pos;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.potential.pos.model.CartLine;
import com.potential.pos.model.Product;
import com.potential.pos.money.Qty;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the in-progress cart for {@link SaleActivity}. A {@link ViewModel}
 * survives configuration changes (rotation) on its own — rotating mid-sale
 * must not discard the basket with a customer standing there.
 *
 * <p>Scoped to the sale screen only; not persisted to the database yet.
 */
public class SaleViewModel extends ViewModel {

    private final MutableLiveData<List<CartLine>> cart = new MutableLiveData<>(new ArrayList<>());

    public LiveData<List<CartLine>> getCart() {
        return cart;
    }

    public void addOrIncrement(Product product) {
        List<CartLine> lines = cart.getValue();
        for (CartLine line : lines) {
            if (line.product.id == product.id) {
                line.qtyMilli += Qty.ONE;
                cart.setValue(lines);
                return;
            }
        }
        lines.add(new CartLine(product, Qty.ONE));
        cart.setValue(lines);
    }

    public void changeQty(CartLine line, long deltaMilli) {
        List<CartLine> lines = cart.getValue();
        int index = lines.indexOf(line);
        if (index < 0) {
            return;
        }
        line.qtyMilli += deltaMilli;
        if (line.qtyMilli <= 0) {
            lines.remove(index);
        }
        cart.setValue(lines);
    }

    public void clear() {
        List<CartLine> lines = cart.getValue();
        lines.clear();
        cart.setValue(lines);
    }

    public boolean isEmpty() {
        List<CartLine> lines = cart.getValue();
        return lines == null || lines.isEmpty();
    }

    public int size() {
        List<CartLine> lines = cart.getValue();
        return lines == null ? 0 : lines.size();
    }

    public long subtotal() {
        long sum = 0;
        List<CartLine> lines = cart.getValue();
        if (lines != null) {
            for (CartLine line : lines) {
                sum += line.lineTotal();
            }
        }
        return sum;
    }
}
