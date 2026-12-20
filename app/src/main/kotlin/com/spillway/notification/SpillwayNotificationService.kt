package com.spillway.notification

import android.app.Notification
import android.os.SystemClock
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.spillway.widget.WidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SpillwayNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var trailingSyncJob: Job? = null

    @Volatile
    private var lastSyncElapsedMs: Long = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this

        val pendingDismissals = NotificationRepository.drainPendingDismissals()
        for (key in pendingDismissals) {
            runCatching { cancelNotification(key) }
        }

        syncActiveNotificationsImmediate()
    }

    override fun onListenerDisconnected() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        triggerLeadingEdgeOrCoalescedSync(rankingMap)
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        // Removals always execute immediately with 0ms timer delay so Xiaomi HyperOS
        // background cgroup freezing never traps a delayed coroutine before the widget collapses.
        trailingSyncJob?.cancel()
        serviceScope.launch {
            performSync(rankingMap)
        }
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        triggerLeadingEdgeOrCoalescedSync(rankingMap)
    }

    private fun triggerLeadingEdgeOrCoalescedSync(latestRanking: RankingMap?) {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastSyncElapsedMs
        trailingSyncJob?.cancel()

        if (elapsed >= COALESCE_WINDOW_MS) {
            serviceScope.launch {
                performSync(latestRanking)
            }
        } else {
            val remaining = (COALESCE_WINDOW_MS - elapsed).coerceAtLeast(10L)
            trailingSyncJob = serviceScope.launch {
                delay(remaining)
                performSync(latestRanking)
            }
        }
    }

    fun syncActiveNotificationsImmediate() {
        trailingSyncJob?.cancel()
        serviceScope.launch {
            performSync(null)
        }
    }

    @Synchronized
    private fun performSync(providedRanking: RankingMap?) {
        lastSyncElapsedMs = SystemClock.elapsedRealtime()

        val sbns: Array<StatusBarNotification> = runCatching {
            activeNotifications ?: emptyArray()
        }.getOrDefault(emptyArray())

        val rankingMap: RankingMap? = providedRanking ?: runCatching { currentRanking }.getOrNull()
        val userManager = getSystemService(UserManager::class.java)

        val candidates = ArrayList<RawNotificationCandidate>(sbns.size)
        val targets = HashMap<String, NotificationActionTarget>(sbns.size)

        for (sbn in sbns) {
            val serial = userManager?.getSerialNumberForUser(sbn.user) ?: 0L
            candidates += NotificationFilter.extractFromStatusBarNotification(
                sbn = sbn,
                userSerialNumber = serial,
                rankingMap = rankingMap
            )
            val notification = sbn.notification
            val autoCancel = (notification.flags and Notification.FLAG_AUTO_CANCEL) != 0
            targets[sbn.key] = NotificationActionTarget(
                sbnKey = sbn.key,
                contentIntent = notification.contentIntent,
                autoCancel = autoCancel,
                isClearable = sbn.isClearable
            )
        }

        val summaries = NotificationFilter.filterAndSummarize(candidates)
        NotificationRepository.updateSnapshot(summaries, targets)
        WidgetRenderer.updateAllWidgets(applicationContext)
    }

    private fun findTargetInActiveNotifications(sbnKey: String): NotificationActionTarget? {
        val sbns = runCatching { activeNotifications ?: emptyArray() }.getOrDefault(emptyArray())
        val matched = sbns.firstOrNull { it.key == sbnKey } ?: return null
        val notification = matched.notification
        return NotificationActionTarget(
            sbnKey = matched.key,
            contentIntent = notification.contentIntent,
            autoCancel = (notification.flags and Notification.FLAG_AUTO_CANCEL) != 0,
            isClearable = matched.isClearable
        )
    }

    private fun cancelMatchingClearableNotifications(sbnKey: String) {
        runCatching { cancelNotification(sbnKey) }

        // Also cancel any identical-content duplicate SBNs from the same package & user
        val sbns = runCatching { activeNotifications ?: emptyArray() }.getOrDefault(emptyArray())
        val clicked = sbns.firstOrNull { it.key == sbnKey } ?: return
        val clickedCandidate = NotificationFilter.extractFromStatusBarNotification(clicked, 0L, null)
        val clickedEval = NotificationFilter.evaluateCandidate(clickedCandidate) ?: return

        for (other in sbns) {
            if (other.key == sbnKey || !other.isClearable) continue
            if (other.packageName == clicked.packageName && other.user == clicked.user) {
                val otherEval = NotificationFilter.evaluateCandidate(
                    NotificationFilter.extractFromStatusBarNotification(other, 0L, null)
                )
                if (otherEval != null &&
                    otherEval.title == clickedEval.title &&
                    otherEval.body == clickedEval.body
                ) {
                    runCatching { cancelNotification(other.key) }
                }
            }
        }
    }

    companion object {
        private const val COALESCE_WINDOW_MS = 40L

        @Volatile
        private var activeInstance: SpillwayNotificationService? = null

        val isConnected: Boolean
            get() = activeInstance != null

        fun refreshIfConnected() {
            activeInstance?.syncActiveNotificationsImmediate()
        }

        fun findLiveActionTarget(sbnKey: String): NotificationActionTarget? =
            activeInstance?.findTargetInActiveNotifications(sbnKey)

        fun dismissNotificationSafely(sbnKey: String) {
            activeInstance?.cancelMatchingClearableNotifications(sbnKey)
        }
    }
}
