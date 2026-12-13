package com.ross.livemedia.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.ross.livemedia.notification.MediaNotificationListenerService
import com.ross.livemedia.utils.Logger

class MediaStateManager(
    private val context: Context,
    private val onStateUpdated: (MusicState) -> Unit,
    private val noActiveMedia: () -> Unit,
) {
    private val logger = Logger("MediaManager")
    private var activeMediaController: MediaController? = null
    private var currentState: MusicState? = null

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            handleOnPlaybackStateChanged(state = state)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            handleOnMetadataChanged(metadata)
        }
    }

    init {
        logger.info("start")
        maybeUpdateMediaController()
    }

    fun getUpdatedMusicState(
        metadata: MediaMetadata? = null,
        state: PlaybackState? = null
    ): MusicState? {
        activeMediaController?.let { controller ->
            val metadata = metadata ?: controller.metadata
            val playbackState = state ?: controller.playbackState

            if (playbackState == null) {
                logger.info("playbackState == null")

                return null
            }

            if (playbackState.state == PlaybackState.STATE_STOPPED || playbackState.state == PlaybackState.STATE_NONE) {
                logger.info("STATE_STOPPED")

                return null
            }

            if (metadata != null) {
                val newState = MusicState(metadata, playbackState, controller.packageName)
                return newState
            }
        }

        return null
    }

    fun maybeUpdateMediaController() {
        val mediaSessionManager =
            context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val componentName = ComponentName(context, MediaNotificationListenerService::class.java)
        val controllers = mediaSessionManager.getActiveSessions(componentName)

        controllers.firstOrNull().let { newController ->
            if (newController != activeMediaController) {
                activeMediaController?.unregisterCallback(mediaControllerCallback)
                activeMediaController = newController?.also {
                    it.registerCallback(mediaControllerCallback)
                    logger.info("Found and registered new media controller: ${it.packageName}")
                    pushCurrentState()
                }
            }
        }

        // If no controllers are found, notify that the media is stopped
        if (controllers.isEmpty()) {
            logger.info("No controllers are found, notify that the media is stopped")
            activeMediaController?.unregisterCallback(mediaControllerCallback)
            activeMediaController = null
            noActiveMedia()
        }
    }

    fun handleTransportControl(action: String?) {
        logger.info("handleTransportControl action: $action")
        if (action == null) return

        // Ensure we have the latest valid controller before attempting to control it
        maybeUpdateMediaController()

        if (action == ACTION_OPEN_MEDIA_OUTPUT) {
            launchMediaOutputDialog()
            return
        }

        activeMediaController?.transportControls?.let { controls ->
            when (action) {
                ACTION_PLAY_PAUSE -> if (activeMediaController?.playbackState?.state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
                ACTION_SKIP_TO_NEXT -> controls.skipToNext()
                ACTION_SKIP_TO_PREVIOUS -> controls.skipToPrevious()
            }
        }
    }

    private fun launchMediaOutputDialog() {
        val activePkg = activeMediaController?.packageName ?: context.packageName
        val token = activeMediaController?.sessionToken

        val broadcastIntent = Intent(ACTION_SYSTEMUI_MEDIA_OUTPUT).apply {
            setPackage(PACKAGE_SYSTEMUI)
            putExtra(EXTRA_PACKAGE_NAME, activePkg)
            if (token != null) {
                putExtra(EXTRA_MEDIA_SESSION_TOKEN, token)
            }
        }

        try {
            context.sendBroadcast(broadcastIntent)
            logger.info("Sent LAUNCH_MEDIA_OUTPUT_DIALOG broadcast to SystemUI")
        } catch (e: Exception) {
            logger.e("Failed sendBroadcast LAUNCH_MEDIA_OUTPUT_DIALOG", e)
        }
    }

    private fun pushCurrentState() {
        logger.info("pushCurrentState")

        val newState = getUpdatedMusicState()

        if (newState != null && newState != currentState) {
            currentState = newState
            logger.info("State was updated to: $newState")
            onStateUpdated(newState)
        }
    }

    private fun handleOnMetadataChanged(metadata: MediaMetadata?) {
        val newState = getUpdatedMusicState(metadata = metadata)

        logger.info("old state: $currentState")
        logger.info("newState: $newState")

        if (currentState != newState) {
            logger.info("Some changes")
            pushCurrentState()
        }
    }

    private fun handleOnPlaybackStateChanged(state: PlaybackState?) {
        logger.info("Playback state changed: ${state?.state}")
        val newState = getUpdatedMusicState(state = state)

        logger.info("old state: $currentState")
        logger.info("newState: $newState")

        if (currentState != newState) {
            logger.info("Some changes")
            pushCurrentState()
        }
    }


    companion object {
        const val ACTION_PLAY_PAUSE = "com.ross.livemedia.ACTION_PLAY_PAUSE"
        const val ACTION_SKIP_TO_NEXT = "com.ross.livemedia.ACTION_SKIP_TO_NEXT"
        const val ACTION_SKIP_TO_PREVIOUS = "com.ross.livemedia.ACTION_SKIP_TO_PREVIOUS"
        const val ACTION_OPEN_MEDIA_OUTPUT = "com.ross.livemedia.ACTION_OPEN_MEDIA_OUTPUT"
        const val REQUEST_CODE_PLAY_PAUSE = 100
        const val REQUEST_CODE_NEXT = 101
        const val REQUEST_CODE_PREVIOUS = 102
        const val REQUEST_CODE_MEDIA_OUTPUT = 103

        private const val ACTION_SYSTEMUI_MEDIA_OUTPUT =
            "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
        private const val PACKAGE_SYSTEMUI = "com.android.systemui"
        private const val EXTRA_PACKAGE_NAME = "package_name"
        private const val EXTRA_MEDIA_SESSION_TOKEN = "key_media_session_token"
    }
}