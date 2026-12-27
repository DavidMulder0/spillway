package com.spillway.ui.editor

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spillway.model.AppEntry
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.SystemIconShape
import com.spillway.model.ToneColor
import com.spillway.ui.components.AppIconImage

private data class ShapeOption<T>(
    val value: T,
    val label: String,
    val previewStyle: IconStyle
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SystemIconShapePickerSheet(
    currentShape: SystemIconShape,
    previewApp: AppEntry?,
    textColor: ToneColor,
    customTextColor: Int?,
    onSelect: (SystemIconShape) -> Unit,
    onDismiss: () -> Unit
) {
    ShapePickerSheetContent(
        options = SystemIconShape.entries.map { shape ->
            ShapeOption(
                value = shape,
                label = shape.displayLabel,
                previewStyle = IconStyle.System(shape = shape)
            )
        },
        selectedValue = currentShape,
        previewApp = previewApp,
        textColor = textColor,
        customTextColor = customTextColor,
        onSelect = { shape ->
            onSelect(shape)
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MonochromeIconShapePickerSheet(
    currentStyle: IconStyle.Monochrome,
    previewApp: AppEntry?,
    textColor: ToneColor,
    customTextColor: Int?,
    onSelect: (IconShape) -> Unit,
    onDismiss: () -> Unit
) {
    ShapePickerSheetContent(
        options = IconShape.entries.map { shape ->
            ShapeOption(
                value = shape,
                label = shape.displayLabel,
                previewStyle = currentStyle.copy(shape = shape)
            )
        },
        selectedValue = currentStyle.shape,
        previewApp = previewApp,
        textColor = textColor,
        customTextColor = customTextColor,
        onSelect = { shape ->
            onSelect(shape)
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ShapePickerSheetContent(
    options: List<ShapeOption<T>>,
    selectedValue: T,
    previewApp: AppEntry?,
    textColor: ToneColor,
    customTextColor: Int?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rows = options.chunked(4)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Shape",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { option ->
                            val isSelected = option.value == selectedValue
                            ShapeGridTile(
                                label = option.label,
                                isSelected = isSelected,
                                previewApp = previewApp,
                                iconStyle = option.previewStyle,
                                textColor = textColor,
                                customTextColor = customTextColor,
                                onClick = { onSelect(option.value) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapeGridTile(
    label: String,
    isSelected: Boolean,
    previewApp: AppEntry?,
    iconStyle: IconStyle,
    textColor: ToneColor,
    customTextColor: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = border,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center
            ) {
                if (previewApp != null) {
                    AppIconImage(
                        entry = previewApp,
                        size = 42.dp,
                        iconStyle = iconStyle,
                        textColor = textColor,
                        customTextColor = customTextColor,
                        ignoreOverride = true
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

internal fun resolveSpillwayPreviewApp(context: Context): AppEntry? {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    val info = runCatching {
        context.packageManager.resolveActivity(intent, 0)?.activityInfo
    }.getOrNull() ?: return null
    return AppEntry(
        packageName = info.packageName,
        activityName = info.name,
        cachedLabel = "Spillway"
    )
}
