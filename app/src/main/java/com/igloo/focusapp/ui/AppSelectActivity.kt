// app/src/main/java/com/igloo/focusapp/ui/AppSelectActivity.kt
package com.igloo.focusapp.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.igloo.focusapp.adapter.AppListAdapter
import com.igloo.focusapp.data.AppInfo
import com.igloo.focusapp.data.SessionManager
import com.igloo.focusapp.databinding.ActivityAppSelectBinding

class AppSelectActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppSelectBinding
    private lateinit var sessionManager: SessionManager
    private lateinit var adapter: AppListAdapter
    private val appList = mutableListOf<AppInfo>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppSelectBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager.getInstance(this)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(com.igloo.focusapp.R.string.title_select_apps)

        setupRecyclerView()
        loadApps()

        binding.fabSave.setOnClickListener {
            saveBlockedApps()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun setupRecyclerView() {
        adapter = AppListAdapter(appList) { position, isBlocked ->
            val app = appList[position]
            appList[position] = app.copy(isBlocked = isBlocked)
        }
        binding.rvApps.layoutManager = LinearLayoutManager(this)
        binding.rvApps.adapter = adapter
    }

    private fun loadApps() {
        binding.progressBar.visibility = View.VISIBLE

        Thread {
            val pm = packageManager
            val blockedApps = sessionManager.getBlockedApps().toSet()
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }

            val installedApps = pm.queryIntentActivities(mainIntent, PackageManager.GET_META_DATA)
                .map { resolveInfo ->
                    val pkg = resolveInfo.activityInfo.packageName
                    AppInfo(
                        packageName = pkg,
                        appName = resolveInfo.loadLabel(pm).toString(),
                        isBlocked = pkg in blockedApps
                    )
                }
                .filter { it.packageName != packageName }
                .sortedBy { it.appName.lowercase() }

            runOnUiThread {
                binding.progressBar.visibility = View.GONE
                appList.clear()
                appList.addAll(installedApps)
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun saveBlockedApps() {
        val blocked = appList.filter { it.isBlocked }.map { it.packageName }
        sessionManager.setBlockedApps(blocked)
        finish()
    }
}
