package com.wa.beastclient.data.db

import android.app.Application
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Tests Part A3.9 WorkManager scheduling, constraints, and worker execution. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DbMaintenanceWorkerTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().build()
        )
    }

    @Test
    fun periodicRequestRequiresChargingAndIdleWeeklyWithoutNetwork() {
        val request = DbMaintenanceScheduler.buildPeriodicRequest()
        val spec = request.workSpec
        assertTrue(spec.constraints.requiresCharging())
        assertTrue(spec.constraints.requiresDeviceIdle())
        assertEquals(NetworkType.NOT_REQUIRED, spec.constraints.requiredNetworkType)
        assertEquals(TimeUnit.DAYS.toMillis(7), spec.intervalDuration)
        assertEquals(TimeUnit.HOURS.toMillis(12), spec.flexDuration)
    }

    @Test
    fun scheduleWeeklyEnqueuesUniquePeriodicWorkAndKeepsExistingSchedule() {
        DbMaintenanceScheduler.scheduleWeekly(app)
        val firstInfos = WorkManager.getInstance(app)
            .getWorkInfosForUniqueWork(DbMaintenanceScheduler.UNIQUE_WORK_NAME)
            .get()
        assertEquals(1, firstInfos.size)
        val firstId = firstInfos.single().id
        assertEquals(WorkInfo.State.ENQUEUED, firstInfos.single().state)
        assertTrue(firstInfos.single().constraints.requiresCharging())
        assertTrue(firstInfos.single().constraints.requiresDeviceIdle())

        // Re-scheduling on subsequent app starts must KEEP the existing periodic work.
        DbMaintenanceScheduler.scheduleWeekly(app)
        val secondInfos = WorkManager.getInstance(app)
            .getWorkInfosForUniqueWork(DbMaintenanceScheduler.UNIQUE_WORK_NAME)
            .get()
        assertEquals(1, secondInfos.size)
        assertEquals(firstId, secondInfos.single().id)
    }

    @Test
    fun workerRunsMaintenanceAndReturnsSuccess() = runBlocking {
        val worker = TestListenableWorkerBuilder<DbMaintenanceWorker>(app).build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        WaUiDatabase.closeAndResetInstance()
    }
}
