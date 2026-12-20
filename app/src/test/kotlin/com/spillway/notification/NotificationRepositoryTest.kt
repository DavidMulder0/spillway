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
        val initialNotifs = (1..4).map { idx ->
            FilteredNotification(
                sbnKey = "photos_$idx",
                title = "New Photo $idx",
                body = "Shared in album",
                postTime = (5 - idx) * 1000L,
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
        assertEquals(4, NotificationRepository.summaries.value[photosKey]?.totalCount)
        assertEquals(3, NotificationRepository.summaries.value[photosKey]?.topNotifications?.size)

        // Click #1: photos_1 removed immediately; 4th notification (photos_4) promotes into top 3!
        assertTrue(NotificationRepository.removeNotificationOptimistically("photos_1", nowMs = 10_100L))
        assertEquals(
            listOf("photos_2", "photos_3", "photos_4"),
            NotificationRepository.summaries.value[photosKey]?.topNotifications?.map { it.sbnKey }
        )

        // Click #2 & #3
        assertTrue(NotificationRepository.removeNotificationOptimistically("photos_2", nowMs = 10_200L))
        assertTrue(NotificationRepository.removeNotificationOptimistically("photos_3", nowMs = 10_300L))
        assertEquals(
            listOf("photos_4"),
            NotificationRepository.summaries.value[photosKey]?.topNotifications?.map { it.sbnKey }
        )

        // Click #4 (last notification): Photos immediately disappears from active summaries
        assertTrue(NotificationRepository.removeNotificationOptimistically("photos_4", nowMs = 10_400L))
        assertFalse(NotificationRepository.summaries.value.containsKey(photosKey))
        assertNull(NotificationRepository.getActionTarget("photos_4"))

        // If an in-flight background sync arrives 50ms later still carrying photos_4, tombstone blocks resurrection!
        NotificationRepository.updateSnapshot(initialMap, targets, nowMs = 10_450L)
        assertFalse(NotificationRepository.summaries.value.containsKey(photosKey))

        // Once tombstone expires (>2500ms later), new notifications with that key can appear again
        NotificationRepository.updateSnapshot(initialMap, targets, nowMs = 15_000L)
        assertEquals(4, NotificationRepository.summaries.value[photosKey]?.totalCount)
    }
}
