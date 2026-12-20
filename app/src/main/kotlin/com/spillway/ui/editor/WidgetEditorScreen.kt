package com.spillway.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spillway.data.IconPackInfo
import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppInfo
import com.spillway.data.InstalledAppsRepository
import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.ToneColor
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.ui.components.AppIconImage
import com.spillway.ui.components.DragHandleIcon
import com.spillway.ui.components.DragReorderColumn
import com.spillway.ui.xiaomi.XiaomiSetupCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetEditorScreen(
    initialConfig: WidgetConfig,
    title: String = "Configure Widget #${initialConfig.appWidgetId}",
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    onSave: (WidgetConfig) -> Unit
) {
    val context = LocalContext.current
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

    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>?>(null) }
    var installedIconPacks by remember { mutableStateOf<List<IconPackInfo>>(emptyList()) }
    var activePickerGroupId by remember { mutableStateOf<String?>(null) }
    var renamingGroup by remember { mutableStateOf<AppGroup?>(null) }

    LaunchedEffect(context) {
        installedApps = InstalledAppsRepository.loadLaunchableApps(context)
        installedIconPacks = IconPackRepository.loadInstalledIconPacks(context)
    }

    fun updateGroup(groupId: String, transform: (AppGroup) -> AppGroup) {
        config = config.copy(
            groups = config.groups.map { if (it.id == groupId) transform(it) else it }
        )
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Xiaomi HyperOS & Notification Access Checklist
            XiaomiSetupCard()

            // 2. Transparent Theme, Size (XXS–XXL), Icon Style & Text / Drop Shadow Controls
            ThemeConfigCard(
                textColor = config.textColor,
                shadowColor = config.shadowColor,
                size = config.size,
                iconStyle = config.iconStyle,
                installedIconPacks = installedIconPacks,
                onTextColorChange = { config = config.copy(textColor = it) },
                onShadowColorChange = { config = config.copy(shadowColor = it) },
                onSizeChange = { config = config.copy(size = it) },
                onIconStyleChange = { config = config.copy(iconStyle = it) }
            )

            // 3. Groups Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Groups (${config.groups.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Drag ≡ handles to reorder groups & apps. Groups are invisible on the home screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = {
                        val nextNumber = config.groups.size + 1
                        config = config.copy(
                            groups = config.groups + AppGroup(
                                name = "Group $nextNumber",
                                isCollapsible = false
                            )
                        )
                    }
                ) {
                    Text("+ Add Group")
                }
            }

            // 4. Drag-and-Drop Groups List
            if (config.groups.isEmpty()) {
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
                        Button(
                            onClick = {
                                config = config.copy(
                                    groups = listOf(AppGroup(name = "Group 1"))
                                )
                            }
                        ) {
                            Text("Create First Group")
                        }
                    }
                }
            } else {
                DragReorderColumn(
                    items = config.groups,
                    itemKey = { it.id },
                    verticalSpacing = 12.dp,
                    onMove = { from, to ->
                        val mutable = config.groups.toMutableList()
                        val moved = mutable.removeAt(from)
                        mutable.add(to, moved)
                        config = config.copy(groups = mutable)
                    }
                ) { group, _, _, groupDragHandle ->
                    GroupEditorCard(
                        group = group,
                        iconStyle = config.iconStyle,
                        textColor = config.textColor,
                        dragHandleModifier = groupDragHandle,
                        onToggleCollapsible = { checked ->
                            updateGroup(group.id) { it.copy(isCollapsible = checked) }
                        },
                        onRenameClick = { renamingGroup = group },
                        onDeleteGroup = {
                            config = config.copy(
                                groups = config.groups.filterNot { it.id == group.id }
                            )
                        },
                        onAddAppsClick = { activePickerGroupId = group.id },
                        onSortAZ = {
                            updateGroup(group.id) {
                                it.copy(apps = InstalledAppsRepository.sortEntriesAlphabetically(it.apps))
                            }
                        },
                        onMoveApp = { fromIdx, toIdx ->
                            updateGroup(group.id) { g ->
                                val mutable = g.apps.toMutableList()
                                val moved = mutable.removeAt(fromIdx)
                                mutable.add(toIdx, moved)
                                g.copy(apps = mutable)
                            }
                        },
                        onRemoveApp = { appKey ->
                            updateGroup(group.id) { g ->
                                g.copy(apps = g.apps.filterNot { it.uniqueKey == appKey })
                            }
                        }
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val nextNumber = config.groups.size + 1
                    config = config.copy(
                        groups = config.groups + AppGroup(
                            name = "Group $nextNumber",
                            isCollapsible = true
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("+ Add Collapsible Group")
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    // Searchable App Picker Bottom Sheet
    val pickerGroup = config.groups.firstOrNull { it.id == activePickerGroupId }
    if (pickerGroup != null) {
        AppPickerSheet(
            groupName = pickerGroup.name,
            installedApps = installedApps,
            currentGroupApps = pickerGroup.apps,
            onApplySelection = { updatedApps ->
                updateGroup(pickerGroup.id) { it.copy(apps = updatedApps) }
                activePickerGroupId = null
            },
            onDismiss = { activePickerGroupId = null }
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
}

@Composable
private fun ThemeConfigCard(
    textColor: ToneColor,
    shadowColor: ToneColor,
    size: WidgetSize,
    iconStyle: IconStyle,
    installedIconPacks: List<IconPackInfo>,
    onTextColorChange: (ToneColor) -> Unit,
    onShadowColorChange: (ToneColor) -> Unit,
    onSizeChange: (WidgetSize) -> Unit,
    onIconStyleChange: (IconStyle) -> Unit
) {
    val allSizes = remember { WidgetSize.entries }
    var showIconPackDialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Appearance & Size",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Size selector: XXS .. XXL (with XS = compact baseline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Size",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${size.displayLabel} (${size.iconSizeDp.toInt()}dp icon · ${size.labelSp}sp text)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Slider(
                value = size.ordinal.toFloat(),
                onValueChange = { raw ->
                    val idx = kotlin.math.round(raw).toInt().coerceIn(0, allSizes.lastIndex)
                    val next = allSizes[idx]
                    if (next != size) onSizeChange(next)
                },
                valueRange = 0f..allSizes.lastIndex.toFloat(),
                steps = allSizes.size - 2,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                allSizes.forEach { tier ->
                    val isSelected = tier == size
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSizeChange(tier) }
                    ) {
                        Text(
                            text = tier.displayLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Text Color",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = textColor == ToneColor.WHITE,
                        onClick = { onTextColorChange(ToneColor.WHITE) },
                        label = { Text("White") }
                    )
                    FilterChip(
                        selected = textColor == ToneColor.BLACK,
                        onClick = { onTextColorChange(ToneColor.BLACK) },
                        label = { Text("Black") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Drop Shadow",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = shadowColor == ToneColor.BLACK,
                        onClick = { onShadowColorChange(ToneColor.BLACK) },
                        label = { Text("Black") }
                    )
                    FilterChip(
                        selected = shadowColor == ToneColor.WHITE,
                        onClick = { onShadowColorChange(ToneColor.WHITE) },
                        label = { Text("White") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(10.dp))

            // Icon Style: System / Monochrome / Icon Pack
            Text(
                text = "Icons",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = iconStyle is IconStyle.System,
                    onClick = { onIconStyleChange(IconStyle.System) },
                    label = { Text("System") }
                )
                FilterChip(
                    selected = iconStyle is IconStyle.Monochrome,
                    onClick = {
                        if (iconStyle !is IconStyle.Monochrome) {
                            onIconStyleChange(IconStyle.Monochrome())
                        }
                    },
                    label = { Text("Monochrome") }
                )
                FilterChip(
                    selected = iconStyle is IconStyle.IconPack,
                    onClick = { showIconPackDialog = true },
                    label = {
                        val label = if (iconStyle is IconStyle.IconPack) {
                            installedIconPacks.firstOrNull { it.packageName == iconStyle.packageName }?.label
                                ?: "Icon Pack"
                        } else {
                            "Icon Pack"
                        }
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                )
            }

            if (iconStyle is IconStyle.Monochrome) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Tint",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MonochromeTint.entries.forEach { tint ->
                            FilterChip(
                                selected = iconStyle.tint == tint,
                                onClick = { onIconStyleChange(iconStyle.copy(tint = tint)) },
                                label = { Text(tint.displayLabel) }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Shape",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconShape.entries.forEach { shape ->
                            FilterChip(
                                selected = iconStyle.shape == shape,
                                onClick = { onIconStyleChange(iconStyle.copy(shape = shape)) },
                                label = { Text(shape.displayLabel, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            if (iconStyle is IconStyle.IconPack) {
                val activePackLabel = installedIconPacks
                    .firstOrNull { it.packageName == iconStyle.packageName }?.label
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (activePackLabel != null) {
                        "Using: $activePackLabel (tap Icon Pack to change)"
                    } else {
                        "Pack unavailable (${iconStyle.packageName}) — falling back to system icons"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (activePackLabel != null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }

            if (showIconPackDialog) {
                AlertDialog(
                    onDismissRequest = { showIconPackDialog = false },
                    title = { Text("Select Icon Pack") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (installedIconPacks.isEmpty()) {
                                Text(
                                    text = "No compatible icon packs found. Install an ADW, Nova, or Lawnchair icon pack from the Play Store.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                installedIconPacks.forEach { pack ->
                                    val isSelected = iconStyle is IconStyle.IconPack &&
                                        iconStyle.packageName == pack.packageName
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            Color.Transparent
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                onIconStyleChange(IconStyle.IconPack(pack.packageName))
                                                showIconPackDialog = false
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = pack.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                            Text(
                                                text = pack.packageName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showIconPackDialog = false }) {
                            Text("Close")
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // True-scale dual-tone wallpaper legibility preview
            val fgColor = if (textColor == ToneColor.WHITE) Color.White else Color(0xFF111111)
            val shColor = if (shadowColor == ToneColor.BLACK) {
                Color.Black.copy(alpha = 0.85f)
            } else {
                Color.White.copy(alpha = 0.90f)
            }
            val previewShadow = Shadow(
                color = shColor,
                offset = Offset(0f, 2f),
                blurRadius = 6f
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF1D2636),
                                Color(0xFF4B647D),
                                Color(0xFFD8E0E8)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(
                        horizontal = size.rowHorizontalPaddingDp.dp,
                        vertical = (size.rowVerticalPaddingDp + 4f).dp
                    )
            ) {
                Column(verticalArrangement = Arrangement.spacedBy((size.rowVerticalPaddingDp * 2f).dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(size.iconSlotDp.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(size.iconSizeDp.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4CAF50))
                            )
                        }
                        Spacer(modifier = Modifier.width(size.textGapDp.dp))
                        Text(
                            text = "Messages",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                color = fgColor,
                                fontSize = size.labelSp.sp,
                                fontWeight = FontWeight.Medium,
                                shadow = previewShadow
                            )
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(size.iconSlotDp.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(size.iconSizeDp.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2196F3))
                            )
                        }
                        Spacer(modifier = Modifier.width(size.textGapDp.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(
                                (size.notifLineVerticalPaddingDp * 2f).dp
                            )
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                        append("Alice")
                                    }
                                    append("  On my way — see you in 10 mins!")
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    color = fgColor,
                                    fontSize = size.notifSp.sp,
                                    shadow = previewShadow
                                )
                            )
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                        append("Team Chat")
                                    }
                                    append("  Android 17 build is ready to install")
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    color = fgColor,
                                    fontSize = size.notifSp.sp,
                                    shadow = previewShadow
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupEditorCard(
    group: AppGroup,
    iconStyle: IconStyle,
    textColor: ToneColor,
    dragHandleModifier: Modifier,
    onToggleCollapsible: (Boolean) -> Unit,
    onRenameClick: () -> Unit,
    onDeleteGroup: () -> Unit,
    onAddAppsClick: () -> Unit,
    onSortAZ: () -> Unit,
    onMoveApp: (from: Int, to: Int) -> Unit,
    onRemoveApp: (uniqueKey: String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DragHandleIcon(modifier = dragHandleModifier)
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${group.apps.size} app${if (group.apps.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onRenameClick) {
                    Text("Rename")
                }
                TextButton(onClick = onDeleteGroup) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Collapsible icon row",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (group.isCollapsible) {
                            "Quiet apps sit side-by-side; notifying apps pull out automatically"
                        } else {
                            "All apps always stacked vertically under each other"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = group.isCollapsible,
                    onCheckedChange = onToggleCollapsible
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            if (group.apps.isEmpty()) {
                Text(
                    text = "No apps in this group yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            } else {
                DragReorderColumn(
                    items = group.apps,
                    itemKey = { it.uniqueKey },
                    verticalSpacing = 4.dp,
                    onMove = onMoveApp
                ) { app, _, _, appDragHandle ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DragHandleIcon(modifier = appDragHandle)
                        Spacer(modifier = Modifier.width(6.dp))
                        AppIconImage(
                            entry = app,
                            size = 32.dp,
                            iconStyle = iconStyle,
                            textColor = textColor
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = app.cachedLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onRemoveApp(app.uniqueKey) }) {
                            Text("Remove")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(onClick = onAddAppsClick) {
                    Text(if (group.apps.isEmpty()) "+ Add Apps" else "Edit Apps (${group.apps.size})")
                }
                if (group.apps.size > 1) {
                    OutlinedButton(onClick = onSortAZ) {
                        Text("Sort A–Z")
                    }
                }
            }
        }
    }
}
