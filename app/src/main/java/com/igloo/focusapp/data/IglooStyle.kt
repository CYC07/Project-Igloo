package com.igloo.focusapp.data

data class IglooStyle(
    val id: String,
    val name: String,
    val isLocked: Boolean,
    val unlockRequirement: String? = null,
    val imageResId: Int? = null
)
