package com.pynb.app.data

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OtaUpdateScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun syncSchedule(enabled: Boolean) {
        if (enabled) schedule() else cancel()
    }

    fun schedule() {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) != null) return
        val jobInfo = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, OtaUpdateJobService::class.java),
        )
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(CHECK_INTERVAL_MS)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(jobInfo) }
    }

    fun cancel() {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }

    companion object {
        private const val JOB_ID = 4201
        private val CHECK_INTERVAL_MS = TimeUnit.HOURS.toMillis(12)
    }
}
