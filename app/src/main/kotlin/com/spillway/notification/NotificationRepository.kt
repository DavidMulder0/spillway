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

    fun updateSnapshot(
        newSummaries: Map<PackageProfileKey, AppNotificationSummary>,
        newTargets: Map<String, NotificationActionTarget>,
        nowMs: Long = System.currentTimeMillis()
    ) {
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
        _summaries.value = filteredSummaries
    }

    /**
     * Immediately removes [sbnKey] from the in-memory snapshot and records a short tombstone
     * so the home screen widget collapses synchronously on tap (0ms latency) before the target app
     * takes the foreground and Xiaomi HyperOS pauses the launcher.
     */
    fun removeNotificationOptimistically(
        sbnKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        recentlyDismissedUntilMs[sbnKey] = nowMs + TOMBSTONE_TTL_MS
        actionTargets.remove(sbnKey)

        var changed = false
        _summaries.update { current ->
            val updated = HashMap<PackageProfileKey, AppNotificationSummary>(current.size)
            for ((pkgKey, summary) in current) {
                val remaining = summary.allNotifications.filterNot { it.sbnKey == sbnKey }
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
