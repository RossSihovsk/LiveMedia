package com.ross.livemedia.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

enum class PillContent {
    TITLE, ELAPSED, REMAINING
}

enum class HideOnPauseOption {
    IMMEDIATELY, ONE_MINUTE
}

class StorageHelper(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("NotificationPrefs", Context.MODE_PRIVATE)

    var showAlbumArt: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ALBUM_ART, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ALBUM_ART, value) }

    var showArtistName: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ARTIST_NAME, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ARTIST_NAME, value) }

    var showAlbumName: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ALBUM_NAME, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ALBUM_NAME, value) }

    var showActionButtons: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ACTION_BUTTONS, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ACTION_BUTTONS, value) }

    var replacePrevWithDeviceSwitcher: Boolean
        get() = preferences.getBoolean(KEY_REPLACE_PREV_WITH_DEVICE_SWITCHER, false)
        set(value) = preferences.edit { putBoolean(KEY_REPLACE_PREV_WITH_DEVICE_SWITCHER, value) }

    var showProgress: Boolean
        get() = preferences.getBoolean(KEY_SHOW_PROGRESS, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_PROGRESS, value) }

    var showMusicProvider: Boolean
        get() = preferences.getBoolean(KEY_SHOW_MUSIC_PROVIDER_NAME, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_MUSIC_PROVIDER_NAME, value) }

    //False is the default value only for this field
    var showTimestamp: Boolean
        get() = preferences.getBoolean(KEY_SHOW_TIMESTAMP, false)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_TIMESTAMP, value) }

    var hideNotificationOnQsOpen: Boolean
        get() = preferences.getBoolean(KEY_HIDE_NOTIFICATION_ON_QS_OPEN, false)
        set(value) = preferences.edit { putBoolean(KEY_HIDE_NOTIFICATION_ON_QS_OPEN, value) }

    var hideNotificationOnOtherLiveUpdate: Boolean
        get() = preferences.getBoolean(KEY_HIDE_NOTIFICATION_ON_OTHER_LIVE_UPDATE, false)
        set(value) = preferences.edit { putBoolean(KEY_HIDE_NOTIFICATION_ON_OTHER_LIVE_UPDATE, value) }

    var accessibilityPermissionSkipped: Boolean
        get() = preferences.getBoolean(KEY_ACCESSIBILITY_PERMISSION_SKIPPED, false)
        set(value) = preferences.edit { putBoolean(KEY_ACCESSIBILITY_PERMISSION_SKIPPED, value) }

    var pillContent: PillContent
        get() = PillContent.valueOf(
            preferences.getString(KEY_PILL_CONTENT, PillContent.TITLE.name)
                ?: PillContent.TITLE.name
        )
        set(value) = preferences.edit { putString(KEY_PILL_CONTENT, value.name) }

    var isScrollEnabled: Boolean
        get() = preferences.getBoolean(KEY_SCROLL_ENABLED, false)
        set(value) = preferences.edit { putBoolean(KEY_SCROLL_ENABLED, value) }

    var hideNotificationOnPause: Boolean
        get() = preferences.getBoolean(KEY_HIDE_NOTIFICATION_ON_PAUSE, false)
        set(value) = preferences.edit { putBoolean(KEY_HIDE_NOTIFICATION_ON_PAUSE, value) }

    var hideOnPauseOption: HideOnPauseOption
        get() = HideOnPauseOption.valueOf(
            preferences.getString(KEY_HIDE_ON_PAUSE_OPTION, HideOnPauseOption.IMMEDIATELY.name)
                ?: HideOnPauseOption.IMMEDIATELY.name
        )
        set(value) = preferences.edit { putString(KEY_HIDE_ON_PAUSE_OPTION, value.name) }

    var disabledPackages: Set<String>
        get() = preferences.getStringSet(KEY_DISABLED_PACKAGES, emptySet()) ?: emptySet()
        set(value) = preferences.edit { putStringSet(KEY_DISABLED_PACKAGES, value) }

    fun isAppEnabled(packageName: String): Boolean {
        return !disabledPackages.contains(packageName)
    }

    fun setAppEnabled(packageName: String, enabled: Boolean) {
        val current = disabledPackages.toMutableSet()
        if (enabled) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        disabledPackages = current
    }

    fun setAllAppsEnabled(packageNames: List<String>, enabled: Boolean) {
        if (enabled) {
            disabledPackages = emptySet()
        } else {
            disabledPackages = packageNames.toSet()
        }
    }


    companion object {
        private const val KEY_SHOW_ALBUM_ART = "show_album_art"
        private const val KEY_SHOW_ARTIST_NAME = "show_artist_name"
        private const val KEY_SHOW_ALBUM_NAME = "show_album_name"
        private const val KEY_SHOW_ACTION_BUTTONS = "show_action_buttons"
        private const val KEY_REPLACE_PREV_WITH_DEVICE_SWITCHER = "replace_prev_with_device_switcher"
        private const val KEY_SHOW_PROGRESS = "show_progress"
        private const val KEY_SHOW_TIMESTAMP = "show_song_timestamp"
        private const val KEY_SHOW_MUSIC_PROVIDER_NAME = "show_music_provider"
        private const val KEY_HIDE_NOTIFICATION_ON_QS_OPEN = "hide_notification_on_qs_open"
        private const val KEY_HIDE_NOTIFICATION_ON_OTHER_LIVE_UPDATE = "hide_notification_on_other_live_update"
        private const val KEY_ACCESSIBILITY_PERMISSION_SKIPPED = "accessibility_permission_skipped"
        private const val KEY_PILL_CONTENT = "pill_content"
        private const val KEY_SCROLL_ENABLED = "is_scroll_enabled"
        private const val KEY_HIDE_NOTIFICATION_ON_PAUSE = "hide_notification_on_pause"
        private const val KEY_HIDE_ON_PAUSE_OPTION = "hide_on_pause_option"
        private const val KEY_DISABLED_PACKAGES = "disabled_packages"
        private const val DEFAULT_VALUE = true
    }
}