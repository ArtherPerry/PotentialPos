package com.potential.pos.data;

import com.potential.pos.data.dao.StockDao;

/**
 * Re-derives every product's cached {@code stock_qty_milli} and {@code
 * avg_cost_milli} from the {@code stock_movement} ledger. Exposed in the
 * inventory menu as "Recheck stock" and asserted directly in tests — see
 * DESIGN.md §3.4: if the cache and the ledger ever disagree, the ledger
 * wins.
 *
 * <p>Thin by design: the actual replay is a single {@code @Transaction} on
 * {@link StockDao}, the same way {@code SaleDao} owns its own transactional
 * logic rather than a repository assembling it from separate calls.
 */
public final class RecalculateStockUseCase {

    private final StockDao stockDao;

    public RecalculateStockUseCase(StockDao stockDao) {
        this.stockDao = stockDao;
    }

    public void recalculate() {
        stockDao.recalculateAllProducts();
    }
}
