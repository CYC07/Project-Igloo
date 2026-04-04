// app/src/main/java/com/igloo/focusapp/data/SessionManager.kt
package com.igloo.focusapp.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class BearType(val minMinutes: Int) {
    SMALL(0),
    MEDIUM(20),
    LARGE(35),
    EPIC(50);

    companion object {
        fun fromDuration(minutes: Int): BearType = when {
            minutes >= EPIC.minMinutes -> EPIC
            minutes >= LARGE.minMinutes -> LARGE
            minutes >= MEDIUM.minMinutes -> MEDIUM
            else -> SMALL
        }
    }
}

data class SessionState(
    val isActive: Boolean,
    val endTimeMillis: Long,
    val durationMinutes: Int,
    val startTimeMillis: Long
)

data class CompletedSession(
    val durationMinutes: Int,
    val timestamp: Long,
    val bearType: BearType,
    val completed: Boolean = true   // false = session was abandoned (igloo crumbled)
)

data class IglooItem(val id: String, val name: String, val price: Int, val drawableRes: Int)

class SessionManager private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREF_NAME = "session_prefs"
        private const val KEY_BLOCKED_APPS = "blocked_apps"
        private const val KEY_SESSION_ACTIVE = "session_active"
        private const val KEY_SESSION_END_TIME = "session_end_time"
        private const val KEY_SESSION_DURATION = "session_duration"
        private const val KEY_SESSION_START_TIME = "session_start_time"
        private const val KEY_COLLECTION = "collection"
        private const val KEY_COINS = "coins"
        private const val KEY_UNLOCKED_IGLOOS_PREFIX = "unlocked_igloos_"
        private const val KEY_VILLAGE_STATE_PREFIX = "village_state_"
        private const val KEY_ACTIVE_VILLAGE_INDEX = "active_village_index"
        private const val KEY_VILLAGE_COUNT = "village_count"
        private const val DEFAULT_UNLOCKED_IGLOO = "bridge"

        @Volatile
        private var instance: SessionManager? = null

        fun getInstance(context: Context): SessionManager {
            return instance ?: synchronized(this) {
                instance ?: SessionManager(context.applicationContext).also { instance = it }
            }
        }
    }

    // --- Village Management ---

    fun getActiveVillageIndex(): Int = prefs.getInt(KEY_ACTIVE_VILLAGE_INDEX, 0)

    fun setActiveVillageIndex(index: Int) {
        prefs.edit().putInt(KEY_ACTIVE_VILLAGE_INDEX, index).apply()
    }

    fun getVillageCount(): Int = prefs.getInt(KEY_VILLAGE_COUNT, 1)

    fun incrementVillageCount() {
        prefs.edit().putInt(KEY_VILLAGE_COUNT, getVillageCount() + 1).apply()
    }

    fun saveVillageState(index: Int, stateJson: String) {
        prefs.edit().putString(KEY_VILLAGE_STATE_PREFIX + index, stateJson).apply()
    }

    fun getVillageState(index: Int): String? {
        return prefs.getString(KEY_VILLAGE_STATE_PREFIX + index, null)
    }

    // --- Blocked Apps ---

    fun getBlockedApps(): List<String> {
        val raw = prefs.getString(KEY_BLOCKED_APPS, "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(",").filter { it.isNotBlank() }
    }

    fun setBlockedApps(packages: List<String>) {
        prefs.edit().putString(KEY_BLOCKED_APPS, packages.joinToString(",")).apply()
    }

    fun isAppBlocked(packageName: String): Boolean = getBlockedApps().contains(packageName)

    // --- Session State ---

    fun startSession(durationMinutes: Int) {
        val startTime = System.currentTimeMillis()
        val endTime = startTime + (durationMinutes * 60 * 1000L)
        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, true)
            .putLong(KEY_SESSION_END_TIME, endTime)
            .putInt(KEY_SESSION_DURATION, durationMinutes)
            .putLong(KEY_SESSION_START_TIME, startTime)
            .apply()
    }

    fun endSession() {
        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .apply()
    }

    fun getSessionState(): SessionState {
        return SessionState(
            isActive = prefs.getBoolean(KEY_SESSION_ACTIVE, false),
            endTimeMillis = prefs.getLong(KEY_SESSION_END_TIME, 0L),
            durationMinutes = prefs.getInt(KEY_SESSION_DURATION, 25),
            startTimeMillis = prefs.getLong(KEY_SESSION_START_TIME, 0L)
        )
    }

    fun isSessionActive(): Boolean = prefs.getBoolean(KEY_SESSION_ACTIVE, false)

    // --- Collection ---

    fun addCompletedSession(durationMinutes: Int) {
        val session = CompletedSession(
            durationMinutes = durationMinutes,
            timestamp = System.currentTimeMillis(),
            bearType = BearType.fromDuration(durationMinutes),
            completed = true
        )
        val list = getCollection().toMutableList()
        list.add(0, session)
        saveCollection(list)
        addCoins(durationMinutes / 7)   // earn 1 hook per 7 minutes focused
    }

    fun addFailedSession(durationMinutes: Int) {
        val session = CompletedSession(
            durationMinutes = durationMinutes,
            timestamp = System.currentTimeMillis(),
            bearType = BearType.fromDuration(durationMinutes),
            completed = false
        )
        val list = getCollection().toMutableList()
        list.add(0, session)
        saveCollection(list)
    }

    // --- Coins ---

    fun getCoins(): Int = prefs.getInt(KEY_COINS, 0)

    fun addCoins(amount: Int) {
        prefs.edit().putInt(KEY_COINS, getCoins() + amount).apply()
    }

    fun spendCoins(amount: Int): Boolean {
        val cur = getCoins()
        if (cur < amount) return false
        prefs.edit().putInt(KEY_COINS, cur - amount).apply()
        return true
    }

    // --- Village igloos ---

    fun getUnlockedIgloos(villageIndex: Int = getActiveVillageIndex()): List<String> {
        val key = KEY_UNLOCKED_IGLOOS_PREFIX + villageIndex
        val raw = prefs.getString(key, if (villageIndex == 0) DEFAULT_UNLOCKED_IGLOO else "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun unlockIgloo(id: String, villageIndex: Int = getActiveVillageIndex()) {
        val cur = getUnlockedIgloos(villageIndex).toMutableList()
        cur.add(id)
        val key = KEY_UNLOCKED_IGLOOS_PREFIX + villageIndex
        prefs.edit().putString(key, cur.joinToString(",")).apply()
    }

    fun getStoreCatalog(): List<IglooItem> {
        return listOf(
            IglooItem("bridge",         "Bridge Igloo",    0,    com.igloo.focusapp.R.drawable.igloo_bridge),
            IglooItem("tower",          "Tower Igloo",     30,   com.igloo.focusapp.R.drawable.igloo_tower),
            IglooItem("mushroom",       "Mushroom",        80,   com.igloo.focusapp.R.drawable.igloo_mushroom),
            IglooItem("treehouse",      "Treehouse",       150,  com.igloo.focusapp.R.drawable.igloo_treehouse),
            IglooItem("castle",         "Castle",          250,  com.igloo.focusapp.R.drawable.igloo_castle),
            IglooItem("pyramid",        "Pyramid",         400,  com.igloo.focusapp.R.drawable.igloo_pyramid),
            IglooItem("cube",           "Cube",            600,  com.igloo.focusapp.R.drawable.igloo_cube),
            IglooItem("crystal_palace", "Crystal Palace",  850,  com.igloo.focusapp.R.drawable.igloo_crystal_palace),
            IglooItem("library",        "Library",         1200, com.igloo.focusapp.R.drawable.igloo_library),
            IglooItem("steampunk",      "Steampunk",       1600, com.igloo.focusapp.R.drawable.igloo_steampunk),
            IglooItem("underwater",     "Underwater",      2000, com.igloo.focusapp.R.drawable.igloo_underwater),
            IglooItem("volcano",        "Volcano",         2500, com.igloo.focusapp.R.drawable.igloo_volcano),
            IglooItem("spaceship",      "Spaceship",       3500, com.igloo.focusapp.R.drawable.igloo_spaceship)
        )
    }

    fun getCollection(): List<CompletedSession> {
        val raw = prefs.getString(KEY_COLLECTION, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<CompletedSession>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val bearTypeName = obj.optString("bearType", BearType.SMALL.name)
                val bearType = try { BearType.valueOf(bearTypeName) } catch (e: IllegalArgumentException) { BearType.SMALL }
                list.add(
                    CompletedSession(
                        durationMinutes = obj.getInt("durationMinutes"),
                        timestamp = obj.getLong("timestamp"),
                        bearType = bearType,
                        completed = obj.optBoolean("completed", true)
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveCollection(sessions: List<CompletedSession>) {
        val array = JSONArray()
        sessions.forEach { session ->
            val obj = JSONObject()
            obj.put("durationMinutes", session.durationMinutes)
            obj.put("timestamp", session.timestamp)
            obj.put("bearType", session.bearType.name)
            obj.put("completed", session.completed)
            array.put(obj)
        }
        prefs.edit().putString(KEY_COLLECTION, array.toString()).apply()
    }

    fun getTotalFocusMinutes(): Int = getCollection().filter { it.completed }.sumOf { it.durationMinutes }

    fun getTotalSessions(): Int = getCollection().count { it.completed }
}
