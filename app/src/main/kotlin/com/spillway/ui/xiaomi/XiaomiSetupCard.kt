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

enum class DeviceBrand {
    XIAOMI,
    SAMSUNG,
    OPPO_FAMILY,
    VIVO_FAMILY,
    HONOR_HUAWEI,
    NOTHING,
    GENERIC
}

object XiaomiPermissionHelper {

    fun detectDeviceBrand(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        hasMiuiSecurityCenter: Boolean = false
    ): DeviceBrand {
        val m = manufacturer.trim().lowercase()
        val b = brand.trim().lowercase()
        val keys = setOf(m, b)
        return when {
            keys.any { it in setOf("xiaomi", "redmi", "poco") } || hasMiuiSecurityCenter -> DeviceBrand.XIAOMI
            "samsung" in keys -> DeviceBrand.SAMSUNG
            keys.any { it in setOf("oppo", "oneplus", "realme") } -> DeviceBrand.OPPO_FAMILY
            keys.any { it in setOf("vivo", "iqoo") } -> DeviceBrand.VIVO_FAMILY
            keys.any { it in setOf("honor", "huawei") } -> DeviceBrand.HONOR_HUAWEI
            "nothing" in keys -> DeviceBrand.NOTHING
            else -> DeviceBrand.GENERIC
        }
    }

    fun detectDeviceBrand(context: Context): DeviceBrand {
        val hasMiuiSecurityCenter = runCatching {
            context.packageManager.getPackageInfo("com.miui.securitycenter", 0)
            true
        }.getOrDefault(false)
        return detectDeviceBrand(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            hasMiuiSecurityCenter = hasMiuiSecurityCenter
        )
    }

    fun isXiaomiFamilyDevice(context: Context): Boolean =
        detectDeviceBrand(context) == DeviceBrand.XIAOMI

    fun isSamsungDevice(): Boolean =
        detectDeviceBrand() == DeviceBrand.SAMSUNG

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

    fun openOemBackgroundSettings(context: Context, brand: DeviceBrand = detectDeviceBrand(context)) {
        val candidates = when (brand) {
            DeviceBrand.XIAOMI -> listOf(
                Intent("miui.intent.action.OP_AUTO_START").apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                },
                componentIntent(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                ),
                Intent("miui.intent.action.POWER_HIDE_MODE_APP_LIST").apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                }
            )
            DeviceBrand.SAMSUNG -> listOf(
                componentIntent(
                    "com.samsung.android.lool",
                    "com.samsung.android.sm.battery.ui.BatteryActivity"
                ),
                componentIntent(
                    "com.samsung.android.lool",
                    "com.samsung.android.sm.ui.battery.BatteryActivity"
                ),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            )
            DeviceBrand.OPPO_FAMILY -> listOf(
                componentIntent(
                    "com.oplus.battery",
                    "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"
                ),
                componentIntent(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                ),
                componentIntent(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.startupapp.StartupAppListActivity"
                ),
                componentIntent(
                    "com.oneplus.security",
                    "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
                )
            )
            DeviceBrand.VIVO_FAMILY -> listOf(
                componentIntent(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
                ),
                componentIntent(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
                ),
                componentIntent(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                )
            )
            DeviceBrand.HONOR_HUAWEI -> listOf(
                componentIntent(
                    "com.hihonor.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                ),
                componentIntent(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                ),
                componentIntent(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity"
                )
            )
            DeviceBrand.NOTHING -> listOf(
                Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            )
            DeviceBrand.GENERIC -> emptyList()
        }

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

    fun openXiaomiAutostartSettings(context: Context) {
        openOemBackgroundSettings(context, DeviceBrand.XIAOMI)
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

    private fun componentIntent(pkg: String, cls: String): Intent = Intent().apply {
        component = ComponentName(pkg, cls)
    }
}

private data class BrandSetupCopy(
    val readyTitle: String,
    val readySummary: String,
    val tipsButtonLabel: String,
    val restrictedSettingsNote: String,
    val batteryStepDescription: String,
    val oemStepTitle: String?,
    val oemStepDescription: String?
)

private fun brandSetupCopy(brand: DeviceBrand): BrandSetupCopy = when (brand) {
    DeviceBrand.XIAOMI -> BrandSetupCopy(
        readyTitle = "Permissions & Xiaomi HyperOS Ready",
        readySummary = "Enable HyperOS Background autostart & No restrictions so Xiaomi doesn't pause the listener.",
        tipsButtonLabel = "HyperOS Tips",
        restrictedSettingsNote = " On HyperOS you can also find extra toggles under 'Other permissions' in App Info.",
        batteryStepDescription = "Prevents PowerKeeper from killing live widget updates (App Info → Battery / Battery saver → No restrictions)",
        oemStepTitle = "3. Xiaomi HyperOS Background Autostart",
        oemStepDescription = "Settings → Apps → Manage apps → Spillway: turn Background autostart ON, and open 'Other permissions' to allow 'Display pop-up windows while running in the background' & 'Show on lock screen'. Lock Spillway in Recents."
    )
    DeviceBrand.SAMSUNG -> BrandSetupCopy(
        readyTitle = "Permissions & Samsung One UI Ready",
        readySummary = "Set battery to Unrestricted and add Spillway to Never sleeping apps so One UI doesn't stop the listener.",
        tipsButtonLabel = "One UI Tips",
        restrictedSettingsNote = " On One UI 6.1+, also turn off Settings → Security and privacy → Auto Blocker if installs/permissions are blocked.",
        batteryStepDescription = "Prevents One UI from pausing live widget updates (App Info → Battery → Unrestricted)",
        oemStepTitle = "3. Samsung One UI Sleeping Apps",
        oemStepDescription = "Settings → Battery → Background usage limits: add Spillway to 'Never sleeping apps' so One UI won't put it to sleep."
    )
    DeviceBrand.OPPO_FAMILY -> BrandSetupCopy(
        readyTitle = "Permissions & Battery Setup Ready",
        readySummary = "Allow background activity & auto-launch so ColorOS/OxygenOS doesn't stop the listener.",
        tipsButtonLabel = "Background Tips",
        restrictedSettingsNote = "",
        batteryStepDescription = "App Info → Battery usage → turn on 'Allow background activity' (Don't optimize)",
        oemStepTitle = "3. Auto-Launch & Lock in Recents",
        oemStepDescription = "Enable 'Allow auto-launch' in App Info → Battery usage (or App Management). Open Recents, tap ⋮ on Spillway, and choose 'Lock'."
    )
    DeviceBrand.VIVO_FAMILY -> BrandSetupCopy(
        readyTitle = "Permissions & Battery Setup Ready",
        readySummary = "Enable Autostart and High background power usage so vivo doesn't stop the listener.",
        tipsButtonLabel = "Background Tips",
        restrictedSettingsNote = "",
        batteryStepDescription = "App Info → Battery → choose 'Unrestricted' or enable 'High background power usage'",
        oemStepTitle = "3. vivo / iQOO Autostart",
        oemStepDescription = "Settings → Apps → Autostart (or Background power consumption management): allow Spillway to auto-start and run in the background."
    )
    DeviceBrand.HONOR_HUAWEI -> BrandSetupCopy(
        readyTitle = "Permissions & App Launch Ready",
        readySummary = "Switch App launch to manual so MagicOS/EMUI doesn't stop the listener.",
        tipsButtonLabel = "App Launch Tips",
        restrictedSettingsNote = "",
        batteryStepDescription = "App Info → Battery → App launch (or Power usage details → App launch)",
        oemStepTitle = "3. Manual App Launch",
        oemStepDescription = "Settings → Battery → App launch → Spillway: turn off 'Manage automatically', then enable 'Auto-launch', 'Secondary launch', and 'Run in background'."
    )
    DeviceBrand.NOTHING -> BrandSetupCopy(
        readyTitle = "Permissions & Nothing OS Ready",
        readySummary = "Set battery to Unrestricted so Nothing OS keeps the listener active.",
        tipsButtonLabel = "Nothing OS Tips",
        restrictedSettingsNote = "",
        batteryStepDescription = "App Info → App battery usage → choose 'Unrestricted'",
        oemStepTitle = "3. Sleep Standby Optimization",
        oemStepDescription = "If widget updates pause overnight, open Settings → Battery → Sleep standby optimization and turn it off."
    )
    DeviceBrand.GENERIC -> BrandSetupCopy(
        readyTitle = "Permissions Ready",
        readySummary = "Notification listener is active.",
        tipsButtonLabel = "Setup Details",
        restrictedSettingsNote = "",
        batteryStepDescription = "Keeps live widget updates running reliably (App Info → Battery → Unrestricted)",
        oemStepTitle = null,
        oemStepDescription = null
    )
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
    val deviceBrand = remember { XiaomiPermissionHelper.detectDeviceBrand(context) }
    val brandCopy = remember(deviceBrand) { brandSetupCopy(deviceBrand) }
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
                            else -> brandCopy.readyTitle
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (!hasNotifAccess) {
                            "Grant Notification Access so Spillway can expand apps with incoming messages."
                        } else {
                            brandCopy.readySummary
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (allCoreGranted) {
                    TextButton(onClick = { expandedDetails = !expandedDetails }) {
                        Text(if (expandedDetails) "Hide" else brandCopy.tipsButtonLabel)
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
                                        brandCopy.restrictedSettingsNote,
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
                                text = brandCopy.batteryStepDescription,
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

                    // 3. OEM-specific background settings (omitted on generic/stock Android)
                    val oemTitle = brandCopy.oemStepTitle
                    val oemDescription = brandCopy.oemStepDescription
                    if (oemTitle != null && oemDescription != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = oemTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = oemDescription,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(onClick = {
                                XiaomiPermissionHelper.openOemBackgroundSettings(context, deviceBrand)
                            }) {
                                Text("Open")
                            }
                        }
                    }
                }
            }
        }
    }
}
