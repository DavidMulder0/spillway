package com.spillway.widget

import com.spillway.data.WidgetConfigStore
import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.WidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DemoWidgetProviderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun buildDemoNotifications_matchesByPackageRegardlessOfOrder() {
        val other = AppEntry("com.example.notes", "Main", 0L, "Notes")
        val signal = AppEntry("org.thoughtcrime.securesms", "Main", 0L, "Signal")
        val whatsapp = AppEntry("com.whatsapp", "Main", 0L, "WhatsApp")
        val gmail = AppEntry("com.google.android.gm", "Main", 0L, "Gmail")
        val calendar = AppEntry("com.google.android.calendar", "Main", 0L, "Calendar")
        val camera = AppEntry("com.example.cam", "Main", 0L, "Camera")
        val clock = AppEntry("com.example.clock", "Main", 0L, "Clock")

        val config = WidgetConfig(
            appWidgetId = 10,
            isDemo = true,
            groups = listOf(
                AppGroup(
                    id = "g1",
                    name = "Primary",
                    isCollapsible = false,
                    apps = listOf(other, whatsapp, signal, gmail, calendar)
                ),
                AppGroup(
                    id = "g2",
                    name = "Utilities",
                    isCollapsible = true,
                    apps = listOf(camera, clock)
                )
            )
        )

        val notifications = DemoWidgetProvider.buildDemoNotifications(config)

        assertEquals(3, notifications.size)
        assertFalse(notifications.containsKey(other.packageProfileKey))
        assertTrue(notifications.containsKey(signal.packageProfileKey))
        assertFalse(notifications.containsKey(whatsapp.packageProfileKey))
        assertTrue(notifications.containsKey(gmail.packageProfileKey))
        assertTrue(notifications.containsKey(calendar.packageProfileKey))
        assertFalse(notifications.containsKey(camera.packageProfileKey))
        assertFalse(notifications.containsKey(clock.packageProfileKey))

        val mailSummary = notifications.getValue(gmail.packageProfileKey)
        assertTrue("Gmail should have overflow (>3) notifications for badge demo", mailSummary.totalCount > 3)

        notifications.values.flatMap { it.allNotifications }.forEach { notif ->
            assertTrue(notif.sbnKey.startsWith(DemoWidgetProvider.DEMO_KEY_PREFIX))
        }

        val rows = WidgetRowBuilder.buildRows(
            config = config,
            notifications = notifications,
            hasNotificationAccess = true,
            minWidthDp = 300
        )

        assertFalse(rows.any { it is WidgetRow.PermissionWarningRow })
        assertEquals(3, rows.count { it is WidgetRow.NotificationAppRow })
        assertEquals(2, rows.count { it is WidgetRow.StandardAppRow })
        assertEquals(1, rows.count { it is WidgetRow.CollapsedIconsRow })
    }

    @Test
    fun buildDemoNotifications_fallsBackFromSignalToWhatsAppToMessages() {
        val whatsapp = AppEntry("com.whatsapp", "Main", 0L, "WhatsApp")
        val messages = AppEntry("com.google.android.apps.messaging", "Main", 0L, "Messages")

        val withWhatsApp = WidgetConfig(
            appWidgetId = 11,
            isDemo = true,
            groups = listOf(AppGroup(id = "g1", name = "Primary", apps = listOf(messages, whatsapp)))
        )
        val waNotifs = DemoWidgetProvider.buildDemoNotifications(withWhatsApp)
        assertTrue(waNotifs.containsKey(whatsapp.packageProfileKey))
        assertFalse(waNotifs.containsKey(messages.packageProfileKey))

        val onlyMessages = WidgetConfig(
            appWidgetId = 12,
            isDemo = true,
            groups = listOf(AppGroup(id = "g1", name = "Primary", apps = listOf(messages)))
        )
        val msgNotifs = DemoWidgetProvider.buildDemoNotifications(onlyMessages)
        assertTrue(msgNotifs.containsKey(messages.packageProfileKey))
    }

    @Test
    fun collectExportableConfigs_excludesDemoWidgetsByDefault() {
        val store = WidgetConfigStore(tempFolder.newFolder("widgets"))
        val realConfig = WidgetConfig(
            appWidgetId = 1,
            isDemo = false,
            groups = listOf(AppGroup(id = "g1", name = "Main", apps = listOf(AppEntry("com.a", "Main", 0L, "A"))))
        )
        val demoConfig = WidgetConfig(
            appWidgetId = 2,
            isDemo = true,
            groups = listOf(AppGroup(id = "g2", name = "Demo", apps = listOf(AppEntry("com.b", "Main", 0L, "B"))))
        )
        store.save(realConfig)
        store.save(demoConfig)

        val exportedDefault = store.collectExportableConfigs(listOf(1, 2))
        assertEquals(listOf(1), exportedDefault.map { it.appWidgetId })

        val exportedWithDemo = store.collectExportableConfigs(listOf(1, 2), includeDemo = true)
        assertEquals(listOf(1, 2), exportedWithDemo.map { it.appWidgetId })
    }
}
