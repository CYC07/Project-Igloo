// app/src/main/java/com/igloo/focusapp/adapter/AppListAdapter.kt
package com.igloo.focusapp.adapter

import android.content.pm.PackageManager
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.igloo.focusapp.data.AppInfo
import com.igloo.focusapp.databinding.ItemAppBinding

class AppListAdapter(
    private val apps: MutableList<AppInfo>,
    private val onToggle: (position: Int, isBlocked: Boolean) -> Unit
) : RecyclerView.Adapter<AppListAdapter.AppViewHolder>() {

    inner class AppViewHolder(private val binding: ItemAppBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(app: AppInfo, position: Int) {
            binding.tvAppName.text = app.appName

            // Load app icon
            try {
                val icon = binding.root.context.packageManager.getApplicationIcon(app.packageName)
                binding.ivAppIcon.setImageDrawable(icon)
            } catch (e: PackageManager.NameNotFoundException) {
                binding.ivAppIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }

            // Clear listener before setting checked state to prevent firing on rebind
            binding.switchBlock.setOnCheckedChangeListener(null)
            binding.switchBlock.isChecked = app.isBlocked
            binding.switchBlock.setOnCheckedChangeListener { _, isChecked ->
                onToggle(position, isChecked)
            }

            binding.root.setOnClickListener {
                val newState = !binding.switchBlock.isChecked
                binding.switchBlock.isChecked = newState
                onToggle(position, newState)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AppViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(apps[position], position)
    }

    override fun getItemCount(): Int = apps.size
}
