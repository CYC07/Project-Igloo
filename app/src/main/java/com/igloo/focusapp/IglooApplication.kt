// app/src/main/java/com/igloo/focusapp/IglooApplication.kt
package com.igloo.focusapp

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.igloo.focusapp.ui.SettingsActivity

class IglooApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val darkMode = getSharedPreferences(SettingsActivity.PREF_NAME, MODE_PRIVATE)
            .getBoolean(SettingsActivity.KEY_DARK_MODE, false)
        AppCompatDelegate.setDefaultNightMode(
            if (darkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
    }
}