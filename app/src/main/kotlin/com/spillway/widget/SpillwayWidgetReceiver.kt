package com.spillway.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.spillway.data.InstalledAppsRepository
import com.spillway.data.WidgetConfigStore
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService

class SpillwayWidgetReceiver : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_PINNED_FROM_SAVED) {
            handlePinnedFromSaved(context, intent)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        NotificationRepository.ensureListenerBoundIfPermitted(context)
        SpillwayNotificationService.refreshIfConnected()
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        NotificationRepository.ensureListenerBoundIfPermitted(context)
        SpillwayNotificationService.refreshIfConnected()
        for (appWidgetId in appWidgetIds) {
            WidgetRenderer.updateWidget(context, appWidgetId)
        }
    }

    override fun onRestored(
        context: Context,
        oldWidgetIds: IntArray,
        newWidgetIds: IntArray
    ) {
        super.onRestored(context, oldWidgetIds, newWidgetIds)
        val store = WidgetConfigStore(context)
        val remappedIds = store.remapWidgetIds(
            oldWidgetIds = oldWidgetIds,
            newWidgetIds = newWidgetIds,
            transform = { InstalledAppsRepository.normalizeUserSerials(context, it) }
        )
        NotificationRepository.ensureListenerBoundIfPermitted(context)
        SpillwayNotificationService.refreshIfConnected()
        for (newId in remappedIds) {
            WidgetRenderer.updateWidget(context, newId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // Recompute collapsed icon wrapping immediately when resized on Xiaomi home screen
        WidgetRenderer.updateWidget(context, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = WidgetConfigStore(context)
        for (id in appWidgetIds) {
            store.delete(id)
        }
    }

    private fun handlePinnedFromSaved(context: Context, intent: Intent) {
        val sourceId = intent.getIntExtra(
            EXTRA_SOURCE_CONFIG_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val newWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        if (sourceId == AppWidgetManager.INVALID_APPWIDGET_ID ||
            newWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID
        ) {
            return
        }

        val store = WidgetConfigStore(context)
        val claimed = store.claimConfig(
            sourceWidgetId = sourceId,
            targetWidgetId = newWidgetId,
            deleteSource = true,
            transform = { InstalledAppsRepository.normalizeUserSerials(context, it) }
        ) ?: return

        NotificationRepository.ensureListenerBoundIfPermitted(context)
        SpillwayNotificationService.refreshIfConnected()
        WidgetRenderer.updateWidgetAsync(context, claimed.appWidgetId)
    }

    companion object {
        const val ACTION_WIDGET_PINNED_FROM_SAVED =
            "com.spillway.action.WIDGET_PINNED_FROM_SAVED"
        const val EXTRA_SOURCE_CONFIG_ID = "com.spillway.extra.SOURCE_CONFIG_ID"
    }
}
