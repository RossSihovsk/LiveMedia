package com.ross.livemedia.notification

import com.ross.livemedia.media.CachedArtwork
import com.ross.livemedia.media.MusicProvider
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.utils.resolveNotificationAccent

internal object NotificationPreviewPublisher {
    fun publish(
        state: MusicState,
        providerName: String,
        positionMs: Long,
        artwork: CachedArtwork?,
        useDynamicColor: Boolean,
    ) {
        val provider = MusicProvider.getByAppNameOrPackage(providerName, state.packageName)
        NotificationPreviewState.publish(
            NotificationPreviewTrack(
                packageName = state.packageName,
                title = state.title,
                artist = state.artist,
                album = state.albumName,
                providerName = providerName,
                providerIconRes = provider.iconRes,
                positionMs = positionMs,
                durationMs = state.duration,
                isPlaying = state.isEffectivelyPlaying,
                albumArt = artwork?.bitmap ?: state.albumArt,
                accentColor = resolveNotificationAccent(artwork?.accentColor, useDynamicColor),
            )
        )
    }
}
