package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Collator
import java.util.Locale

class AppSearchEngineTest {

    private val collator = Collator.getInstance(Locale.US).apply {
        strength = Collator.PRIMARY
    }

    private val sampleApps = listOf(
        AppSearchEngine.Item(
            value = "yt",
            displayLabel = "YouTube",
            originalLabel = "YouTube",
            packageName = "com.google.android.youtube",
            categoryKeywords = AppSearchEngine.categoryKeywordsFor(2) // VIDEO
        ),
        AppSearchEngine.Item(
            value = "maps",
            displayLabel = "Google Maps",
            originalLabel = "Google Maps",
            packageName = "com.google.android.apps.maps",
            categoryKeywords = AppSearchEngine.categoryKeywordsFor(6) // MAPS
        ),
        AppSearchEngine.Item(
            value = "spotify",
            displayLabel = "Spotify",
            originalLabel = "Spotify",
            packageName = "com.spotify.music",
            categoryKeywords = AppSearchEngine.categoryKeywordsFor(1) // AUDIO
        ),
        AppSearchEngine.Item(
            value = "signal",
            displayLabel = "Signal",
            originalLabel = "Signal",
            packageName = "org.thoughtcrime.securesms",
            categoryKeywords = AppSearchEngine.categoryKeywordsFor(4) // SOCIAL
        ),
        AppSearchEngine.Item(
            value = "chess",
            displayLabel = "Chess",
            originalLabel = "Chess",
            packageName = "com.chess",
            categoryKeywords = AppSearchEngine.categoryKeywordsFor(0) // GAME
        )
    )

    @Test
    fun blankQuerySortsAlphabetically() {
        val result = AppSearchEngine.filterAndSort(sampleApps, "", collator).map { it.value }
        assertEquals(listOf("chess", "maps", "signal", "spotify", "yt"), result)
    }

    @Test
    fun exactAndPrefixMatchesRankFirst() {
        val result = AppSearchEngine.filterAndSort(sampleApps, "sig", collator).map { it.value }
        assertEquals("signal", result.first())
    }

    @Test
    fun acronymMatchesCamelCaseAndMultiWordNames() {
        val gm = AppSearchEngine.filterAndSort(sampleApps, "gm", collator).map { it.value }
        assertEquals("maps", gm.first())

        val yt = AppSearchEngine.filterAndSort(sampleApps, "yt", collator).map { it.value }
        assertEquals("yt", yt.first())
    }

    @Test
    fun subsequenceFuzzyMatchesSpotify() {
        val result = AppSearchEngine.filterAndSort(sampleApps, "spfy", collator).map { it.value }
        assertEquals(listOf("spotify"), result)
    }

    @Test
    fun packageAndCategoryKeywordsMatch() {
        val pkg = AppSearchEngine.filterAndSort(sampleApps, "securesms", collator).map { it.value }
        assertEquals(listOf("signal"), pkg)

        val cat = AppSearchEngine.filterAndSort(sampleApps, "game", collator).map { it.value }
        assertEquals(listOf("chess"), cat)

        val music = AppSearchEngine.filterAndSort(sampleApps, "music", collator).map { it.value }
        assertTrue(music.contains("spotify"))
    }

    @Test
    fun launchCountBreaksTiesBetweenEqualScores() {
        val tied = listOf(
            AppSearchEngine.Item("a", "Chat Alpha", "Chat Alpha", "com.a", launchCount = 1),
            AppSearchEngine.Item("b", "Chat Beta", "Chat Beta", "com.b", launchCount = 9)
        )
        val result = AppSearchEngine.filterAndSort(tied, "chat", collator).map { it.value }
        assertEquals(listOf("b", "a"), result)
    }

    @Test
    fun typoToleranceMatchesAntifavityToAntigravity() {
        val apps = listOf(
            AppSearchEngine.Item("ag", "Antigravity", "Antigravity", "com.google.antigravity"),
            AppSearchEngine.Item("cal", "Calendar", "Calendar", "com.google.calendar"),
            AppSearchEngine.Item("cam", "Camera", "Camera", "com.android.camera")
        )
        assertEquals(
            listOf("ag"),
            AppSearchEngine.filterAndSort(apps, "antifavity", collator).map { it.value }
        )
        assertEquals(
            listOf("ag"),
            AppSearchEngine.filterAndSort(apps, "antigravtiy", collator).map { it.value }
        )
        assertEquals(
            listOf("ag"),
            AppSearchEngine.filterAndSort(apps, "antifav", collator).map { it.value }
        )
        // Very short queries (<=2 chars) should not trigger loose typo matches
        assertTrue(AppSearchEngine.filterAndSort(apps, "zz", collator).isEmpty())
    }
}
