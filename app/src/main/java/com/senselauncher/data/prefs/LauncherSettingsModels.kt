package com.senselauncher.data.prefs

enum class RefreshRateMode(val label: String, val description: String) {
    ADAPTIVE_120("Adaptive 120 Hz", "Variable refresh rate up to 120 Hz when active, drops when idle"),
    SYSTEM_DEFAULT("System", "Follow Android's default refresh rate behavior"),
    RATE_60("60 Hz", "Cap refresh rate at 60 Hz for maximum battery savings")
}

enum class PullDownAction(val label: String, val description: String) {
    SPLIT("Split", "Left side opens Notifications, right side opens Quick Settings"),
    NOTIFICATIONS("Notifications", "Pull down anywhere to open Notifications"),
    QUICK_SETTINGS("Quick Settings", "Pull down anywhere to open Quick Settings"),
    OFF("Off", "Disable pull-down gesture on Home screen")
}

/**
 * Represents a pinned entry in the dock: either an app or an app shortcut ("service").
 */
sealed class DockEntry {
    abstract val packageName: String
    abstract val storageKey: String

    data class App(override val packageName: String) : DockEntry() {
        override val storageKey: String = "app:$packageName"
    }

    data class Shortcut(
        override val packageName: String,
        val shortcutId: String,
        val label: String
    ) : DockEntry() {
        override val storageKey: String =
            "shortcut:${encodePart(packageName)}|${encodePart(shortcutId)}|${encodePart(label)}"
    }

    companion object {
        const val MAX_DOCK_ITEMS = 5

        fun serializeList(entries: List<DockEntry>): String {
            return entries.joinToString("\n") { it.storageKey }
        }

        fun deserializeList(raw: String): List<DockEntry> {
            if (raw.isBlank()) return emptyList()
            return raw.lineSequence()
                .mapNotNull { deserialize(it.trim()) }
                .distinctBy { it.storageKey }
                .toList()
        }

        fun deserialize(raw: String): DockEntry? {
            if (raw.isBlank()) return null
            return when {
                raw.startsWith("app:") -> {
                    val pkg = raw.removePrefix("app:").trim()
                    if (pkg.isNotEmpty()) App(pkg) else null
                }
                raw.startsWith("shortcut:") -> {
                    val payload = raw.removePrefix("shortcut:")
                    val parts = payload.split('|')
                    if (parts.size != 3) return null
                    val pkg = decodePart(parts[0])
                    val id = decodePart(parts[1])
                    val label = decodePart(parts[2])
                    if (pkg.isNotEmpty() && id.isNotEmpty()) {
                        Shortcut(packageName = pkg, shortcutId = id, label = label.ifBlank { id })
                    } else {
                        null
                    }
                }
                else -> App(raw) // Legacy raw package name compatibility
            }
        }

        private fun encodePart(value: String): String {
            val sb = StringBuilder(value.length)
            for (ch in value) {
                when (ch) {
                    '%' -> sb.append("%25")
                    '|' -> sb.append("%7C")
                    '\n' -> sb.append("%0A")
                    '\r' -> sb.append("%0D")
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun decodePart(value: String): String {
            val sb = StringBuilder(value.length)
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                if (ch == '%' && i + 2 < value.length) {
                    val code = value.substring(i, i + 3)
                    when (code) {
                        "%25" -> { sb.append('%'); i += 3; continue }
                        "%7C" -> { sb.append('|'); i += 3; continue }
                        "%0A" -> { sb.append('\n'); i += 3; continue }
                        "%0D" -> { sb.append('\r'); i += 3; continue }
                    }
                }
                sb.append(ch)
                i++
            }
            return sb.toString()
        }
    }
}
