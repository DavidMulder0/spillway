package com.spillway.data

import android.content.Context
import com.spillway.model.WhatsNewCatalog
import com.spillway.model.WhatsNewItem
import java.time.LocalDate

/**
 * Tracks dismissed "What's new" indicator IDs across all widgets.
 * Once a user dismisses an entry on any widget, it stays dismissed everywhere.
 */
object WhatsNewStore {
    private const val PREFS_NAME = "spillway_whats_new_prefs"
    private const val KEY_DISMISSED_IDS = "dismissed_ids"

    fun getDismissedIds(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_DISMISSED_IDS, null)?.toSet().orEmpty()
    }

    fun dismiss(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = prefs.getStringSet(KEY_DISMISSED_IDS, null)?.toMutableSet() ?: HashSet()
        if (updated.add(id)) {
            prefs.edit().putStringSet(KEY_DISMISSED_IDS, updated).apply()
        }
    }

    fun getActiveItem(
        context: Context,
        today: LocalDate = LocalDate.now()
    ): WhatsNewItem? = WhatsNewCatalog.activeItem(
        today = today,
        dismissedIds = getDismissedIds(context)
    )
}
