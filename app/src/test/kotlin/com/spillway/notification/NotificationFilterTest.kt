package com.spillway.notification

import android.app.Notification
import android.app.NotificationManager
import com.spillway.model.PackageProfileKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterTest {

    private fun candidate(
        sbnKey: String = "key_1",
        packageName: String = "com.whatsapp",
        userSerialNumber: Long = 0L,
        postTime: Long = 1_000L,
        flags: Int = Notification.FLAG_AUTO_CANCEL,
        isOngoing: Boolean = false,
        category: String? = Notification.CATEGORY_MESSAGE,
        hasMediaSession: Boolean = false,
        importance: Int = NotificationManager.IMPORTANCE_HIGH,
        isAmbient: Boolean = false,
        rawTitle: String? = "Alice",
        rawConversationTitle: String? = null,
        rawBody: String? = "Hello there!",
        autoCancel: Boolean = true
    ) = RawNotificationCandidate(
        sbnKey = sbnKey,
        packageName = packageName,
        userSerialNumber = userSerialNumber,
        postTime = postTime,
        flags = flags,
        isOngoing = isOngoing,
        category = category,
        hasMediaSession = hasMediaSession,
        importance = importance,
        isAmbient = isAmbient,
        rawTitle = rawTitle,
        rawConversationTitle = rawConversationTitle,
        rawBody = rawBody,
        autoCancel = autoCancel
    )

    @Test
    fun `rejects group summary notifications`() {
        val summary = candidate(flags = Notification.FLAG_GROUP_SUMMARY)
        assertNull(NotificationFilter.evaluateCandidate(summary))
    }

    @Test
    fun `rejects ongoing and foreground service notifications`() {
        assertNull(NotificationFilter.evaluateCandidate(candidate(isOngoing = true)))
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(flags = Notification.FLAG_ONGOING_EVENT)
            )
        )
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(flags = Notification.FLAG_FOREGROUND_SERVICE)
            )
        )
    }

    @Test
    fun `rejects media playback transport notifications`() {
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(category = Notification.CATEGORY_TRANSPORT)
            )
        )
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(hasMediaSession = true)
            )
        )
    }

    @Test
    fun `rejects silent IMPORTANCE_MIN and ambient notifications`() {
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(importance = NotificationManager.IMPORTANCE_MIN)
            )
        )
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(isAmbient = true)
            )
        )
    }

    @Test
    fun `rejects empty notifications and normalizes multiline whitespace`() {
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(rawTitle = "   \n ", rawBody = "\t  ")
            )
        )
        assertNull(
            NotificationFilter.evaluateCandidate(
                candidate(rawTitle = "\u200B\uFEFF", rawBody = "\u00A0\u200E")
            )
        )

        val evaluated = NotificationFilter.evaluateCandidate(
            candidate(
                rawConversationTitle = "Design\nTeam",
                rawTitle = "Bob",
                rawBody = "Line 1\n  Line 2\tLine 3"
            )
        )
        assertEquals("Design Team · Bob", evaluated?.title)
        assertEquals("Line 1 Line 2 Line 3", evaluated?.body)
    }

    @Test
    fun `caps visible notifications at 3 newest while preserving totalCount for overflow badge`() {
        val items = (1..5).map { idx ->
            candidate(
                sbnKey = "k_$idx",
                postTime = idx * 1_000L,
                rawTitle = "Sender $idx",
                rawBody = "Message $idx"
            )
        }

        val summaries = NotificationFilter.filterAndSummarize(items)
        val summary = summaries[PackageProfileKey("com.whatsapp", 0L)]!!

        assertEquals(5, summary.totalCount)
        assertEquals(3, summary.topNotifications.size)
        assertEquals(
            listOf("Sender 5", "Sender 4", "Sender 3"),
            summary.topNotifications.map { it.title }
        )
    }

    @Test
    fun `separates main profile and Xiaomi Dual Apps notifications by userSerialNumber`() {
        val mainNotif = candidate(sbnKey = "main_1", userSerialNumber = 0L, rawTitle = "Main")
        val cloneNotif = candidate(sbnKey = "clone_1", userSerialNumber = 999L, rawTitle = "Clone")

        val summaries = NotificationFilter.filterAndSummarize(listOf(mainNotif, cloneNotif))
        assertTrue(summaries.containsKey(PackageProfileKey("com.whatsapp", 0L)))
        assertTrue(summaries.containsKey(PackageProfileKey("com.whatsapp", 999L)))
        assertEquals("Main", summaries.getValue(PackageProfileKey("com.whatsapp", 0L)).topNotifications.single().title)
        assertEquals("Clone", summaries.getValue(PackageProfileKey("com.whatsapp", 999L)).topNotifications.single().title)
    }
}
