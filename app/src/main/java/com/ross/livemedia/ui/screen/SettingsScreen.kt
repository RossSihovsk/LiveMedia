package com.ross.livemedia.ui.screen

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ross.livemedia.R
import com.ross.livemedia.storage.AppButtonMode
import com.ross.livemedia.storage.HideOnPauseOption
import com.ross.livemedia.storage.LockScreenNotificationStyle
import com.ross.livemedia.storage.NotificationActionType
import com.ross.livemedia.storage.PillContent
import com.ross.livemedia.storage.SettingsSnapshot
import com.ross.livemedia.storage.StorageHelper
import com.ross.livemedia.notification.NotificationPreviewState
import com.ross.livemedia.notification.NotificationPreviewTrack
import com.ross.livemedia.utils.formatTime
import com.ross.livemedia.utils.isNotificationNightMode
import com.ross.livemedia.utils.notificationFallbackAccent
import com.ross.livemedia.utils.NOTIFICATION_PROGRESS_UNITS
import com.ross.livemedia.utils.hasNotificationProgressGap
import com.ross.livemedia.utils.notificationProgressUnits
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun SettingsScreen(
    storageHelper: StorageHelper,
    hasAccessibilityPermission: Boolean,
    onRequestAccessibilityPermission: () -> Unit,
    onNavigateToAppSelection: () -> Unit
) {
    val showAlbumArt = remember { mutableStateOf(storageHelper.showAlbumArt) }
    val showArtistName = remember { mutableStateOf(storageHelper.showArtistName) }
    val showAlbumName = remember { mutableStateOf(storageHelper.showAlbumName) }
    val showActionButtons = remember { mutableStateOf(storageHelper.showActionButtons) }
    val leftAction = remember { mutableStateOf(storageHelper.leftAction) }
    val middleAction = remember { mutableStateOf(storageHelper.middleAction) }
    val rightAction = remember { mutableStateOf(storageHelper.rightAction) }
    var editingSlot by remember { mutableStateOf<ButtonSlot?>(null) }
    var showOverriddenAppsDialog by remember { mutableStateOf(false) }
    val showProgress = remember { mutableStateOf(storageHelper.showProgress) }
    val showMusicProvider = remember { mutableStateOf(storageHelper.showMusicProvider) }
    val showTimestamp = remember { mutableStateOf(storageHelper.showTimestamp) }
    val hideNotificationOnQsOpen =
        remember { mutableStateOf(storageHelper.hideNotificationOnQsOpen) }
    val pillContent = remember { mutableStateOf(storageHelper.pillContent) }
    val isScrollEnabled = remember { mutableStateOf(storageHelper.isScrollEnabled) }
    val hideNotificationOnPause = remember { mutableStateOf(storageHelper.hideNotificationOnPause) }
    val hideOnPauseOption = remember { mutableStateOf(storageHelper.hideOnPauseOption) }
    val hideNotificationOnOtherLiveUpdate =
        remember { mutableStateOf(storageHelper.hideNotificationOnOtherLiveUpdate) }
    val showOnAod = remember { mutableStateOf(storageHelper.showOnAod) }
    val lockScreenStyle = remember { mutableStateOf(storageHelper.lockScreenStyle) }
    var previewSnapshot by remember { mutableStateOf(storageHelper.readSnapshot()) }
    val activeTrack = NotificationPreviewState.track.collectAsState().value

    DisposableEffect(storageHelper) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            previewSnapshot = storageHelper.readSnapshot()
        }
        storageHelper.registerListener(listener)
        onDispose { storageHelper.unregisterListener(listener) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF121212) // Dark background color
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_title),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)
                )
            }

            stickyHeader {
                LivePreviewCard(
                    snapshot = previewSnapshot,
                    track = activeTrack?.takeIf { it.isPlaying }
                )
            }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                if (activeTrack?.isPlaying != true) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 8.dp, bottom = 20.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF252527)
                    ) {
                        Text(
                            text = stringResource(R.string.start_music_to_see_live_preview),
                            color = Color(0xFFE6E1E5),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.padding(top = 16.dp))
                }

            SectionHeader(stringResource(R.string.section_notification_body))

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 0.dp),
                thickness = 1.dp,
                color = Color(0xFF333333)
            )

            ExpressiveSettingsGroup {
            SettingToggle(
                label = stringResource(R.string.setting_show_album_art),
                description = stringResource(R.string.setting_show_album_art_desc),
                checkedState = showAlbumArt,
                onCheckedChange = { storageHelper.showAlbumArt = it }
            )

            SettingToggle(
                label = stringResource(R.string.setting_show_artist_name),
                description = stringResource(R.string.setting_show_artist_name_desc),
                checkedState = showArtistName,
                onCheckedChange = { storageHelper.showArtistName = it }
            )

            SettingToggle(
                label = stringResource(R.string.setting_show_album_name),
                description = stringResource(R.string.setting_show_album_name_desc),
                checkedState = showAlbumName,
                onCheckedChange = { storageHelper.showAlbumName = it }
            )

            SettingToggle(
                label = stringResource(R.string.setting_show_action_buttons),
                description = stringResource(R.string.setting_show_action_buttons_desc),
                checkedState = showActionButtons,
                onCheckedChange = { storageHelper.showActionButtons = it }
            )

            SettingToggle(
                label = stringResource(R.string.setting_show_progress),
                description = stringResource(R.string.setting_show_progress_desc),
                checkedState = showProgress,
                onCheckedChange = { storageHelper.showProgress = it }
            )

            SettingToggle(
                label = stringResource(R.string.setting_show_music_provider),
                description = stringResource(R.string.setting_show_music_provider_desc),
                checkedState = showMusicProvider,
                onCheckedChange = { storageHelper.showMusicProvider = it }
            )

            SettingToggle(
                label = stringResource(R.string.setting_show_timestamp),
                description = stringResource(R.string.setting_show_timestamp_desc),
                checkedState = showTimestamp,
                onCheckedChange = { storageHelper.showTimestamp = it }
            )
            }

            AnimatedVisibility(
                visible = showActionButtons.value,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(stringResource(R.string.section_buttons_remap))
                    ExpressiveSettingsGroup {
                        ButtonRemapRow(
                            slotLabel = stringResource(R.string.button_slot_left),
                            selectedAction = leftAction.value,
                            onClick = { editingSlot = ButtonSlot.LEFT }
                        )
                        ButtonRemapRow(
                            slotLabel = stringResource(R.string.button_slot_middle),
                            selectedAction = middleAction.value,
                            onClick = { editingSlot = ButtonSlot.MIDDLE }
                        )
                        ButtonRemapRow(
                            slotLabel = stringResource(R.string.button_slot_right),
                            selectedAction = rightAction.value,
                            onClick = { editingSlot = ButtonSlot.RIGHT }
                        )
                        OverriddenAppsRow(
                            overrides = previewSnapshot.appButtonOverrides,
                            onClick = { showOverriddenAppsDialog = true },
                            showDivider = false
                        )
                    }
                }
            }

            SectionHeader(stringResource(R.string.section_visibility))
            ExpressiveSettingsGroup {
            SettingToggle(
                label = stringResource(R.string.setting_hide_on_qs),
                description = stringResource(R.string.setting_hide_on_qs_desc),
                checkedState = hideNotificationOnQsOpen,
                onCheckedChange = { isChecked ->
                    if (isChecked && !hasAccessibilityPermission) {
                        // Reset toggle to false until permission is granted
                        hideNotificationOnQsOpen.value = false
                        onRequestAccessibilityPermission()
                    } else {
                        hideNotificationOnQsOpen.value = isChecked
                        storageHelper.hideNotificationOnQsOpen = isChecked
                    }
                }
            )

            SettingToggle(
                label = stringResource(R.string.setting_hide_on_pause),
                description = stringResource(R.string.setting_hide_on_pause_desc),
                checkedState = hideNotificationOnPause,
                onCheckedChange = { isChecked ->
                    hideNotificationOnPause.value = isChecked
                    storageHelper.hideNotificationOnPause = isChecked
                },
                showDivider = !hideNotificationOnPause.value
            )

            AnimatedVisibility(
                visible = hideNotificationOnPause.value,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    SubOption(
                        label = stringResource(R.string.setting_hide_on_pause_immediately),
                        description = stringResource(R.string.setting_hide_on_pause_immediately_desc),
                        selected = hideOnPauseOption.value == HideOnPauseOption.IMMEDIATELY,
                        onClick = {
                            hideOnPauseOption.value = HideOnPauseOption.IMMEDIATELY
                            storageHelper.hideOnPauseOption = HideOnPauseOption.IMMEDIATELY
                        }
                    )

                    SubOption(
                        label = stringResource(R.string.setting_hide_on_pause_1min),
                        description = stringResource(R.string.setting_hide_on_pause_1min_desc),
                        selected = hideOnPauseOption.value == HideOnPauseOption.ONE_MINUTE,
                        onClick = {
                            hideOnPauseOption.value = HideOnPauseOption.ONE_MINUTE
                            storageHelper.hideOnPauseOption = HideOnPauseOption.ONE_MINUTE
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 0.dp),
                        thickness = 1.dp,
                        color = Color(0xFF333333)
                    )
                }
            }

            SettingToggle(
                label = stringResource(R.string.setting_show_on_lock_screen),
                description = stringResource(R.string.setting_show_on_lock_screen_desc),
                checkedState = showOnAod,
                onCheckedChange = { isChecked ->
                    showOnAod.value = isChecked
                    storageHelper.showOnAod = isChecked
                },
                showDivider = !showOnAod.value
            )

            AnimatedVisibility(
                visible = showOnAod.value,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                LockScreenStyleOptions(
                    selected = lockScreenStyle.value,
                    onStyleSelected = { style ->
                        lockScreenStyle.value = style
                        storageHelper.lockScreenStyle = style
                    }
                )
            }

            SettingToggle(
                label = stringResource(R.string.setting_hide_on_other_live_update),
                description = stringResource(R.string.setting_hide_on_other_live_update_desc),
                checkedState = hideNotificationOnOtherLiveUpdate,
                onCheckedChange = { isChecked ->
                    hideNotificationOnOtherLiveUpdate.value = isChecked
                    storageHelper.hideNotificationOnOtherLiveUpdate = isChecked
                },
                showDivider = false
            )
            }

            SectionHeader(stringResource(R.string.section_status_bar_pill))

            ExpressiveSettingsGroup {
            PillContentOption(
                label = stringResource(R.string.pill_option_title),
                description = stringResource(R.string.pill_option_title_desc),
                selected = pillContent.value == PillContent.TITLE,
                onClick = {
                    pillContent.value = PillContent.TITLE
                    storageHelper.pillContent = PillContent.TITLE
                }
            )

            SettingToggle(
                label = stringResource(R.string.setting_scroll_text),
                description = stringResource(R.string.setting_scroll_text_desc),
                checkedState = isScrollEnabled,
                onCheckedChange = { storageHelper.isScrollEnabled = it }
            )

            PillContentOption(
                label = stringResource(R.string.pill_option_elapsed),
                description = stringResource(R.string.pill_option_elapsed_desc),
                selected = pillContent.value == PillContent.ELAPSED,
                onClick = {
                    pillContent.value = PillContent.ELAPSED
                    storageHelper.pillContent = PillContent.ELAPSED
                }
            )

            PillContentOption(
                label = stringResource(R.string.pill_option_remaining),
                description = stringResource(R.string.pill_option_remaining_desc),
                selected = pillContent.value == PillContent.REMAINING,
                onClick = {
                    pillContent.value = PillContent.REMAINING
                    storageHelper.pillContent = PillContent.REMAINING
                }
            )
            }
            SectionHeader(stringResource(R.string.section_app_selection))

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 0.dp),
                thickness = 1.dp,
                color = Color(0xFF333333)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateToAppSelection)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.setting_app_selection),
                        color = Color.White,
                        fontSize = 18.sp,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.padding(top = 2.dp))
                    Text(
                        text = stringResource(R.string.setting_app_selection_desc),
                        color = Color(0xFFCCCCCC),
                        fontSize = 14.sp,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color(0xFF888888)
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 0.dp),
                thickness = 1.dp,
                color = Color(0xFF333333)
            )

            Spacer(modifier = Modifier.padding(top = 24.dp))
                }
            }
        }
    }

    val activeSlot = editingSlot
    if (activeSlot != null) {
        val currentSelection = when (activeSlot) {
            ButtonSlot.LEFT -> leftAction.value
            ButtonSlot.MIDDLE -> middleAction.value
            ButtonSlot.RIGHT -> rightAction.value
        }
        ButtonActionPickerDialog(
            slot = activeSlot,
            selectedAction = currentSelection,
            onSelect = { chosen ->
                when (activeSlot) {
                    ButtonSlot.LEFT -> {
                        leftAction.value = chosen
                        storageHelper.leftAction = chosen
                    }
                    ButtonSlot.MIDDLE -> {
                        middleAction.value = chosen
                        storageHelper.middleAction = chosen
                    }
                    ButtonSlot.RIGHT -> {
                        rightAction.value = chosen
                        storageHelper.rightAction = chosen
                    }
                }
                editingSlot = null
            },
            onDismiss = { editingSlot = null }
        )
    }

    if (showOverriddenAppsDialog) {
        OverriddenAppsDialog(
            overrides = previewSnapshot.appButtonOverrides,
            onResetApp = { packageName ->
                storageHelper.setAppButtonMode(packageName, AppButtonMode.DEFAULT)
            },
            onOpenAppSelection = {
                showOverriddenAppsDialog = false
                onNavigateToAppSelection()
            },
            onDismiss = { showOverriddenAppsDialog = false }
        )
    }
}

@Composable
private fun LivePreviewCard(snapshot: SettingsSnapshot, track: NotificationPreviewTrack?) {
    val isLive = track != null
    val context = LocalContext.current
    val isNightMode = isNotificationNightMode(context)
    val accent = when {
        track == null -> Color(0xFFFF4548)
        snapshot.useDynamicColor && track.accentColor != null -> Color(track.accentColor)
        else -> Color(notificationFallbackAccent(context, isNightMode))
    }
    val title = track?.title?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.preview_demo_title)
    val artist = track?.artist?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.preview_demo_artist)
    val album = track?.album?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.preview_demo_album)
    val providerName = track?.providerName?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.preview_demo_provider)
    val providerIcon = track?.providerIconRes ?: R.drawable.spotify
    val elapsed = track?.positionMs?.let(::formatTime)
        ?: stringResource(R.string.preview_demo_elapsed)
    val duration = track?.durationMs?.let(::formatTime)
        ?: stringResource(R.string.preview_demo_duration)
    val progressUnits = if (track != null && track.durationMs > 0) {
        notificationProgressUnits(track.positionMs, track.durationMs)
    } else {
        (NOTIFICATION_PROGRESS_UNITS * 0.42f).toInt()
    }
    val progress = progressUnits.toFloat() / NOTIFICATION_PROGRESS_UNITS
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = Color(0xFF202124)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.preview_demo_clock),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Surface(shape = CircleShape, color = Color(0xFF303134)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(providerIcon),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            val pillText = if (snapshot.pillContent == PillContent.TITLE) title else elapsed
                            Text(
                                text = pillText.take(7),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = if (isLive) accent else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = stringResource(if (isLive) R.string.live_preview else R.string.static_preview),
                        color = if (isLive) Color(0xFF171719) else MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = Color(0xFF171719)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = accent) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(providerIcon),
                                contentDescription = null,
                                tint = Color(0xFF171719),
                                modifier = Modifier.padding(8.dp).size(30.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(
                                text = title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1
                            )
                            val providerAndTime = buildList {
                                if (snapshot.showMusicProvider) add(providerName)
                                if (snapshot.showTimestamp) {
                                    add(stringResource(R.string.preview_elapsed_duration_format, elapsed, duration))
                                }
                            }.joinToString(" · ")
                            if (providerAndTime.isNotEmpty()) {
                                Text(
                                    text = providerAndTime,
                                    color = Color(0xFFBDBDBD),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1
                                )
                            }
                            val artistAndAlbum = buildList {
                                if (snapshot.showArtistName) add(artist)
                                if (snapshot.showAlbumName) add(album)
                            }.joinToString(" · ")
                            if (artistAndAlbum.isNotEmpty()) {
                                Text(
                                    text = artistAndAlbum,
                                    color = Color(0xFFE6E1E5),
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1
                                )
                            }
                        }
                        if (snapshot.showAlbumArt) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(54.dp)
                            ) {
                                if (track?.albumArt != null) {
                                    Image(
                                        bitmap = track.albumArt.asImageBitmap(),
                                        contentDescription = stringResource(
                                            R.string.preview_album_cover_description,
                                            album
                                        ),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Image(
                                        painter = androidx.compose.ui.res.painterResource(R.drawable.preview_slow_rush),
                                        contentDescription = stringResource(
                                            R.string.preview_album_cover_description,
                                            album
                                        ),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    if (snapshot.showProgress) {
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxWidth().height(24.dp)
                        ) {
                            val thumbSize = 22.dp
                            val trackWidth = (maxWidth - thumbSize).coerceAtLeast(0.dp)
                            val filledWidth = trackWidth * progress
                            val showGap = hasNotificationProgressGap(progressUnits)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset(x = thumbSize / 2 + filledWidth)
                                    .width((trackWidth - filledWidth).coerceAtLeast(0.dp))
                                    .height(3.dp)
                                    .background(Color(0xFF34343A), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset(x = thumbSize / 2)
                                    .width((filledWidth - if (showGap) 4.dp else 0.dp).coerceAtLeast(0.dp))
                                    .height(5.dp)
                                    .background(accent, CircleShape)
                            )
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_progress_thumb),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset(x = filledWidth)
                                    .size(thumbSize)
                            )
                        }
                    }

                    if (snapshot.showActionButtons) {
                        val previewActions = snapshot.resolveActions(track?.packageName)
                        val hasPlayPause = previewActions.contains(NotificationActionType.PLAY_PAUSE)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            previewActions.forEach { actionType ->
                                val iconRes = actionIconRes(actionType, isPlaying = track?.isPlaying != false)
                                val isPrimary = when (actionType) {
                                    NotificationActionType.PLAY_PAUSE -> true
                                    NotificationActionType.OUTPUT_SWITCHER -> !hasPlayPause
                                    else -> false
                                }
                                if (isPrimary) {
                                    Button(
                                        onClick = {},
                                        modifier = Modifier.weight(1.35f).height(48.dp),
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White,
                                            contentColor = Color(0xFF202020)
                                        )
                                    ) {
                                        Icon(
                                            painter = androidx.compose.ui.res.painterResource(iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    PreviewAction(iconRes, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewAction(iconRes: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        color = Color(0xFF303033)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(iconRes),
                contentDescription = null,
                tint = Color(0xFFE6E6E6),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun ExpressiveSettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = Color(0xFF1D1D20)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            content = content
        )
    }
}

@Composable
fun SettingToggle(
    label: String,
    description: String,
    checkedState: MutableState<Boolean>,
    onCheckedChange: (Boolean) -> Unit,
    showDivider: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 18.sp,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.padding(top = 2.dp))
            Text(
                text = description,
                color = Color(0xFFCCCCCC),
                fontSize = 14.sp,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Switch(
            checked = checkedState.value,
            onCheckedChange = {
                checkedState.value = it
                onCheckedChange(it)
            },
            thumbContent = if (checkedState.value) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else {
                null
            },
            modifier = Modifier.padding(start = 16.dp)
        )
    }

    if (showDivider) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 0.dp),
            thickness = 1.dp,
            color = Color(0xFF333333)
        )
    }
}

@Composable
private fun LockScreenStyleOptions(
    selected: LockScreenNotificationStyle,
    onStyleSelected: (LockScreenNotificationStyle) -> Unit,
) {
    val supportsMetric = Build.VERSION.SDK_INT >= 37
    Column {
        SubOption(
            label = stringResource(R.string.lock_screen_style_default),
            description = stringResource(R.string.lock_screen_style_default_desc),
            selected = !supportsMetric || selected == LockScreenNotificationStyle.DEFAULT,
            onClick = { onStyleSelected(LockScreenNotificationStyle.DEFAULT) }
        )
        SubOption(
            label = stringResource(R.string.lock_screen_style_metric),
            description = stringResource(
                if (supportsMetric) R.string.lock_screen_style_metric_desc
                else R.string.lock_screen_style_unavailable
            ),
            selected = supportsMetric && selected == LockScreenNotificationStyle.METRIC,
            enabled = supportsMetric,
            onClick = { onStyleSelected(LockScreenNotificationStyle.METRIC) }
        )
        HorizontalDivider(thickness = 1.dp, color = Color(0xFF333333))
    }
}

@Composable
fun SubOption(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 0.dp),
        thickness = 1.dp,
        color = Color(0xFF333333)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = if (enabled) Color.White else Color.Gray,
                fontSize = 16.sp,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.padding(top = 2.dp))
            Text(
                text = description,
                color = if (enabled) Color(0xFFCCCCCC) else Color.Gray,
                fontSize = 14.sp,
                style = MaterialTheme.typography.bodySmall
            )
        }

        RadioButton(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = Color.White,
                unselectedColor = Color(0xFF666666)
            )
        )
    }
}

private enum class ButtonSlot(val titleRes: Int) {
    LEFT(R.string.button_slot_left),
    MIDDLE(R.string.button_slot_middle),
    RIGHT(R.string.button_slot_right)
}

private fun actionDisplayNameRes(action: NotificationActionType): Int = when (action) {
    NotificationActionType.PREVIOUS -> R.string.action_previous
    NotificationActionType.PLAY_PAUSE -> R.string.action_play_pause
    NotificationActionType.NEXT -> R.string.action_next
    NotificationActionType.SEEK_BACKWARD -> R.string.action_seek_backward_10
    NotificationActionType.SEEK_FORWARD -> R.string.action_seek_forward_10
    NotificationActionType.OUTPUT_SWITCHER -> R.string.action_output_switcher
}

private fun actionIconRes(action: NotificationActionType, isPlaying: Boolean = true): Int = when (action) {
    NotificationActionType.PREVIOUS -> R.drawable.ic_skip_previous_rounded
    NotificationActionType.PLAY_PAUSE -> if (isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded
    NotificationActionType.NEXT -> R.drawable.ic_skip_next_rounded
    NotificationActionType.SEEK_BACKWARD -> R.drawable.ic_replay_10_rounded
    NotificationActionType.SEEK_FORWARD -> R.drawable.ic_forward_30_rounded
    NotificationActionType.OUTPUT_SWITCHER -> R.drawable.ic_cast
}

@Composable
private fun ButtonRemapRow(
    slotLabel: String,
    selectedAction: NotificationActionType,
    onClick: () -> Unit,
    showDivider: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = slotLabel,
                color = Color.White,
                fontSize = 18.sp,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.padding(top = 2.dp))
            Text(
                text = stringResource(actionDisplayNameRes(selectedAction)),
                color = Color(0xFFCCCCCC),
                fontSize = 14.sp,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF303033),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(actionIconRes(selectedAction)),
                        contentDescription = null,
                        tint = Color(0xFFE6E1E5),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFF888888)
            )
        }
    }

    if (showDivider) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 0.dp),
            thickness = 1.dp,
            color = Color(0xFF333333)
        )
    }
}

@Composable
private fun ButtonActionPickerDialog(
    slot: ButtonSlot,
    selectedAction: NotificationActionType,
    onSelect: (NotificationActionType) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1D1D20),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Text(
                text = stringResource(R.string.dialog_remap_button_title, stringResource(slot.titleRes)),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                NotificationActionType.entries.forEachIndexed { index, action ->
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = Color(0xFF333333))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(action) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(actionIconRes(action)),
                                contentDescription = null,
                                tint = Color(0xFFE6E1E5),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(actionDisplayNameRes(action)),
                                color = Color.White,
                                fontSize = 16.sp
                            )
                        }
                        RadioButton(
                            selected = action == selectedAction,
                            onClick = { onSelect(action) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = Color.White,
                                unselectedColor = Color(0xFF666666)
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF303033),
                    contentColor = Color.White
                )
            ) {
                Text(stringResource(R.string.button_close))
            }
        }
    )
}

private fun overriddenModeLabelRes(mode: AppButtonMode): Int = when (mode) {
    AppButtonMode.DEFAULT -> R.string.app_button_mode_default
    AppButtonMode.SEEK_10S -> R.string.app_button_mode_seek_10s
    AppButtonMode.TRACK_SKIP -> R.string.app_button_mode_track_skip
    AppButtonMode.OUTPUT_AND_NEXT -> R.string.app_button_mode_output
}

@Composable
private fun OverriddenAppsRow(
    overrides: Map<String, AppButtonMode>,
    onClick: () -> Unit,
    showDivider: Boolean = true
) {
    val count = overrides.size
    val subtitle = when (count) {
        0 -> stringResource(R.string.overridden_apps_none)
        1 -> stringResource(R.string.overridden_apps_single)
        else -> stringResource(R.string.overridden_apps_multiple, count)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(R.string.setting_overridden_apps),
                color = Color.White,
                fontSize = 18.sp,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.padding(top = 2.dp))
            Text(
                text = subtitle,
                color = Color(0xFFCCCCCC),
                fontSize = 14.sp,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = Color(0xFF888888)
        )
    }

    if (showDivider) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 0.dp),
            thickness = 1.dp,
            color = Color(0xFF333333)
        )
    }
}

@Composable
private fun OverriddenAppsDialog(
    overrides: Map<String, AppButtonMode>,
    onResetApp: (String) -> Unit,
    onOpenAppSelection: () -> Unit,
    onDismiss: () -> Unit
) {
    val packageManager = LocalContext.current.packageManager
    val resolvedEntries by produceState(
        overrides.map { (pkg, mode) -> Triple(pkg, pkg, mode) },
        overrides,
        packageManager
    ) {
        value = overrides.map { (pkg, mode) -> Triple(pkg, pkg, mode) }
        value = withContext(Dispatchers.IO) {
            overrides.entries.map { (pkg, mode) ->
                val label = runCatching {
                    val appInfo = packageManager.getApplicationInfo(pkg, 0)
                    packageManager.getApplicationLabel(appInfo).toString()
                }.getOrDefault(pkg)
                Triple(pkg, label, mode)
            }.sortedBy { it.second.lowercase() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1D1D20),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Text(
                text = stringResource(R.string.setting_overridden_apps),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            if (resolvedEntries.isEmpty()) {
                Text(
                    text = stringResource(R.string.overridden_apps_empty_message),
                    color = Color(0xFFCCCCCC),
                    fontSize = 14.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    resolvedEntries.forEachIndexed { index, (pkg, appName, mode) ->
                        if (index > 0) {
                            HorizontalDivider(thickness = 1.dp, color = Color(0xFF333333))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = appName,
                                    color = Color.White,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = stringResource(overriddenModeLabelRes(mode)),
                                    color = Color(0xFFE4C9BA),
                                    fontSize = 13.sp
                                )
                            }
                            Button(
                                onClick = { onResetApp(pkg) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF303033),
                                    contentColor = Color.White
                                )
                            ) {
                                Text(stringResource(R.string.button_reset))
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            Button(
                onClick = onOpenAppSelection,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF303033),
                    contentColor = Color.White
                )
            ) {
                Text(stringResource(R.string.button_app_selection))
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE4C9BA),
                    contentColor = Color(0xFF30241F)
                )
            ) {
                Text(stringResource(R.string.button_done))
            }
        }
    )
}

@Composable
fun SectionHeader(title: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 12.dp)
    ) {
        Text(
            text = title.uppercase(),
            color = Color(0xFFB0B0B0),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp,
            style = MaterialTheme.typography.labelLarge
        )
//        HorizontalDivider(color = Color(0xFF333333), thickness = 1.dp)
    }
}

@Composable
fun PillContentOption(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 0.dp),
        thickness = 1.dp,
        color = Color(0xFF333333)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 18.sp,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.padding(top = 2.dp))
            Text(
                text = description,
                color = Color(0xFFCCCCCC),
                fontSize = 14.sp,
                style = MaterialTheme.typography.bodySmall
            )
        }

        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = Color.White,
                unselectedColor = Color(0xFF666666)
            )
        )
    }
}

