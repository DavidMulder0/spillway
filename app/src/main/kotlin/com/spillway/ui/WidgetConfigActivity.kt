package com.spillway.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.spillway.data.WidgetConfigStore
import com.spillway.notification.NotificationRepository
import com.spillway.notification.SpillwayNotificationService
import com.spillway.ui.editor.WidgetEditorScreen
import com.spillway.ui.theme.SpillwayTheme
import com.spillway.widget.WidgetRenderer

class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        // Per Android AppWidget host contract: default result is RESULT_CANCELED if backed out
        val cancelResult = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_CANCELED, cancelResult)

        val store = WidgetConfigStore(this)
        val initialConfig = store.load(appWidgetId)

        setContent {
            SpillwayTheme {
                WidgetEditorScreen(
                    initialConfig = initialConfig,
                    title = "Configure Widget #$appWidgetId",
                    onSave = { updatedConfig ->
                        store.save(updatedConfig)
                        NotificationRepository.ensureListenerBoundIfPermitted(this)
                        SpillwayNotificationService.refreshIfConnected()
                        WidgetRenderer.updateWidgetAsync(this, appWidgetId)

                        val okResult = Intent().putExtra(
                            AppWidgetManager.EXTRA_APPWIDGET_ID,
                            appWidgetId
                        )
                        setResult(RESULT_OK, okResult)
                        finish()
                    }
                )
            }
        }
    }
}
