package com.spillway.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.spillway.model.ActionButtonMode
import com.spillway.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.text.Collator
import java.util.Locale

data class IconPackInfo(
    val packageName: String,
    val label: String
)

object IconPackRepository {

    private val ICON_PACK_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.dlto.atom.launcher.THEME",
        "com.teslacoilsw.launcher.THEME"
    )

    private val filterCache = object : LruCache<String, IconPackFilter>(4) {}

    private val collator: Collator
        get() = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }

    fun clearCache() {
        synchronized(filterCache) {
            filterCache.evictAll()
        }
    }

    fun clearCacheForPackage(packageName: String) {
        synchronized(filterCache) {
            filterCache.remove(packageName)
        }
    }

    suspend fun loadInstalledIconPacks(context: Context): List<IconPackInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.applicationContext.packageManager
            val seen = LinkedHashMap<String, IconPackInfo>()

            for (action in ICON_PACK_ACTIONS) {
                val intent = Intent(action)
                val resolved = runCatching {
                    pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                }.getOrDefault(emptyList())

                for (info in resolved) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg == context.packageName || seen.containsKey(pkg)) continue
                    val label = runCatching {
                        info.loadLabel(pm).toString().trim()
                    }.getOrNull()?.takeIf { it.isNotEmpty() } ?: pkg
                    seen[pkg] = IconPackInfo(packageName = pkg, label = label)
                }
            }

            val nameCollator = collator
            seen.values.sortedWith { a, b ->
                val cmp = nameCollator.compare(a.label, b.label)
                if (cmp != 0) cmp else a.packageName.compareTo(b.packageName)
            }
        }

    fun resolveIconPackLabel(context: Context, packageName: String): String? {
        val pm = context.packageManager
        return runCatching {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString().trim().takeIf { it.isNotEmpty() } ?: packageName
        }.getOrNull()
    }

    fun getPackFilter(context: Context, packPackage: String): IconPackFilter? {
        synchronized(filterCache) {
            filterCache.get(packPackage)?.let { return it }
        }

        val packResources = runCatching {
            context.packageManager.getResourcesForApplication(packPackage)
        }.getOrNull() ?: return null

        val parsedFilter = loadFilterFromResources(packResources, packPackage)
            ?: loadFilterFromAssets(packResources)
            ?: IconPackFilter()

        val (extraDrawables, folderCategoryDrawables) = loadDrawableXmlFromResources(packResources, packPackage)
            ?: loadDrawableXmlFromAssets(packResources)
            ?: (emptySet<String>() to emptyList())

        val parsed = if (extraDrawables.isEmpty() && folderCategoryDrawables.isEmpty()) {
            parsedFilter
        } else {
            val merged = sortedSetOf<String>().apply {
                addAll(parsedFilter.allDrawableNames)
                addAll(extraDrawables)
            }
            parsedFilter.copy(
                allDrawableNames = merged,
                folderCategoryDrawables = folderCategoryDrawables
            )
        }

        synchronized(filterCache) {
            filterCache.put(packPackage, parsed)
        }
        return parsed
    }

    fun loadDrawableForApp(
        context: Context,
        packPackage: String,
        entry: AppEntry,
        densityDpi: Int = context.resources.displayMetrics.densityDpi
    ): Drawable? {
        val packResources = runCatching {
            context.packageManager.getResourcesForApplication(packPackage)
        }.getOrNull() ?: return null

        val filter = getPackFilter(context, packPackage) ?: return null
        val drawableName = filter.resolveDrawableName(
            packageName = entry.packageName,
            activityName = entry.activityName
        ) ?: return null

        return loadPackDrawable(packResources, packPackage, drawableName, densityDpi)
    }

    fun loadPackDrawable(
        packResources: Resources,
        packPackage: String,
        drawableName: String,
        densityDpi: Int
    ): Drawable? {
        val resId = packResources.getIdentifier(drawableName, "drawable", packPackage)
        if (resId == 0) return null
        return runCatching {
            packResources.getDrawableForDensity(resId, densityDpi, null)
                ?: packResources.getDrawable(resId, null)
        }.getOrNull()
    }

    fun listPackDrawables(context: Context, packPackage: String): List<String> {
        val filter = getPackFilter(context, packPackage) ?: return emptyList()
        return filter.allDrawableNames.toList()
    }

    /**
     * Counts how many of [apps] have an explicit themed drawable in [packPackage].
     */
    fun countCoveredApps(
        context: Context,
        packPackage: String,
        apps: List<AppEntry>
    ): Int {
        if (apps.isEmpty()) return 0
        val filter = getPackFilter(context, packPackage) ?: return 0
        return apps.count { app ->
            filter.resolveDrawableName(
                packageName = app.packageName,
                activityName = app.activityName
            ) != null
        }
    }

    /**
     * Breakdown of how [packPackage] resolves icons for [apps]:
     * - [coveredByPack]: matched by `appfilter.xml` (or same-pack override)
     * - [coveredBySavedFallback]: uncovered by `appfilter.xml`, resolved via a matching drawable
     *   inside [packPackage] from saved override/alias names.
     */
    data class PackCoverage(
        val coveredByPack: Int,
        val coveredBySavedFallback: Int
    )

    fun resolvePackCoverage(
        context: Context,
        packPackage: String,
        apps: List<AppEntry>
    ): PackCoverage {
        if (apps.isEmpty()) return PackCoverage(0, 0)
        val filter = getPackFilter(context, packPackage) ?: return PackCoverage(0, 0)
        val aliasStore = IconAliasStore(context)
        var byPack = 0
        var byFallback = 0

        for (app in apps) {
            val ovr = app.iconOverride
            if (ovr != null && ovr.packPackage == packPackage) {
                byPack++
                continue
            }
            if (filter.resolveDrawableName(app.packageName, app.activityName) != null) {
                byPack++
                continue
            }
            val candidates = buildList {
                if (ovr != null) add(ovr.drawableName)
                addAll(aliasStore.getRecordedDrawables(IconAliasStore.appKey(app.packageName)))
            }
            val autoMatched = IconAliasStore.findBestDrawableMatch(candidates, filter.allDrawableNames)
            if (autoMatched != null) {
                byFallback++
            }
        }
        return PackCoverage(coveredByPack = byPack, coveredBySavedFallback = byFallback)
    }

    /**
     * Attempts to load a drawable from [packPackage] matching any candidate name in [candidateNames]
     * (exact case-insensitive match first, then normalized base name).
     */
    fun loadBestMatchingDrawable(
        context: Context,
        packPackage: String,
        candidateNames: List<String>,
        densityDpi: Int = context.resources.displayMetrics.densityDpi
    ): Drawable? {
        if (candidateNames.isEmpty()) return null
        val filter = getPackFilter(context, packPackage) ?: return null
        val matched = IconAliasStore.findBestDrawableMatch(candidateNames, filter.allDrawableNames)
            ?: return null
        return loadDrawableByName(context, packPackage, matched, densityDpi)
    }

    /**
     * Returns drawable names likely representing folders (from `drawable.xml` folder categories
     * plus common folder naming conventions) so the folder icon picker can surface them first.
     */
    fun listPackFolderSuggestions(context: Context, packPackage: String): List<String> {
        val filter = getPackFilter(context, packPackage) ?: return emptyList()
        val ordered = LinkedHashSet<String>()
        val lowerMap = HashMap<String, String>(filter.allDrawableNames.size)
        for (name in filter.allDrawableNames) lowerMap.putIfAbsent(name.lowercase(), name)
        for (preferred in IconPackFilter.PREFERRED_FOLDER_NAMES) {
            lowerMap[preferred]?.let { ordered.add(it) }
        }
        ordered.addAll(filter.folderCategoryDrawables)
        for (name in filter.allDrawableNames) {
            val lower = name.lowercase()
            if (lower == "folder" || lower.startsWith("folder_") || lower.startsWith("ic_folder")) {
                ordered.add(name)
            }
        }
        return ordered.toList()
    }

    fun loadDefaultFolderDrawable(
        context: Context,
        packPackage: String,
        densityDpi: Int = context.resources.displayMetrics.densityDpi
    ): Drawable? {
        val filter = getPackFilter(context, packPackage) ?: return null
        val drawableName = filter.resolveDefaultFolderDrawable() ?: return null
        return loadDrawableByName(context, packPackage, drawableName, densityDpi)
    }

    fun listPackActionSuggestions(
        context: Context,
        packPackage: String,
        mode: ActionButtonMode
    ): List<String> {
        val filter = getPackFilter(context, packPackage) ?: return emptyList()
        val preferred = when (mode) {
            ActionButtonMode.SEARCH -> IconPackFilter.PREFERRED_SEARCH_NAMES
            ActionButtonMode.APPS -> IconPackFilter.PREFERRED_APPS_NAMES
            ActionButtonMode.NONE -> return emptyList()
        }
        val prefixes = when (mode) {
            ActionButtonMode.SEARCH -> listOf("search", "ic_search", "find", "magnifier")
            ActionButtonMode.APPS -> listOf("all_apps", "ic_all_apps", "allapps", "app_drawer", "apps", "ic_apps", "drawer")
            ActionButtonMode.NONE -> emptyList()
        }
        val ordered = LinkedHashSet<String>()
        val lowerMap = HashMap<String, String>(filter.allDrawableNames.size)
        for (name in filter.allDrawableNames) lowerMap.putIfAbsent(name.lowercase(), name)
        for (name in preferred) {
            lowerMap[name]?.let { ordered.add(it) }
        }
        for (name in filter.allDrawableNames) {
            val lower = name.lowercase()
            if (prefixes.any { lower.startsWith(it) }) {
                ordered.add(name)
            }
        }
        return ordered.toList()
    }

    fun loadDefaultActionDrawable(
        context: Context,
        packPackage: String,
        mode: ActionButtonMode,
        densityDpi: Int = context.resources.displayMetrics.densityDpi
    ): Drawable? {
        val filter = getPackFilter(context, packPackage) ?: return null
        val drawableName = when (mode) {
            ActionButtonMode.SEARCH -> filter.resolveDefaultSearchDrawable()
            ActionButtonMode.APPS -> filter.resolveDefaultAppsDrawable()
            ActionButtonMode.NONE -> null
        } ?: return null
        return loadDrawableByName(context, packPackage, drawableName, densityDpi)
    }

    fun loadDrawableByName(
        context: Context,
        packPackage: String,
        drawableName: String,
        densityDpi: Int = context.resources.displayMetrics.densityDpi
    ): Drawable? {
        val res = runCatching {
            context.packageManager.getResourcesForApplication(packPackage)
        }.getOrNull() ?: return null
        return loadPackDrawable(res, packPackage, drawableName, densityDpi)
    }

    private fun loadFilterFromAssets(resources: Resources): IconPackFilter? {
        return runCatching {
            resources.assets.open("appfilter.xml").bufferedReader(Charsets.UTF_8).use { reader ->
                IconPackFilter.parse(reader.readText())
            }
        }.getOrNull()
    }

    private fun loadFilterFromResources(resources: Resources, packPackage: String): IconPackFilter? {
        val xmlId = resources.getIdentifier("appfilter", "xml", packPackage)
        if (xmlId == 0) return null
        return runCatching {
            val parser: XmlResourceParser = resources.getXml(xmlId)
            parser.use { parseFromXmlResourceParser(it) }
        }.getOrNull()
    }

    private fun loadDrawableXmlFromAssets(resources: Resources): Pair<Set<String>, List<String>>? {
        return runCatching {
            resources.assets.open("drawable.xml").bufferedReader(Charsets.UTF_8).use { reader ->
                IconPackFilter.parseDrawableXml(reader.readText())
            }
        }.getOrNull()
    }

    private fun loadDrawableXmlFromResources(
        resources: Resources,
        packPackage: String
    ): Pair<Set<String>, List<String>>? {
        val xmlId = resources.getIdentifier("drawable", "xml", packPackage)
        if (xmlId == 0) return null
        return runCatching {
            val parser: XmlResourceParser = resources.getXml(xmlId)
            parser.use { parseDrawableXmlFromParser(it) }
        }.getOrNull()
    }

    private fun parseDrawableXmlFromParser(parser: XmlResourceParser): Pair<Set<String>, List<String>> {
        val drawables = sortedSetOf<String>()
        val folderDrawables = LinkedHashSet<String>()
        var inFolderCategory = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name?.lowercase()) {
                    "category" -> {
                        val title = parser.getAttributeValue(null, "title").orEmpty()
                        inFolderCategory = title.contains("folder", ignoreCase = true)
                    }

                    "item" -> {
                        val drawable = parser.getAttributeValue(null, "drawable")?.trim()
                        if (!drawable.isNullOrEmpty()) {
                            drawables.add(drawable)
                            if (inFolderCategory) {
                                folderDrawables.add(drawable)
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return drawables to folderDrawables.toList()
    }

    private fun parseFromXmlResourceParser(parser: XmlResourceParser): IconPackFilter {
        val componentMap = LinkedHashMap<String, String>()
        val packageFallbackMap = LinkedHashMap<String, String>()
        val calendarMap = LinkedHashMap<String, String>()
        val iconBacks = mutableListOf<String>()
        var iconMask: String? = null
        var iconUpon: String? = null
        var iconScale = 1f
        val allNames = sortedSetOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name?.lowercase()
                when (tag) {
                    "item" -> {
                        val comp = parser.getAttributeValue(null, "component")?.trim()
                        val drawable = parser.getAttributeValue(null, "drawable")?.trim()
                        if (!comp.isNullOrEmpty() && !drawable.isNullOrEmpty()) {
                            parseComponentPair(comp)?.let { (key, pkg) ->
                                componentMap.putIfAbsent(key, drawable)
                                allNames.add(drawable)
                                packageFallbackMap.putIfAbsent(pkg, drawable)
                            }
                        }
                    }

                    "calendar" -> {
                        val comp = parser.getAttributeValue(null, "component")?.trim()
                        val prefix = parser.getAttributeValue(null, "prefix")?.trim()
                        if (!comp.isNullOrEmpty() && !prefix.isNullOrEmpty()) {
                            parseComponentPair(comp)?.let { (key, _) ->
                                calendarMap.putIfAbsent(key, prefix)
                            }
                        }
                    }

                    "iconback" -> {
                        for (i in 0 until parser.attributeCount) {
                            val name = parser.getAttributeName(i)?.lowercase().orEmpty()
                            val value = parser.getAttributeValue(i)?.trim()
                            if (name.startsWith("img") && !value.isNullOrEmpty()) {
                                iconBacks += value
                            }
                        }
                    }

                    "iconmask" -> {
                        if (iconMask == null) {
                            iconMask = parser.getAttributeValue(null, "img1")?.trim()
                        }
                    }

                    "iconupon" -> {
                        if (iconUpon == null) {
                            iconUpon = parser.getAttributeValue(null, "img1")?.trim()
                        }
                    }

                    "scale" -> {
                        val parsed = parser.getAttributeValue(null, "factor")?.toFloatOrNull()
                        if (parsed != null && parsed in 0.2f..2.0f) {
                            iconScale = parsed
                        }
                    }
                }
            }
            event = parser.next()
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

    private fun parseComponentPair(raw: String): Pair<String, String>? {
        if (!raw.startsWith("ComponentInfo{") || !raw.endsWith("}")) return null
        val inner = raw.removePrefix("ComponentInfo{").removeSuffix("}")
        val slash = inner.indexOf('/')
        if (slash <= 0 || slash >= inner.lastIndex) return null
        val pkg = inner.substring(0, slash).trim()
        val cls = inner.substring(slash + 1).trim()
        if (pkg.isEmpty() || cls.isEmpty()) return null
        return IconPackFilter.normalizeComponentKey(pkg, cls) to pkg
    }
}
