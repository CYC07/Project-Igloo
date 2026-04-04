// app/src/main/java/com/igloo/focusapp/ui/MainActivity.kt
package com.igloo.focusapp.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.igloo.focusapp.R
import com.igloo.focusapp.adapter.FriendsAdapter
import com.igloo.focusapp.data.FirebaseManager
import com.igloo.focusapp.adapter.StoreAdapter
import com.igloo.focusapp.data.IglooItem
import com.igloo.focusapp.data.SessionManager
import com.igloo.focusapp.databinding.ActivityMainBinding
import com.igloo.focusapp.service.AppBlockerService

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var sessionManager: SessionManager
    private var selectedDuration = 25
    private var currentTab = 0
    private var storeAdapter: StoreAdapter? = null

    companion object {
        private const val REQUEST_OVERLAY_PERMISSION = 100
        private const val MAX_MANUAL_MINUTES = 720
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager.getInstance(this)

        setupHeader()
        setupCircularTimer()
        setupButtons()
        setupBottomNav()
        setupVillageNav()
    }

    override fun onPause() {
        super.onPause()
        // Save current village state to preserve battery and position
        val currentState = binding.villageView.saveState()
        sessionManager.saveVillageState(sessionManager.getActiveVillageIndex(), currentState)
    }

    // ── Village Navigation ───────────────────────────────────────────────────

    private fun setupVillageNav() {
        binding.btnPrevVillage.setOnClickListener {
            val currentIdx = sessionManager.getActiveVillageIndex()
            if (currentIdx > 0) {
                switchVillage(currentIdx - 1)
            }
        }
        binding.btnNextVillage.setOnClickListener {
            val currentIdx = sessionManager.getActiveVillageIndex()
            val total = sessionManager.getVillageCount()
            if (currentIdx < total - 1) {
                switchVillage(currentIdx + 1)
            } else if (sessionManager.getUnlockedIgloos(currentIdx).size >= 25) {
                // Create new village if current is full
                sessionManager.incrementVillageCount()
                switchVillage(currentIdx + 1)
            }
        }
    }

    private fun switchVillage(newIndex: Int) {
        val oldIndex = sessionManager.getActiveVillageIndex()
        // Save current
        sessionManager.saveVillageState(oldIndex, binding.villageView.saveState())
        // Load new
        sessionManager.setActiveVillageIndex(newIndex)
        val savedState = sessionManager.getVillageState(newIndex)
        binding.villageView.setVillage(newIndex, savedState)
        loadVillageData()
    }

    // ── Header ─────────────────────────────────────────────────────────────

    private fun setupHeader() {
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.currencyLayout.setOnClickListener {
            switchTab(2)
        }
    }

    private fun updateCurrencyDisplay() {
        binding.tvCurrencyCount.text = sessionManager.getCoins().toString()
    }

    // ── Bottom Navigation ───────────────────────────────────────────────────

    private fun setupBottomNav() {
        binding.tabTimer.setOnClickListener { switchTab(0) }
        binding.tabVillage.setOnClickListener { switchTab(1) }
        binding.tabStore.setOnClickListener { switchTab(2) }
        binding.tabStats.setOnClickListener { switchTab(3) }
        binding.tabFriends.setOnClickListener { switchTab(4) }
        applyTabState(0)
    }

    private fun switchTab(tab: Int) {
        if (currentTab == tab) return
        currentTab = tab
        binding.viewFlipper.displayedChild = tab
        applyTabState(tab)
        when (tab) {
            1 -> loadVillageData()
            2 -> loadStoreData()
            3 -> loadStatsData()
            4 -> loadFriendsData()
        }
    }

    private fun applyTabState(activeTab: Int) {
        val activeBg = getDrawable(R.drawable.bg_tab_active)
        val activeColor = 0xFF151D22.toInt()  // always dark — cream indicator in both modes
        val inactiveColor = getColor(R.color.on_surface_variant)

        // Backgrounds
        binding.tabTimer.background   = if (activeTab == 0) activeBg else null
        binding.tabVillage.background = if (activeTab == 1) activeBg else null
        binding.tabStore.background   = if (activeTab == 2) activeBg else null
        binding.tabStats.background   = if (activeTab == 3) activeBg else null
        binding.tabFriends.background = if (activeTab == 4) activeBg else null

        // Icon tints
        binding.icTabTimer.setColorFilter(if (activeTab == 0) activeColor else inactiveColor)
        binding.icTabVillage.setColorFilter(if (activeTab == 1) activeColor else inactiveColor)
        binding.icTabStore.setColorFilter(if (activeTab == 2) activeColor else inactiveColor)
        binding.icTabStats.setColorFilter(if (activeTab == 3) activeColor else inactiveColor)
        binding.icTabFriends.setColorFilter(if (activeTab == 4) activeColor else inactiveColor)

        // Label colors and weight
        binding.tvTabTimer.setTextColor(if (activeTab == 0) activeColor else inactiveColor)
        binding.tvTabVillage.setTextColor(if (activeTab == 1) activeColor else inactiveColor)
        binding.tvTabStore.setTextColor(if (activeTab == 2) activeColor else inactiveColor)
        binding.tvTabStats.setTextColor(if (activeTab == 3) activeColor else inactiveColor)
        binding.tvTabFriends.setTextColor(if (activeTab == 4) activeColor else inactiveColor)

        binding.tvTabTimer.setTypeface(null, if (activeTab == 0) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        binding.tvTabVillage.setTypeface(null, if (activeTab == 1) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        binding.tvTabStore.setTypeface(null, if (activeTab == 2) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        binding.tvTabStats.setTypeface(null, if (activeTab == 3) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        binding.tvTabFriends.setTypeface(null, if (activeTab == 4) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }

    // ── Social (tab 4) data ────────────────────────────────────────────────

    private fun loadFriendsData() {
        if (!FirebaseManager.isLoggedIn) {
            Toast.makeText(this, "Log in via Settings to use Social features!", Toast.LENGTH_LONG).show()
            return
        }

        // Setup Add Friend
        binding.btnAddFriend.setOnClickListener {
            val email = binding.etFriendEmail.text.toString().trim()
            if (email.isNotEmpty()) {
                FirebaseManager.addFriendByEmail(email) { ok, err ->
                    runOnUiThread {
                        if (ok) {
                            Toast.makeText(this, "Friend added!", Toast.LENGTH_SHORT).show()
                            binding.etFriendEmail.text.clear()
                            loadFriendsData()
                        } else {
                            Toast.makeText(this, err ?: "Error adding friend", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        // Load Friends List
        FirebaseManager.getFriends { friendsMap ->
            runOnUiThread {
                binding.rvFriends.layoutManager = LinearLayoutManager(this)
                binding.rvFriends.adapter = FriendsAdapter(friendsMap.toList()) { friendUid, friendEmail ->
                    val intent = Intent(this, FriendVillageActivity::class.java).apply {
                        putExtra("friend_uid", friendUid)
                        putExtra("friend_email", friendEmail)
                    }
                    startActivity(intent)
                }
            }
        }
    }

    // ── Village (tab 1) data ────────────────────────────────────────────────

    private fun loadVillageData() {
        val currentIdx = sessionManager.getActiveVillageIndex()
        val totalVillages = sessionManager.getVillageCount()
        val unlocked = sessionManager.getUnlockedIgloos(currentIdx)

        binding.tvVillageTitle.text = if (totalVillages > 1) "Village ${currentIdx + 1}" else "Village Civilization"

        // Sync to Cloud
        val completedCount = sessionManager.getCollection().filter { it.completed }.size
        val totalInhabitants = completedCount * 2
        val totalMinutes = sessionManager.getTotalFocusMinutes()
        FirebaseManager.syncUserData(totalInhabitants, totalMinutes, unlocked)

        // Show/Hide Nav Buttons
        binding.btnPrevVillage.visibility = if (currentIdx > 0) View.VISIBLE else View.GONE
        
        val isFull = unlocked.size >= 25
        val hasNext = currentIdx < totalVillages - 1
        binding.btnNextVillage.visibility = if (isFull || hasNext) View.VISIBLE else View.GONE
        // Use arrow for next, add for new village creation
        binding.btnNextVillage.setImageResource(if (!hasNext && isFull) R.drawable.ic_add else R.drawable.ic_chevron_right)

        val sessions  = sessionManager.getCollection()
        val completed = sessions.filter { it.completed }

        binding.tvTotalInhabitants.text = totalInhabitants.toString()

        if (completed.isNotEmpty()) {
            val latest = completed[0]
            binding.cardLatestArrival.visibility = View.VISIBLE
            binding.tvLatestArrivalTitle.text = when(latest.durationMinutes) {
                in 0..29 -> "Frosty Pod"
                in 30..59 -> "Glacier Palace"
                else -> "The Summit Lodge"
            }
            val timeStr = if (System.currentTimeMillis() - latest.timestamp < 24 * 60 * 60 * 1000L) "Completed Today" else "Completed Recently"
            binding.tvLatestArrivalDesc.text = "${latest.durationMinutes} min Focus Session • $timeStr"
        } else {
            binding.cardLatestArrival.visibility = View.GONE
        }

        binding.villageView.onBalanceChanged = { updateCurrencyDisplay() }
        binding.villageView.onGoalCompleted()
    }

    // ── Store (tab 2) data ──────────────────────────────────────────────────

    private fun loadStoreData() {
        val catalog = sessionManager.getStoreCatalog()

        if (storeAdapter == null) {
            storeAdapter = StoreAdapter(catalog) { item ->
                if (sessionManager.spendCoins(item.price)) {
                    sessionManager.unlockIgloo(item.id)
                    updateCurrencyDisplay()
                    loadStoreData() // Refresh adapter data
                    binding.villageView.onGoalCompleted() // Refresh village grid
                    Toast.makeText(this, "Unlocked ${item.name}!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(R.string.insufficient_funds), Toast.LENGTH_SHORT).show()
                }
            }
            binding.rvStore.layoutManager = LinearLayoutManager(this)
            binding.rvStore.adapter = storeAdapter
        } else {
            storeAdapter?.updateData(catalog)
        }
    }


    // ── Stats (tab 2) data ──────────────────────────────────────────────────

    private fun loadStatsData() {
        val sessions  = sessionManager.getCollection()
        val completed = sessions.filter { it.completed }
        val totalMins = sessionManager.getTotalFocusMinutes()

        // Hero card — hours and minutes
        val hrs  = totalMins / 60
        val mins = totalMins % 60
        binding.tvStatsHours.text   = hrs.toString()
        binding.tvStatsMinutes.text = mins.toString()

        // Weekly trend
        val now = System.currentTimeMillis()
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        cal.set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.MONDAY)
        val weekStart = cal.timeInMillis
        val lastWeekStart = weekStart - 7 * 24 * 60 * 60 * 1000L

        val thisWeekMins = completed.filter { it.timestamp >= weekStart }.sumOf { it.durationMinutes }
        val lastWeekMins = completed.filter { it.timestamp in lastWeekStart until weekStart }.sumOf { it.durationMinutes }

        if (lastWeekMins > 0) {
            val pct = ((thisWeekMins - lastWeekMins) * 100) / lastWeekMins
            val arrow = if (pct >= 0) "\u2197" else "\u2198"
            binding.tvStatsTrend.text = "$arrow ${if (pct >= 0) "+" else ""}$pct% from last week"
        } else if (thisWeekMins > 0) {
            binding.tvStatsTrend.text = "\u2197 New streak this week!"
        } else {
            binding.tvStatsTrend.text = "No sessions yet this week"
        }

        // Weekly bar chart — daily minutes for current week (Mon–Sun)
        val dailyMins = IntArray(7)
        for (s in completed) {
            if (s.timestamp >= weekStart) {
                val sCal = java.util.Calendar.getInstance()
                sCal.timeInMillis = s.timestamp
                var dow = sCal.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.MONDAY
                if (dow < 0) dow += 7  // Sunday wraps
                dailyMins[dow] += s.durationMinutes
            }
        }
        binding.weeklyChart.setData(dailyMins, 60)

        // Average hours/day this week
        val daysElapsed = run {
            val todayCal = java.util.Calendar.getInstance()
            var dow = todayCal.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.MONDAY
            if (dow < 0) dow += 7
            (dow + 1).coerceAtLeast(1)
        }
        val avgHours = thisWeekMins.toFloat() / daysElapsed / 60f
        binding.tvStatsAverage.text = "Average: %.1f hours / day".format(avgHours)

        // Deep sessions (30+ minutes completed)
        val deepSessions = completed.count { it.durationMinutes >= 30 }
        binding.tvStatsDeepSessions.text = deepSessions.toString()

        // Goal completion (sessions completed / total sessions started)
        val totalStarted = sessions.size
        val goalPct = if (totalStarted > 0) (completed.size * 100) / totalStarted else 0
        binding.tvStatsGoalCompletion.text = "$goalPct%"
    }

    override fun onResume() {
        super.onResume()
        updateCurrencyDisplay()
        
        // Restore last village state
        val currentIdx = sessionManager.getActiveVillageIndex()
        val savedState = sessionManager.getVillageState(currentIdx)
        binding.villageView.setVillage(currentIdx, savedState)
        
        binding.villageView.onGoalCompleted()

        // Sync to Cloud
        val completedCount = sessionManager.getCollection().filter { it.completed }.size
        val totalInhabitants = completedCount * 2
        val totalMinutes = sessionManager.getTotalFocusMinutes()
        val unlocked = sessionManager.getUnlockedIgloos(currentIdx)
        FirebaseManager.syncUserData(totalInhabitants, totalMinutes, unlocked)
    }

    // ── Circular Timer (tab 0) ──────────────────────────────────────────────

    private fun setupCircularTimer() {
        binding.circularTimer.setMinutes(selectedDuration)
        updateTimeDisplay(selectedDuration)

        binding.circularTimer.onTimeChanged = { minutes ->
            selectedDuration = minutes
            updateTimeDisplay(minutes)
        }

        // Tap the time text to enter duration manually
        binding.tvSelectedTime.setOnClickListener { showManualTimeInput() }
    }

    private fun updateTimeDisplay(minutes: Int) {
        val h = minutes / 60
        val m = minutes % 60
        binding.tvSelectedTime.text = if (h > 0) {
            "%d:%02d:00".format(h, m)
        } else {
            "%02d:00".format(m)
        }
    }

    // ── Manual time input ───────────────────────────────────────────────────

    private fun showManualTimeInput() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint      = "Minutes (1–720)"
            setText(selectedDuration.toString())
            selectAll()
            filters = arrayOf(InputFilter.LengthFilter(3))
        }
        val p = (20 * resources.displayMetrics.density).toInt()
        input.setPadding(p, p / 2, p, p / 2)

        AlertDialog.Builder(this)
            .setTitle("Set Focus Duration")
            .setMessage("Enter minutes (up to 12 hours / 720 min)")
            .setView(input)
            .setPositiveButton("Set") { _, _ ->
                val entered = input.text.toString().toIntOrNull()
                when {
                    entered == null || entered < 1 ->
                        Toast.makeText(this, "Please enter at least 1 minute", Toast.LENGTH_SHORT).show()
                    entered > MAX_MANUAL_MINUTES ->
                        Toast.makeText(this, "Maximum is 720 minutes (12 hours)", Toast.LENGTH_SHORT).show()
                    else -> {
                        selectedDuration = entered
                        binding.circularTimer.setMinutes(entered)
                        updateTimeDisplay(entered)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ── Buttons ─────────────────────────────────────────────────────────────

    private fun setupButtons() {
        binding.btnStartSession.setOnClickListener { onStartFocusClicked() }
    }

    private fun onStartFocusClicked() {
        if (!isAccessibilityServiceEnabled()) {
            showAccessibilityDialog()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            showOverlayPermissionDialog()
            return
        }
        startActivity(
            Intent(this, FocusSessionActivity::class.java).apply {
                putExtra(FocusSessionActivity.EXTRA_DURATION_MINUTES, selectedDuration)
            }
        )
    }

    // ── Permission helpers ──────────────────────────────────────────────────

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any {
                it.resolveInfo.serviceInfo.packageName == packageName &&
                it.resolveInfo.serviceInfo.name == AppBlockerService::class.java.name
            }
    }

    private fun showAccessibilityDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_accessibility_title))
            .setMessage(getString(R.string.dialog_accessibility_message))
            .setPositiveButton(getString(R.string.dialog_go_to_settings)) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton(getString(R.string.dialog_cancel), null)
            .show()
    }

    private fun showOverlayPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_overlay_title))
            .setMessage(getString(R.string.dialog_overlay_message))
            .setPositiveButton(getString(R.string.dialog_go_to_settings)) { _, _ ->
                @Suppress("DEPRECATION")
                startActivityForResult(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                           Uri.parse("package:$packageName")),
                    REQUEST_OVERLAY_PERMISSION
                )
            }
            .setNegativeButton(getString(R.string.dialog_cancel), null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY_PERMISSION && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, getString(R.string.overlay_permission_denied), Toast.LENGTH_SHORT).show()
        }
    }

}