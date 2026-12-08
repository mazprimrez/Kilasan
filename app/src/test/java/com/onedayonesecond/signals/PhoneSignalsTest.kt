package com.onedayonesecond.signals

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PhoneSignalsTest {

    private val zone = ZoneId.of("Asia/Jakarta")
    private val day = LocalDate.of(2026, 11, 14)
    private fun at(h: Int, m: Int, date: LocalDate = day) = date.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val endOfDay = at(0, 0, day.plusDays(1))

    @Test
    fun theFirstUnlockIsTheFirstAfterFour() {
        val events = listOf(
            PhoneUsage.Event(PhoneUsage.UNLOCK, at(2, 30)),
            PhoneUsage.Event(PhoneUsage.UNLOCK, at(6, 40)),
            PhoneUsage.Event(PhoneUsage.UNLOCK, at(12, 0)),
        )
        val usage = PhoneUsage.of(events, day, zone, endOfDay)
        assertEquals(6 * 60 + 40, usage.firstUnlockMin)
        assertEquals(3, usage.pickups)
        assertNull("no screen events: unknown, not zero", usage.screenMin)
    }

    @Test
    fun screenTimeIsClippedToTheDay() {
        val events = listOf(
            PhoneUsage.Event(PhoneUsage.SCREEN_ON, at(23, 30, day.minusDays(1))),
            PhoneUsage.Event(PhoneUsage.SCREEN_OFF, at(0, 30)),
            PhoneUsage.Event(PhoneUsage.SCREEN_ON, at(9, 0)),
            PhoneUsage.Event(PhoneUsage.SCREEN_OFF, at(10, 15)),
            PhoneUsage.Event(PhoneUsage.SCREEN_ON, at(23, 0)),
        )
        // 30 min after midnight, 75 min in the morning, 60 min to midnight.
        assertEquals(165, PhoneUsage.of(events, day, zone, endOfDay).screenMin)
        // Today, still on at 23:20.
        assertEquals(125, PhoneUsage.of(events, day, zone, at(23, 20)).screenMin)
    }

    @Test
    fun noUnlockAfterFourLeavesTheFirstUnlockUnknown() {
        val usage = PhoneUsage.of(listOf(PhoneUsage.Event(PhoneUsage.UNLOCK, at(3, 0))), day, zone, endOfDay)
        assertNull(usage.firstUnlockMin)
        assertEquals(1, usage.pickups)
    }

    @Test
    fun weatherKeepsMissingValuesNull() {
        val body = """{"daily":{"time":["2026-11-13","2026-11-14"],"precipitation_sum":[12.4,null],"temperature_2m_mean":[27.1,28.0]}}"""
        val days = Weather.parse(body)
        assertEquals(12.4f, days.getValue(LocalDate.of(2026, 11, 13)).rainMm!!, 0.001f)
        assertNull(days.getValue(day).rainMm)
        assertEquals(28.0f, days.getValue(day).tempC!!, 0.001f)
        assertTrue(Weather.parse("{}").isEmpty())
    }

    @Test
    fun theWeatherLookupSendsOnlyARoundedPoint() {
        val url = Weather.url(-6.264912, 106.813377, 8)
        assertTrue(url, url.contains("latitude=-6.26&longitude=106.81"))
    }
}
