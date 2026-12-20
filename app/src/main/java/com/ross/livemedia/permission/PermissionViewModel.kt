package com.ross.livemedia.permission

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.ross.livemedia.notification.MediaNotificationListenerService
import com.ross.livemedia.qs.QSStateListener
import com.ross.livemedia.storage.StorageHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PermissionUiState(
    val hasNotificationListenerPermission: Boolean = false,
    val hasPostNotificationPermission: Boolean = false,
    val hasPromotedNotificationPermission: Boolean = false,
    val hasAccessibilityPermission: Boolean = false,
    val accessibilitySkipped: Boolean = false
) {
    val hasCorePermissions: Boolean
        get() = hasNotificationListenerPermission &&
            hasPostNotificationPermission

    val shouldShowPermissions: Boolean
        get() = !hasCorePermissions ||
            (!hasAccessibilityPermission && !accessibilitySkipped)
}

class PermissionViewModel(application: Application) : AndroidViewModel(application) {

    private val storageHelper = StorageHelper(application)

    private val _uiState = MutableStateFlow(readCurrentState(application))
    val uiState = _uiState.asStateFlow()

    fun checkPermissions() {
        _uiState.value = readCurrentState(getApplication())
    }

    fun onPostNotificationPermissionGranted() {
        checkPermissions()
    }

    fun skipAccessibilityPermission() {
        storageHelper.accessibilityPermissionSkipped = true
        _uiState.update { it.copy(accessibilitySkipped = true) }
    }

    private fun readCurrentState(context: Application): PermissionUiState {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val hasListener = isNotificationListenerEnabled(context)
        val hasPostNotifications = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        val hasAccessibility = isAccessibilityServiceEnabled(context)
        val corePermissionsGranted = hasListener && hasPostNotifications

        // A previous Skip must not hide the accessibility step during a fresh permission
        // setup when notification access or post-notification access is missing.
        if (!corePermissionsGranted && storageHelper.accessibilityPermissionSkipped) {
            storageHelper.accessibilityPermissionSkipped = false
        }

        return PermissionUiState(
            hasNotificationListenerPermission = hasListener,
            hasPostNotificationPermission = hasPostNotifications,
            hasPromotedNotificationPermission = nm.canPostPromotedNotifications(),
            hasAccessibilityPermission = hasAccessibility,
            accessibilitySkipped = corePermissionsGranted && storageHelper.accessibilityPermissionSkipped
        )
    }

    private fun isNotificationListenerEnabled(context: Application): Boolean {
        val target = ComponentName(context, MediaNotificationListenerService::class.java)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return try {
            nm.isNotificationListenerAccessGranted(target)
        } catch (_: Exception) {
            val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            raw.split(':').any { entry ->
                ComponentName.unflattenFromString(entry.trim()) == target
            }
        }
    }

    private fun isAccessibilityServiceEnabled(context: Application): Boolean {
        val accessibilityEnabled = Settings.Secure.getInt(
            context.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        )
        if (accessibilityEnabled != 1) return false
        val target = ComponentName(context, QSStateListener::class.java)
        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return raw.split(':').any { entry ->
            ComponentName.unflattenFromString(entry.trim()) == target
        }
    }
}
