package com.potential.pos.data.backup;

import android.util.Base64;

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

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The backup payload's JSON shape. Field mapping is explicit per entity, not reflection-based —
 * matches the rest of the codebase (e.g. {@code UserRepository.toModel()}) and means a renamed
 * Java field can't silently change what's on disk.
 */
public final class BackupJsonCodec {

    private BackupJsonCodec() {
    }

    public static byte[] encode(BackupTables tables) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("settings", listToJson(tables.settings, BackupJsonCodec::settingToJson));
        root.put("users", listToJson(tables.users, BackupJsonCodec::userToJson));
        root.put("products", listToJson(tables.products, BackupJsonCodec::productToJson));
        root.put("sales", listToJson(tables.sales, BackupJsonCodec::saleToJson));
        root.put("saleLines", listToJson(tables.saleLines, BackupJsonCodec::saleLineToJson));
        root.put("saleTenders", listToJson(tables.saleTenders, BackupJsonCodec::saleTenderToJson));
        root.put("goodsReceipts", listToJson(tables.goodsReceipts, BackupJsonCodec::goodsReceiptToJson));
        root.put("stockBatches", listToJson(tables.stockBatches, BackupJsonCodec::stockBatchToJson));
        root.put("stockMovements", listToJson(tables.stockMovements, BackupJsonCodec::stockMovementToJson));
        root.put("receivingDraftLines", listToJson(tables.receivingDraftLines, BackupJsonCodec::receivingDraftLineToJson));
        root.put("stockCounts", listToJson(tables.stockCounts, BackupJsonCodec::stockCountToJson));
        root.put("stockCountLines", listToJson(tables.stockCountLines, BackupJsonCodec::stockCountLineToJson));
        putNullable(root, "shopQrLabel", tables.shopQrLabel);
        if (tables.shopQrImage != null) {
            root.put("shopQrImage", Base64.encodeToString(tables.shopQrImage, Base64.NO_WRAP));
        } else {
            root.put("shopQrImage", JSONObject.NULL);
        }
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static BackupTables decode(byte[] json) throws JSONException {
        JSONObject root;
        try {
            root = new JSONObject(new String(json, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new JSONException("Malformed backup payload: " + e.getMessage());
        }
        BackupTables tables = new BackupTables();
        tables.settings = listFromJson(root.getJSONArray("settings"), BackupJsonCodec::settingFromJson);
        tables.users = listFromJson(root.getJSONArray("users"), BackupJsonCodec::userFromJson);
        tables.products = listFromJson(root.getJSONArray("products"), BackupJsonCodec::productFromJson);
        tables.sales = listFromJson(root.getJSONArray("sales"), BackupJsonCodec::saleFromJson);
        tables.saleLines = listFromJson(root.getJSONArray("saleLines"), BackupJsonCodec::saleLineFromJson);
        tables.saleTenders = listFromJson(root.getJSONArray("saleTenders"), BackupJsonCodec::saleTenderFromJson);
        tables.goodsReceipts = listFromJson(root.getJSONArray("goodsReceipts"), BackupJsonCodec::goodsReceiptFromJson);
        tables.stockBatches = listFromJson(root.getJSONArray("stockBatches"), BackupJsonCodec::stockBatchFromJson);
        tables.stockMovements = listFromJson(root.getJSONArray("stockMovements"), BackupJsonCodec::stockMovementFromJson);
        tables.receivingDraftLines = listFromJson(root.getJSONArray("receivingDraftLines"), BackupJsonCodec::receivingDraftLineFromJson);
        tables.stockCounts = listFromJson(root.getJSONArray("stockCounts"), BackupJsonCodec::stockCountFromJson);
        tables.stockCountLines = listFromJson(root.getJSONArray("stockCountLines"), BackupJsonCodec::stockCountLineFromJson);
        tables.shopQrLabel = getNullableString(root, "shopQrLabel");
        String qrImageBase64 = getNullableString(root, "shopQrImage");
        tables.shopQrImage = qrImageBase64 != null ? Base64.decode(qrImageBase64, Base64.NO_WRAP) : null;
        return tables;
    }

    // ---- setting ----

    private static JSONObject settingToJson(SettingEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("key", e.key);
        putNullable(o, "value", e.value);
        return o;
    }

    private static SettingEntity settingFromJson(JSONObject o) throws JSONException {
        return new SettingEntity(o.getString("key"), getNullableString(o, "value"));
    }

    // ---- user ----

    private static JSONObject userToJson(UserEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        o.put("username", e.username);
        o.put("displayName", e.displayName);
        o.put("role", e.role);
        o.put("passwordHash", e.passwordHash);
        o.put("passwordSalt", e.passwordSalt);
        o.put("active", e.active);
        o.put("createdAt", e.createdAt);
        return o;
    }

    private static UserEntity userFromJson(JSONObject o) throws JSONException {
        return new UserEntity(o.getLong("id"), o.getString("uid"), o.getString("username"),
                o.getString("displayName"), o.getString("role"), o.getString("passwordHash"),
                o.getString("passwordSalt"), o.getBoolean("active"), o.getLong("createdAt"));
    }

    // ---- product ----

    private static JSONObject productToJson(ProductEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        o.put("name", e.name);
        o.put("searchKey", e.searchKey);
        o.put("sortOrder", e.sortOrder);
        putNullable(o, "barcode", e.barcode);
        o.put("unitLabel", e.unitLabel);
        o.put("price", e.price);
        o.put("tracksExpiry", e.tracksExpiry);
        o.put("reorderLevelMilli", e.reorderLevelMilli);
        o.put("stockQtyMilli", e.stockQtyMilli);
        o.put("avgCostMilli", e.avgCostMilli);
        o.put("archived", e.archived);
        o.put("createdAt", e.createdAt);
        o.put("updatedAt", e.updatedAt);
        return o;
    }

    private static ProductEntity productFromJson(JSONObject o) throws JSONException {
        return new ProductEntity(o.getLong("id"), o.getString("uid"), o.getString("name"),
                o.getString("searchKey"), o.getInt("sortOrder"), getNullableString(o, "barcode"),
                o.getString("unitLabel"), o.getLong("price"), o.getBoolean("tracksExpiry"),
                o.getLong("reorderLevelMilli"), o.getLong("stockQtyMilli"), o.getLong("avgCostMilli"),
                o.getBoolean("archived"), o.getLong("createdAt"), o.getLong("updatedAt"));
    }

    // ---- sale ----

    private static JSONObject saleToJson(SaleEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        o.put("receiptNo", e.receiptNo);
        o.put("receiptSeq", e.receiptSeq);
        o.put("status", e.status);
        putNullable(o, "refundsSaleId", e.refundsSaleId);
        o.put("userId", e.userId);
        o.put("completedAt", e.completedAt);
        o.put("businessDate", e.businessDate);
        o.put("subtotal", e.subtotal);
        o.put("roundingAdjustment", e.roundingAdjustment);
        o.put("total", e.total);
        putNullable(o, "note", e.note);
        return o;
    }

    private static SaleEntity saleFromJson(JSONObject o) throws JSONException {
        return new SaleEntity(o.getLong("id"), o.getString("uid"), o.getString("receiptNo"),
                o.getInt("receiptSeq"), o.getString("status"), getNullableLong(o, "refundsSaleId"),
                o.getLong("userId"), o.getLong("completedAt"), o.getInt("businessDate"),
                o.getLong("subtotal"), o.getLong("roundingAdjustment"), o.getLong("total"),
                getNullableString(o, "note"));
    }

    // ---- sale_line ----

    private static JSONObject saleLineToJson(SaleLineEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("saleId", e.saleId);
        o.put("lineNo", e.lineNo);
        o.put("productId", e.productId);
        o.put("productNameSnapshot", e.productNameSnapshot);
        o.put("qtyMilli", e.qtyMilli);
        o.put("unitPrice", e.unitPrice);
        o.put("lineTotal", e.lineTotal);
        return o;
    }

    private static SaleLineEntity saleLineFromJson(JSONObject o) throws JSONException {
        return new SaleLineEntity(o.getLong("id"), o.getLong("saleId"), o.getInt("lineNo"),
                o.getLong("productId"), o.getString("productNameSnapshot"), o.getLong("qtyMilli"),
                o.getLong("unitPrice"), o.getLong("lineTotal"));
    }

    // ---- sale_tender ----

    private static JSONObject saleTenderToJson(SaleTenderEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("saleId", e.saleId);
        o.put("method", e.method);
        o.put("amount", e.amount);
        putNullable(o, "tenderedAmount", e.tenderedAmount);
        putNullable(o, "changeAmount", e.changeAmount);
        putNullable(o, "reference", e.reference);
        return o;
    }

    private static SaleTenderEntity saleTenderFromJson(JSONObject o) throws JSONException {
        return new SaleTenderEntity(o.getLong("id"), o.getLong("saleId"), o.getString("method"),
                o.getLong("amount"), getNullableLong(o, "tenderedAmount"),
                getNullableLong(o, "changeAmount"), getNullableString(o, "reference"));
    }

    // ---- goods_receipt ----

    private static JSONObject goodsReceiptToJson(GoodsReceiptEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        putNullable(o, "reference", e.reference);
        o.put("userId", e.userId);
        o.put("receivedAt", e.receivedAt);
        o.put("businessDate", e.businessDate);
        o.put("totalCost", e.totalCost);
        putNullable(o, "note", e.note);
        return o;
    }

    private static GoodsReceiptEntity goodsReceiptFromJson(JSONObject o) throws JSONException {
        return new GoodsReceiptEntity(o.getLong("id"), o.getString("uid"),
                getNullableString(o, "reference"), o.getLong("userId"), o.getLong("receivedAt"),
                o.getInt("businessDate"), o.getLong("totalCost"), getNullableString(o, "note"));
    }

    // ---- stock_batch ----

    private static JSONObject stockBatchToJson(StockBatchEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        o.put("productId", e.productId);
        putNullable(o, "expiryDate", e.expiryDate);
        o.put("qtyReceivedMilli", e.qtyReceivedMilli);
        o.put("qtyRemainingMilli", e.qtyRemainingMilli);
        o.put("unitCostMilli", e.unitCostMilli);
        o.put("receivedAt", e.receivedAt);
        o.put("businessDate", e.businessDate);
        putNullable(o, "receiptId", e.receiptId);
        return o;
    }

    private static StockBatchEntity stockBatchFromJson(JSONObject o) throws JSONException {
        return new StockBatchEntity(o.getLong("id"), o.getString("uid"), o.getLong("productId"),
                getNullableInt(o, "expiryDate"), o.getLong("qtyReceivedMilli"),
                o.getLong("qtyRemainingMilli"), o.getLong("unitCostMilli"), o.getLong("receivedAt"),
                o.getInt("businessDate"), getNullableLong(o, "receiptId"));
    }

    // ---- stock_movement ----

    private static JSONObject stockMovementToJson(StockMovementEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        o.put("productId", e.productId);
        putNullable(o, "batchId", e.batchId);
        o.put("type", e.type);
        o.put("qtyMilli", e.qtyMilli);
        o.put("balanceAfterMilli", e.balanceAfterMilli);
        putNullable(o, "unitCostMilli", e.unitCostMilli);
        putNullable(o, "refTable", e.refTable);
        putNullable(o, "refId", e.refId);
        o.put("userId", e.userId);
        o.put("createdAt", e.createdAt);
        o.put("businessDate", e.businessDate);
        putNullable(o, "note", e.note);
        return o;
    }

    private static StockMovementEntity stockMovementFromJson(JSONObject o) throws JSONException {
        return new StockMovementEntity(o.getLong("id"), o.getString("uid"), o.getLong("productId"),
                getNullableLong(o, "batchId"), o.getString("type"), o.getLong("qtyMilli"),
                o.getLong("balanceAfterMilli"), getNullableLong(o, "unitCostMilli"),
                getNullableString(o, "refTable"), getNullableLong(o, "refId"), o.getLong("userId"),
                o.getLong("createdAt"), o.getInt("businessDate"), getNullableString(o, "note"));
    }

    // ---- receiving_draft_line ----

    private static JSONObject receivingDraftLineToJson(ReceivingDraftLineEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("productId", e.productId);
        o.put("qtyMilli", e.qtyMilli);
        o.put("unitCostMilli", e.unitCostMilli);
        putNullable(o, "expiryDate", e.expiryDate);
        o.put("createdAt", e.createdAt);
        return o;
    }

    private static ReceivingDraftLineEntity receivingDraftLineFromJson(JSONObject o) throws JSONException {
        return new ReceivingDraftLineEntity(o.getLong("id"), o.getLong("productId"),
                o.getLong("qtyMilli"), o.getLong("unitCostMilli"), getNullableInt(o, "expiryDate"),
                o.getLong("createdAt"));
    }

    // ---- stock_count ----

    private static JSONObject stockCountToJson(StockCountEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("uid", e.uid);
        o.put("startedAt", e.startedAt);
        putNullable(o, "completedAt", e.completedAt);
        o.put("businessDate", e.businessDate);
        o.put("userId", e.userId);
        o.put("status", e.status);
        o.put("scope", e.scope);
        putNullable(o, "note", e.note);
        return o;
    }

    private static StockCountEntity stockCountFromJson(JSONObject o) throws JSONException {
        return new StockCountEntity(o.getLong("id"), o.getString("uid"), o.getLong("startedAt"),
                getNullableLong(o, "completedAt"), o.getInt("businessDate"), o.getLong("userId"),
                o.getString("status"), o.getString("scope"), getNullableString(o, "note"));
    }

    // ---- stock_count_line ----

    private static JSONObject stockCountLineToJson(StockCountLineEntity e) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", e.id);
        o.put("stockCountId", e.stockCountId);
        o.put("productId", e.productId);
        o.put("systemQtyMilli", e.systemQtyMilli);
        putNullable(o, "countedQtyMilli", e.countedQtyMilli);
        putNullable(o, "varianceMilli", e.varianceMilli);
        putNullable(o, "countedAt", e.countedAt);
        return o;
    }

    private static StockCountLineEntity stockCountLineFromJson(JSONObject o) throws JSONException {
        return new StockCountLineEntity(o.getLong("id"), o.getLong("stockCountId"),
                o.getLong("productId"), o.getLong("systemQtyMilli"),
                getNullableLong(o, "countedQtyMilli"), getNullableLong(o, "varianceMilli"),
                getNullableLong(o, "countedAt"));
    }

    // ---- generic list helpers ----

    private interface RowToJson<T> {
        JSONObject apply(T entity) throws JSONException;
    }

    private interface RowFromJson<T> {
        T apply(JSONObject json) throws JSONException;
    }

    private static <T> JSONArray listToJson(List<T> list, RowToJson<T> codec) throws JSONException {
        JSONArray array = new JSONArray();
        for (T item : list) {
            array.put(codec.apply(item));
        }
        return array;
    }

    private static <T> List<T> listFromJson(JSONArray array, RowFromJson<T> codec) throws JSONException {
        List<T> list = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            list.add(codec.apply(array.getJSONObject(i)));
        }
        return list;
    }

    // ---- nullable-field helpers ----

    private static void putNullable(JSONObject o, String key, @Nullable Object value) throws JSONException {
        o.put(key, value == null ? JSONObject.NULL : value);
    }

    @Nullable
    private static String getNullableString(JSONObject o, String key) throws JSONException {
        return o.isNull(key) ? null : o.getString(key);
    }

    @Nullable
    private static Long getNullableLong(JSONObject o, String key) throws JSONException {
        return o.isNull(key) ? null : o.getLong(key);
    }

    @Nullable
    private static Integer getNullableInt(JSONObject o, String key) throws JSONException {
        return o.isNull(key) ? null : o.getInt(key);
    }
}
