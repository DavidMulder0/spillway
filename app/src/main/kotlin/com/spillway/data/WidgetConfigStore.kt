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

    @Synchronized
    fun listOrphanedConfigs(
        activeWidgetIds: Set<Int>,
        includeEmpty: Boolean = false
    ): List<WidgetConfig> {
        return listSavedWidgetIds()
            .filter { it !in activeWidgetIds }
            .mapNotNull { id ->
                val cfg = load(id)
                if (includeEmpty || cfg.groups.isNotEmpty() || cfg.totalAppCount > 0) cfg else null
            }
    }

    /**
     * Collects all active widget configs (in sorted ID order) followed by any saved (orphaned)
     * configs, avoiding duplicate IDs and excluding demo widgets by default.
     */
    @Synchronized
    fun collectExportableConfigs(
        activeWidgetIds: Collection<Int>,
        includeEmptyOrphans: Boolean = false,
        includeDemo: Boolean = false
    ): List<WidgetConfig> {
        val activeSet = activeWidgetIds.toSortedSet()
        val activeConfigs = activeSet.map { load(it) }
        val orphanConfigs = listOrphanedConfigs(activeSet, includeEmpty = includeEmptyOrphans)
        return (activeConfigs + orphanConfigs).filter { includeDemo || !it.isDemo }
    }

    /**
     * Saves each imported widget config as a new saved (orphaned) entry using a fresh ID that
     * never collides with [existingActiveIds] or already-saved configs.
     */
    @Synchronized
    fun importConfigs(
        imported: List<WidgetConfig>,
        existingActiveIds: Set<Int>,
        transform: (WidgetConfig) -> WidgetConfig = { it }
    ): List<WidgetConfig> {
        if (imported.isEmpty()) return emptyList()
        val occupiedIds = HashSet<Int>(existingActiveIds.size + listSavedWidgetIds().size)
        occupiedIds += existingActiveIds
        occupiedIds += listSavedWidgetIds()

        var nextId = maxOf(occupiedIds.maxOrNull() ?: 0, IMPORTED_ID_START - 1) + 1
        val saved = ArrayList<WidgetConfig>(imported.size)
        for (raw in imported) {
            while (nextId in occupiedIds) {
                nextId++
            }
            val normalized = transform(raw).copy(appWidgetId = nextId)
            save(normalized)
            occupiedIds += nextId
            saved += normalized
            nextId++
        }
        return saved
    }

    @Synchronized
    fun claimConfig(
        sourceWidgetId: Int,
        targetWidgetId: Int,
        deleteSource: Boolean = true,
        transform: (WidgetConfig) -> WidgetConfig = { it }
    ): WidgetConfig? {
        if (!exists(sourceWidgetId)) return null
        val claimed = transform(load(sourceWidgetId)).copy(appWidgetId = targetWidgetId)
        save(claimed)
        if (deleteSource && sourceWidgetId != targetWidgetId) {
            delete(sourceWidgetId)
        }
        return claimed
    }

    @Synchronized
    fun remapWidgetIds(
        oldWidgetIds: IntArray,
        newWidgetIds: IntArray,
        transform: (WidgetConfig) -> WidgetConfig = { it }
    ): List<Int> {
        val count = minOf(oldWidgetIds.size, newWidgetIds.size)
        if (count == 0) return emptyList()

        // Snapshot all source configs first so overlapping IDs (e.g., [1, 2] -> [2, 3]) never clobber each other.
        val staged = mutableListOf<Pair<Int, WidgetConfig>>()
        val targetSet = HashSet<Int>(count)
        for (i in 0 until count) {
            val oldId = oldWidgetIds[i]
            val newId = newWidgetIds[i]
            if (exists(oldId)) {
                staged += newId to transform(load(oldId)).copy(appWidgetId = newId)
                targetSet += newId
            }
        }
        if (staged.isEmpty()) return emptyList()

        for ((newId, config) in staged) {
            save(config)
        }
        for (i in 0 until count) {
            val oldId = oldWidgetIds[i]
            if (oldId !in targetSet) {
                delete(oldId)
            }
        }
        return staged.map { it.first }
    }

    companion object {
        internal const val IMPORTED_ID_START = 10_000
        private val configCache = ConcurrentHashMap<String, WidgetConfig>()

        internal fun clearCache() {
            configCache.clear()
        }
    }
}
