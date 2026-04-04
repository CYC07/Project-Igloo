package com.igloo.focusapp.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.button.MaterialButton
import com.igloo.focusapp.R
import com.igloo.focusapp.data.IglooItem

class StoreAdapter(
    private var items: List<IglooItem>,
    private val onBuyClick: (IglooItem) -> Unit
) : RecyclerView.Adapter<StoreAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivIglooIcon)
        val tvName: TextView = view.findViewById(R.id.tvIglooName)
        val btnBuy: MaterialButton = view.findViewById(R.id.btnBuyIgloo)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_store_igloo, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.tvName.text = item.name

        // Using Glide for efficient image loading with downsampling and caching
        Glide.with(holder.ivIcon.context)
            .load(item.drawableRes)
            .override(200, 200) // Downsample to save memory/cpu
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .into(holder.ivIcon)

        holder.btnBuy.text = "${item.price} Hooks"
        holder.btnBuy.isEnabled = true
        holder.btnBuy.setOnClickListener { onBuyClick(item) }
    }

    override fun getItemCount(): Int = items.size

    fun updateData(newItems: List<IglooItem>) {
        this.items = newItems
        notifyDataSetChanged()
    }
}
