package com.spillway.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.spillway.model.NetworkCondition

object NetworkStateMonitor {

    /**
     * Pure classification function for unit testing.
     * - Unvalidated or missing network -> NO_INTERNET
     * - Validated Wi-Fi (or other non-cellular transport like Ethernet) -> WIFI
     * - Validated Cellular only -> MOBILE_DATA
     */
    internal fun classify(
        hasActiveNetwork: Boolean,
        hasInternet: Boolean,
        isValidated: Boolean,
        hasWifi: Boolean,
        hasCellular: Boolean
    ): NetworkCondition {
        if (!hasActiveNetwork || !hasInternet || !isValidated) {
            return NetworkCondition.NO_INTERNET
        }
        return if (hasCellular && !hasWifi) {
            NetworkCondition.MOBILE_DATA
        } else {
            NetworkCondition.WIFI
        }
    }

    fun getCurrentCondition(context: Context): NetworkCondition {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return NetworkCondition.NO_INTERNET
        val activeNetwork = cm.activeNetwork ?: return NetworkCondition.NO_INTERNET
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return NetworkCondition.NO_INTERNET
        return classifyCapabilities(caps)
    }

    fun classifyCapabilities(caps: NetworkCapabilities): NetworkCondition = classify(
        hasActiveNetwork = true,
        hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        hasWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        hasCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    )
}
