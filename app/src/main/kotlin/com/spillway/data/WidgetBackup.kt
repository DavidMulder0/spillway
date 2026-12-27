package com.spillway.data

import com.spillway.model.WidgetConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
data class WidgetBackup(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = 0L,
    val widgets: List<WidgetConfig> = emptyList(),
    val hiddenApps: HiddenAppsState? = null
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object WidgetBackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun encode(
        widgets: List<WidgetConfig>,
        exportedAtEpochMs: Long = System.currentTimeMillis(),
        hiddenApps: HiddenAppsState? = null
    ): String {
        val backup = WidgetBackup(
            schemaVersion = WidgetBackup.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = exportedAtEpochMs,
            widgets = widgets,
            hiddenApps = hiddenApps
        )
        return json.encodeToString(backup)
    }

    fun decode(rawJson: String): Result<WidgetBackup> = runCatching {
        val element = json.parseToJsonElement(rawJson)
        val obj = element as? JsonObject
            ?: throw IllegalArgumentException("Backup file must be a JSON object.")
        if ("widgets" !in obj) {
            throw IllegalArgumentException("Not a valid Spillway backup file (missing 'widgets').")
        }
        val backup = json.decodeFromJsonElement<WidgetBackup>(obj)
        if (backup.schemaVersion < 1 || backup.schemaVersion > WidgetBackup.CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Unsupported backup version: ${backup.schemaVersion}."
            )
        }
        backup
    }
}
