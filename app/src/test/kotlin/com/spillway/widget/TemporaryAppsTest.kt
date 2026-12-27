package com.spillway.widget

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.WidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryAppsTest {

    private val nowMs = 1_700_000_000_000L

    @Test
    fun expiryHelpersWorkCorrectly() {
        val permanent = AppEntry("com.a", "Main", 0L, "A", expiresAtEpochMs = null)
        val activeTemp = AppEntry("com.b", "Main", 0L, "B", expiresAtEpochMs = nowMs + 2 * 24 * 3600_000L + 60_000L)
        val expiredTemp = AppEntry("com.c", "Main", 0L, "C", expiresAtEpochMs = nowMs - 1000L)

        assertTrue(permanent.isActiveAt(nowMs))
        assertFalse(permanent.isExpiredAt(nowMs))
        assertNull(permanent.formatRemainingLabel(nowMs))

        assertTrue(activeTemp.isActiveAt(nowMs))
        assertTrue(activeTemp.isTemporaryAt(nowMs))
        assertEquals("2d left", activeTemp.formatRemainingLabel(nowMs))

        assertTrue(expiredTemp.isExpiredAt(nowMs))
        assertFalse(expiredTemp.isActiveAt(nowMs))
        assertNull(expiredTemp.formatRemainingLabel(nowMs))
    }

    @Test
    fun buildRowsSkipsExpiredAppsAndShowsEmptyWhenAllExpired() {
        val config = WidgetConfig(
            appWidgetId = 1,
            groups = listOf(
                AppGroup(
                    id = "temp",
                    name = AppGroup.TEMPORARY_GROUP_NAME,
                    apps = listOf(
                        AppEntry("com.expired", "Main", 0L, "Transit", expiresAtEpochMs = nowMs - 1L)
                    )
                )
            )
        )

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 300,
            nowMs = nowMs
        )
        assertEquals(1, rows.size)
        assertTrue(rows[0] is WidgetRow.EmptyConfigRow)
    }

    @Test
    fun expiringSecondQuietAppInIconRowPromotesRemainingToStandardRow() {
        val perm = AppEntry("com.perm", "Main", 0L, "Maps", expiresAtEpochMs = null)
        val exp = AppEntry("com.temp", "Main", 0L, "Metro", expiresAtEpochMs = nowMs - 10L)
        val config = WidgetConfig(
            appWidgetId = 1,
            groups = listOf(
                AppGroup(
                    id = "g1",
                    name = "Travel",
                    displayMode = GroupDisplayMode.ICON_ROW,
                    apps = listOf(perm, exp)
                )
            )
        )

        val beforeExpiry = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 300,
            nowMs = nowMs - 1000L
        )
        assertTrue(beforeExpiry.single() is WidgetRow.CollapsedIconsRow)

        val afterExpiry = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 300,
            nowMs = nowMs
        )
        val row = afterExpiry.single() as WidgetRow.StandardAppRow
        assertEquals("Maps", row.app.cachedLabel)
    }
}
