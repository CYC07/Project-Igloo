// app/src/main/java/com/igloo/focusapp/service/TimerService.kt
package com.igloo.focusapp.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.igloo.focusapp.R
import com.igloo.focusapp.ui.FocusSessionActivity

class TimerService : Service() {

    companion object {
        private const val TAG = "TimerService"
        const val CHANNEL_ID = "igloo_timer"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START_TIMER = "com.igloo.focusapp.START_TIMER"
        const val ACTION_STOP_TIMER = "com.igloo.focusapp.STOP_TIMER"
        const val ACTION_TIMER_TICK = "com.igloo.focusapp.TIMER_TICK"
        const val ACTION_SESSION_COMPLETE = "com.igloo.focusapp.SESSION_COMPLETE"

        const val ACTION_UI_VISIBLE = "com.igloo.focusapp.UI_VISIBLE"
        const val ACTION_UI_HIDDEN = "com.igloo.focusapp.UI_HIDDEN"

        const val EXTRA_DURATION_MINUTES = "duration_minutes"
        const val EXTRA_MILLIS_REMAINING = "millis_remaining"
        const val EXTRA_TOTAL_MILLIS = "total_millis"

        private const val TICK_FAST_MS = 1000L   // UI visible — smooth countdown
        private const val TICK_SLOW_MS = 60_000L // UI hidden  — just check completion
    }

    private val handler = Handler(Looper.getMainLooper())
    private var endTimeMillis: Long = 0L
    private var totalDurationMillis: Long = 0L
    private var running = false
    private var uiVisible = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_TIMER -> {
                val minutes = intent.getIntExtra(EXTRA_DURATION_MINUTES, 25)
                startTimer(minutes)
            }
            ACTION_STOP_TIMER -> {
                stopTimer()
            }
            ACTION_UI_VISIBLE -> {
                uiVisible = true
                reschedule()
            }
            ACTION_UI_HIDDEN -> {
                uiVisible = false
                reschedule()
            }
        }
        return START_NOT_STICKY
    }

    private fun startTimer(minutes: Int) {
        handler.removeCallbacksAndMessages(null)
        running = true
        uiVisible = true  // activity just launched us
        totalDurationMillis = minutes * 60 * 1000L
        endTimeMillis = System.currentTimeMillis() + totalDurationMillis

        // Signal session start so AppBlockerService can activate its poller
        sendBroadcast(Intent(ACTION_START_TIMER).apply { setPackage(packageName) })

        val notification = buildNotification(totalDurationMillis)
        startForeground(NOTIFICATION_ID, notification)

        tickRunnable.run()

        Log.d(TAG, "Timer started for $minutes minutes")
    }

    /** Switch between fast/slow tick without resetting the timer. */
    private fun reschedule() {
        if (!running) return
        handler.removeCallbacksAndMessages(null)
        tickRunnable.run()
    }

    private val tickRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.currentTimeMillis()
            val remaining = (endTimeMillis - now).coerceAtLeast(0L)

            if (remaining <= 0L) {
                broadcastComplete()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
                return
            }

            if (uiVisible) {
                // Activity is on screen — broadcast every second for smooth UI
                broadcastTick(remaining)
            }
            // else: skip broadcast, nobody's listening

            val interval = if (uiVisible) TICK_FAST_MS else TICK_SLOW_MS
            handler.postDelayed(this, interval)
        }
    }

    private fun stopTimer() {
        running = false
        handler.removeCallbacksAndMessages(null)
        // Signal session end so AppBlockerService stops polling
        sendBroadcast(Intent(ACTION_STOP_TIMER).apply { setPackage(packageName) })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
        Log.d(TAG, "Timer stopped")
    }

    private fun broadcastTick(millisRemaining: Long) {
        val intent = Intent(ACTION_TIMER_TICK).apply {
            putExtra(EXTRA_MILLIS_REMAINING, millisRemaining)
            putExtra(EXTRA_TOTAL_MILLIS, totalDurationMillis)
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    private fun broadcastComplete() {
        val intent = Intent(ACTION_SESSION_COMPLETE).apply {
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Focus Timer",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows the current focus session timer"
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(millisRemaining: Long): android.app.Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, FocusSessionActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TimerService::class.java).apply { action = ACTION_STOP_TIMER },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Focus Session Active")
            .setSmallIcon(R.drawable.ic_timer_clock)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            // Let Android render the countdown natively — no manual updates needed
            .setWhen(endTimeMillis)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .addAction(R.drawable.ic_timer_clock, "Give Up", stopIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
