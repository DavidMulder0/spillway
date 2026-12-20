package com.spillway.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spillway.data.WidgetConfigStore
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService
import com.spillway.ui.components.AppVersionFooter
import com.spillway.ui.components.PrivacyStatementCard
import com.spillway.ui.editor.WidgetEditorScreen
import com.spillway.ui.theme.SpillwayTheme
import com.spillway.ui.xiaomi.XiaomiSetupCard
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
    var forceDashboard by remember { mutableStateOf(false) }
    var editingWidgetId by remember {
        mutableIntStateOf(
            activeIds.singleOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        )
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = WidgetRenderer.getActiveWidgetIds(context).toList()
                activeIds = latest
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
        val config = remember(editingWidgetId) { store.load(editingWidgetId) }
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
                NotificationRepository.ensureListenerBoundIfPermitted(context)
                SpillwayNotificationService.refreshIfConnected()
                WidgetRenderer.updateWidget(context, updated.appWidgetId)
                Toast.makeText(context, "Widget updated", Toast.LENGTH_SHORT).show()
                if (activeIds.size > 1) {
                    editingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                }
            }
        )
    } else {
        WidgetsDashboardScreen(
            activeWidgetIds = activeIds,
            store = store,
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
                    Toast.makeText(
                        context,
                        "Pinch or long-press your Xiaomi home screen → Widgets → Spillway",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetsDashboardScreen(
    activeWidgetIds: List<Int>,
    store: WidgetConfigStore,
    onSelectWidget: (Int) -> Unit,
    onRequestPinNewWidget: () -> Unit
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Spillway") },
                actions = {
                    Button(
                        onClick = onRequestPinNewWidget,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Text("+ Add Widget")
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            XiaomiSetupCard()

            Text(
                text = "Placed Home Screen Widgets (${activeWidgetIds.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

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
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap '+ Add Widget' above, or pinch your Xiaomi home screen → Widgets → Spillway to place a scrollable widget.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(onClick = onRequestPinNewWidget) {
                            Text("Pin Widget to Home Screen")
                        }
                    }
                }
            } else {
                activeWidgetIds.forEach { widgetId ->
                    val cfg = remember(widgetId) { store.load(widgetId) }
                    val collapsibleCount = cfg.groups.count { it.isCollapsible }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectWidget(widgetId) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Widget #$widgetId",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${cfg.groups.size} groups (${collapsibleCount} collapsible) · ${cfg.totalAppCount} apps",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                val iconLabel = when (val style = cfg.iconStyle) {
                                    is com.spillway.model.IconStyle.System -> "System"
                                    is com.spillway.model.IconStyle.IconPack -> {
                                        com.spillway.data.IconPackRepository
                                            .resolveIconPackLabel(context, style.packageName)
                                            ?: "Icon Pack"
                                    }
                                    is com.spillway.model.IconStyle.Monochrome -> "Mono (${style.tint.displayLabel})"
                                }
                                Text(
                                    text = "Size: ${cfg.size.displayLabel} · Icons: $iconLabel · Text: ${cfg.textColor.name.lowercase().replaceFirstChar { it.uppercase() }}",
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
                    }
                }
            }

            PrivacyStatementCard()

            AppVersionFooter()
        }
    }
}
