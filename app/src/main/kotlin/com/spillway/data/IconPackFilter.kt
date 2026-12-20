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
    val allDrawableNames: Set<String> = emptySet()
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
