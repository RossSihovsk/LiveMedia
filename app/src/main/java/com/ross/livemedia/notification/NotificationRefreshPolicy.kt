package com.ross.livemedia.notification

import com.ross.livemedia.media.MusicState
import com.ross.livemedia.storage.LockScreenNotificationStyle
import com.ross.livemedia.storage.PillContent
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.utils.needsTickerScroll
import kotlin.math.abs

internal object NotificationRefreshPolicy {
    const val BRIEF_TITLE_DURATION_MS = 3_500L
    private const val WORD_TICKER_INTERVAL_MS = 1_600L
    private const val NON_UNIT_SPEED_UPDATE_MS = 1_000L
    private const val TIMESTAMP_REFRESH_MS = 2_000L
    private const val PROGRESS_REFRESH_MS = 1_000L
    private const val LOCK_SCREEN_REFRESH_MS = 30_000L

    fun shouldRefreshProgress(state: MusicState, prefs: SettingsSnapshot): Boolean =
        prefs.showProgress && !state.isLiveStream && state.duration > 0L && state.isPlaying

    fun useLockScreenMetric(
        prefs: SettingsSnapshot,
        screenUnlocked: Boolean,
        supportsMetricStyle: Boolean,
    ): Boolean = !screenUnlocked && prefs.showOnAod && supportsMetricStyle &&
        prefs.lockScreenStyle == LockScreenNotificationStyle.METRIC

    fun nextDelayMs(
        state: MusicState,
        prefs: SettingsSnapshot,
        screenUnlocked: Boolean,
        screenInteractive: Boolean,
        supportsMetricStyle: Boolean,
        headsUpFrozen: Boolean,
        elapsedSinceTrackStartMs: Long,
    ): Long? {
        if ((!screenUnlocked && !prefs.showOnAod) || !state.isPlaying) return null
        val normalSpeed = abs(state.playbackSpeed - 1f) < 0.01f
        if (useLockScreenMetric(prefs, screenUnlocked, supportsMetricStyle)) {
            return if (screenInteractive && state.duration > 0L && !normalSpeed) LOCK_SCREEN_REFRESH_MS else null
        }

        val progressNeedsRefresh = shouldRefreshProgress(state, prefs)

        // Screen off / AOD: the Default card only changes when we repost it. Keep the progress
        // bar and timestamp moving, but skip pill-only updates that aren't visible there.
        if (!screenInteractive) {
            return when {
                progressNeedsRefresh -> PROGRESS_REFRESH_MS
                prefs.showTimestamp -> TIMESTAMP_REFRESH_MS
                else -> null
            }
        }

        if (headsUpFrozen && !progressNeedsRefresh) return null

        var delayMs: Long? = null
        fun consider(candidate: Long) {
            delayMs = delayMs?.let { minOf(it, candidate) } ?: candidate
        }

        if (prefs.pillContent == PillContent.TITLE_THEN_CHRONO &&
            elapsedSinceTrackStartMs < BRIEF_TITLE_DURATION_MS
        ) {
            consider((BRIEF_TITLE_DURATION_MS - elapsedSinceTrackStartMs).coerceAtLeast(150L))
        }
        val chronoPill = when (prefs.pillContent) {
            PillContent.ELAPSED, PillContent.REMAINING, PillContent.TITLE_THEN_CHRONO -> true
            else -> false
        }
        if (!normalSpeed && chronoPill) {
            consider(NON_UNIT_SPEED_UPDATE_MS)
        }
        if (prefs.pillContent == PillContent.TITLE && prefs.isScrollEnabled &&
            needsTickerScroll(state.title, state.artist, prefs.includeArtistInPill)
        ) {
            consider(WORD_TICKER_INTERVAL_MS)
        }
        if (prefs.showTimestamp) consider(TIMESTAMP_REFRESH_MS)
        if (progressNeedsRefresh) consider(PROGRESS_REFRESH_MS)
        return delayMs
    }
}
