package com.spillway.data

import android.content.Context
import com.spillway.model.WidgetConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class WidgetConfigStore(
    private val storageDir: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "widgets"))

    private val dirKey: String = runCatching { storageDir.canonicalPath }
        .getOrDefault(storageDir.absolutePath)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    init {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
    }

    private fun fileFor(appWidgetId: Int): File =
        File(storageDir, "widget_${appWidgetId}.json")

    private fun cacheKey(appWidgetId: Int): String = "$dirKey:$appWidgetId"

    @Synchronized
    fun exists(appWidgetId: Int): Boolean =
        configCache.containsKey(cacheKey(appWidgetId)) || fileFor(appWidgetId).isFile

    @Synchronized
    fun load(appWidgetId: Int): WidgetConfig {
        val key = cacheKey(appWidgetId)
        configCache[key]?.let { return it }

        val file = fileFor(appWidgetId)
        if (!file.isFile) {
            return WidgetConfig(appWidgetId = appWidgetId)
        }
        return runCatching {
            val decoded = json.decodeFromString<WidgetConfig>(file.readText())
            decoded.copy(appWidgetId = appWidgetId).also { configCache[key] = it }
        }.getOrElse {
            WidgetConfig(appWidgetId = appWidgetId)
        }
    }

    @Synchronized
    fun save(config: WidgetConfig) {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val target = fileFor(config.appWidgetId)
        val tmp = File(storageDir, "widget_${config.appWidgetId}.json.tmp")
        tmp.writeText(json.encodeToString(config))
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
        configCache[cacheKey(config.appWidgetId)] = config
    }

    @Synchronized
    fun delete(appWidgetId: Int) {
        configCache.remove(cacheKey(appWidgetId))
        fileFor(appWidgetId).delete()
    }

    @Synchronized
    fun listSavedWidgetIds(): List<Int> {
        val files = storageDir.listFiles() ?: return emptyList()
        return files.mapNotNull { file ->
            val name = file.name
            if (name.startsWith("widget_") && name.endsWith(".json")) {
                name.removePrefix("widget_").removeSuffix(".json").toIntOrNull()
            } else {
                null
            }
        }.sorted()
    }

    companion object {
        private val configCache = ConcurrentHashMap<String, WidgetConfig>()

        internal fun clearCache() {
            configCache.clear()
        }
    }
}
