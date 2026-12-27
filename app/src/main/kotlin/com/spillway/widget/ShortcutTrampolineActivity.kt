package com.spillway.widget

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle

/**
 * Zero-UI trampoline for pinned home screen shortcuts.
 * Breaks Android / Xiaomi HyperOS launcher's icon-to-fullscreen morph animation
 * by launching [AppListActivity] from Spillway's own process with no transition.
 */
class ShortcutTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val startWithSearch = intent.getBooleanExtra(
            AppListActivity.EXTRA_START_WITH_SEARCH,
            false
        )

        val target = Intent(this, AppListActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(AppListActivity.EXTRA_START_WITH_SEARCH, startWithSearch)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val opts = ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle()
        runCatching { startActivity(target, opts) }
        finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }
}
