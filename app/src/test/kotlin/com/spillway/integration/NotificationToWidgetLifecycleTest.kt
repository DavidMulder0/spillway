package com.spillway.integration

import android.app.Notification
import android.app.NotificationManager
import com.spillway.model.AppEntry
import com.spillway.model.AppGroup
import com.spillway.model.GroupDisplayMode
import com.spillway.model.PackageProfileKey
import com.spillway.model.ToneColor
import com.spillway.model.WidgetConfig
import com.spillway.model.WidgetSize
import com.spillway.notification.NotificationFilter
import com.spillway.notification.NotificationRepository
import com.spillway.notification.RawNotificationCandidate
import com.spillway.widget.WidgetRow
import com.spillway.widget.WidgetRowBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Holistic end-to-end test covering the core real-time widget experience:
 * Raw notifications -> [NotificationFilter] (strict filtering + deduplication)
 * -> [NotificationRepository] (diffing, 0ms optimistic tap dismissal, tombstone TTL, pending dismissals)
 * -> [WidgetRowBuilder] (partial collapse, single-quiet-app promotion, profile isolation, content-aware stableIds).
 */
class NotificationToWidgetLifecycleTest {

    private val baseTimeMs = 1_700_000_000_000L

    @Before
    fun setUp() {
        NotificationRepository.clearAll()
        NotificationRepository.drainPendingDismissals()
    }

    @After
    fun tearDown() {
        NotificationRepository.clearAll()
        NotificationRepository.drainPendingDismissals()
    }

    private fun collapsibleConfig() = WidgetConfig(
        appWidgetId = 1,
        groups = listOf(
            AppGroup(
                id = "social",
                name = "Social",
                displayMode = GroupDisplayMode.ICON_ROW,
                apps = listOf(
                    AppEntry("com.whatsapp", "Main", userSerialNumber = 0L, cachedLabel = "WhatsApp"),
                    AppEntry("com.whatsapp", "Main", userSerialNumber = 999L, cachedLabel = "WhatsApp Dual"),
                    AppEntry("org.signal", "Main", userSerialNumber = 0L, cachedLabel = "Signal")
                )
            )
        )
    )

    private fun candidate(
        key: String,
        pkg: String,
        userSerial: Long = 0L,
        title: String? = "Alex",
        body: String? = "Hey there",
        postTime: Long = baseTimeMs,
        flags: Int = 0,
        isOngoing: Boolean = false,
        category: String? = Notification.CATEGORY_MESSAGE,
        hasMediaSession: Boolean = false,
        importance: Int = NotificationManager.IMPORTANCE_HIGH,
        isAmbient: Boolean = false
    ) = RawNotificationCandidate(
        sbnKey = key,
        packageName = pkg,
        userSerialNumber = userSerial,
        postTime = postTime,
        flags = flags,
        isOngoing = isOngoing,
        category = category,
        hasMediaSession = hasMediaSession,
        importance = importance,
        isAmbient = isAmbient,
        rawTitle = title,
        rawConversationTitle = null,
        rawBody = body,
        autoCancel = true
    )

    @Test
    fun fullNotificationLifecycleExpandsCollapsesIsolatesProfilesAndGuardsTombstones() {
        val config = collapsibleConfig()

        // 1. Noisy / ineligible notifications + valid messaging notifications arrive together.
        val rawBatch1 = listOf(
            candidate("ongoing-wa", "com.whatsapp", title = "Backup", body = "Backing up…", isOngoing = true),
            candidate("summary-wa", "com.whatsapp", title = "WhatsApp", body = "2 messages", flags = Notification.FLAG_GROUP_SUMMARY),
            candidate("media-sig", "org.signal", title = "Voice note", body = "0:12", hasMediaSession = true),
            candidate("low-sig", "org.signal", title = "Sync", body = "Done", importance = NotificationManager.IMPORTANCE_MIN),
            candidate("wa-1", "com.whatsapp", userSerial = 0L, title = "Alex", body = "Lunch?", postTime = baseTimeMs + 100),
            // Exact duplicate content should be deduplicated.
            candidate("wa-1-dup", "com.whatsapp", userSerial = 0L, title = "Alex", body = "Lunch?", postTime = baseTimeMs + 90),
            // Dual App notification must stay isolated to serial 999L.
            candidate("wa-dual-1", "com.whatsapp", userSerial = 999L, title = "Work", body = "Standup", postTime = baseTimeMs + 200)
        )

        val summarized1 = NotificationFilter.filterAndSummarize(rawBatch1)
        val changed1 = NotificationRepository.updateSnapshot(summarized1, emptyMap(), nowMs = baseTimeMs)
        assertEquals(
            setOf(PackageProfileKey("com.whatsapp", 0L), PackageProfileKey("com.whatsapp", 999L)),
            changed1
        )

        // 2. Both WhatsApp copies are active -> only Signal remains quiet (1 quiet app),
        //    so Signal MUST be promoted to a labeled StandardAppRow (never an orphan icon).
        val rows1 = WidgetRowBuilder.buildRows(
            config = config,
            notifications = NotificationRepository.summaries.value,
            hasNotificationAccess = true,
            minWidthDp = 300,
            nowMs = baseTimeMs
        )
        val notifRows1 = rows1.filterIsInstance<WidgetRow.NotificationAppRow>()
        assertEquals(2, notifRows1.size)
        assertEquals(0L, notifRows1[0].app.userSerialNumber)
        assertEquals(1, notifRows1[0].notifications.size)
        assertEquals(999L, notifRows1[1].app.userSerialNumber)
        assertEquals("Standup", notifRows1[1].notifications.single().body)

        val loneQuiet = rows1.filterIsInstance<WidgetRow.StandardAppRow>().single()
        assertEquals("org.signal", loneQuiet.app.packageName)

        // 3. No-op sync with identical visible content reports zero changed keys (avoids IPC churn).
        val noOpChanges = NotificationRepository.updateSnapshot(summarized1, emptyMap(), nowMs = baseTimeMs + 10)
        assertTrue(noOpChanges.isEmpty())

        // 4. User taps the personal WhatsApp notification -> 0ms optimistic removal collapses it
        //    back with quiet Signal (2 quiet apps => packed into CollapsedIconsRow),
        //    while Dual App stays expanded.
        assertTrue(NotificationRepository.removeNotificationOptimistically("wa-1", nowMs = baseTimeMs + 50))
        NotificationRepository.enqueuePendingDismiss("wa-1")
        assertEquals(setOf("wa-1"), NotificationRepository.drainPendingDismissals())

        val rowsAfterTap = WidgetRowBuilder.buildRows(
            config = config,
            notifications = NotificationRepository.summaries.value,
            hasNotificationAccess = true,
            minWidthDp = 300,
            nowMs = baseTimeMs + 50
        )
        val remainingActive = rowsAfterTap.filterIsInstance<WidgetRow.NotificationAppRow>().single()
        assertEquals(999L, remainingActive.app.userSerialNumber)

        val collapsedAfterTap = rowsAfterTap.filterIsInstance<WidgetRow.CollapsedIconsRow>().single()
        assertEquals(listOf("com.whatsapp", "org.signal"), collapsedAfterTap.apps.map { it.packageName })

        // 5. A stale background sync arrives 200ms later still containing "wa-1":
        //    tombstone must prevent resurrecting it!
        val staleSyncChanges = NotificationRepository.updateSnapshot(summarized1, emptyMap(), nowMs = baseTimeMs + 250)
        assertTrue("Stale sync must not resurrect tombstoned notification", staleSyncChanges.isEmpty())

        // 6. After tombstone TTL expires (>2500ms), a genuinely new sync with "wa-1" is accepted again.
        val postTtlChanges = NotificationRepository.updateSnapshot(summarized1, emptyMap(), nowMs = baseTimeMs + 3_000)
        assertEquals(setOf(PackageProfileKey("com.whatsapp", 0L)), postTtlChanges)
    }

    @Test
    fun stableIdsChangeWheneverVisibleContentOrStyleChanges() {
        val baseConfig = collapsibleConfig().copy(size = WidgetSize.M, textColor = ToneColor.WHITE)
        val notifA = NotificationFilter.filterAndSummarize(
            listOf(candidate("k1", "com.whatsapp", title = "Alex", body = "First"))
        )
        val notifB = NotificationFilter.filterAndSummarize(
            listOf(candidate("k1", "com.whatsapp", title = "Alex", body = "Edited"))
        )

        val idA = WidgetRowBuilder.buildRows(baseConfig, notifA, true, 300, nowMs = baseTimeMs)
            .filterIsInstance<WidgetRow.NotificationAppRow>().single().stableId
        val idB = WidgetRowBuilder.buildRows(baseConfig, notifB, true, 300, nowMs = baseTimeMs)
            .filterIsInstance<WidgetRow.NotificationAppRow>().single().stableId
        val idSized = WidgetRowBuilder.buildRows(baseConfig.copy(size = WidgetSize.XL), notifA, true, 300, nowMs = baseTimeMs)
            .filterIsInstance<WidgetRow.NotificationAppRow>().single().stableId
        val idToned = WidgetRowBuilder.buildRows(baseConfig.copy(textColor = ToneColor.BLACK), notifA, true, 300, nowMs = baseTimeMs)
            .filterIsInstance<WidgetRow.NotificationAppRow>().single().stableId

        assertNotEquals("Body change must invalidate stableId", idA, idB)
        assertNotEquals("Size change must invalidate stableId", idA, idSized)
        assertNotEquals("Tone change must invalidate stableId", idA, idToned)
    }
}
