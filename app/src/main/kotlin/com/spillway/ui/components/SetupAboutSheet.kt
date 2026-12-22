package com.spillway.ui.components

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spillway.ui.xiaomi.XiaomiSetupCard
import com.spillway.widget.DemoWidgetProvider

@Composable
fun SetupWarningBanner(
    hasNotifAccess: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (!hasNotifAccess) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (!hasNotifAccess) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val message = if (!hasNotifAccess) {
        "Notification access required — tap to set up"
    } else {
        "Battery setup recommended — tap to review"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Fix",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupAboutSheet(
    onDismiss: () -> Unit,
    onDemoModeChanged: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var versionTapCount by remember { mutableIntStateOf(0) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Setup & About",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            XiaomiSetupCard()
            PrivacyStatementCard()
            AppVersionFooter(
                onClick = {
                    val nextCount = versionTapCount + 1
                    if (nextCount >= 7) {
                        versionTapCount = 0
                        val nextUnlocked = !DemoWidgetProvider.isDemoModeUnlocked(context)
                        DemoWidgetProvider.setDemoModeUnlocked(context, nextUnlocked)
                        onDemoModeChanged?.invoke(nextUnlocked)
                        val msg = if (nextUnlocked) "Demo controls enabled" else "Demo controls hidden"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        versionTapCount = nextCount
                    }
                }
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun InfoCircleIcon(modifier: Modifier = Modifier) {
    val strokeColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.size(22.dp)) {
        val strokeWidth = 1.6.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(
            color = strokeColor,
            radius = (size.minDimension / 2f) - strokeWidth,
            center = Offset(cx, cy),
            style = Stroke(width = strokeWidth)
        )
        drawCircle(
            color = strokeColor,
            radius = 1.1.dp.toPx(),
            center = Offset(cx, cy - 4.2.dp.toPx())
        )
        drawLine(
            color = strokeColor,
            start = Offset(cx, cy - 1.2.dp.toPx()),
            end = Offset(cx, cy + 4.8.dp.toPx()),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}
