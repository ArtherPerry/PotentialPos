package com.potential.pos.data.dao;

import androidx.room.Embedded;

import com.potential.pos.data.entity.StockMovementEntity;

/** One row of a product's stock history — the movement plus who made it. */
public class StockMovementHistoryRow {

    @Embedded
    public StockMovementEntity movement;

    public String userName;
}
