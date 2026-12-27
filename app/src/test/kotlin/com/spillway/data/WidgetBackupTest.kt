package com.spillway.data

import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.IconOverride
import com.spillway.model.IconStyle
import com.spillway.model.NetworkCondition
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetBackground
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetBackupTest {

    @Test
    fun `round-trips multiple widget configs with all settings preserved`() {
        val widgets = listOf(
            WidgetConfig(
                appWidgetId = 1,
                textColor = ToneColor.BLACK,
                dropShadow = false,
                background = WidgetBackground.TRANSLUCENT,
                size = WidgetSize.L,
                alignment = WidgetAlignment.RIGHT,
                iconStyle = IconStyle.IconPack("com.example.pack"),
                groups = listOf(
                    AppGroup(
                        id = "g1",
                        name = "Daily",
                        isCollapsible = true,
                        visibleOnNetworks = setOf(NetworkCondition.WIFI),
                        apps = listOf(
                            AppEntry(
                                packageName = "com.example.chat",
                                activityName = "com.example.chat.Main",
                                userSerialNumber = 10L,
                                cachedLabel = "Chat",
                                iconOverride = IconOverride("com.example.pack", "chat_alt"),
                                customLabel = "Messages",
                                maxNotifications = 5
                            )
                        )
                    )
                )
            ),
            WidgetConfig(
                appWidgetId = 2,
                textColor = ToneColor.WHITE,
                size = WidgetSize.S,
                groups = emptyList()
            )
        )

        val hiddenState = HiddenAppsState(
            hiddenKeys = setOf("com.example.hidden/Main#0"),
            unhiddenKeys = setOf("com.example.pack/Main#0")
        )
        val encoded = WidgetBackupCodec.encode(
            widgets,
            exportedAtEpochMs = 1_700_000_000_000L,
            hiddenApps = hiddenState
        )
        val decoded = WidgetBackupCodec.decode(encoded).getOrThrow()

        assertEquals(WidgetBackup.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(1_700_000_000_000L, decoded.exportedAtEpochMs)
        assertEquals(widgets, decoded.widgets)
        assertEquals(hiddenState, decoded.hiddenApps)
    }

    @Test
    fun `rejects malformed json missing widgets key and unsupported schema versions`() {
        assertTrue(WidgetBackupCodec.decode("{not-json").isFailure)
        assertTrue(WidgetBackupCodec.decode("[]").isFailure)
        assertTrue(WidgetBackupCodec.decode("""{"foo":"bar"}""").isFailure)
        assertTrue(WidgetBackupCodec.decode("""{"schemaVersion":99,"widgets":[]}""").isFailure)
        assertTrue(WidgetBackupCodec.decode("""{"schemaVersion":0,"widgets":[]}""").isFailure)
    }
}
