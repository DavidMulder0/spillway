package com.spillway.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spillway.model.WidgetPadding
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaddingPickerSheet(
    padding: WidgetPadding,
    onChange: (WidgetPadding) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = padding.normalized()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Padding",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(
                    onClick = { onChange(WidgetPadding.DEFAULT) },
                    enabled = current != WidgetPadding.DEFAULT
                ) {
                    Text("Reset")
                }
            }

            PaddingPreviewBox(padding = current)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PaddingSliderRow(
                    label = "Left",
                    valueDp = current.leftDp,
                    onValueChange = { onChange(current.copy(leftDp = it)) }
                )
                PaddingSliderRow(
                    label = "Top",
                    valueDp = current.topDp,
                    onValueChange = { onChange(current.copy(topDp = it)) }
                )
                PaddingSliderRow(
                    label = "Right",
                    valueDp = current.rightDp,
                    onValueChange = { onChange(current.copy(rightDp = it)) }
                )
                PaddingSliderRow(
                    label = "Bottom",
                    valueDp = current.bottomDp,
                    onValueChange = { onChange(current.copy(bottomDp = it)) }
                )
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Done")
            }
        }
    }
}

@Composable
private fun PaddingPreviewBox(padding: WidgetPadding) {
    val outerShape = RoundedCornerShape(16.dp)
    val innerShape = RoundedCornerShape(10.dp)
    val bandColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(outerShape)
            .background(bandColor)
            .border(width = 1.dp, color = borderColor, shape = outerShape)
    ) {
        // Content area reflecting actual dp padding inside the outer widget bounds
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = padding.leftDp.dp,
                    top = padding.topDp.dp,
                    end = padding.rightDp.dp,
                    bottom = padding.bottomDp.dp
                )
                .clip(innerShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    shape = innerShape
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PreviewPlaceholderRow(widthFraction = 0.52f)
                PreviewPlaceholderRow(widthFraction = 0.78f)
            }
        }

        // Side dp badges
        PaddingValueBadge(
            text = "${padding.topDp}",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp)
        )
        PaddingValueBadge(
            text = "${padding.bottomDp}",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
        )
        PaddingValueBadge(
            text = "${padding.leftDp}",
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 4.dp)
        )
        PaddingValueBadge(
            text = "${padding.rightDp}",
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp)
        )
    }
}

@Composable
private fun PreviewPlaceholderRow(widthFraction: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .height(8.dp)
                .fillMaxWidth(widthFraction)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
        )
    }
}

@Composable
private fun PaddingValueBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shadowElevation = 1.dp,
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun PaddingSliderRow(
    label: String,
    valueDp: Int,
    onValueChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "$valueDp",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = valueDp.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(WidgetPadding.MIN_DP, WidgetPadding.MAX_DP)
                if (next != valueDp) onValueChange(next)
            },
            valueRange = WidgetPadding.MIN_DP.toFloat()..WidgetPadding.MAX_DP.toFloat(),
            steps = WidgetPadding.MAX_DP - WidgetPadding.MIN_DP - 1,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
