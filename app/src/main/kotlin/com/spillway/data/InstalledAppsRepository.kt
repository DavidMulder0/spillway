package com.spillway.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.spillway.model.AppEntry
import com.spillway.model.WidgetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class InstalledAppInfo(
    val entry: AppEntry,
    val userHandle: UserHandle,
    val isSecondaryProfile: Boolean,
    val category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    val isSuspended: Boolean = false
)

object InstalledAppsRepository {

    private val labelCache = ConcurrentHashMap<String, String>()

    @Volatile
    private var cachedLaunchableApps: List<InstalledAppInfo>? = null

    fun evictPackage(packageName: String) {
        val prefix = "$packageName/"
        val iter = labelCache.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().key.startsWith(prefix)) {
                iter.remove()
            }
        }
        cachedLaunchableApps = null
    }

    fun clearLabelCache() {
        labelCache.clear()
        cachedLaunchableApps = null
    }

    private val collator: Collator
        get() = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }

    suspend fun loadLaunchableApps(
        context: Context,
        forceRefresh: Boolean = false
    ): List<InstalledAppInfo> {
        if (!forceRefresh) {
            cachedLaunchableApps?.let { return it }
        }
        return withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val launcherApps = appContext.getSystemService(LauncherApps::class.java)
            val userManager = appContext.getSystemService(UserManager::class.java)
            val primaryUser = Process.myUserHandle()
            val profiles = userManager?.userProfiles?.ifEmpty { listOf(primaryUser) }
                ?: listOf(primaryUser)

            val results = mutableListOf<InstalledAppInfo>()
            for (profile in profiles) {
                val serial = userManager?.getSerialNumberForUser(profile) ?: 0L
                val isSecondary = profile != primaryUser
                val activities: List<LauncherActivityInfo> = runCatching {
                    launcherApps?.getActivityList(null, profile).orEmpty()
                }.getOrDefault(emptyList())

                for (info in activities) {
                    val rawLabel = info.label?.toString()?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: info.componentName.packageName
                    val entry = AppEntry(
                        packageName = info.componentName.packageName,
                        activityName = info.componentName.className,
                        userSerialNumber = serial,
                        cachedLabel = rawLabel
                    )
                    val appFlags = info.applicationInfo?.flags ?: 0
                    results += InstalledAppInfo(
                        entry = entry,
                        userHandle = profile,
                        isSecondaryProfile = isSecondary,
                        category = info.applicationInfo?.category ?: ApplicationInfo.CATEGORY_UNDEFINED,
                        isSuspended = (appFlags and ApplicationInfo.FLAG_SUSPENDED) != 0
                    )
                }
            }

            val nameCollator = collator
            val sorted = results
                .distinctBy { it.entry.uniqueKey }
                .sortedWith { a, b ->
                    val cmp = nameCollator.compare(a.entry.cachedLabel, b.entry.cachedLabel)
                    if (cmp != 0) cmp else a.entry.uniqueKey.compareTo(b.entry.uniqueKey)
                }
            cachedLaunchableApps = sorted
            sorted
        }
    }

    fun sortEntriesAlphabetically(entries: List<AppEntry>): List<AppEntry> {
        val nameCollator = collator
        return entries.sortedWith { a, b ->
            val cmp = nameCollator.compare(a.cachedLabel, b.cachedLabel)
            if (cmp != 0) cmp else a.uniqueKey.compareTo(b.uniqueKey)
        }
    }

    fun resolveUserHandle(context: Context, userSerialNumber: Long): UserHandle {
        val userManager = context.getSystemService(UserManager::class.java)
        return userManager?.getUserForSerialNumber(userSerialNumber) ?: Process.myUserHandle()
    }

    /**
     * Repairs any [AppEntry.userSerialNumber] values that no longer exist on the current device.
     * Returns [config] immediately without querying [LauncherApps] when all serials are valid.
     */
    fun normalizeUserSerials(context: Context, config: WidgetConfig): WidgetConfig {
        val appContext = context.applicationContext
        val userManager = appContext.getSystemService(UserManager::class.java) ?: return config
        val primaryUser = Process.myUserHandle()
        val primarySerial = userManager.getSerialNumberForUser(primaryUser)
        val profiles = userManager.userProfiles.ifEmpty { listOf(primaryUser) }
        val existingSerials = profiles.mapTo(HashSet()) { userManager.getSerialNumberForUser(it) }

        val needsWork = config.groups.any { group ->
            group.apps.any { it.userSerialNumber !in existingSerials }
        }
        if (!needsWork) return config

        val launcherApps = appContext.getSystemService(LauncherApps::class.java) ?: return config
        val availableApps = mutableListOf<AvailableProfileApp>()
        for (profile in profiles) {
            val serial = userManager.getSerialNumberForUser(profile)
            val activities = runCatching {
                launcherApps.getActivityList(null, profile).orEmpty()
            }.getOrDefault(emptyList())
            for (info in activities) {
                availableApps += AvailableProfileApp(
                    packageName = info.componentName.packageName,
                    activityName = info.componentName.className,
                    userSerialNumber = serial
                )
            }
        }

        return AppEntrySerialNormalizer.normalize(
            config = config,
            existingProfileSerials = existingSerials,
            primarySerial = primarySerial,
            installedApps = availableApps
        )
    }

    fun loadBadgedIconDrawable(
        context: Context,
        entry: AppEntry,
        densityDpi: Int = context.resources.displayMetrics.densityDpi
    ): Drawable? {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return null
        val userHandle = resolveUserHandle(context, entry.userSerialNumber)
        val targetComponent = ComponentName(entry.packageName, entry.activityName)

        val matched = runCatching {
            launcherApps.getActivityList(entry.packageName, userHandle)
                .firstOrNull { it.componentName == targetComponent }
                ?: launcherApps.getActivityList(entry.packageName, userHandle).firstOrNull()
        }.getOrNull()

        if (matched != null) {
            return runCatching { matched.getBadgedIcon(densityDpi) }.getOrNull()
        }

        return runCatching {
            context.packageManager.getApplicationIcon(entry.packageName)
        }.getOrNull()
    }

    fun resolveCurrentLabel(context: Context, entry: AppEntry): String {
        val key = entry.uniqueKey
        labelCache[key]?.let { return it }

        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return entry.cachedLabel
        val userHandle = resolveUserHandle(context, entry.userSerialNumber)
        val targetComponent = ComponentName(entry.packageName, entry.activityName)
        val matched = runCatching {
            val activities = launcherApps.getActivityList(entry.packageName, userHandle)
            activities.firstOrNull { it.componentName == targetComponent }
                ?: activities.firstOrNull()
        }.getOrNull()
        val resolved = matched?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: entry.cachedLabel
        labelCache[key] = resolved
        return resolved
    }
}
