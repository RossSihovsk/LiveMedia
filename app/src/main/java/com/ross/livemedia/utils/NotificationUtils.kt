package com.ross.livemedia.utils

import android.app.Notification
import android.app.PendingIntent
import android.content.res.Configuration
import android.content.Context
import android.content.Intent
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

private fun cachedResourceIcon(context: Context, @DrawableRes resId: Int): Icon =
    resourceIconCache.getOrPut(resId) { Icon.createWithResource(context, resId) }

/**
 * Native Material 3 Expressive ProgressStyle (Android 16+ / API 36+).
 * Uses setStyledByProgress(true) + a single segment + setProgress(...) so SystemUI
 * handles smooth native animation and theme-adaptive styling automatically.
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

    val totalUnits = (durationMs / 1000L).coerceIn(1L, 86_400L).toInt()
    val currentUnits = (positionMs / 1000L).coerceIn(0L, totalUnits.toLong()).toInt()
    val visibleAccentColor = accentColor?.let(::brightenProgressAccent)
    val isNightMode = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val trackerIcon = Icon.createWithResource(context, R.drawable.ic_progress_thumb).apply {
        setTint(if (isNightMode) Color.WHITE else Color.DKGRAY)
    }

    val segment = Notification.ProgressStyle.Segment(totalUnits).apply {
        if (visibleAccentColor != null) {
            setColor(visibleAccentColor)
        }
    }

    return style
        .setProgressSegments(listOf(segment))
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
        primaryEmphasis = false,
        semanticAction = Notification.Action.SEMANTIC_ACTION_NONE
    )
}

/**
 * Builds a native Notification.Action using either the player's own trusted PendingIntent
 * (extracted from its MediaStyle notification — 100% reliable on Media3 apps like Qobuz)
 * or our BroadcastReceiver fallback, while applying Android 17+ M3 Expressive
 * STYLE_ICON_ONLY, EMPHASIS_PRIMARY/SECONDARY, and semantic action hints.
 */
fun createNativeMediaAction(
    context: Context,
    @DrawableRes iconRes: Int,
    title: String,
    action: String,
    requestCode: Int,
    iconOnly: Boolean,
    primaryEmphasis: Boolean,
    directPendingIntent: PendingIntent? = null,
    semanticAction: Int = Notification.Action.SEMANTIC_ACTION_NONE,
    iconTintColor: Int? = null,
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
        iconTintColor = iconTintColor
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
    iconTintColor: Int? = null,
): Notification.Action {
    val icon = if (iconTintColor == null) {
        cachedResourceIcon(context, iconRes)
    } else {
        Icon.createWithResource(context, iconRes).apply { setTint(brightenProgressAccent(iconTintColor)) }
    }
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
