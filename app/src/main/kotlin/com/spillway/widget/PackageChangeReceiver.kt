package com.spillway.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

import com.spillway.data.IconPackRepository

class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        IconPackRepository.clearCache()
        IconBadgeRenderer.clearCache()
        WidgetRenderer.updateAllWidgets(context)
    }
}
