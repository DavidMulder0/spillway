package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IconPackFilterActionIconTest {

    @Test
    fun resolvesPreferredSearchAndAppsIcons() {
        val drawables = setOf(
            "voice_search",
            "search_widget",
            "ic_search",
            "google_search",
            "all_apps",
            "app_store",
            "apps_backup"
        )
        assertEquals("ic_search", IconPackFilter.resolveDefaultSearchDrawable(drawables))
        assertEquals("all_apps", IconPackFilter.resolveDefaultAppsDrawable(drawables))
    }

    @Test
    fun ignoresExcludedTermsWhenFallingBackToPrefix() {
        val searchOnlyVoice = setOf("ic_search_voice", "ic_search_mic")
        assertNull(IconPackFilter.resolveDefaultSearchDrawable(searchOnlyVoice))

        val appsOnlyStore = setOf("ic_apps_store", "ic_apps_backup")
        assertNull(IconPackFilter.resolveDefaultAppsDrawable(appsOnlyStore))
    }
}
