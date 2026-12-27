package com.spillway.ui.editor

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spillway.model.ActionButtonMode
import com.spillway.model.AppLabelVisibility
import com.spillway.model.BadgeTapAction
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetSize
import com.spillway.widget.AppListActivity
import com.spillway.widget.IconBadgeRenderer
import com.spillway.widget.ShortcutTrampolineActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BehaviorTab(
    appWidgetId: Int,
    iconStyle: IconStyle,
    alignment: WidgetAlignment,
    size: WidgetSize,
    textColor: ToneColor,
    effectiveIconColorArgb: Int,
    appLabelVisibility: AppLabelVisibility,
    badgeTapAction: BadgeTapAction,
    actionButtonMode: ActionButtonMode,
    actionButtonIconOverride: IconOverride?,
    smartDisplayNotifications: Boolean,
    onAppLabelVisibilityChange: (AppLabelVisibility) -> Unit,
    onBadgeTapActionChange: (BadgeTapAction) -> Unit,
    onActionButtonModeChange: (ActionButtonMode) -> Unit,
    onPickActionButtonIcon: () -> Unit,
    onResetActionButtonIcon: () -> Unit,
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

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val cornerLabel = if (alignment == WidgetAlignment.RIGHT) "bottom-left" else "bottom-right"
                    Text(
                        text = "Action button overlay",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = when (actionButtonMode) {
                            ActionButtonMode.NONE ->
                                "No overlay button on the widget."
                            ActionButtonMode.SEARCH ->
                                "Shows a Search button in the $cornerLabel corner that opens the app list with search focused."
                            ActionButtonMode.APPS ->
                                "Shows an Apps button in the $cornerLabel corner that opens the full app list."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ActionButtonMode.entries.forEach { mode ->
                        FilterChip(
                            selected = actionButtonMode == mode,
                            onClick = { onActionButtonModeChange(mode) },
                            label = { Text(mode.displayLabel) }
                        )
                    }
                }
                if (actionButtonMode != ActionButtonMode.NONE) {
                    val context = LocalContext.current
                    val previewBitmap by produceState<ImageBitmap?>(
                        initialValue = null,
                        actionButtonMode,
                        actionButtonIconOverride,
                        iconStyle,
                        size,
                        textColor,
                        effectiveIconColorArgb
                    ) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                IconBadgeRenderer.renderActionButtonIcon(
                                    context = context,
                                    mode = actionButtonMode,
                                    actionIconOverride = actionButtonIconOverride,
                                    size = size,
                                    iconStyle = iconStyle,
                                    textColor = textColor,
                                    customTextColor = effectiveIconColorArgb
                                ).asImageBitmap()
                            }.getOrNull()
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap!!,
                                contentDescription = null,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        OutlinedButton(onClick = onPickActionButtonIcon) {
                            Text("Change icon")
                        }
                        if (actionButtonIconOverride != null) {
                            TextButton(onClick = onResetActionButtonIcon) {
                                Text("Reset")
                            }
                        }
                    }
                }

                // Always allow pinning a home screen shortcut to the App List overlay
                run {
                    val context = LocalContext.current
                    val shortcutMode = if (actionButtonMode == ActionButtonMode.SEARCH) {
                        ActionButtonMode.SEARCH
                    } else {
                        ActionButtonMode.APPS
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Home screen shortcut",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Pin a shortcut to open the app list directly from your home screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                val sm = context.getSystemService(ShortcutManager::class.java)
                                if (sm == null || !sm.isRequestPinShortcutSupported) {
                                    Toast.makeText(
                                        context,
                                        "Pinned shortcuts aren't supported by your launcher",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@OutlinedButton
                                }
                                val startWithSearch = shortcutMode == ActionButtonMode.SEARCH
                                val launchIntent = Intent(context, ShortcutTrampolineActivity::class.java).apply {
                                    action = Intent.ACTION_VIEW
                                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                    putExtra(AppListActivity.EXTRA_START_WITH_SEARCH, startWithSearch)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                                val adaptiveBitmap = runCatching {
                                    IconBadgeRenderer.renderAdaptiveShortcutBitmap(
                                        context = context,
                                        mode = shortcutMode,
                                        actionIconOverride = actionButtonIconOverride,
                                        iconStyle = iconStyle,
                                        textColor = textColor,
                                        customTextColor = effectiveIconColorArgb
                                    )
                                }.getOrNull()
                                val shortcutIcon = if (adaptiveBitmap != null) {
                                    Icon.createWithAdaptiveBitmap(adaptiveBitmap)
                                } else {
                                    Icon.createWithResource(
                                        context,
                                        if (startWithSearch) com.spillway.R.drawable.ic_action_search
                                        else com.spillway.R.drawable.ic_action_apps
                                    )
                                }
                                val label = if (startWithSearch) "Search apps" else "Apps"
                                val shortcutId = "spillway_applist_${appWidgetId}_${shortcutMode.name.lowercase()}"
                                val info = ShortcutInfo.Builder(context, shortcutId)
                                    .setShortLabel(label)
                                    .setLongLabel("Spillway $label")
                                    .setIcon(shortcutIcon)
                                    .setIntent(launchIntent)
                                    .build()
                                val requested = sm.requestPinShortcut(info, null)
                                if (!requested) {
                                    Toast.makeText(
                                        context,
                                        "Could not add shortcut",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        ) {
                            Text("Add shortcut")
                        }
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
