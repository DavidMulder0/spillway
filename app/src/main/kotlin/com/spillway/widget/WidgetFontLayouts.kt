package com.spillway.widget

import com.spillway.R
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetFont

/**
 * Compile-time-checked lookup table mapping system fonts to either the base XML layouts
 * (for [WidgetFont.DEFAULT]) or build-time generated `generateWidgetFontLayouts` variants.
 *
 * Bundled Google Fonts are rendered via [TextBitmapRenderer] into the `widget_item_*_bitmap*.xml`
 * layouts because launcher processes (e.g. Xiaomi HyperOS) ignore cross-process `@font/...` XML refs.
 */
internal object WidgetFontLayouts {

    private fun variantIndex(
        tone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment
    ): Int {
        val rightBit = if (alignment == WidgetAlignment.RIGHT) 4 else 0
        val blackBit = if (tone == ToneColor.BLACK) 2 else 0
        val noShadowBit = if (!dropShadow) 1 else 0
        return rightBit or blackBit or noShadowBit
    }

    fun appLayout(
        tone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment,
        font: WidgetFont
    ): Int = when (font) {
        WidgetFont.SERIF -> APP_SERIF
        WidgetFont.MONOSPACE -> APP_MONOSPACE
        WidgetFont.SANS_CONDENSED -> APP_SANS_CONDENSED
        WidgetFont.SANS_LIGHT -> APP_SANS_LIGHT
        else -> APP_DEFAULT
    }[variantIndex(tone, dropShadow, alignment)]

    fun notifLayout(
        tone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment,
        font: WidgetFont
    ): Int = when (font) {
        WidgetFont.SERIF -> NOTIF_SERIF
        WidgetFont.MONOSPACE -> NOTIF_MONOSPACE
        WidgetFont.SANS_CONDENSED -> NOTIF_SANS_CONDENSED
        WidgetFont.SANS_LIGHT -> NOTIF_SANS_LIGHT
        else -> NOTIF_DEFAULT
    }[variantIndex(tone, dropShadow, alignment)]

    fun statusLayout(
        tone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment,
        font: WidgetFont
    ): Int = when (font) {
        WidgetFont.SERIF -> STATUS_SERIF
        WidgetFont.MONOSPACE -> STATUS_MONOSPACE
        WidgetFont.SANS_CONDENSED -> STATUS_SANS_CONDENSED
        WidgetFont.SANS_LIGHT -> STATUS_SANS_LIGHT
        else -> STATUS_DEFAULT
    }[variantIndex(tone, dropShadow, alignment)]

    fun appBitmapLayout(alignment: WidgetAlignment): Int =
        if (alignment == WidgetAlignment.RIGHT) R.layout.widget_item_app_bitmap_right else R.layout.widget_item_app_bitmap

    fun notifBitmapLayout(alignment: WidgetAlignment): Int =
        if (alignment == WidgetAlignment.RIGHT) R.layout.widget_item_notif_bitmap_right else R.layout.widget_item_notif_bitmap

    fun statusBitmapLayout(alignment: WidgetAlignment): Int =
        if (alignment == WidgetAlignment.RIGHT) R.layout.widget_item_status_bitmap_right else R.layout.widget_item_status_bitmap

    // Index order: [wb, wn, bw, bn, wb_r, wn_r, bw_r, bn_r]
    private val APP_DEFAULT = intArrayOf(
        R.layout.widget_item_app_white_black,
        R.layout.widget_item_app_white_noshadow,
        R.layout.widget_item_app_black_white,
        R.layout.widget_item_app_black_noshadow,
        R.layout.widget_item_app_white_black_right,
        R.layout.widget_item_app_white_noshadow_right,
        R.layout.widget_item_app_black_white_right,
        R.layout.widget_item_app_black_noshadow_right
    )
    private val APP_SERIF = intArrayOf(
        R.layout.widget_item_app_white_black__f_serif,
        R.layout.widget_item_app_white_noshadow__f_serif,
        R.layout.widget_item_app_black_white__f_serif,
        R.layout.widget_item_app_black_noshadow__f_serif,
        R.layout.widget_item_app_white_black_right__f_serif,
        R.layout.widget_item_app_white_noshadow_right__f_serif,
        R.layout.widget_item_app_black_white_right__f_serif,
        R.layout.widget_item_app_black_noshadow_right__f_serif
    )
    private val APP_MONOSPACE = intArrayOf(
        R.layout.widget_item_app_white_black__f_monospace,
        R.layout.widget_item_app_white_noshadow__f_monospace,
        R.layout.widget_item_app_black_white__f_monospace,
        R.layout.widget_item_app_black_noshadow__f_monospace,
        R.layout.widget_item_app_white_black_right__f_monospace,
        R.layout.widget_item_app_white_noshadow_right__f_monospace,
        R.layout.widget_item_app_black_white_right__f_monospace,
        R.layout.widget_item_app_black_noshadow_right__f_monospace
    )
    private val APP_SANS_CONDENSED = intArrayOf(
        R.layout.widget_item_app_white_black__f_sans_condensed,
        R.layout.widget_item_app_white_noshadow__f_sans_condensed,
        R.layout.widget_item_app_black_white__f_sans_condensed,
        R.layout.widget_item_app_black_noshadow__f_sans_condensed,
        R.layout.widget_item_app_white_black_right__f_sans_condensed,
        R.layout.widget_item_app_white_noshadow_right__f_sans_condensed,
        R.layout.widget_item_app_black_white_right__f_sans_condensed,
        R.layout.widget_item_app_black_noshadow_right__f_sans_condensed
    )
    private val APP_SANS_LIGHT = intArrayOf(
        R.layout.widget_item_app_white_black__f_sans_light,
        R.layout.widget_item_app_white_noshadow__f_sans_light,
        R.layout.widget_item_app_black_white__f_sans_light,
        R.layout.widget_item_app_black_noshadow__f_sans_light,
        R.layout.widget_item_app_white_black_right__f_sans_light,
        R.layout.widget_item_app_white_noshadow_right__f_sans_light,
        R.layout.widget_item_app_black_white_right__f_sans_light,
        R.layout.widget_item_app_black_noshadow_right__f_sans_light
    )

    private val NOTIF_DEFAULT = intArrayOf(
        R.layout.widget_item_notif_white_black,
        R.layout.widget_item_notif_white_noshadow,
        R.layout.widget_item_notif_black_white,
        R.layout.widget_item_notif_black_noshadow,
        R.layout.widget_item_notif_white_black_right,
        R.layout.widget_item_notif_white_noshadow_right,
        R.layout.widget_item_notif_black_white_right,
        R.layout.widget_item_notif_black_noshadow_right
    )
    private val NOTIF_SERIF = intArrayOf(
        R.layout.widget_item_notif_white_black__f_serif,
        R.layout.widget_item_notif_white_noshadow__f_serif,
        R.layout.widget_item_notif_black_white__f_serif,
        R.layout.widget_item_notif_black_noshadow__f_serif,
        R.layout.widget_item_notif_white_black_right__f_serif,
        R.layout.widget_item_notif_white_noshadow_right__f_serif,
        R.layout.widget_item_notif_black_white_right__f_serif,
        R.layout.widget_item_notif_black_noshadow_right__f_serif
    )
    private val NOTIF_MONOSPACE = intArrayOf(
        R.layout.widget_item_notif_white_black__f_monospace,
        R.layout.widget_item_notif_white_noshadow__f_monospace,
        R.layout.widget_item_notif_black_white__f_monospace,
        R.layout.widget_item_notif_black_noshadow__f_monospace,
        R.layout.widget_item_notif_white_black_right__f_monospace,
        R.layout.widget_item_notif_white_noshadow_right__f_monospace,
        R.layout.widget_item_notif_black_white_right__f_monospace,
        R.layout.widget_item_notif_black_noshadow_right__f_monospace
    )
    private val NOTIF_SANS_CONDENSED = intArrayOf(
        R.layout.widget_item_notif_white_black__f_sans_condensed,
        R.layout.widget_item_notif_white_noshadow__f_sans_condensed,
        R.layout.widget_item_notif_black_white__f_sans_condensed,
        R.layout.widget_item_notif_black_noshadow__f_sans_condensed,
        R.layout.widget_item_notif_white_black_right__f_sans_condensed,
        R.layout.widget_item_notif_white_noshadow_right__f_sans_condensed,
        R.layout.widget_item_notif_black_white_right__f_sans_condensed,
        R.layout.widget_item_notif_black_noshadow_right__f_sans_condensed
    )
    private val NOTIF_SANS_LIGHT = intArrayOf(
        R.layout.widget_item_notif_white_black__f_sans_light,
        R.layout.widget_item_notif_white_noshadow__f_sans_light,
        R.layout.widget_item_notif_black_white__f_sans_light,
        R.layout.widget_item_notif_black_noshadow__f_sans_light,
        R.layout.widget_item_notif_white_black_right__f_sans_light,
        R.layout.widget_item_notif_white_noshadow_right__f_sans_light,
        R.layout.widget_item_notif_black_white_right__f_sans_light,
        R.layout.widget_item_notif_black_noshadow_right__f_sans_light
    )

    private val STATUS_DEFAULT = intArrayOf(
        R.layout.widget_item_status_white_black,
        R.layout.widget_item_status_white_noshadow,
        R.layout.widget_item_status_black_white,
        R.layout.widget_item_status_black_noshadow,
        R.layout.widget_item_status_white_black_right,
        R.layout.widget_item_status_white_noshadow_right,
        R.layout.widget_item_status_black_white_right,
        R.layout.widget_item_status_black_noshadow_right
    )
    private val STATUS_SERIF = intArrayOf(
        R.layout.widget_item_status_white_black__f_serif,
        R.layout.widget_item_status_white_noshadow__f_serif,
        R.layout.widget_item_status_black_white__f_serif,
        R.layout.widget_item_status_black_noshadow__f_serif,
        R.layout.widget_item_status_white_black_right__f_serif,
        R.layout.widget_item_status_white_noshadow_right__f_serif,
        R.layout.widget_item_status_black_white_right__f_serif,
        R.layout.widget_item_status_black_noshadow_right__f_serif
    )
    private val STATUS_MONOSPACE = intArrayOf(
        R.layout.widget_item_status_white_black__f_monospace,
        R.layout.widget_item_status_white_noshadow__f_monospace,
        R.layout.widget_item_status_black_white__f_monospace,
        R.layout.widget_item_status_black_noshadow__f_monospace,
        R.layout.widget_item_status_white_black_right__f_monospace,
        R.layout.widget_item_status_white_noshadow_right__f_monospace,
        R.layout.widget_item_status_black_white_right__f_monospace,
        R.layout.widget_item_status_black_noshadow_right__f_monospace
    )
    private val STATUS_SANS_CONDENSED = intArrayOf(
        R.layout.widget_item_status_white_black__f_sans_condensed,
        R.layout.widget_item_status_white_noshadow__f_sans_condensed,
        R.layout.widget_item_status_black_white__f_sans_condensed,
        R.layout.widget_item_status_black_noshadow__f_sans_condensed,
        R.layout.widget_item_status_white_black_right__f_sans_condensed,
        R.layout.widget_item_status_white_noshadow_right__f_sans_condensed,
        R.layout.widget_item_status_black_white_right__f_sans_condensed,
        R.layout.widget_item_status_black_noshadow_right__f_sans_condensed
    )
    private val STATUS_SANS_LIGHT = intArrayOf(
        R.layout.widget_item_status_white_black__f_sans_light,
        R.layout.widget_item_status_white_noshadow__f_sans_light,
        R.layout.widget_item_status_black_white__f_sans_light,
        R.layout.widget_item_status_black_noshadow__f_sans_light,
        R.layout.widget_item_status_white_black_right__f_sans_light,
        R.layout.widget_item_status_white_noshadow_right__f_sans_light,
        R.layout.widget_item_status_black_white_right__f_sans_light,
        R.layout.widget_item_status_black_noshadow_right__f_sans_light
    )
}
