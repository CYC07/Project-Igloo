// app/src/main/java/com/igloo/focusapp/ui/BlockingOverlayActivity.kt
package com.igloo.focusapp.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.igloo.focusapp.R
import com.igloo.focusapp.data.SessionManager
import com.igloo.focusapp.databinding.ActivityBlockingOverlayBinding
import com.igloo.focusapp.service.TimerService

class BlockingOverlayActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBlockingOverlayBinding
    private lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBlockingOverlayBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager.getInstance(this)

        setupButtons()
    }

    override fun onBackPressed() {
        // Prevent back press — user must choose an option
        returnToFocusSession()
    }

    private fun setupButtons() {
        binding.btnReturnToFocus.setOnClickListener {
            returnToFocusSession()
        }

        binding.btnGiveUp.setOnClickListener {
            showGiveUpConfirmation()
        }
    }

    private fun returnToFocusSession() {
        val intent = Intent(this, FocusSessionActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
        finish()
    }

    private fun showGiveUpConfirmation() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dialog_give_up_title))
            .setMessage(getString(R.string.dialog_give_up_message))
            .setPositiveButton(getString(R.string.dialog_give_up_confirm)) { _, _ ->
                abandonSession()
            }
            .setNegativeButton(getString(R.string.dialog_give_up_cancel)) { _, _ ->
                returnToFocusSession()
            }
            .show()
    }

    private fun abandonSession() {
        // Stop the timer service
        val stopIntent = Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_STOP_TIMER
        }
        startService(stopIntent)

        // End the session
        sessionManager.endSession()

        // Go to main
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}
