package com.wa.beastclient.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabaseLockedException
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker that runs [DbMaintenance] once a week while the phone is charging and idle
 * (Part A3.9). Never opens network connections or touches WhatsApp servers.
 */
class DbMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = WaUiDatabase.getInstance(applicationContext)
            val report = DbMaintenance.run(applicationContext, db)
            Log.i(
                TAG,
                "Weekly maintenance done in ${report.durationMs}ms: " +
                    "missingMediaRefs=${report.clearedMissingMediaRefs}, " +
                    "orphanChildRows=${report.prunedOrphanChildRows}, " +
                    "orphanMediaFiles=${report.prunedOrphanMediaFiles}, " +
                    "freedBytes=${report.freedBytes}, " +
                    "ftsSegments=${report.ftsSegmentsBefore}->${report.ftsSegmentsAfter}, " +
                    "pragmaOptimize=${report.ranPragmaOptimize}, " +
                    "skippedLowSpace=${report.skippedHeavySqlDueToLowSpace}"
            )
            Result.success()
        } catch (locked: SQLiteDatabaseLockedException) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Log.w(TAG, "DB locked during maintenance (attempt ${runAttemptCount + 1}); retrying", locked)
                Result.retry()
            } else {
                Log.e(TAG, "DB remained locked across $MAX_RETRY_ATTEMPTS maintenance attempts", locked)
                Result.failure()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // WorkManager stopped us (charger unplugged, phone in use). Let it see the cancel;
            // the job is safe to stop anywhere and simply runs again next window.
            throw cancelled
        } catch (t: Throwable) {
            Log.e(TAG, "Weekly maintenance failed", t)
            Result.failure()
        }
    }

    companion object {
        private const val TAG = "DbMaintenanceWorker"
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}

/** Schedules weekly charging+idle database maintenance without blocking app startup. */
object DbMaintenanceScheduler {
    const val UNIQUE_WORK_NAME = "wupp_weekly_db_maintenance"
    private const val REPEAT_INTERVAL_DAYS = 7L
    private const val FLEX_INTERVAL_HOURS = 12L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun buildConstraints(): Constraints = Constraints.Builder()
        .setRequiresCharging(true)
        .setRequiresDeviceIdle(true)
        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
        .build()

    fun buildPeriodicRequest(): PeriodicWorkRequest =
        PeriodicWorkRequestBuilder<DbMaintenanceWorker>(
            REPEAT_INTERVAL_DAYS,
            TimeUnit.DAYS,
            FLEX_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(buildConstraints())
            .addTag(UNIQUE_WORK_NAME)
            .build()

    fun scheduleWeekly(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                buildPeriodicRequest()
            )
        }
    }

    fun scheduleWeeklyAsync(context: Context) {
        val appCtx = context.applicationContext
        scope.launch { scheduleWeekly(appCtx) }
    }
}
