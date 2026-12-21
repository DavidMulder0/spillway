package com.spillway.widget

import com.spillway.model.AppEntry
import com.spillway.model.NetworkCondition
import com.spillway.model.PackageProfileKey
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification
import kotlin.math.floor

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
        val app: AppEntry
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
        val apps: List<AppEntry>
    ) : WidgetRow
}

object WidgetRowBuilder {

    const val MAX_COLLAPSED_SLOTS_PER_ROW = 12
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

            if (!group.isCollapsible) {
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
                        val id = stableHash64(
                            "group:${group.id}:app:$index:${app.rowSig}:$styleKey"
                        )
                        rows += WidgetRow.StandardAppRow(
                            stableId = id,
                            groupId = group.id,
                            app = app
                        )
                    }
                }
            } else {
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
                    val id = stableHash64(
                        "group:${group.id}:lone_quiet:$loneIndex:${loneApp.rowSig}:$styleKey"
                    )
                    rows += WidgetRow.StandardAppRow(
                        stableId = id,
                        groupId = group.id,
                        app = loneApp
                    )
                } else if (quietApps.size >= 2) {
                    quietApps.chunked(iconsPerRow).forEachIndexed { chunkIndex, chunk ->
                        // Include the exact apps in this chunk + size so RemoteCollectionItemsAdapter
                        // immediately rebinds whenever an app collapses back into the horizontal row!
                        val appsSig = chunk.joinToString(",") { it.iconSig }
                        val id = stableHash64(
                            "group:${group.id}:collapsed:$chunkIndex:${config.size.name}:${config.alignment.name}:${config.textColor.name}:${config.iconStyle.cacheKey}:$appsSig"
                        )
                        rows += WidgetRow.CollapsedIconsRow(
                            stableId = id,
                            groupId = group.id,
                            rowIndex = chunkIndex,
                            apps = chunk
                        )
                    }
                }
            }
        }

        return rows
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

/** Notifications to display for this app, honoring its per-app limit (0 hides them). */
internal fun AppEntry.visibleNotifications(summary: AppNotificationSummary): List<FilteredNotification> =
    summary.topNotifications.take(maxNotifications.coerceAtLeast(0))
