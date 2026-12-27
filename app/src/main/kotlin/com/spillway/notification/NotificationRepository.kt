package com.spillway.notification

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import com.spillway.model.PackageProfileKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

data class NotificationActionTarget(
    val sbnKey: String,
    val contentIntent: PendingIntent?,
    val autoCancel: Boolean,
    val isClearable: Boolean
)

object NotificationRepository {

    private val _summaries = MutableStateFlow<Map<PackageProfileKey, AppNotificationSummary>>(emptyMap())
    val summaries: StateFlow<Map<PackageProfileKey, AppNotificationSummary>> = _summaries.asStateFlow()

    private val actionTargets = ConcurrentHashMap<String, NotificationActionTarget>()
    private val pendingDismissKeys = ConcurrentHashMap.newKeySet<String>()

    // Short tombstones prevent an in-flight background sync from resurrecting a notification
    // in the ~100ms window between optimistic click-dismissal and system cancelNotification completion.
    private val recentlyDismissedUntilMs = ConcurrentHashMap<String, Long>()
    private const val TOMBSTONE_TTL_MS = 2_500L

    /**
     * Atomically replaces the notification snapshot and returns the set of [PackageProfileKey]s
     * whose widget-visible state (totalCount or top-10 sbnKey/title/body) actually changed.
     * Returning an empty set lets callers skip expensive RemoteViews Binder IPC on no-op syncs.
     */
    fun updateSnapshot(
        newSummaries: Map<PackageProfileKey, AppNotificationSummary>,
        newTargets: Map<String, NotificationActionTarget>,
        nowMs: Long = System.currentTimeMillis()
    ): Set<PackageProfileKey> {
        pruneExpiredTombstones(nowMs)

        val filteredSummaries = if (recentlyDismissedUntilMs.isEmpty()) {
            newSummaries
        } else {
            buildMap(newSummaries.size) {
                for ((pkgKey, summary) in newSummaries) {
                    val remaining = summary.allNotifications.filterNot {
                        isRecentlyDismissed(it.sbnKey, nowMs)
                    }
                    if (remaining.isNotEmpty()) {
                        put(pkgKey, AppNotificationSummary(allNotifications = remaining))
                    }
                }
            }
        }

        actionTargets.clear()
        for ((k, v) in newTargets) {
            if (!isRecentlyDismissed(k, nowMs)) {
                actionTargets[k] = v
            }
        }

        val previousSummaries = _summaries.value
        _summaries.value = filteredSummaries
        return computeChangedKeys(previousSummaries, filteredSummaries)
    }

    internal fun computeChangedKeys(
        previous: Map<PackageProfileKey, AppNotificationSummary>,
        current: Map<PackageProfileKey, AppNotificationSummary>
    ): Set<PackageProfileKey> {
        if (previous === current) return emptySet()
        val changed = HashSet<PackageProfileKey>()
        for ((key, prevSummary) in previous) {
            val nextSummary = current[key]
            if (nextSummary == null || hasVisibleSummaryChanged(prevSummary, nextSummary)) {
                changed.add(key)
            }
        }
        for (key in current.keys) {
            if (!previous.containsKey(key)) {
                changed.add(key)
            }
        }
        return changed
    }

    private fun hasVisibleSummaryChanged(
        previous: AppNotificationSummary,
        current: AppNotificationSummary
    ): Boolean {
        if (previous.totalCount != current.totalCount) return true
        val prevTop = previous.topNotifications
        val currTop = current.topNotifications
        if (prevTop.size != currTop.size) return true
        for (i in prevTop.indices) {
            val p = prevTop[i]
            val c = currTop[i]
            if (p.sbnKey != c.sbnKey || p.title != c.title || p.body != c.body) {
                return true
            }
        }
        return false
    }

    /**
     * Immediately removes [sbnKey] from the in-memory snapshot and records a short tombstone
     * so the home screen widget collapses synchronously on tap (0ms latency) before the target app
     * takes the foreground and Xiaomi HyperOS pauses the launcher.
     */
    fun removeNotificationOptimistically(
        sbnKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = removeNotificationsOptimistically(listOf(sbnKey), nowMs)

    /**
     * Immediately removes all [sbnKeys] from the in-memory snapshot in a single state update
     * and records short tombstones so the home screen widget collapses synchronously (0ms).
     */
    fun removeNotificationsOptimistically(
        sbnKeys: Collection<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (sbnKeys.isEmpty()) return false
        val keySet = if (sbnKeys is Set<String>) sbnKeys else sbnKeys.toSet()
        for (sbnKey in keySet) {
            recentlyDismissedUntilMs[sbnKey] = nowMs + TOMBSTONE_TTL_MS
            actionTargets.remove(sbnKey)
        }

        var changed = false
        _summaries.update { current ->
            val updated = HashMap<PackageProfileKey, AppNotificationSummary>(current.size)
            for ((pkgKey, summary) in current) {
                val remaining = summary.allNotifications.filterNot { it.sbnKey in keySet }
                if (remaining.size != summary.allNotifications.size) {
                    changed = true
                }
                if (remaining.isNotEmpty()) {
                    updated[pkgKey] = AppNotificationSummary(allNotifications = remaining)
                }
            }
            if (changed) updated else current
        }
        return changed
    }

    fun clearAll() {
        actionTargets.clear()
        recentlyDismissedUntilMs.clear()
        _summaries.value = emptyMap()
    }

    fun getActionTarget(sbnKey: String): NotificationActionTarget? =
        actionTargets[sbnKey]

    fun enqueuePendingDismiss(sbnKey: String) {
        pendingDismissKeys.add(sbnKey)
    }

    fun enqueuePendingDismissals(sbnKeys: Collection<String>) {
        pendingDismissKeys.addAll(sbnKeys)
    }

    fun drainPendingDismissals(): Set<String> {
        if (pendingDismissKeys.isEmpty()) return emptySet()
        val snapshot = HashSet(pendingDismissKeys)
        pendingDismissKeys.removeAll(snapshot)
        return snapshot
    }

    private fun isRecentlyDismissed(sbnKey: String, nowMs: Long): Boolean {
        val expiry = recentlyDismissedUntilMs[sbnKey] ?: return false
        return if (nowMs < expiry) {
            true
        } else {
            recentlyDismissedUntilMs.remove(sbnKey, expiry)
            false
        }
    }

    private fun pruneExpiredTombstones(nowMs: Long) {
        val iter = recentlyDismissedUntilMs.entries.iterator()
        while (iter.hasNext()) {
            if (nowMs >= iter.next().value) {
                iter.remove()
            }
        }
    }

    fun isNotificationAccessGranted(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val component = ComponentName(context, SpillwayNotificationService::class.java)
        return manager.isNotificationListenerAccessGranted(component)
    }

    fun ensureListenerBoundIfPermitted(context: Context) {
        if (!isNotificationAccessGranted(context)) return
        if (SpillwayNotificationService.isConnected) return
        runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(context, SpillwayNotificationService::class.java)
            )
        }
    }
}
