package com.spillway.ui.editor

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spillway.data.IconPackInfo
import com.spillway.model.AppEntry
import com.spillway.model.AppLabelVisibility
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetSize
import com.spillway.ui.components.AppIconImage
import kotlin.math.round

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StyleTab(
    textColor: ToneColor,
    dropShadow: Boolean,
    background: WidgetBackground,
    size: WidgetSize,
    alignment: WidgetAlignment,
    appLabelVisibility: AppLabelVisibility,
    iconStyle: IconStyle,
    installedIconPacks: List<IconPackInfo>,
    onTextColorChange: (ToneColor) -> Unit,
    onDropShadowChange: (Boolean) -> Unit,
    onBackgroundChange: (WidgetBackground) -> Unit,
    onSizeChange: (WidgetSize) -> Unit,
    onAlignmentChange: (WidgetAlignment) -> Unit,
    onAppLabelVisibilityChange: (AppLabelVisibility) -> Unit,
    onIconStyleChange: (IconStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSizes = remember { WidgetSize.entries }
    var showIconPackDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Pinned live dual-tone wallpaper legibility preview
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            WidgetLegibilityPreview(
                textColor = textColor,
                dropShadow = dropShadow,
                background = background,
                size = size,
                alignment = alignment,
                appLabelVisibility = appLabelVisibility,
                iconStyle = iconStyle
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Scrollable style controls
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Size card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Size",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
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
                            val idx = round(raw).toInt().coerceIn(0, allSizes.lastIndex)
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
                }
            }

            // Layout card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Layout",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Alignment",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WidgetAlignment.entries.forEach { option ->
                                FilterChip(
                                    selected = alignment == option,
                                    onClick = { onAlignmentChange(option) },
                                    label = { Text(option.displayLabel) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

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
                }
            }

            // Text & Drop Shadow card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Text, Shadow & Background",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Drop Shadow",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = when {
                                    !dropShadow -> "Off"
                                    textColor == ToneColor.WHITE -> "Black shadow"
                                    else -> "White shadow"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = dropShadow,
                            onCheckedChange = onDropShadowChange
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Background",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WidgetBackground.entries.forEach { bg ->
                                FilterChip(
                                    selected = background == bg,
                                    onClick = { onBackgroundChange(bg) },
                                    label = { Text(bg.displayLabel) }
                                )
                            }
                        }
                    }
                }
            }

            // Icons card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Icons",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                    installedIconPacks
                                        .firstOrNull { it.packageName == iconStyle.packageName }
                                        ?.label ?: "Icon Pack"
                                } else {
                                    "Icon Pack"
                                }
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        )
                        FilterChip(
                            selected = iconStyle is IconStyle.None,
                            onClick = { onIconStyleChange(IconStyle.None) },
                            label = { Text("None") }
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
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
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
}

@Composable
private fun WidgetLegibilityPreview(
    textColor: ToneColor,
    dropShadow: Boolean,
    background: WidgetBackground,
    size: WidgetSize,
    alignment: WidgetAlignment,
    appLabelVisibility: AppLabelVisibility,
    iconStyle: IconStyle
) {
    val isRightAligned = alignment == WidgetAlignment.RIGHT
    val hideIcons = iconStyle is IconStyle.None
    val showAppLabel = hideIcons || appLabelVisibility == AppLabelVisibility.NO_NOTIFICATIONS
    val previewTextAlign = if (isRightAligned) TextAlign.End else TextAlign.Start
    val fgColor = if (textColor == ToneColor.WHITE) Color.White else Color(0xFF111111)
    val previewShadow = if (dropShadow) {
        val shColor = if (textColor == ToneColor.WHITE) {
            Color.Black.copy(alpha = 0.85f)
        } else {
            Color.White.copy(alpha = 0.90f)
        }
        Shadow(
            color = shColor,
            offset = Offset(0f, 2f),
            blurRadius = 6f
        )
    } else {
        null
    }
    val widgetBgColor = when (background) {
        WidgetBackground.TRANSPARENT -> Color.Transparent
        WidgetBackground.TRANSLUCENT -> if (textColor == ToneColor.WHITE) {
            Color(0x99000000)
        } else {
            Color(0x99FFFFFF)
        }
        WidgetBackground.OPAQUE -> if (textColor == ToneColor.WHITE) {
            Color(0xFF161616)
        } else {
            Color(0xFFF5F5F5)
        }
    }
    val previewContext = LocalContext.current
    val messagesEntry = remember {
        resolvePreviewApp(
            previewContext,
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
            "Messages"
        )
    }
    val whatsAppEntry = remember {
        resolvePreviewApp(
            previewContext,
            previewContext.packageManager.getLaunchIntentForPackage("com.whatsapp"),
            "WhatsApp"
        )
    }

    val darkOnLeft = (textColor == ToneColor.WHITE) != isRightAligned
    val previewGradientColors = if (darkOnLeft) {
        listOf(
            Color(0xFF1D2636),
            Color(0xFF4B647D),
            Color(0xFFD8E0E8)
        )
    } else {
        listOf(
            Color(0xFFD8E0E8),
            Color(0xFF4B647D),
            Color(0xFF1D2636)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.horizontalGradient(colors = previewGradientColors))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(if (background == WidgetBackground.TRANSPARENT) 0.dp else 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (background == WidgetBackground.TRANSPARENT) 0.dp else 20.dp))
                .background(widgetBgColor)
                .padding(
                    horizontal = size.rowHorizontalPaddingDp.dp,
                    vertical = (size.rowVerticalPaddingDp + 4f).dp
                ),
            horizontalAlignment = if (isRightAligned) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy((size.rowVerticalPaddingDp * 2f).dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isRightAligned) Arrangement.End else Arrangement.Start
            ) {
                if (!hideIcons && !isRightAligned) {
                    Box(
                        modifier = Modifier.size(size.iconSlotDp.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (messagesEntry != null) {
                            AppIconImage(
                                entry = messagesEntry,
                                size = size.iconSizeDp.dp,
                                iconStyle = iconStyle,
                                textColor = textColor
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(size.iconSizeDp.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4CAF50))
                            )
                        }
                    }
                    if (showAppLabel) {
                        Spacer(modifier = Modifier.width(size.textGapDp.dp))
                    }
                }
                if (showAppLabel) {
                    Text(
                        text = "Messages",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            color = fgColor,
                            fontSize = size.labelSp.sp,
                            fontWeight = FontWeight.Medium,
                            shadow = previewShadow,
                            textAlign = previewTextAlign
                        )
                    )
                }
                if (!hideIcons && isRightAligned) {
                    if (showAppLabel) {
                        Spacer(modifier = Modifier.width(size.textGapDp.dp))
                    }
                    Box(
                        modifier = Modifier.size(size.iconSlotDp.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (messagesEntry != null) {
                            AppIconImage(
                                entry = messagesEntry,
                                size = size.iconSizeDp.dp,
                                iconStyle = iconStyle,
                                textColor = textColor
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(size.iconSizeDp.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4CAF50))
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isRightAligned) Arrangement.End else Arrangement.Start
            ) {
                if (!hideIcons && !isRightAligned) {
                    Box(
                        modifier = Modifier.size(size.iconSlotDp.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (whatsAppEntry != null) {
                            AppIconImage(
                                entry = whatsAppEntry,
                                size = size.iconSizeDp.dp,
                                iconStyle = iconStyle,
                                textColor = textColor
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(size.iconSizeDp.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2196F3))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(size.textGapDp.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = if (isRightAligned) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(
                        (size.notifLineVerticalPaddingDp * 2f).dp
                    )
                ) {
                    if (hideIcons) {
                        Text(
                            text = "WhatsApp (4)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                color = fgColor,
                                fontSize = size.labelSp.sp,
                                fontWeight = FontWeight.Medium,
                                shadow = previewShadow,
                                textAlign = previewTextAlign
                            )
                        )
                    }
                    val previewNotifIndent = if (hideIcons) {
                        Modifier.padding(
                            start = if (isRightAligned) 0.dp else size.textGapDp.dp,
                            end = if (isRightAligned) size.textGapDp.dp else 0.dp
                        )
                    } else {
                        Modifier
                    }
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append("Alice")
                            }
                            append("  On my way — see you in 10 mins!")
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = previewNotifIndent,
                        style = TextStyle(
                            color = fgColor,
                            fontSize = size.notifSp.sp,
                            shadow = previewShadow,
                            textAlign = previewTextAlign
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
                        modifier = previewNotifIndent,
                        style = TextStyle(
                            color = fgColor,
                            fontSize = size.notifSp.sp,
                            shadow = previewShadow,
                            textAlign = previewTextAlign
                        )
                    )
                }
                if (!hideIcons && isRightAligned) {
                    Spacer(modifier = Modifier.width(size.textGapDp.dp))
                    Box(
                        modifier = Modifier.size(size.iconSlotDp.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (whatsAppEntry != null) {
                            AppIconImage(
                                entry = whatsAppEntry,
                                size = size.iconSizeDp.dp,
                                iconStyle = iconStyle,
                                textColor = textColor
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(size.iconSizeDp.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2196F3))
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun resolvePreviewApp(
    context: Context,
    intent: Intent?,
    label: String
): AppEntry? {
    if (intent == null) return null
    val info = runCatching {
        context.packageManager.resolveActivity(intent, 0)?.activityInfo
    }.getOrNull() ?: return null
    return AppEntry(packageName = info.packageName, activityName = info.name, cachedLabel = label)
}
