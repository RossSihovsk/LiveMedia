package com.ross.livemedia.media

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import androidx.core.net.toUri

data class MusicState(
    val title: String,
    val artist: String,
    val albumArt: Bitmap?,
    val albumArtUri: Uri?,
    val playbackStateCode: Int,
    val isPlaying: Boolean,
    val isTransientActive: Boolean,
    val duration: Long,
    val basePosition: Long,
    val lastPositionUpdateTime: Long,
    val playbackSpeed: Float,
    val actions: Long,
    val packageName: String,
    val albumName: String,
    val sessionActivity: PendingIntent?,
    val sessionToken: MediaSession.Token?,
    val artBitmapSignature: Long,
) {
    val isEffectivelyPlaying: Boolean
        get() = isPlaying || isTransientActive

    val trackKey: String
        get() = "$packageName|$title|$artist|$albumName"

    val artCacheKey: String
        get() = "$packageName|${albumArtUri ?: "$title|$albumName"}|$artBitmapSignature"

    val isLiveStream: Boolean
        get() = duration <= 0L

    fun interpolatedPosition(nowElapsedRealtime: Long = SystemClock.elapsedRealtime()): Long {
        val raw = if (isPlaying && lastPositionUpdateTime > 0L) {
            val deltaMs = (nowElapsedRealtime - lastPositionUpdateTime).coerceAtLeast(0L)
            basePosition + (deltaMs * playbackSpeed).toLong()
        } else {
            basePosition
        }
        return if (duration > 0L) {
            raw.coerceIn(0L, duration)
        } else {
            raw.coerceAtLeast(0L)
        }
    }

    fun supportsAction(actionFlag: Long): Boolean = (actions and actionFlag) != 0L

    fun isRoutineHeartbeatOf(previous: MusicState?): Boolean {
        if (previous == null) return false
        if (title != previous.title ||
            artist != previous.artist ||
            albumName != previous.albumName ||
            packageName != previous.packageName ||
            playbackStateCode != previous.playbackStateCode ||
            duration != previous.duration ||
            playbackSpeed != previous.playbackSpeed ||
            actions != previous.actions ||
            albumArtUri != previous.albumArtUri ||
            artBitmapSignature != previous.artBitmapSignature ||
            sessionToken != previous.sessionToken
        ) {
            return false
        }
        if (!isPlaying) {
            return kotlin.math.abs(basePosition - previous.basePosition) < 1_000L
        }
        val expectedPos = previous.interpolatedPosition(lastPositionUpdateTime)
        return kotlin.math.abs(basePosition - expectedPos) < 1_800L
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as MusicState
        return title == other.title &&
            artist == other.artist &&
            packageName == other.packageName &&
            albumName == other.albumName &&
            playbackStateCode == other.playbackStateCode &&
            duration == other.duration &&
            basePosition == other.basePosition &&
            lastPositionUpdateTime == other.lastPositionUpdateTime &&
            playbackSpeed == other.playbackSpeed &&
            actions == other.actions &&
            albumArtUri == other.albumArtUri &&
            artBitmapSignature == other.artBitmapSignature &&
            sessionToken == other.sessionToken
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + packageName.hashCode()
        result = 31 * result + albumName.hashCode()
        result = 31 * result + playbackStateCode
        result = 31 * result + duration.hashCode()
        result = 31 * result + basePosition.hashCode()
        result = 31 * result + lastPositionUpdateTime.hashCode()
        result = 31 * result + playbackSpeed.hashCode()
        result = 31 * result + actions.hashCode()
        result = 31 * result + (albumArtUri?.hashCode() ?: 0)
        result = 31 * result + artBitmapSignature.hashCode()
        result = 31 * result + (sessionToken?.hashCode() ?: 0)
        return result
    }

    companion object {
        const val EMPTY_ALBUM = ""
        const val EMPTY_ARTIST = ""

        fun from(
            metadata: MediaMetadata,
            playbackState: PlaybackState,
            packageName: String,
            sessionActivity: PendingIntent? = null,
            sessionToken: MediaSession.Token? = null,
            fallbackTitle: String,
        ): MusicState {
            // Single extraction avoids double JNI/parcel bitmap lookup
            val extractedBitmap = extractMetadataBitmap(metadata)
            return MusicState(
                title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }
                    ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                        ?.takeIf { it.isNotBlank() }
                    ?: fallbackTitle,
                artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }
                    ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                        ?.takeIf { it.isNotBlank() }
                    ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                        ?.takeIf { it.isNotBlank() }
                    ?: EMPTY_ARTIST,
                albumArt = extractedBitmap,
                albumArtUri = extractMetadataArtUri(metadata),
                playbackStateCode = playbackState.state,
                isPlaying = playbackState.state == PlaybackState.STATE_PLAYING,
                isTransientActive = isTransientPlaybackState(playbackState.state),
                duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L),
                basePosition = playbackState.position.coerceAtLeast(0L),
                lastPositionUpdateTime = playbackState.lastPositionUpdateTime.coerceAtLeast(0L),
                playbackSpeed = playbackState.playbackSpeed.takeIf { it > 0f && it.isFinite() } ?: 1f,
                actions = playbackState.actions,
                packageName = packageName,
                albumName = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)
                    ?.takeIf { it.isNotBlank() }
                    ?: EMPTY_ALBUM,
                sessionActivity = sessionActivity,
                sessionToken = sessionToken,
                artBitmapSignature = computeBitmapSignature(extractedBitmap),
            )
        }

        fun isTransientPlaybackState(state: Int): Boolean {
            return state == PlaybackState.STATE_SKIPPING_TO_NEXT ||
                state == PlaybackState.STATE_SKIPPING_TO_PREVIOUS ||
                state == PlaybackState.STATE_FAST_FORWARDING ||
                state == PlaybackState.STATE_REWINDING
        }

        private fun extractMetadataBitmap(metadata: MediaMetadata): Bitmap? {
            return metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }

        private fun extractMetadataArtUri(metadata: MediaMetadata): Uri? {
            val uriStr = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            return uriStr?.takeIf { it.isNotBlank() }?.toUri()
        }

        private fun computeBitmapSignature(bitmap: Bitmap?): Long {
            if (bitmap == null || bitmap.isRecycled) return 0L
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return 0L
            return try {
                val c1 = bitmap.getPixel(w / 2, h / 2).toLong()
                val c2 = bitmap.getPixel(w / 4, h / 4).toLong()
                val c3 = bitmap.getPixel((w * 3) / 4, (h * 3) / 4).toLong()
                ((w.toLong() shl 48) xor (h.toLong() shl 32) xor c1 xor (c2 shl 7) xor (c3 shl 13))
            } catch (_: Exception) {
                (w.toLong() shl 32) xor h.toLong() xor bitmap.generationId.toLong()
            }
        }
    }
}
