package com.potential.pos.data.backup;

import androidx.annotation.Nullable;

import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.data.entity.ReceivingDraftLineEntity;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.data.entity.SettingEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockCountEntity;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.data.entity.UserEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Every table's rows, plus the shop QR (which lives outside the database, see
 * {@link com.potential.pos.data.ShopQr}). The shared shape between a database read/write
 * ({@code BackupDao}) and a JSON encode/decode ({@link BackupJsonCodec}) — and, since it holds
 * plain lists, also the natural source for restore-preview row counts.
 */
public final class BackupTables {

    public List<SettingEntity> settings = new ArrayList<>();
    public List<UserEntity> users = new ArrayList<>();
    public List<ProductEntity> products = new ArrayList<>();
    public List<SaleEntity> sales = new ArrayList<>();
    public List<SaleLineEntity> saleLines = new ArrayList<>();
    public List<SaleTenderEntity> saleTenders = new ArrayList<>();
    public List<GoodsReceiptEntity> goodsReceipts = new ArrayList<>();
    public List<StockBatchEntity> stockBatches = new ArrayList<>();
    public List<StockMovementEntity> stockMovements = new ArrayList<>();
    public List<ReceivingDraftLineEntity> receivingDraftLines = new ArrayList<>();
    public List<StockCountEntity> stockCounts = new ArrayList<>();
    public List<StockCountLineEntity> stockCountLines = new ArrayList<>();

    @Nullable
    public String shopQrLabel;
    @Nullable
    public byte[] shopQrImage;
}
