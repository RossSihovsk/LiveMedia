package com.ross.livemedia.utils

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.os.Build
import androidx.annotation.DrawableRes
import com.ross.livemedia.R
import com.ross.livemedia.media.OutputSwitcherActivity
import com.ross.livemedia.notification.MediaActionReceiver
import java.util.concurrent.ConcurrentHashMap

private val resourceIconCache = ConcurrentHashMap<Int, Icon>()

internal const val NOTIFICATION_PROGRESS_UNITS = 1_000_000
private const val PROGRESS_GAP_START_UNITS = NOTIFICATION_PROGRESS_UNITS / 10

internal fun notificationProgressUnits(positionMs: Long, durationMs: Long): Int {
    if (durationMs <= 0L) return 0
    return ((positionMs.coerceIn(0L, durationMs).toDouble() / durationMs) * NOTIFICATION_PROGRESS_UNITS)
        .toInt().coerceIn(0, NOTIFICATION_PROGRESS_UNITS)
}

internal fun hasNotificationProgressGap(units: Int): Boolean =
    units >= PROGRESS_GAP_START_UNITS && units < NOTIFICATION_PROGRESS_UNITS

private fun cachedResourceIcon(context: Context, @DrawableRes resId: Int): Icon =
    resourceIconCache.getOrPut(resId) { Icon.createWithResource(context, resId) }

/**
 * Native Material 3 Expressive ProgressStyle (Android 16+ / API 36+).
 * Lets SystemUI render progress and theme-adaptive styling.
 */
fun buildNativeProgressStyle(
    context: Context,
    durationMs: Long,
    positionMs: Long,
    accentColor: Int?,
    isIndeterminate: Boolean,
): Notification.ProgressStyle {
    val style = Notification.ProgressStyle()
        .setStyledByProgress(true)

    if (isIndeterminate || durationMs <= 0L) {
        return style.setProgressIndeterminate(true)
    }

    val currentUnits = notificationProgressUnits(positionMs, durationMs)
    val isNightMode = isNotificationNightMode(context)
    val progressAccent = accentColor ?: notificationFallbackAccent(context, isNightMode)
    val trackerIcon = Icon.createWithResource(context, R.drawable.ic_progress_thumb).apply {
        setTint(progressAccent)
    }
    // Short segments can stretch the initial position. Introduce the native
    // gap only after the first 10% of playback.
    val lengths = if (hasNotificationProgressGap(currentUnits)) {
        listOf(currentUnits, NOTIFICATION_PROGRESS_UNITS - currentUnits)
    } else {
        listOf(NOTIFICATION_PROGRESS_UNITS)
    }
    val segments = lengths.map { length ->
        Notification.ProgressStyle.Segment(length).apply { setColor(progressAccent) }
    }

    return style
        .setProgressSegments(segments)
        .setProgressTrackerIcon(trackerIcon)
        .setProgress(currentUnits)
}

internal fun brightenProgressAccent(color: Int): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(color, hsv)
    hsv[1] = hsv[1].coerceAtLeast(0.62f)
    hsv[2] = hsv[2].coerceAtLeast(0.94f)
    return Color.HSVToColor(Color.alpha(color), hsv)
}

internal fun resolveNotificationAccent(artworkAccent: Int?, enabled: Boolean): Int? =
    artworkAccent?.takeIf { enabled }?.let(::brightenProgressAccent)

internal fun notificationFallbackAccent(context: Context, isNightMode: Boolean): Int =
    context.getColor(if (isNightMode) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)

internal fun isNotificationNightMode(context: Context): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

fun buildBaseBigTextStyle(): Notification.BigTextStyle = Notification.BigTextStyle()

/**
 * Direct Activity PendingIntent for OutputSwitcherActivity, avoiding Android 12+/14+
 * indirect notification trampoline and Background Activity Launch (BAL) restrictions.
 */
fun createDirectOutputSwitcherAction(
    context: Context,
    targetPackage: String,
    sessionToken: MediaSession.Token?,
    requestCode: Int,
    iconOnly: Boolean,
    primaryEmphasis: Boolean = false,
): Notification.Action {
    val intent = Intent(context, OutputSwitcherActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        putExtra(OutputSwitcherActivity.EXTRA_TARGET_PACKAGE, targetPackage)
        if (sessionToken != null) {
            putExtra(OutputSwitcherActivity.EXTRA_MEDIA_TOKEN, sessionToken)
        }
    }
    val pendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    return buildStyledAction(
        context = context,
        iconRes = R.drawable.ic_cast,
        title = context.getString(R.string.action_output),
        pendingIntent = pendingIntent,
        iconOnly = iconOnly,
        primaryEmphasis = primaryEmphasis,
        semanticAction = Notification.Action.SEMANTIC_ACTION_NONE,
    )
}

/**
 * Builds a native Notification.Action using either the player's own trusted PendingIntent
 * (extracted from its MediaStyle notification — 100% reliable on Media3 apps like Qobuz)
 * or our BroadcastReceiver fallback, while applying Android 16+ M3 Expressive
 * STYLE_ICON_ONLY, EMPHASIS_PRIMARY/SECONDARY, and semantic action hints.
 */
fun createNativeMediaAction(
    context: Context,
    @DrawableRes iconRes: Int,
    title: String,
    action: String,
    requestCode: Int,
    iconOnly: Boolean,
    primaryEmphasis: Boolean = false,
    directPendingIntent: PendingIntent? = null,
    semanticAction: Int = Notification.Action.SEMANTIC_ACTION_NONE,
): Notification.Action {
    val pendingIntent = directPendingIntent ?: run {
        val intent = Intent(context, MediaActionReceiver::class.java).apply {
            this.action = action
        }
        PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
    return buildStyledAction(
        context = context,
        iconRes = iconRes,
        title = title,
        pendingIntent = pendingIntent,
        iconOnly = iconOnly,
        primaryEmphasis = primaryEmphasis,
        semanticAction = semanticAction,
    )
}

private fun buildStyledAction(
    context: Context,
    @DrawableRes iconRes: Int,
    title: String,
    pendingIntent: PendingIntent,
    iconOnly: Boolean,
    primaryEmphasis: Boolean,
    semanticAction: Int,
): Notification.Action {
    val icon = cachedResourceIcon(context, iconRes)
    val builder = Notification.Action.Builder(
        icon,
        title,
        pendingIntent
    )
    if (semanticAction != Notification.Action.SEMANTIC_ACTION_NONE) {
        builder.setSemanticAction(semanticAction)
    }
    if (Build.VERSION.SDK_INT >= 37) {
        builder.setStyleHint(
            if (iconOnly) Notification.Action.STYLE_ICON_ONLY else Notification.Action.STYLE_AUTO
        )
        builder.setEmphasisHint(
            if (primaryEmphasis) Notification.Action.EMPHASIS_PRIMARY else Notification.Action.EMPHASIS_SECONDARY
        )
    }
    return builder.build()
}
