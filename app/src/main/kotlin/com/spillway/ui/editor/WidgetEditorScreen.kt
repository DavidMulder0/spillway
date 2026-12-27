package com.spillway.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spillway.data.IconPackInfo
import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppInfo
import com.spillway.data.InstalledAppsRepository
import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.IconStyle
import com.spillway.model.NetworkCondition
import com.spillway.model.ToneColor
import com.spillway.model.WidgetConfig
import com.spillway.notification.NotificationFilter
import com.spillway.notification.NotificationRepository
import com.spillway.ui.components.AppIconImage
import com.spillway.ui.components.DragHandleIcon
import com.spillway.ui.components.DragReorderColumn
import com.spillway.ui.components.FolderIconImage
import com.spillway.ui.components.InfoCircleIcon
import com.spillway.ui.components.SetupAboutSheet
import com.spillway.ui.components.SetupWarningBanner
import com.spillway.ui.xiaomi.XiaomiPermissionHelper
import com.spillway.widget.DemoWidgetProvider
import kotlin.math.round

private enum class EditorTab(val label: String) {
    APPS("Apps"),
    STYLE("Style"),
    BEHAVIOR("Behavior")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WidgetEditorScreen(
    initialConfig: WidgetConfig,
    initialTab: Int = 0,
    title: String = "Configure Widget",
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    topBanner: (@Composable () -> Unit)? = null,
    onSave: (WidgetConfig) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var config by remember(initialConfig.appWidgetId) {
        mutableStateOf(
            if (initialConfig.groups.isEmpty()) {
                initialConfig.copy(
                    groups = listOf(
                        AppGroup(name = "Primary", isCollapsible = false),
                        AppGroup(name = "Utilities", isCollapsible = true)
                    )
                )
            } else {
                initialConfig
            }
        )
    }

    var selectedTab by remember(initialTab) {
        mutableIntStateOf(initialTab.coerceIn(0, EditorTab.entries.lastIndex))
    }
    var showSetupSheet by remember { mutableStateOf(false) }
    var demoModeUnlocked by remember(context) {
        mutableStateOf(DemoWidgetProvider.isDemoModeUnlocked(context))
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
                hasNotifAccess = NotificationRepository.isNotificationAccessGranted(context)
                hasUnrestrictedBattery = XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>?>(null) }
    var installedIconPacks by remember { mutableStateOf<List<IconPackInfo>>(emptyList()) }
    var activePickerGroupId by remember { mutableStateOf<String?>(null) }
    var iconPickerTargetKey by remember { mutableStateOf<String?>(null) }
    var folderIconPickerGroupId by remember { mutableStateOf<String?>(null) }
    var showActionIconPicker by remember { mutableStateOf(false) }
    var configuringAppKey by remember { mutableStateOf<String?>(null) }
    var renamingGroup by remember { mutableStateOf<AppGroup?>(null) }
    var networkDialogGroup by remember { mutableStateOf<AppGroup?>(null) }

    LaunchedEffect(context) {
        installedApps = InstalledAppsRepository.loadLaunchableApps(context)
        installedIconPacks = IconPackRepository.loadInstalledIconPacks(context)
    }

    fun updateGroup(groupId: String, transform: (AppGroup) -> AppGroup) {
        config = config.copy(
            groups = config.groups.map { if (it.id == groupId) transform(it) else it }
        )
    }

    fun findAppByKey(key: String?): AppEntry? {
        if (key == null) return null
        return config.groups.asSequence().flatMap { it.apps.asSequence() }
            .firstOrNull { it.uniqueKey == key }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        TextButton(onClick = onSecondaryAction) {
                            Text(secondaryActionLabel)
                        }
                    }
                    IconButton(
                        onClick = { showSetupSheet = true },
                        modifier = Modifier.semantics { contentDescription = "Setup and About" }
                    ) {
                        InfoCircleIcon()
                    }
                    Button(
                        onClick = { onSave(config) },
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Text("Save")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            topBanner?.invoke()
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                EditorTab.entries.forEachIndexed { index, tab ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(tab.label) }
                    )
                }
            }

            when (EditorTab.entries[selectedTab]) {
                EditorTab.APPS -> AppsTab(
                    groups = config.groups,
                    iconStyle = config.iconStyle,
                    textColor = config.textColor,
                    customTextColor = config.customTextColorArgb,
                    hasNotifAccess = hasNotifAccess,
                    hasUnrestrictedBattery = hasUnrestrictedBattery,
                    showDemoControls = demoModeUnlocked || config.isDemo,
                    isDemo = config.isDemo,
                    canLoadDemoApps = installedApps != null,
                    onToggleDemo = { enabled -> config = config.copy(isDemo = enabled) },
                    onLoadDemoApps = {
                        val apps = installedApps ?: return@AppsTab
                        config = config.copy(
                            isDemo = true,
                            groups = DemoWidgetProvider.buildDemoGroups(apps)
                        )
                    },
                    onSetupBannerClick = { showSetupSheet = true },
                    onAddGroup = {
                        val nextNumber = config.groups.size + 1
                        config = config.copy(
                            groups = config.groups + AppGroup(
                                name = "Group $nextNumber",
                                isCollapsible = false
                            )
                        )
                    },
                    onMoveGroup = { from, to ->
                        val mutable = config.groups.toMutableList()
                        val moved = mutable.removeAt(from)
                        mutable.add(to, moved)
                        config = config.copy(groups = mutable)
                    },
                    onChangeDisplayMode = { groupId, mode ->
                        updateGroup(groupId) {
                            it.copy(
                                displayMode = mode,
                                isCollapsible = mode == GroupDisplayMode.ICON_ROW
                            )
                        }
                    },
                    onFolderIconClick = { folderIconPickerGroupId = it.id },
                    onRenameGroup = { renamingGroup = it },
                    onNetworkVisibilityClick = { networkDialogGroup = it },
                    onDeleteGroup = { groupId ->
                        config = config.copy(
                            groups = config.groups.filterNot { it.id == groupId }
                        )
                    },
                    onSortGroupAZ = { groupId ->
                        updateGroup(groupId) {
                            it.copy(apps = InstalledAppsRepository.sortEntriesAlphabetically(it.apps))
                        }
                    },
                    onMoveApp = { groupId, fromIdx, toIdx ->
                        val nowMs = System.currentTimeMillis()
                        updateGroup(groupId) { g ->
                            val activeIndices = g.apps.indices.filter { g.apps[it].isActiveAt(nowMs) }
                            if (fromIdx !in activeIndices.indices || toIdx !in activeIndices.indices) return@updateGroup g
                            val mutable = g.apps.toMutableList()
                            val realFrom = activeIndices[fromIdx]
                            val realTo = activeIndices[toIdx]
                            val moved = mutable.removeAt(realFrom)
                            mutable.add(realTo, moved)
                            g.copy(apps = mutable)
                        }
                    },
                    onAddAppsClick = { activePickerGroupId = it },
                    onIconClick = { iconPickerTargetKey = it.uniqueKey },
                    onConfigureApp = { configuringAppKey = it.uniqueKey }
                )

                EditorTab.STYLE -> StyleTab(
                    textColor = config.textColor,
                    customTextColor = config.customTextColor,
                    iconColorOverride = config.iconColorOverride,
                    titleColorOverride = config.titleColorOverride,
                    notifTextColorOverride = config.notifTextColorOverride,
                    dropShadow = config.dropShadow,
                    background = config.background,
                    size = config.size,
                    padding = config.padding,
                    alignment = config.alignment,
                    appLabelVisibility = config.appLabelVisibility,
                    font = config.font,
                    iconStyle = config.iconStyle,
                    installedIconPacks = installedIconPacks,
                    configuredApps = config.groups.flatMap { it.apps },
                    onTextColorChange = { config = config.copy(textColor = it, customTextColor = null) },
                    onCustomTextColorChange = { config = config.copy(customTextColor = it) },
                    onIconColorOverrideChange = { config = config.copy(iconColorOverride = it) },
                    onTitleColorOverrideChange = { config = config.copy(titleColorOverride = it) },
                    onNotifTextColorOverrideChange = { config = config.copy(notifTextColorOverride = it) },
                    onDropShadowChange = { config = config.copy(dropShadow = it) },
                    onBackgroundChange = { config = config.copy(background = it) },
                    onSizeChange = { config = config.copy(size = it) },
                    onPaddingChange = { config = config.copy(padding = it) },
                    onAlignmentChange = { config = config.copy(alignment = it) },
                    onFontChange = { config = config.copy(font = it) },
                    onIconStyleChange = { config = config.copy(iconStyle = it) }
                )

                EditorTab.BEHAVIOR -> BehaviorTab(
                    appWidgetId = config.appWidgetId,
                    iconStyle = config.iconStyle,
                    alignment = config.alignment,
                    size = config.size,
                    textColor = config.textColor,
                    effectiveIconColorArgb = config.effectiveIconColorArgb,
                    appLabelVisibility = config.appLabelVisibility,
                    badgeTapAction = config.badgeTapAction,
                    actionButtonMode = config.actionButtonMode,
                    actionButtonIconOverride = config.actionButtonIconOverride,
                    smartDisplayNotifications = config.smartDisplayNotifications,
                    onAppLabelVisibilityChange = { config = config.copy(appLabelVisibility = it) },
                    onBadgeTapActionChange = { config = config.copy(badgeTapAction = it) },
                    onActionButtonModeChange = { config = config.copy(actionButtonMode = it) },
                    onPickActionButtonIcon = { showActionIconPicker = true },
                    onResetActionButtonIcon = { config = config.copy(actionButtonIconOverride = null) },
                    onSmartDisplayNotificationsChange = {
                        config = config.copy(smartDisplayNotifications = it)
                    }
                )
            }
        }
    }

    // Setup & About modal sheet (Xiaomi checklist, Privacy statement, Version footer)
    if (showSetupSheet) {
        SetupAboutSheet(
            onDismiss = { showSetupSheet = false },
            onDemoModeChanged = { unlocked -> demoModeUnlocked = unlocked }
        )
    }

    // Searchable App Picker Bottom Sheet
    val pickerGroup = config.groups.firstOrNull { it.id == activePickerGroupId }
    if (pickerGroup != null) {
        val nowMs = System.currentTimeMillis()
        val activePickerApps = pickerGroup.apps.filter { it.isActiveAt(nowMs) }
        val expiredByKey = pickerGroup.apps
            .filter { it.isExpiredAt(nowMs) }
            .associateBy { it.uniqueKey }
        AppPickerSheet(
            groupName = pickerGroup.name,
            installedApps = installedApps,
            currentGroupApps = activePickerApps,
            onApplySelection = { updatedApps ->
                val keptKeys = updatedApps.mapTo(HashSet()) { it.uniqueKey }
                // Preserve any hidden soft-expired apps not re-selected so their previous position stays remembered.
                val stillExpired = expiredByKey.values.filter { it.uniqueKey !in keptKeys }
                updateGroup(pickerGroup.id) { g ->
                    g.copy(apps = updatedApps.map { entry ->
                        // If a soft-expired app was re-checked in the picker, reactivate it permanently.
                        if (entry.uniqueKey in expiredByKey) entry.copy(expiresAtEpochMs = null) else entry
                    } + stillExpired)
                }
                activePickerGroupId = null
            },
            onDismiss = { activePickerGroupId = null }
        )
    }

    // App Detail / Config Dialog
    val configuringApp = findAppByKey(configuringAppKey)
    if (configuringApp != null) {
        var draftTitle by remember(configuringApp.uniqueKey) {
            mutableStateOf(configuringApp.customLabel ?: configuringApp.cachedLabel)
        }
        var draftMax by remember(configuringApp.uniqueKey) {
            mutableIntStateOf(
                configuringApp.maxNotifications.coerceIn(0, NotificationFilter.MAX_VISIBLE_PER_APP)
            )
        }
        AlertDialog(
            onDismissRequest = { configuringAppKey = null },
            title = { Text("Configure ${configuringApp.cachedLabel}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { iconPickerTargetKey = configuringApp.uniqueKey }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconImage(
                            entry = configuringApp,
                            size = 40.dp,
                            iconStyle = config.iconStyle,
                            textColor = config.textColor,
                            customTextColor = config.customTextColorArgb
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App icon",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = formatOverrideStatus(
                                    override = configuringApp.iconOverride,
                                    globalIconStyle = config.iconStyle,
                                    defaultLabel = "Using widget style"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { iconPickerTargetKey = configuringApp.uniqueKey }
                        ) {
                            Text("Change")
                        }
                    }

                    OutlinedTextField(
                        value = draftTitle,
                        onValueChange = { draftTitle = it },
                        singleLine = true,
                        label = { Text("App title") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Notifications to show", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = notificationLimitLabel(draftMax),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = draftMax.toFloat(),
                            onValueChange = { raw ->
                                val next = round(raw).toInt()
                                    .coerceIn(0, NotificationFilter.MAX_VISIBLE_PER_APP)
                                if (next != draftMax) draftMax = next
                            },
                            valueRange = 0f..NotificationFilter.MAX_VISIBLE_PER_APP.toFloat(),
                            steps = NotificationFilter.MAX_VISIBLE_PER_APP - 1,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val remainingLabel = configuringApp.formatRemainingLabel()
                    if (remainingLabel != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Temporary ($remainingLabel)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = {
                                config = config.copy(groups = config.groups.map { g ->
                                    g.copy(apps = g.apps.map {
                                        if (it.uniqueKey == configuringApp.uniqueKey) {
                                            it.copy(expiresAtEpochMs = null)
                                        } else it
                                    })
                                })
                                configuringAppKey = null
                            }) {
                                Text("Make permanent")
                            }
                        }
                    }

                    TextButton(onClick = {
                        config = config.copy(groups = config.groups.map { g ->
                            g.copy(apps = g.apps.filterNot { it.uniqueKey == configuringApp.uniqueKey })
                        })
                        configuringAppKey = null
                    }) {
                        Text("Remove app", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cleanedTitle = draftTitle.trim()
                        .takeIf { it.isNotEmpty() && it != configuringApp.cachedLabel }
                    config = config.copy(groups = config.groups.map { g ->
                        g.copy(apps = g.apps.map {
                            if (it.uniqueKey == configuringApp.uniqueKey) {
                                it.copy(customLabel = cleanedTitle, maxNotifications = draftMax)
                            } else it
                        })
                    })
                    configuringAppKey = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { configuringAppKey = null }) { Text("Cancel") }
            }
        )
    }

    // Icon Picker Sheet (can be opened directly from row icon OR from inside the App Detail Dialog)
    val iconPickerTarget = findAppByKey(iconPickerTargetKey)
    if (iconPickerTarget != null) {
        IconPickerSheet(
            app = iconPickerTarget,
            installedIconPacks = installedIconPacks,
            globalIconStyle = config.iconStyle,
            onPick = { ovr ->
                config = config.copy(groups = config.groups.map { g ->
                    g.copy(apps = g.apps.map {
                        if (it.uniqueKey == iconPickerTarget.uniqueKey) it.copy(iconOverride = ovr) else it
                    })
                })
                iconPickerTargetKey = null
            },
            onDismiss = { iconPickerTargetKey = null }
        )
    }

    // Folder Icon Picker Sheet
    val folderIconPickerGroup = config.groups.firstOrNull { it.id == folderIconPickerGroupId }
    if (folderIconPickerGroup != null) {
        IconPickerSheet(
            title = "${folderIconPickerGroup.name} folder icon",
            currentOverride = folderIconPickerGroup.folderIconOverride,
            installedIconPacks = installedIconPacks,
            globalIconStyle = config.iconStyle,
            defaultButtonLabel = "Auto",
            isFolderPicker = true,
            aliasKey = com.spillway.data.IconAliasStore.folderKey(folderIconPickerGroup.name),
            onPick = { ovr ->
                updateGroup(folderIconPickerGroup.id) { it.copy(folderIconOverride = ovr) }
                folderIconPickerGroupId = null
            },
            onDismiss = { folderIconPickerGroupId = null }
        )
    }

    // Action Button Icon Picker Sheet
    if (showActionIconPicker) {
        IconPickerSheet(
            title = "${config.actionButtonMode.displayLabel} button icon",
            currentOverride = config.actionButtonIconOverride,
            installedIconPacks = installedIconPacks,
            globalIconStyle = config.iconStyle,
            defaultButtonLabel = "Auto",
            isFolderPicker = false,
            aliasKey = "action:${config.actionButtonMode.name}",
            onPick = { ovr ->
                config = config.copy(actionButtonIconOverride = ovr)
                showActionIconPicker = false
            },
            onDismiss = { showActionIconPicker = false }
        )
    }

    // Group Rename Dialog (for organizing inside the config screen)
    val targetRename = renamingGroup
    if (targetRename != null) {
        var draftName by remember(targetRename.id) { mutableStateOf(targetRename.name) }
        AlertDialog(
            onDismissRequest = { renamingGroup = null },
            title = { Text("Rename Group") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("Group name (config only)") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = draftName.trim().ifEmpty { targetRename.name }
                        updateGroup(targetRename.id) { it.copy(name = cleaned) }
                        renamingGroup = null
                    }
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingGroup = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Group Network Visibility Dialog
    val targetNetworkGroup = networkDialogGroup
    if (targetNetworkGroup != null) {
        var draftNetworks by remember(targetNetworkGroup.id) {
            mutableStateOf(targetNetworkGroup.visibleOnNetworks)
        }
        AlertDialog(
            onDismissRequest = { networkDialogGroup = null },
            title = { Text("Network visibility") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Show \"${targetNetworkGroup.name}\" only on selected connections. Leave all unselected to always show.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NetworkCondition.entries.forEach { condition ->
                            val selected = condition in draftNetworks
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    draftNetworks = if (selected) {
                                        draftNetworks - condition
                                    } else {
                                        draftNetworks + condition
                                    }
                                },
                                label = { Text(condition.displayLabel) }
                            )
                        }
                    }
                    Text(
                        text = "Currently: ${formatNetworkSummary(draftNetworks) ?: "Always visible"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = if (draftNetworks.size == NetworkCondition.entries.size) {
                            emptySet()
                        } else {
                            draftNetworks
                        }
                        updateGroup(targetNetworkGroup.id) {
                            it.copy(visibleOnNetworks = normalized)
                        }
                        networkDialogGroup = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { networkDialogGroup = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AppsTab(
    groups: List<AppGroup>,
    iconStyle: IconStyle,
    textColor: ToneColor,
    customTextColor: Int?,
    hasNotifAccess: Boolean,
    hasUnrestrictedBattery: Boolean,
    showDemoControls: Boolean,
    isDemo: Boolean,
    canLoadDemoApps: Boolean,
    onToggleDemo: (Boolean) -> Unit,
    onLoadDemoApps: () -> Unit,
    onSetupBannerClick: () -> Unit,
    onAddGroup: () -> Unit,
    onMoveGroup: (from: Int, to: Int) -> Unit,
    onChangeDisplayMode: (groupId: String, mode: GroupDisplayMode) -> Unit,
    onFolderIconClick: (AppGroup) -> Unit,
    onRenameGroup: (AppGroup) -> Unit,
    onNetworkVisibilityClick: (AppGroup) -> Unit,
    onDeleteGroup: (groupId: String) -> Unit,
    onSortGroupAZ: (groupId: String) -> Unit,
    onMoveApp: (groupId: String, from: Int, to: Int) -> Unit,
    onAddAppsClick: (groupId: String) -> Unit,
    onIconClick: (AppEntry) -> Unit,
    onConfigureApp: (AppEntry) -> Unit
) {
    val showSetupBanner = !hasNotifAccess || !hasUnrestrictedBattery

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showSetupBanner) {
            SetupWarningBanner(
                hasNotifAccess = hasNotifAccess,
                onClick = onSetupBannerClick
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Groups (${groups.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Drag ≡ handles to reorder. Groups are invisible on the home screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (groups.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No groups yet",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onAddGroup) {
                        Text("Create First Group")
                    }
                }
            }
        } else {
            DragReorderColumn(
                items = groups,
                itemKey = { it.id },
                verticalSpacing = 10.dp,
                onMove = onMoveGroup
            ) { group, _, _, groupDragHandle ->
                GroupEditorCard(
                    group = group,
                    iconStyle = iconStyle,
                    textColor = textColor,
                    customTextColor = customTextColor,
                    dragHandleModifier = groupDragHandle,
                    onChangeDisplayMode = { mode -> onChangeDisplayMode(group.id, mode) },
                    onFolderIconClick = { onFolderIconClick(group) },
                    onRenameClick = { onRenameGroup(group) },
                    onNetworkVisibilityClick = { onNetworkVisibilityClick(group) },
                    onDeleteGroup = { onDeleteGroup(group.id) },
                    onSortAZ = { onSortGroupAZ(group.id) },
                    onAddAppsClick = { onAddAppsClick(group.id) },
                    onMoveApp = { from, to -> onMoveApp(group.id, from, to) },
                    onIconClick = onIconClick,
                    onConfigureApp = onConfigureApp
                )
            }
        }

        OutlinedButton(
            onClick = onAddGroup,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("+ Add Group")
        }

        if (showDemoControls) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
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
                                text = "Demo widget",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Shows hardcoded notifications with real app icons for screenshots.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isDemo,
                            onCheckedChange = onToggleDemo
                        )
                    }
                    OutlinedButton(
                        onClick = onLoadDemoApps,
                        enabled = canLoadDemoApps,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Load Demo Apps")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun GroupEditorCard(
    group: AppGroup,
    iconStyle: IconStyle,
    textColor: ToneColor,
    customTextColor: Int?,
    dragHandleModifier: Modifier,
    onChangeDisplayMode: (GroupDisplayMode) -> Unit,
    onFolderIconClick: () -> Unit,
    onRenameClick: () -> Unit,
    onNetworkVisibilityClick: () -> Unit,
    onDeleteGroup: () -> Unit,
    onAddAppsClick: () -> Unit,
    onSortAZ: () -> Unit,
    onMoveApp: (from: Int, to: Int) -> Unit,
    onConfigureApp: (AppEntry) -> Unit,
    onIconClick: (AppEntry) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DragHandleIcon(modifier = dragHandleModifier)
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val nowMs = System.currentTimeMillis()
                    val activeApps = group.apps.filter { it.isActiveAt(nowMs) }
                    val countLabel = "${activeApps.size} app${if (activeApps.size == 1) "" else "s"}"
                    val networkLabel = formatNetworkSummary(group.visibleOnNetworks)
                    Text(
                        text = if (networkLabel != null) "$countLabel · $networkLabel" else countLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (networkLabel != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(36.dp)
                            .semantics { contentDescription = "Group options" }
                    ) {
                        MoreVertIcon()
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = {
                                menuExpanded = false
                                onRenameClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Sort A–Z") },
                            enabled = group.apps.size > 1,
                            onClick = {
                                menuExpanded = false
                                onSortAZ()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Network visibility") },
                            onClick = {
                                menuExpanded = false
                                onNetworkVisibilityClick()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteGroup()
                            }
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            val activeMode = group.effectiveDisplayMode
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                GroupDisplayMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = activeMode == mode,
                        onClick = { onChangeDisplayMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = GroupDisplayMode.entries.size
                        ),
                        label = { Text(mode.displayLabel, maxLines = 1) }
                    )
                }
            }

            if (activeMode == GroupDisplayMode.FOLDER) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onFolderIconClick() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FolderIconImage(
                        groupId = group.id,
                        groupName = group.name,
                        folderIconOverride = group.folderIconOverride,
                        size = 34.dp,
                        iconStyle = iconStyle,
                        textColor = textColor,
                        customTextColor = customTextColor
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Folder icon",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = formatOverrideStatus(
                                override = group.folderIconOverride,
                                globalIconStyle = iconStyle,
                                defaultLabel = "Auto default"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = onFolderIconClick) {
                        Text("Change")
                    }
                }
            }

            val nowMs = System.currentTimeMillis()
            val activeApps = group.apps.filter { it.isActiveAt(nowMs) }
            if (activeApps.isEmpty()) {
                Text(
                    text = "No apps in this group yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            } else {
                DragReorderColumn(
                    items = activeApps,
                    itemKey = { it.uniqueKey },
                    verticalSpacing = 4.dp,
                    onMove = onMoveApp
                ) { app, _, _, appDragHandle ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onConfigureApp(app) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DragHandleIcon(modifier = appDragHandle)
                        Spacer(modifier = Modifier.width(6.dp))
                        AppIconImage(
                            entry = app,
                            size = 30.dp,
                            iconStyle = iconStyle,
                            textColor = textColor,
                            customTextColor = customTextColor,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onIconClick(app) }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.displayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val limitText = notificationLimitLabel(app.maxNotifications)
                            val expiryText = app.formatRemainingLabel(nowMs)
                            Text(
                                text = if (expiryText != null) "$limitText · $expiryText" else limitText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (expiryText != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            FilledTonalButton(
                onClick = onAddAppsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (activeApps.isEmpty()) "+ Add Apps" else "Edit Apps (${activeApps.size})")
            }
        }
    }
}

private fun formatNetworkSummary(conditions: Set<NetworkCondition>): String? {
    if (conditions.isEmpty() || conditions.size == NetworkCondition.entries.size) return null
    val ordered = NetworkCondition.entries.filter { it in conditions }
    return if (ordered.size == 1) {
        "${ordered[0].displayLabel} only"
    } else {
        ordered.joinToString(", ") { it.shortLabel }
    }
}

private fun notificationLimitLabel(maxNotifications: Int): String =
    when (val clamped = maxNotifications.coerceIn(0, NotificationFilter.MAX_VISIBLE_PER_APP)) {
        0 -> "Count badge only"
        1 -> "Max 1 notification"
        else -> "Max $clamped notifications"
    }

private fun formatOverrideStatus(
    override: com.spillway.model.IconOverride?,
    globalIconStyle: IconStyle,
    defaultLabel: String
): String {
    if (override == null) return defaultLabel
    return when (globalIconStyle) {
        is IconStyle.IconPack -> if (override.packPackage == globalIconStyle.packageName) {
            "Custom icon (${override.drawableName})"
        } else {
            "Custom icon saved (name matched in this pack if available)"
        }
        is IconStyle.System -> "Custom icon saved (inactive in System)"
        is IconStyle.Monochrome -> "Custom icon saved (inactive in Monochrome)"
        is IconStyle.None -> "Custom icon saved (icons hidden)"
    }
}

@Composable
private fun MoreVertIcon(modifier: Modifier = Modifier) {
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.size(18.dp)) {
        val radius = 1.6.dp.toPx()
        val cx = size.width / 2f
        val step = 5.2.dp.toPx()
        val cy = size.height / 2f
        drawCircle(color = dotColor, radius = radius, center = Offset(cx, cy - step))
        drawCircle(color = dotColor, radius = radius, center = Offset(cx, cy))
        drawCircle(color = dotColor, radius = radius, center = Offset(cx, cy + step))
    }
}
