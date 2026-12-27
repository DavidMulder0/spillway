package com.spillway.widget

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import com.spillway.model.NetworkCondition
import com.spillway.model.PackageProfileKey
import com.spillway.model.WhatsNewItem
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification
import com.spillway.notification.SmartNotificationFormatter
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

    data class WhatsNewRow(
        override val stableId: Long,
        val appWidgetId: Int,
        val item: WhatsNewItem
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
        size: WidgetSize = WidgetSize.XS,
        horizontalPaddingDp: Float = size.rowHorizontalPaddingDp * 2f
    ): Int {
        val effectiveWidth = (if (minWidthDp > 0) minWidthDp else DEFAULT_WIDGET_MIN_WIDTH_DP).toFloat()
        val firstSlot = size.iconSlotDp
        val stride = size.iconSlotDp + size.collapsedGapDp

        val contentWidth = (effectiveWidth - horizontalPaddingDp).coerceAtLeast(firstSlot)
        val extraSlots = floor((contentWidth - firstSlot) / stride).toInt().coerceAtLeast(0)
        return (1 + extraSlots).coerceIn(1, MAX_COLLAPSED_SLOTS_PER_ROW)
    }

    fun buildRows(
        config: WidgetConfig,
        notifications: Map<PackageProfileKey, AppNotificationSummary>,
        hasNotificationAccess: Boolean,
        minWidthDp: Int,
        networkCondition: NetworkCondition = NetworkCondition.WIFI,
        whatsNew: WhatsNewItem? = null,
        nowMs: Long = System.currentTimeMillis()
    ): List<WidgetRow> {
        val rows = ArrayList<WidgetRow>()
        val padding = config.padding.normalized()
        val customColorSig = colorSignature(config)
        val iconColorSig = config.iconColorOverrideArgb?.toUInt()?.toString(16) ?: "none"
        val widthSig = if (config.font.isBundled) ":w$minWidthDp" else ""
        val styleKey = "${config.size.name}:p${padding.signature}:${config.alignment.name}:${config.appLabelVisibility.name}:${config.badgeTapAction.name}:${config.smartDisplayNotifications}:${config.textColor.name}:$customColorSig:${config.dropShadow}:${config.background.name}:${config.font.name}$widthSig:${config.iconStyle.cacheKey}"

        if (!hasNotificationAccess) {
            rows += WidgetRow.PermissionWarningRow(
                stableId = stableHash64("status:perm_warning:$styleKey")
            )
        }

        if (whatsNew != null) {
            rows += WidgetRow.WhatsNewRow(
                stableId = stableHash64("status:whats_new:${config.appWidgetId}:${whatsNew.id}:$styleKey"),
                appWidgetId = config.appWidgetId,
                item = whatsNew
            )
        }

        val hasAnyActiveApp = config.groups.any { group ->
            group.apps.any { it.isActiveAt(nowMs) }
        }
        if (!hasAnyActiveApp) {
            rows += WidgetRow.EmptyConfigRow(
                stableId = stableHash64("status:empty:${config.appWidgetId}:$styleKey"),
                appWidgetId = config.appWidgetId
            )
            return rows
        }

        val iconsPerRow = computeIconsPerRow(
            minWidthDp = minWidthDp,
            size = config.size,
            horizontalPaddingDp = (padding.leftDp + padding.rightDp).toFloat()
        )

        for (rawGroup in config.groups) {
            val activeApps = rawGroup.apps.filter { it.isActiveAt(nowMs) }
            if (activeApps.isEmpty()) continue
            val group = if (activeApps.size == rawGroup.apps.size) rawGroup else rawGroup.copy(apps = activeApps)
            if (!group.isVisibleOn(networkCondition)) continue

            when (group.effectiveDisplayMode) {
                GroupDisplayMode.APPS -> {
                    appendIndividualAppRows(rows, group, notifications, styleKey, config.smartDisplayNotifications)
                }

                GroupDisplayMode.ICON_ROW -> {
                    if (config.iconStyle is IconStyle.None) {
                        appendIndividualAppRows(rows, group, notifications, styleKey, config.smartDisplayNotifications)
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
                        val visibleNotifications = app.visibleNotifications(summary)
                            .formatForDisplay(config.smartDisplayNotifications)
                        val notifSig = formatNotificationsSignature(visibleNotifications, summary.totalCount)
                        val id = stableHash64(
                            "group:${group.id}:expanded:$index:${app.rowSig}:$styleKey:$notifSig"
                        )
                        rows += WidgetRow.NotificationAppRow(
                            stableId = id,
                            groupId = group.id,
                            app = app,
                            notifications = visibleNotifications,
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
                                "group:${group.id}:collapsed:$chunkIndex:${config.size.name}:p${padding.signature}:${config.alignment.name}:${config.badgeTapAction.name}:${config.textColor.name}:${config.customTextColorArgb?.toUInt()?.toString(16) ?: "none"}:$iconColorSig:${config.iconStyle.cacheKey}:$appsSig"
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
                        .map { (_, app, notif) ->
                            FolderNotificationItem(
                                app = app,
                                notification = notif.formatForDisplay(config.smartDisplayNotifications)
                            )
                        }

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
        val customColorSig = colorSignature(config)
        val styleKey = "${config.size.name}:${config.alignment.name}:${config.appLabelVisibility.name}:${config.badgeTapAction.name}:${config.smartDisplayNotifications}:${config.textColor.name}:$customColorSig:${config.dropShadow}:${config.background.name}:${config.font.name}:${config.iconStyle.cacheKey}"
        appendIndividualAppRows(rows, group, notifications, styleKey, config.smartDisplayNotifications)
        return rows
    }

    /**
     * Builds a single-app popup row bypassing per-app line caps so tapping a badged icon
     * with [com.spillway.model.BadgeTapAction.OPEN_OVERLAY] reveals hidden notifications.
     */
    fun buildAppPopupRows(
        config: WidgetConfig,
        app: AppEntry,
        notifications: Map<PackageProfileKey, AppNotificationSummary>,
        maxLines: Int = WidgetRenderer.NOTIF_LINE_IDS.size
    ): List<WidgetRow> {
        val customColorSig = colorSignature(config)
        val styleKey = "${config.size.name}:${config.alignment.name}:${config.appLabelVisibility.name}:${config.badgeTapAction.name}:${config.smartDisplayNotifications}:${config.textColor.name}:$customColorSig:${config.dropShadow}:${config.background.name}:${config.font.name}:${config.iconStyle.cacheKey}"
        val summary = notifications[app.packageProfileKey]
        val visible = summary?.topNotifications
            ?.take(maxLines.coerceAtLeast(0))
            ?.formatForDisplay(config.smartDisplayNotifications)
            .orEmpty()
        return if (summary != null && visible.isNotEmpty()) {
            val id = stableHash64("app_popup:${app.rowSig}:$styleKey:${summary.totalCount}:${visible.size}")
            listOf(
                WidgetRow.NotificationAppRow(
                    stableId = id,
                    groupId = "app_popup",
                    app = app,
                    notifications = visible,
                    totalNotificationCount = summary.totalCount
                )
            )
        } else {
            val totalCount = summary?.totalCount ?: 0
            val id = stableHash64("app_popup_empty:${app.rowSig}:$styleKey:$totalCount")
            listOf(
                WidgetRow.StandardAppRow(
                    stableId = id,
                    groupId = "app_popup",
                    app = app,
                    totalNotificationCount = totalCount
                )
            )
        }
    }

    private fun appendIndividualAppRows(
        rows: MutableList<WidgetRow>,
        group: AppGroup,
        notifications: Map<PackageProfileKey, AppNotificationSummary>,
        styleKey: String,
        smartDisplayNotifications: Boolean
    ) {
        for ((index, app) in group.apps.withIndex()) {
            val summary = notifications[app.packageProfileKey]
            if (summary != null && app.visibleNotifications(summary).isNotEmpty()) {
                val visibleNotifications = app.visibleNotifications(summary)
                    .formatForDisplay(smartDisplayNotifications)
                val notifSig = formatNotificationsSignature(visibleNotifications, summary.totalCount)
                val id = stableHash64(
                    "group:${group.id}:notif:$index:${app.rowSig}:$styleKey:$notifSig"
                )
                rows += WidgetRow.NotificationAppRow(
                    stableId = id,
                    groupId = group.id,
                    app = app,
                    notifications = visibleNotifications,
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

    private fun formatNotificationsSignature(
        notifications: List<FilteredNotification>,
        totalCount: Int
    ): String =
        buildString {
            append(totalCount)
            for (n in notifications) {
                append('|')
                append(n.sbnKey)
                append(':')
                append(n.title)
                append(':')
                append(n.body)
            }
        }

    private fun colorSignature(config: WidgetConfig): String {
        val base = config.customTextColorArgb?.toUInt()?.toString(16) ?: "none"
        val icon = config.iconColorOverrideArgb?.toUInt()?.toString(16) ?: "none"
        val title = config.titleColorOverrideArgb?.toUInt()?.toString(16) ?: "none"
        val notif = config.notifTextColorOverrideArgb?.toUInt()?.toString(16) ?: "none"
        return "$base/$icon/$title/$notif"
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

private fun FilteredNotification.formatForDisplay(enabled: Boolean): FilteredNotification {
    if (!enabled) return this
    val formattedTitle = SmartNotificationFormatter.formatTitle(title)
    return if (formattedTitle == title) this else copy(title = formattedTitle)
}

private fun List<FilteredNotification>.formatForDisplay(enabled: Boolean): List<FilteredNotification> =
    if (!enabled) this else map { it.formatForDisplay(enabled = true) }
