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
                        } else {
                            "Notification listener is active."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (allCoreGranted) {
                    TextButton(onClick = { expandedDetails = !expandedDetails }) {
                        Text(if (expandedDetails) "Hide" else "HyperOS Tips")
                    }
                }
            }

            AnimatedVisibility(visible = showFullChecklist) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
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
                                text = "Prevents PowerKeeper from killing live widget updates",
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

                    // 3. Xiaomi HyperOS Background Autostart & App Info
                    Row(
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
                                text = "Keep Background Autostart ON & 'Pause app activity if unused' OFF",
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
