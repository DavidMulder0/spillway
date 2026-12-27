package com.spillway.widget

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.AppLabelVisibility
import com.spillway.model.BadgeTapAction
import com.spillway.model.GroupDisplayMode
import com.spillway.model.HslColor
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.NetworkCondition
import com.spillway.model.ToneColor
import com.spillway.model.WhatsNewCatalog
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetPadding
import com.spillway.model.WidgetSize
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification
import com.spillway.notification.NotificationFilter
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
            topNotifications = items.take(NotificationFilter.MAX_VISIBLE_PER_APP),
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

    @Test
    fun `changing textColor on collapsed monochrome row produces a new stableId so ListView rebinds tint`() {
        val base = WidgetConfig(
            appWidgetId = 56,
            textColor = ToneColor.WHITE,
            iconStyle = IconStyle.Monochrome(tint = MonochromeTint.MATCH_TEXT),
            groups = listOf(
                AppGroup(
                    id = "tools",
                    name = "Tools",
                    isCollapsible = true,
                    apps = listOf(app(1), app(2))
                )
            )
        )
        val darkText = base.copy(textColor = ToneColor.BLACK)

        val whiteRow = WidgetRowBuilder.buildRows(base, emptyMap(), true, 300).single() as WidgetRow.CollapsedIconsRow
        val blackRow = WidgetRowBuilder.buildRows(darkText, emptyMap(), true, 300).single() as WidgetRow.CollapsedIconsRow

        assertNotEquals(whiteRow.stableId, blackRow.stableId)
    }

    @Test
    fun `changing customTextColor changes stableIds for standard and collapsed rows`() {
        val base = WidgetConfig(
            appWidgetId = 58,
            textColor = ToneColor.WHITE,
            customTextColor = null,
            iconStyle = IconStyle.Monochrome(tint = MonochromeTint.MATCH_TEXT),
            groups = listOf(
                AppGroup(id = "main", name = "Main", isCollapsible = false, apps = listOf(app(1))),
                AppGroup(id = "tools", name = "Tools", isCollapsible = true, apps = listOf(app(2), app(3)))
            )
        )
        val purple = base.copy(customTextColor = HslColor.fromArgb(0xFF6750A4.toInt()))
        val teal = base.copy(customTextColor = HslColor.fromArgb(0xFF00897B.toInt()))

        val baseRows = WidgetRowBuilder.buildRows(base, emptyMap(), true, 300)
        val purpleRows = WidgetRowBuilder.buildRows(purple, emptyMap(), true, 300)
        val tealRows = WidgetRowBuilder.buildRows(teal, emptyMap(), true, 300)

        assertNotEquals(baseRows[0].stableId, purpleRows[0].stableId)
        assertNotEquals(purpleRows[0].stableId, tealRows[0].stableId)
        assertNotEquals(baseRows[1].stableId, purpleRows[1].stableId)
        assertNotEquals(purpleRows[1].stableId, tealRows[1].stableId)
    }

    @Test
    fun `effectiveTone derives drop shadow contrast dynamically from custom text color luminance`() {
        val lightCustom = WidgetConfig(
            appWidgetId = 59,
            textColor = ToneColor.BLACK,
            customTextColor = HslColor.fromArgb(0xFFD0BCFF.toInt()) // light lavender
        )
        val darkCustom = WidgetConfig(
            appWidgetId = 60,
            textColor = ToneColor.WHITE,
            customTextColor = HslColor.fromArgb(0xFF6750A4.toInt()) // deep purple
        )
        val defaultWhite = WidgetConfig(appWidgetId = 61, textColor = ToneColor.WHITE)
        val defaultBlack = WidgetConfig(appWidgetId = 62, textColor = ToneColor.BLACK)

        assertEquals(ToneColor.WHITE, lightCustom.effectiveTone)
        assertEquals(ToneColor.BLACK, darkCustom.effectiveTone)
        assertEquals(ToneColor.WHITE, defaultWhite.effectiveTone)
        assertEquals(ToneColor.BLACK, defaultBlack.effectiveTone)
    }

    @Test
    fun `toggling alignment changes stableIds for all row types and preserves collapsed row LTR order`() {
        val a1 = app(1)
        val a2 = app(2)
        val a3 = app(3)
        val a4 = app(4)
        val base = WidgetConfig(
            appWidgetId = 57,
            alignment = WidgetAlignment.LEFT,
            groups = listOf(
                AppGroup(id = "main", name = "Main", isCollapsible = false, apps = listOf(a1, a2)),
                AppGroup(id = "tools", name = "Tools", isCollapsible = true, apps = listOf(a3, a4))
            )
        )
        val rightAligned = base.copy(alignment = WidgetAlignment.RIGHT)
        val notifs = mapOf(a2.packageProfileKey to notifSummary(2))

        val leftRows = WidgetRowBuilder.buildRows(base, notifs, hasNotificationAccess = false, minWidthDp = 300)
        val rightRows = WidgetRowBuilder.buildRows(rightAligned, notifs, hasNotificationAccess = false, minWidthDp = 300)

        assertEquals(4, leftRows.size)
        assertEquals(4, rightRows.size)
        for (i in leftRows.indices) {
            assertNotEquals("Row $i stableId should change on alignment toggle", leftRows[i].stableId, rightRows[i].stableId)
        }
        val rightCollapsed = rightRows.last() as WidgetRow.CollapsedIconsRow
        assertEquals(listOf(a3, a4), rightCollapsed.apps)
    }

    @Test
    fun `changing appLabelVisibility changes stableId on StandardAppRow so ListView rebinds`() {
        val base = WidgetConfig(
            appWidgetId = 58,
            appLabelVisibility = AppLabelVisibility.NO_NOTIFICATIONS,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(app(1))))
        )
        val hidden = base.copy(appLabelVisibility = AppLabelVisibility.NEVER)

        val baseId = WidgetRowBuilder.buildRows(base, emptyMap(), true, 300).single().stableId
        val hiddenId = WidgetRowBuilder.buildRows(hidden, emptyMap(), true, 300).single().stableId

        assertNotEquals(baseId, hiddenId)
    }

    @Test
    fun `changing font changes stableId on text rows and leaves CollapsedIconsRow stable`() {
        val a1 = app(1)
        val a2 = app(2)
        val a3 = app(3)
        val a4 = app(4)
        val base = WidgetConfig(
            appWidgetId = 65,
            font = com.spillway.model.WidgetFont.DEFAULT,
            groups = listOf(
                AppGroup(id = "main", name = "Main", isCollapsible = false, apps = listOf(a1, a2)),
                AppGroup(id = "tools", name = "Tools", isCollapsible = true, apps = listOf(a3, a4))
            )
        )
        val syne = base.copy(font = com.spillway.model.WidgetFont.SYNE)
        val notifs = mapOf(a2.packageProfileKey to notifSummary(2))

        val baseRows = WidgetRowBuilder.buildRows(base, notifs, hasNotificationAccess = false, minWidthDp = 300)
        val syneRows = WidgetRowBuilder.buildRows(syne, notifs, hasNotificationAccess = false, minWidthDp = 300)

        assertEquals(4, baseRows.size)
        assertEquals(4, syneRows.size)
        // PermissionWarningRow, StandardAppRow, NotificationAppRow should all change stableId
        assertNotEquals(baseRows[0].stableId, syneRows[0].stableId)
        assertNotEquals(baseRows[1].stableId, syneRows[1].stableId)
        assertNotEquals(baseRows[2].stableId, syneRows[2].stableId)
        // CollapsedIconsRow has no text, so its stableId remains stable
        assertEquals(baseRows[3].stableId, syneRows[3].stableId)
    }

    @Test
    fun `group with empty visibleOnNetworks shows on all network conditions`() {
        val config = WidgetConfig(
            appWidgetId = 60,
            groups = listOf(AppGroup(id = "g1", name = "Always", apps = listOf(app(1))))
        )

        for (condition in NetworkCondition.entries) {
            val rows = WidgetRowBuilder.buildRows(
                config = config,
                notifications = emptyMap(),
                hasNotificationAccess = true,
                minWidthDp = 300,
                networkCondition = condition
            )
            assertEquals(1, rows.size)
        }
    }

    @Test
    fun `group restricted to WIFI hides completely including active notifications on MOBILE_DATA and NO_INTERNET`() {
        val a1 = app(1)
        val a2 = app(2)
        val config = WidgetConfig(
            appWidgetId = 61,
            groups = listOf(
                AppGroup(
                    id = "wifi_group",
                    name = "Home",
                    visibleOnNetworks = setOf(NetworkCondition.WIFI),
                    apps = listOf(a1)
                ),
                AppGroup(
                    id = "online_group",
                    name = "Online",
                    isCollapsible = true,
                    visibleOnNetworks = setOf(NetworkCondition.WIFI, NetworkCondition.MOBILE_DATA),
                    apps = listOf(a2, app(3))
                )
            )
        )
        val notifs = mapOf(a1.packageProfileKey to notifSummary(2))

        val wifiRows = WidgetRowBuilder.buildRows(config, notifs, true, 300, NetworkCondition.WIFI)
        assertEquals(2, wifiRows.size)
        assertTrue(wifiRows[0] is WidgetRow.NotificationAppRow)
        assertTrue(wifiRows[1] is WidgetRow.CollapsedIconsRow)

        val mobileRows = WidgetRowBuilder.buildRows(config, notifs, true, 300, NetworkCondition.MOBILE_DATA)
        assertEquals(1, mobileRows.size)
        assertTrue(mobileRows[0] is WidgetRow.CollapsedIconsRow)

        val offlineRows = WidgetRowBuilder.buildRows(config, notifs, true, 300, NetworkCondition.NO_INTERNET)
        assertTrue(offlineRows.isEmpty())
    }

    @Test
    fun `respects per-app maxNotifications up to 10 while defaulting to 3 and updates stableId on 10th notification change`() {
        val defaultApp = app(1)
        val tenNotifApp = app(2).copy(maxNotifications = 10)
        val config = WidgetConfig(
            appWidgetId = 62,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(defaultApp, tenNotifApp)))
        )

        val summary12 = notifSummary(12)
        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = mapOf(
                defaultApp.packageProfileKey to summary12,
                tenNotifApp.packageProfileKey to summary12
            ),
            hasNotificationAccess = true,
            minWidthDp = 320
        )

        val defaultRow = rows[0] as WidgetRow.NotificationAppRow
        val tenRow = rows[1] as WidgetRow.NotificationAppRow
        assertEquals(3, defaultRow.notifications.size)
        assertEquals(12, defaultRow.totalNotificationCount)
        assertEquals(10, tenRow.notifications.size)
        assertEquals(12, tenRow.totalNotificationCount)

        // Mutating the 10th visible notification must produce a new stableId
        val mutatedItems = summary12.allNotifications.toMutableList().apply {
            this[9] = this[9].copy(body = "Changed tenth body")
        }
        val mutatedRows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = mapOf(
                defaultApp.packageProfileKey to summary12,
                tenNotifApp.packageProfileKey to AppNotificationSummary(allNotifications = mutatedItems)
            ),
            hasNotificationAccess = true,
            minWidthDp = 320
        )
        assertNotEquals(tenRow.stableId, (mutatedRows[1] as WidgetRow.NotificationAppRow).stableId)
    }

    @Test
    fun `folder group with no notifications emits single FolderAppRow`() {
        val group = AppGroup(
            id = "social",
            name = "Social",
            displayMode = GroupDisplayMode.FOLDER,
            folderIconOverride = IconOverride("com.pack", "folder_chat"),
            apps = listOf(app(1), app(2), app(3))
        )
        val config = WidgetConfig(appWidgetId = 70, groups = listOf(group))

        val rows = WidgetRowBuilder.buildRows(config, emptyMap(), true, 300)
        assertEquals(1, rows.size)
        val folderRow = rows[0] as WidgetRow.FolderAppRow
        assertEquals("social", folderRow.groupId)
        assertEquals("Social", folderRow.groupName)
        assertEquals(IconOverride("com.pack", "folder_chat"), folderRow.folderIconOverride)
    }

    @Test
    fun `folder group aggregates newest-first across apps respects maxNotifications and caps at 10`() {
        val a1 = app(1).copy(maxNotifications = 2)
        val a2 = app(2).copy(maxNotifications = 0) // muted
        val a3 = app(3).copy(maxNotifications = 10)
        val group = AppGroup(
            id = "inbox",
            name = "Inbox",
            displayMode = GroupDisplayMode.FOLDER,
            apps = listOf(a1, a2, a3)
        )
        val config = WidgetConfig(appWidgetId = 71, groups = listOf(group))

        val nA1 = AppNotificationSummary(
            allNotifications = listOf(
                FilteredNotification("k1", "A1-1", "Newest", postTime = 5000L, autoCancel = true),
                FilteredNotification("k2", "A1-2", "Middle", postTime = 3450L, autoCancel = true),
                FilteredNotification("k3", "A1-3", "Over cap", postTime = 4500L, autoCancel = true)
            )
        )
        val nA2 = AppNotificationSummary(
            allNotifications = listOf(
                FilteredNotification("m1", "Muted", "Should not appear", postTime = 9999L, autoCancel = true)
            )
        )
        val nA3 = AppNotificationSummary(
            allNotifications = (1..10).map { idx ->
                FilteredNotification(
                    sbnKey = "c$idx",
                    title = "A3-$idx",
                    body = "Body $idx",
                    postTime = (4000 - idx * 100).toLong(),
                    autoCancel = true
                )
            }
        )

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = mapOf(
                a1.packageProfileKey to nA1,
                a2.packageProfileKey to nA2,
                a3.packageProfileKey to nA3
            ),
            hasNotificationAccess = true,
            minWidthDp = 300
        )

        assertEquals(1, rows.size)
        val row = rows[0] as WidgetRow.FolderNotificationRow
        assertEquals(10, row.notifications.size)
        // Total includes count-only app a2 (3 from a1 + 1 from a2 + 10 from a3 = 14)
        assertEquals(14, row.totalNotificationCount)
        // Sorted strictly newest-first across a1 and a3
        assertEquals("k1", row.notifications[0].notification.sbnKey)
        assertEquals(a1, row.notifications[0].app)
        assertEquals("c1", row.notifications[1].notification.sbnKey)
        assertEquals(a3, row.notifications[1].app)
        assertEquals("k2", row.notifications.find { it.app == a1 && it.notification.sbnKey == "k2" }?.notification?.sbnKey)
        assertTrue(row.notifications.none { it.app == a2 })
    }

    @Test
    fun `folder stableId changes on name override or notification mutations and popup rows match individual apps`() {
        val a1 = app(1)
        val a2 = app(2)
        val group = AppGroup(
            id = "f1",
            name = "Media",
            displayMode = GroupDisplayMode.FOLDER,
            apps = listOf(a1, a2)
        )
        val config = WidgetConfig(appWidgetId = 72, groups = listOf(group))
        val notifs = mapOf(a1.packageProfileKey to notifSummary(1))

        val idBase = WidgetRowBuilder.buildRows(config, notifs, true, 300).single().stableId
        val idRenamed = WidgetRowBuilder.buildRows(
            config.copy(groups = listOf(group.copy(name = "Music"))),
            notifs,
            true,
            300
        ).single().stableId
        val idIcon = WidgetRowBuilder.buildRows(
            config.copy(groups = listOf(group.copy(folderIconOverride = IconOverride("p", "folder")))),
            notifs,
            true,
            300
        ).single().stableId
        assertNotEquals(idBase, idRenamed)
        assertNotEquals(idBase, idIcon)

        val popupRows = WidgetRowBuilder.buildFolderPopupRows(config, group, notifs)
        assertEquals(2, popupRows.size)
        assertTrue(popupRows[0] is WidgetRow.NotificationAppRow)
        assertTrue(popupRows[1] is WidgetRow.StandardAppRow)
    }

    @Test
    fun `maxNotifications 0 hides text lines while preserving badge counts and updating stableId`() {
        val countOnlyA = app(1).copy(maxNotifications = 0)
        val countOnlyB = app(2).copy(maxNotifications = 0)
        val notifs3 = mapOf(countOnlyA.packageProfileKey to notifSummary(3))
        val notifs5 = mapOf(countOnlyA.packageProfileKey to notifSummary(5))

        // APPS mode -> StandardAppRow carries totalNotificationCount and updates stableId
        val appsConfig = WidgetConfig(
            appWidgetId = 80,
            groups = listOf(AppGroup(id = "apps", name = "Apps", apps = listOf(countOnlyA)))
        )
        val appsRow3 = WidgetRowBuilder.buildRows(appsConfig, notifs3, true, 300).single() as WidgetRow.StandardAppRow
        val appsRow5 = WidgetRowBuilder.buildRows(appsConfig, notifs5, true, 300).single() as WidgetRow.StandardAppRow
        assertEquals(3, appsRow3.totalNotificationCount)
        assertEquals(5, appsRow5.totalNotificationCount)
        assertNotEquals(appsRow3.stableId, appsRow5.stableId)

        // ICON_ROW mode -> stays in CollapsedIconsRow with notificationCounts and updates stableId
        val iconRowConfig = WidgetConfig(
            appWidgetId = 81,
            groups = listOf(
                AppGroup(
                    id = "icons",
                    name = "Icons",
                    displayMode = GroupDisplayMode.ICON_ROW,
                    apps = listOf(countOnlyA, countOnlyB)
                )
            )
        )
        val collapsed3 = WidgetRowBuilder.buildRows(iconRowConfig, notifs3, true, 300).single() as WidgetRow.CollapsedIconsRow
        val collapsed5 = WidgetRowBuilder.buildRows(iconRowConfig, notifs5, true, 300).single() as WidgetRow.CollapsedIconsRow
        assertEquals(mapOf(countOnlyA.uniqueKey to 3), collapsed3.notificationCounts)
        assertEquals(mapOf(countOnlyA.uniqueKey to 5), collapsed5.notificationCounts)
        assertNotEquals(collapsed3.stableId, collapsed5.stableId)

        // FOLDER mode -> all count-only apps emit FolderAppRow with aggregated count and updated stableId
        val folderConfig = WidgetConfig(
            appWidgetId = 82,
            groups = listOf(
                AppGroup(
                    id = "folder",
                    name = "Folder",
                    displayMode = GroupDisplayMode.FOLDER,
                    apps = listOf(countOnlyA, countOnlyB)
                )
            )
        )
        val folder3 = WidgetRowBuilder.buildRows(folderConfig, notifs3, true, 300).single() as WidgetRow.FolderAppRow
        val folder5 = WidgetRowBuilder.buildRows(folderConfig, notifs5, true, 300).single() as WidgetRow.FolderAppRow
        assertEquals(3, folder3.totalNotificationCount)
        assertEquals(5, folder5.totalNotificationCount)
        assertNotEquals(folder3.stableId, folder5.stableId)
    }

    @Test
    fun `legacy isCollapsible resolves to ICON_ROW when displayMode is null`() {
        assertEquals(GroupDisplayMode.ICON_ROW, AppGroup(name = "Legacy", isCollapsible = true).effectiveDisplayMode)
        assertEquals(GroupDisplayMode.APPS, AppGroup(name = "Default", isCollapsible = false).effectiveDisplayMode)
        assertEquals(
            GroupDisplayMode.FOLDER,
            AppGroup(name = "Folder", isCollapsible = true, displayMode = GroupDisplayMode.FOLDER).effectiveDisplayMode
        )
    }

    @Test
    fun `IconStyle None falls back ICON_ROW groups to vertical rows and updates stableIds`() {
        val a1 = app(1)
        val a2 = app(2)
        val a3 = app(3)
        val group = AppGroup(
            id = "tools",
            name = "Tools",
            displayMode = GroupDisplayMode.ICON_ROW,
            apps = listOf(a1, a2, a3)
        )
        val notifs = mapOf(a2.packageProfileKey to notifSummary(2))

        val systemConfig = WidgetConfig(appWidgetId = 90, iconStyle = IconStyle.System(), groups = listOf(group))
        val noneConfig = systemConfig.copy(iconStyle = IconStyle.None)

        val systemRows = WidgetRowBuilder.buildRows(systemConfig, notifs, true, 300)
        assertEquals(2, systemRows.size)
        assertTrue(systemRows[0] is WidgetRow.NotificationAppRow)
        assertTrue(systemRows[1] is WidgetRow.CollapsedIconsRow)

        val noneRows = WidgetRowBuilder.buildRows(noneConfig, notifs, true, 300)
        assertEquals(3, noneRows.size)
        assertEquals(a1, (noneRows[0] as WidgetRow.StandardAppRow).app)
        assertEquals(a2, (noneRows[1] as WidgetRow.NotificationAppRow).app)
        assertEquals(a3, (noneRows[2] as WidgetRow.StandardAppRow).app)

        assertNotEquals(systemRows[0].stableId, noneRows[1].stableId)
    }

    @Test
    fun `formatNoIconAppLabel appends count only when total exceeds visible`() {
        assertEquals("Messages", WidgetRenderer.formatNoIconAppLabel("Messages", 0, 0))
        assertEquals("Messages", WidgetRenderer.formatNoIconAppLabel("Messages", 3, 3))
        assertEquals("Messages (5)", WidgetRenderer.formatNoIconAppLabel("Messages", 5, 3))
        assertEquals("Messages (2)", WidgetRenderer.formatNoIconAppLabel("Messages", 2, 0))
    }

    @Test
    fun `buildAppPopupRows bypasses maxNotifications cap to show hidden notifications`() {
        val mutedApp = app(1).copy(maxNotifications = 0)
        val config = WidgetConfig(
            appWidgetId = 95,
            badgeTapAction = BadgeTapAction.OPEN_OVERLAY,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(mutedApp)))
        )
        val summary = notifSummary(6)
        val rows = WidgetRowBuilder.buildAppPopupRows(
            config = config,
            app = mutedApp,
            notifications = mapOf(mutedApp.packageProfileKey to summary)
        )
        assertEquals(1, rows.size)
        val popupRow = rows[0] as WidgetRow.NotificationAppRow
        assertEquals(6, popupRow.notifications.size)
        assertEquals(6, popupRow.totalNotificationCount)
    }

    @Test
    fun `changing badgeTapAction invalidates row and collapsed stableIds`() {
        val a1 = app(1).copy(maxNotifications = 0)
        val a2 = app(2).copy(maxNotifications = 0)
        val a3 = app(3)
        val group = AppGroup(
            id = "g1",
            name = "Tools",
            displayMode = GroupDisplayMode.ICON_ROW,
            apps = listOf(a1, a2, a3)
        )
        val notifs = mapOf(
            a1.packageProfileKey to notifSummary(2),
            a3.packageProfileKey to notifSummary(4)
        )
        val openRows = WidgetRowBuilder.buildRows(
            WidgetConfig(appWidgetId = 96, badgeTapAction = BadgeTapAction.OPEN_APP, groups = listOf(group)),
            notifs,
            true,
            300
        )
        val overlayRows = WidgetRowBuilder.buildRows(
            WidgetConfig(appWidgetId = 96, badgeTapAction = BadgeTapAction.OPEN_OVERLAY, groups = listOf(group)),
            notifs,
            true,
            300
        )
        assertEquals(openRows.size, overlayRows.size)
        for (i in openRows.indices) {
            assertNotEquals(openRows[i].stableId, overlayRows[i].stableId)
        }
    }

    @Test
    fun `smartDisplayNotifications formats email titles and invalidates stableId`() {
        val mail = app(1)
        val group = AppGroup(id = "g1", name = "Mail", apps = listOf(mail))
        val notifs = mapOf(
            mail.packageProfileKey to AppNotificationSummary(
                allNotifications = listOf(
                    FilteredNotification(
                        sbnKey = "k1",
                        title = "david@gmail.com",
                        body = "Hi!",
                        postTime = 200L,
                        autoCancel = true
                    ),
                    FilteredNotification(
                        sbnKey = "k2",
                        title = "no-reply@mail.gitlab.com",
                        body = "Pipeline passed",
                        postTime = 100L,
                        autoCancel = true
                    )
                )
            )
        )

        val offRow = WidgetRowBuilder.buildRows(
            WidgetConfig(appWidgetId = 97, smartDisplayNotifications = false, groups = listOf(group)),
            notifs,
            true,
            300
        ).single() as WidgetRow.NotificationAppRow

        val onRow = WidgetRowBuilder.buildRows(
            WidgetConfig(appWidgetId = 97, smartDisplayNotifications = true, groups = listOf(group)),
            notifs,
            true,
            300
        ).single() as WidgetRow.NotificationAppRow

        assertEquals(listOf("david@gmail.com", "no-reply@mail.gitlab.com"), offRow.notifications.map { it.title })
        assertEquals(listOf("David", "gitlab"), onRow.notifications.map { it.title })
        assertNotEquals(offRow.stableId, onRow.stableId)

        val folderGroup = AppGroup(
            id = "f1",
            name = "Inbox",
            displayMode = GroupDisplayMode.FOLDER,
            apps = listOf(mail)
        )
        val folderOnRow = WidgetRowBuilder.buildRows(
            WidgetConfig(appWidgetId = 97, smartDisplayNotifications = true, groups = listOf(folderGroup)),
            notifs,
            true,
            300
        ).single() as WidgetRow.FolderNotificationRow
        assertEquals(listOf("David", "gitlab"), folderOnRow.notifications.map { it.notification.title })
    }

    @Test
    fun `padding affects icons per row and invalidates stableIds`() {
        val noPadCount = WidgetRowBuilder.computeIconsPerRow(
            minWidthDp = 260,
            size = WidgetSize.M,
            horizontalPaddingDp = 0f
        )
        val widePadCount = WidgetRowBuilder.computeIconsPerRow(
            minWidthDp = 260,
            size = WidgetSize.M,
            horizontalPaddingDp = 96f
        )
        assertTrue(noPadCount > widePadCount)

        val apps = listOf(app(1), app(2), app(3))
        val stdGroup = AppGroup(id = "g1", name = "Main", apps = listOf(app(1)))
        val collapsedGroup = AppGroup(id = "g2", name = "Tools", isCollapsible = true, apps = apps)

        val defaultCfg = WidgetConfig(
            appWidgetId = 98,
            padding = WidgetPadding.DEFAULT,
            groups = listOf(stdGroup, collapsedGroup)
        )
        val tightCfg = defaultCfg.copy(
            padding = WidgetPadding(leftDp = 0, topDp = 0, rightDp = 0, bottomDp = 0)
        )

        val defaultRows = WidgetRowBuilder.buildRows(defaultCfg, emptyMap(), true, 300)
        val tightRows = WidgetRowBuilder.buildRows(tightCfg, emptyMap(), true, 300)

        assertNotEquals(defaultRows[0].stableId, tightRows[0].stableId)
        assertNotEquals(defaultRows[1].stableId, tightRows[1].stableId)
    }

    @Test
    fun `whatsNew row appears after permission warning and changes stableId with item and style`() {
        val cfg = WidgetConfig(
            appWidgetId = 101,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(app(1))))
        )
        val item = WhatsNewCatalog.items.first()

        val withWarningAndWhatsNew = WidgetRowBuilder.buildRows(
            config = cfg,
            notifications = emptyMap(),
            hasNotificationAccess = false,
            minWidthDp = 300,
            whatsNew = item
        )
        assertTrue(withWarningAndWhatsNew[0] is WidgetRow.PermissionWarningRow)
        assertTrue(withWarningAndWhatsNew[1] is WidgetRow.WhatsNewRow)
        assertTrue(withWarningAndWhatsNew[2] is WidgetRow.StandardAppRow)

        val darkTextRows = WidgetRowBuilder.buildRows(
            config = cfg.copy(textColor = ToneColor.BLACK),
            notifications = emptyMap(),
            hasNotificationAccess = false,
            minWidthDp = 300,
            whatsNew = item
        )
        assertNotEquals(withWarningAndWhatsNew[1].stableId, darkTextRows[1].stableId)

        val withoutWhatsNew = WidgetRowBuilder.buildRows(
            config = cfg,
            notifications = emptyMap(),
            hasNotificationAccess = true,
            minWidthDp = 300,
            whatsNew = null
        )
        assertEquals(1, withoutWhatsNew.size)
        assertTrue(withoutWhatsNew[0] is WidgetRow.StandardAppRow)
    }
}
