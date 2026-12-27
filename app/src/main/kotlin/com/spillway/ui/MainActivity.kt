package com.spillway.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.HiddenAppsStore
import com.spillway.data.WidgetBackupCodec
import com.spillway.data.WidgetConfigStore
import com.spillway.model.IconStyle
import com.spillway.model.WidgetConfig
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService
import com.spillway.ui.components.AppIconImage
import com.spillway.ui.components.InfoCircleIcon
import com.spillway.ui.components.SetupAboutSheet
import com.spillway.ui.components.SetupWarningBanner
import com.spillway.ui.editor.WidgetEditorScreen
import com.spillway.ui.theme.SpillwayTheme
import com.spillway.ui.xiaomi.XiaomiPermissionHelper
import com.spillway.widget.SpillwayWidgetReceiver
import com.spillway.widget.WidgetRenderer
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        NotificationRepository.ensureListenerBoundIfPermitted(this)
        SpillwayNotificationService.refreshIfConnected()

        setContent {
            SpillwayTheme {
                SpillwayAppRoot()
            }
        }
    }
}

@Composable
private fun SpillwayAppRoot() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember { WidgetConfigStore(context) }

    var activeIds by remember {
        mutableStateOf(WidgetRenderer.getActiveWidgetIds(context).toList())
    }
    var configRevision by remember { mutableIntStateOf(0) }
    val orphanedConfigs = remember(activeIds, configRevision) {
        store.listOrphanedConfigs(activeIds.toSet())
    }
    var forceDashboard by remember { mutableStateOf(false) }
    var editingWidgetId by remember {
        mutableIntStateOf(
            activeIds.singleOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        )
    }

    var hasNotifAccess by remember {
        mutableStateOf(NotificationRepository.isNotificationAccessGranted(context))
    }
    var hasUnrestrictedBattery by remember {
        mutableStateOf(XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = WidgetRenderer.getActiveWidgetIds(context).toList()
                activeIds = latest
                configRevision++
                hasNotifAccess = NotificationRepository.isNotificationAccessGranted(context)
                hasUnrestrictedBattery = XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context)
                if (!forceDashboard &&
                    editingWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID &&
                    latest.size == 1
                ) {
                    editingWidgetId = latest.single()
                } else if (editingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                    editingWidgetId !in latest
                ) {
                    editingWidgetId = latest.singleOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (editingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
        val openedFromDashboard = forceDashboard || activeIds.size > 1
        BackHandler(enabled = openedFromDashboard) {
            forceDashboard = true
            editingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        }
        val config = remember(editingWidgetId, configRevision) { store.load(editingWidgetId) }
        WidgetEditorScreen(
            initialConfig = config,
            title = if (activeIds.size == 1) "Spillway Widget" else "Edit Widget",
            secondaryActionLabel = "All Widgets",
            onSecondaryAction = {
                forceDashboard = true
                editingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            },
            onSave = { updated ->
                store.save(updated)
                configRevision++
                NotificationRepository.ensureListenerBoundIfPermitted(context)
                SpillwayNotificationService.refreshIfConnected()
                WidgetRenderer.updateWidgetAsync(context, updated.appWidgetId)
                Toast.makeText(context, "Widget updated", Toast.LENGTH_SHORT).show()
                if (activeIds.size > 1) {
                    editingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                }
            }
        )
    } else {
        WidgetsDashboardScreen(
            activeWidgetIds = activeIds,
            orphanedConfigs = orphanedConfigs,
            configRevision = configRevision,
            store = store,
            hasNotifAccess = hasNotifAccess,
            hasUnrestrictedBattery = hasUnrestrictedBattery,
            onSelectWidget = { id ->
                editingWidgetId = id
            },
            onRequestPinNewWidget = {
                requestPinWidget(context = context, sourceConfigId = null)
            },
            onRestoreOrphan = { orphanId ->
                requestPinWidget(context = context, sourceConfigId = orphanId)
            },
            onDiscardOrphan = { orphanId ->
                store.delete(orphanId)
                configRevision++
                Toast.makeText(context, "Saved widget discarded", Toast.LENGTH_SHORT).show()
            },
            onConfigsImported = {
                configRevision++
            }
        )
    }
}

private fun requestPinWidget(context: Context, sourceConfigId: Int?) {
    val manager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, SpillwayWidgetReceiver::class.java)
    val successCallback = if (sourceConfigId != null) {
        val callbackIntent = Intent(context, SpillwayWidgetReceiver::class.java).apply {
            action = SpillwayWidgetReceiver.ACTION_WIDGET_PINNED_FROM_SAVED
            putExtra(SpillwayWidgetReceiver.EXTRA_SOURCE_CONFIG_ID, sourceConfigId)
        }
        PendingIntent.getBroadcast(
            context,
            sourceConfigId,
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    } else {
        null
    }
    val requested = if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(provider, null, successCallback)
    } else {
        false
    }
    if (!requested) {
        val isXiaomi = XiaomiPermissionHelper.isXiaomiFamilyDevice(context)
        val tip = if (sourceConfigId != null) {
            if (isXiaomi) {
                "Pinch your Xiaomi home screen → Widgets → Spillway, then tap Restore at the top"
            } else {
                "Long-press your home screen → Widgets → Spillway, then tap Restore at the top"
            }
        } else {
            if (isXiaomi) {
                "Pinch or long-press your Xiaomi home screen → Widgets → Spillway"
            } else {
                "Long-press your home screen → Widgets → Spillway"
            }
        }
        Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetsDashboardScreen(
    activeWidgetIds: List<Int>,
    orphanedConfigs: List<WidgetConfig>,
    configRevision: Int,
    store: WidgetConfigStore,
    hasNotifAccess: Boolean,
    hasUnrestrictedBattery: Boolean,
    onSelectWidget: (Int) -> Unit,
    onRequestPinNewWidget: () -> Unit,
    onRestoreOrphan: (Int) -> Unit,
    onDiscardOrphan: (Int) -> Unit,
    onConfigsImported: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isXiaomi = remember(context) { XiaomiPermissionHelper.isXiaomiFamilyDevice(context) }
    var showSetupSheet by remember { mutableStateOf(false) }
    var pendingDiscardId by remember { mutableStateOf<Int?>(null) }
    val showSetupBanner = !hasNotifAccess || !hasUnrestrictedBattery
    val exportableCount = remember(activeWidgetIds, orphanedConfigs, configRevision) {
        activeWidgetIds.count { !store.load(it).isDemo } + orphanedConfigs.count { !it.isDemo }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val configs = store.collectExportableConfigs(activeWidgetIds)
                    val hiddenApps = HiddenAppsStore(context).loadState()
                    val payload = WidgetBackupCodec.encode(configs, hiddenApps = hiddenApps)
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                            writer.write(payload)
                        }
                    } ?: error("Could not open destination file.")
                    configs.size
                }
            }
            result.onSuccess { count ->
                val label = if (count == 1) "widget" else "widgets"
                Toast.makeText(context, "Exported $count $label", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "Export failed: ${err.message ?: "unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    } ?: error("Could not read selected file.")
                    val backup = WidgetBackupCodec.decode(raw).getOrThrow()
                    if (backup.widgets.isEmpty()) {
                        error("No widgets found in this backup file.")
                    }
                    val imported = store.importConfigs(
                        imported = backup.widgets,
                        existingActiveIds = activeWidgetIds.toSet(),
                        transform = { InstalledAppsRepository.normalizeUserSerials(context, it) }
                    )
                    backup.hiddenApps?.let { restoredHidden ->
                        HiddenAppsStore(context).saveState(restoredHidden)
                    }
                    imported.size
                }
            }
            result.onSuccess { count ->
                onConfigsImported()
                val label = if (count == 1) "widget" else "widgets"
                Toast.makeText(
                    context,
                    "Imported $count $label to Saved Widgets",
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "Import failed: ${err.message ?: "invalid backup file"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Spillway") },
                actions = {
                    IconButton(
                        onClick = { showSetupSheet = true },
                        modifier = Modifier.semantics { contentDescription = "Setup and About" }
                    ) {
                        InfoCircleIcon()
                    }
                    if (activeWidgetIds.isNotEmpty()) {
                        Button(
                            onClick = onRequestPinNewWidget,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text("+ Add")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showSetupBanner) {
                SetupWarningBanner(
                    hasNotifAccess = hasNotifAccess,
                    onClick = { showSetupSheet = true }
                )
            }

            if (activeWidgetIds.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "No Spillway widgets placed yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isXiaomi) {
                                "Pin a scrollable Spillway widget below, or pinch your Xiaomi home screen → Widgets → Spillway."
                            } else {
                                "Pin a scrollable Spillway widget below, or long-press your home screen → Widgets → Spillway."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onRequestPinNewWidget) {
                            Text("Pin Widget to Home Screen")
                        }
                    }
                }
            } else {
                Text(
                    text = "Your Widgets (${activeWidgetIds.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                activeWidgetIds.forEach { widgetId ->
                    val cfg = remember(widgetId, configRevision) { store.load(widgetId) }
                    WidgetSummaryCard(
                        config = cfg,
                        onClick = { onSelectWidget(widgetId) }
                    )
                }
            }

            if (orphanedConfigs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Saved Widgets (${orphanedConfigs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Restored or previously removed widget configs ready to re-add.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                orphanedConfigs.forEach { orphan ->
                    WidgetSummaryCard(
                        config = orphan,
                        actionLabel = "Re-add",
                        onClick = { onRestoreOrphan(orphan.appWidgetId) },
                        secondaryFooterContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { pendingDiscardId = orphan.appWidgetId }) {
                                    Text(
                                        text = "Discard",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Button(onClick = { onRestoreOrphan(orphan.appWidgetId) }) {
                                    Text("Re-add")
                                }
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Backup & Restore",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Export all widgets to a JSON file, or import a backup into Saved Widgets without overwriting active widgets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                exportLauncher.launch("spillway-widgets-${LocalDate.now()}.json")
                            },
                            enabled = exportableCount > 0,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export")
                        }
                        OutlinedButton(
                            onClick = {
                                importLauncher.launch(
                                    arrayOf("application/json", "text/plain", "application/octet-stream")
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showSetupSheet) {
        SetupAboutSheet(onDismiss = { showSetupSheet = false })
    }

    val discardId = pendingDiscardId
    if (discardId != null) {
        val discardTitle = orphanedConfigs.firstOrNull { it.appWidgetId == discardId }?.displayTitle()
            ?: "this saved widget"
        AlertDialog(
            onDismissRequest = { pendingDiscardId = null },
            title = { Text("Discard saved widget?") },
            text = {
                Text("This permanently deletes \"$discardTitle\". You won't be able to restore it later.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDiscardId = null
                        onDiscardOrphan(discardId)
                    }
                ) {
                    Text(
                        text = "Discard",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDiscardId = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun WidgetSummaryCard(
    config: WidgetConfig,
    actionLabel: String = "Edit →",
    onClick: () -> Unit,
    secondaryFooterContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val allApps = remember(config) { config.groups.flatMap { it.apps } }
    val previewApps = remember(allApps) { allApps.take(5) }
    val overflowCount = (allApps.size - previewApps.size).coerceAtLeast(0)
    val collapsibleCount = config.groups.count { it.isCollapsible }

    val iconLabel = remember(config.iconStyle) {
        when (val style = config.iconStyle) {
            is IconStyle.System -> if (style.shape == com.spillway.model.SystemIconShape.DEFAULT) {
                "System"
            } else {
                "System (${style.shape.displayLabel})"
            }
            is IconStyle.IconPack -> {
                IconPackRepository.resolveIconPackLabel(context, style.packageName) ?: "Icon Pack"
            }
            is IconStyle.Monochrome -> "Mono (${style.tint.displayLabel})"
            is IconStyle.None -> "None"
        }
    }
    val textToneLabel = if (config.customTextColor != null) {
        "Custom"
    } else {
        config.textColor.name.lowercase().replaceFirstChar { it.uppercase() }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = config.displayTitle(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (collapsibleCount > 0) {
                            "${config.groups.size} groups ($collapsibleCount collapsible) · ${config.totalAppCount} apps"
                        } else {
                            "${config.groups.size} groups · ${config.totalAppCount} apps"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (secondaryFooterContent == null) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (previewApps.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    previewApps.forEach { app ->
                        AppIconImage(
                            entry = app,
                            size = 28.dp,
                            iconStyle = config.iconStyle,
                            textColor = config.textColor,
                            customTextColor = config.customTextColorArgb
                        )
                    }
                    if (overflowCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+$overflowCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (config.isDemo) {
                    StyleMetaPill(label = "Demo")
                }
                StyleMetaPill(label = config.size.displayLabel)
                StyleMetaPill(label = iconLabel)
                StyleMetaPill(label = "$textToneLabel text")
            }

            secondaryFooterContent?.invoke()
        }
    }
}

@Composable
private fun StyleMetaPill(label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
