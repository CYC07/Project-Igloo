package com.igloo.focusapp.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.igloo.focusapp.R

class FriendsAdapter(
    private val friends: List<Pair<String, String>>,
    private val onVisitClick: (String, String) -> Unit
) : RecyclerView.Adapter<FriendsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvEmail: TextView = view.findViewById(R.id.tvFriendEmail)
        val btnVisit: MaterialButton = view.findViewById(R.id.btnVisitFriend)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_friend, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val friend = friends[position]
        holder.tvEmail.text = friend.second
        holder.btnVisit.setOnClickListener { onVisitClick(friend.first, friend.second) }
    }

    override fun getItemCount(): Int = friends.size
}
