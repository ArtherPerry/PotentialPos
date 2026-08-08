package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;

import java.util.List;
import java.util.Locale;

@Dao
public abstract class SaleDao {

    @Insert
    abstract long insertSale(SaleEntity sale);

    @Insert
    abstract void insertLines(List<SaleLineEntity> lines);

    @Insert
    abstract void insertTenders(List<SaleTenderEntity> tenders);

    @Query("SELECT COALESCE(MAX(receipt_seq), 0) FROM sale WHERE business_date = :businessDate")
    abstract int maxSequenceForBusinessDate(int businessDate);

    @Query("SELECT * FROM sale WHERE id = :id LIMIT 1")
    public abstract SaleEntity byId(long id);

    @Query("SELECT * FROM sale WHERE receipt_no = :receiptNo LIMIT 1")
    public abstract SaleEntity byReceiptNo(String receiptNo);

    /**
     * Inserts a sale with its lines and tenders as one atomic unit, deriving
     * the receipt sequence ({@code yyyyMMdd-NNN}) from the highest
     * {@code receipt_seq} already recorded for the same business date,
     * inside this same transaction. This must be {@code MAX}, not
     * {@code COUNT} — a counter derived from a row count reuses a number the
     * moment any row is missing (a deletion, an inconsistently-counted
     * refund), and reuse means a unique-constraint failure on
     * {@code receipt_no}. {@code MAX} only ever goes up.
     */
    @Transaction
    public SaleEntity recordSale(SaleEntity sale, List<SaleLineEntity> lines,
                                  List<SaleTenderEntity> tenders) {
        int nextSequence = maxSequenceForBusinessDate(sale.businessDate) + 1;
        sale.receiptSeq = nextSequence;
        sale.receiptNo = String.format(Locale.US, "%d-%03d", sale.businessDate, nextSequence);

        long saleId = insertSale(sale);
        sale.id = saleId;

        for (int i = 0; i < lines.size(); i++) {
            SaleLineEntity line = lines.get(i);
            line.saleId = saleId;
            line.lineNo = i + 1;
        }
        insertLines(lines);

        for (SaleTenderEntity tender : tenders) {
            tender.saleId = saleId;
        }
        insertTenders(tenders);

        return sale;
    }
}
