package com.ross.livemedia.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.annotation.RequiresApi
import com.ross.livemedia.R
import com.ross.livemedia.media.AlbumArtCache
import com.ross.livemedia.media.CachedArtwork
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.utils.formatTime
import com.ross.livemedia.utils.resolveNotificationAccent
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

internal class LockScreenMetricNotificationBuilder(
    private val context: Context,
    private val artCache: AlbumArtCache,
    private val transportActions: NotificationTransportActions,
) {
    @RequiresApi(37)
    fun build(
        state: MusicState,
        providerName: String,
        contentIntent: PendingIntent?,
        positionMs: Long,
        prefs: SettingsSnapshot,
        smallIcon: Icon,
        artwork: CachedArtwork?,
    ): BuiltNotification {
        val accentColor = resolveNotificationAccent(artwork?.accentColor, prefs.useDynamicColor)
        val header = providerName.takeIf { prefs.showMusicProvider }
        val sourceActions = artCache.getSourceActions(state.packageName)
        val builder = Notification.Builder(context, MediaNotificationListenerService.CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(state.title)
            .setStyle(buildMetricStyle(state, positionMs, prefs))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setRequestPromotedOngoing(true)
            .setSubText(header)
        builder.addExtras(Bundle().apply { putBoolean(Notification.EXTRA_PREFER_SMALL_ICON, true) })
        if (accentColor != null) builder.setColor(accentColor)
        if (prefs.showAlbumArt && artwork?.bitmap != null) builder.setLargeIcon(artwork.bitmap)
        if (prefs.showActionButtons) {
            transportActions.addTo(
                builder = builder,
                state = state,
                prefs = prefs,
                effectiveActions = prefs.resolveActions(state.packageName),
                sourceActions = sourceActions,
            )
        }
        if (contentIntent != null) builder.setContentIntent(contentIntent)

        val refreshUnit = if (state.isPlaying && abs(state.playbackSpeed - 1f) >= 0.01f) {
            positionMs / 1000L
        } else 0L
        val fingerprint = buildString {
            append("metric|").append(state.trackKey).append('|')
            append(state.artCacheKey).append('|').append(accentColor).append('|')
            append(state.isPlaying).append('|').append(state.basePosition).append('|')
            append(state.lastPositionUpdateTime).append('|').append(state.playbackSpeed).append('|')
            append(state.duration).append('|').append(state.actions).append('|')
            append(prefs.showArtistName).append('|').append(prefs.showAlbumName).append('|')
            append(header).append('|').append(refreshUnit).append('|')
            append(prefs.showAlbumArt).append('|').append(prefs.showActionButtons).append('|')
            append(prefs.useIconOnlyActions).append('|')
            prefs.resolveActions(state.packageName).forEach { append(it).append('|') }
            append(sourceActions?.hashCode() ?: 0)
        }
        return BuiltNotification(builder.build(), fingerprint)
    }

    @RequiresApi(37)
    private fun buildMetricStyle(
        state: MusicState,
        positionMs: Long,
        prefs: SettingsSnapshot,
    ): Notification.MetricStyle {
        val style = Notification.MetricStyle()
        if (state.duration <= 0L) {
            style.addMetric(
                Notification.Metric(
                    Notification.Metric.FixedText(context.getString(R.string.lock_screen_live_stream)),
                    context.getString(R.string.metric_status),
                )
            )
            return style
        }

        val artist = state.artist.takeIf { prefs.showArtistName && it.isNotBlank() }
        val album = state.albumName.takeIf { prefs.showAlbumName && it.isNotBlank() }
        val timerFormat = Notification.Metric.TimeDifference.FORMAT_CHRONOMETER
        val elapsed = if (state.isPlaying && abs(state.playbackSpeed - 1f) < 0.01f) {
            Notification.Metric.TimeDifference.forStopwatch(Instant.now().minusMillis(positionMs), timerFormat)
        } else {
            Notification.Metric.TimeDifference.forPausedStopwatch(Duration.ofMillis(positionMs), timerFormat)
        }
        style.addMetric(Notification.Metric(elapsed, artist ?: context.getString(R.string.pill_option_elapsed)))
        style.addMetric(
            Notification.Metric(
                Notification.Metric.FixedText(formatTime(state.duration)),
                album ?: context.getString(R.string.metric_duration),
            )
        )
        return style
    }
}
