package com.spillway.widget

import android.content.Context
import com.spillway.data.InstalledAppInfo
import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.PackageProfileKey
import com.spillway.model.WidgetConfig
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification

/**
 * Provides hardcoded screenshot-friendly notifications and a convenience app-group
 * preset for demo widgets (`WidgetConfig.isDemo == true`).
 */
object DemoWidgetProvider {

    const val DEMO_KEY_PREFIX = "demo:"

    private const val PREFS_NAME = "spillway_demo_prefs"
    private const val KEY_UNLOCKED = "demo_mode_unlocked"

    private val PRIMARY_PREFERRED_PACKAGES = listOf(
        listOf("org.thoughtcrime.securesms", "com.whatsapp", "org.telegram.messenger", "com.google.android.apps.messaging", "com.android.mms"),
        listOf("com.google.android.gm", "com.fsck.k9", "net.thunderbird.android", "ch.protonmail.android", "com.microsoft.office.outlook"),
        listOf("com.google.android.calendar", "com.android.calendar", "ws.xsoh.etar", "com.proton.calendar")
    )

    private val UTILITY_PREFERRED_PACKAGES = listOf(
        "com.android.camera",
        "com.android.camera2",
        "com.google.android.GoogleCamera",
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.google.android.apps.maps",
        "com.google.android.calculator",
        "com.android.calculator2",
        "com.spotify.music",
        "com.android.settings"
    )

    private val MESSENGER_PACKAGES = listOf(
        "org.thoughtcrime.securesms",
        "com.whatsapp",
        "com.google.android.apps.messaging",
        "com.android.mms"
    )

    private val EMAIL_PACKAGES = listOf(
        "com.google.android.gm"
    )

    private val CALENDAR_PACKAGES = listOf(
        "com.google.android.calendar"
    )

    private val DEMO_NOTIFICATION_SLOTS: List<Pair<List<String>, List<Pair<String, String>>>> = listOf(
        MESSENGER_PACKAGES to listOf(
            "Maya" to "Are we still on for coffee at 10?",
            "Design Team" to "Shared the updated icon mockups"
        ),
        EMAIL_PACKAGES to listOf(
            "Alex Chen" to "Re: Weekend hike plans — trails look clear!",
            "GitHub" to "PR #142 approved and ready to merge",
            "Newsletter" to "Your weekly digest is ready",
            "Billing" to "Invoice #2048 paid"
        ),
        CALENDAR_PACKAGES to listOf(
            "Standup" to "Starts in 15 minutes · Room 4B"
        )
    )

    fun isDemoModeUnlocked(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNLOCKED, false)

    fun setDemoModeUnlocked(context: Context, unlocked: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UNLOCKED, unlocked)
            .apply()
    }

    /**
     * Builds deterministic demo notifications matched to specific apps in [config]
     * regardless of their position or group:
     * - Messenger notifications -> Signal, WhatsApp, or Messages (first match)
     * - Email notifications -> Gmail
     * - Calendar notifications -> Google Calendar
     */
    fun buildDemoNotifications(config: WidgetConfig): Map<PackageProfileKey, AppNotificationSummary> {
        val result = LinkedHashMap<PackageProfileKey, AppNotificationSummary>()
        val allApps = config.groups.flatMap { it.apps }
        val baseTime = 1_700_000_000_000L

        for ((slotIndex, slot) in DEMO_NOTIFICATION_SLOTS.withIndex()) {
            val (preferredPackages, entries) = slot
            val match = preferredPackages.firstNotNullOfOrNull { pkg ->
                allApps.firstOrNull { it.packageName == pkg && it.packageProfileKey !in result }
            } ?: continue

            val notifications = entries.mapIndexed { idx, (title, body) ->
                FilteredNotification(
                    sbnKey = "${DEMO_KEY_PREFIX}${slotIndex}:$idx:${match.packageName}",
                    title = title,
                    body = body,
                    postTime = baseTime - idx * 60_000L,
                    autoCancel = true
                )
            }
            result[match.packageProfileKey] = AppNotificationSummary(allNotifications = notifications)
        }
        return result
    }

    /**
     * Selects a screenshot-ready set of real installed apps (Primary + collapsible Utilities),
     * falling back to any other installed launchable apps if preferred packages are absent.
     */
    fun buildDemoGroups(installedApps: List<InstalledAppInfo>): List<AppGroup> {
        val primaryProfileApps = installedApps.filter { !it.isSecondaryProfile }
            .ifEmpty { installedApps }
        if (primaryProfileApps.isEmpty()) {
            return listOf(
                AppGroup(name = "Primary", isCollapsible = false),
                AppGroup(name = "Utilities", isCollapsible = true)
            )
        }

        val byPackage = primaryProfileApps.associateBy { it.entry.packageName }
        val used = HashSet<String>()

        fun takeApp(info: InstalledAppInfo): AppEntry {
            used += info.entry.uniqueKey
            return info.entry
        }

        val primaryApps = mutableListOf<AppEntry>()
        for (candidates in PRIMARY_PREFERRED_PACKAGES) {
            val match = candidates.firstNotNullOfOrNull { pkg ->
                byPackage[pkg]?.takeIf { it.entry.uniqueKey !in used }
            }
            if (match != null) primaryApps += takeApp(match)
        }
        for (info in primaryProfileApps) {
            if (primaryApps.size >= 3) break
            if (info.entry.uniqueKey !in used) primaryApps += takeApp(info)
        }

        val utilityApps = mutableListOf<AppEntry>()
        for (pkg in UTILITY_PREFERRED_PACKAGES) {
            if (utilityApps.size >= 5) break
            val match = byPackage[pkg]?.takeIf { it.entry.uniqueKey !in used }
            if (match != null) utilityApps += takeApp(match)
        }
        for (info in primaryProfileApps) {
            if (utilityApps.size >= 5) break
            if (info.entry.uniqueKey !in used) utilityApps += takeApp(info)
        }

        return listOf(
            AppGroup(name = "Primary", isCollapsible = false, apps = primaryApps),
            AppGroup(name = "Utilities", isCollapsible = true, apps = utilityApps)
        )
    }
}
