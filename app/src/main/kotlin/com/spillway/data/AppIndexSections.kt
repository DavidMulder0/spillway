package com.spillway.data

import java.text.Normalizer
import java.util.Locale

/**
 * Pure-JVM helper mapping sorted app labels into `#`, `A`–`Z` fast-scroll rail buckets.
 */
object AppIndexSections {

    val LETTERS: List<Char> = listOf('#') + ('A'..'Z').toList()

    /**
     * Returns the index letter bucket (`'#'` or `'A'..'Z'`) for [label],
     * folding diacritics (e.g. `"Énergie"` -> `'E'`).
     */
    fun bucketFor(label: String): Char {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return '#'
        val decomposed = Normalizer.normalize(trimmed.substring(0, 1), Normalizer.Form.NFD)
        val baseChar = decomposed.firstOrNull { ch ->
            Character.getType(ch) != Character.NON_SPACING_MARK.toInt()
        } ?: return '#'
        val upper = baseChar.uppercaseChar()
        return if (upper in 'A'..'Z') upper else '#'
    }

    /**
     * Builds a map from bucket letter -> first list index in [labels].
     */
    fun buildSectionOffsets(labels: List<String>): Map<Char, Int> {
        val offsets = LinkedHashMap<Char, Int>()
        for ((index, label) in labels.withIndex()) {
            val bucket = bucketFor(label)
            offsets.putIfAbsent(bucket, index)
        }
        return offsets
    }

    /**
     * Finds the best list index to jump to when the user scrubs [letter].
     * Exact match wins; otherwise returns the nearest populated letter (preferring forward,
     * falling back to backward if scrubbing past the last populated letter).
     */
    fun resolveTargetIndex(letter: Char, offsets: Map<Char, Int>): Int? {
        if (offsets.isEmpty()) return null
        offsets[letter]?.let { return it }

        val targetPos = LETTERS.indexOf(letter)
        if (targetPos < 0) return offsets.values.firstOrNull()

        // Search forward first so scrubbing down moves toward upcoming items.
        for (i in (targetPos + 1) until LETTERS.size) {
            offsets[LETTERS[i]]?.let { return it }
        }
        for (i in (targetPos - 1) downTo 0) {
            offsets[LETTERS[i]]?.let { return it }
        }
        return offsets.values.firstOrNull()
    }

    fun normalizeLetter(ch: Char): Char {
        val upper = ch.toString().uppercase(Locale.ROOT).firstOrNull() ?: return '#'
        return if (upper in 'A'..'Z') upper else '#'
    }
}
