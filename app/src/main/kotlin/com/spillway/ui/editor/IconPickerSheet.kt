package com.spillway.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.spillway.data.IconAliasStore
import com.spillway.data.IconPackInfo
import com.spillway.data.IconPackRepository
import com.spillway.model.AppEntry
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconPickerSheet(
    app: AppEntry,
    installedIconPacks: List<IconPackInfo>,
    globalIconStyle: IconStyle,
    onPick: (IconOverride?) -> Unit,
    onDismiss: () -> Unit
) {
    IconPickerSheet(
        title = app.cachedLabel,
        currentOverride = app.iconOverride,
        installedIconPacks = installedIconPacks,
        globalIconStyle = globalIconStyle,
        defaultButtonLabel = "Default",
        isFolderPicker = false,
        aliasKey = IconAliasStore.appKey(app.packageName),
        appLabel = app.cachedLabel,
        packageName = app.packageName,
        onPick = onPick,
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconPickerSheet(
    title: String,
    currentOverride: IconOverride?,
    installedIconPacks: List<IconPackInfo>,
    globalIconStyle: IconStyle,
    defaultButtonLabel: String = "Default",
    isFolderPicker: Boolean = false,
    aliasKey: String? = null,
    appLabel: String? = null,
    packageName: String? = null,
    onPick: (IconOverride?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val aliasStore = remember(context) { IconAliasStore(context) }
    var selectedPack by remember {
        mutableStateOf(
            (globalIconStyle as? IconStyle.IconPack)?.packageName
                ?: currentOverride?.packPackage
                ?: installedIconPacks.firstOrNull()?.packageName
        )
    }
    var query by remember { mutableStateOf("") }

    val loadedPack by produceState(
        initialValue = emptyList<String>() to emptyList<String>(),
        selectedPack,
        isFolderPicker,
        aliasKey,
        appLabel,
        packageName
    ) {
        val pack = selectedPack
        value = if (pack == null) {
            emptyList<String>() to emptyList()
        } else {
            withContext(Dispatchers.IO) {
                val all = IconPackRepository.listPackDrawables(context, pack)
                val recorded = aliasKey?.let { aliasStore.getRecordedDrawables(it) }.orEmpty()
                val suggested = if (isFolderPicker) {
                    val folderSuggested = IconPackRepository.listPackFolderSuggestions(context, pack)
                    val fromHistory = IconAliasStore.suggestDrawables(
                        availableDrawables = all,
                        recordedNames = recorded,
                        maxResults = 12
                    )
                    (fromHistory + folderSuggested).distinct().take(24)
                } else {
                    val candidates = buildList {
                        currentOverride?.drawableName?.let { add(it) }
                        addAll(recorded)
                    }
                    IconAliasStore.suggestDrawables(
                        availableDrawables = all,
                        recordedNames = candidates,
                        appLabel = appLabel,
                        packageName = packageName,
                        maxResults = 24
                    )
                }
                val orderedAll = if (!isFolderPicker) {
                    all
                } else {
                    val suggestedSet = suggested.toHashSet()
                    suggested + all.filterNot { it in suggestedSet }
                }
                suggested to orderedAll
            }
        }
    }
    val suggestedNames = loadedPack.first
    val drawableNames = loadedPack.second
    val filtered = remember(drawableNames, query) {
        if (query.isBlank()) drawableNames
        else drawableNames.filter { it.contains(query.trim(), ignoreCase = true) }
    }

    val handlePick: (IconOverride?) -> Unit = { ovr ->
        if (ovr != null && !aliasKey.isNullOrBlank()) {
            aliasStore.recordPick(aliasKey, ovr.drawableName)
        }
        onPick(ovr)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .padding(horizontal = 16.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isFolderPicker) {
                        "Folder icons appear first. Choose any icon from an icon pack."
                    } else {
                        "Choose an icon from an icon pack"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                OutlinedButton(onClick = { handlePick(null) }) { Text(defaultButtonLabel) }
            }

            if (installedIconPacks.isEmpty()) {
                Text("No icon packs installed.", modifier = Modifier.padding(vertical = 24.dp))
                return@Column
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(installedIconPacks, key = { it.packageName }) { pack ->
                    FilterChip(
                        selected = pack.packageName == selectedPack,
                        onClick = { selectedPack = pack.packageName },
                        label = { Text(pack.label) }
                    )
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("Search icons") },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )

            val pack = selectedPack
            if (pack != null && query.isBlank() && suggestedNames.isNotEmpty() && !isFolderPicker) {
                Text(
                    text = "Suggested",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    items(suggestedNames, key = { "sug:$it" }) { name ->
                        PackIconCell(pack, name) { handlePick(IconOverride(pack, name)) }
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(64.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (pack != null) {
                    items(filtered, key = { it }) { name ->
                        PackIconCell(pack, name) { handlePick(IconOverride(pack, name)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackIconCell(pack: String, name: String, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, pack, name) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                IconPackRepository.loadDrawableByName(context, pack, name)
                    ?.toBitmap(128, 128, Bitmap.Config.ARGB_8888)
                    ?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier.size(64.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let { Image(bitmap = it, contentDescription = name, modifier = Modifier.size(48.dp)) }
    }
}
