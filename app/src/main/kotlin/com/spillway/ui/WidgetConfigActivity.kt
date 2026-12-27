package com.spillway.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.WidgetConfigStore
import com.spillway.model.WhatsNewCatalog
import com.spillway.model.WidgetConfig
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService
import com.spillway.ui.editor.WidgetEditorScreen
import com.spillway.ui.theme.SpillwayTheme
import com.spillway.widget.WidgetRenderer

class WidgetConfigActivity : ComponentActivity() {

    companion object {
        const val EXTRA_INITIAL_TAB = "com.spillway.extra.CONFIG_INITIAL_TAB"
        const val EXTRA_WHATS_NEW_ID = "com.spillway.extra.WHATS_NEW_ID"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val initialTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, 0) ?: 0
        val initialWhatsNew = intent?.getStringExtra(EXTRA_WHATS_NEW_ID)
            ?.let(WhatsNewCatalog::findById)

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        // Per Android AppWidget host contract: default result is RESULT_CANCELED if backed out
        val cancelResult = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_CANCELED, cancelResult)

        val store = WidgetConfigStore(this)
        val isNewWidget = !store.exists(appWidgetId)
        val initialConfig = store.load(appWidgetId)
        val orphanedConfigs = if (isNewWidget) {
            val activeIds = WidgetRenderer.getActiveWidgetIds(this).toSet() + appWidgetId
            store.listOrphanedConfigs(activeIds)
        } else {
            emptyList()
        }

        setContent {
            SpillwayTheme {
                var editorConfig by remember { mutableStateOf(initialConfig) }
                var selectedSourceConfig by remember { mutableStateOf<WidgetConfig?>(null) }
                var restoreRevision by remember { mutableIntStateOf(0) }
                var showRestoreDialog by remember { mutableStateOf(false) }
                var activeWhatsNew by remember { mutableStateOf(initialWhatsNew) }

                key(restoreRevision) {
                    WidgetEditorScreen(
                        initialConfig = editorConfig,
                        initialTab = initialTab,
                        title = "Configure Widget",
                        topBanner = if (orphanedConfigs.isNotEmpty()) {
                            {
                                RestoreSavedWidgetBanner(
                                    savedCount = orphanedConfigs.size,
                                    claimedConfigTitle = selectedSourceConfig?.displayTitle(),
                                    onClick = { showRestoreDialog = true }
                                )
                            }
                        } else {
                            null
                        },
                        onSave = { updatedConfig ->
                            store.save(updatedConfig)
                            val sourceId = selectedSourceConfig?.appWidgetId
                            if (sourceId != null && sourceId != appWidgetId) {
                                store.delete(sourceId)
                            }
                            NotificationRepository.ensureListenerBoundIfPermitted(this)
                            SpillwayNotificationService.refreshIfConnected()
                            WidgetRenderer.updateWidgetAsync(this, appWidgetId)

                            val okResult = Intent().putExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                appWidgetId
                            )
                            setResult(RESULT_OK, okResult)
                            finish()
                        }
                    )
                }

                activeWhatsNew?.let { item ->
                    AlertDialog(
                        onDismissRequest = { activeWhatsNew = null },
                        title = { Text(item.title) },
                        text = { Text(item.details) },
                        confirmButton = {
                            TextButton(onClick = { activeWhatsNew = null }) {
                                Text("Got it")
                            }
                        }
                    )
                }

                if (showRestoreDialog) {
                    RestoreSavedWidgetDialog(
                        orphanedConfigs = orphanedConfigs,
                        onSelect = { chosen ->
                            val normalized = InstalledAppsRepository.normalizeUserSerials(this, chosen)
                            editorConfig = normalized.copy(appWidgetId = appWidgetId)
                            selectedSourceConfig = chosen
                            restoreRevision++
                            showRestoreDialog = false
                        },
                        onDismiss = { showRestoreDialog = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun RestoreSavedWidgetBanner(
    savedCount: Int,
    claimedConfigTitle: String?,
    onClick: () -> Unit
) {
    val label = if (claimedConfigTitle != null) {
        "Loaded \"$claimedConfigTitle\""
    } else if (savedCount == 1) {
        "Found 1 saved widget config"
    } else {
        "Found $savedCount saved widget configs"
    }
    val action = if (claimedConfigTitle != null) "Change" else "Restore"

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = action,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}

@Composable
private fun RestoreSavedWidgetDialog(
    orphanedConfigs: List<WidgetConfig>,
    onSelect: (WidgetConfig) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore Saved Widget") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Choose a previously saved configuration to load into this widget. It will replace the saved slot once you tap Save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                orphanedConfigs.forEach { cfg ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(cfg) }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = cfg.displayTitle(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${cfg.groups.size} groups · ${cfg.totalAppCount} apps · ${cfg.size.displayLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
