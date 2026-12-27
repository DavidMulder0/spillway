package com.spillway.notification

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.spillway.model.NetworkCondition
import com.spillway.model.PackageProfileKey
import com.spillway.network.NetworkStateMonitor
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

    private val pendingScreenOnLock = Any()
    private val pendingScreenOnPackages = HashSet<PackageProfileKey>()
    private var pendingNetworkRefresh = false
    private var screenOnReceiverRegistered = false

    private var networkCallbackRegistered = false
    private var networkChangeJob: Job? = null

    @Volatile
    private var lastNetworkCondition: NetworkCondition? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scheduleNetworkConditionCheck()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            scheduleNetworkConditionCheck()
        }

        override fun onLost(network: Network) {
            scheduleNetworkConditionCheck()
        }
    }

    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_ON) return
            serviceScope.launch {
                flushPendingScreenOnUpdates()
            }
        }
    }

    @Volatile
    private var lastSyncElapsedMs: Long = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        registerScreenOnReceiver()
        registerNetworkCallback()

        val pendingDismissals = NotificationRepository.drainPendingDismissals()
        for (key in pendingDismissals) {
            runCatching { cancelNotification(key) }
        }

        syncActiveNotificationsImmediate()
    }

    override fun onListenerDisconnected() {
        unregisterNetworkCallback()
        unregisterScreenOnReceiver()
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        unregisterNetworkCallback()
        unregisterScreenOnReceiver()
        synchronized(pendingScreenOnLock) {
            pendingScreenOnPackages.clear()
            pendingNetworkRefresh = false
        }
        if (activeInstance === this) {
            activeInstance = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn != null) {
            val configuredPackages = WidgetRenderer.getConfiguredPackageNames(applicationContext)
            if (sbn.packageName !in configuredPackages) {
                return
            }
        }
        triggerLeadingEdgeOrCoalescedSync(rankingMap)
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        if (sbn != null) {
            val configuredPackages = WidgetRenderer.getConfiguredPackageNames(applicationContext)
            val currentlyShown = NotificationRepository.summaries.value.keys.any {
                it.packageName == sbn.packageName
            }
            if (sbn.packageName !in configuredPackages && !currentlyShown) {
                return
            }
        }
        // Removals always execute immediately with 0ms timer delay so Xiaomi HyperOS
        // background cgroup freezing never traps a delayed coroutine before the widget collapses.
        trailingSyncJob?.cancel()
        serviceScope.launch {
            performSync(rankingMap)
        }
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        if (WidgetRenderer.getConfiguredPackageNames(applicationContext).isEmpty()) {
            return
        }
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

        val configuredPackages = WidgetRenderer.getConfiguredPackageNames(applicationContext)
        val summaries: Map<PackageProfileKey, AppNotificationSummary>
        val targets: Map<String, NotificationActionTarget>

        if (configuredPackages.isEmpty()) {
            summaries = emptyMap()
            targets = emptyMap()
        } else {
            val sbns: Array<StatusBarNotification> = runCatching {
                activeNotifications ?: emptyArray()
            }.getOrDefault(emptyArray())

            val rankingMap: RankingMap? = providedRanking ?: runCatching { currentRanking }.getOrNull()
            val userManager = getSystemService(UserManager::class.java)

            val candidates = ArrayList<RawNotificationCandidate>()
            val targetMap = HashMap<String, NotificationActionTarget>()

            for (sbn in sbns) {
                if (sbn.packageName !in configuredPackages) {
                    continue
                }
                val serial = userManager?.getSerialNumberForUser(sbn.user) ?: 0L
                candidates += NotificationFilter.extractFromStatusBarNotification(
                    sbn = sbn,
                    userSerialNumber = serial,
                    rankingMap = rankingMap
                )
                val notification = sbn.notification
                val autoCancel = (notification.flags and Notification.FLAG_AUTO_CANCEL) != 0
                targetMap[sbn.key] = NotificationActionTarget(
                    sbnKey = sbn.key,
                    contentIntent = notification.contentIntent,
                    autoCancel = autoCancel,
                    isClearable = sbn.isClearable
                )
            }

            summaries = NotificationFilter.filterAndSummarize(candidates)
            targets = targetMap
        }

        val changedKeys = NotificationRepository.updateSnapshot(summaries, targets)
        val powerManager = getSystemService(PowerManager::class.java)
        val isInteractive = powerManager?.isInteractive ?: true
        if (isInteractive) {
            val keysToUpdate = drainAndMergePendingScreenOnPackages(changedKeys)
            if (keysToUpdate.isNotEmpty()) {
                WidgetRenderer.updateWidgetsForPackages(applicationContext, keysToUpdate)
            }
        } else if (changedKeys.isNotEmpty()) {
            synchronized(pendingScreenOnLock) {
                pendingScreenOnPackages.addAll(changedKeys)
            }
        }
    }

    private fun registerScreenOnReceiver() {
        if (screenOnReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON)
        val registered = runCatching {
            registerReceiver(screenOnReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        if (registered) {
            screenOnReceiverRegistered = true
        }
    }

    private fun unregisterScreenOnReceiver() {
        if (!screenOnReceiverRegistered) return
        screenOnReceiverRegistered = false
        runCatching { unregisterReceiver(screenOnReceiver) }
    }

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        lastNetworkCondition = NetworkStateMonitor.getCurrentCondition(applicationContext)
        val registered = runCatching {
            cm.registerDefaultNetworkCallback(networkCallback)
        }.isSuccess
        if (registered) {
            networkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        networkChangeJob?.cancel()
        networkChangeJob = null
        if (!networkCallbackRegistered) return
        networkCallbackRegistered = false
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(networkCallback) }
    }

    private fun scheduleNetworkConditionCheck() {
        val current = NetworkStateMonitor.getCurrentCondition(applicationContext)
        if (current == lastNetworkCondition) return
        networkChangeJob?.cancel()
        networkChangeJob = serviceScope.launch {
            delay(NETWORK_DEBOUNCE_MS)
            val settled = NetworkStateMonitor.getCurrentCondition(applicationContext)
            if (settled == lastNetworkCondition) return@launch
            lastNetworkCondition = settled
            val powerManager = getSystemService(PowerManager::class.java)
            val isInteractive = powerManager?.isInteractive ?: true
            if (isInteractive) {
                WidgetRenderer.updateWidgetsWithNetworkRules(applicationContext)
            } else {
                synchronized(pendingScreenOnLock) {
                    pendingNetworkRefresh = true
                }
            }
        }
    }

    private fun drainAndMergePendingScreenOnPackages(
        changedKeys: Set<PackageProfileKey>
    ): Set<PackageProfileKey> {
        synchronized(pendingScreenOnLock) {
            if (pendingScreenOnPackages.isEmpty()) return changedKeys
            val merged = HashSet<PackageProfileKey>(pendingScreenOnPackages.size + changedKeys.size)
            merged.addAll(pendingScreenOnPackages)
            merged.addAll(changedKeys)
            pendingScreenOnPackages.clear()
            return merged
        }
    }

    private fun flushPendingScreenOnUpdates() {
        val shouldRefreshNetwork: Boolean
        val keysToFlush: Set<PackageProfileKey>
        synchronized(pendingScreenOnLock) {
            shouldRefreshNetwork = pendingNetworkRefresh
            pendingNetworkRefresh = false
            keysToFlush = if (pendingScreenOnPackages.isEmpty()) {
                emptySet()
            } else {
                HashSet(pendingScreenOnPackages).also { pendingScreenOnPackages.clear() }
            }
        }
        if (keysToFlush.isNotEmpty()) {
            WidgetRenderer.updateWidgetsForPackages(applicationContext, keysToFlush)
        }
        if (shouldRefreshNetwork) {
            WidgetRenderer.updateWidgetsWithNetworkRules(applicationContext)
        }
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

    private fun cancelNotificationsBatch(sbnKeys: Collection<String>) {
        if (sbnKeys.isEmpty()) return
        runCatching { cancelNotifications(sbnKeys.toTypedArray()) }
    }

    companion object {
        private const val COALESCE_WINDOW_MS = 40L
        private const val NETWORK_DEBOUNCE_MS = 300L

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

        fun dismissNotificationsSafely(sbnKeys: Collection<String>) {
            activeInstance?.cancelNotificationsBatch(sbnKeys)
        }
    }
}
