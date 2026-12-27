package com.spillway.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spillway.data.IconPackInfo
import com.spillway.data.IconPackRepository
import com.spillway.model.AppEntry
import com.spillway.model.IconStyle
import com.spillway.model.ToneColor
import com.spillway.ui.components.AppIconImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IconStylePickerSheet(
    currentIconStyle: IconStyle,
    installedIconPacks: List<IconPackInfo>,
    previewApps: List<AppEntry>,
    configuredApps: List<AppEntry>,
    textColor: ToneColor,
    customTextColor: Int?,
    onSelect: (IconStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    val showSearch = installedIconPacks.size >= 4
    val normalizedQuery = searchQuery.trim().lowercase()

    val uniqueConfiguredApps = remember(configuredApps) {
        configuredApps.distinctBy { it.uniqueKey }
    }

    val coverageByPack by produceState<Map<String, IconPackRepository.PackCoverage>>(
        initialValue = emptyMap(),
        installedIconPacks,
        uniqueConfiguredApps
    ) {
        if (installedIconPacks.isEmpty() || uniqueConfiguredApps.isEmpty()) {
            value = emptyMap()
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            buildMap {
                for (pack in installedIconPacks) {
                    val coverage = runCatching {
                        IconPackRepository.resolvePackCoverage(context, pack.packageName, uniqueConfiguredApps)
                    }.getOrDefault(IconPackRepository.PackCoverage(0, 0))
                    put(pack.packageName, coverage)
                }
            }
        }
    }

    val builtInOptions = remember(currentIconStyle, normalizedQuery) {
        val systemStyle = if (currentIconStyle is IconStyle.System) {
            currentIconStyle
        } else {
            IconStyle.System()
        }
        val monoStyle = if (currentIconStyle is IconStyle.Monochrome) {
            currentIconStyle
        } else {
            IconStyle.Monochrome()
        }
        val all = listOf(
            BuiltInOption(
                title = "System",
                subtitle = if (systemStyle.shape.ordinal == 0) {
                    "Adaptive colors"
                } else {
                    "Adaptive colors · ${systemStyle.shape.displayLabel}"
                },
                style = systemStyle,
                selected = currentIconStyle is IconStyle.System
            ),
            BuiltInOption(
                title = "Monochrome",
                subtitle = "Themed glyphs · ${monoStyle.tint.displayLabel}",
                style = monoStyle,
                selected = currentIconStyle is IconStyle.Monochrome
            ),
            BuiltInOption(
                title = "None",
                subtitle = "Labels only",
                style = IconStyle.None,
                selected = currentIconStyle is IconStyle.None
            )
        )
        if (normalizedQuery.isEmpty()) {
            all
        } else {
            all.filter {
                it.title.lowercase().contains(normalizedQuery) ||
                    it.subtitle.lowercase().contains(normalizedQuery)
            }
        }
    }

    val filteredAndSortedPacks = remember(installedIconPacks, coverageByPack, normalizedQuery) {
        val filtered = if (normalizedQuery.isEmpty()) {
            installedIconPacks
        } else {
            installedIconPacks.filter {
                it.label.lowercase().contains(normalizedQuery) ||
                    it.packageName.lowercase().contains(normalizedQuery)
            }
        }
        if (coverageByPack.isEmpty()) {
            filtered
        } else {
            filtered.sortedWith(
                compareByDescending<IconPackInfo> { coverageByPack[it.packageName]?.coveredByPack ?: -1 }
                    .thenByDescending { coverageByPack[it.packageName]?.coveredBySavedFallback ?: -1 }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Icon Style",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                text = "Previewed with your apps",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search icon packs…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(builtInOptions, key = { "builtin:${it.title}" }) { option ->
                    IconStyleOptionCard(
                        title = option.title,
                        subtitle = option.subtitle,
                        isSelected = option.selected,
                        previewApps = previewApps,
                        iconStyle = option.style,
                        textColor = textColor,
                        customTextColor = customTextColor,
                        onClick = {
                            onSelect(option.style)
                            onDismiss()
                        }
                    )
                }

                if (installedIconPacks.isNotEmpty() && (builtInOptions.isNotEmpty() || filteredAndSortedPacks.isNotEmpty())) {
                    item(key = "section:packs") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Installed icon packs",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }

                items(filteredAndSortedPacks, key = { "pack:${it.packageName}" }) { pack ->
                    val coverage = coverageByPack[pack.packageName]
                    val subtitle = when {
                        uniqueConfiguredApps.isEmpty() -> "Installed icon pack"
                        coverage == null -> "Checking coverage…"
                        coverage.coveredBySavedFallback > 0 ->
                            "Covers ${coverage.coveredByPack}/${uniqueConfiguredApps.size} apps · +${coverage.coveredBySavedFallback} via saved icons"
                        else -> "Covers ${coverage.coveredByPack}/${uniqueConfiguredApps.size} apps"
                    }
                    val isSelected = currentIconStyle is IconStyle.IconPack &&
                        currentIconStyle.packageName == pack.packageName
                    val preserveTint = (currentIconStyle as? IconStyle.IconPack)?.tintToTextColor ?: false
                    val packStyle = IconStyle.IconPack(
                        packageName = pack.packageName,
                        tintToTextColor = preserveTint
                    )
                    IconStyleOptionCard(
                        title = pack.label,
                        subtitle = subtitle,
                        isSelected = isSelected,
                        previewApps = previewApps,
                        iconStyle = packStyle,
                        textColor = textColor,
                        customTextColor = customTextColor,
                        onClick = {
                            onSelect(packStyle)
                            onDismiss()
                        }
                    )
                }

                if (builtInOptions.isEmpty() && filteredAndSortedPacks.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = "No icon styles match \"$searchQuery\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp)
                        )
                    }
                }

                item(key = "footer:play_store") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(onClick = { openIconPackStoreSearch(context) }) {
                            Text("Get more icon packs")
                        }
                    }
                }
            }
        }
    }
}

private data class BuiltInOption(
    val title: String,
    val subtitle: String,
    val style: IconStyle,
    val selected: Boolean
)

@Composable
private fun IconStyleOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    previewApps: List<AppEntry>,
    iconStyle: IconStyle,
    textColor: ToneColor,
    customTextColor: Int?,
    onClick: () -> Unit
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSelected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            IconStylePreviewStrip(
                previewApps = previewApps,
                iconStyle = iconStyle,
                textColor = textColor,
                customTextColor = customTextColor
            )
        }
    }
}

@Composable
internal fun IconStylePreviewStrip(
    previewApps: List<AppEntry>,
    iconStyle: IconStyle,
    textColor: ToneColor,
    customTextColor: Int?,
    modifier: Modifier = Modifier
) {
    if (iconStyle is IconStyle.None) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val labels = previewApps.take(4).map { it.cachedLabel.ifBlank { "App" } }
                .ifEmpty { listOf("Messages", "Phone", "Camera") }
            labels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        previewApps.take(5).forEach { app ->
            AppIconImage(
                entry = app,
                size = 38.dp,
                iconStyle = iconStyle,
                textColor = textColor,
                customTextColor = customTextColor,
                ignoreOverride = true
            )
        }
        if (previewApps.isEmpty()) {
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "Add apps to your widget to preview icons",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

internal fun resolveIconStylePreviewApps(
    context: Context,
    configuredApps: List<AppEntry>,
    maxCount: Int = 5
): List<AppEntry> {
    val result = ArrayList<AppEntry>(maxCount)
    val seen = HashSet<String>()

    for (app in configuredApps) {
        if (result.size >= maxCount) break
        if (seen.add(app.packageName)) {
            result.add(app)
        }
    }

    if (result.size >= maxCount) return result

    val fallbackIntents = listOf(
        Intent(Intent.ACTION_DIAL) to "Phone",
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING) to "Messages",
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER) to "Browser",
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS) to "Maps",
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY) to "Gallery",
        context.packageManager.getLaunchIntentForPackage("com.whatsapp") to "WhatsApp",
        Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE) to "Camera"
    )

    for ((intent, fallbackLabel) in fallbackIntents) {
        if (result.size >= maxCount) break
        if (intent == null) continue
        val info = runCatching {
            context.packageManager.resolveActivity(intent, 0)?.activityInfo
        }.getOrNull() ?: continue
        if (!seen.add(info.packageName)) continue
        val label = runCatching {
            info.loadLabel(context.packageManager).toString().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: fallbackLabel
        result.add(
            AppEntry(
                packageName = info.packageName,
                activityName = info.name,
                cachedLabel = label
            )
        )
    }

    return result
}

private fun openIconPackStoreSearch(context: Context) {
    val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=icon+pack&c=apps"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val opened = runCatching {
        context.startActivity(marketIntent)
        true
    }.getOrDefault(false)
    if (!opened) {
        runCatching {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/search?q=icon+pack&c=apps")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(webIntent)
        }
    }
}
