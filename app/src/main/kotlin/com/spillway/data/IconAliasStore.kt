package com.spillway.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Global Spillway store remembering which icon drawable names the user picked for each app
 * (or folder name) across widgets and icon packs.
 *
 * Used for:
 * 1. Auto-matching an uncovered app's saved drawable name inside a newly selected icon pack.
 * 2. Surfacing "Suggested" drawables at the top of [com.spillway.ui.editor.IconPickerSheet].
 */
class IconAliasStore(
    private val file: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "icon_aliases.json"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Volatile
    private var loaded: IconAliasData? = null

    private fun loadLocked(): IconAliasData {
        loaded?.let { return it }
        val decoded = if (!file.isFile) {
            IconAliasData()
        } else {
            runCatching {
                json.decodeFromString<IconAliasData>(file.readText())
            }.getOrElse { IconAliasData() }
        }
        loaded = decoded
        return decoded
    }

    private fun saveLocked(data: IconAliasData) {
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(data))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        loaded = data
        versionCounter.incrementAndGet()
    }

    @Synchronized
    fun recordPick(key: String, drawableName: String) {
        val cleanKey = key.trim()
        val cleanDrawable = drawableName.trim()
        if (cleanKey.isEmpty() || cleanDrawable.isEmpty()) return

        val current = loadLocked()
        val existing = current.aliasesByKey[cleanKey].orEmpty()
        val updatedList = buildList {
            add(cleanDrawable)
            for (name in existing) {
                if (!name.equals(cleanDrawable, ignoreCase = true) && size < MAX_ALIASES_PER_KEY) {
                    add(name)
                }
            }
        }
        if (updatedList == existing) return

        val updatedMap = LinkedHashMap(current.aliasesByKey)
        updatedMap[cleanKey] = updatedList
        saveLocked(current.copy(aliasesByKey = updatedMap))
    }

    @Synchronized
    fun getRecordedDrawables(key: String): List<String> =
        loadLocked().aliasesByKey[key.trim()].orEmpty()

    @Synchronized
    fun clear() {
        saveLocked(IconAliasData())
    }

    companion object {
        const val MAX_ALIASES_PER_KEY = 10

        private val versionCounter = AtomicLong(0L)

        fun version(): Long = versionCounter.get()

        fun appKey(packageName: String): String = packageName.trim().lowercase(Locale.ROOT)

        fun folderKey(groupName: String): String {
            val normalized = groupName.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9]+"""), "_")
                .trim('_')
            return "folder:$normalized"
        }

        private val VARIANT_SUFFIX_REGEX = Regex(
            """_(alt|alternative|v\d+|\d+|round|rounded|circle|square|dark|light|mono|monochrome|white|black|outline|filled|color|colour|old|new|beta)$"""
        )

        private val GENERIC_PACKAGE_TOKENS = setOf(
            "com", "org", "net", "io", "app", "apps", "android", "google", "mobile",
            "client", "official", "free", "pro", "plus", "lite", "beta", "alpha",
            "release", "debug", "main", "launcher", "activity", "www", "de", "nl", "uk", "co"
        )

        /**
         * Strips common trailing icon variant suffixes (`_alt`, `_2`, `_round`, etc.)
         * so e.g. `signal_alt` can match `signal` or `signal_v2` across packs.
         */
        fun normalizeBaseName(drawableName: String): String {
            var current = drawableName.trim().lowercase(Locale.ROOT)
            var changed = true
            while (changed && current.isNotEmpty()) {
                val next = current.replace(VARIANT_SUFFIX_REGEX, "")
                changed = next != current && next.length >= 2
                if (changed) current = next
            }
            return current
        }

        /**
         * Finds the best drawable in [availableDrawables] matching any name in [candidateNames]
         * (priority order). Checks exact case-insensitive match first, then normalized base name.
         */
        fun findBestDrawableMatch(
            candidateNames: List<String>,
            availableDrawables: Set<String>
        ): String? {
            if (candidateNames.isEmpty() || availableDrawables.isEmpty()) return null

            val exactLower = HashMap<String, String>(availableDrawables.size)
            val baseLower = HashMap<String, MutableList<String>>(availableDrawables.size)
            for (name in availableDrawables) {
                val lower = name.lowercase(Locale.ROOT)
                exactLower.putIfAbsent(lower, name)
                val base = normalizeBaseName(lower)
                baseLower.getOrPut(base) { ArrayList(2) }.add(name)
            }

            // 1. Exact case-insensitive match in candidate priority order
            for (candidate in candidateNames) {
                exactLower[candidate.trim().lowercase(Locale.ROOT)]?.let { return it }
            }

            // 2. Normalized base-name match in candidate priority order
            for (candidate in candidateNames) {
                val base = normalizeBaseName(candidate)
                if (base.length < 2) continue
                val matches = baseLower[base] ?: continue
                return matches.minWithOrNull(compareBy<String> { it.length }.thenBy { it })
            }

            return null
        }

        /**
         * Produces ranked suggestions from [availableDrawables] for [com.spillway.ui.editor.IconPickerSheet]:
         * 1. Exact matches to [recordedNames] (recency order)
         * 2. Normalized base-name matches to [recordedNames]
         * 3. Token matches from [appLabel] and [packageName]
         */
        fun suggestDrawables(
            availableDrawables: Collection<String>,
            recordedNames: List<String>,
            appLabel: String? = null,
            packageName: String? = null,
            maxResults: Int = 24
        ): List<String> {
            if (availableDrawables.isEmpty() || maxResults <= 0) return emptyList()

            val result = LinkedHashSet<String>(maxResults)
            val lowerList = availableDrawables.map { it to it.lowercase(Locale.ROOT) }
            val exactLower = HashMap<String, String>(lowerList.size)
            val baseMap = HashMap<String, MutableList<String>>(lowerList.size)

            for ((orig, lower) in lowerList) {
                exactLower.putIfAbsent(lower, orig)
                baseMap.getOrPut(normalizeBaseName(lower)) { ArrayList(2) }.add(orig)
            }

            // 1. Exact recorded matches
            for (recorded in recordedNames) {
                if (result.size >= maxResults) return result.toList()
                exactLower[recorded.trim().lowercase(Locale.ROOT)]?.let { result.add(it) }
            }

            // 2. Normalized base-name recorded matches
            for (recorded in recordedNames) {
                if (result.size >= maxResults) return result.toList()
                val base = normalizeBaseName(recorded)
                if (base.length < 2) continue
                val matches = baseMap[base].orEmpty()
                    .sortedWith(compareBy<String> { it.length }.thenBy { it })
                for (match in matches) {
                    if (result.size >= maxResults) return result.toList()
                    result.add(match)
                }
            }

            // 3. Token matches from app label / package name
            val tokens = extractSearchTokens(appLabel, packageName)
            if (tokens.isNotEmpty() && result.size < maxResults) {
                val scored = ArrayList<Pair<String, Int>>()
                for ((orig, lower) in lowerList) {
                    if (orig in result) continue
                    val score = scoreDrawableForTokens(lower, tokens)
                    if (score > 0) scored.add(orig to score)
                }
                scored.sortWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length }.thenBy { it.first })
                for ((orig, _) in scored) {
                    if (result.size >= maxResults) break
                    result.add(orig)
                }
            }

            return result.toList()
        }

        private fun extractSearchTokens(appLabel: String?, packageName: String?): List<String> {
            val tokens = LinkedHashSet<String>()
            if (!appLabel.isNullOrBlank()) {
                val compact = appLabel.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9]"""), "")
                if (compact.length >= 3 && compact !in GENERIC_PACKAGE_TOKENS) {
                    tokens.add(compact)
                }
                appLabel.lowercase(Locale.ROOT)
                    .split(Regex("""[^a-z0-9]+"""))
                    .filter { it.length >= 3 && it !in GENERIC_PACKAGE_TOKENS }
                    .forEach { tokens.add(it) }
            }
            if (!packageName.isNullOrBlank()) {
                packageName.lowercase(Locale.ROOT)
                    .split(Regex("""[^a-z0-9]+"""))
                    .filter { it.length >= 3 && it !in GENERIC_PACKAGE_TOKENS }
                    .forEach { tokens.add(it) }
            }
            return tokens.toList()
        }

        private fun scoreDrawableForTokens(lowerDrawable: String, tokens: List<String>): Int {
            val drawableBase = normalizeBaseName(lowerDrawable)
            var best = 0
            for (token in tokens) {
                val score = when {
                    lowerDrawable == token -> 100
                    drawableBase == token -> 90
                    lowerDrawable.startsWith("${token}_") -> 75
                    lowerDrawable.contains("_${token}_") || lowerDrawable.endsWith("_$token") -> 65
                    lowerDrawable.startsWith(token) -> 55
                    lowerDrawable.contains(token) -> 35
                    else -> 0
                }
                if (score > best) best = score
            }
            return best
        }
    }
}

@Serializable
private data class IconAliasData(
    val aliasesByKey: Map<String, List<String>> = emptyMap()
)
