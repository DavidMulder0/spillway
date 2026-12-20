package com.spillway.ui.xiaomi

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spillway.notification.NotificationRepository
import com.spillway.widget.WidgetActionActivity
import com.spillway.widget.WidgetRenderer

object XiaomiPermissionHelper {

    fun isXiaomiFamilyDevice(context: Context): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        if (manufacturer in setOf("xiaomi", "redmi", "poco") ||
            brand in setOf("xiaomi", "redmi", "poco")
        ) {
            return true
        }
        return runCatching {
            context.packageManager.getPackageInfo("com.miui.securitycenter", 0)
            true
        }.getOrDefault(false)
    }

    fun isSamsungDevice(): Boolean =
        Build.MANUFACTURER.orEmpty().equals("samsung", ignoreCase = true) ||
            Build.BRAND.orEmpty().equals("samsung", ignoreCase = true)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    @SuppressLint("BatteryLife")
    fun openBatteryUnrestrictedSettings(context: Context) {
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            context.startActivity(directIntent)
            true
        }.getOrDefault(false)

        if (!launched) {
            openAppDetailsSettings(context)
        }
    }

    fun openXiaomiAutostartSettings(context: Context) {
        val candidates = listOf(
            Intent("miui.intent.action.OP_AUTO_START").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
            },
            Intent().apply {
                component = ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            },
            Intent("miui.intent.action.POWER_HIDE_MODE_APP_LIST").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
            }
        )

        for (candidate in candidates) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching {
                context.startActivity(candidate)
                true
            }.getOrDefault(false)
            if (ok) return
        }

        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

@Composable
fun XiaomiSetupCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasNotifAccess by remember {
        mutableStateOf(NotificationRepository.isNotificationAccessGranted(context))
    }
    var hasUnrestrictedBattery by remember {
        mutableStateOf(XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context))
    }
    val isXiaomi = remember { XiaomiPermissionHelper.isXiaomiFamilyDevice(context) }
    val isSamsung = remember { XiaomiPermissionHelper.isSamsungDevice() }
    var expandedDetails by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowGranted = NotificationRepository.isNotificationAccessGranted(context)
                val wasGranted = hasNotifAccess
                hasNotifAccess = nowGranted
                hasUnrestrictedBattery = XiaomiPermissionHelper.isIgnoringBatteryOptimizations(context)
                if (nowGranted) {
                    NotificationRepository.ensureListenerBoundIfPermitted(context)
                    if (!wasGranted) {
                        WidgetRenderer.updateAllWidgets(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allCoreGranted = hasNotifAccess && hasUnrestrictedBattery
    val showFullChecklist = !allCoreGranted || expandedDetails

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (!hasNotifAccess) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !hasNotifAccess -> "Notification Access Required"
                            !hasUnrestrictedBattery -> "Background Battery Setup"
                            isXiaomi -> "Permissions & Xiaomi HyperOS Ready"
                            isSamsung -> "Permissions & Samsung One UI Ready"
                            else -> "Permissions Ready"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (!hasNotifAccess) {
                            "Grant Notification Access so Spillway can expand apps with incoming messages."
                        } else if (isXiaomi) {
                            "Enable HyperOS Autostart & No Battery Restrictions so Xiaomi doesn't pause the listener."
                        } else if (isSamsung) {
                            "Set battery to Unrestricted and remove Spillway from sleeping apps so One UI doesn't stop the listener."
                        } else {
                            "Notification listener is active."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (allCoreGranted) {
                    TextButton(onClick = { expandedDetails = !expandedDetails }) {
                        Text(if (expandedDetails) "Hide" else if (isSamsung) "One UI Tips" else "HyperOS Tips")
                    }
                }
            }

            AnimatedVisibility(visible = showFullChecklist) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    if (!hasNotifAccess) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Step 0: Allow restricted settings",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Spillway is installed outside the Play Store, so Android blocks Notification Access (greyed out, \"Restricted setting\"). " +
                                        "1) Tap 'Open App Info' below. " +
                                        "2) Tap the ⋮ menu (top right). " +
                                        "3) Choose 'Allow restricted settings' and confirm with your PIN/fingerprint. " +
                                        "If ⋮ is missing, first try enabling Notification Access once so the warning appears, then return here." +
                                        (if (isXiaomi) " On HyperOS you can also find extra toggles under 'Other permissions' in App Info." else "") +
                                        (if (isSamsung) " On One UI 6.1+, also turn off Settings → Security and privacy → Auto Blocker if installs/permissions are blocked." else ""),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedButton(
                                    onClick = { XiaomiPermissionHelper.openAppDetailsSettings(context) },
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    Text("Open App Info")
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // 1. Notification Access
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasNotifAccess) "✓ Notification Access granted" else "1. Grant Notification Access",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Required to display up to 3 notifications per app",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (!hasNotifAccess) {
                            Button(onClick = {
                                WidgetActionActivity.openNotificationListenerSettings(context)
                            }) {
                                Text("Enable")
                            }
                        } else {
                            AssistChip(
                                onClick = {
                                    WidgetActionActivity.openNotificationListenerSettings(context)
                                },
                                label = { Text("Active") }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 2. Unrestricted Battery
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasUnrestrictedBattery) "✓ Battery: Unrestricted" else "2. Unrestricted Battery",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (isSamsung) {
                                    "App Info → Battery → Unrestricted; also Device care → Battery → Background usage limits: remove Spillway from sleeping/deep sleeping apps"
                                } else {
                                    "Prevents PowerKeeper from killing live widget updates (App Info → Battery saver → No restrictions)"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (!hasUnrestrictedBattery) {
                            FilledTonalButton(onClick = {
                                XiaomiPermissionHelper.openBatteryUnrestrictedSettings(context)
                            }) {
                                Text("Allow")
                            }
                        } else {
                            AssistChip(
                                onClick = {
                                    XiaomiPermissionHelper.openAppDetailsSettings(context)
                                },
                                label = { Text("Allowed") }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (isSamsung && !isXiaomi) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "3. Samsung One UI Sleeping Apps",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Settings → Battery → Background usage limits: turn off 'Put unused apps to sleep' or add Spillway to 'Never sleeping apps'",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(onClick = {
                                XiaomiPermissionHelper.openAppDetailsSettings(context)
                            }) {
                                Text("Open")
                            }
                        }
                    }

                    // 3. OEM-specific background settings
                    if (isXiaomi || !isSamsung) Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "3. Xiaomi HyperOS Autostart",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Settings → Apps → Manage apps → Spillway: turn Autostart ON, Battery saver 'No restrictions', and open 'Other permissions' to allow 'Display pop-up windows while running in the background' & 'Show on lock screen'. Lock Spillway in Recents.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(onClick = {
                            XiaomiPermissionHelper.openXiaomiAutostartSettings(context)
                        }) {
                            Text("Open")
                        }
                    }
                }
            }
        }
    }
}
