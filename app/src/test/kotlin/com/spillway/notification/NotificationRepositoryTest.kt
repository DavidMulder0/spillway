package com.spillway.notification

import com.spillway.model.PackageProfileKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRepositoryTest {

    @After
    fun tearDown() {
        NotificationRepository.clearAll()
    }

    @Test
    fun `one-by-one optimistic dismissal promotes overflow items, collapses to empty immediately, and blocks stale sync resurrection`() {
        val photosKey = PackageProfileKey("com.google.android.apps.photos", 0L)
        val initialNotifs = (1..11).map { idx ->
            FilteredNotification(
                sbnKey = "photos_$idx",
                title = "New Photo $idx",
                body = "Shared in album",
                postTime = (12 - idx) * 1000L,
                autoCancel = false // Even without FLAG_AUTO_CANCEL!
            )
        }
        val initialMap = mapOf(
            photosKey to AppNotificationSummary(allNotifications = initialNotifs)
        )
        val targets = initialNotifs.associate { n ->
            n.sbnKey to NotificationActionTarget(
                sbnKey = n.sbnKey,
                contentIntent = null,
                autoCancel = false,
                isClearable = true
            )
        }

        NotificationRepository.updateSnapshot(initialMap, targets, nowMs = 10_000L)
        assertEquals(11, NotificationRepository.summaries.value[photosKey]?.totalCount)
        assertEquals(10, NotificationRepository.summaries.value[photosKey]?.topNotifications?.size)

        // Click #1: photos_1 removed immediately; 11th notification (photos_11) promotes into slot 10!
        assertTrue(NotificationRepository.removeNotificationOptimistically("photos_1", nowMs = 10_100L))
        assertEquals(
            (2..11).map { "photos_$it" },
            NotificationRepository.summaries.value[photosKey]?.topNotifications?.map { it.sbnKey }
        )

        // Click #2..#10
        for (i in 2..10) {
            assertTrue(NotificationRepository.removeNotificationOptimistically("photos_$i", nowMs = 10_100L + i * 10L))
        }
        assertEquals(
            listOf("photos_11"),
            NotificationRepository.summaries.value[photosKey]?.topNotifications?.map { it.sbnKey }
        )

        // Click #11 (last notification): Photos immediately disappears from active summaries
        assertTrue(NotificationRepository.removeNotificationOptimistically("photos_11", nowMs = 10_400L))
        assertFalse(NotificationRepository.summaries.value.containsKey(photosKey))
        assertNull(NotificationRepository.getActionTarget("photos_11"))

        // If an in-flight background sync arrives 50ms later still carrying photos_11, tombstone blocks resurrection!
        NotificationRepository.updateSnapshot(initialMap, targets, nowMs = 10_450L)
        assertFalse(NotificationRepository.summaries.value.containsKey(photosKey))

        // Once tombstone expires (>2500ms later), new notifications with that key can appear again
        NotificationRepository.updateSnapshot(initialMap, targets, nowMs = 15_000L)
        assertEquals(11, NotificationRepository.summaries.value[photosKey]?.totalCount)
    }

    @Test
    fun `updateSnapshot detects changes in notification slot 10`() {
        val chatKey = PackageProfileKey("com.example.chat", 0L)
        val initialNotifs = (1..10).map { idx ->
            FilteredNotification("c$idx", "Sender $idx", "Msg $idx", postTime = (11 - idx) * 1_000L, autoCancel = true)
        }
        val initial = mapOf(chatKey to AppNotificationSummary(allNotifications = initialNotifs))
        NotificationRepository.updateSnapshot(initial, emptyMap(), nowMs = 1_000L)

        val updatedSlot10 = initialNotifs.toMutableList().apply {
            this[9] = this[9].copy(body = "Edited tenth message")
        }
        val updated = mapOf(chatKey to AppNotificationSummary(allNotifications = updatedSlot10))
        assertEquals(setOf(chatKey), NotificationRepository.updateSnapshot(updated, emptyMap(), nowMs = 1_100L))
    }

    @Test
    fun `updateSnapshot returns only packages with widget-visible changes`() {
        val chatKey = PackageProfileKey("com.example.chat", 0L)
        val mailKey = PackageProfileKey("com.example.mail", 0L)

        val chatNotif = FilteredNotification("c1", "Alice", "Hello", postTime = 1_000L, autoCancel = true)
        val mailNotif = FilteredNotification("m1", "Inbox", "Welcome", postTime = 2_000L, autoCancel = true)

        val initial = mapOf(
            chatKey to AppNotificationSummary(listOf(chatNotif)),
            mailKey to AppNotificationSummary(listOf(mailNotif))
        )

        // First insert reports both keys changed
        assertEquals(setOf(chatKey, mailKey), NotificationRepository.updateSnapshot(initial, emptyMap(), nowMs = 1_000L))

        // Identical snapshot returns empty set (no widget IPC needed)
        assertEquals(emptySet<PackageProfileKey>(), NotificationRepository.updateSnapshot(initial, emptyMap(), nowMs = 1_100L))

        // Metadata-only change (postTime/autoCancel) still returns empty set
        val metadataOnly = mapOf(
            chatKey to AppNotificationSummary(listOf(chatNotif.copy(postTime = 9_999L, autoCancel = false))),
            mailKey to AppNotificationSummary(listOf(mailNotif))
        )
        assertEquals(emptySet<PackageProfileKey>(), NotificationRepository.updateSnapshot(metadataOnly, emptyMap(), nowMs = 1_200L))

        // Body change on chat only reports chatKey
        val chatUpdated = mapOf(
            chatKey to AppNotificationSummary(listOf(chatNotif.copy(body = "Are you free?"))),
            mailKey to AppNotificationSummary(listOf(mailNotif))
        )
        assertEquals(setOf(chatKey), NotificationRepository.updateSnapshot(chatUpdated, emptyMap(), nowMs = 1_300L))

        // Removing mail only reports mailKey
        val mailRemoved = mapOf(
            chatKey to AppNotificationSummary(listOf(chatNotif.copy(body = "Are you free?")))
        )
        assertEquals(setOf(mailKey), NotificationRepository.updateSnapshot(mailRemoved, emptyMap(), nowMs = 1_400L))
    }

    @Test
    fun `removeNotificationsOptimistically clears batch and tombstones against stale sync`() {
        val chatKey = PackageProfileKey("com.example.chat", 0L)
        val n1 = FilteredNotification("c1", "Alice", "One", postTime = 3_000L, autoCancel = true)
        val n2 = FilteredNotification("c2", "Bob", "Two", postTime = 2_000L, autoCancel = true)
        val n3 = FilteredNotification("c3", "Cara", "Three", postTime = 1_000L, autoCancel = true)
        val initial = mapOf(chatKey to AppNotificationSummary(listOf(n1, n2, n3)))
        NotificationRepository.updateSnapshot(initial, emptyMap(), nowMs = 1_000L)

        assertTrue(NotificationRepository.removeNotificationsOptimistically(listOf("c1", "c2"), nowMs = 1_100L))
        val remaining = NotificationRepository.summaries.value[chatKey]?.allNotifications?.map { it.sbnKey }
        assertEquals(listOf("c3"), remaining)

        // Stale sync within tombstone window must not resurrect c1/c2
        NotificationRepository.updateSnapshot(initial, emptyMap(), nowMs = 1_500L)
        assertEquals(
            listOf("c3"),
            NotificationRepository.summaries.value[chatKey]?.allNotifications?.map { it.sbnKey }
        )
    }
}
