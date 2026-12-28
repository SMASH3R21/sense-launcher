package com.senselauncher.data.apps

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import com.senselauncher.data.prefs.DockEntry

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

private val WORD_DELIMITERS = charArrayOf(' ', '-', '_')

@Immutable
data class AppInfo(
    val packageName: String,
    val label: String,
    val activityName: String,
    val icon: ImageBitmap? = null,
    val category: AppCategory,
    val labelLower: String = label.lowercase(),
    val pkgLower: String = packageName.lowercase(),
    val words: List<String> = labelLower.split(*WORD_DELIMITERS).filter { it.isNotBlank() },
    val acronym: String = words.mapNotNull { it.firstOrNull() }.joinToString("")
)

@Immutable
data class AppShortcutItem(
    val id: String,
    val packageName: String,
    val label: String,
    val icon: ImageBitmap? = null
)

@Immutable
data class ResolvedDockItem(
    val entry: DockEntry,
    val label: String,
    val icon: ImageBitmap?,
    val parentApp: AppInfo?
)
