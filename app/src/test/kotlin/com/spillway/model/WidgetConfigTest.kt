package com.spillway.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetConfigTest {

    private fun app(label: String, customLabel: String? = null): AppEntry = AppEntry(
        packageName = "com.example.${label.lowercase().replace(" ", "")}",
        activityName = ".MainActivity",
        cachedLabel = label,
        customLabel = customLabel
    )

    @Test
    fun `displayTitle returns empty fallback when no apps exist`() {
        val empty = WidgetConfig(appWidgetId = 1)
        assertEquals("Empty Widget", empty.displayTitle())

        val emptyGroups = WidgetConfig(
            appWidgetId = 2,
            groups = listOf(AppGroup(name = "Primary"), AppGroup(name = "Utilities"))
        )
        assertEquals("Empty Widget", emptyGroups.displayTitle())
        assertEquals("Spillway Widget", emptyGroups.displayTitle(emptyFallback = "Spillway Widget"))
    }

    @Test
    fun `displayTitle formats one, two, and three or more apps`() {
        val one = WidgetConfig(
            appWidgetId = 1,
            groups = listOf(AppGroup(name = "Primary", apps = listOf(app("Signal"))))
        )
        assertEquals("Signal", one.displayTitle())

        val two = WidgetConfig(
            appWidgetId = 2,
            groups = listOf(
                AppGroup(name = "Primary", apps = listOf(app("Signal"))),
                AppGroup(name = "Tools", apps = listOf(app("Camera")))
            )
        )
        assertEquals("Signal, Camera", two.displayTitle())

        val six = WidgetConfig(
            appWidgetId = 3,
            groups = listOf(
                AppGroup(
                    name = "Primary",
                    apps = listOf(app("Signal"), app("Camera"), app("Maps"))
                ),
                AppGroup(
                    name = "Tools",
                    apps = listOf(app("Notes"), app("Calendar"), app("Files"))
                )
            )
        )
        assertEquals("Signal, Camera & 4 more", six.displayTitle())
    }

    @Test
    fun `displayTitle prefers customLabel and skips blank labels`() {
        val cfg = WidgetConfig(
            appWidgetId = 4,
            groups = listOf(
                AppGroup(
                    name = "Primary",
                    apps = listOf(
                        app("   "),
                        app("Messaging", customLabel = "Chat"),
                        app("Camera"),
                        app("Maps")
                    )
                )
            )
        )
        assertEquals("Chat, Camera & 1 more", cfg.displayTitle())
    }

    @Test
    fun `IconStyle None round-trips through JSON serialization`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = WidgetConfig(
            appWidgetId = 9,
            appLabelVisibility = AppLabelVisibility.NEVER,
            iconStyle = IconStyle.None
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<WidgetConfig>(encoded)
        assertEquals(IconStyle.None, decoded.iconStyle)
        assertEquals(AppLabelVisibility.NEVER, decoded.appLabelVisibility)
    }

    @Test
    fun `WidgetPadding displaySummary uses plain-English descriptions`() {
        assertEquals("No padding", WidgetPadding(0, 0, 0, 0).displaySummary())
        assertEquals("Even spacing", WidgetPadding(12, 12, 12, 12).displaySummary())
        assertEquals("Horizontal & vertical", WidgetPadding(10, 4, 10, 4).displaySummary())
        assertEquals("Custom edges", WidgetPadding(10, 4, 8, 12).displaySummary())
    }
}
