package com.spillway.model

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class HslColor(
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val lightness: Float = 1f
) {
    fun toArgb(): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    companion object {
        fun fromArgb(argb: Int): HslColor {
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val delta = max - min
            val l = (max + min) / 2f
            val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
            val h = when {
                delta == 0f -> 0f
                max == r -> 60f * (((g - b) / delta) % 6f)
                max == g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }
            return HslColor(
                hue = h,
                saturation = s.coerceIn(0f, 1f),
                lightness = l.coerceIn(0f, 1f)
            )
        }
    }
}

@Serializable
enum class ToneColor {
    WHITE,
    BLACK
}

@Serializable
enum class WidgetFont(
    val displayLabel: String,
    val resKey: String,
    val isBundled: Boolean,
    val isMultiWeight: Boolean
) {
    DEFAULT(displayLabel = "Default", resKey = "default", isBundled = false, isMultiWeight = true),
    SERIF(displayLabel = "Serif", resKey = "serif", isBundled = false, isMultiWeight = true),
    MONOSPACE(displayLabel = "Monospace", resKey = "monospace", isBundled = false, isMultiWeight = true),
    SANS_CONDENSED(displayLabel = "Sans Condensed", resKey = "sans_condensed", isBundled = false, isMultiWeight = true),
    SANS_LIGHT(displayLabel = "Sans Light", resKey = "sans_light", isBundled = false, isMultiWeight = true),
    SYNE(displayLabel = "Syne", resKey = "syne", isBundled = true, isMultiWeight = true),
    SYNE_MONO(displayLabel = "Syne Mono", resKey = "syne_mono", isBundled = true, isMultiWeight = false),
    SYNE_TACTILE(displayLabel = "Syne Tactile", resKey = "syne_tactile", isBundled = true, isMultiWeight = false),
    INTER(displayLabel = "Inter", resKey = "inter", isBundled = true, isMultiWeight = true),
    VT323(displayLabel = "VT323", resKey = "vt323", isBundled = true, isMultiWeight = false),
    CORMORANT_SC(displayLabel = "Cormorant SC", resKey = "cormorant_sc", isBundled = true, isMultiWeight = true),
    FRAUNCES(displayLabel = "Fraunces", resKey = "fraunces", isBundled = true, isMultiWeight = true),
    FREDOKA(displayLabel = "Fredoka", resKey = "fredoka", isBundled = true, isMultiWeight = true);

    companion object {
        val systemEntries: List<WidgetFont> = entries.filter { !it.isBundled }
        val bundledEntries: List<WidgetFont> = entries.filter { it.isBundled }
    }
}

/**
 * Derives light/dark tone from an ARGB color's luminance.
 * Bright colors -> [ToneColor.WHITE] (black drop shadow & dark bg).
 * Dark colors -> [ToneColor.BLACK] (white drop shadow & light bg).
 */
fun toneForColorArgb(argb: Int): ToneColor {
    val r = ((argb shr 16) and 0xFF) / 255.0
    val g = ((argb shr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
    return if (luminance >= 0.5) ToneColor.WHITE else ToneColor.BLACK
}

@Serializable
enum class WidgetBackground(val displayLabel: String) {
    TRANSPARENT("None"),
    TRANSLUCENT("Translucent"),
    OPAQUE("Opaque")
}

@Serializable
data class WidgetPadding(
    val leftDp: Int = DEFAULT_HORIZONTAL_DP,
    val topDp: Int = DEFAULT_VERTICAL_DP,
    val rightDp: Int = DEFAULT_HORIZONTAL_DP,
    val bottomDp: Int = DEFAULT_VERTICAL_DP
) {
    fun normalized(): WidgetPadding = copy(
        leftDp = leftDp.coerceIn(MIN_DP, MAX_DP),
        topDp = topDp.coerceIn(MIN_DP, MAX_DP),
        rightDp = rightDp.coerceIn(MIN_DP, MAX_DP),
        bottomDp = bottomDp.coerceIn(MIN_DP, MAX_DP)
    )

    val signature: String
        get() = "${leftDp}_${topDp}_${rightDp}_${bottomDp}"

    fun displaySummary(): String = when {
        leftDp == 0 && topDp == 0 && rightDp == 0 && bottomDp == 0 -> "No padding"
        leftDp == topDp && topDp == rightDp && rightDp == bottomDp -> "Even spacing"
        leftDp == rightDp && topDp == bottomDp -> "Horizontal & vertical"
        else -> "Custom edges"
    }

    companion object {
        const val MIN_DP = 0
        const val MAX_DP = 48
        const val DEFAULT_HORIZONTAL_DP = 10
        const val DEFAULT_VERTICAL_DP = 4
        val DEFAULT = WidgetPadding()
    }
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
enum class BadgeTapAction(val displayLabel: String) {
    OPEN_APP("Open app"),
    OPEN_APP_AND_CLEAR("Open & clear"),
    OPEN_OVERLAY("Show overlay")
}

@Serializable
enum class MonochromeTint(val displayLabel: String) {
    MATCH_TEXT("Match text"),
    MATERIAL_YOU("Material You")
}

@Serializable
enum class SystemIconShape(val displayLabel: String) {
    DEFAULT("Default"),
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    TEARDROP("Teardrop"),
    HEXAGON("Hexagon"),
    TRIANGLE("Triangle"),
    CLOUD("Cloud")
}

@Serializable
enum class IconShape(val displayLabel: String) {
    GLYPH_ONLY("Glyph"),
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    TEARDROP("Teardrop"),
    HEXAGON("Hexagon"),
    TRIANGLE("Triangle"),
    CLOUD("Cloud")
}

@Serializable
sealed interface IconStyle {
    val cacheKey: String

    @Serializable
    data class System(
        val shape: SystemIconShape = SystemIconShape.DEFAULT
    ) : IconStyle {
        override val cacheKey: String
            get() = if (shape == SystemIconShape.DEFAULT) "system" else "system:${shape.name}"
    }

    @Serializable
    data class IconPack(
        val packageName: String,
        val tintToTextColor: Boolean = false
    ) : IconStyle {
        override val cacheKey: String
            get() = if (tintToTextColor) "pack:$packageName:tint" else "pack:$packageName"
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
enum class TempDuration(val displayLabel: String, val durationMs: Long) {
    ONE_DAY("1 day", 1L * 24L * 60L * 60L * 1000L),
    THREE_DAYS("3 days", 3L * 24L * 60L * 60L * 1000L),
    ONE_WEEK("1 week", 7L * 24L * 60L * 60L * 1000L),
    TWO_WEEKS("2 weeks", 14L * 24L * 60L * 60L * 1000L),
    ONE_MONTH("1 month", 30L * 24L * 60L * 60L * 1000L)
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
    val maxNotifications: Int = 3,
    /** Optional epoch ms when a temporarily-added app expires; null means permanent. */
    val expiresAtEpochMs: Long? = null
) {
    val displayLabel: String
        get() = customLabel?.takeIf { it.isNotBlank() } ?: cachedLabel

    fun isExpiredAt(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtEpochMs != null && nowMs >= expiresAtEpochMs

    fun isActiveAt(nowMs: Long = System.currentTimeMillis()): Boolean =
        !isExpiredAt(nowMs)

    fun isTemporaryAt(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtEpochMs != null && nowMs < expiresAtEpochMs

    fun formatRemainingLabel(nowMs: Long = System.currentTimeMillis()): String? {
        val exp = expiresAtEpochMs ?: return null
        val remainingMs = exp - nowMs
        if (remainingMs <= 0L) return null
        val hours = remainingMs / (60L * 60L * 1000L)
        val days = remainingMs / (24L * 60L * 60L * 1000L)
        return when {
            days >= 1L -> "${days}d left"
            hours >= 1L -> "${hours}h left"
            else -> "<1h left"
        }
    }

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

    companion object {
        const val TEMPORARY_GROUP_NAME = "Temporary"
    }
}

@Serializable
enum class ActionButtonMode(val displayLabel: String) {
    NONE("None"),
    SEARCH("Search"),
    APPS("Apps")
}

@Serializable
data class WidgetConfig(
    val appWidgetId: Int,
    val textColor: ToneColor = ToneColor.WHITE,
    /** Optional HSL custom text color. When null, uses [textColor] (WHITE or BLACK). */
    val customTextColor: HslColor? = null,
    /** Optional per-element HSL color override for tinted icons. When null, inherits base color. */
    val iconColorOverride: HslColor? = null,
    /** Optional per-element HSL color override for notification titles & app labels. When null, inherits base color. */
    val titleColorOverride: HslColor? = null,
    /** Optional per-element HSL color override for notification body text. When null, inherits base color. */
    val notifTextColorOverride: HslColor? = null,
    val dropShadow: Boolean = true,
    val background: WidgetBackground = WidgetBackground.TRANSPARENT,
    val size: WidgetSize = WidgetSize.M,
    val padding: WidgetPadding = WidgetPadding.DEFAULT,
    val alignment: WidgetAlignment = WidgetAlignment.LEFT,
    val appLabelVisibility: AppLabelVisibility = AppLabelVisibility.NO_NOTIFICATIONS,
    val badgeTapAction: BadgeTapAction = BadgeTapAction.OPEN_OVERLAY,
    val actionButtonMode: ActionButtonMode = ActionButtonMode.NONE,
    val actionButtonIconOverride: IconOverride? = null,
    val smartDisplayNotifications: Boolean = true,
    val font: WidgetFont = WidgetFont.DEFAULT,
    val iconStyle: IconStyle = IconStyle.System(),
    val groups: List<AppGroup> = emptyList(),
    /** When true, renders hardcoded demo notifications with real device/icon-pack icons. */
    val isDemo: Boolean = false
) {
    /** Optional ARGB representation of [customTextColor]. */
    val customTextColorArgb: Int?
        get() = customTextColor?.toArgb()

    /** Effective ARGB base text color int (custom when set, otherwise WHITE or #111111 for BLACK). */
    val effectiveTextColorArgb: Int
        get() = customTextColorArgb ?: if (textColor == ToneColor.WHITE) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()

    /** Optional ARGB representation of [iconColorOverride]. */
    val iconColorOverrideArgb: Int?
        get() = iconColorOverride?.toArgb()

    /** Optional ARGB representation of [titleColorOverride]. */
    val titleColorOverrideArgb: Int?
        get() = titleColorOverride?.toArgb()

    /** Optional ARGB representation of [notifTextColorOverride]. */
    val notifTextColorOverrideArgb: Int?
        get() = notifTextColorOverride?.toArgb()

    /** Effective ARGB color used for tinted icons (override when set, otherwise base color). */
    val effectiveIconColorArgb: Int
        get() = iconColorOverrideArgb ?: effectiveTextColorArgb

    /** Effective ARGB color used for notification bold titles and app labels. */
    val effectiveTitleColorArgb: Int
        get() = titleColorOverrideArgb ?: effectiveTextColorArgb

    /** Effective ARGB color used for notification body text. */
    val effectiveNotifTextColorArgb: Int
        get() = notifTextColorOverrideArgb ?: effectiveTextColorArgb

    /**
     * Effective light/dark polarity derived from the base color ([effectiveTextColorArgb]).
     * Drives dynamic drop-shadow contrast and translucent/opaque background polarity.
     */
    val effectiveTone: ToneColor
        get() = customTextColorArgb?.let(::toneForColorArgb) ?: textColor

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
