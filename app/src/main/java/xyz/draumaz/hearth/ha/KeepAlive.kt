package xyz.draumaz.hearth.ha

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import xyz.draumaz.hearth.HearthApp

/**
 * Keeps the process alive while a background action finishes: a Quick Settings tap, say, whose
 * call is still connecting when the shade closes. SystemUI's binding to a tile doesn't raise
 * the process's priority, so with nothing on screen it's cached, and Android's freezer stops it
 * within seconds: the call stalls mid-connect until the app is next opened. An expedited job
 * (allowed from the background, with network, never frozen) covers the action until it's done.
 */
object KeepAlive {
    private const val TAG = "KeepAlive"
    private const val JobId = 0x4B41 // "KA"

    private val busy = MutableStateFlow(0)

    /** Whether the job is up; it waits out every action begun meanwhile, so one is enough. */
    @Volatile internal var running = false

    suspend fun <T> during(context: Context, block: suspend () -> T): T {
        busy.update { it + 1 }
        if (!running) schedule(context.applicationContext)
        try {
            return block()
        } finally {
            busy.update { it - 1 }
        }
    }

    private fun schedule(context: Context) {
        // Expedited jobs arrived in 12; 11 doesn't freeze cached apps by default anyway.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val job = JobInfo.Builder(JobId, ComponentName(context, KeepAliveJobService::class.java))
            .setExpedited(true)
            .build()
        try {
            scheduler.schedule(job)
        } catch (e: Exception) {
            // Out of expedited quota, most likely: the action still runs, just unprotected.
            Log.w(TAG, "Couldn't schedule keep-alive job", e)
        }
    }

    internal suspend fun awaitIdle() {
        busy.first { it == 0 }
    }

    internal val isBusy: Boolean get() = busy.value > 0
}

/** The job behind [KeepAlive]: runs until no action is left. */
class KeepAliveJobService : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        KeepAlive.running = true
        work = (application as HearthApp).appScope.launch {
            try {
                withTimeoutOrNull(MaxRunMs) {
                    while (true) {
                        KeepAlive.awaitIdle()
                        KeepAlive.running = false
                        // An action that began just as the last one ended saw the job still up and
                        // didn't schedule another: keep covering it.
                        if (!KeepAlive.isBusy) break
                        KeepAlive.running = true
                    }
                }
            } finally {
                KeepAlive.running = false
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        KeepAlive.running = false
        work?.cancel()
        return false
    }

    private companion object {
        const val MaxRunMs = 60_000L
    }
}
