package com.senselauncher.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.View
import android.view.Window
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.senselauncher.data.prefs.RefreshRateMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Kotlin representation of an Android Display.Mode for easy unit testing.
 */
data class DisplayModeCandidate(
    val modeId: Int,
    val width: Int,
    val height: Int,
    val refreshRate: Float,
    val alternativeRefreshRates: List<Float> = emptyList()
)

@Immutable
data class DisplayModeSelection(
    val preferredModeId: Int,
    val preferredRefreshRate: Float,
    val minSupportedHz: Int,
    val maxSupportedHz: Int,
    val targetHz: Float,
    val supportsSeamlessHighRefresh: Boolean,
    val isPowerSaveActive: Boolean,
    val effectiveMode: RefreshRateMode
) {
    val summaryLabel: String
        get() = when {
            isPowerSaveActive -> "Battery Saver active · system default"
            maxSupportedHz <= 61 -> "Display: ${maxSupportedHz} Hz"
            effectiveMode == RefreshRateMode.SYSTEM_DEFAULT -> "System default ($minSupportedHz–$maxSupportedHz Hz panel)"
            effectiveMode == RefreshRateMode.RATE_60 -> "Capped at 60 Hz ($maxSupportedHz Hz panel)"
            supportsSeamlessHighRefresh -> "Adaptive VRR: $minSupportedHz–${targetHz.roundToInt()} Hz (seamless)"
            else -> "High refresh: up to ${targetHz.roundToInt()} Hz"
        }
}

object RefreshRateSelector {
    // Tolerance covers 119.88 Hz / 120.00001 Hz while keeping 144 Hz / 165 Hz out of the 120 Hz cap
    const val MAX_TARGET_HZ = 121.5f
    private const val SIXTY_HZ_MIN = 58.0f
    private const val SIXTY_HZ_MAX = 61.5f

    fun selectDisplayMode(
        modes: List<DisplayModeCandidate>,
        currentModeId: Int,
        requestedMode: RefreshRateMode,
        isPowerSaveMode: Boolean
    ): DisplayModeSelection {
        if (modes.isEmpty()) {
            return DisplayModeSelection(
                preferredModeId = 0,
                preferredRefreshRate = 0f,
                minSupportedHz = 60,
                maxSupportedHz = 60,
                targetHz = 60f,
                supportsSeamlessHighRefresh = false,
                isPowerSaveActive = isPowerSaveMode,
                effectiveMode = requestedMode
            )
        }

        val current = modes.firstOrNull { it.modeId == currentModeId } ?: modes.first()
        val sameResModes = modes.filter { it.width == current.width && it.height == current.height }
            .ifEmpty { modes }

        val allRates = buildList {
            sameResModes.forEach { mode ->
                add(mode.refreshRate)
                addAll(mode.alternativeRefreshRates)
            }
        }
        val minHz = (allRates.minOrNull() ?: current.refreshRate).roundToInt().coerceAtLeast(1)
        val maxHz = (allRates.maxOrNull() ?: current.refreshRate).roundToInt().coerceAtLeast(minHz)

        if (isPowerSaveMode || requestedMode == RefreshRateMode.SYSTEM_DEFAULT) {
            return DisplayModeSelection(
                preferredModeId = 0,
                preferredRefreshRate = 0f,
                minSupportedHz = minHz,
                maxSupportedHz = maxHz,
                targetHz = current.refreshRate.coerceAtMost(120f),
                supportsSeamlessHighRefresh = sameResModes.any { it.alternativeRefreshRates.isNotEmpty() },
                isPowerSaveActive = isPowerSaveMode,
                effectiveMode = requestedMode
            )
        }

        if (requestedMode == RefreshRateMode.RATE_60) {
            val mode60 = sameResModes
                .filter { it.refreshRate in SIXTY_HZ_MIN..SIXTY_HZ_MAX }
                .minByOrNull { abs(it.refreshRate - 60f) }
            return DisplayModeSelection(
                preferredModeId = mode60?.modeId ?: 0,
                preferredRefreshRate = mode60?.refreshRate ?: 60f,
                minSupportedHz = minHz,
                maxSupportedHz = maxHz,
                targetHz = mode60?.refreshRate ?: 60f,
                supportsSeamlessHighRefresh = mode60?.alternativeRefreshRates?.isNotEmpty() == true,
                isPowerSaveActive = false,
                effectiveMode = requestedMode
            )
        }

        // ADAPTIVE_120: select highest refresh rate at current resolution capped at 120 Hz
        val eligibleModes = sameResModes.filter { it.refreshRate <= MAX_TARGET_HZ }
        val targetMode = eligibleModes.maxByOrNull { it.refreshRate }
        val targetHz = targetMode?.refreshRate ?: 120f
        val supportsSeamless = current.alternativeRefreshRates.any { abs(it - targetHz) <= 1.5f } ||
            (targetMode?.alternativeRefreshRates?.isNotEmpty() == true)

        if (targetMode == null || targetMode.refreshRate <= SIXTY_HZ_MAX) {
            // 60 Hz panel (or exotic >120 Hz-only panel where preferredRefreshRate caps to 120)
            val fallbackRate = if (targetMode == null) 120f else 0f
            return DisplayModeSelection(
                preferredModeId = 0,
                preferredRefreshRate = fallbackRate,
                minSupportedHz = minHz,
                maxSupportedHz = maxHz,
                targetHz = if (targetMode == null) 120f else targetMode.refreshRate,
                supportsSeamlessHighRefresh = supportsSeamless,
                isPowerSaveActive = false,
                effectiveMode = requestedMode
            )
        }

        return DisplayModeSelection(
            preferredModeId = targetMode.modeId,
            preferredRefreshRate = targetMode.refreshRate,
            minSupportedHz = minHz,
            maxSupportedHz = maxHz,
            targetHz = targetMode.refreshRate,
            supportsSeamlessHighRefresh = supportsSeamless,
            isPowerSaveActive = false,
            effectiveMode = requestedMode
        )
    }
}

/**
 * Coordinates variable refresh rate up to 120 Hz across API 26–35+:
 * - API 35+: native Adaptive Refresh Rate (touch boost + View.setRequestedFrameRate ramping)
 * - API 31–34: seamless mode toggling on interaction/animation when supported by the panel
 * - API 26–30 / non-seamless panels: applies peak mode (<= 120 Hz) only while resumed to prevent flicker
 * - Always yields to system defaults during Power Save Mode or when paused.
 */
class RefreshRateController(
    private val activity: Activity,
    private val onSummaryChanged: (String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val powerManager = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var requestedMode: RefreshRateMode = RefreshRateMode.ADAPTIVE_120
    private var isResumed = false
    private var isTouchActive = false
    private var isContinuousAnimationActive = false
    private var lastSelection: DisplayModeSelection? = null
    private var receiverRegistered = false

    private val idleRunnable = Runnable {
        isTouchActive = false
        applyFrameRateHint()
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (isResumed) {
                recomputeAndApply()
            }
        }
    }

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED && isResumed) {
                recomputeAndApply()
            }
        }
    }

    fun setMode(mode: RefreshRateMode) {
        if (requestedMode == mode && lastSelection != null) return
        requestedMode = mode
        recomputeAndApply()
    }

    fun onResume() {
        isResumed = true
        displayManager?.registerDisplayListener(displayListener, handler)
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                activity,
                powerSaveReceiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        onUserInteraction()
        recomputeAndApply()
    }

    fun onPause() {
        isResumed = false
        handler.removeCallbacks(idleRunnable)
        isTouchActive = false
        isContinuousAnimationActive = false
        displayManager?.unregisterDisplayListener(displayListener)
        if (receiverRegistered) {
            runCatching { activity.unregisterReceiver(powerSaveReceiver) }
            receiverRegistered = false
        }
        resetWindowToDefault()
    }

    fun onDestroy() {
        handler.removeCallbacks(idleRunnable)
    }

    fun onUserInteraction() {
        if (!isResumed) return
        val wasActive = isActive
        isTouchActive = true
        handler.removeCallbacks(idleRunnable)
        handler.postDelayed(idleRunnable, IDLE_TIMEOUT_MS)
        if (!wasActive) {
            applyFrameRateHint()
        }
    }

    fun setContinuousAnimation(active: Boolean) {
        if (isContinuousAnimationActive == active) return
        isContinuousAnimationActive = active
        if (active) {
            handler.removeCallbacks(idleRunnable)
        } else if (isTouchActive) {
            handler.removeCallbacks(idleRunnable)
            handler.postDelayed(idleRunnable, IDLE_TIMEOUT_MS)
        }
        applyFrameRateHint()
    }

    private val isActive: Boolean
        get() = isTouchActive || isContinuousAnimationActive

    private fun recomputeAndApply() {
        val display = getCurrentDisplay() ?: return
        val currentMode = display.mode
        val candidates = display.supportedModes.map { mode ->
            val altRates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mode.alternativeRefreshRates.toList()
            } else {
                emptyList()
            }
            DisplayModeCandidate(
                modeId = mode.modeId,
                width = mode.physicalWidth,
                height = mode.physicalHeight,
                refreshRate = mode.refreshRate,
                alternativeRefreshRates = altRates
            )
        }

        val isPowerSave = powerManager?.isPowerSaveMode == true
        val selection = RefreshRateSelector.selectDisplayMode(
            modes = candidates,
            currentModeId = currentMode.modeId,
            requestedMode = requestedMode,
            isPowerSaveMode = isPowerSave
        )
        lastSelection = selection
        onSummaryChanged(selection.summaryLabel)
        applyFrameRateHint()
    }

    private fun applyFrameRateHint() {
        if (!isResumed) return
        val window = activity.window ?: return
        val selection = lastSelection ?: return

        val shouldBoost = selection.effectiveMode == RefreshRateMode.ADAPTIVE_120 &&
            !selection.isPowerSaveActive

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            applyApi35Hints(window, selection, shouldBoost)
        }

        val attrs = window.attributes
        val targetModeId: Int
        val targetRate: Float

        when {
            selection.isPowerSaveActive || selection.effectiveMode == RefreshRateMode.SYSTEM_DEFAULT -> {
                targetModeId = 0
                targetRate = 0f
            }
            selection.effectiveMode == RefreshRateMode.RATE_60 -> {
                targetModeId = selection.preferredModeId
                targetRate = selection.preferredRefreshRate
            }
            selection.supportsSeamlessHighRefresh -> {
                // Seamless VRR panel: ramp up when interacting/animating, release to system adaptive when idle
                if (isActive) {
                    targetModeId = selection.preferredModeId
                    targetRate = selection.preferredRefreshRate
                } else {
                    targetModeId = 0
                    targetRate = 0f
                }
            }
            else -> {
                // Non-seamless panel: hold peak mode (<= 120 Hz) while resumed to avoid black flicker
                targetModeId = selection.preferredModeId
                targetRate = selection.preferredRefreshRate
            }
        }

        if (attrs.preferredDisplayModeId != targetModeId || abs(attrs.preferredRefreshRate - targetRate) > 0.1f) {
            attrs.preferredDisplayModeId = targetModeId
            attrs.preferredRefreshRate = targetRate
            window.attributes = attrs
        }
    }

    private fun applyApi35Hints(window: Window, selection: DisplayModeSelection, shouldBoost: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        window.setFrameRateBoostOnTouchEnabled(shouldBoost)
        window.setFrameRatePowerSavingsBalanced(shouldBoost || selection.isPowerSaveActive)

        val decorView = window.decorView
        val desiredRate = when {
            selection.isPowerSaveActive || selection.effectiveMode == RefreshRateMode.SYSTEM_DEFAULT ->
                View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
            selection.effectiveMode == RefreshRateMode.RATE_60 -> 60f
            isActive -> selection.targetHz
            else -> View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
        }
        if (decorView.requestedFrameRate != desiredRate &&
            !(decorView.requestedFrameRate.isNaN() && desiredRate.isNaN())
        ) {
            decorView.setRequestedFrameRate(desiredRate)
        }
    }

    private fun resetWindowToDefault() {
        val window = activity.window ?: return
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != 0 || attrs.preferredRefreshRate != 0f) {
            attrs.preferredDisplayModeId = 0
            attrs.preferredRefreshRate = 0f
            window.attributes = attrs
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.decorView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
        }
    }

    private fun getCurrentDisplay(): Display? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }
    }

    companion object {
        private const val IDLE_TIMEOUT_MS = 1_800L
    }
}
