package com.ross.livemedia.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import com.ross.livemedia.media.AlbumArtCache
import com.ross.livemedia.media.CachedArtwork
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.storage.NotificationCardStyle
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.utils.buildArtistAlbumTitle
import com.ross.livemedia.utils.buildBaseBigTextStyle
import com.ross.livemedia.utils.buildNativeProgressStyle
import com.ross.livemedia.utils.combineProviderAndTimestamp
import com.ross.livemedia.utils.provideShortCriticalText

internal class StandardNotificationBuilder(
    private val context: Context,
    private val artCache: AlbumArtCache,
    private val transportActions: NotificationTransportActions,
) {
    fun build(
        musicState: MusicState,
        prefs: SettingsSnapshot,
        elapsedSinceTrackStartMs: Long,
        positionMs: Long,
        musicAppName: String,
        contentIntent: PendingIntent?,
        smallIcon: Icon,
        cachedArtwork: CachedArtwork?,
    ): BuiltNotification {
        val durationMs = musicState.duration
        // Use only a color extracted from this track's cover. Player notification colors
        // are often unrelated to the artwork and can make the bar/icon visibly disagree.
        val progressAccentColor = cachedArtwork?.accentColor
        val accentColor: Int? = if (prefs.useDynamicColor) {
            progressAccentColor
        } else {
            null
        }

        val effectiveStyle = prefs.notificationStyle

        val pillMode = prefs.pillContent
        val shortCriticalText = provideShortCriticalText(
            title = musicState.title,
            artist = musicState.artist,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = musicState.isPlaying,
            playbackSpeed = musicState.playbackSpeed,
            pillContent = pillMode,
            isScrollEnabled = prefs.isScrollEnabled,
            includeArtistInPill = prefs.includeArtistInPill,
            elapsedSinceTrackStartMs = elapsedSinceTrackStartMs,
            canUseNativeChronometer = false,
            briefTitleDurationMs = NotificationRefreshPolicy.BRIEF_TITLE_DURATION_MS,
        )

        val subText = combineProviderAndTimestamp(
            musicProvider = musicAppName,
            showMusicProvider = prefs.showMusicProvider,
            showTimestamp = prefs.showTimestamp,
            positionMs = positionMs,
            durationMs = durationMs
        )

        val builder = Notification.Builder(context, MediaNotificationListenerService.CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(musicState.title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(
                if (prefs.showOnAod) Notification.VISIBILITY_PUBLIC
                else Notification.VISIBILITY_PRIVATE
            )
            .setShortCriticalText(shortCriticalText)
            .setSubText(subText)
            .setShowWhen(false)
            .setUsesChronometer(false)

        if (Build.VERSION.SDK_INT >= 37) {
            builder.setRequestPromotedOngoing(true)
            builder.addExtras(Bundle().apply {
                putBoolean(Notification.EXTRA_PREFER_SMALL_ICON, true)
            })
        } else {
            builder.addExtras(Bundle().apply {
                putBoolean("android.requestPromotedOngoing", true)
            })
        }

        if (accentColor != null) {
            builder.setColor(accentColor)
        }

        var progressUnit = -1
        when (effectiveStyle) {
            NotificationCardStyle.PROGRESS -> {
                if (prefs.showProgress) {
                    progressUnit = (positionMs / 1000L).toInt()
                    builder.setStyle(
                        buildNativeProgressStyle(
                            context = context,
                            durationMs = durationMs,
                            positionMs = positionMs,
                            accentColor = progressAccentColor,
                            isIndeterminate = musicState.isLiveStream
                        )
                    )
                } else {
                    builder.setStyle(buildBaseBigTextStyle())
                }
            }
            NotificationCardStyle.COMPACT -> {
                builder.setStyle(buildBaseBigTextStyle())
                if (prefs.showProgress && !musicState.isLiveStream) {
                    progressUnit = (positionMs / 1000L).toInt()
                    builder.setProgress(
                        (durationMs / 1000L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt(),
                        (positionMs / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                        false
                    )
                }
            }
        }

        if (prefs.showAlbumArt && cachedArtwork?.bitmap != null) {
            builder.setLargeIcon(cachedArtwork.bitmap)
        }

        val contentText = if (prefs.showArtistName || prefs.showAlbumName) {
            buildArtistAlbumTitle(
                showArtistName = prefs.showArtistName,
                showAlbumName = prefs.showAlbumName,
                musicState = musicState
            )
        } else {
            ""
        }
        if (contentText.isNotEmpty()) {
            builder.setContentText(contentText)
        }

        val sourceActions = artCache.getSourceActions(musicState.packageName)
        val effectiveActions = prefs.resolveActions(musicState.packageName)
        if (prefs.showActionButtons) {
            transportActions.addTo(
                builder = builder,
                state = musicState,
                prefs = prefs,
                effectiveActions = effectiveActions,
                sourceActions = sourceActions,
                artworkAccentColor = progressAccentColor
            )
        }

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent)
        }

        val fingerprint = buildString {
            append(musicState.trackKey).append('|')
            append(musicState.isEffectivelyPlaying).append('|')
            append(musicState.isPlaying).append('|')
            append(musicState.artCacheKey).append('|')
            append(effectiveStyle.ordinal).append('|')
            append(shortCriticalText).append('|')
            append(subText).append('|')
            append(contentText).append('|')
            append(progressUnit).append('|')
            append(accentColor).append('|')
            append(prefs.showAlbumArt).append('|')
            append(prefs.showActionButtons).append('|')
            append(prefs.useIconOnlyActions).append('|')
            effectiveActions.forEach { append(it).append('|') }
            append(prefs.showOnAod).append('|')
            append(prefs.includeArtistInPill).append('|')
            append(sourceActions?.hashCode() ?: 0)
        }

        return BuiltNotification(builder.build(), fingerprint)
    }
}
