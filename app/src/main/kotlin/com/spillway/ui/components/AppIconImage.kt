package com.spillway.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spillway.model.AppEntry
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import com.spillway.model.ToneColor
import com.spillway.widget.IconBadgeRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FolderIconImage(
    groupId: String,
    groupName: String,
    folderIconOverride: IconOverride?,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconStyle: IconStyle = IconStyle.System(),
    textColor: ToneColor = ToneColor.WHITE,
    customTextColor: Int? = null,
    ignoreOverride: Boolean = false
) {
    val context = LocalContext.current
    val imageBitmapState = produceState<ImageBitmap?>(
        initialValue = null,
        groupId,
        folderIconOverride,
        iconStyle,
        textColor,
        customTextColor,
        ignoreOverride
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                IconBadgeRenderer.getFolderIconBitmap(
                    context = context,
                    groupId = groupId,
                    folderIconOverride = folderIconOverride,
                    iconStyle = iconStyle,
                    textColor = textColor,
                    customTextColor = customTextColor,
                    ignoreOverride = ignoreOverride
                ).asImageBitmap()
            }.getOrNull()
        }
    }

    val bitmap = imageBitmapState.value
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = groupName,
            modifier = modifier.size(size)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = groupName.take(1).uppercase().ifEmpty { "F" },
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
fun AppIconImage(
    entry: AppEntry,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconStyle: IconStyle = IconStyle.System(),
    textColor: ToneColor = ToneColor.WHITE,
    customTextColor: Int? = null,
    ignoreOverride: Boolean = false
) {
    val context = LocalContext.current
    val imageBitmapState = produceState<ImageBitmap?>(
        initialValue = null,
        entry.uniqueKey,
        entry.iconOverride,
        iconStyle,
        textColor,
        customTextColor,
        ignoreOverride
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                IconBadgeRenderer.getAppIconBitmap(
                    context = context,
                    entry = entry,
                    iconStyle = iconStyle,
                    textColor = textColor,
                    customTextColor = customTextColor,
                    ignoreOverride = ignoreOverride
                ).asImageBitmap()
            }.getOrNull()
        }
    }

    val bitmap = imageBitmapState.value
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = entry.cachedLabel,
            modifier = modifier.size(size)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = entry.cachedLabel.take(1).uppercase(),
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}
