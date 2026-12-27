package com.spillway.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AppLaunchStats(
    val count: Int = 0,
    val lastLaunchedMs: Long = 0L
)

@Serializable
private data class AppLaunchHistoryPayload(
    val stats: Map<String, AppLaunchStats> = emptyMap()
)

/**
 * Local launch counter and recency store used to boost smart-search tie-breaking
 * without requiring `PACKAGE_USAGE_STATS`.
 */
class AppLaunchHistoryStore(
    private val file: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, FILE_NAME))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): Map<String, AppLaunchStats> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            json.decodeFromString<AppLaunchHistoryPayload>(file.readText()).stats
        }.getOrDefault(emptyMap())
    }

    fun recordLaunch(uniqueKey: String, nowMs: Long = System.currentTimeMillis()) {
        val current = load().toMutableMap()
        val prev = current[uniqueKey]
        current[uniqueKey] = AppLaunchStats(
            count = (prev?.count ?: 0) + 1,
            lastLaunchedMs = nowMs
        )
        save(current)
    }

    private fun save(stats: Map<String, AppLaunchStats>) {
        file.parentFile?.mkdirs()
        val tempFile = File(file.parentFile, "${file.name}.tmp")
        val encoded = json.encodeToString(
            AppLaunchHistoryPayload.serializer(),
            AppLaunchHistoryPayload(stats)
        )
        tempFile.writeText(encoded)
        if (!tempFile.renameTo(file)) {
            file.writeText(encoded)
            tempFile.delete()
        }
    }

    companion object {
        const val FILE_NAME = "app_launch_history.json"
    }
}
