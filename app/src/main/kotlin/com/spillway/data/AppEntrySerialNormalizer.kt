package com.spillway.data

import com.spillway.model.WidgetConfig

data class AvailableProfileApp(
    val packageName: String,
    val activityName: String,
    val userSerialNumber: Long
)

/**
 * Repairs stale [com.spillway.model.AppEntry.userSerialNumber] values after restoring a config
 * onto a new device or after a factory reset. Serial numbers from [android.os.UserManager] are
 * device-local; keeping an unresolvable serial would cause launches to fall back to the primary
 * profile while notifications fail to match [com.spillway.model.PackageProfileKey].
 */
object AppEntrySerialNormalizer {

    fun normalize(
        config: WidgetConfig,
        existingProfileSerials: Set<Long>,
        primarySerial: Long,
        installedApps: List<AvailableProfileApp>
    ): WidgetConfig {
        if (existingProfileSerials.isEmpty()) return config

        val needsWork = config.groups.any { group ->
            group.apps.any { it.userSerialNumber !in existingProfileSerials }
        }
        if (!needsWork) return config

        val byComponent = installedApps.groupBy { it.packageName to it.activityName }
        val byPackage = installedApps.groupBy { it.packageName }

        val updatedGroups = config.groups.map { group ->
            val updatedApps = group.apps.map { entry ->
                if (entry.userSerialNumber in existingProfileSerials) {
                    entry
                } else {
                    val componentMatches = byComponent[entry.packageName to entry.activityName]
                        .orEmpty()
                        .map { it.userSerialNumber }
                        .distinct()
                    val packageMatches = byPackage[entry.packageName]
                        .orEmpty()
                        .map { it.userSerialNumber }
                        .distinct()

                    val resolvedSerial = when {
                        componentMatches.size == 1 -> componentMatches.single()
                        componentMatches.isEmpty() && packageMatches.size == 1 -> packageMatches.single()
                        else -> primarySerial
                    }
                    entry.copy(userSerialNumber = resolvedSerial)
                }
            }
            group.copy(apps = updatedApps)
        }

        return config.copy(groups = updatedGroups)
    }
}
