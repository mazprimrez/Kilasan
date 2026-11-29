package com.onedayonesecond.health

import com.onedayonesecond.data.BodyRepository
import com.onedayonesecond.data.JournalPrefs
import com.onedayonesecond.journal.CycleCalculator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Keeps Kilasan's copy of Health Connect up to date, and Health Connect's copy of the
 * period days marked in Kilasan. Runs when the app comes to the front and once a day
 * in the background (where reading in the background was allowed). Safe to call often:
 * it reads only since the last time, plus a week, because apps like Health Sync write
 * workouts hours after they happened.
 */
class HealthSync(
    private val source: HealthData,
    private val body: BodyRepository,
    private val prefs: JournalPrefs,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

    enum class Result {
        DONE,
        UNAVAILABLE,

        /** Nothing was allowed, or every permission was taken back. */
        NO_PERMISSION,

        /** Asked to read with the app closed, which was not allowed. Nothing was read. */
        NOT_IN_BACKGROUND,

        /** Health Connect said no this time (busy, or a permission taken back meanwhile). Try later. */
        FAILED,
    }

    private val mutex = Mutex()

    /** [sync], unless the last one was less than [SYNC_EVERY_MS] ago. For each time the app comes to the front. */
    suspend fun syncIfDue(): Result {
        val last = prefs.lastHealthSyncAt.first()
        if (last != null && now() - last < SYNC_EVERY_MS && prefs.periodPush.first() == null) return Result.DONE
        return sync(foreground = true)
    }

    /**
     * @param foreground whether the app is on screen. With it closed, Health Connect only
     * answers if reading in the background was allowed.
     */
    suspend fun sync(foreground: Boolean): Result = mutex.withLock {
        if (source.status() != HealthConnectStatus.AVAILABLE) return Result.UNAVAILABLE
        val granted = try {
            source.grantedPermissions()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.FAILED
        }
        val allowed = source.accessOf(granted)
        if (!allowed.any) return Result.NO_PERMISSION
        if (!foreground && !source.canReadInBackground(granted)) return Result.NOT_IN_BACKGROUND
        val cycleOn = prefs.cycleEnabled.first()
        // Period days are read only while the cycle is switched on.
        val access = allowed.copy(cycle = allowed.cycle && cycleOn, writeCycle = allowed.writeCycle && cycleOn)

        val zone = zone()
        val started = now()
        val today = Instant.ofEpochMilli(started).atZone(zone).toLocalDate()
        prefs.setHealthConnectSinceIfUnset(today)
        val last = prefs.lastHealthSyncAt.first()
        val from = if (last == null) {
            // Without the history permission Health Connect returns only the last 30 days.
            today.minusDays(if (source.canReadHistory(granted)) FIRST_READ_DAYS else WITHOUT_HISTORY_DAYS)
        } else {
            Instant.ofEpochMilli(last).atZone(zone).toLocalDate().minusDays(OVERLAP_DAYS).coerceAtMost(today)
        }

        try {
            for ((chunkFrom, chunkTo) in chunks(from, today)) {
                val read = source.read(chunkFrom, chunkTo, access, zone)
                val workouts = HealthDaysBuilder.workouts(read.sessions, zone)
                val health = HealthDaysBuilder.days(chunkFrom, chunkTo, read.kcal, read.steps, started)
                val periods = if (access.cycle) HealthDaysBuilder.periodDays(read.periods, read.flows, zone) else null
                val replaced = body.replaceFromHealthConnect(chunkFrom, chunkTo, health, workouts, periods)
                // Kilasan's own record for a day Health Connect now has from another app goes.
                if (replaced.isNotEmpty()) prefs.addPeriodPush(replaced.min(), replaced.max())
            }
            if (access.writeCycle) pushMarkedDays(zone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // SecurityException (a permission taken back mid-read), RemoteException,
            // IllegalStateException when Health Connect is busy: all "try again later".
            return Result.FAILED
        }
        prefs.setLastHealthSyncAt(started)
        Result.DONE
    }

    /**
     * Writes the days marked in Kilasan that count (no period from Health Connect near
     * them) to Health Connect, for the days waiting since the last time. The range grows
     * to whole periods, so a period record is never cut in two.
     */
    private suspend fun pushMarkedDays(zone: ZoneId) {
        val waiting = prefs.periodPush.first() ?: return
        val all = body.allPeriodDays()
        val counted = CycleCalculator.effective(all).keys
        val marked = all.filter { it.markedHere && it.date in counted }.associate { it.date to it.flow }
        var from = waiting.start.minusDays(2)
        var to = waiting.endInclusive.plusDays(2)
        for (run in HealthDaysBuilder.runs(marked.keys)) {
            if (!run.endInclusive.isBefore(from) && !run.start.isAfter(to)) {
                from = minOf(from, run.start)
                to = maxOf(to, run.endInclusive)
            }
        }
        val days = marked.filterKeys { !it.isBefore(from) && !it.isAfter(to) }
        val ids = source.writeOwnPeriods(from, to, days, zone)
        body.setRecordIds(all.filter { it.markedHere && !it.date.isBefore(from) && !it.date.isAfter(to) }.associate { it.date to ids[it.date] })
        prefs.periodPushDone(waiting)
    }

    /** Marks [from]..[to] as changed in Kilasan, to be written to Health Connect on the next sync. */
    suspend fun periodDaysChanged(from: LocalDate, to: LocalDate) = prefs.addPeriodPush(from, to)

    companion object {
        /** How far back the first read goes. Health Connect gives only 30 days unless reading history was allowed. */
        const val FIRST_READ_DAYS = 365L

        /** Days read again each time, for workouts written late. */
        const val OVERLAP_DAYS = 7L

        private const val WITHOUT_HISTORY_DAYS = 29L

        const val SYNC_EVERY_MS = 15 * 60 * 1000L

        private const val CHUNK_DAYS = 31L

        /** [from]..[to] in pieces of at most [CHUNK_DAYS] days, oldest first. */
        fun chunks(from: LocalDate, to: LocalDate): List<Pair<LocalDate, LocalDate>> {
            val pieces = mutableListOf<Pair<LocalDate, LocalDate>>()
            var start = from
            while (!start.isAfter(to)) {
                val end = start.plusDays(CHUNK_DAYS - 1).coerceAtMost(to)
                pieces += start to end
                start = end.plusDays(1)
            }
            return pieces
        }
    }
}
