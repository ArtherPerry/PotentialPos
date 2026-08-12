package com.potential.pos.money;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Converts a moment in time to the {@code yyyyMMdd} business date every
 * transactional table partitions on. One place, not five — DESIGN.md §3.8's
 * shift model implies a shift-based cutover may eventually replace pure
 * local-midnight rollover, and when that happens it must change here once,
 * not in every write path and every report that computed it independently.
 */
public final class BusinessDate {

    private BusinessDate() {
    }

    /** {@code epochMillis} converted to {@code yyyyMMdd} in the device's local time zone. */
    public static int forEpochMillis(long epochMillis) {
        return forEpochMillis(epochMillis, ZoneId.systemDefault());
    }

    static int forEpochMillis(long epochMillis, ZoneId zone) {
        LocalDate date = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate();
        return date.getYear() * 10000 + date.getMonthValue() * 100 + date.getDayOfMonth();
    }
}
