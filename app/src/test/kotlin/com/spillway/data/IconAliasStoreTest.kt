package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IconAliasStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun recordPick_persistsAndMovesMostRecentFirst() {
        val file = tempFolder.newFile("icon_aliases.json")
        val store = IconAliasStore(file)

        store.recordPick(IconAliasStore.appKey("org.thoughtcrime.securesms"), "signal_alt")
        store.recordPick(IconAliasStore.appKey("org.thoughtcrime.securesms"), "signal_dark")
        store.recordPick(IconAliasStore.appKey("org.thoughtcrime.securesms"), "signal_alt")

        assertEquals(
            listOf("signal_alt", "signal_dark"),
            store.getRecordedDrawables(IconAliasStore.appKey("org.thoughtcrime.securesms"))
        )

        // Reload from disk to verify persistence
        val reloaded = IconAliasStore(file)
        assertEquals(
            listOf("signal_alt", "signal_dark"),
            reloaded.getRecordedDrawables(IconAliasStore.appKey("org.thoughtcrime.securesms"))
        )
    }

    @Test
    fun recordPick_capsAtMaxAliasesPerKey() {
        val file = tempFolder.newFile("icon_aliases_cap.json")
        val store = IconAliasStore(file)
        val key = IconAliasStore.appKey("com.example.app")

        for (i in 1..15) {
            store.recordPick(key, "icon_$i")
        }

        val saved = store.getRecordedDrawables(key)
        assertEquals(IconAliasStore.MAX_ALIASES_PER_KEY, saved.size)
        assertEquals("icon_15", saved.first())
    }

    @Test
    fun findBestDrawableMatch_prefersExactThenNormalizedBase() {
        val available = setOf("signal", "signal_round", "whatsapp_alt", "calendar_default")

        assertEquals(
            "whatsapp_alt",
            IconAliasStore.findBestDrawableMatch(listOf("whatsapp_alt", "whatsapp"), available)
        )
        assertEquals(
            "signal",
            IconAliasStore.findBestDrawableMatch(listOf("signal_v2"), available)
        )
        assertNull(
            IconAliasStore.findBestDrawableMatch(listOf("nonexistent_app"), available)
        )
    }

    @Test
    fun suggestDrawables_ordersRecordedThenBaseThenLabelTokens() {
        val available = listOf(
            "random_app",
            "signal_classic",
            "signal_dark",
            "signal",
            "securesms_icon",
            "my_signal_alt"
        )

        val suggestions = IconAliasStore.suggestDrawables(
            availableDrawables = available,
            recordedNames = listOf("signal_dark", "signal_v2"),
            appLabel = "Signal",
            packageName = "org.thoughtcrime.securesms",
            maxResults = 10
        )

        assertEquals("signal_dark", suggestions[0])
        assertTrue(suggestions.indexOf("signal") in 1..2)
        assertTrue(suggestions.contains("signal_classic"))
        assertTrue(suggestions.contains("securesms_icon"))
        assertTrue(!suggestions.contains("random_app"))
    }
}
