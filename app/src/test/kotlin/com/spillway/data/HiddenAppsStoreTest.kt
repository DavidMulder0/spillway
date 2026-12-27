package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class HiddenAppsStoreTest {

    @Test
    fun hidesAndUnhidesIndependentlyAcrossProfiles() {
        val dir = createTempDirectory("spillway-hidden-test").toFile()
        try {
            val store = HiddenAppsStore(File(dir, HiddenAppsStore.FILE_NAME))
            val mainKey = "com.example/MainActivity#0"
            val workKey = "com.example/MainActivity#999"

            assertTrue(store.load().isEmpty())
            store.hide(mainKey)
            assertTrue(store.isHidden(mainKey))
            assertFalse(store.isHidden(workKey))

            val reloaded = HiddenAppsStore(File(dir, HiddenAppsStore.FILE_NAME))
            assertEquals(setOf(mainKey), reloaded.load())

            reloaded.unhide(mainKey)
            assertFalse(reloaded.isHidden(mainKey))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun explicitUnhideOverridesDynamicAutoHideDefault() {
        val dir = createTempDirectory("spillway-autohide-test").toFile()
        try {
            val store = HiddenAppsStore(File(dir, HiddenAppsStore.FILE_NAME))
            val packKey = "com.example.iconpack/MainActivity#0"

            // Initially auto-hidden
            assertTrue(store.loadState().isEffectivelyHidden(packKey, isAutoHidden = true))

            // User explicitly unhides -> stays visible even though it's still an icon pack
            val afterUnhide = store.unhide(packKey)
            assertFalse(afterUnhide.isEffectivelyHidden(packKey, isAutoHidden = true))

            // Persists across reload
            val reloaded = HiddenAppsStore(File(dir, HiddenAppsStore.FILE_NAME)).loadState()
            assertFalse(reloaded.isEffectivelyHidden(packKey, isAutoHidden = true))

            // User explicitly re-hides -> hidden again
            val afterRehide = store.hide(packKey)
            assertTrue(afterRehide.isEffectivelyHidden(packKey, isAutoHidden = true))
        } finally {
            dir.deleteRecursively()
        }
    }
}
