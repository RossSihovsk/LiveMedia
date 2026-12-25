package com.ross.livemedia.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.ross.livemedia.R
import com.ross.livemedia.notification.MediaNotificationListenerService
import com.ross.livemedia.utils.Logger

class MediaStateManager(
    private val context: Context,
    private val isAppEnabled: (String) -> Boolean,
    private val onStateUpdated: (MusicState) -> Unit,
    private val noActiveMedia: () -> Unit,
) {
    private val logger = Logger("MediaManager")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val listenerComponent =
        ComponentName(context, MediaNotificationListenerService::class.java)

    private var activeMediaController: MediaController? = null
    private var currentState: MusicState? = null
    private var isSessionsListenerRegistered = false
    private var pendingKeyFallback: Runnable? = null

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            handleControllerUpdate(stateOverride = state)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            handleControllerUpdate(metadataOverride = metadata)
        }

        override fun onSessionDestroyed() {
            if (!isSessionsListenerRegistered || activeMediaController == null) return
            logger.info("Active media session destroyed, refreshing sessions")
            maybeUpdateMediaController()
        }
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            if (isSessionsListenerRegistered) updateControllersList(controllers.orEmpty())
        }

    fun start() {
        logger.info("start")
        if (!isSessionsListenerRegistered) {
            try {
                mediaSessionManager.addOnActiveSessionsChangedListener(
                    activeSessionsListener,
                    listenerComponent,
                    mainHandler
                )
                isSessionsListenerRegistered = true
            } catch (e: SecurityException) {
                logger.e("Notification listener permission not active yet", e)
            }
        }
        maybeUpdateMediaController()
    }

    fun cleanup() {
        logger.info("cleanup")
        pendingKeyFallback?.let { mainHandler.removeCallbacks(it) }
        pendingKeyFallback = null
        if (isSessionsListenerRegistered) {
            try {
                mediaSessionManager.removeOnActiveSessionsChangedListener(activeSessionsListener)
            } catch (_: Exception) {
            }
            isSessionsListenerRegistered = false
        }
        activeMediaController?.unregisterCallback(mediaControllerCallback)
        activeMediaController = null
        currentState = null
    }

    fun getUpdatedMusicState(
        metadata: MediaMetadata? = null,
        state: PlaybackState? = null
    ): MusicState? {
        val controller = activeMediaController ?: return null
        val resolvedMetadata = metadata ?: controller.metadata ?: return null
        val resolvedState = state ?: controller.playbackState ?: return null

        if (resolvedState.state == PlaybackState.STATE_STOPPED ||
            resolvedState.state == PlaybackState.STATE_NONE ||
            resolvedState.state == PlaybackState.STATE_ERROR
        ) {
            return null
        }

        return MusicState.from(
            metadata = resolvedMetadata,
            playbackState = resolvedState,
            packageName = controller.packageName,
            sessionActivity = controller.sessionActivity,
            sessionToken = controller.sessionToken,
            fallbackTitle = context.getString(R.string.unknown_title)
        )
    }

    fun hasActiveSession(): Boolean = activeMediaController != null && currentState != null

    fun maybeUpdateMediaController(): Boolean {
        val controllers = try {
            mediaSessionManager.getActiveSessions(listenerComponent)
        } catch (e: SecurityException) {
            logger.e("Cannot query active media sessions", e)
            emptyList()
        }
        return updateControllersList(controllers)
    }

    /**
     * Returns true if updating controllers already pushed an updated state via [onStateUpdated] or [noActiveMedia].
     */
    private fun updateControllersList(controllers: List<MediaController>): Boolean {
        val preferred = selectBestController(controllers)

        if (preferred == null) {
            if (activeMediaController != null || currentState != null) {
                logger.info("No eligible enabled media sessions remaining")
                activeMediaController?.unregisterCallback(mediaControllerCallback)
                activeMediaController = null
                currentState = null
                noActiveMedia()
                return true
            }
            return false
        }

        val sameSession = preferred.sessionToken == activeMediaController?.sessionToken
        return if (!sameSession) {
            activeMediaController?.unregisterCallback(mediaControllerCallback)
            activeMediaController = preferred
            preferred.registerCallback(mediaControllerCallback, mainHandler)
            logger.info("Switched active media controller to: ${preferred.packageName}")
            handleControllerUpdate(forcePush = true)
        } else {
            handleControllerUpdate(forcePush = false)
        }
    }

    private fun selectBestController(controllers: List<MediaController>): MediaController? {
        if (controllers.isEmpty()) return null

        val enabled = controllers.filter { ctrl ->
            val st = ctrl.playbackState?.state ?: PlaybackState.STATE_NONE
            isAppEnabled(ctrl.packageName) &&
                st != PlaybackState.STATE_NONE &&
                st != PlaybackState.STATE_STOPPED &&
                st != PlaybackState.STATE_ERROR &&
                ctrl.metadata != null
        }
        if (enabled.isEmpty()) return null

        enabled.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.let { return it }
        enabled.firstOrNull {
            MusicState.isTransientPlaybackState(it.playbackState?.state ?: PlaybackState.STATE_NONE)
        }?.let { return it }

        val currentToken = activeMediaController?.sessionToken
        if (currentToken != null) {
            enabled.firstOrNull { it.sessionToken == currentToken }?.let { return it }
        }
        return enabled.firstOrNull()
    }

    fun handleTransportControl(action: String?) {
        logger.info("handleTransportControl action=$action")
        if (action == null) return

        maybeUpdateMediaController()

        val controller = activeMediaController ?: return
        val controls = controller.transportControls
        val beforeStateCode = controller.playbackState?.state ?: PlaybackState.STATE_NONE
        val beforeTrack = currentState?.trackKey
        val beforePos = currentState?.basePosition ?: 0L
        val beforeUpdateTime = currentState?.lastPositionUpdateTime ?: 0L

        val fallbackKeyCode: Int? = when (action) {
            ACTION_PLAY_PAUSE -> {
                if (beforeStateCode == PlaybackState.STATE_PLAYING ||
                    MusicState.isTransientPlaybackState(beforeStateCode)
                ) {
                    controls.pause()
                    KeyEvent.KEYCODE_MEDIA_PAUSE
                } else {
                    controls.play()
                    KeyEvent.KEYCODE_MEDIA_PLAY
                }
            }
            ACTION_SKIP_TO_NEXT -> {
                controls.skipToNext()
                KeyEvent.KEYCODE_MEDIA_NEXT
            }
            ACTION_SKIP_TO_PREVIOUS -> {
                controls.skipToPrevious()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS
            }
            ACTION_REWIND -> {
                controls.rewind()
                null
            }
            ACTION_FAST_FORWARD -> {
                controls.fastForward()
                null
            }
            ACTION_SEEK_BACKWARD_10 -> {
                seekByDelta(controller, -SEEK_STEP_MS, fallbackToRewind = true)
                null
            }
            ACTION_SEEK_FORWARD_10 -> {
                seekByDelta(controller, SEEK_STEP_MS, fallbackToRewind = false)
                null
            }
            else -> null
        }

        // Guarded fallback for Media3 sessions that ignore third-party transportControls and have no source PendingIntent
        if (fallbackKeyCode != null && !MusicState.isTransientPlaybackState(beforeStateCode)) {
            pendingKeyFallback?.let { mainHandler.removeCallbacks(it) }
            val expectedToken = controller.sessionToken
            val fallback = Runnable {
                val active = activeMediaController ?: return@Runnable
                if (active.sessionToken != expectedToken) return@Runnable
                val nowState = active.playbackState?.state ?: PlaybackState.STATE_NONE
                if (MusicState.isTransientPlaybackState(nowState)) return@Runnable
                val latest = currentState
                val unchanged = when (action) {
                    ACTION_PLAY_PAUSE -> nowState == beforeStateCode
                    ACTION_SKIP_TO_NEXT, ACTION_SKIP_TO_PREVIOUS ->
                        latest != null &&
                            latest.trackKey == beforeTrack &&
                            latest.lastPositionUpdateTime == beforeUpdateTime &&
                            latest.basePosition == beforePos
                    else -> false
                }
                if (unchanged) {
                    logger.info("transportControls ignored by ${active.packageName}; dispatching media key $fallbackKeyCode")
                    dispatchMediaKeyFallback(fallbackKeyCode)
                }
            }
            pendingKeyFallback = fallback
            mainHandler.postDelayed(fallback, 400L)
        }
    }

    private fun dispatchMediaKeyFallback(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, now + 20L, KeyEvent.ACTION_UP, keyCode, 0)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
    }

    private fun seekByDelta(
        controller: MediaController,
        deltaMs: Long,
        fallbackToRewind: Boolean
    ) {
        val playbackState = controller.playbackState
        val actions = playbackState?.actions ?: currentState?.actions ?: 0L
        val supportsSeek = actions == 0L || (actions and PlaybackState.ACTION_SEEK_TO) != 0L
        if (!supportsSeek) {
            if (fallbackToRewind && (actions and PlaybackState.ACTION_REWIND) != 0L) {
                controller.transportControls.rewind()
            } else if (!fallbackToRewind && (actions and PlaybackState.ACTION_FAST_FORWARD) != 0L) {
                controller.transportControls.fastForward()
            }
            return
        }

        val currentPos = currentState?.interpolatedPosition() ?: playbackState?.position ?: 0L
        val duration = currentState?.duration ?: 0L
        val rawTarget = (currentPos + deltaMs).coerceAtLeast(0L)
        val targetPos = if (duration > 0L) rawTarget.coerceAtMost(duration) else rawTarget
        controller.transportControls.seekTo(targetPos)
    }

    private fun handleControllerUpdate(
        metadataOverride: MediaMetadata? = null,
        stateOverride: PlaybackState? = null,
        forcePush: Boolean = false
    ): Boolean {
        val newState = getUpdatedMusicState(metadata = metadataOverride, state = stateOverride)

        if (newState == null) {
            if (currentState != null || activeMediaController != null) {
                logger.info("Media became inactive/stopped, clearing state")
                activeMediaController?.unregisterCallback(mediaControllerCallback)
                activeMediaController = null
                currentState = null
                noActiveMedia()
                return true
            }
            return false
        }

        if (!forcePush && newState.isRoutineHeartbeatOf(currentState)) {
            return false
        }

        if (forcePush || newState != currentState) {
            if (currentState != null &&
                (newState.playbackStateCode != currentState?.playbackStateCode || newState.trackKey != currentState?.trackKey)
            ) {
                pendingKeyFallback?.let { mainHandler.removeCallbacks(it) }
                pendingKeyFallback = null
            }
            currentState = newState
            onStateUpdated(newState)
            return true
        }
        return false
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.ross.livemedia.ACTION_PLAY_PAUSE"
        const val ACTION_SKIP_TO_NEXT = "com.ross.livemedia.ACTION_SKIP_TO_NEXT"
        const val ACTION_SKIP_TO_PREVIOUS = "com.ross.livemedia.ACTION_SKIP_TO_PREVIOUS"
        const val ACTION_REWIND = "com.ross.livemedia.ACTION_REWIND"
        const val ACTION_FAST_FORWARD = "com.ross.livemedia.ACTION_FAST_FORWARD"
        const val ACTION_SEEK_BACKWARD_10 = "com.ross.livemedia.ACTION_SEEK_BACKWARD_10"
        const val ACTION_SEEK_FORWARD_10 = "com.ross.livemedia.ACTION_SEEK_FORWARD_10"

        const val REQUEST_CODE_PLAY_PAUSE = 100
        const val REQUEST_CODE_NEXT = 101
        const val REQUEST_CODE_PREVIOUS = 102
        const val REQUEST_CODE_MEDIA_OUTPUT = 103
        const val REQUEST_CODE_REWIND = 104
        const val REQUEST_CODE_FAST_FORWARD = 105
        const val REQUEST_CODE_SEEK_BACKWARD_10 = 106
        const val REQUEST_CODE_SEEK_FORWARD_10 = 107

        private const val SEEK_STEP_MS = 10_000L

        private const val ACTION_SYSTEMUI_MEDIA_OUTPUT =
            "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
        private const val PACKAGE_SYSTEMUI = "com.android.systemui"
        private const val EXTRA_PACKAGE_NAME = "package_name"
        private const val EXTRA_MEDIA_SESSION_TOKEN = "key_media_session_token"

        fun sendSystemUiOutputBroadcast(
            context: Context,
            packageName: String,
            token: MediaSession.Token?
        ) {
            val broadcastIntent = Intent(ACTION_SYSTEMUI_MEDIA_OUTPUT).apply {
                setPackage(PACKAGE_SYSTEMUI)
                putExtra(EXTRA_PACKAGE_NAME, packageName)
                if (token != null) {
                    putExtra(EXTRA_MEDIA_SESSION_TOKEN, token)
                }
            }
            runCatching { context.sendBroadcast(broadcastIntent) }
        }
    }
}
