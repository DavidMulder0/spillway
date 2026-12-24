package com.spillway.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ToneColor {
    WHITE,
    BLACK
}

@Serializable
enum class WidgetBackground(val displayLabel: String) {
    TRANSPARENT("None"),
    TRANSLUCENT("Translucent"),
    OPAQUE("Opaque")
}

@Serializable
enum class WidgetAlignment(val displayLabel: String) {
    LEFT("Left"),
    RIGHT("Right")
}

@Serializable
enum class AppLabelVisibility(val displayLabel: String) {
    NO_NOTIFICATIONS("When no notifications"),
    NEVER("Never")
}

@Serializable
enum class MonochromeTint(val displayLabel: String) {
    MATCH_TEXT("Match text"),
    MATERIAL_YOU("Material You")
}

@Serializable
enum class IconShape(val displayLabel: String) {
    GLYPH_ONLY("Glyph"),
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded")
}

@Serializable
sealed interface IconStyle {
    val cacheKey: String

    @Serializable
    data object System : IconStyle {
        override val cacheKey: String = "system"
    }

    @Serializable
    data class IconPack(val packageName: String) : IconStyle {
        override val cacheKey: String
            get() = "pack:$packageName"
    }

    @Serializable
    data class Monochrome(
        val tint: MonochromeTint = MonochromeTint.MATCH_TEXT,
        val shape: IconShape = IconShape.GLYPH_ONLY
    ) : IconStyle {
        override val cacheKey: String
            get() = "mono:${tint.name}:${shape.name}"
    }

    @Serializable
    data object None : IconStyle {
        override val cacheKey: String = "none"
    }
}

/**
 * Widget sizing tiers from XXS up to XXL.
 * XS matches the original compact baseline metrics (40dp icon, 15.5sp label, 13.5sp notifications).
 */
@Serializable
enum class WidgetSize(
    val displayLabel: String,
    val iconSizeDp: Float,
    val iconSlotDp: Float,
    val collapsedGapDp: Float,
    val textGapDp: Float,
    val rowHorizontalPaddingDp: Float,
    val rowVerticalPaddingDp: Float,
    val labelSp: Float,
    val notifSp: Float,
    val notifLineVerticalPaddingDp: Float,
    val statusIconDp: Float
) {
    XXS(
        displayLabel = "XXS",
        iconSizeDp = 32f,
        iconSlotDp = 36f,
        collapsedGapDp = 6f,
        textGapDp = 10f,
        rowHorizontalPaddingDp = 6f,
        rowVerticalPaddingDp = 3f,
        labelSp = 13.5f,
        notifSp = 12.0f,
        notifLineVerticalPaddingDp = 1.5f,
        statusIconDp = 22f
    ),
    XS(
        displayLabel = "XS",
        iconSizeDp = 40f,
        iconSlotDp = 44f,
        collapsedGapDp = 8f,
        textGapDp = 12f,
        rowHorizontalPaddingDp = 8f,
        rowVerticalPaddingDp = 4f,
        labelSp = 15.5f,
        notifSp = 13.5f,
        notifLineVerticalPaddingDp = 2.0f,
        statusIconDp = 26f
    ),
    S(
        displayLabel = "S",
        iconSizeDp = 46f,
        iconSlotDp = 50f,
        collapsedGapDp = 9f,
        textGapDp = 13f,
        rowHorizontalPaddingDp = 8f,
        rowVerticalPaddingDp = 5f,
        labelSp = 17.5f,
        notifSp = 15.0f,
        notifLineVerticalPaddingDp = 2.5f,
        statusIconDp = 30f
    ),
    M(
        displayLabel = "M",
        iconSizeDp = 52f,
        iconSlotDp = 56f,
        collapsedGapDp = 10f,
        textGapDp = 14f,
        rowHorizontalPaddingDp = 10f,
        rowVerticalPaddingDp = 6f,
        labelSp = 19.5f,
        notifSp = 16.5f,
        notifLineVerticalPaddingDp = 3.0f,
        statusIconDp = 34f
    ),
    L(
        displayLabel = "L",
        iconSizeDp = 58f,
        iconSlotDp = 62f,
        collapsedGapDp = 11f,
        textGapDp = 16f,
        rowHorizontalPaddingDp = 10f,
        rowVerticalPaddingDp = 7f,
        labelSp = 22.0f,
        notifSp = 18.5f,
        notifLineVerticalPaddingDp = 3.5f,
        statusIconDp = 38f
    ),
    XL(
        displayLabel = "XL",
        iconSizeDp = 66f,
        iconSlotDp = 70f,
        collapsedGapDp = 12f,
        textGapDp = 18f,
        rowHorizontalPaddingDp = 12f,
        rowVerticalPaddingDp = 8f,
        labelSp = 24.5f,
        notifSp = 20.5f,
        notifLineVerticalPaddingDp = 4.0f,
        statusIconDp = 42f
    ),
    XXL(
        displayLabel = "XXL",
        iconSizeDp = 74f,
        iconSlotDp = 78f,
        collapsedGapDp = 14f,
        textGapDp = 20f,
        rowHorizontalPaddingDp = 12f,
        rowVerticalPaddingDp = 10f,
        labelSp = 27.5f,
        notifSp = 23.0f,
        notifLineVerticalPaddingDp = 4.5f,
        statusIconDp = 48f
    )
}

@Serializable
data class IconOverride(val packPackage: String, val drawableName: String) {
    val cacheKey: String get() = "ovr:$packPackage/$drawableName"
}

@Serializable
data class AppEntry(
    val packageName: String,
    val activityName: String,
    val userSerialNumber: Long = 0L,
    val cachedLabel: String,
    val iconOverride: IconOverride? = null,
    /** User-chosen title shown in the widget; null uses the app's own label. */
    val customLabel: String? = null,
    /** Max notification lines shown for this app (0..10). */
    val maxNotifications: Int = 3
) {
    val displayLabel: String
        get() = customLabel?.takeIf { it.isNotBlank() } ?: cachedLabel

    /** Fingerprint of row-affecting per-app settings; used in stableIds. */
    val rowSig: String
        get() = "$iconSig|${customLabel.orEmpty()}|$maxNotifications"

    /** Identity plus icon override; used in stableIds and bitmap keys. */
    val iconSig: String
        get() = iconOverride?.let { "$uniqueKey!${it.cacheKey}" } ?: uniqueKey

    /** Unique key across main profile, Work Profile, and Xiaomi Dual Apps. */
    val uniqueKey: String
        get() = "$packageName/$activityName#$userSerialNumber"

    /** Key matching notifications posted by a package under a specific user profile. */
    val packageProfileKey: PackageProfileKey
        get() = PackageProfileKey(packageName = packageName, userSerialNumber = userSerialNumber)
}

data class PackageProfileKey(
    val packageName: String,
    val userSerialNumber: Long
)

@Serializable
enum class NetworkCondition(val displayLabel: String, val shortLabel: String) {
    WIFI("Wi-Fi", "Wi-Fi"),
    MOBILE_DATA("Mobile data", "Mobile"),
    NO_INTERNET("No internet", "Offline")
}

@Serializable
enum class GroupDisplayMode(val displayLabel: String) {
    APPS("Apps"),
    ICON_ROW("Icon row"),
    FOLDER("Folder")
}

@Serializable
data class AppGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val isCollapsible: Boolean = false,
    /** Explicit mode; null falls back to [isCollapsible] for backward compatibility. */
    val displayMode: GroupDisplayMode? = null,
    /** User-chosen icon override for [GroupDisplayMode.FOLDER]; null uses auto default. */
    val folderIconOverride: IconOverride? = null,
    val visibleOnNetworks: Set<NetworkCondition> = emptySet(),
    val apps: List<AppEntry> = emptyList()
) {
    val effectiveDisplayMode: GroupDisplayMode
        get() = displayMode ?: if (isCollapsible) GroupDisplayMode.ICON_ROW else GroupDisplayMode.APPS

    /** True when the group is restricted to a strict subset of network conditions. */
    val hasNetworkFilter: Boolean
        get() = visibleOnNetworks.isNotEmpty() && visibleOnNetworks.size < NetworkCondition.entries.size

    fun isVisibleOn(condition: NetworkCondition): Boolean =
        !hasNetworkFilter || condition in visibleOnNetworks
}

@Serializable
data class WidgetConfig(
    val appWidgetId: Int,
    val textColor: ToneColor = ToneColor.WHITE,
    val dropShadow: Boolean = true,
    val background: WidgetBackground = WidgetBackground.TRANSPARENT,
    val size: WidgetSize = WidgetSize.M,
    val alignment: WidgetAlignment = WidgetAlignment.LEFT,
    val appLabelVisibility: AppLabelVisibility = AppLabelVisibility.NO_NOTIFICATIONS,
    val iconStyle: IconStyle = IconStyle.System,
    val groups: List<AppGroup> = emptyList(),
    /** When true, renders hardcoded demo notifications with real device/icon-pack icons. */
    val isDemo: Boolean = false
) {
    val totalAppCount: Int
        get() = groups.sumOf { it.apps.size }

    /**
     * Human-readable label derived from the widget's app entries, e.g.
     * "Empty Widget", "Signal", "Signal, Camera", or "Signal, Camera & 4 more".
     */
    fun displayTitle(emptyFallback: String = "Empty Widget"): String {
        val labels = groups.asSequence()
            .flatMap { it.apps.asSequence() }
            .map { it.displayLabel.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        return when (labels.size) {
            0 -> emptyFallback
            1 -> labels[0]
            2 -> "${labels[0]}, ${labels[1]}"
            else -> "${labels[0]}, ${labels[1]} & ${labels.size - 2} more"
        }
    }
}
