package com.onedayonesecond.journal

import com.onedayonesecond.ai.JournalAi
import com.onedayonesecond.data.JournalPrefs
import com.onedayonesecond.data.JournalRepository
import com.onedayonesecond.data.SoFarDao
import com.onedayonesecond.data.SoFarSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Keeps "… so far, in short" for the periods still going. At most one model call a day
 * per period, and only when the entries or moods changed since the last one: the
 * summary may lag a day behind, which is fine for a paragraph about the weeks so far.
 */
class SummarySoFar(
    private val journal: JournalRepository,
    private val generator: RecapGenerator,
    private val ai: JournalAi,
    private val prefs: JournalPrefs,
    private val dao: SoFarDao,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val mutex = Mutex()

    fun observe(period: RecapPeriod): Flow<SoFarSummary?> = dao.observe(period.key)

    /** Writes a new summary for [period] if it is still going, changed and the last one is a day old. */
    suspend fun refreshIfDue(period: RecapPeriod, today: LocalDate) = mutex.withLock {
        if (!ai.isConfigured || today.isAfter(period.end) || today.isBefore(period.start)) return@withLock
        val entries = journal.entriesBetween(period.start, today)
        if (entries.isEmpty()) return@withLock
        val metas = journal.metaBetween(period.start, today)
        val hash = RecapSource.hash(entries, metas.associate { it.date to it.mood })
        val existing = dao.get(period.key)
        if (existing != null && (existing.sourceHash == hash || now() - existing.writtenAt < DAY_MS)) return@withLock

        val request = RecapRequest.build(
            period = period,
            entries = entries,
            days = generator.summaries(period.start, today),
            previous = null,
            name = prefs.name.first(),
        ).put("soFar", true).put("through", today.toString())
        val text = try {
            ai.writeSummary(request).optString("summary").trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline, not deployed yet, or the model said no: the page shows the counted line alone.
            return@withLock
        }
        if (text.isNotEmpty()) dao.upsert(SoFarSummary(period.key, text, today, hash, now()))
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
