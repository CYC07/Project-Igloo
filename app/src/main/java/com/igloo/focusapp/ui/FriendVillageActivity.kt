package com.igloo.focusapp.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.igloo.focusapp.data.FirebaseManager
import com.igloo.focusapp.databinding.ActivityFriendVillageBinding

class FriendVillageActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFriendVillageBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFriendVillageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val friendUid = intent.getStringExtra("friend_uid") ?: return finish()
        val friendEmail = intent.getStringExtra("friend_email") ?: "Friend's Village"

        binding.toolbar.title = friendEmail
        binding.toolbar.setNavigationOnClickListener { finish() }

        loadFriendData(friendUid)
    }

    private fun loadFriendData(uid: String) {
        FirebaseManager.getFriendData(uid) { data ->
            runOnUiThread {
                if (data == null) {
                    Toast.makeText(this, "Could not load village", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }

                @Suppress("UNCHECKED_CAST")
                val stats = data["stats"] as? Map<String, Any>
                val inhabitants = stats?.get("inhabitants")?.toString() ?: "0"
                val minutes = stats?.get("totalMinutes")?.toString()?.toLongOrNull() ?: 0L
                val hours = minutes / 60

                binding.tvInhabitants.text = inhabitants
                binding.tvFocusTime.text = "${hours}h"

                @Suppress("UNCHECKED_CAST")
                val igloos = data["unlockedIgloos"] as? List<String>
                if (igloos != null) {
                    binding.villageView.setRemoteVillage(igloos)
                }
            }
        }
    }
}
