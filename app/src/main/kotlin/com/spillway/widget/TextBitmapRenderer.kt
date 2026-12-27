package com.spillway.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.LruCache
import android.util.TypedValue
import com.spillway.R
import com.spillway.model.ToneColor
import com.spillway.model.WidgetAlignment
import com.spillway.model.WidgetFont
import com.spillway.notification.FilteredNotification
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Renders bundled Google Fonts to tight, crisp `ARGB_8888` bitmaps inside Spillway's own process.
 *
 * Launcher processes such as Xiaomi HyperOS (`com.miui.home`) ignore cross-process XML
 * `android:fontFamily="@font/..."` references in `RemoteViews`, whereas system fonts work natively
 * in `TextView`. Drawing bundled fonts via [StaticLayout] preserves real bold/regular spans,
 * drop shadows, custom colors, and `ellipsize="end"` truncation on every launcher.
 */
internal object TextBitmapRenderer {

    private const val MAX_BITMAP_WIDTH_PX = 1200
    private const val MAX_BITMAP_HEIGHT_PX = 256
    private const val SHADOW_RADIUS_DP = 3.5f
    private const val SHADOW_DY_DP = 1.0f
    private const val SHADOW_PAD_FACTOR = 0.6f
    private const val WHITE_SHADOW_COLOR = 0xD9000000.toInt()
    private const val BLACK_SHADOW_COLOR = 0xE6FFFFFF.toInt()

    /** Vertical padding already baked into each rasterized bitmap for its drop shadow. */
    fun shadowPadTopPx(density: Float, dropShadow: Boolean): Int =
        if (dropShadow) ceil(SHADOW_RADIUS_DP * density * SHADOW_PAD_FACTOR).toInt() + 1 else 0

    /** Vertical bottom padding already baked into each rasterized bitmap for its drop shadow. */
    fun shadowPadBottomPx(density: Float, dropShadow: Boolean): Int =
        if (dropShadow) ceil(SHADOW_RADIUS_DP * density * SHADOW_PAD_FACTOR + SHADOW_DY_DP * density).toInt() + 1 else 0

    private val typefaceCache = HashMap<WidgetFont, Typeface>()

    // ~8 MB in-memory bitmap cache so scrolling and partial updates avoid re-rasterizing unchanged lines.
    private val bitmapCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun getTypeface(context: Context, font: WidgetFont): Typeface {
        val appContext = context.applicationContext
        synchronized(typefaceCache) {
            typefaceCache[font]?.let { return it }
            val loaded = when (font) {
                WidgetFont.DEFAULT -> Typeface.DEFAULT
                WidgetFont.SERIF -> Typeface.SERIF
                WidgetFont.MONOSPACE -> Typeface.MONOSPACE
                WidgetFont.SANS_CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                WidgetFont.SANS_LIGHT -> Typeface.create("sans-serif-light", Typeface.NORMAL)
                WidgetFont.SYNE -> appContext.resources.getFont(R.font.syne)
                WidgetFont.SYNE_MONO -> appContext.resources.getFont(R.font.syne_mono)
                WidgetFont.SYNE_TACTILE -> appContext.resources.getFont(R.font.syne_tactile)
                WidgetFont.INTER -> appContext.resources.getFont(R.font.inter)
                WidgetFont.VT323 -> appContext.resources.getFont(R.font.vt323)
                WidgetFont.CORMORANT_SC -> appContext.resources.getFont(R.font.cormorant_sc)
                WidgetFont.FRAUNCES -> appContext.resources.getFont(R.font.fraunces)
                WidgetFont.FREDOKA -> appContext.resources.getFont(R.font.fredoka)
            }
            typefaceCache[font] = loaded
            return loaded
        }
    }

    fun renderLabel(
        context: Context,
        text: String,
        font: WidgetFont,
        sizeSp: Float,
        colorArgb: Int,
        effectiveTone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment,
        maxWidthPx: Int,
        center: Boolean = false
    ): Bitmap {
        val content = if (text.isEmpty()) " " else text
        val key = "lbl|${font.name}|$sizeSp|$colorArgb|${effectiveTone.name}|$dropShadow|${alignment.name}|$center|$maxWidthPx|${content}"
        bitmapCache.get(key)?.let { return it }

        val boldTypeface = if (font.isMultiWeight) {
            Typeface.create(getTypeface(context, font), 500, false)
        } else {
            getTypeface(context, font)
        }
        val bitmap = renderInternal(
            context = context,
            text = content,
            baseTypeface = boldTypeface,
            sizeSp = sizeSp,
            colorArgb = colorArgb,
            effectiveTone = effectiveTone,
            dropShadow = dropShadow,
            alignment = alignment,
            maxWidthPx = maxWidthPx,
            center = center
        )
        bitmapCache.put(key, bitmap)
        return bitmap
    }

    fun renderNotification(
        context: Context,
        notif: FilteredNotification,
        font: WidgetFont,
        sizeSp: Float,
        colorArgb: Int,
        effectiveTone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment,
        maxWidthPx: Int,
        titleColorArgb: Int = colorArgb
    ): Bitmap {
        val spannable = SpannableStringBuilder()
        if (notif.title.isNotEmpty()) {
            spannable.append(notif.title)
            spannable.setSpan(
                StyleSpan(Typeface.BOLD),
                0,
                notif.title.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (titleColorArgb != colorArgb) {
                spannable.setSpan(
                    ForegroundColorSpan(titleColorArgb),
                    0,
                    notif.title.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (notif.body.isNotEmpty()) {
                spannable.append("  ")
                spannable.append(notif.body)
            }
        } else {
            spannable.append(notif.body.ifEmpty { " " })
        }

        val key = "ntf|${font.name}|$sizeSp|$colorArgb|$titleColorArgb|${effectiveTone.name}|$dropShadow|${alignment.name}|$maxWidthPx|${notif.title}\u0000${notif.body}"
        bitmapCache.get(key)?.let { return it }

        val bitmap = renderInternal(
            context = context,
            text = spannable,
            baseTypeface = getTypeface(context, font),
            sizeSp = sizeSp,
            colorArgb = colorArgb,
            effectiveTone = effectiveTone,
            dropShadow = dropShadow,
            alignment = alignment,
            maxWidthPx = maxWidthPx
        )
        bitmapCache.put(key, bitmap)
        return bitmap
    }

    private fun renderInternal(
        context: Context,
        text: CharSequence,
        baseTypeface: Typeface,
        sizeSp: Float,
        colorArgb: Int,
        effectiveTone: ToneColor,
        dropShadow: Boolean,
        alignment: WidgetAlignment,
        maxWidthPx: Int,
        center: Boolean = false
    ): Bitmap {
        val dm = context.resources.displayMetrics
        val density = dm.density
        val textSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, dm)

        val shadowRadiusPx = if (dropShadow) SHADOW_RADIUS_DP * density else 0f
        val shadowDyPx = if (dropShadow) SHADOW_DY_DP * density else 0f
        val shadowPadX = if (dropShadow) ceil(shadowRadiusPx * SHADOW_PAD_FACTOR).toInt() + 1 else 1
        val shadowPadTop = shadowPadTopPx(density, dropShadow)
        val shadowPadBottom = shadowPadBottomPx(density, dropShadow)

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = baseTypeface
            textSize = textSizePx
            color = colorArgb
            if (dropShadow) {
                val shadowColor = if (effectiveTone == ToneColor.WHITE) {
                    WHITE_SHADOW_COLOR
                } else {
                    BLACK_SHADOW_COLOR
                }
                setShadowLayer(shadowRadiusPx, 0f, shadowDyPx, shadowColor)
            }
        }

        val layoutWidth = (maxWidthPx - shadowPadX * 2)
            .coerceIn((24f * density).roundToInt(), MAX_BITMAP_WIDTH_PX - shadowPadX * 2)

        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, layoutWidth)
            .setAlignment(
                when {
                    center -> Layout.Alignment.ALIGN_CENTER
                    alignment == WidgetAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> Layout.Alignment.ALIGN_NORMAL
                }
            )
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()

        val lineWidth = ceil(layout.getLineWidth(0)).toInt().coerceAtLeast(1)
        val bitmapWidth = if (center) {
            (layoutWidth + shadowPadX * 2).coerceIn(1, MAX_BITMAP_WIDTH_PX)
        } else {
            (lineWidth + shadowPadX * 2).coerceIn(1, MAX_BITMAP_WIDTH_PX)
        }
        val bitmapHeight = (layout.height + shadowPadTop + shadowPadBottom)
            .coerceIn(1, MAX_BITMAP_HEIGHT_PX)

        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // When ALIGN_OPPOSITE is used in a wider layoutWidth, shift left so the trimmed bitmap wraps tightly.
        val xOffset = if (center) {
            shadowPadX.toFloat()
        } else {
            shadowPadX.toFloat() - layout.getLineLeft(0)
        }
        canvas.translate(xOffset, shadowPadTop.toFloat())
        layout.draw(canvas)

        return bitmap
    }
}
