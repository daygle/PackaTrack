package com.packatrack.sync

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.packatrack.data.di.DataEntryPoint
import com.packatrack.notify.Notifier
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import java.util.Calendar
import java.util.concurrent.TimeUnit

class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, DataEntryPoint::class.java)
        val repo = entryPoint.repository()
        val prefs = entryPoint.prefs()

        // Adaptive Sync: Skip during quiet hours (11 PM - 7 AM) or low battery (<15%) to save power.
        val quietMs = quietHoursRemainingMs(Calendar.getInstance())
        if (quietMs > 0) {
            // A daily schedule comes round at about the same hour, so one that lands at night would
            // be skipped every time. Shorter schedules simply run again in the morning.
            if (prefs.syncIntervalHours > QUIET_HOURS_LENGTH) {
                scheduleAfterQuietHours(applicationContext, quietMs, prefs.wifiOnlySync)
            }
            return Result.success()
        }

        // The catch-up keeps the network constraint it was queued with, so Wi-Fi-only switched on
        // since then has to be honoured here.
        if (CATCH_UP_TAG in tags && prefs.wifiOnlySync && isNetworkMetered()) return Result.retry()

        val batteryStatus = applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level != -1 && scale != -1) {
            val pct = level / scale.toFloat()
            if (pct < 0.15f) return Result.success()
        }

        return try {
            Notifier.postChanges(applicationContext, repo.refreshAll())
            Result.success()
        } catch (e: CancellationException) {
            // WorkManager stopped the job (constraints lost, app updated): let it see that, rather
            // than reporting a retry for work that was cancelled on purpose.
            throw e
        } catch (e: Exception) {
            Log.e("SyncWorker", "Background sync failed", e)
            Result.retry()
        }
    }

    private fun isNetworkMetered(): Boolean =
        applicationContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true

    companion object {
        private const val CATCH_UP_TAG = "packatrack-catch-up"
        private const val QUIET_START_HOUR = 23
        private const val QUIET_END_HOUR = 7
        private const val QUIET_HOURS_LENGTH = 24 - QUIET_START_HOUR + QUIET_END_HOUR

        fun schedule(context: Context, intervalHours: Int, wifiOnly: Boolean = false) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(
                intervalHours.toLong().coerceIn(1, 48), TimeUnit.HOURS,
            )
                .setConstraints(networkConstraint(wifiOnly))
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "packatrack-periodic-sync",
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        /** One catch-up sync for a run that quiet hours skipped. */
        private fun scheduleAfterQuietHours(context: Context, delayMs: Long, wifiOnly: Boolean) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "packatrack-morning-sync",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .addTag(CATCH_UP_TAG)
                    .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                    .setConstraints(networkConstraint(wifiOnly))
                    .build(),
            )
        }

        private fun networkConstraint(wifiOnly: Boolean) = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        /** How long quiet hours still last at [now], or 0 outside them. */
        internal fun quietHoursRemainingMs(now: Calendar): Long {
            val hour = now.get(Calendar.HOUR_OF_DAY)
            if (hour in QUIET_END_HOUR until QUIET_START_HOUR) return 0
            val end = (now.clone() as Calendar).apply {
                if (hour >= QUIET_START_HOUR) add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, QUIET_END_HOUR)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return end.timeInMillis - now.timeInMillis
        }
    }
}
