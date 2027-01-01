package io.github.tessellators.tiler

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.DownloadManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.provider.MediaStore.Downloads
import android.provider.MediaStore.MediaColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

private const val CHANNEL = "downloads"
private const val NOTE = 1
/** Android ends a service of this kind after six hours. */
private const val LONGEST = 6 * 60 * 60 * 1000L

/**
 * Saves files from home addresses. Since Android 17, Android's own download service can't reach the home network.
 * A service, so that a large file also arrives with the screen off.
 */
class DownloadService : Service() {
    private val scope = MainScope()
    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tiler:download") }
    private val notes by lazy { getSystemService(NotificationManager::class.java) }
    private var last = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        fun extra(key: String) = intent.getStringExtra(key).orEmpty()
        val id = extra("id")
        val name = extra("name")
        last = startId
        notes.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW))
        val note = note(getString(R.string.downloading, name)).setProgress(0, 0, true).build()
        try {
            startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: IllegalStateException) {
            // The app has used up the time that Android gives such services in a day.
            tell(id, getString(R.string.download_not_started))
            if (jobs.isEmpty()) stopSelf(last)
            return START_NOT_STICKY
        }
        awake.acquire(LONGEST)
        // Undispatched, so that it also cleans up if it is cancelled at once.
        jobs[id] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                save(extra("url"), extra("page"), name, extra("agent"))
                tell(id, getString(R.string.download_saved, name), Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            } catch (e: CancellationException) { throw e
            } catch (_: SignInNeeded) { tell(id, getString(R.string.download_sign_in, name))
            } catch (_: Exception) { tell(id, getString(R.string.download_failed, name))
            } finally {
                jobs.remove(id)
                // Not if another download has been asked for in the meantime.
                if (jobs.isEmpty()) stopSelf(last)
            }
        }
        return START_NOT_STICKY
    }

    private fun note(text: String) = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(text)

    /** Says in the app what became of a download, and in a notification, which Android shows only if the user allows it. */
    private fun tell(id: String, text: String, onTap: Intent? = null) {
        news.tryEmit(text)
        val tap = onTap?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        notes.notify(id, NOTE, note(text).setContentIntent(tap).setAutoCancel(true).build())
    }

    /** The file shows up under its name only once it is complete. */
    private suspend fun save(url: String, page: String, name: String, agent: String) = withContext(Dispatchers.IO) {
        val file = contentResolver.insert(
            Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply { put(MediaColumns.DISPLAY_NAME, name); put(MediaColumns.IS_PENDING, 1) },
        ) ?: throw IOException("No place for the file")
        var complete = false
        try {
            (contentResolver.openOutputStream(file) ?: throw IOException("Can't write")).use { out ->
                SiteReader(Store(this@DownloadService)).download(url, page, agent, out) { ensureActive() }
            }
            contentResolver.update(file, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
            complete = true
        } finally { if (!complete) contentResolver.delete(file, null, null) }
    }

    override fun onTimeout(startId: Int, fgsType: Int) { tell("stopped", getString(R.string.download_stopped)); stopSelf() }

    override fun onDestroy() {
        scope.cancel()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }

    companion object {
        /** What became of each download, for the app to show. */
        val news = MutableSharedFlow<String>(extraBufferCapacity = 8)
        // Only touched on the main thread.
        private val jobs = mutableMapOf<String, Job>()

        /** Starts a download and returns how to cancel it, or null if Android does not let it start. */
        fun start(context: Context, url: String, page: String, name: String, agent: String): (() -> Unit)? {
            val id = UUID.randomUUID().toString()
            try {
                context.startForegroundService(
                    Intent(context, DownloadService::class.java)
                        .putExtra("id", id).putExtra("url", url).putExtra("page", page).putExtra("name", name).putExtra("agent", agent),
                )
            } catch (_: IllegalStateException) { return null }
            return { jobs[id]?.cancel() }
        }
    }
}
