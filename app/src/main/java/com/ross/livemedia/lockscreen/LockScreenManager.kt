package com.ross.livemedia.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.ross.livemedia.utils.Logger

private const val TAG = "LockScreenManager"

class LockScreenManager(
    private val context: Context,
    private val deviceLocked: () -> Unit,
    private val deviceUnlocked: () -> Unit
) {
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    private val lockStateReceiver = LockStateReceiver()
    private val logger = Logger(TAG)
    private var isRegistered = false

    init {
        logger.info("registerReceiver lockStateReceiver")
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        context.registerReceiver(lockStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        isRegistered = true
    }

    fun cleanup() {
        if (isRegistered) {
            runCatching { context.unregisterReceiver(lockStateReceiver) }
            isRegistered = false
        }
    }

    fun isScreenUnlocked(): Boolean {
        return !(keyguardManager?.isDeviceLocked ?: false)
    }

    private inner class LockStateReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    logger.info("Screen OFF broadcast received")
                    deviceLocked()
                }
                Intent.ACTION_USER_PRESENT -> {
                    logger.info("User PRESENT broadcast received")
                    deviceUnlocked()
                }
            }
        }
    }
}
