package com.ross.livemedia.notification

import android.app.Notification

internal data class BuiltNotification(
    val notification: Notification,
    val fingerprint: String,
)
