package com.spillway.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.spillway.data.WidgetConfigStore
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService

class SpillwayWidgetReceiver : AppWidgetProvider() {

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
}
