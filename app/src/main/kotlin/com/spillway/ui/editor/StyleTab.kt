package com.spillway.ui.editor

import android.content.Context
import android.content.Intent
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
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
import com.spillway.data.IconPackRepository
import com.spillway.model.AppEntry
import com.spillway.model.AppLabelVisibility
import com.spillway.model.HslColor
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.SystemIconShape
import com.spillway.model.ToneColor
import com.spillway.model.toneForColorArgb
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetFont
import com.spillway.model.WidgetPadding
import com.spillway.model.WidgetSize
import com.spillway.ui.components.AppIconImage
import com.spillway.ui.theme.toComposeFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.round

@Composable
internal fun StyleTab(
    textColor: ToneColor,
    customTextColor: HslColor?,
    iconColorOverride: HslColor?,
    titleColorOverride: HslColor?,
    notifTextColorOverride: HslColor?,
    dropShadow: Boolean,
    background: WidgetBackground,
    size: WidgetSize,
    padding: WidgetPadding,
    alignment: WidgetAlignment,
    appLabelVisibility: AppLabelVisibility,
    font: WidgetFont,
    iconStyle: IconStyle,
    installedIconPacks: List<IconPackInfo>,
    configuredApps: List<AppEntry> = emptyList(),
    onTextColorChange: (ToneColor) -> Unit,
    onCustomTextColorChange: (HslColor?) -> Unit,
    onIconColorOverrideChange: (HslColor?) -> Unit,
    onTitleColorOverrideChange: (HslColor?) -> Unit,
    onNotifTextColorOverrideChange: (HslColor?) -> Unit,
    onDropShadowChange: (Boolean) -> Unit,
    onBackgroundChange: (WidgetBackground) -> Unit,
    onSizeChange: (WidgetSize) -> Unit,
    onPaddingChange: (WidgetPadding) -> Unit,
    onAlignmentChange: (WidgetAlignment) -> Unit,
    onFontChange: (WidgetFont) -> Unit,
    onIconStyleChange: (IconStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val allSizes = remember { WidgetSize.entries }
    var showFontSheet by remember { mutableStateOf(false) }
    var showPaddingSheet by remember { mutableStateOf(false) }
    var showIconStyleSheet by remember { mutableStateOf(false) }
    var showShapeSheet by remember { mutableStateOf(false) }
    val spillwayPreviewApp = remember(context) {
        resolveSpillwayPreviewApp(context)
    }
    val uniqueConfiguredApps = remember(configuredApps) {
        configuredApps.distinctBy { it.uniqueKey }
    }
    val previewApps = remember(context, uniqueConfiguredApps) {
        resolveIconStylePreviewApps(context, uniqueConfiguredApps, maxCount = 5)
    }
    val activePackCoverage by produceState<Int?>(
        initialValue = null,
        iconStyle,
        uniqueConfiguredApps
    ) {
        if (iconStyle !is IconStyle.IconPack || uniqueConfiguredApps.isEmpty()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                IconPackRepository.countCoveredApps(
                    context = context,
                    packPackage = iconStyle.packageName,
                    apps = uniqueConfiguredApps
                )
            }.getOrNull()
        }
    }
    val customTextColorArgb = customTextColor?.toArgb()
    val effectiveBaseArgb = customTextColorArgb
        ?: if (textColor == ToneColor.WHITE) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()
    val effectiveIconColorArgb = iconColorOverride?.toArgb() ?: customTextColorArgb
    val effectiveTitleColorArgb = titleColorOverride?.toArgb() ?: effectiveBaseArgb
    val effectiveNotifTextColorArgb = notifTextColorOverride?.toArgb() ?: effectiveBaseArgb
    val effectiveTone = customTextColorArgb?.let(::toneForColorArgb) ?: textColor
    val showIconColorOverride = when (iconStyle) {
        is IconStyle.Monochrome -> iconStyle.tint == MonochromeTint.MATCH_TEXT
        is IconStyle.IconPack -> iconStyle.tintToTextColor
        is IconStyle.System, is IconStyle.None -> false
    }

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
                customTextColor = customTextColorArgb,
                iconCustomColor = effectiveIconColorArgb,
                titleColorArgb = effectiveTitleColorArgb,
                notifTextColorArgb = effectiveNotifTextColorArgb,
                dropShadow = dropShadow,
                background = background,
                size = size,
                padding = padding,
                alignment = alignment,
                appLabelVisibility = appLabelVisibility,
                font = font,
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

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showPaddingSheet = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Padding",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = padding.normalized().displaySummary(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Change",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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
                val activePackLabel = if (iconStyle is IconStyle.IconPack) {
                    installedIconPacks.firstOrNull { it.packageName == iconStyle.packageName }?.label
                } else {
                    null
                }
                val isPackUnavailable = iconStyle is IconStyle.IconPack && activePackLabel == null
                val activeTitle = when (iconStyle) {
                    is IconStyle.System -> "System"
                    is IconStyle.Monochrome -> "Monochrome"
                    is IconStyle.IconPack -> activePackLabel ?: "Unavailable pack"
                    is IconStyle.None -> "None"
                }
                val activeSubtitle = when (iconStyle) {
                    is IconStyle.System -> if (iconStyle.shape == SystemIconShape.DEFAULT) {
                        "Adaptive colors"
                    } else {
                        "Adaptive colors · ${iconStyle.shape.displayLabel}"
                    }
                    is IconStyle.Monochrome -> "Themed glyphs · ${iconStyle.tint.displayLabel}"
                    is IconStyle.IconPack -> when {
                        isPackUnavailable -> "Falling back to system icons"
                        uniqueConfiguredApps.isEmpty() -> "Installed icon pack"
                        activePackCoverage == null -> "Checking coverage…"
                        else -> "Covers $activePackCoverage/${uniqueConfiguredApps.size} apps"
                    }
                    is IconStyle.None -> "Labels only"
                }

                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Icons",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showIconStyleSheet = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeTitle,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isPackUnavailable) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = activeSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isPackUnavailable) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Change",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            IconStylePreviewStrip(
                                previewApps = previewApps,
                                iconStyle = iconStyle,
                                textColor = textColor,
                                customTextColor = effectiveIconColorArgb
                            )
                        }
                    }

                    if (iconStyle is IconStyle.System) {
                        ShapeSelectorRow(
                            shapeLabel = iconStyle.shape.displayLabel,
                            previewApp = spillwayPreviewApp,
                            iconStyle = iconStyle,
                            textColor = textColor,
                            customTextColor = effectiveIconColorArgb,
                            onClick = { showShapeSheet = true }
                        )
                    }

                    if (iconStyle is IconStyle.IconPack) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Tint to text color",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Shifts grayscale & colored icons toward text color",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = iconStyle.tintToTextColor,
                                onCheckedChange = {
                                    onIconStyleChange(iconStyle.copy(tintToTextColor = it))
                                }
                            )
                        }
                    }

                    if (iconStyle is IconStyle.Monochrome) {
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
                        ShapeSelectorRow(
                            shapeLabel = iconStyle.shape.displayLabel,
                            previewApp = spillwayPreviewApp,
                            iconStyle = iconStyle,
                            textColor = textColor,
                            customTextColor = effectiveIconColorArgb,
                            onClick = { showShapeSheet = true }
                        )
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

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showFontSheet = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Font",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = font.displayLabel,
                                    fontFamily = font.toComposeFontFamily(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Change",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    TextColorSection(
                        textColor = textColor,
                        customTextColor = customTextColor,
                        iconColorOverride = iconColorOverride,
                        titleColorOverride = titleColorOverride,
                        notifTextColorOverride = notifTextColorOverride,
                        showIconColorOverride = showIconColorOverride,
                        dropShadow = dropShadow,
                        font = font,
                        onTextColorChange = onTextColorChange,
                        onCustomTextColorChange = onCustomTextColorChange,
                        onIconColorOverrideChange = onIconColorOverrideChange,
                        onTitleColorOverrideChange = onTitleColorOverrideChange,
                        onNotifTextColorOverrideChange = onNotifTextColorOverrideChange
                    )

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
                                    effectiveTone == ToneColor.WHITE -> "Black shadow"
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

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showFontSheet) {
        FontPickerSheet(
            currentFont = font,
            onSelect = onFontChange,
            onDismiss = { showFontSheet = false }
        )
    }

    if (showPaddingSheet) {
        PaddingPickerSheet(
            padding = padding,
            onChange = onPaddingChange,
            onDismiss = { showPaddingSheet = false }
        )
    }

    if (showIconStyleSheet) {
        IconStylePickerSheet(
            currentIconStyle = iconStyle,
            installedIconPacks = installedIconPacks,
            previewApps = previewApps,
            configuredApps = uniqueConfiguredApps,
            textColor = textColor,
            customTextColor = effectiveIconColorArgb,
            onSelect = onIconStyleChange,
            onDismiss = { showIconStyleSheet = false }
        )
    }

    if (showShapeSheet) {
        when (iconStyle) {
            is IconStyle.System -> {
                SystemIconShapePickerSheet(
                    currentShape = iconStyle.shape,
                    previewApp = spillwayPreviewApp,
                    textColor = textColor,
                    customTextColor = effectiveIconColorArgb,
                    onSelect = { shape -> onIconStyleChange(iconStyle.copy(shape = shape)) },
                    onDismiss = { showShapeSheet = false }
                )
            }
            is IconStyle.Monochrome -> {
                MonochromeIconShapePickerSheet(
                    currentStyle = iconStyle,
                    previewApp = spillwayPreviewApp,
                    textColor = textColor,
                    customTextColor = effectiveIconColorArgb,
                    onSelect = { shape -> onIconStyleChange(iconStyle.copy(shape = shape)) },
                    onDismiss = { showShapeSheet = false }
                )
            }
            else -> {
                showShapeSheet = false
            }
        }
    }
}

@Composable
private fun ShapeSelectorRow(
    shapeLabel: String,
    previewApp: AppEntry?,
    iconStyle: IconStyle,
    textColor: ToneColor,
    customTextColor: Int?,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (previewApp != null) {
                        AppIconImage(
                            entry = previewApp,
                            size = 36.dp,
                            iconStyle = iconStyle,
                            textColor = textColor,
                            customTextColor = customTextColor,
                            ignoreOverride = true
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Shape",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = shapeLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "Change",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun WidgetLegibilityPreview(
    textColor: ToneColor,
    customTextColor: Int?,
    iconCustomColor: Int?,
    titleColorArgb: Int,
    notifTextColorArgb: Int,
    dropShadow: Boolean,
    background: WidgetBackground,
    size: WidgetSize,
    padding: WidgetPadding,
    alignment: WidgetAlignment,
    appLabelVisibility: AppLabelVisibility,
    font: WidgetFont,
    iconStyle: IconStyle
) {
    val previewFontFamily = font.toComposeFontFamily()
    val isRightAligned = alignment == WidgetAlignment.RIGHT
    val hideIcons = iconStyle is IconStyle.None
    val showAppLabel = hideIcons || appLabelVisibility == AppLabelVisibility.NO_NOTIFICATIONS
    val previewTextAlign = if (isRightAligned) TextAlign.End else TextAlign.Start
    val effectiveTone = customTextColor?.let(::toneForColorArgb) ?: textColor
    val titleColor = Color(titleColorArgb)
    val notifTextColor = Color(notifTextColorArgb)
    val previewShadow = if (dropShadow) {
        val shColor = if (effectiveTone == ToneColor.WHITE) {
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
        WidgetBackground.TRANSLUCENT -> if (effectiveTone == ToneColor.WHITE) {
            Color(0x99000000)
        } else {
            Color(0x99FFFFFF)
        }
        WidgetBackground.OPAQUE -> if (effectiveTone == ToneColor.WHITE) {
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

    val darkOnLeft = (effectiveTone == ToneColor.WHITE) != isRightAligned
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
        val normalizedPadding = padding.normalized()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (background == WidgetBackground.TRANSPARENT) 0.dp else 20.dp))
                .background(widgetBgColor)
                .padding(
                    start = normalizedPadding.leftDp.dp,
                    top = (normalizedPadding.topDp + size.rowVerticalPaddingDp).dp,
                    end = normalizedPadding.rightDp.dp,
                    bottom = (normalizedPadding.bottomDp + size.rowVerticalPaddingDp).dp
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
                                textColor = textColor,
                                customTextColor = iconCustomColor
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
                            color = titleColor,
                            fontFamily = previewFontFamily,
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
                                textColor = textColor,
                                customTextColor = iconCustomColor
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
                                textColor = textColor,
                                customTextColor = iconCustomColor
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
                                color = titleColor,
                                fontFamily = previewFontFamily,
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
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = titleColor)) {
                                append("Alice")
                            }
                            withStyle(SpanStyle(color = notifTextColor)) {
                                append("  On my way — see you in 10 mins!")
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = previewNotifIndent,
                        style = TextStyle(
                            color = notifTextColor,
                            fontFamily = previewFontFamily,
                            fontSize = size.notifSp.sp,
                            shadow = previewShadow,
                            textAlign = previewTextAlign
                        )
                    )
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = titleColor)) {
                                append("Team Chat")
                            }
                            withStyle(SpanStyle(color = notifTextColor)) {
                                append("  Android 17 build is ready to install")
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = previewNotifIndent,
                        style = TextStyle(
                            color = notifTextColor,
                            fontFamily = previewFontFamily,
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
                                textColor = textColor,
                                customTextColor = iconCustomColor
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
