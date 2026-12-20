package com.ross.livemedia.media

import android.app.Activity
import android.media.MediaRouter2
import android.media.session.MediaSession
import android.os.Build
import android.os.Bundle
import com.ross.livemedia.utils.Logger

/**
 * Transparent single-frame Activity used to invoke Android 17+ public
 * MediaRouter2.showSystemOutputSwitcher(MediaSession.Token) from a foreground window,
 * falling back cleanly to the SystemUI output dialog broadcast if rejected.
 */
class OutputSwitcherActivity : Activity() {
    private val logger = Logger("OutputSwitcherActivity")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE) ?: packageName
        val token = intent.getParcelableExtra(EXTRA_MEDIA_TOKEN, MediaSession.Token::class.java)

        var shown = false
        try {
            val router = MediaRouter2.getInstance(this)
            shown = if (Build.VERSION.SDK_INT >= 37 && token != null) {
                router.showSystemOutputSwitcher(token)
            } else {
                router.showSystemOutputSwitcher()
            }
            logger.info("MediaRouter2.showSystemOutputSwitcher returned $shown")
        } catch (e: Exception) {
            logger.info("MediaRouter2.showSystemOutputSwitcher failed (${e.javaClass.simpleName}), using fallback")
        }

        if (!shown) {
            MediaStateManager.sendSystemUiOutputBroadcast(this, targetPackage, token)
        }

        finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
        const val EXTRA_MEDIA_TOKEN = "extra_media_token"
    }
}
