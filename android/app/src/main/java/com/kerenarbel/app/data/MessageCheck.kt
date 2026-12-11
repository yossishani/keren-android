package com.kerenarbel.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kerenarbel.app.App
import com.kerenarbel.app.R
import com.kerenarbel.app.ui.MainActivity
import java.util.concurrent.TimeUnit

/**
 * Messages from Keren (the API's broadcasts) as notifications, with no push service: every few hours, when there
 * is a network, the app asks /messages what is newer than the last one it saw. Phase 4 can add real push (FCM);
 * this stays as the fallback. The first check only records where things stand - a new install is not greeted
 * with every old message.
 */
object MessageCheck {
    private const val WORK = "messages-check"
    private const val CHANNEL = "messages"
    private const val PREFS = "messages"
    private const val SEEN = "seen_date"        // the newest message date already shown or notified (ISO, UTC)

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<MessageWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** The messages screen showed these: no notification for them later. */
    fun markSeen(ctx: Context, messages: List<Message>) {
        val newest = messages.maxOfOrNull { it.date } ?: return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if ((p.getString(SEEN, null) ?: "") < newest) p.edit().putString(SEEN, newest).apply()
    }

    internal suspend fun check(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = p.getString(SEEN, null)
        val list = App.of(ctx).api.messages(since = seen, fresh = true)
        if (list.isEmpty()) {
            if (seen == null) p.edit().putString(SEEN, "1970-01-01T00:00:00Z").apply()
            return
        }
        val fresh = if (seen == null) emptyList() else list.filter { it.date > seen }
        fresh.take(3).forEach { notify(ctx, it) }
        markSeen(ctx, list)
    }

    private fun notify(ctx: Context, m: Message) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "הודעות מקרן", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = Intent(ctx, MainActivity::class.java)
            .putExtra("open", "messages")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(ctx, m.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(m.title)
            .setContentText(m.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(m.id.hashCode(), n)
    }
}

class MessageWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        MessageCheck.check(applicationContext)
        Result.success()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Result.retry()
    }
}
