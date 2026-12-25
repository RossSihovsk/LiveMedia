package com.ross.livemedia.notification

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificationPreviewTrack(
    val packageName: String = "",
    val title: String,
    val artist: String,
    val album: String,
    val providerName: String,
    val providerIconRes: Int,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    val albumArt: Bitmap?,
    val accentColor: Int?
)

object NotificationPreviewState {
    private val mutableTrack = MutableStateFlow<NotificationPreviewTrack?>(null)
    val track: StateFlow<NotificationPreviewTrack?> = mutableTrack.asStateFlow()

    fun publish(track: NotificationPreviewTrack) {
        mutableTrack.value = track
    }

    fun clear() {
        mutableTrack.value = null
    }
}
