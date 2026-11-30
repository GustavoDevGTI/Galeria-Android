package com.galeria.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The joined videos being separated, shared by the screen that asked for it and the service that
 * does the work. It keeps going in the background, with a notification, like Mesclar.
 */
internal object MediaSplitJobs {
    /** What the separation did, and what Android still has to let the app finish. */
    data class Outcome(
        /** Joined videos taken apart. */
        val separated: List<Uri>,
        /** Originals in the Trash that come back only after the user's yes. */
        val restoreConsent: List<Uri>,
        /** Joined videos taken apart that still have to go to the Trash. */
        val pendingTrash: List<Uri>,
        /** Selected videos that were not joined by the app or could not be separated. */
        val failed: Int
    )

    sealed interface State {
        data object Idle : State
        data class Running(val progress: Int) : State
        data class Done(val outcome: Outcome) : State
        data class Failed(val message: String?) : State
        data object Cancelled : State
    }

    @Volatile var state: State = State.Idle
        private set
    private val listeners = CopyOnWriteArraySet<(State) -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val cancelled = AtomicBoolean(false)
    @Volatile private var pending: List<Uri>? = null
    /** Tests hold the work here to look at the progress bar before the separation ends. */
    @Volatile internal var testGate: java.util.concurrent.CountDownLatch? = null

    val watched: Boolean get() = listeners.isNotEmpty()

    fun observe(listener: (State) -> Unit) { listeners += listener; listener(state) }
    fun stopObserving(listener: (State) -> Unit) { listeners -= listener }

    /** False while another separation is still running. */
    fun start(context: Context, joined: List<Uri>): Boolean {
        if (state is State.Running || joined.isEmpty()) return false
        pending = joined
        cancelled.set(false)
        publish(State.Running(0))
        ContextCompat.startForegroundService(context, Intent(context, MediaSplitService::class.java))
        return true
    }

    fun cancel() { cancelled.set(true) }

    /** A screen read the outcome; the next separation starts clean. */
    fun acknowledge() { if (state !is State.Running) state = State.Idle }

    internal fun take(): List<Uri>? = pending.also { pending = null }
    internal fun isCancelled(): Boolean = cancelled.get()

    internal fun publish(next: State) {
        state = next
        main.post { listeners.forEach { it(next) } }
    }
}

/** Separates joined videos in the foreground, so it finishes even after the screen closes. */
class MediaSplitService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private var lastPercent = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val joined = MediaSplitJobs.take()
        if (joined == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val type = when {
            Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, progress(0), type) else startForeground(NOTIFICATION_ID, progress(0))
        executor.execute {
            val result = runCatching { separate(joined) }
            result.onSuccess { outcome ->
                MediaSplitJobs.publish(MediaSplitJobs.State.Done(outcome))
                if (!MediaSplitJobs.watched) {
                    finished(getString(if (outcome.separated.isEmpty()) R.string.separate_failed else R.string.separated))
                }
            }.onFailure { error ->
                if (error is CancellationException) {
                    MediaSplitJobs.publish(MediaSplitJobs.State.Cancelled)
                } else {
                    MediaSplitJobs.publish(MediaSplitJobs.State.Failed(error.message))
                    if (!MediaSplitJobs.watched) finished(getString(R.string.separate_failed))
                }
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** One joined video after the other; one that cannot be read does not stop the others. */
    private fun separate(joined: List<Uri>): MediaSplitJobs.Outcome {
        MediaSplitJobs.testGate?.await(30, java.util.concurrent.TimeUnit.SECONDS)
        val separated = ArrayList<Uri>()
        val consent = ArrayList<Uri>()
        val pendingTrash = ArrayList<Uri>()
        var failed = 0
        joined.forEachIndexed { index, uri ->
            if (MediaSplitJobs.isCancelled()) throw CancellationException()
            val record = MediaJoinExporter.readRecord(this, uri)?.takeIf(MediaSplitRules::separable)
            if (record == null) {
                failed++
                return@forEachIndexed
            }
            val result = try {
                MediaSplitter.split(this, uri, record,
                    { percent -> report(MediaSplitRules.queueProgress(index, joined.size, percent)) },
                    MediaSplitJobs::isCancelled)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failed++
                return@forEachIndexed
            }
            separated += uri
            consent += result.restoreNeedsConsent
            if (!result.joinedTrashed) pendingTrash += uri
        }
        report(100)
        return MediaSplitJobs.Outcome(separated, consent, pendingTrash, failed)
    }

    private fun report(percent: Int) {
        if (percent == lastPercent) return
        lastPercent = percent
        MediaSplitJobs.publish(MediaSplitJobs.State.Running(percent))
        manager().notify(NOTIFICATION_ID, progress(percent))
    }

    /** The same normal channel as Mesclar, so both sit together with the other notifications. */
    private fun channel(): String {
        if (Build.VERSION.SDK_INT >= 26) {
            manager().createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.join_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        return CHANNEL
    }

    private fun progress(percent: Int) = NotificationCompat.Builder(this, channel())
        .setSmallIcon(R.drawable.ic_join)
        .setContentTitle(getString(R.string.notification_brand))
        .setContentText(getString(R.string.separate_running))
        .setProgress(100, percent, percent == 0)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .build()

    private fun finished(title: String) {
        manager().notify(RESULT_ID, NotificationCompat.Builder(this, channel())
            .setSmallIcon(R.drawable.ic_join)
            .setContentTitle(getString(R.string.notification_brand))
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build())
    }

    private fun manager() = getSystemService(NotificationManager::class.java)

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "media_join_alerts"
        const val NOTIFICATION_ID = 4103
        const val RESULT_ID = 4104
    }
}
