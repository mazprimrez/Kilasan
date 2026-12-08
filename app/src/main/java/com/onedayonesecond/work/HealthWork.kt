package com.onedayonesecond.work

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.onedayonesecond.OneDayApp
import java.time.Duration

/**
 * Reads Health Connect once a day while the app is closed, so letters and the day pages
 * have yesterday's workouts even if the app was not opened. Health Connect only answers
 * in the background where that was allowed; otherwise the job does nothing and the
 * next time the app comes to the front reads instead.
 */
object HealthWork {

    private const val DAILY = "health_sync_daily"

    fun scheduleDaily(context: Context) {
        val request = PeriodicWorkRequestBuilder<HealthSyncWorker>(Duration.ofDays(1)).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

/** Fills the last days' phone use, weather and speech pace once a day, so a week's recap has them. */
object SignalsWork {

    private const val DAILY = "life_signals_daily"

    fun scheduleDaily(context: Context) {
        val request = PeriodicWorkRequestBuilder<SignalsWorker>(Duration.ofDays(1)).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

@UnstableApi
class SignalsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as OneDayApp).container
        runCatching { container.phoneSignals.refresh() }
        return Result.success()
    }
}

@UnstableApi
class HealthSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as OneDayApp).container
        container.healthSync.sync(foreground = false)
        // Whatever Health Connect said, the daily rhythm is kept; the app reads again when opened.
        return Result.success()
    }
}
