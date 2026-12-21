package com.spillway.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
        val config = remember(editingWidgetId, configRevision) { store.load(editingWidgetId) }
        WidgetEditorScreen(
            initialConfig = config,
            title = if (activeIds.size == 1) "Spillway Widget" else "Edit Widget #$editingWidgetId",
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
            configRevision = configRevision,
            store = store,
            hasNotifAccess = hasNotifAccess,
            hasUnrestrictedBattery = hasUnrestrictedBattery,
            onSelectWidget = { id ->
                editingWidgetId = id
            },
            onRequestPinNewWidget = {
                val manager = AppWidgetManager.getInstance(context)
                val provider = ComponentName(context, SpillwayWidgetReceiver::class.java)
                val requested = if (manager.isRequestPinAppWidgetSupported) {
                    manager.requestPinAppWidget(provider, null, null)
                } else {
                    false
                }
                if (!requested) {
                    val isXiaomi = XiaomiPermissionHelper.isXiaomiFamilyDevice(context)
                    val tip = if (isXiaomi) {
                        "Pinch or long-press your Xiaomi home screen → Widgets → Spillway"
                    } else {
                        "Long-press your home screen → Widgets → Spillway"
                    }
                    Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetsDashboardScreen(
    activeWidgetIds: List<Int>,
    configRevision: Int,
    store: WidgetConfigStore,
    hasNotifAccess: Boolean,
    hasUnrestrictedBattery: Boolean,
    onSelectWidget: (Int) -> Unit,
    onRequestPinNewWidget: () -> Unit
) {
    val context = LocalContext.current
    val isXiaomi = remember(context) { XiaomiPermissionHelper.isXiaomiFamilyDevice(context) }
    var showSetupSheet by remember { mutableStateOf(false) }
    val showSetupBanner = !hasNotifAccess || !hasUnrestrictedBattery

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
                        widgetId = widgetId,
                        config = cfg,
                        onClick = { onSelectWidget(widgetId) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showSetupSheet) {
        SetupAboutSheet(onDismiss = { showSetupSheet = false })
    }
}

@Composable
private fun WidgetSummaryCard(
    widgetId: Int,
    config: WidgetConfig,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val allApps = remember(config) { config.groups.flatMap { it.apps } }
    val previewApps = remember(allApps) { allApps.take(5) }
    val overflowCount = (allApps.size - previewApps.size).coerceAtLeast(0)
    val collapsibleCount = config.groups.count { it.isCollapsible }

    val iconLabel = remember(config.iconStyle) {
        when (val style = config.iconStyle) {
            is IconStyle.System -> "System"
            is IconStyle.IconPack -> {
                IconPackRepository.resolveIconPackLabel(context, style.packageName) ?: "Icon Pack"
            }
            is IconStyle.Monochrome -> "Mono (${style.tint.displayLabel})"
        }
    }
    val textToneLabel = config.textColor.name.lowercase().replaceFirstChar { it.uppercase() }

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
                        text = "Widget #$widgetId",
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
                Text(
                    text = "Edit →",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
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
                            textColor = config.textColor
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
                StyleMetaPill(label = config.size.displayLabel)
                StyleMetaPill(label = iconLabel)
                StyleMetaPill(label = "$textToneLabel text")
            }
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
