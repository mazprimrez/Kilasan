package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BodyPatternsTest {

    private fun d(day: Int) = LocalDate.of(2026, 11, day)
    private fun workout(day: Int, type: String, minutes: Int) = Workout("$type$day", d(day), type, day * 1000L, minutes, "app")

    // Moving

    @Test
    fun `a day moved counts once, from Health Connect or the writing`() {
        val moved = Moving.of(
            dates = (1..4).map(::d),
            workouts = mapOf(d(1) to listOf(workout(1, "Strength training", 45), workout(1, "Walking", 20))),
            writing = mapOf(d(2) to listOf("Walk", "Walking"), d(3) to listOf("Work")),
        )
        assertEquals(setOf(d(1), d(2)), moved.keys)
        assertEquals(2, moved.getValue(d(1)).activities.size)
        assertEquals("Strength training", moved.getValue(d(1)).main.name)
        assertTrue(moved.getValue(d(1)).fromHealthConnect)
        val walk = moved.getValue(d(2)).activities.single()
        assertEquals(MoveSource.WRITING, walk.source)
        assertNull(walk.minutes)
    }

    @Test
    fun `the same activity in both counts once, and a more specific word names it`() {
        val day = Moving.day(d(5), listOf(workout(5, "Swimming", 50)), listOf("Freediving", "Gym"))!!
        assertEquals(listOf("Freediving", "Gym"), day.activities.map { it.name })
        assertEquals(50, day.activities[0].minutes)
        assertEquals(MoveSource.HEALTH_CONNECT, day.activities[0].source)
        assertEquals(MoveSource.WRITING, day.activities[1].source)
        val plain = Moving.day(d(5), listOf(workout(5, "Strength training", 40)), listOf("Gym"))!!
        assertEquals(listOf("Strength training"), plain.activities.map { it.name })
    }

    @Test
    fun `activities are counted by days, with their total time, and keep no source`() {
        val moved = Moving.of(
            (1..3).map(::d),
            mapOf(d(1) to listOf(workout(1, "Running", 30))),
            mapOf(d(2) to listOf("Running"), d(3) to listOf("Yoga")),
        )
        val counts = BodyPatterns.activities(moved.values)
        assertEquals(ActivityCount("Running", ActivityKind.RUNNING, listOf(d(1), d(2)), minutes = 30), counts[0])
        assertEquals(ActivityCount("Yoga", ActivityKind.YOGA, listOf(d(3)), minutes = null), counts[1])
    }

    @Test
    fun `body sentences name no source and a day counts once`() {
        val dates = (1..16).map(::d)
        val moved = Moving.of(
            dates,
            mapOf(d(1) to listOf(workout(1, "Strength training", 45)), d(3) to listOf(workout(3, "Strength training", 40))),
            mapOf(d(2) to listOf("Gym"), d(14) to listOf("Gym", "Walking")),
        )
        val summary = BodyPatterns.of(dates, emptyMap(), moved, emptyMap(), emptyMap(), healthConnectSince = d(1))
        assertEquals("You moved on 4 of 16 days, most often strength training.", BodyWords.moved(summary))
        assertEquals(
            "On the 14th you did gym and walking: both activities count, and the day counts once in Days you moved.",
            BodyWords.bothCount(summary),
        )
        assertEquals(
            "From Health Connect and your writing together. A day counts once, however many activities it had.",
            BodyWords.coverage(RecapPeriod.Month(java.time.YearMonth.of(2026, 11)), summary, null),
        )
        listOf(BodyWords.moved(summary), BodyWords.bothCount(summary)!!).forEach {
            assertTrue(it, !it.contains("Health Connect") && !it.contains("only in your writing"))
        }
    }

    @Test
    fun `the week's cycle sentence matches its cells`() {
        fun info(phase: CyclePhase, day: Int, fertile: Boolean = false, ovulation: Boolean = false) =
            CycleDayInfo(phase, day, fertile = fertile, ovulation = ovulation)
        val monday = LocalDate.of(2026, 11, 9)
        val cycle = mapOf(
            monday to info(CyclePhase.FOLLICULAR, 13, fertile = true),
            monday.plusDays(1) to info(CyclePhase.FOLLICULAR, 14, fertile = true),
            monday.plusDays(2) to info(CyclePhase.FOLLICULAR, 15, fertile = true, ovulation = true),
        ) + (3L..6L).associate { monday.plusDays(it) to info(CyclePhase.LUTEAL, 13 + it.toInt()) }
        assertEquals(
            "Monday to Wednesday were the end of your follicular phase, in the fertile window, with estimated ovulation " +
                "on Wednesday. Thursday to Sunday were luteal.",
            BodyWords.cycleLine(cycle),
        )
    }

    // Mood groups and words

    @Test
    fun `moved days are held against the other days with a mood, needing two on each side`() {
        val dates = (1..5).map(::d)
        val moods = mapOf(d(1) to Mood.GREAT, d(2) to Mood.GOOD, d(3) to Mood.BAD, d(4) to Mood.NEUTRAL)
        val moved = Moving.of(dates, mapOf(d(1) to listOf(workout(1, "Running", 30)), d(2) to listOf(workout(2, "Yoga", 30))), emptyMap())
        val summary = BodyPatterns.of(dates, moods, moved, emptyMap(), emptyMap(), healthConnectSince = d(1))

        val (movedGroup, other) = summary.movedVsOther
        assertEquals(2, movedGroup.count)
        assertEquals(Mood.GREAT, movedGroup.average!!.mood) // 4.5 rounds up
        assertEquals(2, other.count)
        assertEquals(4, summary.moodDays)
        assertEquals(2, summary.movedDays)

        val oneOther = BodyPatterns.of(dates, moods - d(4), moved, emptyMap(), emptyMap(), null)
        assertNull("one day is too few", oneOther.movedVsOther[1].average)
    }

    @Test
    fun `active calories fall into the same three groups on every scale`() {
        val dates = (1..6).map(::d)
        val kcal = mapOf(d(1) to 500, d(2) to 351, d(3) to 350, d(4) to 150, d(5) to 149, d(6) to 20)
        val summary = BodyPatterns.of(dates, dates.associateWith { Mood.GOOD }, emptyMap(), kcal, emptyMap(), null)
        assertEquals(listOf(2, 2, 2), summary.kcalGroups.map { it.count })
        assertEquals("Over 350 kcal", summary.kcalGroups[0].label)
    }

    @Test
    fun `relative words switch at 0·2 and 0·6`() {
        assertEquals("about your usual", MoodWords.relative(3.19, 3.0))
        assertEquals("a little above your usual", MoodWords.relative(3.2, 3.0))
        assertEquals("a little below your usual", MoodWords.relative(2.41, 3.0))
        assertEquals("below your usual", MoodWords.relative(2.4, 3.0))
        assertEquals("above your usual", MoodWords.relative(4.0, 3.0))
        assertEquals("1 day · too few days to show", MoodWords.subLine(1, null, null))
    }

    @Test
    fun `phases count only days in complete cycles, and their days add up to the mood days`() {
        val dates = (1..10).map(::d)
        val cycle = dates.associateWith { date ->
            when {
                date.dayOfMonth <= 3 -> CycleDayInfo(CyclePhase.PERIOD, date.dayOfMonth, periodDay = date.dayOfMonth, complete = true)
                date.dayOfMonth <= 7 -> CycleDayInfo(CyclePhase.FOLLICULAR, date.dayOfMonth, fertile = date.dayOfMonth >= 6, complete = true)
                else -> CycleDayInfo(CyclePhase.LUTEAL, date.dayOfMonth, complete = false)
            }
        }
        val moods = dates.associateWith { Mood.GOOD }
        val summary = BodyPatterns.of(dates, moods, emptyMap(), emptyMap(), cycle, null, completeCycles = 1)
        val byRow = summary.phases.associateBy { it.row }
        assertEquals(3, byRow.getValue(PhaseRow.PERIOD).moodDays)
        assertEquals(4, byRow.getValue(PhaseRow.FOLLICULAR).moodDays)
        assertEquals(2, byRow.getValue(PhaseRow.FERTILE).moodDays)
        assertEquals("a cycle still going is not counted", 0, byRow.getValue(PhaseRow.LUTEAL).moodDays)
        // The fertile window sits inside follicular, so it is not added again.
        assertEquals(7, summary.phases.filter { it.row != PhaseRow.FERTILE }.sumOf { it.moodDays })
    }

    @Test
    fun `a period with nothing to show is empty`() {
        val dates = (1..3).map(::d)
        assertTrue(BodyPatterns.of(dates, dates.associateWith { Mood.GOOD }, emptyMap(), emptyMap(), emptyMap(), null).isEmpty)
    }

    // The health line

    @Test
    fun `the health line names the longest workout and the steps, and today says so far`() {
        val workouts = listOf(workout(16, "Walking", 20), workout(16, "Strength training", 45))
        val health = com.onedayonesecond.data.HealthDay(d(16), activeKcal = 400, steps = 11240, readAt = 0)
        val line = HealthLine.of(workouts, health, isToday = false, locale = java.util.Locale.US)!!
        assertEquals("45 min strength training · 11,240 steps", line.text)
        assertEquals(WorkoutIcon.STRENGTH, line.icon)
        assertEquals("From Health Connect: 45 min strength training · 11,240 steps", line.description)
        assertEquals("So far: 11,240 steps", HealthLine.of(emptyList(), health, isToday = true, locale = java.util.Locale.US)!!.text)
        assertNull(HealthLine.of(emptyList(), null, isToday = true))
    }
}
