package com.senselauncher.system

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

/**
 * Optional minimal AccessibilityService used purely as a fallback to expand
 * Notifications or Quick Settings on devices that restrict EXPAND_STATUS_BAR.
 * Reads no screen content and observes no user events.
 */
class SenseAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instanceRef = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instanceRef = null
        super.onDestroy()
    }

    fun expandNotifications(): Boolean {
        return runCatching { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }.getOrDefault(false)
    }

    fun expandQuickSettings(): Boolean {
        return runCatching { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) }.getOrDefault(false)
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<SenseAccessibilityService>? = null

        val instance: SenseAccessibilityService?
            get() = instanceRef?.get()
    }
}
