package com.spillway.widget

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import com.spillway.model.NetworkCondition
import com.spillway.model.PackageProfileKey
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification
import kotlin.math.floor

data class FolderNotificationItem(
    val app: AppEntry,
    val notification: FilteredNotification
)

sealed interface WidgetRow {
    val stableId: Long

    data class PermissionWarningRow(override val stableId: Long) : WidgetRow

    data class EmptyConfigRow(
        override val stableId: Long,
        val appWidgetId: Int
    ) : WidgetRow

    data class StandardAppRow(
        override val stableId: Long,
        val groupId: String,
        val app: AppEntry,
        val totalNotificationCount: Int = 0
    ) : WidgetRow

    data class NotificationAppRow(
        override val stableId: Long,
        val groupId: String,
        val app: AppEntry,
        val notifications: List<FilteredNotification>,
        val totalNotificationCount: Int
    ) : WidgetRow

    data class CollapsedIconsRow(
        override val stableId: Long,
        val groupId: String,
        val rowIndex: Int,
        val apps: List<AppEntry>,
        val notificationCounts: Map<String, Int> = emptyMap()
    ) : WidgetRow

    data class FolderAppRow(
        override val stableId: Long,
        val appWidgetId: Int,
        val groupId: String,
        val groupName: String,
        val folderIconOverride: IconOverride?,
        val totalNotificationCount: Int = 0
    ) : WidgetRow

    data class FolderNotificationRow(
        override val stableId: Long,
        val appWidgetId: Int,
        val groupId: String,
        val groupName: String,
        val folderIconOverride: IconOverride?,
        val notifications: List<FolderNotificationItem>,
        val totalNotificationCount: Int
    ) : WidgetRow
}

object WidgetRowBuilder {

    const val MAX_COLLAPSED_SLOTS_PER_ROW = 12
    const val MAX_FOLDER_NOTIFICATIONS = 10
    private const val DEFAULT_WIDGET_MIN_WIDTH_DP = 260

    /**
     * Computes how many icon slots at [size] fit horizontally inside [minWidthDp]
     * without clipping, aligned strictly to the left vertical icon axis.
     */
    fun computeIconsPerRow(
        minWidthDp: Int,
        size: WidgetSize = WidgetSize.XS
    ): Int {
        val effectiveWidth = (if (minWidthDp > 0) minWidthDp else DEFAULT_WIDGET_MIN_WIDTH_DP).toFloat()
        val outerPadding = size.rowHorizontalPaddingDp * 2f
        val firstSlot = size.iconSlotDp
        val stride = size.iconSlotDp + size.collapsedGapDp

        val contentWidth = (effectiveWidth - outerPadding).coerceAtLeast(firstSlot)
        val extraSlots = floor((contentWidth - firstSlot) / stride).toInt().coerceAtLeast(0)
        return (1 + extraSlots).coerceIn(1, MAX_COLLAPSED_SLOTS_PER_ROW)
    }

    fun buildRows(
        config: WidgetConfig,
        notifications: Map<PackageProfileKey, AppNotificationSummary>,
        hasNotificationAccess: Boolean,
        minWidthDp: Int,
        networkCondition: NetworkCondition = NetworkCondition.WIFI
    ): List<WidgetRow> {
        val rows = ArrayList<WidgetRow>()
        val styleKey = "${config.size.name}:${config.alignment.name}:${config.appLabelVisibility.name}:${config.textColor.name}:${config.dropShadow}:${config.background.name}:${config.iconStyle.cacheKey}"

        if (!hasNotificationAccess) {
            rows += WidgetRow.PermissionWarningRow(
                stableId = stableHash64("status:perm_warning:$styleKey")
            )
        }

        if (config.totalAppCount == 0) {
            rows += WidgetRow.EmptyConfigRow(
                stableId = stableHash64("status:empty:${config.appWidgetId}:$styleKey"),
                appWidgetId = config.appWidgetId
            )
            return rows
        }

        val iconsPerRow = computeIconsPerRow(minWidthDp, config.size)

        for (group in config.groups) {
            if (group.apps.isEmpty()) continue
            if (!group.isVisibleOn(networkCondition)) continue

            when (group.effectiveDisplayMode) {
                GroupDisplayMode.APPS -> {
                    appendIndividualAppRows(rows, group, notifications, styleKey)
                }

                GroupDisplayMode.ICON_ROW -> {
                    if (config.iconStyle is IconStyle.None) {
                        appendIndividualAppRows(rows, group, notifications, styleKey)
                        continue
                    }

                    // Partial expansion: pull out notifying apps in group order,
                    // keep remaining quiet apps packed into horizontal left-aligned icon row(s).
                    val notifyingApps = ArrayList<Pair<Int, AppEntry>>()
                    val quietApps = ArrayList<AppEntry>()

                    for ((index, app) in group.apps.withIndex()) {
                        val summary = notifications[app.packageProfileKey]
                        if (summary != null && app.visibleNotifications(summary).isNotEmpty()) {
                            notifyingApps += index to app
                        } else {
                            quietApps += app
                        }
                    }

                    for ((index, app) in notifyingApps) {
                        val summary = notifications.getValue(app.packageProfileKey)
                        val notifSig = formatNotificationsSignature(summary, app)
                        val id = stableHash64(
                            "group:${group.id}:expanded:$index:${app.rowSig}:$styleKey:$notifSig"
                        )
                        rows += WidgetRow.NotificationAppRow(
                            stableId = id,
                            groupId = group.id,
                            app = app,
                            notifications = app.visibleNotifications(summary),
                            totalNotificationCount = summary.totalCount
                        )
                    }

                    if (quietApps.size == 1) {
                        // A single remaining quiet app occupies a full vertical row anyway;
                        // show its StandardAppRow ([Icon] [Label]) instead of a label-less lone icon!
                        val loneApp = quietApps[0]
                        val loneIndex = group.apps.indexOfFirst { it.uniqueKey == loneApp.uniqueKey }
                            .coerceAtLeast(0)
                        val loneCount = notifications[loneApp.packageProfileKey]?.totalCount ?: 0
                        val id = stableHash64(
                            "group:${group.id}:lone_quiet:$loneIndex:${loneApp.rowSig}:$styleKey:$loneCount"
                        )
                        rows += WidgetRow.StandardAppRow(
                            stableId = id,
                            groupId = group.id,
                            app = loneApp,
                            totalNotificationCount = loneCount
                        )
                    } else if (quietApps.size >= 2) {
                        quietApps.chunked(iconsPerRow).forEachIndexed { chunkIndex, chunk ->
                            val counts = chunk.mapNotNull { app ->
                                notifications[app.packageProfileKey]?.totalCount
                                    ?.takeIf { it > 0 }
                                    ?.let { app.uniqueKey to it }
                            }.toMap()
                            // Include the exact apps, badge counts, and size so RemoteCollectionItemsAdapter
                            // immediately rebinds whenever an app collapses or its badge count changes!
                            val appsSig = chunk.joinToString(",") { app ->
                                val count = counts[app.uniqueKey] ?: 0
                                if (count > 0) "${app.iconSig}#$count" else app.iconSig
                            }
                            val id = stableHash64(
                                "group:${group.id}:collapsed:$chunkIndex:${config.size.name}:${config.alignment.name}:${config.textColor.name}:${config.iconStyle.cacheKey}:$appsSig"
                            )
                            rows += WidgetRow.CollapsedIconsRow(
                                stableId = id,
                                groupId = group.id,
                                rowIndex = chunkIndex,
                                apps = chunk,
                                notificationCounts = counts
                            )
                        }
                    }
                }

                GroupDisplayMode.FOLDER -> {
                    val folderPool = ArrayList<Triple<Int, AppEntry, FilteredNotification>>()
                    var totalFolderCount = 0

                    for ((appIndex, app) in group.apps.withIndex()) {
                        val summary = notifications[app.packageProfileKey] ?: continue
                        if (summary.totalCount > 0) {
                            totalFolderCount += summary.totalCount
                            for (notif in app.visibleNotifications(summary)) {
                                folderPool += Triple(appIndex, app, notif)
                            }
                        }
                    }

                    val topFolderNotifications = folderPool
                        .sortedWith(
                            compareByDescending<Triple<Int, AppEntry, FilteredNotification>> {
                                it.third.postTime
                            }.thenBy { it.first }
                        )
                        .take(MAX_FOLDER_NOTIFICATIONS)
                        .map { (_, app, notif) -> FolderNotificationItem(app = app, notification = notif) }

                    val folderIconSig = group.folderIconOverride?.cacheKey.orEmpty()
                    if (topFolderNotifications.isEmpty()) {
                        val id = stableHash64(
                            "group:${group.id}:folder_app:${group.name}:$folderIconSig:$styleKey:$totalFolderCount"
                        )
                        rows += WidgetRow.FolderAppRow(
                            stableId = id,
                            appWidgetId = config.appWidgetId,
                            groupId = group.id,
                            groupName = group.name,
                            folderIconOverride = group.folderIconOverride,
                            totalNotificationCount = totalFolderCount
                        )
                    } else {
                        val notifSig = formatFolderNotificationsSignature(topFolderNotifications, totalFolderCount)
                        val id = stableHash64(
                            "group:${group.id}:folder_notif:${group.name}:$folderIconSig:$styleKey:$notifSig"
                        )
                        rows += WidgetRow.FolderNotificationRow(
                            stableId = id,
                            appWidgetId = config.appWidgetId,
                            groupId = group.id,
                            groupName = group.name,
                            folderIconOverride = group.folderIconOverride,
                            notifications = topFolderNotifications,
                            totalNotificationCount = totalFolderCount
                        )
                    }
                }
            }
        }

        return rows
    }

    /**
     * Builds individual-app rows for a folder's popup card so it reuses the exact
     * same layout and live notification presentation as the widget itself.
     */
    fun buildFolderPopupRows(
        config: WidgetConfig,
        group: AppGroup,
        notifications: Map<PackageProfileKey, AppNotificationSummary>
    ): List<WidgetRow> {
        val rows = ArrayList<WidgetRow>(group.apps.size)
        val styleKey = "${config.size.name}:${config.alignment.name}:${config.appLabelVisibility.name}:${config.textColor.name}:${config.dropShadow}:${config.background.name}:${config.iconStyle.cacheKey}"
        appendIndividualAppRows(rows, group, notifications, styleKey)
        return rows
    }

    private fun appendIndividualAppRows(
        rows: MutableList<WidgetRow>,
        group: AppGroup,
        notifications: Map<PackageProfileKey, AppNotificationSummary>,
        styleKey: String
    ) {
        for ((index, app) in group.apps.withIndex()) {
            val summary = notifications[app.packageProfileKey]
            if (summary != null && app.visibleNotifications(summary).isNotEmpty()) {
                val notifSig = formatNotificationsSignature(summary, app)
                val id = stableHash64(
                    "group:${group.id}:notif:$index:${app.rowSig}:$styleKey:$notifSig"
                )
                rows += WidgetRow.NotificationAppRow(
                    stableId = id,
                    groupId = group.id,
                    app = app,
                    notifications = app.visibleNotifications(summary),
                    totalNotificationCount = summary.totalCount
                )
            } else {
                val totalCount = summary?.totalCount ?: 0
                val id = stableHash64(
                    "group:${group.id}:app:$index:${app.rowSig}:$styleKey:$totalCount"
                )
                rows += WidgetRow.StandardAppRow(
                    stableId = id,
                    groupId = group.id,
                    app = app,
                    totalNotificationCount = totalCount
                )
            }
        }
    }

    private fun formatFolderNotificationsSignature(
        items: List<FolderNotificationItem>,
        totalCount: Int
    ): String = buildString {
        append(totalCount)
        for (item in items) {
            append('|')
            append(item.app.uniqueKey)
            append('@')
            append(item.notification.sbnKey)
            append(':')
            append(item.notification.title)
            append(':')
            append(item.notification.body)
        }
    }

    private fun formatNotificationsSignature(summary: AppNotificationSummary, app: AppEntry): String =
        buildString {
            append(summary.totalCount)
            for (n in app.visibleNotifications(summary)) {
                append('|')
                append(n.sbnKey)
                append(':')
                append(n.title)
                append(':')
                append(n.body)
            }
        }

    /** Deterministic 64-bit FNV-1a hash. */
    internal fun stableHash64(key: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (i in key.indices) {
            hash = hash xor key[i].code.toLong()
            hash *= 0x100000001b3L
        }
        val positive = hash and Long.MAX_VALUE
        return if (positive == 0L) 1L else positive
    }
}

/** Notifications to display for this app, honoring its per-app limit (0 hides text lines, keeping the count badge). */
internal fun AppEntry.visibleNotifications(summary: AppNotificationSummary): List<FilteredNotification> =
    summary.topNotifications.take(maxNotifications.coerceAtLeast(0))
