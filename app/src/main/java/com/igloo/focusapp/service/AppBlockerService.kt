// app/src/main/java/com/igloo/focusapp/service/AppBlockerService.kt
package com.igloo.focusapp.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.igloo.focusapp.data.SessionManager
import com.igloo.focusapp.ui.BlockingOverlayActivity

class AppBlockerService : AccessibilityService() {

    companion object {
        private const val TAG = "AppBlockerService"
        private const val POLL_INTERVAL_MS = 1500L
        var isEnabled: Boolean = false
            private set

        private val IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.launcher",
            "com.android.launcher2",
            "com.android.launcher3",
            "com.google.android.apps.nexuslauncher",
            "com.sec.android.app.launcher",
            "com.miui.home",
            "com.huawei.android.launcher",
            "com.oppo.launcher",
            "com.bbk.launcher2",
            "com.igloo.focusapp"
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastBlockedPackage: String? = null
    private var pollerRunning = false

    private val usagePoller = object : Runnable {
        override fun run() {
            if (!pollerRunning) return
            checkForegroundAppViaUsageStats()
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    // Listen for session start/stop from TimerService
    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                TimerService.ACTION_START_TIMER -> startPoller()
                TimerService.ACTION_STOP_TIMER,
                TimerService.ACTION_SESSION_COMPLETE -> stopPoller()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isEnabled = true
        Log.d(TAG, "AppBlockerService connected")

        // Only listen for window-state changes — content changes are too noisy
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            notificationTimeout = 200
        }
        serviceInfo = info

        // Register for session lifecycle broadcasts
        val filter = IntentFilter().apply {
            addAction(TimerService.ACTION_START_TIMER)
            addAction(TimerService.ACTION_STOP_TIMER)
            addAction(TimerService.ACTION_SESSION_COMPLETE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(sessionReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(sessionReceiver, filter)
        }

        // If the service was re-connected mid-session (e.g. device restart edge case)
        if (SessionManager.getInstance(applicationContext).isSessionActive()) {
            startPoller()
        }
    }

    private fun startPoller() {
        if (pollerRunning) return
        pollerRunning = true
        lastBlockedPackage = null
        handler.post(usagePoller)
        Log.d(TAG, "Usage poller started")
    }

    private fun stopPoller() {
        pollerRunning = false
        lastBlockedPackage = null
        handler.removeCallbacks(usagePoller)
        Log.d(TAG, "Usage poller stopped")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return

        // Only do work if a session is active
        if (!SessionManager.getInstance(applicationContext).isSessionActive()) return

        val packageName = event.packageName?.toString() ?: return
        checkAndBlock(packageName)
    }

    private fun checkForegroundAppViaUsageStats() {
        try {
            val usageStatsManager =
                applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val stats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY, now - 5000L, now
            )
            if (stats.isNullOrEmpty()) return

            val foregroundPkg = stats.maxByOrNull { it.lastTimeUsed }?.packageName ?: return
            checkAndBlock(foregroundPkg)
        } catch (e: Exception) {
            Log.e(TAG, "UsageStats polling error: ${e.message}")
        }
    }

    private fun checkAndBlock(packageName: String) {
        if (packageName in IGNORED_PACKAGES) return

        val sessionManager = SessionManager.getInstance(applicationContext)
        if (!sessionManager.isSessionActive()) {
            stopPoller()
            return
        }

        if (sessionManager.isAppBlocked(packageName)) {
            if (lastBlockedPackage != packageName) {
                Log.d(TAG, "Blocked app in foreground: $packageName")
                lastBlockedPackage = packageName
            }
            launchBlockingOverlay()
        } else {
            lastBlockedPackage = null
        }
    }

    private fun launchBlockingOverlay() {
        val intent = Intent(applicationContext, BlockingOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        applicationContext.startActivity(intent)
    }

    override fun onInterrupt() {
        Log.d(TAG, "AppBlockerService interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isEnabled = false
        stopPoller()
        try { unregisterReceiver(sessionReceiver) } catch (e: Exception) { }
        Log.d(TAG, "AppBlockerService unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isEnabled = false
        stopPoller()
        try { unregisterReceiver(sessionReceiver) } catch (e: Exception) { }
        super.onDestroy()
    }
}