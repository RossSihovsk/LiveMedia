package com.ross.livemedia.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Lightweight non-exported receiver for notification transport actions (fallback when player
 * does not expose direct MediaStyle PendingIntents).
 */
class MediaActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        actionHandler?.invoke(action)
    }

    companion object {
        @Volatile
        var actionHandler: ((action: String) -> Unit)? = null
    }
}
