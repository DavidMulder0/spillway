package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconPackFilterTest {

    @Test
    fun `parses items, calendars, masking assets, and scale from appfilter xml`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <!-- Ignored comment with <item component="ComponentInfo{fake/fake}" drawable="nope"/> -->
                <iconback img1="back_a" img2="back_b" />
                <iconmask img1="mask_round" />
                <iconupon img1="upon_gloss" />
                <scale factor="0.78" />

                <item component="ComponentInfo{com.example.mail/com.example.mail.MainActivity}" drawable="mail_icon" />
                <item component="ComponentInfo{com.example.short/.Home}" drawable="short_icon" />
                <item component="ComponentInfo{com.example.mail/com.example.mail.MainActivity}" drawable="mail_duplicate_ignored" />

                <calendar component="ComponentInfo{com.google.android.calendar/com.android.calendar.AllInOneActivity}" prefix="calendar_" />
            </resources>
        """.trimIndent()

        val filter = IconPackFilter.parse(xml)
        assertEquals(setOf("mail_icon", "short_icon", "mail_duplicate_ignored"), filter.allDrawableNames)

        assertEquals(
            "mail_icon",
            filter.resolveDrawableName("com.example.mail", "com.example.mail.MainActivity")
        )
        // Package fallback when activity class changed
        assertEquals(
            "mail_icon",
            filter.resolveDrawableName("com.example.mail", "com.example.mail.OtherActivity")
        )
        // Normalized relative activity class name
        assertEquals(
            "short_icon",
            filter.resolveDrawableName("com.example.short", "com.example.short.Home")
        )
        // Dynamic calendar appends day of month
        assertEquals(
            "calendar_20",
            filter.resolveDrawableName(
                "com.google.android.calendar",
                "com.android.calendar.AllInOneActivity",
                dayOfMonth = 20
            )
        )
        // Unknown package returns null
        assertNull(filter.resolveDrawableName("com.unknown.app", "com.unknown.app.Main"))

        // Masking metadata
        assertTrue(filter.hasMaskingAssets)
        assertEquals(listOf("back_a", "back_b"), filter.iconBacks)
        assertEquals("mask_round", filter.iconMask)
        assertEquals("upon_gloss", filter.iconUpon)
        assertEquals(0.78f, filter.iconScale, 0.001f)
    }

    @Test
    fun `handles blank and malformed xml gracefully`() {
        val empty = IconPackFilter.parse("")
        assertNull(empty.resolveDrawableName("com.a", "com.a.Main"))
        assertEquals(1f, empty.iconScale, 0.001f)

        val broken = IconPackFilter.parse(
            """<resources><item component="bad" drawable="x"/><item component="ComponentInfo{com.ok/com.ok.Main}" drawable='ok_icon'/>"""
        )
        assertEquals("ok_icon", broken.resolveDrawableName("com.ok", "com.ok.Main"))
    }

    @Test
    fun `parseDrawableXml extracts folder category drawables and all drawables`() {
        val xml = """
            <resources>
                <category title="Apps" />
                <item drawable="mail_icon" />
                <category title="Folders" />
                <item drawable="folder_blue" />
                <item drawable="folder" />
                <category title="System" />
                <item drawable="settings_icon" />
            </resources>
        """.trimIndent()

        val (all, folders) = IconPackFilter.parseDrawableXml(xml)
        assertEquals(setOf("folder", "folder_blue", "mail_icon", "settings_icon"), all)
        assertEquals(listOf("folder_blue", "folder"), folders)
    }

    @Test
    fun `resolveDefaultFolderDrawable prefers exact names then category then prefix`() {
        assertEquals(
            "ic_folder",
            IconPackFilter.resolveDefaultFolderDrawable(
                folderCategoryDrawables = listOf("folder_custom_long"),
                allDrawables = setOf("mail", "ic_folder", "folder_sync")
            )
        )
        assertEquals(
            "custom_dir",
            IconPackFilter.resolveDefaultFolderDrawable(
                folderCategoryDrawables = listOf("folder_music_player", "custom_dir"),
                allDrawables = setOf("mail")
            )
        )
        assertEquals(
            "folder_work",
            IconPackFilter.resolveDefaultFolderDrawable(
                folderCategoryDrawables = emptyList(),
                allDrawables = setOf("folder_sync", "folder_work", "folder_entertainment")
            )
        )
        assertNull(
            IconPackFilter.resolveDefaultFolderDrawable(
                folderCategoryDrawables = emptyList(),
                allDrawables = setOf("mail", "camera", "browser")
            )
        )
    }
}
