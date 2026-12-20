package com.ross.livemedia.qs

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Rect
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.ross.livemedia.BuildConfig
import com.ross.livemedia.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Optimized Quick Settings, Notification Shade & Heads-Up Live Activity detector for Android 16–18.
 * - Uses window titles & screen geometry (works on Android 17/18 Compose Flexiglass where root.childCount <= 2).
 * - Distinguishes full Notification Shade / Dual Shade from tapped Heads-Up Live Activity popups so
 *   LiveMedia can hide in the shade while freezing periodic notify() ticks during smooth chip-tap animations.
 * - Dynamically disables event delivery when no media is active.
 */
class QSStateListener : AccessibilityService() {
    private val logger = Logger("QSStateListener")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val boundsScratch = Rect()

    override fun onServiceConnected() {
        super.onServiceConnected()
        scope.launch {
            QSStateProvider.isMonitoringNeeded.collectLatest { needed ->
                applyEventMask(needed)
            }
        }
    }

    override fun onDestroy() {
        QSStateProvider.updateQsState(false)
        QSStateProvider.updateHeadsUpState(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun applyEventMask(enabled: Boolean) {
        val info = serviceInfo ?: return
        val desiredEvents = if (enabled) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        } else {
            0
        }
        val desiredFlags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        if (info.eventTypes != desiredEvents || info.flags != desiredFlags) {
            info.eventTypes = desiredEvents
            info.flags = desiredFlags
            serviceInfo = info
            if (BuildConfig.DEBUG) {
                logger.info("QS accessibility monitoring=$enabled")
            }
        }
        if (enabled) {
            scanCurrentWindows()
        } else {
            QSStateProvider.updateQsState(false)
            QSStateProvider.updateHeadsUpState(false)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !QSStateProvider.isMonitoringNeeded.value) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        scanCurrentWindows()
    }

    private fun scanCurrentWindows() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val screenBounds = wm.currentWindowMetrics.bounds
        val screenHeight = screenBounds.height().coerceAtLeast(1)
        val screenWidth = screenBounds.width().coerceAtLeast(1)

        var shadeOpen = false
        var headsUpOpen = false

        val currentWindows = runCatching { windows }.getOrNull().orEmpty()
        for (window in currentWindows) {
            if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) continue

            window.getBoundsInScreen(boundsScratch)
            val windowHeight = boundsScratch.height()
            val windowWidth = boundsScratch.width()

            // Skip tiny overlays & the thin top StatusBar strip itself
            if (windowHeight < (screenHeight * 0.08f).toInt()) continue

            val title = window.title?.toString().orEmpty()
            val isShadeTitle = title.equals(TITLE_NOTIFICATION_SHADE, ignoreCase = true) ||
                title.equals(TITLE_QUICK_SETTINGS, ignoreCase = true)

            val isSystemUiWindow = if (isShadeTitle) {
                true
            } else {
                // Fallback for OEMs with localized or null shade titles: only fetch root node when needed
                val root = window.root
                val isSysUi = root?.packageName?.toString() == SYSTEM_UI_PACKAGE
                isSysUi
            }

            if (!isSystemUiWindow) continue

            val isFullOrDualShade = windowHeight > screenHeight * 0.45f &&
                windowWidth > screenWidth * 0.42f

            if (isFullOrDualShade) {
                shadeOpen = true
                headsUpOpen = false
                break
            }

            // Tapped Live Activity / Heads-Up floating card sits below the status bar (e.g. 12%–42% of screen height)
            val isFloatingHeadsUp = isShadeTitle &&
                boundsScratch.top >= (screenHeight * 0.03f).toInt() &&
                windowWidth > screenWidth * 0.50f &&
                !window.isFocused

            if (isFloatingHeadsUp) {
                headsUpOpen = true
            }
        }

        QSStateProvider.updateQsState(shadeOpen)
        QSStateProvider.updateHeadsUpState(headsUpOpen)
    }

    override fun onInterrupt() {}

    companion object {
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        private const val TITLE_NOTIFICATION_SHADE = "NotificationShade"
        private const val TITLE_QUICK_SETTINGS = "QuickSettings"
    }
}
