package com.ross.livemedia.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import com.ross.livemedia.utils.Logger

private const val TAG = "LockScreenManager"

class LockScreenManager(
    private val context: Context,
    private val deviceLocked: () -> Unit,
    private val screenMayBeUnlocked: () -> Unit
) {
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val lockStateReceiver = LockStateReceiver()
    private val logger = Logger(TAG)
    private var isRegistered = false
    private var screenOff = powerManager?.isInteractive == false
    private var userPresent = false

    init {
        logger.info("registerReceiver lockStateReceiver")
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // Some system broadcasts can originate from privileged system apps.
        context.registerReceiver(lockStateReceiver, filter, Context.RECEIVER_EXPORTED)
        isRegistered = true
    }

    fun cleanup() {
        if (isRegistered) {
            runCatching { context.unregisterReceiver(lockStateReceiver) }
            isRegistered = false
        }
    }

    fun isScreenUnlocked(): Boolean {
        return isScreenInteractive() &&
            (userPresent || (keyguardManager?.isKeyguardLocked != true &&
                keyguardManager?.isDeviceLocked != true))
    }

    fun isScreenInteractive(): Boolean = !screenOff && powerManager?.isInteractive != false

    private inner class LockStateReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOff = true
                    userPresent = false
                    logger.info("Screen OFF broadcast received")
                    deviceLocked()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOff = false
                    logger.info("Screen ON broadcast received, unlocked=${isScreenUnlocked()}")
                    if (!isScreenUnlocked()) deviceLocked()
                    screenMayBeUnlocked()
                }
                Intent.ACTION_USER_PRESENT -> {
                    screenOff = false
                    userPresent = true
                    logger.info("User PRESENT broadcast received")
                    screenMayBeUnlocked()
                }
            }
        }
    }
}
