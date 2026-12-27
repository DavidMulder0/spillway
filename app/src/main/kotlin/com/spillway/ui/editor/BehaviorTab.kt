package com.spillway.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spillway.model.AppLabelVisibility
import com.spillway.model.BadgeTapAction
import com.spillway.model.IconStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BehaviorTab(
    iconStyle: IconStyle,
    appLabelVisibility: AppLabelVisibility,
    badgeTapAction: BadgeTapAction,
    smartDisplayNotifications: Boolean,
    onAppLabelVisibilityChange: (AppLabelVisibility) -> Unit,
    onBadgeTapActionChange: (BadgeTapAction) -> Unit,
    onSmartDisplayNotificationsChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Behavior",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val noIcons = iconStyle is IconStyle.None
                    Text(
                        text = "App names",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (noIcons) {
                            "Always shown above notifications when Icons is set to None"
                        } else {
                            when (appLabelVisibility) {
                                AppLabelVisibility.NO_NOTIFICATIONS ->
                                    "Show names beside icons when an app has no notifications"
                                AppLabelVisibility.NEVER ->
                                    "Hide app names completely (icons only)"
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppLabelVisibility.entries.forEach { option ->
                            FilterChip(
                                selected = !noIcons && appLabelVisibility == option,
                                enabled = !noIcons,
                                onClick = { onAppLabelVisibilityChange(option) },
                                label = {
                                    Text(
                                        text = option.displayLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Badged icon tap",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = when (badgeTapAction) {
                            BadgeTapAction.OPEN_APP ->
                                "Opens the app directly and leaves notifications alone."
                            BadgeTapAction.OPEN_APP_AND_CLEAR ->
                                "Opens the app directly and clears its clearable notifications."
                            BadgeTapAction.OPEN_OVERLAY ->
                                "Opens an overlay showing that app's hidden notifications."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BadgeTapAction.entries.forEach { action ->
                        FilterChip(
                            selected = badgeTapAction == action,
                            onClick = { onBadgeTapActionChange(action) },
                            label = { Text(action.displayLabel) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Smart display notifications",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Shortens email titles (e.g. david@gmail.com → David)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = smartDisplayNotifications,
                        onCheckedChange = onSmartDisplayNotificationsChange
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
