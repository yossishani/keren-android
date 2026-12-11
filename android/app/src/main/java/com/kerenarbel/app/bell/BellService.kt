package com.kerenarbel.app.bell

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.kerenarbel.app.App
import com.kerenarbel.app.R
import com.kerenarbel.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class BellSound(val res: Int, val label: String) {
    BOWL(R.raw.bell_bowl, "קערה"),
    HIGH(R.raw.bell_high, "פעמון גבוה"),
    DEEP(R.raw.bell_deep, "קערה עמוקה"),
}

/** One sit: a quiet lead-in, the start bell, interval bells, the end bell (three strikes). */
data class BellSettings(
    val minutes: Int = 20,
    val intervalMinutes: Int = 0,      // 0 = none
    val prepSeconds: Int = 10,
    val sound: BellSound = BellSound.BOWL,
) {
    companion object {
        fun load(ctx: Context) = ctx.getSharedPreferences("bell", Context.MODE_PRIVATE).let { p ->
            BellSettings(
                p.getInt("minutes", 20), p.getInt("interval", 0), p.getInt("prep", 10),
                runCatching { BellSound.valueOf(p.getString("sound", "BOWL")!!) }.getOrDefault(BellSound.BOWL),
            )
        }
    }

    fun save(ctx: Context) = ctx.getSharedPreferences("bell", Context.MODE_PRIVATE).edit()
        .putInt("minutes", minutes).putInt("interval", intervalMinutes).putInt("prep", prepSeconds).putString("sound", sound.name).apply()
}

data class BellRun(val settings: BellSettings, val phase: Phase, val remainingSec: Int, val totalSec: Int) {
    enum class Phase { PREPARING, SITTING, DONE }
}

/**
 * The meditation bell (owner item 4). A foreground service with a partial wake lock, so the bells ring on time
 * with the screen off and the phone in a pocket; time is measured on the elapsed-real-time clock, not by counting
 * ticks. The sounds are the app's own (tools/make-bells.py).
 */
class BellService : Service() {
    companion object {
        private val _run = MutableStateFlow<BellRun?>(null)
        val run: StateFlow<BellRun?> = _run.asStateFlow()
        private const val CHANNEL = "bell"
        private const val NOTE_ID = 7

        fun start(ctx: Context, s: BellSettings) {
            s.save(ctx)
            ContextCompat.startForegroundService(ctx, Intent(ctx, BellService::class.java).setAction("start"))
        }

        fun stop(ctx: Context) = ctx.startService(Intent(ctx, BellService::class.java).setAction("stop"))
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private val players = mutableListOf<MediaPlayer>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            finish(completed = false)
            return START_NOT_STICKY
        }
        val s = BellSettings.load(this)
        ServiceCompat.startForeground(this, NOTE_ID, note("מתכוננים…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "keren:bell")
            .apply { acquire((s.prepSeconds + s.minutes * 60 + 60) * 1000L) }
        scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        scope.launch { sit(s) }
        return START_NOT_STICKY
    }

    private suspend fun sit(s: BellSettings) {
        val total = s.minutes * 60
        // lead-in
        val prepEnd = SystemClock.elapsedRealtime() + s.prepSeconds * 1000L
        while (scope.isActive && SystemClock.elapsedRealtime() < prepEnd) {
            val left = ((prepEnd - SystemClock.elapsedRealtime()) / 1000).toInt() + 1
            _run.value = BellRun(s, BellRun.Phase.PREPARING, left, total)
            delay(250)
        }
        ring(s.sound, 1)
        val start = SystemClock.elapsedRealtime()
        var nextInterval = if (s.intervalMinutes > 0) s.intervalMinutes * 60 else Int.MAX_VALUE
        var lastShown = -1
        while (scope.isActive) {
            val elapsed = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()
            if (elapsed >= total) break
            if (elapsed >= nextInterval) {
                ring(s.sound, 1)
                nextInterval += s.intervalMinutes * 60
            }
            val left = total - elapsed
            _run.value = BellRun(s, BellRun.Phase.SITTING, left, total)
            if (left / 60 != lastShown) {
                lastShown = left / 60
                getSystemService(NotificationManager::class.java).notify(NOTE_ID, note("נותרו ${(left + 59) / 60} דקות"))
            }
            delay(250)
        }
        ring(s.sound, 3)
        App.of(this).library.countBell(s.minutes)
        _run.value = BellRun(s, BellRun.Phase.DONE, 0, total)
        delay(12_000)                                  // let the last strike ring out
        finish(completed = true)
    }

    private suspend fun ring(sound: BellSound, times: Int) {
        repeat(times) { i ->
            val mp = MediaPlayer.create(
                this, sound.res,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                getSystemService(android.media.AudioManager::class.java).generateAudioSessionId(),
            ) ?: return
            players += mp
            mp.setOnCompletionListener { it.release(); players.remove(it) }
            mp.start()
            if (i < times - 1) delay(4_000)
        }
    }

    /** Stopped by hand: silence at once. Completed: the end bell has already rung out. */
    private fun finish(completed: Boolean) {
        scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        _run.value = null
        if (!completed) players.forEach { runCatching { it.stop() } }
        players.forEach { runCatching { it.release() } }
        players.clear()
        wake?.takeIf { it.isHeld }?.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wake?.takeIf { it.isHeld }?.release()
        players.forEach { runCatching { it.release() } }
        super.onDestroy()
    }

    private fun note(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "פעמון מדיטציה", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
        }
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).putExtra("tab", "bell"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 2, Intent(this, BellService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("מדיטציה")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "עצירה", stop)
            .build()
    }
}
