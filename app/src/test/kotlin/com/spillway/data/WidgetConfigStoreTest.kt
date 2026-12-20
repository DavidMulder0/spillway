package com.spillway.data

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.ToneColor
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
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
                iconStyle = IconStyle.IconPack("com.example.iconpack"),
                groups = listOf(
                    AppGroup(
                        id = "g1",
                        name = "Work",
                        isCollapsible = true,
                        apps = listOf(
                            AppEntry("com.slack", "com.slack.Main", 0L, "Slack", com.spillway.model.IconOverride("com.example.iconpack", "slack_alt"))
                        )
                    )
                )
            )
            val cfg202 = WidgetConfig(
                appWidgetId = 202,
                textColor = ToneColor.WHITE,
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

            // Backward compatibility: legacy JSON saved before "dropShadow", "background", "size" and "iconStyle" existed defaults cleanly
            File(tempDir, "widget_303.json").writeText(
                """{"appWidgetId":303,"textColor":"WHITE","shadowColor":"BLACK","groups":[]}"""
            )
            val legacy = store.load(303)
            assertTrue(legacy.dropShadow)
            assertEquals(WidgetBackground.TRANSPARENT, legacy.background)
            assertEquals(WidgetSize.M, legacy.size)
            assertEquals(IconStyle.System, legacy.iconStyle)

            store.delete(101)
            store.delete(303)
            assertFalse(store.exists(101))
            assertEquals(listOf(202), store.listSavedWidgetIds())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
