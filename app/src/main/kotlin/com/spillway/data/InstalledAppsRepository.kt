package com.spillway.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.spillway.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

data class InstalledAppInfo(
    val entry: AppEntry,
    val userHandle: UserHandle,
    val isSecondaryProfile: Boolean
)

object InstalledAppsRepository {

    private val collator: Collator
        get() = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }

    suspend fun loadLaunchableApps(context: Context): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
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
                    results += InstalledAppInfo(
                        entry = entry,
                        userHandle = profile,
                        isSecondaryProfile = isSecondary
                    )
                }
            }

            val nameCollator = collator
            results
                .distinctBy { it.entry.uniqueKey }
                .sortedWith { a, b ->
                    val cmp = nameCollator.compare(a.entry.cachedLabel, b.entry.cachedLabel)
                    if (cmp != 0) cmp else a.entry.uniqueKey.compareTo(b.entry.uniqueKey)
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
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return entry.cachedLabel
        val userHandle = resolveUserHandle(context, entry.userSerialNumber)
        val targetComponent = ComponentName(entry.packageName, entry.activityName)
        val matched = runCatching {
            launcherApps.getActivityList(entry.packageName, userHandle)
                .firstOrNull { it.componentName == targetComponent }
                ?: launcherApps.getActivityList(entry.packageName, userHandle).firstOrNull()
        }.getOrNull()
        return matched?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: entry.cachedLabel
    }
}
