package com.spillway.widget

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRowBuilderTest {

    private fun app(id: Int) = AppEntry(
        packageName = "com.example.app$id",
        activityName = "com.example.app$id.MainActivity",
        userSerialNumber = 0L,
        cachedLabel = "App $id"
    )

    private fun notifSummary(count: Int): AppNotificationSummary {
        val items = (1..count).map { i ->
            FilteredNotification(
                sbnKey = "sbn_$i",
                title = "Title $i",
                body = "Body $i",
                postTime = i * 100L,
                autoCancel = true
            )
        }.reversed()
        return AppNotificationSummary(
            topNotifications = items.take(3),
            totalCount = count
        )
    }

    @Test
    fun `shows inline permission warning row ONLY when Notification Access is missing`() {
        val config = WidgetConfig(
            appWidgetId = 1,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(app(1))))
        )

        val withoutAccess = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = false,
            minWidthDp = 300
        )
        assertTrue(withoutAccess.first() is WidgetRow.PermissionWarningRow)
        assertEquals(2, withoutAccess.size)

        val withAccess = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 300
        )
        assertTrue(withAccess.none { it is WidgetRow.PermissionWarningRow })
        assertEquals(1, withAccess.size)
    }

    @Test
    fun `non-collapsible group renders apps vertically and switches notifying apps to NotificationAppRow`() {
        val a1 = app(1)
        val a2 = app(2)
        val a3 = app(3)
        val config = WidgetConfig(
            appWidgetId = 7,
            groups = listOf(
                AppGroup(id = "g1", name = "Primary", isCollapsible = false, apps = listOf(a1, a2, a3))
            )
        )

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = mapOf(a2.packageProfileKey to notifSummary(4)),
            hasNotificationAccess = true,
            minWidthDp = 320
        )

        assertEquals(3, rows.size)
        assertEquals(a1, (rows[0] as WidgetRow.StandardAppRow).app)
        val notifRow = rows[1] as WidgetRow.NotificationAppRow
        assertEquals(a2, notifRow.app)
        assertEquals(3, notifRow.notifications.size)
        assertEquals(4, notifRow.totalNotificationCount)
        assertEquals(a3, (rows[2] as WidgetRow.StandardAppRow).app)
    }

    @Test
    fun `collapsible group packs all quiet apps horizontally and wraps cleanly based on widget width and size`() {
        val apps = (1..7).map { app(it) }
        val configXs = WidgetConfig(
            appWidgetId = 9,
            size = WidgetSize.XS,
            groups = listOf(
                AppGroup(id = "g_col", name = "Tools", isCollapsible = true, apps = apps)
            )
        )

        // At 276dp with XS (40dp icon / 44dp slot + 8dp gap): 5 icons per row -> rows of [5, 2]
        assertEquals(5, WidgetRowBuilder.computeIconsPerRow(276, WidgetSize.XS))

        val rowsXs = WidgetRowBuilder.buildRows(
            config = configXs,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 276
        )

        assertEquals(2, rowsXs.size)
        assertEquals(apps.subList(0, 5), (rowsXs[0] as WidgetRow.CollapsedIconsRow).apps)
        assertEquals(apps.subList(5, 7), (rowsXs[1] as WidgetRow.CollapsedIconsRow).apps)

        // Verify monotonic horizontal capacity from XXS down to XXL on a 340dp Xiaomi screen
        val countsByTier = WidgetSize.entries.map { tier ->
            WidgetRowBuilder.computeIconsPerRow(340, tier)
        }
        for (i in 0 until countsByTier.lastIndex) {
            assertTrue(
                "Expected ${WidgetSize.entries[i]} >= ${WidgetSize.entries[i + 1]} icons/row",
                countsByTier[i] >= countsByTier[i + 1]
            )
        }
        assertTrue(countsByTier.first() > countsByTier.last())
    }

    @Test
    fun `collapsible group partially expands only notifying apps and keeps quiet apps collapsed`() {
        val apps = (1..5).map { app(it) }
        val config = WidgetConfig(
            appWidgetId = 12,
            groups = listOf(
                AppGroup(id = "g_col", name = "Social", isCollapsible = true, apps = apps)
            )
        )

        // App 2 and App 4 have notifications; Apps 1, 3, 5 remain quiet
        val notifications = mapOf(
            apps[1].packageProfileKey to notifSummary(2),
            apps[3].packageProfileKey to notifSummary(1)
        )

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = notifications,
            hasNotificationAccess = true,
            minWidthDp = 340
        )

        assertEquals(3, rows.size)
        assertEquals(apps[1], (rows[0] as WidgetRow.NotificationAppRow).app)
        assertEquals(apps[3], (rows[1] as WidgetRow.NotificationAppRow).app)
        assertEquals(
            listOf(apps[0], apps[2], apps[4]),
            (rows[2] as WidgetRow.CollapsedIconsRow).apps
        )
    }

    @Test
    fun `partially expanded collapsible group renders a lone remaining quiet app with its label instead of an orphan icon`() {
        val chrome = AppEntry("com.android.chrome", "com.google.android.apps.chrome.Main", 0L, "Chrome")
        val gmail = AppEntry("com.google.android.gm", "com.google.android.gm.ConversationListActivityGmail", 0L, "Gmail")
        val config = WidgetConfig(
            appWidgetId = 41,
            groups = listOf(
                AppGroup(id = "google", name = "Google", isCollapsible = true, apps = listOf(chrome, gmail))
            )
        )

        // Gmail has notifications, leaving Chrome as the ONLY quiet app -> Chrome shows StandardAppRow ([Icon] [Chrome])
        val partiallyExpanded = WidgetRowBuilder.buildRows(
            config = config,
            notifications = mapOf(gmail.packageProfileKey to notifSummary(1)),
            hasNotificationAccess = true,
            minWidthDp = 340
        )
        assertEquals(2, partiallyExpanded.size)
        assertEquals(gmail, (partiallyExpanded[0] as WidgetRow.NotificationAppRow).app)
        assertEquals(chrome, (partiallyExpanded[1] as WidgetRow.StandardAppRow).app)

        // Once Gmail's notification clears -> 2 quiet apps collapse side-by-side into CollapsedIconsRow([Chrome, Gmail])
        val fullyCollapsed = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 340
        )
        assertEquals(1, fullyCollapsed.size)
        assertEquals(
            listOf(chrome, gmail),
            (fullyCollapsed[0] as WidgetRow.CollapsedIconsRow).apps
        )
    }

    @Test
    fun `collapsing last notifying app into collapsed row generates a fresh stableId so ListView rebinds immediately`() {
        val camera = AppEntry("com.android.camera", "com.android.camera.Camera", 0L, "Camera")
        val photos = AppEntry("com.google.android.apps.photos", "com.google.android.apps.photos.Home", 0L, "Photos")
        val gallery = AppEntry("com.miui.gallery", "com.miui.gallery.activity.HomePageActivity", 0L, "Gallery")
        val config = WidgetConfig(
            appWidgetId = 42,
            groups = listOf(
                AppGroup(
                    id = "media",
                    name = "Media",
                    isCollapsible = true,
                    apps = listOf(camera, photos, gallery)
                )
            )
        )

        // Before clicking last Photos notification: Photos expanded + [Camera, Gallery] collapsed
        val expandedRows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = mapOf(photos.packageProfileKey to notifSummary(1)),
            hasNotificationAccess = true,
            minWidthDp = 340
        )
        assertEquals(2, expandedRows.size)
        val twoIconsRow = expandedRows[1] as WidgetRow.CollapsedIconsRow
        assertEquals(listOf(camera, gallery), twoIconsRow.apps)

        // After clicking last Photos notification: single [Camera, Photos, Gallery] collapsed row with a NEW stableId
        val collapsedRows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 340
        )
        assertEquals(1, collapsedRows.size)
        val threeIconsRow = collapsedRows[0] as WidgetRow.CollapsedIconsRow
        assertEquals(listOf(camera, photos, gallery), threeIconsRow.apps)
        assertNotEquals(twoIconsRow.stableId, threeIconsRow.stableId)
    }

    @Test
    fun `changing dropShadow or background produces a new stableId so ListView rebinds`() {
        val base = WidgetConfig(
            appWidgetId = 55,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(app(1))))
        )
        val noShadow = base.copy(dropShadow = false)
        val translucentBg = base.copy(background = WidgetBackground.TRANSLUCENT)
        val opaqueBg = base.copy(background = WidgetBackground.OPAQUE)

        val baseId = WidgetRowBuilder.buildRows(base, emptyMap(), true, 300).single().stableId
        val noShadowId = WidgetRowBuilder.buildRows(noShadow, emptyMap(), true, 300).single().stableId
        val translucentId = WidgetRowBuilder.buildRows(translucentBg, emptyMap(), true, 300).single().stableId
        val opaqueId = WidgetRowBuilder.buildRows(opaqueBg, emptyMap(), true, 300).single().stableId

        assertNotEquals(baseId, noShadowId)
        assertNotEquals(baseId, translucentId)
        assertNotEquals(translucentId, opaqueId)
    }
}
