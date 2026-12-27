package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppIndexSectionsTest {

    @Test
    fun bucketForFoldsDiacriticsAndSymbols() {
        assertEquals('#', AppIndexSections.bucketFor("1Password"))
        assertEquals('#', AppIndexSections.bucketFor("*Notes"))
        assertEquals('E', AppIndexSections.bucketFor("Énergie"))
        assertEquals('A', AppIndexSections.bucketFor("alpha"))
        assertEquals('Z', AppIndexSections.bucketFor("Zebra"))
        assertEquals('#', AppIndexSections.bucketFor("   "))
    }

    @Test
    fun buildSectionOffsetsRecordsFirstIndexPerLetter() {
        val labels = listOf("123", "Alpha", "Amazon", "Bravo", "Éclair", "Zulu")
        val offsets = AppIndexSections.buildSectionOffsets(labels)
        assertEquals(0, offsets['#'])
        assertEquals(1, offsets['A'])
        assertEquals(3, offsets['B'])
        assertEquals(4, offsets['E'])
        assertEquals(5, offsets['Z'])
        assertNull(offsets['C'])
    }

    @Test
    fun resolveTargetIndexFallsBackToNearestPopulatedLetter() {
        val offsets = mapOf('#' to 0, 'A' to 1, 'D' to 4, 'M' to 8)
        assertEquals(1, AppIndexSections.resolveTargetIndex('A', offsets))
        assertEquals(4, AppIndexSections.resolveTargetIndex('B', offsets)) // searches forward to D
        assertEquals(8, AppIndexSections.resolveTargetIndex('Z', offsets)) // falls back backward to M
        assertNull(AppIndexSections.resolveTargetIndex('A', emptyMap()))
    }
}
