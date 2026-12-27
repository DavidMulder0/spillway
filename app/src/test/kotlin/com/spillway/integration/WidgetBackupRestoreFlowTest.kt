package com.spillway.integration

import com.spillway.data.AppEntrySerialNormalizer
import com.spillway.data.AvailableProfileApp
import com.spillway.data.HiddenAppsStore
import com.spillway.data.WidgetBackupCodec
import com.spillway.data.WidgetConfigStore
import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetFont
import com.spillway.model.WidgetSize
import com.spillway.notification.AppNotificationSummary
import com.spillway.notification.FilteredNotification
import com.spillway.notification.NotificationRepository
import com.spillway.model.PackageProfileKey
import com.spillway.widget.WidgetRow
import com.spillway.widget.WidgetRowBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Holistic end-to-end test covering:
 * - Persisting multi-widget configs + hidden apps to disk
 * - Exporting via [WidgetBackupCodec] (excluding demo widgets)
 * - Restoring into a fresh device store with active widget ID collisions
 * - Normalizing stale Work Profile / Dual App user serials via [AppEntrySerialNormalizer]
 * - Claiming an imported config onto a real launcher widget ID
 * - Remapping overlapping widget IDs cleanly
 * - Rendering final rows with [WidgetRowBuilder] against live [NotificationRepository] state
 */
class WidgetBackupRestoreFlowTest {

    private lateinit var sourceDir: File
    private lateinit var targetDir: File
    private val nowMs = 1_700_000_000_000L

    @Before
    fun setUp() {
        sourceDir = Files.createTempDirectory("spillway_source_").toFile()
        targetDir = Files.createTempDirectory("spillway_target_").toFile()
        WidgetConfigStore.clearCache()
        NotificationRepository.clearAll()
    }

    @After
    fun tearDown() {
        NotificationRepository.clearAll()
        WidgetConfigStore.clearCache()
        sourceDir.deleteRecursively()
        targetDir.deleteRecursively()
    }

    @Test
    fun backupRestoreNormalizeClaimAndRenderPreservesUserExperience() {
        val sourceWidgets = WidgetConfigStore(File(sourceDir, "widgets"))
        val sourceHidden = HiddenAppsStore(File(sourceDir, "hidden_apps.json"))

        // User has a primary configured widget, a demo widget (should not be exported), and hidden apps.
        val oldWorkSerial = 42L
        val primaryConfig = WidgetConfig(
            appWidgetId = 10,
            size = WidgetSize.L,
            textColor = ToneColor.BLACK,
            dropShadow = false,
            alignment = WidgetAlignment.RIGHT,
            font = WidgetFont.SERIF,
            groups = listOf(
                AppGroup(
                    id = "messaging",
                    name = "Messaging",
                    displayMode = GroupDisplayMode.ICON_ROW,
                    apps = listOf(
                        AppEntry("com.whatsapp", "Main", userSerialNumber = 0L, cachedLabel = "WhatsApp"),
                        AppEntry("org.telegram", "Main", userSerialNumber = 0L, cachedLabel = "Telegram"),
                        AppEntry("com.slack", "Home", userSerialNumber = oldWorkSerial, cachedLabel = "Slack")
                    )
                ),
                AppGroup(
                    id = "temp",
                    name = AppGroup.TEMPORARY_GROUP_NAME,
                    apps = listOf(
                        AppEntry(
                            "com.transit.active",
                            "Main",
                            userSerialNumber = 0L,
                            cachedLabel = "Metro",
                            expiresAtEpochMs = nowMs + 3_600_000L
                        ),
                        AppEntry(
                            "com.transit.expired",
                            "Main",
                            userSerialNumber = 0L,
                            cachedLabel = "Old Pass",
                            expiresAtEpochMs = nowMs - 1_000L
                        )
                    )
                )
            )
        )
        val demoConfig = WidgetConfig(appWidgetId = 99, isDemo = true)

        sourceWidgets.save(primaryConfig)
        sourceWidgets.save(demoConfig)
        sourceHidden.hide("com.bloat.app/Main#0")
        sourceHidden.unhide("com.oem.useful/Main#0")

        // Export from source device.
        val exportable = sourceWidgets.collectExportableConfigs(activeWidgetIds = listOf(10, 99))
        assertEquals(1, exportable.size)
        assertFalse(exportable.first().isDemo)
        val backupJson = WidgetBackupCodec.encode(
            widgets = exportable,
            exportedAtEpochMs = nowMs,
            hiddenApps = sourceHidden.loadState()
        )

        // Simulate a fresh target device that already has an active widget with ID 10
        // and where Work Profile has a new device-local serial number (77L).
        val targetWidgets = WidgetConfigStore(File(targetDir, "widgets"))
        val targetHidden = HiddenAppsStore(File(targetDir, "hidden_apps.json"))
        val existingOnTarget = WidgetConfig(appWidgetId = 10)
        targetWidgets.save(existingOnTarget)

        val decoded = WidgetBackupCodec.decode(backupJson).getOrThrow()
        decoded.hiddenApps?.let { targetHidden.saveState(it) }

        val newWorkSerial = 77L
        val installedOnTarget = listOf(
            AvailableProfileApp("com.whatsapp", "Main", 0L),
            AvailableProfileApp("org.telegram", "Main", 0L),
            AvailableProfileApp("com.slack", "Home", newWorkSerial),
            AvailableProfileApp("com.transit.active", "Main", 0L)
        )

        val imported = targetWidgets.importConfigs(
            imported = decoded.widgets,
            existingActiveIds = setOf(10),
            transform = { cfg ->
                AppEntrySerialNormalizer.normalize(
                    config = cfg,
                    existingProfileSerials = setOf(0L, newWorkSerial),
                    primarySerial = 0L,
                    installedApps = installedOnTarget
                )
            }
        )
        assertEquals(1, imported.size)
        val importedId = imported.single().appWidgetId
        assertTrue("Imported ID must not collide with active widget 10", importedId != 10)

        // User places a new widget (ID 25) and claims the imported config onto it.
        val claimed = targetWidgets.claimConfig(sourceWidgetId = importedId, targetWidgetId = 25)!!
        assertEquals(25, claimed.appWidgetId)
        assertFalse(targetWidgets.exists(importedId))

        // Reload from disk to verify serialization round-trip durability.
        WidgetConfigStore.clearCache()
        val reloaded = targetWidgets.load(25)
        assertEquals(WidgetSize.L, reloaded.size)
        assertEquals(ToneColor.BLACK, reloaded.textColor)
        assertFalse(reloaded.dropShadow)
        assertEquals(WidgetAlignment.RIGHT, reloaded.alignment)
        assertEquals(WidgetFont.SERIF, reloaded.font)

        val reloadedHidden = targetHidden.loadState()
        assertTrue(reloadedHidden.isEffectivelyHidden("com.bloat.app/Main#0", isAutoHidden = false))
        assertFalse(reloadedHidden.isEffectivelyHidden("com.oem.useful/Main#0", isAutoHidden = true))

        // A live notification arrives for the normalized Work Profile serial (77L).
        NotificationRepository.updateSnapshot(
            newSummaries = mapOf(
                PackageProfileKey("com.slack", newWorkSerial) to AppNotificationSummary(
                    allNotifications = listOf(
                        FilteredNotification("sbn-slack-1", "Design", "Updated mockups", nowMs, true)
                    )
                )
            ),
            newTargets = emptyMap(),
            nowMs = nowMs
        )

        val rows = WidgetRowBuilder.buildRows(
            config = reloaded,
            notifications = NotificationRepository.summaries.value,
            hasNotificationAccess = true,
            minWidthDp = 320,
            nowMs = nowMs
        )

        // Expect: Slack pulled out with its notification, WhatsApp+Telegram packed as a CollapsedIconsRow,
        // active Metro shown as StandardAppRow, expired "Old Pass" omitted.
        val slackRow = rows.filterIsInstance<WidgetRow.NotificationAppRow>().single()
        assertEquals("com.slack", slackRow.app.packageName)
        assertEquals(newWorkSerial, slackRow.app.userSerialNumber)
        assertEquals(1, slackRow.notifications.size)

        val collapsedRow = rows.filterIsInstance<WidgetRow.CollapsedIconsRow>().single()
        assertEquals(listOf("com.whatsapp", "org.telegram"), collapsedRow.apps.map { it.packageName })

        val standardRows = rows.filterIsInstance<WidgetRow.StandardAppRow>()
        assertEquals(listOf("com.transit.active"), standardRows.map { it.app.packageName })
    }

    @Test
    fun overlappingWidgetIdRemapNeverClobbersUserConfigs() {
        val store = WidgetConfigStore(File(sourceDir, "remap"))
        val w1 = WidgetConfig(
            appWidgetId = 1,
            groups = listOf(AppGroup(id = "g1", name = "First", apps = listOf(AppEntry("com.one", "Main", 0L, "One"))))
        )
        val w2 = WidgetConfig(
            appWidgetId = 2,
            groups = listOf(AppGroup(id = "g2", name = "Second", apps = listOf(AppEntry("com.two", "Main", 0L, "Two"))))
        )
        store.save(w1)
        store.save(w2)

        // Overlapping shift: [1, 2] -> [2, 3]
        val remapped = store.remapWidgetIds(intArrayOf(1, 2), intArrayOf(2, 3))
        assertEquals(listOf(2, 3), remapped)
        assertFalse(store.exists(1))
        assertEquals("com.one", store.load(2).groups.single().apps.single().packageName)
        assertEquals("com.two", store.load(3).groups.single().apps.single().packageName)
    }
}
