package com.spillway.data

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.WidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AppEntrySerialNormalizerTest {

    @Test
    fun `returns same config instance when all serials already exist`() {
        val config = WidgetConfig(
            appWidgetId = 1,
            groups = listOf(
                AppGroup(
                    id = "g1",
                    name = "Main",
                    apps = listOf(
                        AppEntry("com.example.a", "MainActivity", 0L, "A"),
                        AppEntry("com.example.b", "MainActivity", 10L, "B")
                    )
                )
            )
        )

        val result = AppEntrySerialNormalizer.normalize(
            config = config,
            existingProfileSerials = setOf(0L, 10L),
            primarySerial = 0L,
            installedApps = emptyList()
        )
        assertSame(config, result)
    }

    @Test
    fun `remaps missing serial to unique matching profile and falls back to primary otherwise`() {
        val config = WidgetConfig(
            appWidgetId = 7,
            groups = listOf(
                AppGroup(
                    id = "g1",
                    name = "Restored",
                    apps = listOf(
                        // Valid existing serial stays untouched
                        AppEntry("com.example.valid", "Main", 10L, "Valid"),
                        // Missing serial, installed uniquely in new work profile (11L)
                        AppEntry("com.example.workonly", "WorkMain", 99L, "Work Only"),
                        // Missing serial, component missing, but package installed uniquely in 11L
                        AppEntry("com.example.renamed", "OldMain", 99L, "Renamed"),
                        // Missing serial, installed in BOTH 0L and 11L -> fallback to primarySerial (0L)
                        AppEntry("com.example.dual", "Main", 99L, "Dual"),
                        // Missing serial, not installed anywhere -> fallback to primarySerial (0L)
                        AppEntry("com.example.uninstalled", "Main", 99L, "Gone")
                    )
                )
            )
        )

        val installed = listOf(
            AvailableProfileApp("com.example.workonly", "WorkMain", 11L),
            AvailableProfileApp("com.example.renamed", "NewMain", 11L),
            AvailableProfileApp("com.example.dual", "Main", 0L),
            AvailableProfileApp("com.example.dual", "Main", 11L)
        )

        val result = AppEntrySerialNormalizer.normalize(
            config = config,
            existingProfileSerials = setOf(0L, 10L, 11L),
            primarySerial = 0L,
            installedApps = installed
        )

        val serials = result.groups.single().apps.map { it.userSerialNumber }
        assertEquals(listOf(10L, 11L, 11L, 0L, 0L), serials)
    }
}
