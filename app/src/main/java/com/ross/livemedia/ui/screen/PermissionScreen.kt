package com.ross.livemedia.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ross.livemedia.R

@Composable
fun PermissionScreen(
    hasNotificationListenerPermission: Boolean,
    hasPostNotificationPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    onGrantNotificationListenerPermissionClick: () -> Unit,
    onGrantPostNotificationPermissionClick: () -> Unit,
    onGrantAccessibilityPermissionClick: () -> Unit,
    onSkipAccessibilityPermissionClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF121212)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(horizontal = 20.dp, vertical = 24.dp)),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(R.string.permission_setup_title),
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.25).sp
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )
            Text(
                text = stringResource(R.string.permission_setup_desc),
                color = Color(0xFFBDBDBD),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 0.dp)
                    .padding(bottom = 24.dp)
            )

            when {
                !hasNotificationListenerPermission -> PermissionCard(
                    title = stringResource(R.string.permission_notification_listener_title),
                    description = stringResource(R.string.permission_notification_listener_desc),
                    isGranted = false,
                    buttonLabel = stringResource(R.string.permission_notification_listener_button),
                    onClick = onGrantNotificationListenerPermissionClick
                )

                !hasPostNotificationPermission -> PermissionCard(
                    title = stringResource(R.string.permission_post_notification_title),
                    description = stringResource(R.string.permission_post_notification_desc),
                    isGranted = false,
                    buttonLabel = stringResource(R.string.permission_post_notification_button),
                    onClick = onGrantPostNotificationPermissionClick
                )

                !hasAccessibilityPermission -> PermissionCard(
                    title = stringResource(R.string.permission_accessibility_title),
                    description = stringResource(R.string.permission_accessibility_desc),
                    isGranted = false,
                    buttonLabel = stringResource(R.string.permission_accessibility_button),
                    optional = true,
                    onClick = onGrantAccessibilityPermissionClick,
                    showSkip = true,
                    onSkip = onSkipAccessibilityPermissionClick
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    description: String,
    isGranted: Boolean,
    buttonLabel: String,
    onClick: () -> Unit,
    optional: Boolean = false,
    showSkip: Boolean = false,
    onSkip: () -> Unit = {}
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = Color(0xFF202124),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (optional) "$title · ${stringResource(R.string.permission_optional)}" else title,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = description,
                color = Color(0xFFBDBDBD),
                style = MaterialTheme.typography.bodyMedium
            )
            if (isGranted) {
                Text(
                    text = stringResource(R.string.permission_granted),
                    color = Color(0xFFB8E6C2),
                    style = MaterialTheme.typography.labelLarge
                )
            } else {
                Button(
                    onClick = onClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape
                ) {
                    Text(buttonLabel)
                }
                if (showSkip) {
                    FilledTonalButton(
                        onClick = onSkip,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape
                    ) {
                        Text(stringResource(R.string.permission_skip_button))
                    }
                }
            }
        }
    }
}
