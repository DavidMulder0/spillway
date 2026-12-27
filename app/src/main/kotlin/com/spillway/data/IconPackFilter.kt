package com.spillway.data

import java.util.Calendar

/**
 * Parsed representation of an ADW / Nova / Lawnchair icon pack's `appfilter.xml`.
 * Implemented with pure Kotlin so it is fast, tolerant of real-world malformed XML,
 * and unit-testable on the JVM without Android framework stubs.
 */
data class IconPackFilter(
    val componentMap: Map<String, String> = emptyMap(),
    val packageFallbackMap: Map<String, String> = emptyMap(),
    val calendarMap: Map<String, String> = emptyMap(),
    val iconBacks: List<String> = emptyList(),
    val iconMask: String? = null,
    val iconUpon: String? = null,
    val iconScale: Float = 1f,
    val allDrawableNames: Set<String> = emptySet(),
    val folderCategoryDrawables: List<String> = emptyList()
) {
    /**
     * Resolves the best drawable resource name for a given app component.
     * Order: exact calendar -> exact component -> package fallback.
     */
    fun resolveDrawableName(
        packageName: String,
        activityName: String,
        dayOfMonth: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
    ): String? {
        val exactKey = normalizeComponentKey(packageName, activityName)

        val calendarPrefix = calendarMap[exactKey]
        if (!calendarPrefix.isNullOrEmpty()) {
            val safeDay = dayOfMonth.coerceIn(1, 31)
            return "$calendarPrefix$safeDay"
        }

        componentMap[exactKey]?.let { return it }

        packageFallbackMap[packageName]?.let { return it }

        return null
    }

    /**
     * Resolves the best default folder drawable name from this icon pack using
     * common icon pack naming conventions and `drawable.xml` folder categories.
     */
    fun resolveDefaultFolderDrawable(): String? =
        resolveDefaultFolderDrawable(folderCategoryDrawables, allDrawableNames)

    fun resolveDefaultSearchDrawable(): String? =
        resolveDefaultSearchDrawable(allDrawableNames)

    fun resolveDefaultAppsDrawable(): String? =
        resolveDefaultAppsDrawable(allDrawableNames)

    val hasMaskingAssets: Boolean
        get() = iconBacks.isNotEmpty() || iconMask != null || iconUpon != null

    companion object {
        private val COMMENT_REGEX = Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL))
        private val TAG_REGEX = Regex(
            """<(item|calendar|iconback|iconmask|iconupon|scale)\b([^>]*)""",
            RegexOption.IGNORE_CASE
        )
        private val ATTR_REGEX = Regex("""([a-zA-Z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
        private val COMPONENT_INFO_REGEX = Regex("""^ComponentInfo\{([^/}]+)/([^}]+)\}$""")

        val PREFERRED_FOLDER_NAMES = listOf(
            "folder",
            "ic_folder",
            "folder_default",
            "folder_generic",
            "folder_home",
            "folder_blank",
            "folder_empty",
            "directory",
            "ic_folder_default"
        )

        val PREFERRED_SEARCH_NAMES = listOf(
            "ic_search",
            "search",
            "ic_menu_search",
            "search_icon",
            "find",
            "magnifier",
            "google_search",
            "ic_action_search"
        )

        val PREFERRED_APPS_NAMES = listOf(
            "all_apps",
            "ic_all_apps",
            "ic_allapps",
            "allapps",
            "app_drawer",
            "ic_app_drawer",
            "apps",
            "ic_apps",
            "drawer",
            "ic_drawer",
            "grid",
            "launcher_apps"
        )

        private val EXCLUDED_SEARCH_TERMS = listOf(
            "voice", "mic", "lens", "visual", "image", "music", "song", "job", "flight", "hotel", "bar", "widget"
        )

        private val EXCLUDED_APPS_TERMS = listOf(
            "store", "market", "backup", "lock", "hide", "vault", "settings", "manager", "info", "clone"
        )

        fun resolveDefaultSearchDrawable(allDrawables: Set<String>): String? =
            resolvePreferredDrawable(
                allDrawables = allDrawables,
                preferredNames = PREFERRED_SEARCH_NAMES,
                prefixes = listOf("search_", "ic_search_"),
                excludedTerms = EXCLUDED_SEARCH_TERMS
            )

        fun resolveDefaultAppsDrawable(allDrawables: Set<String>): String? =
            resolvePreferredDrawable(
                allDrawables = allDrawables,
                preferredNames = PREFERRED_APPS_NAMES,
                prefixes = listOf("all_apps_", "ic_all_apps_", "app_drawer_", "ic_apps_"),
                excludedTerms = EXCLUDED_APPS_TERMS
            )

        private fun resolvePreferredDrawable(
            allDrawables: Set<String>,
            preferredNames: List<String>,
            prefixes: List<String>,
            excludedTerms: List<String>
        ): String? {
            if (allDrawables.isEmpty()) return null
            val lowerMap = HashMap<String, String>(allDrawables.size)
            for (name in allDrawables) lowerMap.putIfAbsent(name.lowercase(), name)

            for (preferred in preferredNames) {
                lowerMap[preferred]?.let { return it }
            }

            return allDrawables
                .filter { name ->
                    val lower = name.lowercase()
                    prefixes.any { lower.startsWith(it) } &&
                        excludedTerms.none { term -> lower.contains(term) }
                }
                .minWithOrNull(compareBy<String> { it.length }.thenBy { it })
        }

        private val EXCLUDED_APP_FOLDER_TERMS = listOf(
            "sync", "player", "music", "audio", "widget", "lock", "vault", "hide", "secret", "shortcut"
        )

        /**
         * Pure-JVM helper to pick the cleanest generic folder icon from an icon pack.
         * Order: exact preferred name -> drawable.xml folder category -> prefix match (`folder_`, `ic_folder_`).
         */
        fun resolveDefaultFolderDrawable(
            folderCategoryDrawables: List<String>,
            allDrawables: Set<String>
        ): String? {
            if (folderCategoryDrawables.isEmpty() && allDrawables.isEmpty()) return null

            val combinedLower = HashMap<String, String>(allDrawables.size + folderCategoryDrawables.size)
            for (name in allDrawables) combinedLower.putIfAbsent(name.lowercase(), name)
            for (name in folderCategoryDrawables) combinedLower.putIfAbsent(name.lowercase(), name)

            for (preferred in PREFERRED_FOLDER_NAMES) {
                combinedLower[preferred]?.let { return it }
            }

            if (folderCategoryDrawables.isNotEmpty()) {
                val bestFromCategory = folderCategoryDrawables
                    .filter { name ->
                        val lower = name.lowercase()
                        EXCLUDED_APP_FOLDER_TERMS.none { term -> lower.contains(term) }
                    }
                    .minByOrNull { it.length }
                    ?: folderCategoryDrawables.first()
                return bestFromCategory
            }

            val prefixMatch = allDrawables
                .filter { name ->
                    val lower = name.lowercase()
                    (lower.startsWith("folder_") || lower.startsWith("ic_folder_")) &&
                        EXCLUDED_APP_FOLDER_TERMS.none { term -> lower.contains(term) }
                }
                .minWithOrNull(compareBy<String> { it.length }.thenBy { it })

            return prefixMatch
        }

        /**
         * Parses `drawable.xml` content to discover all drawables (including generic folder icons
         * not mapped in `appfilter.xml`) and those listed under a "Folder(s)" category.
         */
        fun parseDrawableXml(xmlContent: String): Pair<Set<String>, List<String>> {
            if (xmlContent.isBlank()) return emptySet<String>() to emptyList()
            val stripped = COMMENT_REGEX.replace(xmlContent, "")
            val drawables = sortedSetOf<String>()
            val folderDrawables = LinkedHashSet<String>()
            val tagRegex = Regex("""<(category|item)\b([^>]*)""", RegexOption.IGNORE_CASE)
            var inFolderCategory = false

            for (tagMatch in tagRegex.findAll(stripped)) {
                val tagName = tagMatch.groupValues[1].lowercase()
                val rawAttrs = tagMatch.groupValues[2]
                val attrs = mutableMapOf<String, String>()
                for (attrMatch in ATTR_REGEX.findAll(rawAttrs)) {
                    val key = attrMatch.groupValues[1].lowercase()
                    val value = attrMatch.groupValues[2].ifEmpty { attrMatch.groupValues[3] }.trim()
                    if (value.isNotEmpty()) attrs[key] = value
                }

                when (tagName) {
                    "category" -> {
                        val title = attrs["title"].orEmpty()
                        inFolderCategory = title.contains("folder", ignoreCase = true)
                    }

                    "item" -> {
                        val drawable = attrs["drawable"] ?: continue
                        drawables.add(drawable)
                        if (inFolderCategory) {
                            folderDrawables.add(drawable)
                        }
                    }
                }
            }
            return drawables to folderDrawables.toList()
        }

        fun normalizeComponentKey(packageName: String, activityName: String): String {
            val pkg = packageName.trim()
            val cls = activityName.trim()
            val fullCls = if (cls.startsWith('.')) "$pkg$cls" else cls
            return "ComponentInfo{$pkg/$fullCls}"
        }

        private fun normalizeRawComponent(raw: String): Pair<String, String>? {
            val trimmed = raw.trim()
            val match = COMPONENT_INFO_REGEX.matchEntire(trimmed) ?: return null
            val pkg = match.groupValues[1].trim()
            val cls = match.groupValues[2].trim()
            if (pkg.isEmpty() || cls.isEmpty()) return null
            val fullCls = if (cls.startsWith('.')) "$pkg$cls" else cls
            return "ComponentInfo{$pkg/$fullCls}" to pkg
        }

        fun parse(xmlContent: String): IconPackFilter {
            if (xmlContent.isBlank()) return IconPackFilter()

            val stripped = COMMENT_REGEX.replace(xmlContent, "")
            val componentMap = LinkedHashMap<String, String>()
            val packageFallbackMap = LinkedHashMap<String, String>()
            val calendarMap = LinkedHashMap<String, String>()
            val iconBacks = mutableListOf<String>()
            var iconMask: String? = null
            var iconUpon: String? = null
            var iconScale = 1f
            val allNames = sortedSetOf<String>()

            for (tagMatch in TAG_REGEX.findAll(stripped)) {
                val tagName = tagMatch.groupValues[1].lowercase()
                val rawAttrs = tagMatch.groupValues[2]

                val attrs = mutableMapOf<String, String>()
                for (attrMatch in ATTR_REGEX.findAll(rawAttrs)) {
                    val key = attrMatch.groupValues[1].lowercase()
                    val value = attrMatch.groupValues[2].ifEmpty { attrMatch.groupValues[3] }.trim()
                    if (value.isNotEmpty()) {
                        attrs[key] = value
                    }
                }

                when (tagName) {
                    "item" -> {
                        val rawComponent = attrs["component"] ?: continue
                        val drawable = attrs["drawable"] ?: continue
                        val (normalizedKey, pkg) = normalizeRawComponent(rawComponent) ?: continue
                        componentMap.putIfAbsent(normalizedKey, drawable)
                        allNames.add(drawable)
                        packageFallbackMap.putIfAbsent(pkg, drawable)
                    }

                    "calendar" -> {
                        val rawComponent = attrs["component"] ?: continue
                        val prefix = attrs["prefix"] ?: continue
                        val (normalizedKey, _) = normalizeRawComponent(rawComponent) ?: continue
                        calendarMap.putIfAbsent(normalizedKey, prefix)
                    }

                    "iconback" -> {
                        for ((key, value) in attrs) {
                            if (key.startsWith("img")) {
                                iconBacks += value
                            }
                        }
                    }

                    "iconmask" -> {
                        if (iconMask == null) {
                            iconMask = attrs["img1"] ?: attrs.values.firstOrNull()
                        }
                    }

                    "iconupon" -> {
                        if (iconUpon == null) {
                            iconUpon = attrs["img1"] ?: attrs.values.firstOrNull()
                        }
                    }

                    "scale" -> {
                        val parsed = attrs["factor"]?.toFloatOrNull()
                        if (parsed != null && parsed in 0.2f..2.0f) {
                            iconScale = parsed
                        }
                    }
                }
            }

            return IconPackFilter(
                componentMap = componentMap,
                packageFallbackMap = packageFallbackMap,
                calendarMap = calendarMap,
                iconBacks = iconBacks,
                iconMask = iconMask,
                iconUpon = iconUpon,
                iconScale = iconScale,
                allDrawableNames = allNames
            )
        }
    }
}
