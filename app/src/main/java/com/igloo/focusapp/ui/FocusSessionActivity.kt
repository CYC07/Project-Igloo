// app/src/main/java/com/igloo/focusapp/ui/FocusSessionActivity.kt
package com.igloo.focusapp.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.igloo.focusapp.R
import com.igloo.focusapp.data.SessionManager
import com.igloo.focusapp.databinding.ActivityFocusSessionBinding
import com.igloo.focusapp.service.TimerService
import java.util.Locale
import java.util.concurrent.TimeUnit

class FocusSessionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFocusSessionBinding
    private lateinit var sessionManager: SessionManager
    private var durationMinutes = 25
    private var totalMillis = 0L

    private var mediaPlayer: MediaPlayer? = null

    // Break tracking
    private var lastBreakAtMinute = 0          // last elapsed-minute mark we prompted at
    private var breakDialogActive = false
    private var breakCountDownTimer: CountDownTimer? = null

    companion object {
        const val EXTRA_DURATION_MINUTES = "duration_minutes"
        private const val BREAK_INTERVAL_MINUTES = 30
        private const val BREAK_DURATION_MILLIS = 5 * 60 * 1000L
    }

    private val timerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                TimerService.ACTION_TIMER_TICK -> {
                    val millisRemaining = intent.getLongExtra(TimerService.EXTRA_MILLIS_REMAINING, 0L)
                    val total = intent.getLongExtra(TimerService.EXTRA_TOTAL_MILLIS, totalMillis)
                    onTimerTick(millisRemaining, total)
                }
                TimerService.ACTION_SESSION_COMPLETE -> {
                    onSessionComplete()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFocusSessionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager.getInstance(this)

        durationMinutes = intent.getIntExtra(EXTRA_DURATION_MINUTES, 25)
        totalMillis = durationMinutes * 60 * 1000L

        setupUI()
        startTimerService()
        sessionManager.startSession(durationMinutes)
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(timerReceiver) } catch (_: IllegalArgumentException) { }
        // Tell service to slow down — no UI listening
        startService(Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_UI_HIDDEN
        })
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(TimerService.ACTION_TIMER_TICK)
            addAction(TimerService.ACTION_SESSION_COMPLETE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(timerReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(timerReceiver, filter)
        }

        // Immediately sync UI with wall clock so there's no stale display after unlock
        syncWithWallClock()
        // Tell service to tick fast — UI is listening
        startService(Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_UI_VISIBLE
        })
    }

    private fun syncWithWallClock() {
        val state = sessionManager.getSessionState()
        if (!state.isActive) return
        val now = System.currentTimeMillis()
        val remaining = (state.endTimeMillis - now).coerceAtLeast(0L)
        val total = state.durationMinutes * 60 * 1000L
        if (remaining <= 0L) {
            onSessionComplete()
        } else {
            onTimerTick(remaining, total)
        }
    }

    override fun onDestroy() {
        breakCountDownTimer?.cancel()
        releaseSound()
        super.onDestroy()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        showGiveUpDialog()
    }

    private fun setupUI() {
        binding.tvTimerDuration.text = getString(R.string.focus_session_title, durationMinutes)
        binding.tvCountdown.text = formatTime(totalMillis)
        binding.progressCircular.max = 100
        binding.progressCircular.progress = 0
        loadBear(R.drawable.building)
        updateMotivationalText(0)

        binding.btnGiveUp.setOnClickListener { showGiveUpDialog() }
    }

    private fun startTimerService() {
        val intent = Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_START_TIMER
            putExtra(TimerService.EXTRA_DURATION_MINUTES, durationMinutes)
        }
        startForegroundService(intent)
    }

    private fun stopTimerService() {
        val intent = Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_STOP_TIMER
        }
        startService(intent)
    }

    private fun onTimerTick(millisRemaining: Long, totalMillis: Long) {
        this.totalMillis = totalMillis
        val elapsed = totalMillis - millisRemaining
        val progressPercent = if (totalMillis > 0) ((elapsed * 100) / totalMillis).toInt() else 0

        binding.tvCountdown.text = formatTime(millisRemaining)
        binding.progressCircular.progress = progressPercent
        updateBearImage(progressPercent)
        updateMotivationalText(progressPercent)

        // Check if we've hit a 30-minute break mark
        val elapsedMinutes = TimeUnit.MILLISECONDS.toMinutes(elapsed).toInt()
        val nextBreakAt = lastBreakAtMinute + BREAK_INTERVAL_MINUTES
        if (elapsedMinutes >= nextBreakAt && !breakDialogActive) {
            lastBreakAtMinute = nextBreakAt
            showBreakPrompt()
        }
    }

    private fun onSessionComplete() {
        breakCountDownTimer?.cancel()
        sessionManager.endSession()
        sessionManager.addCompletedSession(durationMinutes)
        // Village simulation refreshes affordability on MainActivity.onResume()

        playCompletionSound()
        loadBear(R.drawable.completed)
        binding.tvMotivation.text = getString(R.string.session_complete_message)
        binding.progressCircular.progress = 100
        binding.tvCountdown.text = "00:00"
        binding.btnGiveUp.visibility = View.GONE

        Handler(Looper.getMainLooper()).postDelayed({ navigateToMain() }, 3000L)
    }

    // ─── Break System ─────────────────────────────────────────────────────────

    private fun showBreakPrompt() {
        breakDialogActive = true

        AlertDialog.Builder(this)
            .setTitle("Time for a break!")
            .setMessage("You've been focusing for ${lastBreakAtMinute} minutes — great work! Want to take a short break?")
            .setPositiveButton("Take 5 min break") { _, _ ->
                startBreakCountdown()
            }
            .setNegativeButton("Skip break") { _, _ ->
                breakDialogActive = false
            }
            .setCancelable(false)
            .show()
    }

    private fun startBreakCountdown() {
        // Build the break dialog with a live countdown
        val builder = AlertDialog.Builder(this)
            .setTitle("Break time")
            .setMessage(formatBreakTime(BREAK_DURATION_MILLIS))
            .setNegativeButton("Resume early") { dialog, _ ->
                breakCountDownTimer?.cancel()
                dialog.dismiss()
                breakDialogActive = false
            }
            .setCancelable(false)

        val breakDialog = builder.show()

        breakCountDownTimer = object : CountDownTimer(BREAK_DURATION_MILLIS, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                if (breakDialog.isShowing) {
                    breakDialog.setMessage(formatBreakTime(millisUntilFinished))
                }
            }

            override fun onFinish() {
                if (breakDialog.isShowing) breakDialog.dismiss()
                breakDialogActive = false
            }
        }.start()
    }

    private fun formatBreakTime(millis: Long): String {
        val minutes = TimeUnit.MILLISECONDS.toMinutes(millis)
        val seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60
        return "Relax for ${String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)}\n\nStretch, grab some water, rest your eyes."
    }

    // ─── Give Up ──────────────────────────────────────────────────────────────

    private fun showGiveUpDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_give_up_title))
            .setMessage(getString(R.string.dialog_give_up_message))
            .setPositiveButton(getString(R.string.dialog_give_up_confirm)) { _, _ -> giveUpSession() }
            .setNegativeButton(getString(R.string.dialog_give_up_cancel), null)
            .show()
    }

    private fun giveUpSession() {
        breakCountDownTimer?.cancel()
        stopTimerService()
        sessionManager.endSession()
        sessionManager.addFailedSession(durationMinutes)   // igloo crumbles

        loadBear(R.drawable.crumpled)
        binding.tvMotivation.text = getString(R.string.session_failed_message)
        binding.btnGiveUp.visibility = View.GONE

        Handler(Looper.getMainLooper()).postDelayed({ navigateToMain() }, 2000L)
    }

    private fun navigateToMain() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
        finish()
    }

    // ─── UI helpers ───────────────────────────────────────────────────────────

    private fun updateBearImage(progressPercent: Int) {
        loadBear(R.drawable.building)
    }

    private fun loadBear(drawableRes: Int) {
        Glide.with(this).load(drawableRes).into(binding.ivBear)
    }

    private fun updateMotivationalText(progressPercent: Int) {
        binding.tvMotivation.text = when {
            progressPercent < 25 -> getString(R.string.motivation_start)
            progressPercent < 50 -> getString(R.string.motivation_quarter)
            progressPercent < 75 -> getString(R.string.motivation_half)
            progressPercent < 90 -> getString(R.string.motivation_almost)
            else -> getString(R.string.motivation_final)
        }
    }

    private fun formatTime(millis: Long): String {
        val minutes = TimeUnit.MILLISECONDS.toMinutes(millis)
        val seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    // ─── Sound ────────────────────────────────────────────────────────────────
    // Place your ambient audio file at:  app/src/main/res/raw/focus_ambient.ogg
    // Supported formats: .ogg (recommended), .mp3, .wav

    private fun playCompletionSound() {
        val soundEnabled = getSharedPreferences(SettingsActivity.PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(SettingsActivity.KEY_SOUND, true)
        if (!soundEnabled) return
        val resId = resources.getIdentifier("notification_complete", "raw", packageName)
        if (resId == 0) return  // file not added yet — silently skip
        mediaPlayer = MediaPlayer.create(this, resId)?.apply {
            isLooping = false
            start()
        }
    }

    private fun releaseSound() {
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
    }
}