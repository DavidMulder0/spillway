package com.spillway.model

import java.time.LocalDate

enum class WhatsNewDestination(val editorTabIndex: Int?) {
    NONE(null),
    EDITOR_APPS(0),
    EDITOR_STYLE(1),
    EDITOR_BEHAVIOR(2)
}

data class WhatsNewItem(
    val id: String,
    val addedDate: LocalDate,
    val title: String,
    val details: String,
    val destination: WhatsNewDestination = WhatsNewDestination.NONE,
    val durationDays: Long = DEFAULT_DURATION_DAYS
) {
    /**
     * Active for [durationDays] calendar days starting on [addedDate]
     * (inclusive of [addedDate], expiring at [addedDate] + [durationDays]),
     * unless the user has already dismissed [id].
     */
    fun isActive(today: LocalDate, dismissedIds: Set<String>): Boolean {
        if (id in dismissedIds) return false
        return !today.isBefore(addedDate) && today.isBefore(addedDate.plusDays(durationDays))
    }

    companion object {
        const val DEFAULT_DURATION_DAYS = 7L
    }
}

/**
 * Curated list of notable feature highlights shown directly on the widget.
 * Add a new entry with the date it was added; it automatically expires after 7 days
 * or as soon as the user dismisses it once.
 */
object WhatsNewCatalog {
    val items: List<WhatsNewItem> = listOf(
        WhatsNewItem(
            id = "styling_improvements_2026_12_v3",
            addedDate = LocalDate.of(2026, 12, 25),
            title = "What's new: Styling",
            details = "Improved styling support is now available:\n\n" +
                "• 5 system fonts & 8 bundled Google Fonts\n" +
                "• Custom HSL colors for text, titles, icons & notifications\n" +
                "• Adjustable widget padding\n" +
                "• New icon shape & style pickers\n" +
                "• Folder support",
            destination = WhatsNewDestination.EDITOR_STYLE
        )
    )

    fun findById(id: String): WhatsNewItem? = items.firstOrNull { it.id == id }

    fun activeItem(
        today: LocalDate,
        dismissedIds: Set<String>,
        catalog: List<WhatsNewItem> = items
    ): WhatsNewItem? = catalog.firstOrNull { it.isActive(today, dismissedIds) }
}
