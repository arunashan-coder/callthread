package com.callthread.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.callthread.app.AppGraph
import com.callthread.app.R
import com.callthread.app.sync.granted
import com.callthread.app.ui.MainActivity
import com.callthread.core.Analytics
import com.callthread.core.Fmt
import com.callthread.core.PeriodPreset
import com.callthread.core.Periods
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Periodic safety-net sync. OEM battery managers (including vivo's) may delay it; the app also syncs on open. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val g = AppGraph.get(applicationContext)
        if (!g.prefs.callLogEnabled && !g.prefs.contactsEnabled) return Result.success()
        g.repo.syncNow("background")
        return Result.success()
    }
}

/** Follow-up reminders you switched on. Lock-screen text is private ("1 reminder"), details only after unlock. */
class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val g = AppGraph.get(applicationContext)
        if (!g.prefs.notifyFollowUps) return Result.success()
        val now = System.currentTimeMillis()
        if (Notifier.inQuietHours(g.prefs.quietStartMin, g.prefs.quietEndMin)) return Result.success()
        val due = g.db.work().dueReminders(now).filter { it.snoozeUntil == null || it.snoozeUntil <= now }
        if (due.isNotEmpty()) Notifier.post(applicationContext, Notifier.CH_FOLLOWUPS, 101,
            "${due.size} follow-up${if (due.size > 1) "s" else ""} due", due.take(3).joinToString("\n") { it.title }, "Follow-ups due")
        return Result.success()
    }
}

/** Optional weekly digest, computed on the phone. Never emailed or uploaded. */
class DigestWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val g = AppGraph.get(applicationContext)
        if (!g.prefs.notifyDigest) return Result.success()
        // Facts load asynchronously after process start; wait briefly for the first emission.
        val facts = kotlinx.coroutines.withTimeoutOrNull(10_000) { g.repo.facts.first { it.isNotEmpty() } } ?: return Result.success()
        val zone = g.prefs.zone()
        val p = Periods.resolve(PeriodPreset.LAST_WEEK, System.currentTimeMillis(), zone, g.prefs.weekStart)
        val d = Analytics.dashboard(facts, p, g.prefs.workHours(), zone)
        Notifier.post(applicationContext, Notifier.CH_DIGEST, 102, "Your week on calls",
            "${d.events} call events, ${Fmt.duration(d.talkSec)} talk time, ${d.missed} missed.", "Weekly digest ready")
        return Result.success()
    }
}

object Workers {
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).build())
        wm.enqueueUniquePeriodicWork("reminders", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ReminderWorker>(30, TimeUnit.MINUTES).build())
        wm.enqueueUniquePeriodicWork("digest", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<DigestWorker>(7, TimeUnit.DAYS).build())
    }

    fun syncSoon(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(3, TimeUnit.SECONDS).build())
    }
}

/** Watches the call log while the app process is alive, so new calls appear within seconds. */
class CallLogWatcher(private val context: Context) {
    private var observer: ContentObserver? = null
    fun start() {
        if (observer != null || !context.granted(Manifest.permission.READ_CALL_LOG)) return
        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { Workers.syncSoon(context) }
        }.also { runCatching { context.contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, it) } }
    }
    fun stop() { observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }; observer = null }
}

object Notifier {
    const val CH_FOLLOWUPS = "followups"
    const val CH_DIGEST = "digest"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH_FOLLOWUPS, context.getString(R.string.channel_followups), NotificationManager.IMPORTANCE_DEFAULT).apply {
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE })
        nm.createNotificationChannel(NotificationChannel(CH_DIGEST, context.getString(R.string.channel_digest), NotificationManager.IMPORTANCE_LOW).apply {
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE })
    }

    fun inQuietHours(startMin: Int, endMin: Int): Boolean {
        val t = LocalTime.now().let { it.hour * 60 + it.minute }
        return if (startMin <= endMin) t in startMin until endMin else t >= startMin || t < endMin
    }

    fun post(context: Context, channel: String, id: Int, title: String, text: String, publicTitle: String) {
        if (!context.granted(Manifest.permission.POST_NOTIFICATIONS) && android.os.Build.VERSION.SDK_INT >= 33) return
        val pi = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pub = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_stat_callthread).setContentTitle(publicTitle).setContentText("Open CallThread to see details").build()
        val n = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_stat_callthread).setContentTitle(title)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(pub).build()
        try { NotificationManagerCompat.from(context).notify(id, n) } catch (e: SecurityException) { }
    }
}
