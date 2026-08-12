package com.potential.pos.money;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

public class BusinessDateTest {

    /** Fixed rather than the system default, so this test is deterministic on any machine. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Yangon");

    private static long epochMillis(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, ZONE)
                .toInstant().toEpochMilli();
    }

    @Test
    public void justBeforeMidnight_isThePreviousDay() {
        assertEquals(20260811,
                BusinessDate.forEpochMillis(epochMillis(2026, 8, 11, 23, 59), ZONE));
    }

    @Test
    public void exactlyMidnight_isTheNewDay() {
        assertEquals(20260812,
                BusinessDate.forEpochMillis(epochMillis(2026, 8, 12, 0, 0), ZONE));
    }

    @Test
    public void justAfterMidnight_isTheNewDay() {
        assertEquals(20260812,
                BusinessDate.forEpochMillis(epochMillis(2026, 8, 12, 0, 1), ZONE));
    }

    @Test
    public void endOfMonth_rollsIntoTheFirstOfTheNextMonth() {
        assertEquals(20260831,
                BusinessDate.forEpochMillis(epochMillis(2026, 8, 31, 23, 59), ZONE));
        assertEquals(20260901,
                BusinessDate.forEpochMillis(epochMillis(2026, 9, 1, 0, 0), ZONE));
    }

    @Test
    public void endOfYear_rollsIntoTheFirstOfTheNextYear() {
        assertEquals(20261231,
                BusinessDate.forEpochMillis(epochMillis(2026, 12, 31, 23, 59), ZONE));
        assertEquals(20270101,
                BusinessDate.forEpochMillis(epochMillis(2027, 1, 1, 0, 0), ZONE));
    }

    @Test
    public void leapDay_isRepresentedAndRollsCorrectly() {
        assertEquals(20280229,
                BusinessDate.forEpochMillis(epochMillis(2028, 2, 29, 12, 0), ZONE));
        assertEquals(20280301,
                BusinessDate.forEpochMillis(epochMillis(2028, 3, 1, 0, 0), ZONE));
    }

    @Test
    public void nonLeapYear_february28IsTheLastDayOfTheMonth() {
        assertEquals(20270228,
                BusinessDate.forEpochMillis(epochMillis(2027, 2, 28, 23, 59), ZONE));
        assertEquals(20270301,
                BusinessDate.forEpochMillis(epochMillis(2027, 3, 1, 0, 0), ZONE));
    }

    @Test
    public void publicOverload_agreesWithSystemDefaultZone() {
        long millis = epochMillis(2026, 8, 12, 0, 0);
        assertEquals(BusinessDate.forEpochMillis(millis, ZoneId.systemDefault()),
                BusinessDate.forEpochMillis(millis));
    }
}
