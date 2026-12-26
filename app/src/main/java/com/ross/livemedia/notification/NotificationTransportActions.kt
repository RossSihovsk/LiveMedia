package com.ross.livemedia.notification

import android.app.Notification
import android.content.Context
import android.media.session.PlaybackState
import com.ross.livemedia.R
import com.ross.livemedia.media.MediaStateManager
import com.ross.livemedia.media.MusicState
import com.ross.livemedia.media.SourceMediaActions
import com.ross.livemedia.storage.NotificationActionType
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.utils.createDirectOutputSwitcherAction
import com.ross.livemedia.utils.createNativeMediaAction

internal class NotificationTransportActions(private val context: Context) {
    fun addTo(
        builder: Notification.Builder,
        state: MusicState,
        prefs: SettingsSnapshot,
        effectiveActions: List<NotificationActionType>,
        sourceActions: SourceMediaActions?,
    ) {
        val iconOnly = prefs.useIconOnlyActions
        val hasPlayPause = effectiveActions.contains(NotificationActionType.PLAY_PAUSE)

        effectiveActions.forEach { slotAction ->
            val isPrimary = when (slotAction) {
                NotificationActionType.PLAY_PAUSE -> true
                NotificationActionType.OUTPUT_SWITCHER -> !hasPlayPause
                else -> false
            }
            addActionForType(
                builder = builder,
                actionType = slotAction,
                state = state,
                iconOnly = iconOnly,
                primaryEmphasis = isPrimary,
                sourceActions = sourceActions,
            )
        }
    }

    private fun addActionForType(
        builder: Notification.Builder,
        actionType: NotificationActionType,
        state: MusicState,
        iconOnly: Boolean,
        primaryEmphasis: Boolean,
        sourceActions: SourceMediaActions?,
    ) {
        when (actionType) {
            NotificationActionType.OUTPUT_SWITCHER -> {
                builder.addAction(
                    createDirectOutputSwitcherAction(
                        context = context,
                        targetPackage = state.packageName,
                        sessionToken = state.sessionToken,
                        requestCode = MediaStateManager.REQUEST_CODE_MEDIA_OUTPUT,
                        iconOnly = iconOnly,
                        primaryEmphasis = primaryEmphasis,
                    )
                )
            }
            NotificationActionType.PREVIOUS -> {
                if (state.actions == 0L || state.supportsAction(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_skip_previous_rounded,
                            title = context.getString(R.string.action_previous),
                            action = MediaStateManager.ACTION_SKIP_TO_PREVIOUS,
                            requestCode = MediaStateManager.REQUEST_CODE_PREVIOUS,
                            iconOnly = iconOnly,
                            primaryEmphasis = primaryEmphasis,
                            directPendingIntent = sourceActions?.previousIntent,
                        )
                    )
                } else if (state.supportsAction(PlaybackState.ACTION_REWIND)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_replay_10_rounded,
                            title = context.getString(R.string.action_rewind),
                            action = MediaStateManager.ACTION_REWIND,
                            requestCode = MediaStateManager.REQUEST_CODE_REWIND,
                            iconOnly = iconOnly,
                            primaryEmphasis = primaryEmphasis,
                            directPendingIntent = sourceActions?.rewindIntent,
                        )
                    )
                }
            }
            NotificationActionType.PLAY_PAUSE -> {
                val showPause = state.isEffectivelyPlaying
                builder.addAction(
                    createNativeMediaAction(
                        context = context,
                        iconRes = if (showPause) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                        title = context.getString(if (showPause) R.string.action_pause else R.string.action_play),
                        action = MediaStateManager.ACTION_PLAY_PAUSE,
                        requestCode = MediaStateManager.REQUEST_CODE_PLAY_PAUSE,
                        iconOnly = iconOnly,
                        primaryEmphasis = primaryEmphasis,
                        directPendingIntent = sourceActions?.playPauseIntent,
                        semanticAction = if (showPause) {
                            Notification.Action.SEMANTIC_ACTION_PAUSE
                        } else {
                            Notification.Action.SEMANTIC_ACTION_PLAY
                        }
                    )
                )
            }
            NotificationActionType.NEXT -> {
                if (state.actions == 0L || state.supportsAction(PlaybackState.ACTION_SKIP_TO_NEXT)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_skip_next_rounded,
                            title = context.getString(R.string.action_next),
                            action = MediaStateManager.ACTION_SKIP_TO_NEXT,
                            requestCode = MediaStateManager.REQUEST_CODE_NEXT,
                            iconOnly = iconOnly,
                            primaryEmphasis = primaryEmphasis,
                            directPendingIntent = sourceActions?.nextIntent,
                        )
                    )
                } else if (state.supportsAction(PlaybackState.ACTION_FAST_FORWARD)) {
                    builder.addAction(
                        createNativeMediaAction(
                            context = context,
                            iconRes = R.drawable.ic_forward_30_rounded,
                            title = context.getString(R.string.action_fast_forward),
                            action = MediaStateManager.ACTION_FAST_FORWARD,
                            requestCode = MediaStateManager.REQUEST_CODE_FAST_FORWARD,
                            iconOnly = iconOnly,
                            primaryEmphasis = primaryEmphasis,
                            directPendingIntent = sourceActions?.fastForwardIntent,
                        )
                    )
                }
            }
            NotificationActionType.SEEK_BACKWARD -> {
                builder.addAction(
                    createNativeMediaAction(
                        context = context,
                        iconRes = R.drawable.ic_replay_10_rounded,
                        title = context.getString(R.string.action_seek_backward_short),
                        action = MediaStateManager.ACTION_SEEK_BACKWARD_10,
                        requestCode = MediaStateManager.REQUEST_CODE_SEEK_BACKWARD_10,
                        iconOnly = iconOnly,
                        primaryEmphasis = primaryEmphasis,
                    )
                )
            }
            NotificationActionType.SEEK_FORWARD -> {
                builder.addAction(
                    createNativeMediaAction(
                        context = context,
                        iconRes = R.drawable.ic_forward_30_rounded,
                        title = context.getString(R.string.action_seek_forward_short),
                        action = MediaStateManager.ACTION_SEEK_FORWARD_10,
                        requestCode = MediaStateManager.REQUEST_CODE_SEEK_FORWARD_10,
                        iconOnly = iconOnly,
                        primaryEmphasis = primaryEmphasis,
                    )
                )
            }
        }
    }
}
