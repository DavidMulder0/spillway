package com.spillway.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewTest {

    private val addedDate = LocalDate.of(2026, 12, 25)
    private val sampleItem = WhatsNewItem(
        id = "feature_a",
        addedDate = addedDate,
        title = "What's new: Feature A",
        details = "Details for Feature A",
        destination = WhatsNewDestination.EDITOR_STYLE
    )

    @Test
    fun `item is active for exactly 7 days starting on addedDate`() {
        assertFalse(sampleItem.isActive(addedDate.minusDays(1), emptySet()))
        for (dayOffset in 0L..6L) {
            assertTrue(
                "Expected active on day +$dayOffset",
                sampleItem.isActive(addedDate.plusDays(dayOffset), emptySet())
            )
        }
        assertFalse(sampleItem.isActive(addedDate.plusDays(7), emptySet()))
    }

    @Test
    fun `dismissed item is never active even within 7-day window`() {
        assertFalse(sampleItem.isActive(addedDate, setOf("feature_a")))
        assertFalse(sampleItem.isActive(addedDate.plusDays(3), setOf("feature_a")))
    }

    @Test
    fun `activeItem skips dismissed entries and returns next active item`() {
        val older = sampleItem
        val newer = WhatsNewItem(
            id = "feature_b",
            addedDate = addedDate.plusDays(1),
            title = "What's new: Feature B",
            details = "Details for Feature B"
        )
        val catalog = listOf(older, newer)

        assertEquals(older, WhatsNewCatalog.activeItem(addedDate.plusDays(2), emptySet(), catalog))
        assertEquals(newer, WhatsNewCatalog.activeItem(addedDate.plusDays(2), setOf("feature_a"), catalog))
        assertNull(WhatsNewCatalog.activeItem(addedDate.plusDays(2), setOf("feature_a", "feature_b"), catalog))
    }

    @Test
    fun `default catalog includes styling improvements entry targeting style tab`() {
        val item = WhatsNewCatalog.items.single()
        assertEquals("styling_improvements_2026_12_v3", item.id)
        assertEquals(LocalDate.of(2026, 12, 25), item.addedDate)
        assertEquals(WhatsNewDestination.EDITOR_STYLE, item.destination)
        assertEquals(1, item.destination.editorTabIndex)
        assertTrue(item.isActive(LocalDate.of(2026, 12, 25), emptySet()))
        assertFalse(item.isActive(LocalDate.of(2027, 1, 1), emptySet()))
    }
}
