package com.ross.livemedia.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

enum class PillContent {
    TITLE_THEN_CHRONO,
    TITLE,
    ELAPSED,
    REMAINING
}

enum class NotificationCardStyle {
    PROGRESS,
    COMPACT
}

enum class LockScreenNotificationStyle {
    DEFAULT,
    METRIC
}

enum class HideOnPauseOption {
    IMMEDIATELY,
    ONE_MINUTE
}

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class NotificationActionType {
    PREVIOUS,
    PLAY_PAUSE,
    NEXT,
    SEEK_BACKWARD,
    SEEK_FORWARD,
    OUTPUT_SWITCHER
}

enum class AppButtonMode {
    DEFAULT,
    SEEK_10S,
    TRACK_SKIP,
    OUTPUT_AND_NEXT
}

data class SettingsSnapshot(
    val notificationStyle: NotificationCardStyle,
    val showAlbumArt: Boolean,
    val useDynamicColor: Boolean,
    val showArtistName: Boolean,
    val showAlbumName: Boolean,
    val showActionButtons: Boolean,
    val useIconOnlyActions: Boolean,
    val replacePrevWithDeviceSwitcher: Boolean,
    val leftAction: NotificationActionType,
    val middleAction: NotificationActionType,
    val rightAction: NotificationActionType,
    val appButtonOverrides: Map<String, AppButtonMode>,
    val showProgress: Boolean,
    val showMusicProvider: Boolean,
    val showTimestamp: Boolean,
    val showOnAod: Boolean,
    val lockScreenStyle: LockScreenNotificationStyle,
    val hideNotificationOnQsOpen: Boolean,
    val hideNotificationOnOtherLiveUpdate: Boolean,
    val pillContent: PillContent,
    val isScrollEnabled: Boolean,
    val includeArtistInPill: Boolean,
    val hideNotificationOnPause: Boolean,
    val hideOnPauseOption: HideOnPauseOption,
    val disabledPackages: Set<String>,
) {
    fun resolveActions(packageName: String?): List<NotificationActionType> {
        val mode = if (packageName.isNullOrBlank()) {
            AppButtonMode.DEFAULT
        } else {
            appButtonOverrides[packageName] ?: AppButtonMode.DEFAULT
        }
        return when (mode) {
            AppButtonMode.SEEK_10S -> listOf(
                NotificationActionType.SEEK_BACKWARD,
                NotificationActionType.PLAY_PAUSE,
                NotificationActionType.SEEK_FORWARD
            )
            AppButtonMode.TRACK_SKIP -> listOf(
                NotificationActionType.PREVIOUS,
                NotificationActionType.PLAY_PAUSE,
                NotificationActionType.NEXT
            )
            AppButtonMode.OUTPUT_AND_NEXT -> listOf(
                NotificationActionType.OUTPUT_SWITCHER,
                NotificationActionType.PLAY_PAUSE,
                NotificationActionType.NEXT
            )
            AppButtonMode.DEFAULT -> listOf(leftAction, middleAction, rightAction)
        }
    }
}

class StorageHelper(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("NotificationPrefs", Context.MODE_PRIVATE)

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun readSnapshot(): SettingsSnapshot = SettingsSnapshot(
        notificationStyle = notificationStyle,
        showAlbumArt = showAlbumArt,
        useDynamicColor = useDynamicColor,
        showArtistName = showArtistName,
        showAlbumName = showAlbumName,
        showActionButtons = showActionButtons,
        useIconOnlyActions = useIconOnlyActions,
        replacePrevWithDeviceSwitcher = replacePrevWithDeviceSwitcher,
        leftAction = leftAction,
        middleAction = middleAction,
        rightAction = rightAction,
        appButtonOverrides = appButtonOverrides,
        showProgress = showProgress,
        showMusicProvider = showMusicProvider,
        showTimestamp = showTimestamp,
        showOnAod = showOnAod,
        lockScreenStyle = lockScreenStyle,
        hideNotificationOnQsOpen = hideNotificationOnQsOpen,
        hideNotificationOnOtherLiveUpdate = hideNotificationOnOtherLiveUpdate,
        pillContent = pillContent,
        isScrollEnabled = isScrollEnabled,
        includeArtistInPill = includeArtistInPill,
        hideNotificationOnPause = hideNotificationOnPause,
        hideOnPauseOption = hideOnPauseOption,
        disabledPackages = disabledPackages,
    )

    var appThemeMode: AppThemeMode
        get() = runCatching {
            AppThemeMode.valueOf(
                preferences.getString(KEY_APP_THEME_MODE, AppThemeMode.SYSTEM.name)
                    ?: AppThemeMode.SYSTEM.name
            )
        }.getOrDefault(AppThemeMode.SYSTEM)
        set(value) = preferences.edit { putString(KEY_APP_THEME_MODE, value.name) }

    var notificationStyle: NotificationCardStyle
        get() = runCatching {
            NotificationCardStyle.valueOf(
                preferences.getString(KEY_NOTIFICATION_STYLE, NotificationCardStyle.PROGRESS.name)
                    ?: NotificationCardStyle.PROGRESS.name
            )
        }.getOrDefault(NotificationCardStyle.PROGRESS)
        set(value) = preferences.edit { putString(KEY_NOTIFICATION_STYLE, value.name) }

    var showAlbumArt: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ALBUM_ART, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ALBUM_ART, value) }

    var useDynamicColor: Boolean
        get() = preferences.getBoolean(KEY_USE_DYNAMIC_COLOR, true)
        set(value) = preferences.edit { putBoolean(KEY_USE_DYNAMIC_COLOR, value) }

    var showArtistName: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ARTIST_NAME, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ARTIST_NAME, value) }

    var showAlbumName: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ALBUM_NAME, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ALBUM_NAME, value) }

    var showActionButtons: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ACTION_BUTTONS, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ACTION_BUTTONS, value) }

    var useIconOnlyActions: Boolean
        get() = preferences.getBoolean(KEY_USE_ICON_ONLY_ACTIONS, true)
        set(value) = preferences.edit { putBoolean(KEY_USE_ICON_ONLY_ACTIONS, value) }

    var replacePrevWithDeviceSwitcher: Boolean
        get() = preferences.getBoolean(KEY_REPLACE_PREV_WITH_DEVICE_SWITCHER, false)
        set(value) = preferences.edit { putBoolean(KEY_REPLACE_PREV_WITH_DEVICE_SWITCHER, value) }

    var leftAction: NotificationActionType
        get() = readActionType(
            KEY_LEFT_ACTION,
            if (replacePrevWithDeviceSwitcher) NotificationActionType.OUTPUT_SWITCHER else NotificationActionType.PREVIOUS
        )
        set(value) = preferences.edit { putString(KEY_LEFT_ACTION, value.name) }

    var middleAction: NotificationActionType
        get() = readActionType(KEY_MIDDLE_ACTION, NotificationActionType.PLAY_PAUSE)
        set(value) = preferences.edit { putString(KEY_MIDDLE_ACTION, value.name) }

    var rightAction: NotificationActionType
        get() = readActionType(KEY_RIGHT_ACTION, NotificationActionType.NEXT)
        set(value) = preferences.edit { putString(KEY_RIGHT_ACTION, value.name) }

    private fun readActionType(key: String, default: NotificationActionType): NotificationActionType {
        val raw = preferences.getString(key, null) ?: return default
        return runCatching { NotificationActionType.valueOf(raw) }.getOrDefault(default)
    }

    var appButtonOverrides: Map<String, AppButtonMode>
        get() {
            val raw = preferences.getStringSet(KEY_APP_BUTTON_OVERRIDES, emptySet()) ?: emptySet()
            return raw.mapNotNull { entry ->
                val idx = entry.indexOf('|')
                if (idx <= 0 || idx >= entry.length - 1) return@mapNotNull null
                val pkg = entry.substring(0, idx)
                val mode = runCatching { AppButtonMode.valueOf(entry.substring(idx + 1)) }.getOrNull()
                    ?: return@mapNotNull null
                if (mode == AppButtonMode.DEFAULT) null else pkg to mode
            }.toMap()
        }
        set(value) {
            val encoded = value.entries
                .filter { it.value != AppButtonMode.DEFAULT }
                .map { "${it.key}|${it.value.name}" }
                .toSet()
            preferences.edit { putStringSet(KEY_APP_BUTTON_OVERRIDES, encoded) }
        }

    fun getAppButtonMode(packageName: String): AppButtonMode =
        appButtonOverrides[packageName] ?: AppButtonMode.DEFAULT

    fun setAppButtonMode(packageName: String, mode: AppButtonMode) {
        val updated = appButtonOverrides.toMutableMap()
        if (mode == AppButtonMode.DEFAULT) {
            updated.remove(packageName)
        } else {
            updated[packageName] = mode
        }
        appButtonOverrides = updated
    }

    var showProgress: Boolean
        get() = preferences.getBoolean(KEY_SHOW_PROGRESS, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_PROGRESS, value) }

    var showMusicProvider: Boolean
        get() = preferences.getBoolean(KEY_SHOW_MUSIC_PROVIDER_NAME, DEFAULT_VALUE)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_MUSIC_PROVIDER_NAME, value) }

    var showTimestamp: Boolean
        get() = preferences.getBoolean(KEY_SHOW_TIMESTAMP, false)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_TIMESTAMP, value) }

    var showOnAod: Boolean
        get() = preferences.getBoolean(KEY_SHOW_ON_AOD, false)
        set(value) = preferences.edit { putBoolean(KEY_SHOW_ON_AOD, value) }

    var lockScreenStyle: LockScreenNotificationStyle
        get() = runCatching {
            LockScreenNotificationStyle.valueOf(
                preferences.getString(KEY_LOCK_SCREEN_STYLE, null) ?: LockScreenNotificationStyle.DEFAULT.name
            )
        }.getOrDefault(LockScreenNotificationStyle.DEFAULT)
        set(value) = preferences.edit { putString(KEY_LOCK_SCREEN_STYLE, value.name) }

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
        get() = runCatching {
            PillContent.valueOf(
                preferences.getString(KEY_PILL_CONTENT, PillContent.TITLE_THEN_CHRONO.name)
                    ?: PillContent.TITLE_THEN_CHRONO.name
            )
        }.getOrDefault(PillContent.TITLE_THEN_CHRONO)
        set(value) = preferences.edit { putString(KEY_PILL_CONTENT, value.name) }

    var isScrollEnabled: Boolean
        get() = preferences.getBoolean(KEY_SCROLL_ENABLED, false)
        set(value) = preferences.edit { putBoolean(KEY_SCROLL_ENABLED, value) }

    var includeArtistInPill: Boolean
        get() = preferences.getBoolean(KEY_INCLUDE_ARTIST_IN_PILL, false)
        set(value) = preferences.edit { putBoolean(KEY_INCLUDE_ARTIST_IN_PILL, value) }

    var hideNotificationOnPause: Boolean
        get() = preferences.getBoolean(KEY_HIDE_NOTIFICATION_ON_PAUSE, false)
        set(value) = preferences.edit { putBoolean(KEY_HIDE_NOTIFICATION_ON_PAUSE, value) }

    var hideOnPauseOption: HideOnPauseOption
        get() = runCatching {
            HideOnPauseOption.valueOf(
                preferences.getString(KEY_HIDE_ON_PAUSE_OPTION, HideOnPauseOption.IMMEDIATELY.name)
                    ?: HideOnPauseOption.IMMEDIATELY.name
            )
        }.getOrDefault(HideOnPauseOption.IMMEDIATELY)
        set(value) = preferences.edit { putString(KEY_HIDE_ON_PAUSE_OPTION, value.name) }

    var disabledPackages: Set<String>
        get() = preferences.getStringSet(KEY_DISABLED_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) = preferences.edit { putStringSet(KEY_DISABLED_PACKAGES, value.toSet()) }

    fun isAppEnabled(packageName: String): Boolean = !disabledPackages.contains(packageName)

    fun setAppEnabled(packageName: String, enabled: Boolean) {
        val current = disabledPackages.toMutableSet()
        if (enabled) current.remove(packageName) else current.add(packageName)
        disabledPackages = current
    }

    fun setAllAppsEnabled(packageNames: List<String>, enabled: Boolean) {
        val current = disabledPackages.toMutableSet()
        if (enabled) current.removeAll(packageNames.toSet()) else current.addAll(packageNames)
        disabledPackages = current
    }

    companion object {
        internal const val KEY_APP_THEME_MODE = "app_theme_mode"
        internal const val KEY_ACCESSIBILITY_PERMISSION_SKIPPED = "accessibility_permission_skipped"
        internal const val KEY_DISABLED_PACKAGES = "disabled_packages"

        private const val KEY_NOTIFICATION_STYLE = "notification_card_style"
        private const val KEY_SHOW_ALBUM_ART = "show_album_art"
        private const val KEY_USE_DYNAMIC_COLOR = "use_dynamic_color"
        private const val KEY_SHOW_ARTIST_NAME = "show_artist_name"
        private const val KEY_SHOW_ALBUM_NAME = "show_album_name"
        private const val KEY_SHOW_ACTION_BUTTONS = "show_action_buttons"
        private const val KEY_USE_ICON_ONLY_ACTIONS = "use_icon_only_actions"
        private const val KEY_REPLACE_PREV_WITH_DEVICE_SWITCHER = "replace_prev_with_device_switcher"
        private const val KEY_LEFT_ACTION = "left_action_button"
        private const val KEY_MIDDLE_ACTION = "middle_action_button"
        private const val KEY_RIGHT_ACTION = "right_action_button"
        private const val KEY_APP_BUTTON_OVERRIDES = "app_button_overrides"
        private const val KEY_SHOW_PROGRESS = "show_progress"
        private const val KEY_SHOW_TIMESTAMP = "show_song_timestamp"
        private const val KEY_SHOW_MUSIC_PROVIDER_NAME = "show_music_provider"
        private const val KEY_SHOW_ON_AOD = "show_on_aod"
        private const val KEY_LOCK_SCREEN_STYLE = "lock_screen_notification_style"
        private const val KEY_HIDE_NOTIFICATION_ON_QS_OPEN = "hide_notification_on_qs_open"
        private const val KEY_HIDE_NOTIFICATION_ON_OTHER_LIVE_UPDATE = "hide_notification_on_other_live_update"
        private const val KEY_PILL_CONTENT = "pill_content"
        private const val KEY_SCROLL_ENABLED = "is_scroll_enabled"
        private const val KEY_INCLUDE_ARTIST_IN_PILL = "include_artist_in_pill"
        private const val KEY_HIDE_NOTIFICATION_ON_PAUSE = "hide_notification_on_pause"
        private const val KEY_HIDE_ON_PAUSE_OPTION = "hide_on_pause_option"
        private const val DEFAULT_VALUE = true
    }
}
