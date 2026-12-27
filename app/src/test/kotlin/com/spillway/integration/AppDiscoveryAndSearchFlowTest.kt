package com.spillway.integration

import com.spillway.data.AppIndexSections
import com.spillway.data.AppLaunchHistoryStore
import com.spillway.data.AppSearchEngine
import com.spillway.data.DefaultHiddenPackages
import com.spillway.data.HiddenAppsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Holistic end-to-end test covering the App List & Search overlay flow:
 * [DefaultHiddenPackages] + [HiddenAppsStore] (filtering bloatware while letting user overrides win)
 * -> [AppLaunchHistoryStore] (persisted launch count & recency across reloads)
 * -> [AppSearchEngine] (smart fuzzy/initials/typo search with launch-history tie-breaking)
 * -> [AppIndexSections] (diacritic-folded fast-scroll rail buckets and target lookup).
 */
class AppDiscoveryAndSearchFlowTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("spillway_discovery_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private data class FakeApp(
        val packageName: String,
        val activityName: String,
        val label: String,
        val userSerial: Long = 0L,
        val category: Int = -1
    ) {
        val uniqueKey: String = "$packageName/$activityName#$userSerial"
    }

    @Test
    fun hiddenDefaultsOverridesLaunchHistorySearchAndIndexRailWorkTogether() {
        val hiddenStore = HiddenAppsStore(File(tempDir, "hidden_apps.json"))
        val launchStore = AppLaunchHistoryStore(File(tempDir, "app_launch_history.json"))

        // Load real bundled default hidden packages asset from disk.
        val assetFile = File("src/main/assets/${DefaultHiddenPackages.ASSET_NAME}")
        val defaultHidden = if (assetFile.isFile) {
            DefaultHiddenPackages.parse(assetFile.readText(Charsets.UTF_8))
        } else {
            emptySet()
        }
        val sampleBloatPkg = defaultHidden.firstOrNull() ?: "com.miui.analytics"

        val installed = listOf(
            FakeApp("com.google.android.apps.maps", "MapsActivity", "Google Maps", category = 6),
            FakeApp("com.example.gm", "Main", "Golf Manager", category = 0),
            FakeApp("com.example.energie", "Main", "Énergie", category = 7),
            FakeApp("com.spotify.music", "Main", "Spotify", category = 1),
            FakeApp(sampleBloatPkg, "Main", "Vendor Bloat"),
            FakeApp("com.user.secret", "Main", "Private Notes", category = 7)
        )

        // User hides Private Notes, then explicitly unhides the sample bloatware package.
        hiddenStore.hide("com.user.secret/Main#0")
        hiddenStore.unhide("$sampleBloatPkg/Main#0")

        // Record launches for Golf Manager so it beats Google Maps on the ambiguous "gm" initials tie.
        launchStore.recordLaunch("com.example.gm/Main#0", nowMs = 1_000L)
        launchStore.recordLaunch("com.example.gm/Main#0", nowMs = 2_000L)
        launchStore.recordLaunch("com.google.android.apps.maps/MapsActivity#0", nowMs = 1_500L)

        // Re-instantiate stores from disk to verify persistence across process restarts.
        val reloadedHidden = HiddenAppsStore(File(tempDir, "hidden_apps.json")).loadState()
        val reloadedLaunches = AppLaunchHistoryStore(File(tempDir, "app_launch_history.json")).load()

        val visibleApps = installed.filterNot { app ->
            reloadedHidden.isEffectivelyHidden(app.uniqueKey, isAutoHidden = app.packageName in defaultHidden)
        }
        assertFalse(visibleApps.any { it.packageName == "com.user.secret" })
        assertTrue(visibleApps.any { it.packageName == sampleBloatPkg })

        val searchItems = visibleApps.map { app ->
            val stats = reloadedLaunches[app.uniqueKey]
            AppSearchEngine.Item(
                value = app,
                displayLabel = app.label,
                originalLabel = app.label,
                packageName = app.packageName,
                categoryKeywords = AppSearchEngine.categoryKeywordsFor(app.category),
                launchCount = stats?.count ?: 0,
                lastLaunchedMs = stats?.lastLaunchedMs ?: 0L
            )
        }

        // Empty query produces sorted list; verify fast-scroll rail buckets including diacritic folding.
        val sorted = AppSearchEngine.filterAndSort(searchItems, "")
        val labels = sorted.map { it.displayLabel }
        val offsets = AppIndexSections.buildSectionOffsets(labels)
        val energieIdx = AppIndexSections.resolveTargetIndex('E', offsets)
        assertNotNull(energieIdx)
        assertEquals("Énergie", labels[energieIdx!!])

        // Ambiguous initials query "gm" boosts Golf Manager (2 launches) above Google Maps (1 launch).
        val gmResults = AppSearchEngine.filterAndSort(searchItems, "gm")
        assertEquals("com.example.gm", gmResults.first().value.packageName)
        assertTrue(gmResults.any { it.value.packageName == "com.google.android.apps.maps" })

        // Fuzzy subsequence query "spfy" finds Spotify.
        val spfyResults = AppSearchEngine.filterAndSort(searchItems, "spfy")
        assertEquals("com.spotify.music", spfyResults.first().value.packageName)

        // Category query "music" finds Spotify.
        val musicResults = AppSearchEngine.filterAndSort(searchItems, "music")
        assertEquals("com.spotify.music", musicResults.first().value.packageName)
    }
}
