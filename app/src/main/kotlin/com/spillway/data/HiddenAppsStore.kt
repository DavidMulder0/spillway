package com.spillway.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class HiddenAppsState(
    val hiddenKeys: Set<String> = emptySet(),
    val unhiddenKeys: Set<String> = emptySet()
) {
    /**
     * Resolves whether an app is hidden when combining user overrides with dynamic defaults
     * (icon packs, suspended apps). Explicit user Hide/Unhide always wins over defaults.
     */
    fun isEffectivelyHidden(uniqueKey: String, isAutoHidden: Boolean): Boolean = when {
        uniqueKey in hiddenKeys -> true
        uniqueKey in unhiddenKeys -> false
        else -> isAutoHidden
    }
}

/**
 * Global store for apps hidden from the Niagara-style App List overlay.
 * Persists atomically to `filesDir/hidden_apps.json`, keyed by `AppEntry.uniqueKey`
 * so main profile, Work Profile, and Xiaomi Dual Apps remain isolated.
 */
class HiddenAppsStore(
    private val file: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, FILE_NAME))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadState(): HiddenAppsState {
        if (!file.exists()) return HiddenAppsState()
        return runCatching {
            json.decodeFromString<HiddenAppsState>(file.readText())
        }.getOrDefault(HiddenAppsState())
    }

    fun load(): Set<String> = loadState().hiddenKeys

    fun saveState(state: HiddenAppsState) {
        file.parentFile?.mkdirs()
        val tempFile = File(file.parentFile, "${file.name}.tmp")
        val encoded = json.encodeToString(HiddenAppsState.serializer(), state)
        tempFile.writeText(encoded)
        if (!tempFile.renameTo(file)) {
            file.writeText(encoded)
            tempFile.delete()
        }
        sharedState.value = state
    }

    fun isHidden(uniqueKey: String): Boolean = uniqueKey in loadState().hiddenKeys

    fun hide(uniqueKey: String): HiddenAppsState {
        val current = loadState()
        val updated = current.copy(
            hiddenKeys = current.hiddenKeys + uniqueKey,
            unhiddenKeys = current.unhiddenKeys - uniqueKey
        )
        saveState(updated)
        return updated
    }

    fun unhide(uniqueKey: String): HiddenAppsState {
        val current = loadState()
        val updated = current.copy(
            hiddenKeys = current.hiddenKeys - uniqueKey,
            unhiddenKeys = current.unhiddenKeys + uniqueKey
        )
        saveState(updated)
        return updated
    }

    companion object {
        const val FILE_NAME = "hidden_apps.json"
        private val sharedState = MutableStateFlow(HiddenAppsState())
        val state: StateFlow<HiddenAppsState> = sharedState.asStateFlow()
    }
}
