package com.laul.lauwell.core.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Plans the reminders again every [PlanEvery], so the [ReminderEngine.Horizon] (two days) always stays ahead, even
 * when the app is not opened. Alarms do the timing; this only keeps them set.
 */
class ReminderPlanWorker(
    context: Context,
    params: WorkerParameters,
    private val engine: ReminderEngine,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        engine.plan()
        return Result.success()
    }

    companion object {
        private const val WorkName = "reminder-plan"
        private const val PlanEvery = 12L

        /** Keeps one periodic run queued; a second call changes nothing. */
        fun keepScheduled(workManager: WorkManager) {
            val work = PeriodicWorkRequestBuilder<ReminderPlanWorker>(PlanEvery, TimeUnit.HOURS).build()
            workManager.enqueueUniquePeriodicWork(WorkName, ExistingPeriodicWorkPolicy.KEEP, work)
        }
    }
}

/** Builds [ReminderPlanWorker] with the engine from the `AppContainer`; `null` for any other class. */
class ReminderPlanWorkerFactory(private val engine: () -> ReminderEngine) : WorkerFactory() {

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        ReminderPlanWorker::class.java.name -> ReminderPlanWorker(appContext, workerParameters, engine())
        else -> null
    }
}
