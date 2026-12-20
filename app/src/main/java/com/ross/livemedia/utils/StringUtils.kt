package com.ross.livemedia.utils

import com.ross.livemedia.media.MusicState
import com.ross.livemedia.media.MusicState.Companion.EMPTY_ALBUM
import com.ross.livemedia.media.MusicState.Companion.EMPTY_ARTIST
import com.ross.livemedia.storage.PillContent
import java.text.BreakIterator
import java.util.Locale

private const val MAX_LENGTH = 70
private const val PILL_MAX_GRAPHEMES = 7
private val WHITESPACE_REGEX = Regex("\\s+")

fun buildArtistAlbumTitle(
    showArtistName: Boolean,
    showAlbumName: Boolean,
    musicState: MusicState
): String {
    val parts = mutableListOf<String>()

    val showArtist =
        showArtistName && musicState.artist.isNotBlank() && musicState.artist != EMPTY_ARTIST
    val showAlbum =
        showAlbumName && musicState.albumName.isNotBlank() && musicState.albumName != EMPTY_ALBUM

    if (showArtist) parts.add(musicState.artist)
    if (showAlbum) parts.add(musicState.albumName)

    val result = parts.joinToString(" • ")
    if (result.length <= MAX_LENGTH) return result

    val clusters = splitGraphemes(result)
    return if (clusters.size > MAX_LENGTH) {
        clusters.take(MAX_LENGTH).joinToString("") + "…"
    } else {
        result
    }
}

fun formatMusicProgress(currentPositionMs: Long, durationMs: Long): String {
    val positionStr = formatTime(currentPositionMs)
    if (durationMs <= 0L) return positionStr
    val durationStr = formatTime(durationMs)
    return "$positionStr / $durationStr"
}

fun formatTime(millis: Long): String {
    if (millis <= 0L) return "0:00"

    val totalSeconds = millis / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L

    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun combineProviderAndTimestamp(
    musicProvider: String,
    showMusicProvider: Boolean,
    showTimestamp: Boolean,
    positionMs: Long,
    durationMs: Long
): String? = buildList {
    if (showMusicProvider && musicProvider.isNotBlank()) add(musicProvider)
    if (showTimestamp) add(formatMusicProgress(positionMs, durationMs))
}.joinToString(" • ").ifBlank { null }

/**
 * Splits a string into user-perceived Unicode grapheme clusters so emojis & combining marks
 * are never corrupted when truncating or cycling text in the status bar chip.
 */
fun splitGraphemes(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    val clusters = ArrayList<String>(text.length)
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        clusters.add(text.substring(start, end))
        start = end
        end = iterator.next()
    }
    return clusters
}

private fun hasDistinctArtist(title: String, artist: String): Boolean {
    val cleanArtist = artist.trim()
    if (cleanArtist.isEmpty() || cleanArtist == EMPTY_ARTIST) return false
    // Avoid duplicating artist when titles already include it (e.g. YouTube "Artist - Song")
    return !title.contains(cleanArtist, ignoreCase = true)
}

fun needsTickerScroll(
    title: String,
    artist: String = EMPTY_ARTIST,
    includeArtist: Boolean = false,
): Boolean {
    val cleanedTitle = title.trim()
    if (includeArtist && hasDistinctArtist(cleanedTitle, artist)) return true
    if (cleanedTitle.length <= PILL_MAX_GRAPHEMES) return false
    return splitGraphemes(cleanedTitle).size > PILL_MAX_GRAPHEMES
}

/**
 * Produces smart, grapheme-safe short critical text for the Status Bar Chip ("островок").
 * Returns null when the chip should defer to the native system Chronometer or MetricStyle critical metric.
 */
fun provideShortCriticalText(
    title: String,
    artist: String,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    playbackSpeed: Float,
    pillContent: PillContent,
    isScrollEnabled: Boolean,
    includeArtistInPill: Boolean,
    elapsedSinceTrackStartMs: Long,
    canUseNativeChronometer: Boolean,
    briefTitleDurationMs: Long = 3_500L,
): String? {
    val trimmedTitle = title.trim()

    val hasValidDuration = durationMs > 0L
    val nativeChronoEligible = isPlaying && canUseNativeChronometer && kotlin.math.abs(playbackSpeed - 1f) < 0.01f

    when (pillContent) {
        PillContent.TITLE_THEN_CHRONO -> {
            if (!isPlaying) {
                return formatStaticPillTitle(trimmedTitle)
            }
            if (elapsedSinceTrackStartMs < briefTitleDurationMs) {
                return formatStaticPillTitle(trimmedTitle)
            }
            return if (nativeChronoEligible) {
                null
            } else {
                formatTime(positionMs)
            }
        }
        PillContent.ELAPSED -> {
            if (!isPlaying) return formatStaticPillTitle(trimmedTitle)
            return if (nativeChronoEligible) null else formatTime(positionMs)
        }
        PillContent.REMAINING -> {
            if (!isPlaying || !hasValidDuration) return formatStaticPillTitle(trimmedTitle)
            return if (nativeChronoEligible) null else formatTime((durationMs - positionMs).coerceAtLeast(0L))
        }
        PillContent.TITLE -> {
            if (!isScrollEnabled || !isPlaying) {
                return formatStaticPillTitle(trimmedTitle)
            }
            return provideWordTickerText(
                title = trimmedTitle,
                artist = artist,
                includeArtist = includeArtistInPill,
                elapsedMs = elapsedSinceTrackStartMs
            )
        }
    }
}

fun formatStaticPillTitle(title: String): String {
    val cleaned = title.trim()
    if (cleaned.isEmpty()) return "♪"
    val clusters = splitGraphemes(cleaned)
    if (clusters.size <= PILL_MAX_GRAPHEMES) return cleaned
    return clusters.take(PILL_MAX_GRAPHEMES).joinToString("").trimEnd()
}

/**
 * Clean, grapheme-safe phrase/word paging every 1.6s to minimize SystemUI inflation churn.
 * When [includeArtist] is enabled, artist pages are sequenced cleanly before track title pages
 * with a clean boundary so artist and track names never collide mid-chip.
 */
fun provideWordTickerText(
    title: String,
    artist: String = EMPTY_ARTIST,
    includeArtist: Boolean = false,
    elapsedMs: Long,
): String {
    val cleanedTitle = title.trim()
    val pages = mutableListOf<String>()

    if (includeArtist && hasDistinctArtist(cleanedTitle, artist)) {
        pages.addAll(buildTickerPages(artist.trim(), PILL_MAX_GRAPHEMES))
    }
    if (cleanedTitle.isNotEmpty()) {
        pages.addAll(buildTickerPages(cleanedTitle, PILL_MAX_GRAPHEMES))
    }

    if (pages.isEmpty()) return "♪"
    if (pages.size == 1) return pages[0]

    val pageDurationMs = 1_600L
    val index = ((elapsedMs.coerceAtLeast(0L) / pageDurationMs) % pages.size).toInt()
    return pages[index]
}

private fun buildTickerPages(text: String, maxGraphemes: Int): List<String> {
    val words = text.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    val pages = mutableListOf<String>()
    val current = StringBuilder()
    var currentLen = 0

    for (word in words) {
        val wordClusters = splitGraphemes(word)
        if (wordClusters.size > maxGraphemes) {
            if (currentLen > 0) {
                pages.add(current.toString())
                current.clear()
                currentLen = 0
            }
            var idx = 0
            while (idx < wordClusters.size) {
                val end = (idx + maxGraphemes).coerceAtMost(wordClusters.size)
                pages.add(wordClusters.subList(idx, end).joinToString(""))
                idx = end
            }
        } else {
            val extra = if (currentLen == 0) wordClusters.size else wordClusters.size + 1
            if (currentLen + extra <= maxGraphemes) {
                if (currentLen > 0) {
                    current.append(' ')
                    currentLen += 1
                }
                current.append(word)
                currentLen += wordClusters.size
            } else {
                if (currentLen > 0) pages.add(current.toString())
                current.clear()
                current.append(word)
                currentLen = wordClusters.size
            }
        }
    }
    if (currentLen > 0) pages.add(current.toString())
    return pages
}
