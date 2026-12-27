package com.spillway.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * Pure-JVM smart fuzzy search engine for the App List overlay.
 *
 * Matching priority:
 * 1. Exact display/original label match
 * 2. Label prefix match
 * 3. Word-boundary prefix match (e.g. "maps" -> "Google Maps")
 * 4. Acronym / initials match (e.g. "gm" -> "Google Maps", "yt" -> "YouTube")
 * 5. Substring match inside label
 * 6. Ordered subsequence fuzzy match (e.g. "spfy" -> "Spotify", "ntgrvty" -> "Antigravity")
 * 7. Typo-tolerant Damerau–Levenshtein fuzzy match (e.g. "antifavity" -> "Antigravity")
 * 8. Package name segment match
 * 9. Category keyword match (e.g. "game", "social", "music")
 */
object AppSearchEngine {

    data class Item<T>(
        val value: T,
        val displayLabel: String,
        val originalLabel: String,
        val packageName: String,
        val categoryKeywords: List<String> = emptyList(),
        val launchCount: Int = 0,
        val lastLaunchedMs: Long = 0L
    )

    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val CAMEL_SPLIT_REGEX = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

    fun categoryKeywordsFor(androidCategory: Int): List<String> = when (androidCategory) {
        0 -> listOf("game", "games", "gaming")                   // CATEGORY_GAME
        1 -> listOf("audio", "music", "sound", "podcast")        // CATEGORY_AUDIO
        2 -> listOf("video", "movie", "movies", "stream")        // CATEGORY_VIDEO
        3 -> listOf("image", "images", "photo", "photos", "gallery") // CATEGORY_IMAGE
        4 -> listOf("social", "chat", "message", "messaging")    // CATEGORY_SOCIAL
        5 -> listOf("news", "reading", "article", "articles")    // CATEGORY_NEWS
        6 -> listOf("maps", "map", "navigation", "gps")          // CATEGORY_MAPS
        7 -> listOf("productivity", "work", "office", "notes")   // CATEGORY_PRODUCTIVITY
        8 -> listOf("accessibility", "assist", "a11y")           // CATEGORY_ACCESSIBILITY
        else -> emptyList()
    }

    fun <T> filterAndSort(
        items: List<Item<T>>,
        rawQuery: String,
        collator: Collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }
    ): List<Item<T>> {
        val query = normalize(rawQuery)
        if (query.isEmpty()) {
            return items.sortedWith { a, b ->
                val cmp = collator.compare(a.displayLabel, b.displayLabel)
                if (cmp != 0) cmp else a.packageName.compareTo(b.packageName)
            }
        }

        val compactQuery = query.replace(" ", "")
        return items.mapNotNull { item ->
            val score = score(item, query, compactQuery) ?: return@mapNotNull null
            ScoredItem(item, score)
        }.sortedWith { a, b ->
            val scoreCmp = b.score.compareTo(a.score)
            if (scoreCmp != 0) return@sortedWith scoreCmp
            val countCmp = b.item.launchCount.compareTo(a.item.launchCount)
            if (countCmp != 0) return@sortedWith countCmp
            val recencyCmp = b.item.lastLaunchedMs.compareTo(a.item.lastLaunchedMs)
            if (recencyCmp != 0) return@sortedWith recencyCmp
            val nameCmp = collator.compare(a.item.displayLabel, b.item.displayLabel)
            if (nameCmp != 0) nameCmp else a.item.packageName.compareTo(b.item.packageName)
        }.map { it.item }
    }

    fun <T> score(item: Item<T>, rawQuery: String): Int? {
        val query = normalize(rawQuery)
        if (query.isEmpty()) return 0
        return score(item, query, query.replace(" ", ""))
    }

    private fun <T> score(item: Item<T>, query: String, compactQuery: String): Int? {
        val displayScore = scoreLabel(item.displayLabel, query, compactQuery)
        val originalScore = if (item.originalLabel != item.displayLabel) {
            scoreLabel(item.originalLabel, query, compactQuery)?.let { (it - 8).coerceAtLeast(1) }
        } else {
            null
        }
        val packageScore = scorePackage(item.packageName, compactQuery)
        val categoryScore = scoreCategory(item.categoryKeywords, query)

        val base = listOfNotNull(displayScore, originalScore, packageScore, categoryScore).maxOrNull()
            ?: return null

        // Subtle launch-count bonus that never lets a weak match overtake a stronger match tier.
        val usageBoost = item.launchCount.coerceIn(0, 12) * 2
        return base + usageBoost
    }

    private fun scoreLabel(rawLabel: String, query: String, compactQuery: String): Int? {
        val label = normalize(rawLabel)
        if (label.isEmpty()) return null
        val compactLabel = label.replace(" ", "")

        if (label == query || compactLabel == compactQuery) {
            return 1000
        }

        if (label.startsWith(query) || compactLabel.startsWith(compactQuery)) {
            val ratioBonus = ((compactQuery.length.toFloat() / compactLabel.length.coerceAtLeast(1)) * 60f).toInt()
            return 850 + ratioBonus
        }

        val words = splitWords(rawLabel)
        if (words.any { it.startsWith(query) || it.startsWith(compactQuery) }) {
            return 700
        }

        val acronym = buildString {
            for (word in words) {
                if (word.isNotEmpty()) append(word[0])
            }
        }
        if (compactQuery.length >= 2 && acronym.startsWith(compactQuery)) {
            return 600 + (compactQuery.length * 10).coerceAtMost(40)
        }

        val substringIdx = label.indexOf(query).takeIf { it >= 0 }
            ?: compactLabel.indexOf(compactQuery)
        if (substringIdx >= 0) {
            val posPenalty = substringIdx.coerceAtMost(40)
            return 500 - posPenalty
        }

        if (compactQuery.length >= 2) {
            val fuzzy = subsequenceScore(compactLabel, compactQuery)
            if (fuzzy != null) return fuzzy
        }

        if (compactQuery.length >= 3) {
            val typo = typoFuzzyScore(compactLabel, words, compactQuery)
            if (typo != null) return typo
        }

        return null
    }

    /**
     * Damerau–Levenshtein typo-tolerant match against:
     * - the full compact label
     * - individual words in the label
     * - prefixes of the compact label / words (so mid-word typos like "antifav" still match "Antigravity")
     */
    private fun typoFuzzyScore(
        compactLabel: String,
        words: List<String>,
        query: String
    ): Int? {
        val maxDist = when {
            query.length <= 4 -> 1
            query.length <= 7 -> 2
            else -> (query.length / 3).coerceIn(2, 3)
        }

        var bestDist = Int.MAX_VALUE
        var bestLengthBonus = 0

        fun checkCandidate(candidate: String, isPrefix: Boolean) {
            if (candidate.isEmpty()) return
            if (kotlin.math.abs(candidate.length - query.length) > maxDist) return
            val dist = damerauLevenshtein(query, candidate, maxDist)
            if (dist <= maxDist) {
                val penalty = if (isPrefix) 1 else 0
                val effective = dist * 2 + penalty
                if (effective < bestDist) {
                    bestDist = effective
                    bestLengthBonus = (query.length.toFloat() / candidate.length.coerceAtLeast(1) * 30f).toInt()
                }
            }
        }

        checkCandidate(compactLabel, isPrefix = false)
        if (compactLabel.length > query.length) {
            val startLen = (query.length - 1).coerceAtLeast(1)
            val endLen = (query.length + 1).coerceAtMost(compactLabel.length)
            for (len in startLen..endLen) {
                checkCandidate(compactLabel.substring(0, len), isPrefix = true)
            }
        }

        for (word in words) {
            if (word == compactLabel) continue
            checkCandidate(word, isPrefix = false)
            if (word.length > query.length) {
                val startLen = (query.length - 1).coerceAtLeast(1)
                val endLen = (query.length + 1).coerceAtMost(word.length)
                for (len in startLen..endLen) {
                    checkCandidate(word.substring(0, len), isPrefix = true)
                }
            }
        }

        if (bestDist == Int.MAX_VALUE) return null
        val realEdits = bestDist / 2
        val prefixPenalty = (bestDist % 2) * 12
        return (360 - realEdits * 40 - prefixPenalty + bestLengthBonus).coerceIn(230, 390)
    }

    /**
     * Optimal string alignment (restricted Damerau–Levenshtein) distance with early exit at [maxDist].
     * Counts substitutions, insertions, deletions, and adjacent transpositions as cost 1.
     */
    private fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
        val m = a.length
        val n = b.length
        if (kotlin.math.abs(m - n) > maxDist) return maxDist + 1

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j

        for (i in 1..m) {
            var rowMin = Int.MAX_VALUE
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var cell = minOf(
                    dp[i - 1][j] + 1,      // deletion
                    dp[i][j - 1] + 1,      // insertion
                    dp[i - 1][j - 1] + cost // substitution
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    cell = minOf(cell, dp[i - 2][j - 2] + 1) // transposition
                }
                dp[i][j] = cell
                if (cell < rowMin) rowMin = cell
            }
            if (rowMin > maxDist) return maxDist + 1
        }
        return dp[m][n]
    }

    private fun scorePackage(packageName: String, compactQuery: String): Int? {
        if (compactQuery.length < 2) return null
        val pkgLower = packageName.lowercase(Locale.ROOT)
        val segments = pkgLower.split('.', '_', '-').filter { it.isNotEmpty() }
        if (segments.any { it.startsWith(compactQuery) }) {
            return 220
        }
        if (pkgLower.contains(compactQuery)) {
            return 180
        }
        return null
    }

    private fun scoreCategory(keywords: List<String>, query: String): Int? {
        if (query.length < 2 || keywords.isEmpty()) return null
        if (keywords.any { it == query }) return 140
        if (keywords.any { it.startsWith(query) }) return 120
        return null
    }

    private fun subsequenceScore(target: String, query: String): Int? {
        var tIdx = 0
        var qIdx = 0
        var totalGap = 0
        var lastMatch = -1

        while (tIdx < target.length && qIdx < query.length) {
            if (target[tIdx] == query[qIdx]) {
                if (lastMatch >= 0) {
                    totalGap += (tIdx - lastMatch - 1)
                }
                lastMatch = tIdx
                qIdx++
            }
            tIdx++
        }

        if (qIdx != query.length) return null
        // Allow reasonably loose skips (e.g. "whtsp" -> "WhatsApp") without spamming unrelated apps.
        if (totalGap > query.length * 4 + 5) return null
        return (430 - totalGap * 10).coerceIn(300, 430)
    }

    private fun splitWords(raw: String): List<String> =
        raw.replace(CAMEL_SPLIT_REGEX, " ")
            .let { normalize(it) }
            .split(NON_ALNUM_REGEX)
            .filter { it.isNotEmpty() }

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        val stripped = buildString(decomposed.length) {
            for (ch in decomposed) {
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                    append(ch)
                }
            }
        }
        return stripped
            .lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, " ")
            .trim()
    }

    private data class ScoredItem<T>(
        val item: Item<T>,
        val score: Int
    )
}
