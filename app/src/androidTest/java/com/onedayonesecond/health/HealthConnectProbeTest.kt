package com.onedayonesecond.health

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads the phone's real Health Connect data the way a sync does, and only prints what
 * it would keep. It writes nothing: not to Health Connect, not to Kilasan's database or
 * settings. Skipped where Health Connect is missing or nothing was allowed, so it is
 * harmless on the emulator. Read the result with `adb logcat -s HealthConnectProbe`.
 */
@RunWith(AndroidJUnit4::class)
class HealthConnectProbeTest {

    @Test
    fun readsTheLast30DaysWithoutWritingAnything() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = HealthConnectSource(context)
        log("status ${source.status()}")
        assumeTrue(source.status() == HealthConnectStatus.AVAILABLE)

        val granted = source.grantedPermissions()
        val access = source.accessOf(granted)
        log("granted ${granted.sorted()}")
        log("access $access, history ${source.canReadHistory(granted)}, background ${source.canReadInBackground(granted)}")
        assumeTrue(access.any)

        val zone = ZoneId.systemDefault()
        val to = LocalDate.now(zone)
        val from = to.minusDays(29)
        val read = source.read(from, to, access, zone)
        log("raw: ${read.sessions.size} sessions, ${read.kcal.size} kcal days, ${read.steps.size} step days, " +
            "${read.periods.size} periods, ${read.flows.size} flows")

        val workouts = HealthDaysBuilder.workouts(read.sessions, zone)
        workouts.forEach { log("${it.date}  ${it.type} ${it.minutes}min  from ${it.source}") }
        val days = HealthDaysBuilder.days(from, to, read.kcal, read.steps, System.currentTimeMillis())
        days.forEach { log("${it.date}  kcal=${it.activeKcal}  steps=${it.steps}") }
        HealthDaysBuilder.periodDays(read.periods, read.flows, zone).toSortedMap().forEach { (date, day) -> log("$date  period ${day.flow}") }
        log("done: ${days.size} days with data")
    }

    private fun log(message: String) {
        Log.i(TAG, message)
    }

    private companion object {
        const val TAG = "HealthConnectProbe"
    }
}
