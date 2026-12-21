package com.spillway.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppsRepository

class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val packageName = intent?.data?.schemeSpecificPart
        if (packageName.isNullOrBlank()) {
            IconPackRepository.clearCache()
            IconBadgeRenderer.clearCache()
            InstalledAppsRepository.clearLabelCache()
            WidgetRenderer.updateAllWidgets(context)
            return
        }

        if (WidgetRenderer.isIconPackUsedByAnyWidget(context, packageName)) {
            IconPackRepository.clearCacheForPackage(packageName)
        }
        IconBadgeRenderer.clearCacheForPackage(packageName)
        InstalledAppsRepository.evictPackage(packageName)
        WidgetRenderer.updateWidgetsAffectedByPackage(context, packageName)
    }
}
