package com.onedayonesecond.health

import com.onedayonesecond.data.PeriodFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class HealthDaysBuilderTest {

    private val zone = ZoneId.of("Asia/Jakarta")
    private val jakarta = ZoneOffset.ofHours(7)
    private fun d(day: Int) = LocalDate.of(2026, 11, day)
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 11, day, hour, minute).toInstant(jakarta)
    private fun span(day: Int, from: Int, toDay: Int, to: Int) = TimeSpan(at(day, from), at(toDay, to), jakarta)

    @Test
    fun `the same workout written by two apps counts once, the longest kept`() {
        val workouts = HealthDaysBuilder.workouts(
            listOf(
                Session("a", span(1, 6, 1, 7), "Running", "com.huawei.health"),
                Session("b", TimeSpan(at(1, 6, 5), at(1, 6, 50), jakarta), "Running", "com.healthsync"),
                Session("c", TimeSpan(at(1, 18), at(1, 18, 30), jakarta), "Yoga", "com.huawei.health"),
            ),
            zone,
        )
        assertEquals(listOf("a", "c"), workouts.map { it.hcId })
        assertEquals(60, workouts[0].minutes)
        assertEquals(d(1), workouts[0].date)
    }

    @Test
    fun `a workout belongs to the day it started`() {
        val late = HealthDaysBuilder.workouts(listOf(Session("x", span(1, 23, 2, 1), "Walking", "app")), zone).single()
        assertEquals(d(1), late.date)
        assertEquals(120, late.minutes)
    }

    @Test
    fun `the icon shows the longest workout of the day`() {
        val workouts = HealthDaysBuilder.workouts(
            listOf(
                Session("a", TimeSpan(at(3, 7), at(3, 7, 20), jakarta), "Walking", "app"),
                Session("b", TimeSpan(at(3, 18), at(3, 18, 45), jakarta), "Strength training", "app"),
            ),
            zone,
        )
        assertEquals("Strength training", HealthDaysBuilder.longestPerDay(workouts).getValue(d(3)).type)
    }

    @Test
    fun `a day with no calories and no steps gets no row`() {
        val days = HealthDaysBuilder.days(
            from = d(1), to = d(3),
            kcal = mapOf(d(1) to 412.6, d(2) to 0.0),
            steps = mapOf(d(1) to 9000L, d(3) to 1200L, d(9) to 5000L),
            readAt = 5,
        )
        assertEquals(listOf(d(1), d(3)), days.map { it.date })
        assertEquals(413, days[0].activeKcal)
        assertEquals(9000, days[0].steps)
        assertNull(days[1].activeKcal)
    }

    @Test
    fun `period records cover their days, and a flow keeps the heavier one`() {
        val periods = listOf(PeriodRecord("p", TimeSpan(at(3, 0), at(6, 0), jakarta)))
        val flows = listOf(
            FlowMark("f1", at(3, 9), jakarta, PeriodFlow.LIGHT),
            FlowMark("f2", at(3, 20), jakarta, PeriodFlow.HEAVY),
            FlowMark("f3", at(10, 9), jakarta, PeriodFlow.MEDIUM),
        )
        val days = HealthDaysBuilder.periodDays(periods, flows, zone)
        // Ending at midnight on the 6th does not reach into the 6th.
        assertEquals(setOf(d(3), d(4), d(5), d(10)), days.keys)
        assertEquals(PeriodFlow.HEAVY, days.getValue(d(3)).flow)
        assertNull(days.getValue(d(4)).flow)
        assertEquals("f3", days.getValue(d(10)).recordId)
    }

    @Test
    fun `hand-marked days are written back as runs of consecutive days`() {
        val runs = HealthDaysBuilder.runs(listOf(d(5), d(3), d(4), d(9), d(4)))
        assertEquals(listOf(d(3)..d(5), d(9)..d(9)), runs)
        assertTrue(HealthDaysBuilder.runs(emptyList()).isEmpty())
    }

    @Test
    fun `workouts come from Huawei Health first, then Health Sync, and never another app`() {
        val sessions = listOf(
            Session("a", span(14, 7, 14, 8), "Running", HealthDaysBuilder.HUAWEI_HEALTH),
            Session("b", span(14, 7, 14, 8), "Running", HealthDaysBuilder.HEALTH_SYNC),
            Session("c", span(15, 7, 15, 8), "Yoga", HealthDaysBuilder.HEALTH_SYNC),
            Session("d", span(16, 7, 16, 8), "Walking", "com.google.android.apps.fitness"),
        )
        val kept = HealthDaysBuilder.fromPreferredSource(sessions, zone).map { it.id }
        assertEquals(listOf("a", "c"), kept.sorted())
    }

    @Test
    fun `each day's totals come from the first source with any`() {
        val totals = HealthDaysBuilder.preferredTotals(
            mapOf(
                HealthDaysBuilder.HUAWEI_HEALTH to mapOf(d(14) to 300.0, d(15) to 0.0),
                HealthDaysBuilder.HEALTH_SYNC to mapOf(d(14) to 280.0, d(15) to 120.0),
            ),
        )
        assertEquals(mapOf(d(14) to 300.0, d(15) to 120.0), totals)
    }
}
