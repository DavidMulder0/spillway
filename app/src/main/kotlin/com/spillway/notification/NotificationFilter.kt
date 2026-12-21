package com.spillway.notification

import android.app.Notification
import android.app.NotificationManager
import android.os.Bundle
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import com.spillway.model.PackageProfileKey

data class RawNotificationCandidate(
    val sbnKey: String,
    val packageName: String,
    val userSerialNumber: Long,
    val postTime: Long,
    val flags: Int,
    val isOngoing: Boolean,
    val category: String?,
    val hasMediaSession: Boolean,
    val importance: Int,
    val isAmbient: Boolean,
    val rawTitle: String?,
    val rawConversationTitle: String?,
    val rawBody: String?,
    val autoCancel: Boolean
)

data class FilteredNotification(
    val sbnKey: String,
    val title: String,
    val body: String,
    val postTime: Long,
    val autoCancel: Boolean
)

data class AppNotificationSummary(
    val allNotifications: List<FilteredNotification>
) {
    constructor(
        topNotifications: List<FilteredNotification>,
        totalCount: Int
    ) : this(
        allNotifications = if (totalCount <= topNotifications.size) {
            topNotifications
        } else {
            topNotifications + List(totalCount - topNotifications.size) { idx ->
                FilteredNotification(
                    sbnKey = "__overflow_$idx",
                    title = "",
                    body = "",
                    postTime = 0L,
                    autoCancel = true
                )
            }
        }
    )

    val topNotifications: List<FilteredNotification>
        get() = allNotifications.take(NotificationFilter.MAX_VISIBLE_PER_APP)

    val totalCount: Int
        get() = allNotifications.size
}

object NotificationFilter {

    const val MAX_VISIBLE_PER_APP = 10
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun filterAndSummarize(
        candidates: Iterable<RawNotificationCandidate>
    ): Map<PackageProfileKey, AppNotificationSummary> {
        val grouped = HashMap<PackageProfileKey, MutableList<FilteredNotification>>()

        for (candidate in candidates) {
            val filtered = evaluateCandidate(candidate) ?: continue
            val key = PackageProfileKey(
                packageName = candidate.packageName,
                userSerialNumber = candidate.userSerialNumber
            )
            grouped.getOrPut(key) { mutableListOf() }.add(filtered)
        }

        val result = HashMap<PackageProfileKey, AppNotificationSummary>(grouped.size)
        for ((key, list) in grouped) {
            val sorted = list.sortedWith(
                compareByDescending<FilteredNotification> { it.postTime }
                    .thenBy { it.sbnKey }
            )
            val deduplicated = ArrayList<FilteredNotification>(sorted.size)
            val seenContent = HashSet<Pair<String, String>>()
            for (item in sorted) {
                if (seenContent.add(item.title to item.body)) {
                    deduplicated.add(item)
                }
            }
            if (deduplicated.isNotEmpty()) {
                result[key] = AppNotificationSummary(allNotifications = deduplicated)
            }
        }
        return result
    }

    fun evaluateCandidate(candidate: RawNotificationCandidate): FilteredNotification? {
        // 1. Ignore technical group summary container notifications
        if ((candidate.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            return null
        }

        // 2. Ignore ongoing and foreground-service notifications
        if (candidate.isOngoing ||
            (candidate.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (candidate.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        ) {
            return null
        }

        // 3. Ignore media playback transport notifications
        if (candidate.category == Notification.CATEGORY_TRANSPORT || candidate.hasMediaSession) {
            return null
        }

        // 4. Ignore silent / ambient IMPORTANCE_MIN notifications
        if (candidate.importance <= NotificationManager.IMPORTANCE_MIN || candidate.isAmbient) {
            return null
        }

        // 5. Normalize title and body to crisp single-line strings
        val baseTitle = normalizeSingleLine(candidate.rawTitle)
        val conversationTitle = normalizeSingleLine(candidate.rawConversationTitle)
        val title = when {
            conversationTitle.isNotEmpty() &&
                baseTitle.isNotEmpty() &&
                !baseTitle.equals(conversationTitle, ignoreCase = true) &&
                !baseTitle.startsWith(conversationTitle, ignoreCase = true) ->
                "$conversationTitle · $baseTitle"
            baseTitle.isNotEmpty() -> baseTitle
            else -> conversationTitle
        }

        val body = normalizeSingleLine(candidate.rawBody)

        if (title.isEmpty() && body.isEmpty()) {
            return null
        }

        return FilteredNotification(
            sbnKey = candidate.sbnKey,
            title = title,
            body = body,
            postTime = candidate.postTime,
            autoCancel = candidate.autoCancel
        )
    }

    fun normalizeSingleLine(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch == '\u00A0' || ch == '\u2007' || ch == '\u202F' || ch.isWhitespace() -> sb.append(' ')
                ch == '\u200B' || ch.category == CharCategory.FORMAT || ch.category == CharCategory.CONTROL -> {
                    // Strip zero-width / invisible formatting & control chars so blank placeholder notifications are rejected
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(WHITESPACE_REGEX, " ").trim()
    }

    fun extractFromStatusBarNotification(
        sbn: StatusBarNotification,
        userSerialNumber: Long,
        rankingMap: RankingMap?
    ): RawNotificationCandidate {
        val notification = sbn.notification
        val extras: Bundle? = notification.extras

        val ranking = Ranking()
        val hasRanking = rankingMap?.getRanking(sbn.key, ranking) == true
        val importance = if (hasRanking) ranking.importance else NotificationManager.IMPORTANCE_DEFAULT
        val isAmbient = if (hasRanking) ranking.isAmbient else false

        val rawConversationTitle = extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()

        val rawBody = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                ?.takeIf { it.isNotBlank() }
            ?: extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()

        val hasMediaSession = extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
        val autoCancel = (notification.flags and Notification.FLAG_AUTO_CANCEL) != 0

        return RawNotificationCandidate(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            userSerialNumber = userSerialNumber,
            postTime = sbn.postTime,
            flags = notification.flags,
            isOngoing = sbn.isOngoing,
            category = notification.category,
            hasMediaSession = hasMediaSession,
            importance = importance,
            isAmbient = isAmbient,
            rawTitle = rawTitle,
            rawConversationTitle = rawConversationTitle,
            rawBody = rawBody,
            autoCancel = autoCancel
        )
    }
}
