package com.spillway.data

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.HslColor
import com.spillway.model.IconOverride
import com.spillway.model.AppLabelVisibility
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.NetworkCondition
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetFont
import com.spillway.model.WidgetPadding
import com.spillway.model.WidgetSize
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class WidgetConfigStoreTest {

    @Test
    fun `persists independent configurations per appWidgetId and cleans up on delete`() {
        val tempDir = Files.createTempDirectory("spillway_store_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)

            assertFalse(store.exists(101))
            assertEquals(WidgetConfig(appWidgetId = 101), store.load(101))

            val cfg101 = WidgetConfig(
                appWidgetId = 101,
                textColor = ToneColor.BLACK,
                dropShadow = false,
                background = WidgetBackground.TRANSLUCENT,
                size = WidgetSize.XL,
                padding = WidgetPadding(leftDp = 2, topDp = 0, rightDp = 16, bottomDp = 12),
                alignment = WidgetAlignment.RIGHT,
                appLabelVisibility = AppLabelVisibility.NEVER,
                font = WidgetFont.FRAUNCES,
                iconStyle = IconStyle.IconPack("com.example.iconpack"),
                groups = listOf(
                    AppGroup(
                        id = "g1",
                        name = "Work",
                        isCollapsible = true,
                        visibleOnNetworks = setOf(NetworkCondition.WIFI, NetworkCondition.MOBILE_DATA),
                        apps = listOf(
                            AppEntry("com.slack", "com.slack.Main", 0L, "Slack", com.spillway.model.IconOverride("com.example.iconpack", "slack_alt"))
                        )
                    )
                )
            )
            val cfg202 = WidgetConfig(
                appWidgetId = 202,
                textColor = ToneColor.WHITE,
                customTextColor = HslColor(hue = 256f, saturation = 0.34f, lightness = 0.48f),
                dropShadow = true,
                background = WidgetBackground.OPAQUE,
                size = WidgetSize.XXS,
                iconStyle = IconStyle.Monochrome(
                    tint = MonochromeTint.MATERIAL_YOU,
                    shape = IconShape.SQUIRCLE
                ),
                groups = emptyList()
            )

            store.save(cfg101)
            store.save(cfg202)

            assertTrue(store.exists(101))
            assertTrue(store.exists(202))
            assertEquals(listOf(101, 202), store.listSavedWidgetIds())
            assertEquals(cfg101, store.load(101))
            assertEquals(cfg202, store.load(202))

            // Backward compatibility: legacy JSON saved before "dropShadow", "background", "size", "iconStyle", and "visibleOnNetworks" existed defaults cleanly
            File(tempDir, "widget_303.json").writeText(
                """{"appWidgetId":303,"textColor":"WHITE","shadowColor":"BLACK","groups":[{"id":"old","name":"Old","isCollapsible":false,"apps":[]}]}"""
            )
            val legacy = store.load(303)
            assertTrue(legacy.dropShadow)
            assertEquals(WidgetBackground.TRANSPARENT, legacy.background)
            assertEquals(WidgetSize.M, legacy.size)
            assertEquals(WidgetPadding.DEFAULT, legacy.padding)
            assertEquals(WidgetAlignment.LEFT, legacy.alignment)
            assertEquals(AppLabelVisibility.NO_NOTIFICATIONS, legacy.appLabelVisibility)
            assertEquals(WidgetFont.DEFAULT, legacy.font)
            assertEquals(IconStyle.System(), legacy.iconStyle)
            assertTrue(legacy.groups.single().visibleOnNetworks.isEmpty())

            store.delete(101)
            store.delete(303)
            assertFalse(store.exists(101))
            assertEquals(listOf(202), store.listSavedWidgetIds())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `serves saved config from memory cache and invalidates on save and delete`() {
        val tempDir = Files.createTempDirectory("spillway_store_cache_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            val original = WidgetConfig(appWidgetId = 505, size = WidgetSize.L)
            store.save(original)

            // Corrupt the backing file to prove load() hits the in-memory cache rather than disk
            File(tempDir, "widget_505.json").writeText("{not-json")
            assertEquals(original, store.load(505))

            // Saving updates the cache immediately
            val updated = original.copy(size = WidgetSize.XXS)
            store.save(updated)
            assertEquals(updated, store.load(505))

            // Deleting evicts the cache entry
            store.delete(505)
            assertFalse(store.exists(505))
            assertEquals(WidgetConfig(appWidgetId = 505), store.load(505))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `listOrphanedConfigs excludes active ids and empty configs by default`() {
        val tempDir = Files.createTempDirectory("spillway_store_orphans_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            val active = WidgetConfig(
                appWidgetId = 1,
                groups = listOf(AppGroup(id = "g1", name = "Active"))
            )
            val emptyOrphan = WidgetConfig(appWidgetId = 2)
            val savedOrphan = WidgetConfig(
                appWidgetId = 3,
                groups = listOf(
                    AppGroup(
                        id = "g2",
                        name = "Saved",
                        apps = listOf(AppEntry("com.example.a", "com.example.a.Main", 0L, "App A"))
                    )
                )
            )
            store.save(active)
            store.save(emptyOrphan)
            store.save(savedOrphan)

            val orphans = store.listOrphanedConfigs(activeWidgetIds = setOf(1))
            assertEquals(listOf(3), orphans.map { it.appWidgetId })

            val allOrphans = store.listOrphanedConfigs(activeWidgetIds = setOf(1), includeEmpty = true)
            assertEquals(listOf(2, 3), allOrphans.map { it.appWidgetId })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `claimConfig copies with transform and deletes source only when requested`() {
        val tempDir = Files.createTempDirectory("spillway_store_claim_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            val source = WidgetConfig(
                appWidgetId = 10,
                size = WidgetSize.L,
                groups = listOf(
                    AppGroup(
                        id = "g1",
                        name = "Social",
                        apps = listOf(AppEntry("com.example.chat", "com.example.chat.Main", 12L, "Chat"))
                    )
                )
            )
            store.save(source)

            val missing = store.claimConfig(sourceWidgetId = 999, targetWidgetId = 20)
            assertEquals(null, missing)

            // Copy without deleting source
            val copied = store.claimConfig(
                sourceWidgetId = 10,
                targetWidgetId = 20,
                deleteSource = false,
                transform = { it.copy(size = WidgetSize.S) }
            )
            assertEquals(20, copied?.appWidgetId)
            assertEquals(WidgetSize.S, copied?.size)
            assertTrue(store.exists(10))
            assertTrue(store.exists(20))

            // Move (delete source)
            val moved = store.claimConfig(
                sourceWidgetId = 10,
                targetWidgetId = 30,
                deleteSource = true
            )
            assertEquals(30, moved?.appWidgetId)
            assertFalse(store.exists(10))
            assertTrue(store.exists(30))

            // Self-claim must not delete itself
            val self = store.claimConfig(sourceWidgetId = 30, targetWidgetId = 30, deleteSource = true)
            assertEquals(30, self?.appWidgetId)
            assertTrue(store.exists(30))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `remapWidgetIds safely handles overlapping ids missing sources and self mapping`() {
        val tempDir = Files.createTempDirectory("spillway_store_remap_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            store.save(WidgetConfig(appWidgetId = 1, size = WidgetSize.XS))
            store.save(WidgetConfig(appWidgetId = 2, size = WidgetSize.XL))
            store.save(WidgetConfig(appWidgetId = 5, size = WidgetSize.M))

            // Overlapping chain [1 -> 2, 2 -> 3], missing source 9 -> 10, self-mapping 5 -> 5
            val remapped = store.remapWidgetIds(
                oldWidgetIds = intArrayOf(1, 2, 9, 5),
                newWidgetIds = intArrayOf(2, 3, 10, 5)
            )
            assertEquals(listOf(2, 3, 5), remapped)
            assertFalse(store.exists(1))
            assertFalse(store.exists(10))
            assertEquals(WidgetSize.XS, store.load(2).size)
            assertEquals(WidgetSize.XL, store.load(3).size)
            assertEquals(WidgetSize.M, store.load(5).size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `collectExportableConfigs gathers active and non-empty orphaned configs without duplicates`() {
        val tempDir = Files.createTempDirectory("spillway_store_export_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            val active1 = WidgetConfig(appWidgetId = 1, size = WidgetSize.S)
            val emptyOrphan = WidgetConfig(appWidgetId = 2)
            val savedOrphan = WidgetConfig(
                appWidgetId = 3,
                groups = listOf(AppGroup(id = "g1", name = "Saved"))
            )
            store.save(active1)
            store.save(emptyOrphan)
            store.save(savedOrphan)

            val exported = store.collectExportableConfigs(activeWidgetIds = listOf(1))
            assertEquals(listOf(1, 3), exported.map { it.appWidgetId })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `importConfigs assigns non-colliding orphan ids and applies transform`() {
        val tempDir = Files.createTempDirectory("spillway_store_import_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            val existingActive = WidgetConfig(appWidgetId = 1, size = WidgetSize.XS)
            store.save(existingActive)

            val incoming = listOf(
                WidgetConfig(appWidgetId = 1, size = WidgetSize.XL),
                WidgetConfig(appWidgetId = 2, size = WidgetSize.L)
            )
            val imported = store.importConfigs(
                imported = incoming,
                existingActiveIds = setOf(1),
                transform = { it.copy(dropShadow = false) }
            )

            assertEquals(2, imported.size)
            assertTrue(imported.all { it.appWidgetId >= WidgetConfigStore.IMPORTED_ID_START })
            assertEquals(2, imported.map { it.appWidgetId }.distinct().size)
            assertTrue(imported.all { !it.dropShadow })

            // Existing active widget must never be overwritten
            assertEquals(existingActive, store.load(1))
            // Imported configs are stored and loadable
            assertEquals(WidgetSize.XL, store.load(imported[0].appWidgetId).size)
            assertEquals(WidgetSize.L, store.load(imported[1].appWidgetId).size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `persists folder displayMode and folderIconOverride and reads legacy collapsible json`() {
        val tempDir = Files.createTempDirectory("spillway_store_folder_test").toFile()
        try {
            val store = WidgetConfigStore(tempDir)
            val cfg = WidgetConfig(
                appWidgetId = 42,
                groups = listOf(
                    AppGroup(
                        id = "f1",
                        name = "Social",
                        displayMode = GroupDisplayMode.FOLDER,
                        folderIconOverride = IconOverride("com.pack", "folder_social")
                    )
                )
            )
            store.save(cfg)
            WidgetConfigStore.clearCache()
            val loaded = store.load(42)
            assertEquals(GroupDisplayMode.FOLDER, loaded.groups[0].effectiveDisplayMode)
            assertEquals(IconOverride("com.pack", "folder_social"), loaded.groups[0].folderIconOverride)

            // Legacy JSON without displayMode or folderIconOverride
            val legacyFile = File(tempDir, "widget_43.json")
            legacyFile.writeText(
                """
                {
                  "appWidgetId": 43,
                  "groups": [
                    { "id": "leg", "name": "Tools", "isCollapsible": true, "apps": [] }
                  ]
                }
                """.trimIndent()
            )
            WidgetConfigStore.clearCache()
            val legacy = store.load(43)
            assertEquals(GroupDisplayMode.ICON_ROW, legacy.groups[0].effectiveDisplayMode)
            assertEquals(null, legacy.groups[0].folderIconOverride)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
