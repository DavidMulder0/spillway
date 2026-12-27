package com.spillway.widget

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.content.pm.LauncherApps
import android.os.Bundle
import android.provider.Settings
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.WhatsNewStore
import com.spillway.model.AppEntry
import com.spillway.model.BadgeTapAction
import com.spillway.model.PackageProfileKey
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService
import com.spillway.ui.WidgetConfigActivity

class WidgetActionActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            handleAction(intent)
        } finally {
            finish()
        }
    }

    private fun handleAction(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_ACTION_TYPE)) {
            ACTION_LAUNCH_APP -> launchConfiguredApp(intent)
            ACTION_LAUNCH_APP_AND_CLEAR -> launchConfiguredAppAndClearNotifications(intent)
            ACTION_OPEN_NOTIFICATION -> openNotificationOrFallback(intent)
            ACTION_OPEN_FOLDER -> openFolderPopup(intent)
            ACTION_OPEN_APP_POPUP -> openAppPopup(intent)
            ACTION_OPEN_APP_LIST -> openAppListPopup(intent)
            ACTION_REQUEST_PERMISSION -> openNotificationListenerSettings(this)
            ACTION_DISMISS_WHATS_NEW -> {
                val itemId = intent.getStringExtra(EXTRA_WHATS_NEW_ID) ?: return
                WhatsNewStore.dismiss(applicationContext, itemId)
                WidgetRenderer.updateAllWidgets(applicationContext)
            }
            ACTION_OPEN_WHATS_NEW -> {
                val itemId = intent.getStringExtra(EXTRA_WHATS_NEW_ID)
                if (itemId != null) {
                    WhatsNewStore.dismiss(applicationContext, itemId)
                    WidgetRenderer.updateAllWidgets(applicationContext)
                }
                val widgetId = intent.getIntExtra(
                    EXTRA_TARGET_WIDGET_ID,
                    intent.getIntExtra(
                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                        AppWidgetManager.INVALID_APPWIDGET_ID
                    )
                )
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val configIntent = Intent(this, WidgetConfigActivity::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        if (intent.hasExtra(EXTRA_INITIAL_TAB)) {
                            putExtra(
                                WidgetConfigActivity.EXTRA_INITIAL_TAB,
                                intent.getIntExtra(EXTRA_INITIAL_TAB, 0)
                            )
                        }
                        if (itemId != null) {
                            putExtra(WidgetConfigActivity.EXTRA_WHATS_NEW_ID, itemId)
                        }
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(configIntent)
                }
            }
            ACTION_EDIT_WIDGET -> {
                val widgetId = intent.getIntExtra(
                    EXTRA_TARGET_WIDGET_ID,
                    intent.getIntExtra(
                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                        AppWidgetManager.INVALID_APPWIDGET_ID
                    )
                )
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val configIntent = Intent(this, WidgetConfigActivity::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(configIntent)
                }
            }
        }
    }

    private fun openFolderPopup(intent: Intent) {
        val widgetId = intent.getIntExtra(
            EXTRA_TARGET_WIDGET_ID,
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
        )
        val groupId = intent.getStringExtra(EXTRA_GROUP_ID) ?: return
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val popupIntent = Intent(this, FolderPopupActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(FolderPopupActivity.EXTRA_GROUP_ID, groupId)
            intent.sourceBounds?.let { bounds ->
                putExtra(FolderPopupActivity.EXTRA_SOURCE_BOUNDS, Rect(bounds))
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(popupIntent) }
    }

    private fun openAppPopup(intent: Intent) {
        val widgetId = intent.getIntExtra(
            EXTRA_TARGET_WIDGET_ID,
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
        )
        val appUniqueKey = intent.getStringExtra(EXTRA_APP_UNIQUE_KEY) ?: return
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val popupIntent = Intent(this, FolderPopupActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(FolderPopupActivity.EXTRA_APP_UNIQUE_KEY, appUniqueKey)
            intent.sourceBounds?.let { bounds ->
                putExtra(FolderPopupActivity.EXTRA_SOURCE_BOUNDS, Rect(bounds))
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(popupIntent) }
    }

    private fun openAppListPopup(intent: Intent) {
        val widgetId = intent.getIntExtra(
            EXTRA_TARGET_WIDGET_ID,
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
        )
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val startWithSearch = intent.getBooleanExtra(EXTRA_START_WITH_SEARCH, false)

        val popupIntent = Intent(this, AppListActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(AppListActivity.EXTRA_START_WITH_SEARCH, startWithSearch)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(popupIntent) }
    }

    private fun launchConfiguredApp(intent: Intent) {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return
        val activityName = intent.getStringExtra(EXTRA_ACTIVITY_NAME)
        val userSerial = intent.getLongExtra(EXTRA_USER_SERIAL, 0L)
        launchApp(this, packageName, activityName, userSerial, intent.sourceBounds)
    }

    private fun launchConfiguredAppAndClearNotifications(intent: Intent) {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return
        val activityName = intent.getStringExtra(EXTRA_ACTIVITY_NAME)
        val userSerial = intent.getLongExtra(EXTRA_USER_SERIAL, 0L)
        val pkgKey = PackageProfileKey(packageName = packageName, userSerialNumber = userSerial)
        val summary = NotificationRepository.summaries.value[pkgKey]
        val clearableKeys = summary?.allNotifications
            ?.map { it.sbnKey }
            ?.filter { key ->
                if (key.startsWith(DemoWidgetProvider.DEMO_KEY_PREFIX)) return@filter false
                val target = NotificationRepository.getActionTarget(key)
                    ?: SpillwayNotificationService.findLiveActionTarget(key)
                target == null || target.isClearable
            }
            .orEmpty()

        if (clearableKeys.isNotEmpty()) {
            clearNotifications(applicationContext, clearableKeys)
        }

        launchApp(this, packageName, activityName, userSerial, intent.sourceBounds)
    }

    private fun openNotificationOrFallback(intent: Intent) {
        val sbnKey = intent.getStringExtra(EXTRA_SBN_KEY)
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME)
        val activityName = intent.getStringExtra(EXTRA_ACTIVITY_NAME)
        val userSerial = intent.getLongExtra(EXTRA_USER_SERIAL, 0L)
        openNotification(this, packageName, activityName, userSerial, sbnKey, intent.sourceBounds)
    }

    companion object {
        private const val EXTRA_ACTION_TYPE = "com.spillway.extra.ACTION_TYPE"
        private const val EXTRA_PACKAGE_NAME = "com.spillway.extra.PACKAGE_NAME"
        private const val EXTRA_ACTIVITY_NAME = "com.spillway.extra.ACTIVITY_NAME"
        private const val EXTRA_USER_SERIAL = "com.spillway.extra.USER_SERIAL"
        private const val EXTRA_SBN_KEY = "com.spillway.extra.SBN_KEY"
        private const val EXTRA_TARGET_WIDGET_ID = "com.spillway.extra.TARGET_WIDGET_ID"
        private const val EXTRA_GROUP_ID = "com.spillway.extra.GROUP_ID"
        private const val EXTRA_APP_UNIQUE_KEY = "com.spillway.extra.APP_UNIQUE_KEY"
        private const val EXTRA_START_WITH_SEARCH = "com.spillway.extra.START_WITH_SEARCH"
        private const val EXTRA_WHATS_NEW_ID = "com.spillway.extra.WHATS_NEW_ID"
        private const val EXTRA_INITIAL_TAB = "com.spillway.extra.INITIAL_TAB"

        private const val ACTION_LAUNCH_APP = "LAUNCH_APP"
        private const val ACTION_LAUNCH_APP_AND_CLEAR = "LAUNCH_APP_AND_CLEAR"
        private const val ACTION_OPEN_NOTIFICATION = "OPEN_NOTIFICATION"
        private const val ACTION_OPEN_FOLDER = "OPEN_FOLDER"
        private const val ACTION_OPEN_APP_POPUP = "OPEN_APP_POPUP"
        private const val ACTION_OPEN_APP_LIST = "OPEN_APP_LIST"
        private const val ACTION_REQUEST_PERMISSION = "REQUEST_PERMISSION"
        private const val ACTION_EDIT_WIDGET = "EDIT_WIDGET"
        private const val ACTION_DISMISS_WHATS_NEW = "DISMISS_WHATS_NEW"
        private const val ACTION_OPEN_WHATS_NEW = "OPEN_WHATS_NEW"

        private const val EXTRA_FRAGMENT_ARG_KEY = ":settings:fragment_args_key"
        private const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"

        internal fun launchApp(
            activity: Activity,
            packageName: String,
            activityName: String?,
            userSerial: Long,
            sourceBounds: Rect? = null
        ) {
            val userHandle = InstalledAppsRepository.resolveUserHandle(activity, userSerial)
            val launcherApps = activity.getSystemService(LauncherApps::class.java)
            val options = ActivityOptions.makeBasic().toBundle()

            val launchedViaComponent = if (!activityName.isNullOrBlank() && launcherApps != null) {
                runCatching {
                    launcherApps.startMainActivity(
                        ComponentName(packageName, activityName),
                        userHandle,
                        sourceBounds,
                        options
                    )
                    true
                }.getOrDefault(false)
            } else {
                false
            }

            if (launchedViaComponent) return

            val fallbackActivity = runCatching {
                launcherApps?.getActivityList(packageName, userHandle)?.firstOrNull()?.componentName
            }.getOrNull()

            if (fallbackActivity != null && launcherApps != null) {
                runCatching {
                    launcherApps.startMainActivity(
                        fallbackActivity,
                        userHandle,
                        sourceBounds,
                        options
                    )
                    return
                }
            }

            val pmIntent = activity.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pmIntent != null) {
                runCatching { activity.startActivity(pmIntent, options) }
            }
        }

        internal fun clearNotifications(context: Context, sbnKeys: Collection<String>) {
            if (sbnKeys.isEmpty()) return
            // Synchronously clear & collapse widgets on the tap frame before HyperOS freezes background work.
            val appContext = context.applicationContext
            NotificationRepository.removeNotificationsOptimistically(sbnKeys)
            WidgetRenderer.updateAllWidgets(appContext)

            if (SpillwayNotificationService.isConnected) {
                SpillwayNotificationService.dismissNotificationsSafely(sbnKeys)
            } else {
                NotificationRepository.enqueuePendingDismissals(sbnKeys)
                NotificationRepository.ensureListenerBoundIfPermitted(appContext)
            }
        }

        internal fun openNotification(
            activity: Activity,
            packageName: String?,
            activityName: String?,
            userSerial: Long,
            sbnKey: String?,
            sourceBounds: Rect? = null
        ) {
            val target = sbnKey?.let {
                NotificationRepository.getActionTarget(it)
                    ?: SpillwayNotificationService.findLiveActionTarget(it)
            }

            // 1. Optimistically dismiss & collapse widget SYNCHRONOUSLY while Xiaomi Home is still visible
            //    and our trampoline Activity holds foreground priority.
            val isDemoKey = sbnKey != null && sbnKey.startsWith(DemoWidgetProvider.DEMO_KEY_PREFIX)
            if (sbnKey != null && !isDemoKey && (target == null || target.isClearable)) {
                NotificationRepository.removeNotificationOptimistically(sbnKey)
                WidgetRenderer.updateAllWidgets(activity.applicationContext)

                if (SpillwayNotificationService.isConnected) {
                    SpillwayNotificationService.dismissNotificationSafely(sbnKey)
                } else {
                    NotificationRepository.enqueuePendingDismiss(sbnKey)
                    NotificationRepository.ensureListenerBoundIfPermitted(activity.applicationContext)
                }
            }

            // 2. Fire the notification's deep-link contentIntent (or fall back to main app launch)
            val pendingIntent = target?.contentIntent
            if (pendingIntent != null) {
                val sent = runCatching {
                    val options = ActivityOptions.makeBasic().apply {
                        setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                        )
                    }.toBundle()
                    pendingIntent.send(activity, 0, null, null, null, null, options)
                    true
                }.getOrDefault(false)

                if (sent) return
            }

            if (packageName != null) {
                launchApp(activity, packageName, activityName, userSerial, sourceBounds)
            }
        }

        fun fillInLaunchApp(app: AppEntry): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_LAUNCH_APP)
                putExtra(EXTRA_PACKAGE_NAME, app.packageName)
                putExtra(EXTRA_ACTIVITY_NAME, app.activityName)
                putExtra(EXTRA_USER_SERIAL, app.userSerialNumber)
            }

        fun fillInLaunchAppAndClear(app: AppEntry): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_LAUNCH_APP_AND_CLEAR)
                putExtra(EXTRA_PACKAGE_NAME, app.packageName)
                putExtra(EXTRA_ACTIVITY_NAME, app.activityName)
                putExtra(EXTRA_USER_SERIAL, app.userSerialNumber)
            }

        fun fillInOpenAppPopup(appWidgetId: Int, app: AppEntry): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_OPEN_APP_POPUP)
                putExtra(EXTRA_TARGET_WIDGET_ID, appWidgetId)
                putExtra(EXTRA_APP_UNIQUE_KEY, app.uniqueKey)
            }

        fun fillInAppTap(
            appWidgetId: Int,
            app: AppEntry,
            hasHiddenNotifications: Boolean,
            badgeTapAction: BadgeTapAction
        ): Intent = if (!hasHiddenNotifications) {
            fillInLaunchApp(app)
        } else {
            when (badgeTapAction) {
                BadgeTapAction.OPEN_APP -> fillInLaunchApp(app)
                BadgeTapAction.OPEN_APP_AND_CLEAR -> fillInLaunchAppAndClear(app)
                BadgeTapAction.OPEN_OVERLAY -> fillInOpenAppPopup(appWidgetId, app)
            }
        }

        fun fillInOpenNotification(app: AppEntry, sbnKey: String): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_OPEN_NOTIFICATION)
                putExtra(EXTRA_PACKAGE_NAME, app.packageName)
                putExtra(EXTRA_ACTIVITY_NAME, app.activityName)
                putExtra(EXTRA_USER_SERIAL, app.userSerialNumber)
                putExtra(EXTRA_SBN_KEY, sbnKey)
            }

        fun fillInOpenFolder(appWidgetId: Int, groupId: String): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_OPEN_FOLDER)
                putExtra(EXTRA_TARGET_WIDGET_ID, appWidgetId)
                putExtra(EXTRA_GROUP_ID, groupId)
            }

        fun openAppListIntent(
            context: Context,
            appWidgetId: Int,
            startWithSearch: Boolean
        ): Intent = Intent(context, WidgetActionActivity::class.java).apply {
            putExtra(EXTRA_ACTION_TYPE, ACTION_OPEN_APP_LIST)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(EXTRA_TARGET_WIDGET_ID, appWidgetId)
            putExtra(EXTRA_START_WITH_SEARCH, startWithSearch)
        }

        fun fillInRequestPermission(): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_REQUEST_PERMISSION)
            }

        fun fillInEditWidget(appWidgetId: Int): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_EDIT_WIDGET)
                putExtra(EXTRA_TARGET_WIDGET_ID, appWidgetId)
            }

        fun fillInDismissWhatsNew(itemId: String): Intent =
            Intent().apply {
                putExtra(EXTRA_ACTION_TYPE, ACTION_DISMISS_WHATS_NEW)
                putExtra(EXTRA_WHATS_NEW_ID, itemId)
            }

        fun fillInOpenWhatsNew(
            appWidgetId: Int,
            itemId: String,
            targetTab: Int?
        ): Intent = Intent().apply {
            putExtra(EXTRA_ACTION_TYPE, ACTION_OPEN_WHATS_NEW)
            putExtra(EXTRA_TARGET_WIDGET_ID, appWidgetId)
            putExtra(EXTRA_WHATS_NEW_ID, itemId)
            if (targetTab != null) {
                putExtra(EXTRA_INITIAL_TAB, targetTab)
            }
        }

        fun openNotificationListenerSettings(context: Context) {
            val component = ComponentName(context, SpillwayNotificationService::class.java)
                .flattenToString()
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_FRAGMENT_ARG_KEY, component)
                putExtra(
                    EXTRA_SHOW_FRAGMENT_ARGS,
                    Bundle().apply { putString(EXTRA_FRAGMENT_ARG_KEY, component) }
                )
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
