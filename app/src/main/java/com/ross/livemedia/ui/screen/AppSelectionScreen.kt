package com.ross.livemedia.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ross.livemedia.R
import com.ross.livemedia.data.repository.AppInfo
import com.ross.livemedia.allowed_apps.AllowedAppsViewModel
import com.ross.livemedia.storage.AppButtonMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSelectionScreen(
    onBack: () -> Unit
) {
    val viewModel: AllowedAppsViewModel = viewModel()

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    val apps = viewModel.uiState.collectAsState().value
    val isLoading = viewModel.isLoading.collectAsState().value
    val searchQuery = viewModel.searchQuery.collectAsState().value
    val editingApp = viewModel.editingApp.collectAsState().value

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF121212)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.app_selection_title),
                            color = Color.White
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = Color.White
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF121212)
                    )
                )
            },
            containerColor = Color(0xFF121212)
        ) { paddingValues ->
            Column(modifier = Modifier.padding(paddingValues)) {
                // Search Field
                TextField(
                    value = searchQuery,
                    onValueChange = { viewModel.onSearchQueryChanged(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = {
                        Text(stringResource(R.string.app_selection_search_hint), color = Color.Gray)
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = stringResource(R.string.search),
                            tint = Color.Gray
                        )
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF333333),
                        unfocusedContainerColor = Color(0xFF333333),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = Color.White,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    shape = MaterialTheme.shapes.medium,
                    singleLine = true
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Button(
                        onClick = { viewModel.setVisibleEnabled(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333333))
                    ) {
                        Text(stringResource(R.string.app_selection_enable_all), color = Color.White)
                    }
                    Button(
                        onClick = { viewModel.setVisibleEnabled(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333333))
                    ) {
                        Text(
                            stringResource(R.string.app_selection_disable_all),
                            color = Color.White
                        )
                    }
                }

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(apps, key = { it.packageName }) { app ->
                            val iconBitmap by produceState<ImageBitmap?>(initialValue = null, app.packageName) {
                                value = viewModel.loadIcon(app.packageName)
                            }
                            AppItem(
                                app = app,
                                iconBitmap = iconBitmap,
                                onToggle = { viewModel.toggleApp(app.packageName, it) },
                                onSelectButtonMode = { viewModel.openButtonModeDialog(app) }
                            )
                        }
                    }
                }
            }
        }
    }

    editingApp?.let { targetApp ->
        AppButtonModeDialog(
            appName = targetApp.name,
            selectedMode = targetApp.buttonMode,
            onSelect = { mode ->
                viewModel.setAppButtonMode(targetApp.packageName, mode)
            },
            onDismiss = { viewModel.dismissButtonModeDialog() }
        )
    }
}

private fun appButtonModeShortLabelRes(mode: AppButtonMode): Int = when (mode) {
    AppButtonMode.DEFAULT -> R.string.app_button_mode_default
    AppButtonMode.SEEK_10S -> R.string.app_button_mode_seek_10s
    AppButtonMode.TRACK_SKIP -> R.string.app_button_mode_track_skip
    AppButtonMode.OUTPUT_AND_NEXT -> R.string.app_button_mode_output
}

private fun appButtonModeDescriptionRes(mode: AppButtonMode): Int = when (mode) {
    AppButtonMode.DEFAULT -> R.string.app_button_mode_default_desc
    AppButtonMode.SEEK_10S -> R.string.app_button_mode_seek_10s_desc
    AppButtonMode.TRACK_SKIP -> R.string.app_button_mode_track_skip_desc
    AppButtonMode.OUTPUT_AND_NEXT -> R.string.app_button_mode_output_desc
}

@Composable
fun AppItem(
    app: AppInfo,
    iconBitmap: ImageBitmap?,
    onToggle: (Boolean) -> Unit,
    onSelectButtonMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = null,
                modifier = Modifier.size(40.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color.Gray)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp, end = 8.dp)
        ) {
            Text(text = app.name, color = Color.White, fontSize = 16.sp)
            Text(text = app.packageName, color = Color(0xFF888888), fontSize = 12.sp)
        }

        if (app.isEnabled) {
            val isOverridden = app.buttonMode != AppButtonMode.DEFAULT
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isOverridden) Color(0xFF3E3532) else Color(0xFF28282C),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clickable(onClick = onSelectButtonMode)
            ) {
                Text(
                    text = stringResource(appButtonModeShortLabelRes(app.buttonMode)),
                    color = if (isOverridden) Color(0xFFE4C9BA) else Color(0xFFCCCCCC),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Switch(
            checked = app.isEnabled,
            onCheckedChange = onToggle
        )
    }
}

@Composable
private fun AppButtonModeDialog(
    appName: String,
    selectedMode: AppButtonMode,
    onSelect: (AppButtonMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1D1D20),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Text(
                text = stringResource(R.string.dialog_app_buttons_title, appName),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppButtonMode.entries.forEachIndexed { index, mode ->
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = Color(0xFF333333))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(mode) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(appButtonModeShortLabelRes(mode)),
                                color = Color.White,
                                fontSize = 16.sp
                            )
                            Text(
                                text = stringResource(appButtonModeDescriptionRes(mode)),
                                color = Color(0xFFAAAAAA),
                                fontSize = 12.sp
                            )
                        }
                        RadioButton(
                            selected = mode == selectedMode,
                            onClick = { onSelect(mode) },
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
