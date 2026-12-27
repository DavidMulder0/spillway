package com.spillway.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spillway.model.HslColor
import com.spillway.model.ToneColor
import com.spillway.model.WidgetFont
import com.spillway.model.toneForColorArgb
import com.spillway.ui.theme.toComposeFontFamily
import kotlin.math.roundToInt

private val HueSpectrumColors = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000)
)

private val CuratedAccentPresets = listOf(
    0xFFFFB4AB.toInt(),
    0xFFFFD180.toInt(),
    0xFF80CBC4.toInt(),
    0xFF90CAF9.toInt(),
    0xFFCE93D8.toInt()
)

private enum class ColorSheetTarget(val sheetTitle: String) {
    BASE("Custom text color"),
    ICON("Icon color"),
    TITLE("Title & label color"),
    NOTIF_TEXT("Notification text color")
}

private val QuickTonePresets = listOf(
    0xFFFFFFFF.toInt(),
    0xFF111111.toInt()
)

@Composable
internal fun TextColorSection(
    textColor: ToneColor,
    customTextColor: HslColor?,
    iconColorOverride: HslColor?,
    titleColorOverride: HslColor?,
    notifTextColorOverride: HslColor?,
    showIconColorOverride: Boolean,
    dropShadow: Boolean = true,
    font: WidgetFont = WidgetFont.DEFAULT,
    onTextColorChange: (ToneColor) -> Unit,
    onCustomTextColorChange: (HslColor?) -> Unit,
    onIconColorOverrideChange: (HslColor?) -> Unit,
    onTitleColorOverrideChange: (HslColor?) -> Unit,
    onNotifTextColorOverrideChange: (HslColor?) -> Unit,
    modifier: Modifier = Modifier
) {
    val materialYouPrimary = MaterialTheme.colorScheme.primary
    val materialYouSecondary = MaterialTheme.colorScheme.secondary
    val materialYouTertiary = MaterialTheme.colorScheme.tertiary
    val themePresets = remember(materialYouPrimary, materialYouSecondary, materialYouTertiary) {
        listOf(
            materialYouPrimary.toArgb(),
            materialYouSecondary.toArgb(),
            materialYouTertiary.toArgb()
        )
    }

    var lastCustomColor by remember {
        mutableStateOf(customTextColor ?: HslColor.fromArgb(materialYouPrimary.toArgb()))
    }
    if (customTextColor != null && customTextColor != lastCustomColor) {
        lastCustomColor = customTextColor
    }
    val activeOverrideCount = remember(
        showIconColorOverride,
        iconColorOverride,
        titleColorOverride,
        notifTextColorOverride
    ) {
        listOfNotNull(
            iconColorOverride.takeIf { showIconColorOverride },
            titleColorOverride,
            notifTextColorOverride
        ).size
    }
    var activeSheetTarget by remember { mutableStateOf<ColorSheetTarget?>(null) }
    var expandOverrides by remember { mutableStateOf(activeOverrideCount > 0) }

    val customTextColorArgb = customTextColor?.toArgb()
    val baseArgb = customTextColorArgb
        ?: if (textColor == ToneColor.WHITE) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()
    val baseHsl = remember(customTextColor, textColor) {
        customTextColor ?: HslColor.fromArgb(baseArgb)
    }
    val baseTone = remember(baseArgb) { toneForColorArgb(baseArgb) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Colors",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )

        // Balanced 3-way selector with live color dot previews
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextColorModeButton(
                    label = "White",
                    selected = customTextColor == null && textColor == ToneColor.WHITE,
                    onClick = { onTextColorChange(ToneColor.WHITE) },
                    modifier = Modifier.weight(1f),
                    swatch = {
                        ColorDot(
                            color = Color.White,
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                        )
                    }
                )
                TextColorModeButton(
                    label = "Black",
                    selected = customTextColor == null && textColor == ToneColor.BLACK,
                    onClick = { onTextColorChange(ToneColor.BLACK) },
                    modifier = Modifier.weight(1f),
                    swatch = {
                        ColorDot(
                            color = Color(0xFF111111),
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        )
                    }
                )
                TextColorModeButton(
                    label = "Custom",
                    selected = customTextColor != null,
                    onClick = {
                        if (customTextColor == null) {
                            onCustomTextColorChange(lastCustomColor)
                        }
                        activeSheetTarget = ColorSheetTarget.BASE
                    },
                    modifier = Modifier.weight(1f),
                    swatch = {
                        if (customTextColorArgb != null) {
                            ColorDot(
                                color = Color(customTextColorArgb),
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Brush.sweepGradient(HueSpectrumColors))
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                        shape = CircleShape
                                    )
                            )
                        }
                    },
                    trailing = if (customTextColorArgb != null) {
                        {
                            EditPencilIcon(
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    } else {
                        null
                    }
                )
            }
        }

        // Progressive disclosure row for power-user per-element color overrides
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    if (expandOverrides) {
                        onIconColorOverrideChange(null)
                        onTitleColorOverrideChange(null)
                        onNotifTextColorOverrideChange(null)
                        expandOverrides = false
                    } else {
                        expandOverrides = true
                    }
                }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Customize individually",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
                if (activeOverrideCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "$activeOverrideCount custom",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = if (expandOverrides) "Reset" else "Edit",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        AnimatedVisibility(visible = expandOverrides) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showIconColorOverride) {
                    ColorOverrideRow(
                        label = "Icons",
                        overrideColor = iconColorOverride,
                        baseArgb = baseArgb,
                        onClick = { activeSheetTarget = ColorSheetTarget.ICON }
                    )
                }
                ColorOverrideRow(
                    label = "Titles & labels",
                    overrideColor = titleColorOverride,
                    baseArgb = baseArgb,
                    onClick = { activeSheetTarget = ColorSheetTarget.TITLE }
                )
                ColorOverrideRow(
                    label = "Notification text",
                    overrideColor = notifTextColorOverride,
                    baseArgb = baseArgb,
                    onClick = { activeSheetTarget = ColorSheetTarget.NOTIF_TEXT }
                )
            }
        }
    }

    val target = activeSheetTarget
    if (target != null) {
        val initialColor = when (target) {
            ColorSheetTarget.BASE -> customTextColor ?: lastCustomColor
            ColorSheetTarget.ICON -> iconColorOverride ?: baseHsl
            ColorSheetTarget.TITLE -> titleColorOverride ?: baseHsl
            ColorSheetTarget.NOTIF_TEXT -> notifTextColorOverride ?: baseHsl
        }
        val onResetOverride: (() -> Unit)? = when (target) {
            ColorSheetTarget.BASE -> null
            ColorSheetTarget.ICON -> if (iconColorOverride != null) {
                {
                    onIconColorOverrideChange(null)
                    activeSheetTarget = null
                }
            } else null
            ColorSheetTarget.TITLE -> if (titleColorOverride != null) {
                {
                    onTitleColorOverrideChange(null)
                    activeSheetTarget = null
                }
            } else null
            ColorSheetTarget.NOTIF_TEXT -> if (notifTextColorOverride != null) {
                {
                    onNotifTextColorOverrideChange(null)
                    activeSheetTarget = null
                }
            } else null
        }
        val effectiveTitleArgb = titleColorOverride?.toArgb() ?: baseArgb
        val effectiveNotifArgb = notifTextColorOverride?.toArgb() ?: baseArgb

        CustomTextColorSheet(
            title = target.sheetTitle,
            color = initialColor,
            previewTitleArgb = if (target == ColorSheetTarget.TITLE) initialColor.toArgb() else if (target == ColorSheetTarget.BASE) initialColor.toArgb() else effectiveTitleArgb,
            previewNotifArgb = if (target == ColorSheetTarget.NOTIF_TEXT) initialColor.toArgb() else if (target == ColorSheetTarget.BASE) initialColor.toArgb() else effectiveNotifArgb,
            previewTone = if (target == ColorSheetTarget.BASE) toneForColorArgb(initialColor.toArgb()) else baseTone,
            dropShadow = dropShadow,
            font = font,
            tonePresets = QuickTonePresets,
            themePresets = themePresets,
            accentPresets = CuratedAccentPresets,
            onColorChange = { updated ->
                when (target) {
                    ColorSheetTarget.BASE -> {
                        lastCustomColor = updated
                        onCustomTextColorChange(updated)
                    }
                    ColorSheetTarget.ICON -> onIconColorOverrideChange(updated)
                    ColorSheetTarget.TITLE -> onTitleColorOverrideChange(updated)
                    ColorSheetTarget.NOTIF_TEXT -> onNotifTextColorOverrideChange(updated)
                }
            },
            onReset = onResetOverride,
            onDismiss = { activeSheetTarget = null }
        )
    }
}

@Composable
private fun ColorOverrideRow(
    label: String,
    overrideColor: HslColor?,
    baseArgb: Int,
    onClick: () -> Unit
) {
    val effectiveArgb = overrideColor?.toArgb() ?: baseArgb
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(effectiveArgb))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                        shape = CircleShape
                    )
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (overrideColor != null) formatHexColor(effectiveArgb) else "Default",
                    style = if (overrideColor != null) {
                        MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                    } else {
                        MaterialTheme.typography.labelSmall
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            EditPencilIcon(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomTextColorSheet(
    title: String,
    color: HslColor,
    previewTitleArgb: Int,
    previewNotifArgb: Int,
    previewTone: ToneColor,
    dropShadow: Boolean,
    font: WidgetFont,
    tonePresets: List<Int>,
    themePresets: List<Int>,
    accentPresets: List<Int>,
    onColorChange: (HslColor) -> Unit,
    onReset: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectiveTone = previewTone
    val titleColor = Color(previewTitleArgb)
    val notifColor = Color(previewNotifArgb)
    val previewFontFamily = font.toComposeFontFamily()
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
    val gradientColors = if (effectiveTone == ToneColor.WHITE) {
        listOf(Color(0xFF1D2636), Color(0xFF4B647D), Color(0xFFD8E0E8))
    } else {
        listOf(Color(0xFFD8E0E8), Color(0xFF4B647D), Color(0xFF1D2636))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onReset != null) {
                        TextButton(onClick = onReset) {
                            Text("Reset")
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Done")
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(colors = gradientColors))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Messages",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = titleColor,
                            fontFamily = previewFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            shadow = previewShadow
                        )
                    )
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = titleColor)) {
                                append("Alice")
                            }
                            withStyle(SpanStyle(color = notifColor)) {
                                append("  On my way — see you in 10 mins!")
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = notifColor,
                            fontFamily = previewFontFamily,
                            fontSize = 13.sp,
                            shadow = previewShadow
                        )
                    )
                }
            }

            CustomTextColorPicker(
                color = color,
                tonePresets = tonePresets,
                themePresets = themePresets,
                accentPresets = accentPresets,
                onColorChange = onColorChange
            )
        }
    }
}

@Composable
private fun TextColorModeButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    swatch: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        swatch()
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1
        )
        if (trailing != null) {
            Spacer(modifier = Modifier.width(5.dp))
            trailing()
        }
    }
}

@Composable
private fun EditPencilIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.82f)
            lineTo(w * 0.24f, h * 0.60f)
            lineTo(w * 0.68f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.32f)
            lineTo(w * 0.40f, h * 0.76f)
            close()
        }
        drawPath(path = path, color = color, style = stroke)
    }
}

@Composable
private fun ColorDot(
    color: Color,
    borderColor: Color
) {
    Box(
        modifier = Modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(color)
            .border(width = 1.dp, color = borderColor, shape = CircleShape)
    )
}

@Composable
private fun CustomTextColorPicker(
    color: HslColor,
    tonePresets: List<Int>,
    themePresets: List<Int>,
    accentPresets: List<Int>,
    onColorChange: (HslColor) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val currentArgb = color.toArgb()
    val effectiveTone = toneForColorArgb(currentArgb)
    var showHexDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active swatch preview + tappable hex code + auto shadow polarity hint
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(currentArgb))
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                        shape = CircleShape
                    )
                    .clickable { showHexDialog = true }
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatHexColor(currentArgb),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showHexDialog = true }
                        .padding(vertical = 1.dp)
                )
                Text(
                    text = if (effectiveTone == ToneColor.WHITE) {
                        "Light text · dark shadow"
                    } else {
                        "Dark text · light shadow"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { showHexDialog = true }
            ) {
                Text(
                    text = "Hex",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Preset swatches: white/black | wallpaper theme accents | curated legible colors
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            tonePresets.forEach { preset ->
                PresetSwatch(
                    argb = preset,
                    selected = (preset and 0xFFFFFF) == (currentArgb and 0xFFFFFF),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onColorChange(HslColor.fromArgb(preset))
                    }
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            themePresets.forEach { preset ->
                PresetSwatch(
                    argb = preset,
                    selected = (preset and 0xFFFFFF) == (currentArgb and 0xFFFFFF),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onColorChange(HslColor.fromArgb(preset))
                    }
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            accentPresets.forEach { preset ->
                PresetSwatch(
                    argb = preset,
                    selected = (preset and 0xFFFFFF) == (currentArgb and 0xFFFFFF),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onColorChange(HslColor.fromArgb(preset))
                    }
                )
            }
        }

        // Dynamic gradient HSL sliders
        val satGradient = remember(color.hue, color.lightness) {
            listOf(
                Color(color.copy(saturation = 0f).toArgb()),
                Color(color.copy(saturation = 1f).toArgb())
            )
        }
        val lightGradient = remember(color.hue, color.saturation) {
            listOf(
                Color(color.copy(lightness = 0f).toArgb()),
                Color(color.copy(lightness = 0.5f).toArgb()),
                Color(color.copy(lightness = 1f).toArgb())
            )
        }
        val thumbColor = Color(currentArgb)

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GradientColorSlider(
                label = "Hue",
                valueText = "${color.hue.roundToInt()}°",
                value = color.hue,
                valueRange = 0f..360f,
                trackColors = HueSpectrumColors,
                thumbColor = thumbColor,
                onValueChange = { newHue -> onColorChange(color.copy(hue = newHue)) }
            )
            GradientColorSlider(
                label = "Saturation",
                valueText = "${(color.saturation * 100f).roundToInt()}%",
                value = color.saturation,
                valueRange = 0f..1f,
                trackColors = satGradient,
                thumbColor = thumbColor,
                onValueChange = { newSat -> onColorChange(color.copy(saturation = newSat)) }
            )
            GradientColorSlider(
                label = "Lightness",
                valueText = "${(color.lightness * 100f).roundToInt()}%",
                value = color.lightness,
                valueRange = 0f..1f,
                trackColors = lightGradient,
                thumbColor = thumbColor,
                onValueChange = { newLight -> onColorChange(color.copy(lightness = newLight)) }
            )
        }
    }

    if (showHexDialog) {
        HexColorDialog(
            initialArgb = currentArgb,
            onApply = { argb ->
                onColorChange(HslColor.fromArgb(argb))
                showHexDialog = false
            },
            onDismiss = { showHexDialog = false }
        )
    }
}

@Composable
private fun PresetSwatch(
    argb: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ringColor = MaterialTheme.colorScheme.onSurface
    val subtleOutline = MaterialTheme.colorScheme.outlineVariant

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .border(width = 2.dp, color = ringColor, shape = CircleShape)
            )
        }
        Box(
            modifier = Modifier
                .size(if (selected) 22.dp else 26.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                    width = 1.dp,
                    color = if (selected) Color.Transparent else subtleOutline,
                    shape = CircleShape
                )
        )
    }
}

@Composable
private fun GradientColorSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    trackColors: List<Color>,
    thumbColor: Color,
    onValueChange: (Float) -> Unit
) {
    val density = LocalDensity.current
    val thumbRadiusPx = with(density) { 11.dp.toPx() }
    val trackHeightPx = with(density) { 16.dp.toPx() }
    val trackBorderColor = MaterialTheme.colorScheme.outlineVariant
    val thumbRingColor = if (toneForColorArgb(thumbColor.toArgb()) == ToneColor.WHITE) {
        Color(0xFF1A1A1A)
    } else {
        Color.White
    }

    var widthPx by remember { mutableFloatStateOf(0f) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    fun updateFromX(x: Float) {
        val usableWidth = (widthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)
        val newFraction = ((x - thumbRadiusPx) / usableWidth).coerceIn(0f, 1f)
        currentOnValueChange(valueRange.start + newFraction * span)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .onSizeChanged { widthPx = it.width.toFloat() }
                .semantics {
                    contentDescription = "$label slider"
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                        range = valueRange
                    )
                    setProgress { target ->
                        currentOnValueChange(target.coerceIn(valueRange.start, valueRange.endInclusive))
                        true
                    }
                }
                .pointerInput(valueRange) {
                    detectTapGestures { offset -> updateFromX(offset.x) }
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        updateFromX(change.position.x)
                    }
                }
        ) {
            val usableWidth = (size.width - thumbRadiusPx * 2f).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val trackTop = centerY - trackHeightPx / 2f
            val cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = trackColors,
                    startX = 0f,
                    endX = size.width
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackHeightPx),
                cornerRadius = cornerRadius
            )
            drawRoundRect(
                color = trackBorderColor.copy(alpha = 0.6f),
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackHeightPx),
                cornerRadius = cornerRadius,
                style = Stroke(width = 1.dp.toPx())
            )

            val thumbX = thumbRadiusPx + fraction * usableWidth
            val thumbCenter = Offset(thumbX, centerY)

            // Outer contrast ring + crisp inner ring around live color fill
            drawCircle(
                color = Color.Black.copy(alpha = 0.22f),
                radius = thumbRadiusPx + 1.5.dp.toPx(),
                center = thumbCenter + Offset(0f, 1.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadiusPx + 1.dp.toPx(),
                center = thumbCenter
            )
            drawCircle(
                color = thumbColor,
                radius = thumbRadiusPx - 1.5.dp.toPx(),
                center = thumbCenter
            )
            drawCircle(
                color = thumbRingColor.copy(alpha = 0.35f),
                radius = thumbRadiusPx - 1.5.dp.toPx(),
                center = thumbCenter,
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

@Composable
private fun HexColorDialog(
    initialArgb: Int,
    onApply: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialArgb) {
        mutableStateOf(formatHexColor(initialArgb).removePrefix("#"))
    }
    val parsedArgb = remember(text) { parseHexColor(text) }
    val isValid = parsedArgb != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter hex color") },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(parsedArgb ?: initialArgb))
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            shape = CircleShape
                        )
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw ->
                        val cleaned = raw.removePrefix("#")
                            .filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                            .take(6)
                            .uppercase()
                        text = cleaned
                    },
                    prefix = { Text("#") },
                    singleLine = true,
                    isError = !isValid && text.isNotEmpty(),
                    supportingText = if (!isValid && text.isNotEmpty()) {
                        { Text("Use 3 or 6 hex digits") }
                    } else {
                        null
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (parsedArgb != null) onApply(parsedArgb)
                        }
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            TextButton(
                enabled = isValid,
                onClick = { if (parsedArgb != null) onApply(parsedArgb) }
            ) {
                Text("Apply")
            }
        }
    )
}

internal fun formatHexColor(argb: Int): String =
    "#%06X".format(argb and 0xFFFFFF)

internal fun parseHexColor(input: String): Int? {
    val clean = input.trim().removePrefix("#")
    val expanded = when (clean.length) {
        3 -> buildString(6) {
            clean.forEach { ch ->
                append(ch)
                append(ch)
            }
        }
        6 -> clean
        else -> return null
    }
    val rgb = expanded.toIntOrNull(16) ?: return null
    return (0xFF shl 24) or rgb
}
