package com.spillway.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.spillway.R
import com.spillway.data.IconPackFilter
import com.spillway.data.IconPackRepository
import com.spillway.data.InstalledAppsRepository
import com.spillway.model.AppEntry
import com.spillway.model.IconOverride
import com.spillway.model.IconShape
import com.spillway.model.IconStyle
import com.spillway.model.MonochromeTint
import com.spillway.model.ToneColor
import com.spillway.model.WidgetSize
import kotlin.math.abs
import kotlin.math.roundToInt

object IconBadgeRenderer {

    private const val BASELINE_XS_ICON_DP = 40f

    // Cache rendered icon bitmaps keyed by (style, tone/night, uniqueKey, targetPixelSize)
    private val baseIconCache = object : LruCache<String, Bitmap>(128) {}

    fun clearCache() {
        synchronized(baseIconCache) {
            baseIconCache.evictAll()
        }
    }

    /**
     * Evicts only cached icon bitmaps associated with [packageName] (either as the app itself
     * or as an icon pack / per-app icon override provider).
     */
    fun clearCacheForPackage(packageName: String) {
        val appMarker = "|$packageName/"
        val packMarker = "pack:$packageName|"
        val overrideMarker = "ovr:$packageName/"
        synchronized(baseIconCache) {
            val keys = baseIconCache.snapshot().keys
            for (key in keys) {
                if (key.contains(appMarker) ||
                    key.startsWith(packMarker) ||
                    key.startsWith(overrideMarker)
                ) {
                    baseIconCache.remove(key)
                }
            }
        }
    }

    fun getAppIconBitmap(
        context: Context,
        entry: AppEntry,
        size: WidgetSize = WidgetSize.XS,
        totalNotificationCount: Int = 0,
        visibleNotificationCount: Int = totalNotificationCount,
        iconStyle: IconStyle = IconStyle.System,
        textColor: ToneColor = ToneColor.WHITE
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi
        // Cap physical bitmap side to 192px so XXL widgets with many apps never exceed RemoteViews IPC parcel limits
        val sizePx = (size.iconSizeDp * density).roundToInt().coerceIn(28, 192)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val styleKey = when (iconStyle) {
            is IconStyle.Monochrome -> "${iconStyle.cacheKey}:${textColor.name}:${if (isNight) "D" else "L"}"
            else -> iconStyle.cacheKey
        }
        val cacheKey = "${entry.iconOverride?.cacheKey ?: styleKey}|${entry.uniqueKey}@$sizePx"

        val baseBitmap = synchronized(baseIconCache) {
            baseIconCache.get(cacheKey)
        } ?: renderBaseIcon(
            context = context,
            entry = entry,
            sizePx = sizePx,
            densityDpi = densityDpi,
            iconStyle = iconStyle,
            textColor = textColor,
            isNight = isNight
        ).also { rendered ->
            synchronized(baseIconCache) {
                baseIconCache.put(cacheKey, rendered)
            }
        }

        if (totalNotificationCount <= visibleNotificationCount) {
            return baseBitmap
        }

        val badgeScale = (size.iconSizeDp / BASELINE_XS_ICON_DP).coerceIn(0.8f, 1.75f)
        return overlayOverflowCountBadge(baseBitmap, totalNotificationCount, density * badgeScale)
    }

    /**
     * Renders a folder icon bitmap, resolving in priority order:
     * 1. Explicit [folderIconOverride] from any icon pack
     * 2. Auto-discovered folder drawable from the widget's active [IconStyle.IconPack]
     * 3. Built-in [R.drawable.ic_folder_default] vector tinted to match text/monochrome style
     */
    fun getFolderIconBitmap(
        context: Context,
        groupId: String,
        folderIconOverride: IconOverride?,
        size: WidgetSize = WidgetSize.XS,
        totalNotificationCount: Int = 0,
        visibleNotificationCount: Int = totalNotificationCount,
        iconStyle: IconStyle = IconStyle.System,
        textColor: ToneColor = ToneColor.WHITE
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val densityDpi = context.resources.displayMetrics.densityDpi
        val sizePx = (size.iconSizeDp * density).roundToInt().coerceIn(28, 192)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val styleKey = when (iconStyle) {
            is IconStyle.Monochrome -> "${iconStyle.cacheKey}:${textColor.name}:${if (isNight) "D" else "L"}"
            is IconStyle.System -> "${iconStyle.cacheKey}:${textColor.name}"
            else -> iconStyle.cacheKey
        }
        val cacheKey = "${folderIconOverride?.cacheKey ?: styleKey}|folder:$groupId@$sizePx"

        val baseBitmap = synchronized(baseIconCache) {
            baseIconCache.get(cacheKey)
        } ?: renderBaseFolderIcon(
            context = context,
            folderIconOverride = folderIconOverride,
            sizePx = sizePx,
            densityDpi = densityDpi,
            iconStyle = iconStyle,
            textColor = textColor,
            isNight = isNight
        ).also { rendered ->
            synchronized(baseIconCache) {
                baseIconCache.put(cacheKey, rendered)
            }
        }

        if (totalNotificationCount <= visibleNotificationCount) {
            return baseBitmap
        }

        val badgeScale = (size.iconSizeDp / BASELINE_XS_ICON_DP).coerceIn(0.8f, 1.75f)
        return overlayOverflowCountBadge(baseBitmap, totalNotificationCount, density * badgeScale)
    }

    private fun renderBaseFolderIcon(
        context: Context,
        folderIconOverride: IconOverride?,
        sizePx: Int,
        densityDpi: Int,
        iconStyle: IconStyle,
        textColor: ToneColor,
        isNight: Boolean
    ): Bitmap {
        folderIconOverride?.let { ovr ->
            val d = IconPackRepository.loadDrawableByName(context, ovr.packPackage, ovr.drawableName, densityDpi)
            if (d != null) {
                return drawDrawableToBitmap(d, sizePx)
            }
        }

        if (iconStyle is IconStyle.IconPack) {
            val packFolder = IconPackRepository.loadDefaultFolderDrawable(
                context = context,
                packPackage = iconStyle.packageName,
                densityDpi = densityDpi
            )
            if (packFolder != null) {
                return drawDrawableToBitmap(packFolder, sizePx)
            }
        }

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val (fgColor, bgColor, shape) = when (iconStyle) {
            is IconStyle.Monochrome -> {
                val (fg, bg) = resolveMonochromeColors(context, iconStyle.tint, textColor, isNight)
                Triple(fg, bg, iconStyle.shape)
            }
            else -> {
                val fg = if (textColor == ToneColor.WHITE) Color.WHITE else Color.rgb(17, 17, 17)
                Triple(fg, Color.TRANSPARENT, IconShape.GLYPH_ONLY)
            }
        }

        if (shape != IconShape.GLYPH_ONLY) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val inset = sizePx * 0.02f
            val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
            canvas.drawPath(buildShapePath(shape, bounds), bgPaint)
        }

        val vector = runCatching {
            context.resources.getDrawable(R.drawable.ic_folder_default, context.theme)?.mutate()
        }.getOrNull()
        if (vector != null) {
            vector.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            val glyphScale = if (shape == IconShape.GLYPH_ONLY) 0.90f else 0.56f
            val glyphSize = (sizePx * glyphScale).roundToInt()
            val offset = (sizePx - glyphSize) / 2
            vector.setBounds(offset, offset, offset + glyphSize, offset + glyphSize)
            vector.draw(canvas)
        }
        return bitmap
    }

    private fun drawDrawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun renderBaseIcon(
        context: Context,
        entry: AppEntry,
        sizePx: Int,
        densityDpi: Int,
        iconStyle: IconStyle,
        textColor: ToneColor,
        isNight: Boolean
    ): Bitmap {
        entry.iconOverride?.let { ovr ->
            val d = IconPackRepository.loadDrawableByName(context, ovr.packPackage, ovr.drawableName, densityDpi)
            if (d != null) {
                return drawOrFallback(applyProfileBadgeIfNeeded(context, entry, d), entry, sizePx)
            }
        }
        return when (iconStyle) {
            is IconStyle.System, is IconStyle.None -> renderSystemIcon(context, entry, sizePx, densityDpi)
            is IconStyle.IconPack -> renderIconPackIcon(
                context = context,
                entry = entry,
                packPackage = iconStyle.packageName,
                sizePx = sizePx,
                densityDpi = densityDpi
            )
            is IconStyle.Monochrome -> renderMonochromeIcon(
                context = context,
                entry = entry,
                tint = iconStyle.tint,
                shape = iconStyle.shape,
                textColor = textColor,
                isNight = isNight,
                sizePx = sizePx,
                densityDpi = densityDpi
            )
        }
    }

    private fun renderSystemIcon(
        context: Context,
        entry: AppEntry,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap {
        val drawable = InstalledAppsRepository.loadBadgedIconDrawable(
            context = context,
            entry = entry,
            densityDpi = densityDpi
        )
        return drawOrFallback(drawable, entry, sizePx)
    }

    private fun renderIconPackIcon(
        context: Context,
        entry: AppEntry,
        packPackage: String,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap {
        val themedDrawable = IconPackRepository.loadDrawableForApp(
            context = context,
            packPackage = packPackage,
            entry = entry,
            densityDpi = densityDpi
        )
        if (themedDrawable != null) {
            val badged = applyProfileBadgeIfNeeded(context, entry, themedDrawable)
            return drawOrFallback(badged, entry, sizePx)
        }

        // Unthemed app fallback: apply pack mask (iconback / iconmask / iconupon) when available
        val filter = IconPackRepository.getPackFilter(context, packPackage)
        val systemDrawable = InstalledAppsRepository.loadBadgedIconDrawable(
            context = context,
            entry = entry,
            densityDpi = densityDpi
        )
        if (systemDrawable != null && filter != null && filter.hasMaskingAssets) {
            val masked = applyIconPackMask(context, packPackage, entry, filter, systemDrawable, sizePx, densityDpi)
            if (masked != null) return masked
        }

        return drawOrFallback(systemDrawable, entry, sizePx)
    }

    private fun applyIconPackMask(
        context: Context,
        packPackage: String,
        entry: AppEntry,
        filter: IconPackFilter,
        systemDrawable: Drawable,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap? {
        val packResources = runCatching {
            context.packageManager.getResourcesForApplication(packPackage)
        }.getOrNull() ?: return null

        val result = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        // 1. Optional background from iconback (deterministic choice per app)
        if (filter.iconBacks.isNotEmpty()) {
            val idx = abs(entry.uniqueKey.hashCode()) % filter.iconBacks.size
            val backDrawable = IconPackRepository.loadPackDrawable(
                packResources, packPackage, filter.iconBacks[idx], densityDpi
            )
            if (backDrawable != null) {
                backDrawable.setBounds(0, 0, sizePx, sizePx)
                backDrawable.draw(canvas)
            }
        }

        // 2. Render scaled system icon into a temporary layer
        val iconLayer = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val iconCanvas = Canvas(iconLayer)
        val scaledSize = (sizePx * filter.iconScale).roundToInt().coerceIn(sizePx / 3, sizePx)
        val offset = (sizePx - scaledSize) / 2
        systemDrawable.setBounds(offset, offset, offset + scaledSize, offset + scaledSize)
        systemDrawable.draw(iconCanvas)

        // 3. Apply iconmask (cuts out pixels where mask is opaque, standard ADW/Nova convention)
        val maskName = filter.iconMask
        if (maskName != null) {
            val maskDrawable = IconPackRepository.loadPackDrawable(
                packResources, packPackage, maskName, densityDpi
            )
            if (maskDrawable != null) {
                val maskBitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val maskCanvas = Canvas(maskBitmap)
                maskDrawable.setBounds(0, 0, sizePx, sizePx)
                maskDrawable.draw(maskCanvas)

                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
                iconCanvas.drawBitmap(maskBitmap, 0f, 0f, maskPaint)
                maskBitmap.recycle()
            }
        }

        canvas.drawBitmap(iconLayer, 0f, 0f, null)
        iconLayer.recycle()

        // 4. Optional overlay from iconupon
        val uponName = filter.iconUpon
        if (uponName != null) {
            val uponDrawable = IconPackRepository.loadPackDrawable(
                packResources, packPackage, uponName, densityDpi
            )
            if (uponDrawable != null) {
                uponDrawable.setBounds(0, 0, sizePx, sizePx)
                uponDrawable.draw(canvas)
            }
        }

        return result
    }

    private fun renderMonochromeIcon(
        context: Context,
        entry: AppEntry,
        tint: MonochromeTint,
        shape: IconShape,
        textColor: ToneColor,
        isNight: Boolean,
        sizePx: Int,
        densityDpi: Int
    ): Bitmap {
        val (fgColor, bgColor) = resolveMonochromeColors(context, tint, textColor, isNight)
        val baseDrawable = InstalledAppsRepository.loadBadgedIconDrawable(
            context = context,
            entry = entry,
            densityDpi = densityDpi
        )

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw optional shaped background container
        if (shape != IconShape.GLYPH_ONLY) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val inset = sizePx * 0.02f
            val bounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
            canvas.drawPath(buildShapePath(shape, bounds), bgPaint)
        }

        if (baseDrawable == null) {
            val letter = entry.cachedLabel.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = sizePx * 0.45f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val yPos = sizePx / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(letter, sizePx / 2f, yPos, textPaint)
            return bitmap
        }

        // Prefer native AdaptiveIconDrawable.monochrome layer (API 33+, guaranteed on minSdk 37)
        val monochromeLayer = (baseDrawable as? AdaptiveIconDrawable)?.monochrome
        if (monochromeLayer != null) {
            val mutated = monochromeLayer.mutate()
            mutated.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            val glyphScale = if (shape == IconShape.GLYPH_ONLY) 1.05f else 0.92f
            val glyphSize = (sizePx * glyphScale).roundToInt()
            val offset = (sizePx - glyphSize) / 2
            mutated.setBounds(offset, offset, offset + glyphSize, offset + glyphSize)
            mutated.draw(canvas)
        } else {
            // Auto-theming fallback for apps without a native monochrome layer:
            // render foreground (if adaptive) or full icon, desaturate, and tint.
            val sourceDrawable = (baseDrawable as? AdaptiveIconDrawable)?.foreground ?: baseDrawable
            val isAdaptiveForeground = baseDrawable is AdaptiveIconDrawable
            val iconScale = when {
                shape == IconShape.GLYPH_ONLY && isAdaptiveForeground -> 1.1f
                shape == IconShape.GLYPH_ONLY -> 0.90f
                isAdaptiveForeground -> 0.85f
                else -> 0.68f
            }
            val drawSize = (sizePx * iconScale).roundToInt()
            val offset = (sizePx - drawSize) / 2

            val layer = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val layerCanvas = Canvas(layer)
            sourceDrawable.setBounds(offset, offset, offset + drawSize, offset + drawSize)
            sourceDrawable.draw(layerCanvas)

            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            if (isAdaptiveForeground) {
                // Transparent foreground silhouette: tint cleanly via SRC_IN
                tintPaint.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
            } else {
                // Opaque/full legacy icon: desaturate + subtle blend toward foreground hue
                val matrix = ColorMatrix().apply { setSaturation(0f) }
                tintPaint.colorFilter = ColorMatrixColorFilter(matrix)
            }

            if (shape != IconShape.GLYPH_ONLY) {
                val inset = sizePx * 0.04f
                val clipBounds = RectF(inset, inset, sizePx - inset, sizePx - inset)
                canvas.save()
                canvas.clipPath(buildShapePath(shape, clipBounds))
                canvas.drawBitmap(layer, 0f, 0f, tintPaint)
                canvas.restore()
            } else {
                canvas.drawBitmap(layer, 0f, 0f, tintPaint)
            }
            layer.recycle()
        }

        // Preserve Work Profile / Xiaomi Dual Apps badge on monochrome icons
        if (entry.userSerialNumber != 0L) {
            val wrapped = BitmapDrawable(context.resources, bitmap)
            val badged = applyProfileBadgeIfNeeded(context, entry, wrapped)
            if (badged !== wrapped) {
                val badgedBitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val badgedCanvas = Canvas(badgedBitmap)
                badged.setBounds(0, 0, sizePx, sizePx)
                badged.draw(badgedCanvas)
                bitmap.recycle()
                return badgedBitmap
            }
        }

        return bitmap
    }

    private fun resolveMonochromeColors(
        context: Context,
        tint: MonochromeTint,
        textColor: ToneColor,
        isNight: Boolean
    ): Pair<Int, Int> {
        return when (tint) {
            MonochromeTint.MATCH_TEXT -> {
                if (textColor == ToneColor.WHITE) {
                    Color.WHITE to Color.argb(56, 255, 255, 255)
                } else {
                    Color.BLACK to Color.argb(46, 0, 0, 0)
                }
            }

            MonochromeTint.MATERIAL_YOU -> {
                val fgRes = if (isNight) {
                    android.R.color.system_accent1_100
                } else {
                    android.R.color.system_accent1_700
                }
                val bgRes = if (isNight) {
                    android.R.color.system_neutral1_800
                } else {
                    android.R.color.system_accent1_100
                }
                val fg = runCatching { context.getColor(fgRes) }
                    .getOrDefault(if (isNight) Color.WHITE else Color.BLACK)
                val bg = runCatching { context.getColor(bgRes) }
                    .getOrDefault(if (isNight) Color.DKGRAY else Color.LTGRAY)
                fg to bg
            }
        }
    }

    private fun buildShapePath(shape: IconShape, bounds: RectF): Path {
        val path = Path()
        when (shape) {
            IconShape.CIRCLE -> {
                path.addOval(bounds, Path.Direction.CW)
            }

            IconShape.ROUNDED_SQUARE -> {
                val r = bounds.width() * 0.28f
                path.addRoundRect(bounds, r, r, Path.Direction.CW)
            }

            IconShape.SQUIRCLE -> {
                val r = bounds.width() * 0.42f
                path.addRoundRect(bounds, r, r, Path.Direction.CW)
            }

            IconShape.GLYPH_ONLY -> {
                path.addRect(bounds, Path.Direction.CW)
            }
        }
        return path
    }

    private fun applyProfileBadgeIfNeeded(
        context: Context,
        entry: AppEntry,
        drawable: Drawable
    ): Drawable {
        if (entry.userSerialNumber == 0L) return drawable
        val userHandle = InstalledAppsRepository.resolveUserHandle(context, entry.userSerialNumber)
        return runCatching {
            context.packageManager.getUserBadgedIcon(drawable, userHandle)
        }.getOrDefault(drawable)
    }

    private fun drawOrFallback(drawable: Drawable?, entry: AppEntry, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (drawable != null) {
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, 66, 66, 66)
            }
            val radius = sizePx / 2f
            canvas.drawCircle(radius, radius, radius * 0.9f, bgPaint)

            val letter = entry.cachedLabel.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = sizePx * 0.45f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val yPos = radius - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(letter, radius, yPos, textPaint)
        }
        return bitmap
    }

    private fun overlayOverflowCountBadge(
        base: Bitmap,
        totalCount: Int,
        scaledDensity: Float
    ): Bitmap {
        val result = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val label = if (totalCount > 9) "9+" else totalCount.toString()

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f * scaledDensity
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val badgeHeight = 15f * scaledDensity
        val textWidth = textPaint.measureText(label)
        val badgeWidth = (textWidth + 7.5f * scaledDensity).coerceAtLeast(badgeHeight)

        val right = result.width.toFloat()
        val bottom = result.height.toFloat()
        val rect = RectF(
            right - badgeWidth,
            bottom - badgeHeight,
            right,
            bottom
        )

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 0, 0, 0)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(33, 33, 33)
        }

        val cornerRadius = badgeHeight / 2f
        val inset = (1f * scaledDensity).coerceAtLeast(1f)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)
        val innerRect = RectF(
            rect.left + inset,
            rect.top + inset,
            rect.right - inset,
            rect.bottom - inset
        )
        canvas.drawRoundRect(
            innerRect,
            (badgeHeight - 2 * inset) / 2f,
            (badgeHeight - 2 * inset) / 2f,
            fillPaint
        )

        val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), textY, textPaint)
        return result
    }
}
