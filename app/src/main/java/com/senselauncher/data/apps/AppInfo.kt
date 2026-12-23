package com.senselauncher.data.apps

import android.graphics.drawable.Drawable

enum class AppCategory(val label: String) {
    ALL("All"),
    SOCIAL("Social"),
    MEDIA("Media"),
    PRODUCTIVITY("Work"),
    FINANCE("Finance"),
    SHOPPING("Shopping"),
    TOOLS("Tools"),
    GAMES("Games"),
    OTHER("Other")
}

data class AppInfo(
    val packageName: String,
    val label: String,
    val activityName: String,
    val icon: Drawable?,
    val category: AppCategory
)
