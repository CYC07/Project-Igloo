// app/src/main/java/com/igloo/focusapp/ui/SettingsActivity.kt
package com.igloo.focusapp.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.igloo.focusapp.R
import com.igloo.focusapp.data.FirebaseManager
import com.igloo.focusapp.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val prefs by lazy { getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) }

    // When logged in: uid → email map from Firestore
    // When logged out: email/username strings from local prefs
    private val localFriends = mutableListOf<String>()
    private val cloudFriends = mutableMapOf<String, String>() // uid → email

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken ?: run { toast("Google sign-in failed"); return@registerForActivityResult }
            FirebaseManager.signInWithGoogle(idToken) { ok, err ->
                runOnUiThread {
                    if (ok) { toast("Signed in with Google!"); updateAccountUI(); loadFriends() }
                    else    { toast(err ?: "Google sign-in failed") }
                }
            }
        } catch (e: ApiException) {
            val msg = when(e.statusCode) {
                12501 -> "Sign-in cancelled"
                10 -> "Developer Error (Check SHA-1 in Firebase Console)"
                7 -> "Network Error"
                else -> "Error ${e.statusCode}: ${e.localizedMessage}"
            }
            toast("Google Sign-In Failed: $msg")
        }
    }

    companion object {
        const val PREF_NAME     = "igloo_settings"
        const val KEY_DARK_MODE = "dark_mode"
        const val KEY_SOUND     = "sound_enabled"
        const val KEY_FRIENDS   = "friends"
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        setupDarkModeToggle()
        setupSoundToggle()
        setupAppBlocking()
        updateAccountUI()
        setupFriends()
    }

    override fun onResume() {
        super.onResume()
        // Refresh in case user just signed in/out from a dialog
        updateAccountUI()
        loadFriends()
    }

    // ── Dark Mode ─────────────────────────────────────────────────────────────

    private fun setupDarkModeToggle() {
        binding.switchDarkMode.isChecked = prefs.getBoolean(KEY_DARK_MODE, false)
        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_DARK_MODE, isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
    }

    // ── Sound ─────────────────────────────────────────────────────────────────

    private fun setupSoundToggle() {
        binding.switchSound.isChecked = prefs.getBoolean(KEY_SOUND, true)
        binding.switchSound.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_SOUND, isChecked).apply()
        }
    }

    // ── App Blocking ──────────────────────────────────────────────────────────

    private fun setupAppBlocking() {
        binding.rowAppBlocking.setOnClickListener {
            startActivity(Intent(this, AppSelectActivity::class.java))
        }
    }

    // ── Account ───────────────────────────────────────────────────────────────

    private fun updateAccountUI() {
        if (FirebaseManager.isLoggedIn) {
            binding.layoutLoggedOut.visibility = View.GONE
            binding.layoutLoggedIn.visibility  = View.VISIBLE
            binding.tvUserEmail.text = FirebaseManager.userEmail
            binding.btnLogout.setOnClickListener {
                FirebaseManager.signOut()
                updateAccountUI()
                loadFriends()
                Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show()
            }
        } else {
            binding.layoutLoggedOut.visibility = View.VISIBLE
            binding.layoutLoggedIn.visibility  = View.GONE
            binding.btnLogin.setOnClickListener       { showLoginDialog() }
            binding.btnSignUp.setOnClickListener      { showSignUpDialog() }
            binding.btnGoogleSignIn.setOnClickListener { launchGoogleSignIn() }
        }
    }

    private fun launchGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        // Sign out first so the account picker always shows
        client.signOut().addOnCompleteListener {
            googleSignInLauncher.launch(client.signInIntent)
        }
    }

    private fun showLoginDialog() {
        val layout  = buildAuthLayout()
        val email   = layout.getChildAt(0) as EditText
        val password = layout.getChildAt(1) as EditText

        AlertDialog.Builder(this)
            .setTitle("Log In")
            .setView(layout)
            .setPositiveButton("Log In") { _, _ ->
                val e = email.text.toString().trim()
                val p = password.text.toString()
                if (e.isEmpty() || p.isEmpty()) {
                    toast("Please fill in all fields"); return@setPositiveButton
                }
                FirebaseManager.signIn(e, p) { ok, err ->
                    runOnUiThread {
                        if (ok) {
                            toast("Welcome back!")
                            updateAccountUI()
                            loadFriends()
                        } else {
                            toast(err ?: "Login failed")
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSignUpDialog() {
        val layout   = buildAuthLayout(confirm = true)
        val email    = layout.getChildAt(0) as EditText
        val password = layout.getChildAt(1) as EditText
        val confirm  = layout.getChildAt(2) as EditText

        AlertDialog.Builder(this)
            .setTitle("Create Account")
            .setView(layout)
            .setPositiveButton("Sign Up") { _, _ ->
                val e  = email.text.toString().trim()
                val p  = password.text.toString()
                val p2 = confirm.text.toString()
                when {
                    e.isEmpty() || p.isEmpty() -> toast("Please fill in all fields")
                    p != p2                    -> toast("Passwords don't match")
                    p.length < 6               -> toast("Password must be at least 6 characters")
                    else -> FirebaseManager.signUp(e, p) { ok, err ->
                        runOnUiThread {
                            if (ok) {
                                toast("Account created! Welcome!")
                                updateAccountUI()
                                loadFriends()
                            } else {
                                toast(err ?: "Sign up failed")
                            }
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildAuthLayout(confirm: Boolean = false): LinearLayout {
        val dp = resources.displayMetrics.density
        val p  = (20 * dp).toInt()
        val vp = (8  * dp).toInt()

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(p, vp, p, 0)

            addView(editText("Email", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
            addView(editText("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
            if (confirm) addView(editText("Confirm Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        }
    }

    private fun editText(hint: String, inputType: Int) = EditText(this).apply {
        this.hint      = hint
        this.inputType = inputType
        val m = (8 * resources.displayMetrics.density).toInt()
        (layoutParams as? LinearLayout.LayoutParams)?.setMargins(0, m, 0, m)
            ?: run { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.setMargins(0, m, 0, m) } }
    }

    // ── Friends ───────────────────────────────────────────────────────────────

    private fun setupFriends() {
        binding.btnAddFriend.setOnClickListener { onAddFriendClicked() }
        loadFriends()
    }

    private fun onAddFriendClicked() {
        val input = binding.etFriendName.text.toString().trim()
        if (input.isEmpty()) { toast("Enter a username or email"); return }

        if (FirebaseManager.isLoggedIn) {
            // Require email when logged in — search Firestore
            if (!input.contains("@")) { toast("Enter the friend's email address"); return }
            binding.btnAddFriend.isEnabled = false
            FirebaseManager.addFriendByEmail(input) { ok, err ->
                runOnUiThread {
                    binding.btnAddFriend.isEnabled = true
                    if (ok) {
                        binding.etFriendName.text?.clear()
                        loadFriends()
                        toast("Friend added!")
                    } else {
                        toast(err ?: "Could not add friend")
                    }
                }
            }
        } else {
            // Offline / local mode — store by username
            if (localFriends.contains(input)) { toast("Already added"); return }
            localFriends.add(input)
            saveLocalFriends()
            binding.etFriendName.text?.clear()
            renderFriends()
        }
    }

    private fun loadFriends() {
        if (FirebaseManager.isLoggedIn) {
            FirebaseManager.getFriends { map ->
                runOnUiThread {
                    cloudFriends.clear()
                    cloudFriends.putAll(map)
                    renderFriends()
                }
            }
        } else {
            val stored = prefs.getString(KEY_FRIENDS, "") ?: ""
            localFriends.clear()
            if (stored.isNotEmpty()) localFriends.addAll(stored.split(",").filter { it.isNotBlank() })
            renderFriends()
        }
    }

    private fun saveLocalFriends() {
        prefs.edit().putString(KEY_FRIENDS, localFriends.joinToString(",")).apply()
    }

    private fun renderFriends() {
        binding.friendsContainer.removeAllViews()

        val isEmpty = if (FirebaseManager.isLoggedIn) cloudFriends.isEmpty() else localFriends.isEmpty()
        binding.tvNoFriends.visibility = if (isEmpty) View.VISIBLE else View.GONE

        if (FirebaseManager.isLoggedIn) {
            // hint label change
            binding.etFriendName.hint = "Friend's email"
            cloudFriends.forEach { (uid, email) ->
                addFriendRow(displayName = email) {
                    FirebaseManager.removeFriend(uid) { ok ->
                        if (ok) runOnUiThread { loadFriends() }
                    }
                }
            }
        } else {
            binding.etFriendName.hint = "Username"
            localFriends.forEach { name ->
                addFriendRow(displayName = name) {
                    localFriends.remove(name)
                    saveLocalFriends()
                    renderFriends()
                }
            }
        }
    }

    private fun addFriendRow(displayName: String, onRemove: () -> Unit) {
        val row = LayoutInflater.from(this)
            .inflate(R.layout.item_friend_row, binding.friendsContainer, false)
        row.findViewById<TextView>(R.id.tvFriendName).text = displayName
        row.findViewById<ImageButton>(R.id.btnRemoveFriend).setOnClickListener { onRemove() }
        binding.friendsContainer.addView(row)
    }

    // ── Util ──────────────────────────────────────────────────────────────────

    private fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}