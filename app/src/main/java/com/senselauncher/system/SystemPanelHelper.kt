package com.senselauncher.system

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.senselauncher.data.prefs.PullDownAction

enum class PullDownTarget(val label: String) {
    NOTIFICATIONS("Notifications"),
    QUICK_SETTINGS("Quick Settings")
}

object SystemPanelHelper {

    const val SPLIT_RIGHT_THRESHOLD = 0.65f

    /**
     * Pure helper to map pull-down preference + horizontal start fraction (0f..1f) to target panel.
     */
    fun resolvePullDownTarget(action: PullDownAction, normalizedX: Float): PullDownTarget? {
        return when (action) {
            PullDownAction.OFF -> null
            PullDownAction.NOTIFICATIONS -> PullDownTarget.NOTIFICATIONS
            PullDownAction.QUICK_SETTINGS -> PullDownTarget.QUICK_SETTINGS
            PullDownAction.SPLIT -> {
                if (normalizedX >= SPLIT_RIGHT_THRESHOLD) {
                    PullDownTarget.QUICK_SETTINGS
                } else {
                    PullDownTarget.NOTIFICATIONS
                }
            }
        }
    }

    fun expand(context: Context, target: PullDownTarget): Boolean {
        return when (target) {
            PullDownTarget.NOTIFICATIONS -> expandNotifications(context)
            PullDownTarget.QUICK_SETTINGS -> expandQuickSettings(context)
        }
    }

    fun expandNotifications(context: Context): Boolean {
        if (invokeStatusBarMethod(context, "expandNotificationsPanel")) return true
        return SenseAccessibilityService.instance?.expandNotifications() == true
    }

    fun expandQuickSettings(context: Context): Boolean {
        if (invokeStatusBarMethod(context, "expandSettingsPanel")) return true
        if (SenseAccessibilityService.instance?.expandQuickSettings() == true) return true
        // Graceful fallback to standard notification shade if OEM lacks distinct settings method
        return expandNotifications(context)
    }

    fun isAccessibilityFallbackEnabled(): Boolean = SenseAccessibilityService.instance != null

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun invokeStatusBarMethod(context: Context, methodName: String): Boolean {
        return runCatching {
            val statusBarService = context.getSystemService("statusbar") ?: return false
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val method = statusBarManager.getMethod(methodName)
            method.invoke(statusBarService)
            true
        }.getOrDefault(false)
    }
}
