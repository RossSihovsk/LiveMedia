package com.ross.livemedia.notification

import android.os.Handler
import android.os.Looper
import com.ross.livemedia.utils.Logger

class NotificationUpdateScheduler(
    private val nextDelayProvider: () -> Long?
) {
    private val logger = Logger("NotificationUpdateScheduler")
    private val updateHandler = Handler(Looper.getMainLooper())

    private val updateRunnable = object : Runnable {
        override fun run() {
            val delay = nextDelayProvider()
            if (delay != null && delay > 0L) {
                updateHandler.postDelayed(this, delay)
            } else {
                logger.info("Scheduler idle")
            }
        }
    }

    fun scheduleAfter(delayMs: Long) {
        updateHandler.removeCallbacks(updateRunnable)
        if (delayMs > 0L) {
            updateHandler.postDelayed(updateRunnable, delayMs)
        }
    }

    fun stop() {
        updateHandler.removeCallbacks(updateRunnable)
    }
}
